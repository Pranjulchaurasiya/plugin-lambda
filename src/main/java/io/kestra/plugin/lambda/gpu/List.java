package io.kestra.plugin.lambda.gpu;

import io.kestra.core.models.annotations.Example;
import io.kestra.core.models.annotations.Plugin;
import io.kestra.core.models.annotations.PluginProperty;
import io.kestra.core.models.property.Property;
import io.kestra.core.models.tasks.RunnableTask;
import io.kestra.core.runners.RunContext;
import io.kestra.plugin.lambda.AbstractLambdaTask;
import io.kestra.plugin.lambda.LambdaClient;
import io.kestra.plugin.lambda.models.LambdaModels.InstanceTypeAvailability;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.ToString;
import lombok.experimental.SuperBuilder;

@SuperBuilder
@ToString(callSuper = true)
@EqualsAndHashCode(callSuper = true)
@Getter
@NoArgsConstructor
@Schema(
    title = "List Lambda GPU Cloud instance types",
    description = """
        Lists GPU instance types, hourly pricing, hardware specs, and regions with capacity available.
        """
)
@Plugin(
    examples = {
        @Example(
            title = "List available GPU instance types",
            full = true,
            code = """
                id: lambda_gpu_types
                namespace: company.team

                tasks:
                  - id: list_types
                    type: io.kestra.plugin.lambda.gpu.List
                    apiKey: "{{ secret('LAMBDA_API_KEY') }}"
                    onlyAvailable: true

                  - id: log_results
                    type: io.kestra.plugin.core.log.Log
                    message: "{{ outputs.list_types.size }} instance types available"
                """
        )
    }
)
public class List extends AbstractLambdaTask implements RunnableTask<List.Output> {
    @Builder.Default
    @PluginProperty(group = "advanced")
    @Schema(
        title = "Only available",
        description = """
            When true, returns only instance types that currently have capacity in at least one region.
            """
    )
    private Property<Boolean> onlyAvailable = Property.ofValue(false);

    @Override
    public Output run(RunContext runContext) throws Exception {
        boolean filterAvailable = runContext.render(this.onlyAvailable).as(Boolean.class).orElse(false);
        try (LambdaClient client = createClient(runContext)) {
            java.util.List<InstanceTypeAvailability> all = client.listInstanceTypes();
            java.util.List<InstanceTypeAvailability> filtered = filterAvailable
                ? all.stream()
                    .filter(it -> it.getRegionsWithCapacityAvailable() != null && !it.getRegionsWithCapacityAvailable().isEmpty())
                    .toList()
                : all;

            return Output.builder()
                .instanceTypes(filtered)
                .size(filtered.size())
                .build();
        }
    }

    @Builder
    @Getter
    public static class Output implements io.kestra.core.models.tasks.Output {
        @Schema(title = "Instance types and regional capacity")
        private final java.util.List<InstanceTypeAvailability> instanceTypes;

        @Schema(title = "Total number of instance types returned")
        private final Integer size;
    }
}
