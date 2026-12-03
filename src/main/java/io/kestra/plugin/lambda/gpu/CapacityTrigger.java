package io.kestra.plugin.lambda.gpu;

import io.kestra.core.exceptions.IllegalVariableEvaluationException;
import io.kestra.core.models.annotations.Example;
import io.kestra.core.models.annotations.Plugin;
import io.kestra.core.models.annotations.PluginProperty;
import io.kestra.core.models.conditions.ConditionContext;
import io.kestra.core.models.executions.Execution;
import io.kestra.core.models.property.Property;
import io.kestra.core.models.triggers.AbstractTrigger;
import io.kestra.core.models.triggers.PollingTriggerInterface;
import io.kestra.core.models.triggers.TriggerContext;
import io.kestra.core.models.triggers.TriggerOutput;
import io.kestra.core.models.triggers.TriggerService;
import io.kestra.core.runners.RunContext;
import io.kestra.core.storages.kv.KVMetadata;
import io.kestra.core.storages.kv.KVStore;
import io.kestra.core.storages.kv.KVValueAndMetadata;
import io.kestra.plugin.lambda.AbstractLambdaTask;
import io.kestra.plugin.lambda.LambdaClient;
import io.kestra.plugin.lambda.models.LambdaModels.Region;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.ToString;
import lombok.experimental.SuperBuilder;

import java.time.Duration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

@SuperBuilder
@ToString
@EqualsAndHashCode
@Getter
@NoArgsConstructor
@Schema(
    title = "Trigger on Lambda GPU capacity availability",
    description = """
        Polls Lambda Cloud GPU instance types and triggers an execution when the specified instance type has capacity available in at least one matching region.
        """
)
@Plugin(
    examples = {
        @Example(
            title = "React when H100 PCIe capacity appears",
            full = true,
            code = """
                id: lambda_capacity
                namespace: company.team

                tasks:
                  - id: handle
                    type: io.kestra.plugin.core.log.Log
                    message: "Capacity in {{ trigger.regions }}"

                triggers:
                  - id: on_h100
                    type: io.kestra.plugin.lambda.gpu.CapacityTrigger
                    apiKey: "{{ secret('LAMBDA_API_KEY') }}"
                    instanceType: gpu_1x_h100_pcie
                    interval: PT2M
                """
        )
    }
)
public class CapacityTrigger extends AbstractTrigger implements PollingTriggerInterface, TriggerOutput<CapacityTrigger.Output> {
    private static final Pattern KV_SAFE = Pattern.compile("[A-Za-z0-9._-]+");

    @Builder.Default
    private final Duration interval = Duration.ofMinutes(2);

    @NotNull
    @ToString.Exclude
    @EqualsAndHashCode.Exclude
    @PluginProperty(group = "connection", secret = true)
    @Schema(
        title = "Lambda Cloud API key",
        description = """
            The API key used to authenticate against the Lambda GPU Cloud REST API.
            Store it as a secret and reference it with `{{ secret('LAMBDA_API_KEY') }}`.
            """
    )
    private Property<String> apiKey;

    @Builder.Default
    @PluginProperty(group = "connection")
    @Schema(
        title = "Lambda Cloud API base URL",
        description = """
            Base URL for the Lambda Cloud REST API v1. Defaults to `https://cloud.lambda.ai/api/v1`.
            Only https URLs on lambda.ai are accepted.
            """
    )
    private Property<String> apiUrl = Property.ofValue(LambdaClient.DEFAULT_API_URL);

    @NotNull
    @PluginProperty(group = "main")
    @Schema(
        title = "Instance type name",
        description = """
            The Lambda Cloud GPU instance type to watch for capacity (e.g., `gpu_1x_h100_pcie`).
            """
    )
    private Property<String> instanceType;

    @PluginProperty(group = "advanced")
    @Schema(
        title = "Regions filter",
        description = """
            Optional list of region codes to restrict capacity matching (e.g., `us-west-1`).
            """
    )
    private Property<List<String>> regions;

    protected LambdaClient createClient(RunContext runContext) throws IllegalVariableEvaluationException {
        var rApiKey = AbstractLambdaTask.renderRequired(runContext, this.apiKey, "apiKey");
        var rApiUrl = runContext.render(this.apiUrl).as(String.class).orElse(LambdaClient.DEFAULT_API_URL);
        return new LambdaClient(runContext, rApiUrl, rApiKey);
    }

    @Override
    public Optional<Execution> evaluate(ConditionContext conditionContext, TriggerContext context) throws Exception {
        var runContext = conditionContext.getRunContext();
        var rInstanceType = AbstractLambdaTask.renderRequired(runContext, this.instanceType, "instanceType");
        if (!KV_SAFE.matcher(rInstanceType).matches()) {
            throw new IllegalArgumentException("instanceType may only contain letters, digits, '.', '_' and '-': " + rInstanceType);
        }
        var rRegions = runContext.render(this.regions).asList(String.class);

        var availableRegions = List.<String>of();
        Integer priceCents = null;

        try (var client = createClient(runContext)) {
            var match = client.listInstanceTypes().stream()
                .filter(it -> it.getInstanceType() != null && rInstanceType.equals(it.getInstanceType().getName()))
                .findFirst();

            if (match.isPresent()) {
                var availability = match.get();
                priceCents = availability.getInstanceType().getPriceCentsPerHour();
                availableRegions = Optional.ofNullable(availability.getRegionsWithCapacityAvailable()).orElse(List.of())
                    .stream()
                    .map(Region::getName)
                    .filter(r -> rRegions.isEmpty() || rRegions.contains(r))
                    .toList();
            }
        }

        var watermarkKey = watermarkKey(context.getFlowId(), this.getId(), rInstanceType);
        var kv = runContext.namespaceKv(context.getNamespace());
        var previousRegions = readWatermark(kv, watermarkKey);
        var currentJoined = String.join(",", availableRegions);
        var currentRegions = new LinkedHashSet<>(availableRegions);

        if (availableRegions.isEmpty()) {
            if (!previousRegions.isEmpty()) {
                kv.put(watermarkKey, new KVValueAndMetadata(new KVMetadata(null, (Duration) null), ""));
            }
            return Optional.empty();
        }

        var hasNewCapacity = currentRegions.stream().anyMatch(r -> !previousRegions.contains(r));
        if (!hasNewCapacity) {
            if (!currentRegions.equals(previousRegions)) {
                kv.put(watermarkKey, new KVValueAndMetadata(new KVMetadata(null, (Duration) null), currentJoined));
            }
            return Optional.empty();
        }

        kv.put(watermarkKey, new KVValueAndMetadata(new KVMetadata(null, (Duration) null), currentJoined));
        runContext.logger().info("Lambda capacity available for {} in regions {}", rInstanceType, availableRegions);

        var execution = TriggerService.generateExecution(
            this,
            conditionContext,
            context,
            Output.builder()
                .instanceType(rInstanceType)
                .regions(availableRegions)
                .priceCentsPerHour(priceCents)
                .build()
        );
        return Optional.of(execution);
    }

    // Length-prefixed so different (flowId, triggerId, instanceType) never share a key
    static String watermarkKey(String flowId, String triggerId, String instanceType) {
        return "lambda_capacity_"
            + flowId.length() + "_" + flowId + "_"
            + triggerId.length() + "_" + triggerId + "_"
            + instanceType.length() + "_" + instanceType;
    }

    // KV errors propagate so the poll is retried instead of re-firing
    private static Set<String> readWatermark(KVStore kv, String key) throws Exception {
        var value = kv.getValue(key);
        if (value.isEmpty() || value.get().value() == null) {
            return Set.of();
        }
        var raw = value.get().value().toString().trim();
        if (raw.isEmpty()) {
            return Set.of();
        }
        return new LinkedHashSet<>(List.of(raw.split(",")));
    }

    @Builder
    @Getter
    public static class Output implements io.kestra.core.models.tasks.Output {
        @Schema(title = "Instance type name")
        private final String instanceType;

        @Schema(title = "Regions with capacity currently available")
        private final List<String> regions;

        @Schema(title = "Hourly price in US cents")
        private final Integer priceCentsPerHour;
    }
}
