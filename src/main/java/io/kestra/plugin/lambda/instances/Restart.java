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
    title = "Restart a Lambda GPU Cloud instance",
    description = """
        Restarts a running Lambda Cloud GPU instance by ID.
        """
)
@Plugin(
    examples = {
        @Example(
            title = "Restart a Lambda instance",
            full = true,
            code = """
                id: lambda_restart_instance
                namespace: company.team

                tasks:
                  - id: restart_instance
                    type: io.kestra.plugin.lambda.instances.Restart
                    apiKey: "{{ secret('LAMBDA_API_KEY') }}"
                    instanceId: "0920582c7ff041399e34823a0be62549"
                """
        )
    }
)
public class Restart extends AbstractLambdaTask implements RunnableTask<Restart.Output> {
    @NotNull
    @PluginProperty(group = "main")
    @Schema(
        title = "Instance ID",
        description = """
            The unique identifier of the Lambda Cloud instance to restart.
            """
    )
    private Property<String> instanceId;

    @Override
    public Output run(RunContext runContext) throws Exception {
        String renderedInstanceId = runContext.render(this.instanceId).as(String.class).orElseThrow();
        try (LambdaClient client = createClient(runContext)) {
            List<Instance> restarted = client.restartInstances(List.of(renderedInstanceId));
            runContext.logger().info("Restarted Lambda instance: {}", renderedInstanceId);
            return Output.builder()
                .restartedInstances(restarted)
                .build();
        }
    }

    @Builder
    @Getter
    public static class Output implements io.kestra.core.models.tasks.Output {
        @Schema(title = "Restarted instances returned by Lambda Cloud")
        private final List<Instance> restartedInstances;
    }
}
