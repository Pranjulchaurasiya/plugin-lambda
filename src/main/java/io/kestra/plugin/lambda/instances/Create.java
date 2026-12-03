package io.kestra.plugin.lambda.instances;

import io.kestra.core.models.annotations.Example;
import io.kestra.core.models.annotations.Plugin;
import io.kestra.core.models.annotations.PluginProperty;
import io.kestra.core.models.property.Property;
import io.kestra.core.models.tasks.RunnableTask;
import io.kestra.core.runners.RunContext;
import io.kestra.plugin.lambda.AbstractLambdaTask;
import io.kestra.plugin.lambda.LambdaClient;
import io.kestra.plugin.lambda.models.LambdaModels.Instance;
import io.kestra.plugin.lambda.models.LambdaModels.LaunchRequest;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.ToString;
import lombok.experimental.SuperBuilder;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

@SuperBuilder
@ToString(callSuper = true)
@EqualsAndHashCode(callSuper = true)
@Getter
@NoArgsConstructor
@Schema(
    title = "Launch a Lambda GPU Cloud instance",
    description = """
        Launches one or more on-demand GPU instances on Lambda Cloud and optionally waits until the primary instance reaches the target status.
        """
)
@Plugin(
    examples = {
        @Example(
            title = "Launch a GPU instance and wait until active",
            full = true,
            code = """
                id: lambda_launch
                namespace: company.team

                tasks:
                  - id: launch
                    type: io.kestra.plugin.lambda.instances.Create
                    apiKey: "{{ secret('LAMBDA_API_KEY') }}"
                    instanceType: gpu_1x_h100_pcie
                    region: us-west-1
                    sshKeyNames:
                      - ci-key
                    waitForStatus: active

                  - id: log_ip
                    type: io.kestra.plugin.core.log.Log
                    message: "Instance {{ outputs.launch.id }} at {{ outputs.launch.ip }}"
                """
        )
    }
)
public class Create extends AbstractLambdaTask implements RunnableTask<Create.Output> {
    @NotNull
    @PluginProperty(group = "main")
    @Schema(
        title = "Instance type name",
        description = """
            The Lambda Cloud GPU instance type identifier (e.g., `gpu_1x_h100_pcie`).
            """
    )
    private Property<String> instanceType;

    @NotNull
    @PluginProperty(group = "main")
    @Schema(
        title = "Region name",
        description = """
            Target Lambda Cloud region code (e.g., `us-west-1`).
            """
    )
    private Property<String> region;

    @NotNull
    @PluginProperty(group = "main")
    @Schema(
        title = "SSH key names",
        description = """
            List of registered SSH key names to authorize on the launched instance.
            """
    )
    private Property<List<String>> sshKeyNames;

    @PluginProperty(group = "advanced")
    @Schema(
        title = "Filesystem names",
        description = """
            Optional list of existing Lambda Cloud filesystem names to attach at boot.
            """
    )
    private Property<List<String>> filesystems;

    @PluginProperty(group = "advanced")
    @Schema(
        title = "Instance name",
        description = """
            Optional human-readable name assigned to the launched instance.
            """
    )
    private Property<String> name;

    @Min(1)
    @Builder.Default
    @PluginProperty(group = "advanced")
    @Schema(
        title = "Quantity",
        description = """
            Number of instances to launch (defaults to 1).
            """
    )
    private Property<Integer> quantity = Property.ofValue(1);

    @PluginProperty(group = "advanced")
    @Schema(
        title = "Wait for status",
        description = """
            Optional target instance status to poll for before completing (e.g., `active`).
            """
    )
    private Property<String> waitForStatus;

    @Builder.Default
    @PluginProperty(group = "advanced")
    @Schema(
        title = "Poll interval",
        description = """
            Interval between status checks when `waitForStatus` is set.
            """
    )
    private Property<Duration> pollInterval = Property.ofValue(Duration.ofSeconds(5));

    @Builder.Default
    @PluginProperty(group = "advanced")
    @Schema(
        title = "Wait timeout",
        description = """
            Maximum duration to wait for `waitForStatus` before failing.
            """
    )
    private Property<Duration> timeout = Property.ofValue(Duration.ofMinutes(10));

    @Override
    public Output run(RunContext runContext) throws Exception {
        String renderedType = runContext.render(this.instanceType).as(String.class).orElseThrow();
        String renderedRegion = runContext.render(this.region).as(String.class).orElseThrow();
        List<String> renderedKeys = runContext.render(this.sshKeyNames).asList(String.class);
        List<String> renderedFilesystems = this.filesystems != null
            ? runContext.render(this.filesystems).asList(String.class)
            : null;
        String renderedName = this.name != null ? runContext.render(this.name).as(String.class).orElse(null) : null;
        Integer renderedQty = runContext.render(this.quantity).as(Integer.class).orElse(1);
        String targetStatus = this.waitForStatus != null
            ? runContext.render(this.waitForStatus).as(String.class).orElse(null)
            : null;

        LaunchRequest request = LaunchRequest.builder()
            .regionName(renderedRegion)
            .instanceTypeName(renderedType)
            .sshKeyNames(renderedKeys)
            .fileSystemNames(renderedFilesystems != null && !renderedFilesystems.isEmpty() ? renderedFilesystems : null)
            .quantity(renderedQty)
            .name(renderedName)
            .build();

        try (LambdaClient client = createClient(runContext)) {
            List<String> instanceIds = client.launchInstance(request);
            String primaryId = instanceIds.isEmpty() ? null : instanceIds.getFirst();
            Instance instance = null;
            if (primaryId != null) {
                try {
                    instance = client.getInstance(primaryId);
                } catch (IllegalArgumentException e) {
                    if (e.getMessage() == null || !e.getMessage().contains("HTTP 404")) {
                        throw e;
                    }
                    runContext.logger().debug("Launched instance {} not yet queryable: {}", primaryId, e.getMessage());
                }
            }

            if (primaryId != null && targetStatus != null && !targetStatus.isBlank()) {
                Duration interval = runContext.render(this.pollInterval).as(Duration.class).orElse(Duration.ofSeconds(5));
                Duration maxWait = runContext.render(this.timeout).as(Duration.class).orElse(Duration.ofMinutes(10));
                Instant deadline = Instant.now().plus(maxWait);

                while (instance == null || !targetStatus.equalsIgnoreCase(instance.getStatus())) {
                    if (instance != null && "terminated".equalsIgnoreCase(instance.getStatus())) {
                        throw new IllegalStateException("Instance " + primaryId + " entered terminated state while waiting for " + targetStatus);
                    }
                    long remainingMs = Duration.between(Instant.now(), deadline).toMillis();
                    if (remainingMs <= 0) {
                        throw new IllegalStateException("Timed out waiting for instance " + primaryId + " to reach status " + targetStatus);
                    }
                    long sleepMs = Math.min(Math.max(50L, interval.toMillis()), remainingMs);
                    try {
                        Thread.sleep(sleepMs);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new IllegalStateException("Interrupted while waiting for instance " + primaryId + " to reach status " + targetStatus, e);
                    }
                    try {
                        instance = client.getInstance(primaryId);
                    } catch (IllegalArgumentException e) {
                        if (e.getMessage() == null || !e.getMessage().contains("HTTP 404")) {
                            throw e;
                        }
                        instance = null;
                    }
                }
            }

            runContext.logger().info("Launched Lambda instance(s): {}", instanceIds);
            return Output.builder()
                .id(primaryId)
                .instanceIds(instanceIds)
                .status(instance != null ? instance.getStatus() : null)
                .ip(instance != null ? instance.getIp() : null)
                .instance(instance)
                .build();
        }
    }

    @Builder
    @Getter
    public static class Output implements io.kestra.core.models.tasks.Output {
        @Schema(title = "Primary launched instance ID")
        private final String id;

        @Schema(title = "All launched instance IDs")
        private final List<String> instanceIds;

        @Schema(title = "Current status of the primary instance")
        private final String status;

        @Schema(title = "Public IPv4 address of the primary instance")
        private final String ip;

        @Schema(title = "Full primary instance details")
        private final Instance instance;
    }
}
