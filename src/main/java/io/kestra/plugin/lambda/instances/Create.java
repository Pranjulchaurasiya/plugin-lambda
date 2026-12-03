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
import jakarta.validation.constraints.NotNull;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.ToString;
import lombok.experimental.SuperBuilder;
import org.slf4j.Logger;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

@SuperBuilder
@ToString(callSuper = true)
@EqualsAndHashCode(callSuper = true)
@Getter
@NoArgsConstructor
@Schema(
    title = "Launch a Lambda GPU Cloud instance",
    description = """
        Launches one or more on-demand GPU instances on Lambda Cloud and optionally waits until the primary instance reaches the target status.
        If the wait fails (timeout, `terminated` status, API error) or the execution is killed, the launched instances are terminated so they do not keep billing.
        """
)
@Plugin(
    examples = {
        @Example(
            title = "Launch a GPU instance, wait until active, and always terminate it",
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

                finally:
                  - id: terminate
                    type: io.kestra.plugin.lambda.instances.Delete
                    apiKey: "{{ secret('LAMBDA_API_KEY') }}"
                    instanceId: "{{ outputs.launch.id }}"
                """
        )
    }
)
public class Create extends AbstractLambdaTask implements RunnableTask<Create.Output> {
    static final Duration MIN_POLL_INTERVAL = Duration.ofSeconds(1);
    static final int MAX_QUANTITY = 8;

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

    @Builder.Default
    @PluginProperty(group = "advanced")
    @Schema(
        title = "Quantity",
        description = """
            Number of instances to launch. Defaults to 1, must be between 1 and 8.
            """
    )
    private Property<Integer> quantity = Property.ofValue(1);

    @PluginProperty(group = "advanced")
    @Schema(
        title = "Wait for status",
        description = """
            Optional target instance status to poll for before completing (e.g., `active`).
            When not set, the task returns right after the launch request.
            """
    )
    private Property<String> waitForStatus;

    @Builder.Default
    @PluginProperty(group = "advanced")
    @Schema(
        title = "Poll interval",
        description = """
            Interval between status checks when `waitForStatus` is set. Defaults to `PT5S`; values below `PT1S` are raised to `PT1S`.
            """
    )
    private Property<Duration> pollInterval = Property.ofValue(Duration.ofSeconds(5));

    @Builder.Default
    @PluginProperty(group = "advanced")
    @Schema(
        title = "Wait timeout",
        description = """
            Maximum duration to wait for `waitForStatus` before terminating the launched instances and failing. Defaults to `PT10M`.
            """
    )
    private Property<Duration> waitTimeout = Property.ofValue(Duration.ofMinutes(10));

    @Getter(AccessLevel.NONE)
    @ToString.Exclude
    @EqualsAndHashCode.Exclude
    private final AtomicReference<Runnable> killable = new AtomicReference<>();

    @Getter(AccessLevel.NONE)
    @ToString.Exclude
    @EqualsAndHashCode.Exclude
    private final AtomicBoolean isKilled = new AtomicBoolean(false);

    @Getter(AccessLevel.NONE)
    @ToString.Exclude
    @EqualsAndHashCode.Exclude
    private final CompletableFuture<Boolean> killTermination = new CompletableFuture<>();

    @Override
    public Output run(RunContext runContext) throws Exception {
        var rInstanceType = renderRequired(runContext, this.instanceType, "instanceType");
        var rRegion = renderRequired(runContext, this.region, "region");
        var rSshKeyNames = runContext.render(this.sshKeyNames).asList(String.class);
        var rFilesystems = runContext.render(this.filesystems).asList(String.class);
        var rName = runContext.render(this.name).as(String.class).orElse(null);
        var rQuantity = runContext.render(this.quantity).as(Integer.class).orElse(1);
        if (rQuantity < 1 || rQuantity > MAX_QUANTITY) {
            throw new IllegalArgumentException("quantity must be between 1 and " + MAX_QUANTITY + ", got " + rQuantity);
        }
        var rWaitForStatus = runContext.render(this.waitForStatus).as(String.class).orElse(null);
        var rPollInterval = runContext.render(this.pollInterval).as(Duration.class).orElse(Duration.ofSeconds(5));
        var rWaitTimeout = runContext.render(this.waitTimeout).as(Duration.class).orElse(Duration.ofMinutes(10));
        var logger = runContext.logger();

        if (rPollInterval.compareTo(MIN_POLL_INTERVAL) < 0) {
            logger.warn("pollInterval {} is below the {} minimum, using {}", rPollInterval, MIN_POLL_INTERVAL, MIN_POLL_INTERVAL);
            rPollInterval = MIN_POLL_INTERVAL;
        }

        var request = LaunchRequest.builder()
            .regionName(rRegion)
            .instanceTypeName(rInstanceType)
            .sshKeyNames(rSshKeyNames)
            .fileSystemNames(rFilesystems.isEmpty() ? null : rFilesystems)
            .quantity(rQuantity)
            .name(rName)
            .build();

        try (var client = createClient(runContext)) {
            var instanceIds = client.launchInstance(request);
            logger.info("Launched Lambda instance(s): {}", instanceIds);
            if (instanceIds.isEmpty()) {
                return Output.builder().instanceIds(instanceIds).build();
            }

            killable.set(() -> killTermination.complete(terminateQuietly(client, instanceIds, logger)));
            if (isKilled.get()) {
                var terminated = terminateQuietly(client, instanceIds, logger);
                throw new IllegalStateException("Task was killed after launching Lambda instance(s) " + instanceIds + "; " + cleanupOutcome(terminated));
            }

            var primaryId = instanceIds.getFirst();
            try {
                var instance = client.findInstance(primaryId).orElse(null);
                if (rWaitForStatus != null && !rWaitForStatus.isBlank()) {
                    instance = waitForStatus(client, primaryId, rWaitForStatus, rPollInterval, rWaitTimeout);
                }
                return Output.builder()
                    .id(primaryId)
                    .instanceIds(instanceIds)
                    .status(instance != null ? instance.getStatus() : null)
                    .ip(instance != null ? instance.getIp() : null)
                    .build();
            } catch (Exception e) {
                var terminated = isKilled.get()
                    ? killTermination.completeOnTimeout(false, 30, TimeUnit.SECONDS).join()
                    : terminateQuietly(client, instanceIds, logger);
                throw new IllegalStateException(
                    "Failed after launching Lambda instance(s) " + instanceIds + "; " + cleanupOutcome(terminated) + ": " + e.getMessage(), e
                );
            } finally {
                killable.set(null);
            }
        }
    }

    private Instance waitForStatus(LambdaClient client, String primaryId, String targetStatus, Duration interval, Duration maxWait)
        throws Exception {
        var deadline = Instant.now().plus(maxWait);
        var instance = client.findInstance(primaryId).orElse(null);

        while (instance == null || !targetStatus.equalsIgnoreCase(instance.getStatus())) {
            if (isKilled.get()) {
                throw new IllegalStateException("Task was killed while waiting for instance " + primaryId);
            }
            if (instance != null && "terminated".equalsIgnoreCase(instance.getStatus())) {
                throw new IllegalStateException("Instance " + primaryId + " entered terminated state while waiting for " + targetStatus);
            }
            var remainingMs = Duration.between(Instant.now(), deadline).toMillis();
            if (remainingMs <= 0) {
                throw new IllegalStateException("Timed out waiting for instance " + primaryId + " to reach status " + targetStatus);
            }
            try {
                Thread.sleep(Math.min(interval.toMillis(), remainingMs));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted while waiting for instance " + primaryId + " to reach status " + targetStatus, e);
            }
            instance = client.findInstance(primaryId).orElse(null);
        }
        return instance;
    }

    private static boolean terminateQuietly(LambdaClient client, List<String> instanceIds, Logger logger) {
        try {
            client.terminateInstances(instanceIds);
            logger.warn("Terminated Lambda instance(s) {} after a failed or killed launch", instanceIds);
            return true;
        } catch (Exception e) {
            logger.error("Could not terminate Lambda instance(s) {}; terminate them manually: {}", instanceIds, e.getMessage(), e);
            return false;
        }
    }

    private static String cleanupOutcome(boolean terminated) {
        return terminated ? "they were terminated" : "termination failed, terminate them manually";
    }

    @Override
    public void kill() {
        if (isKilled.compareAndSet(false, true)) {
            var terminate = killable.getAndSet(null);
            if (terminate != null) {
                terminate.run();
            }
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
    }
}
