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
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.ToString;
import lombok.experimental.SuperBuilder;

import java.util.List;

@SuperBuilder
@ToString(callSuper = true)
@EqualsAndHashCode(callSuper = true)
@Getter
@NoArgsConstructor
@Schema(
    title = "Terminate a Lambda GPU Cloud instance",
    description = """
        Terminates a Lambda Cloud GPU instance by ID via `/instance-operations/terminate`.
        """
)
@Plugin(
    examples = {
        @Example(
            title = "Terminate a Lambda instance",
            full = true,
            code = """
                id: lambda_terminate_instance
                namespace: company.team

                tasks:
                  - id: terminate
                    type: io.kestra.plugin.lambda.instances.Delete
                    apiKey: "{{ secret('LAMBDA_API_KEY') }}"
                    instanceId: "0920582c7ff041399e34823a0be62549"
                """
        )
    }
)
public class Delete extends AbstractLambdaTask implements RunnableTask<Delete.Output> {
    @NotNull
    @PluginProperty(group = "main")
    @Schema(
        title = "Instance ID",
        description = """
            The unique identifier of the Lambda Cloud instance to terminate.
            """
    )
    private Property<String> instanceId;

    @Override
    public Output run(RunContext runContext) throws Exception {
        String renderedInstanceId = runContext.render(this.instanceId).as(String.class).orElseThrow();
        try (LambdaClient client = createClient(runContext)) {
            List<Instance> terminated = client.terminateInstances(List.of(renderedInstanceId));
            runContext.logger().info("Terminated Lambda instance: {}", renderedInstanceId);
            return Output.builder()
                .terminatedInstances(terminated)
                .build();
        }
    }

    @Builder
    @Getter
    public static class Output implements io.kestra.core.models.tasks.Output {
        @Schema(title = "Terminated instances returned by Lambda Cloud")
        private final List<Instance> terminatedInstances;
    }
}
