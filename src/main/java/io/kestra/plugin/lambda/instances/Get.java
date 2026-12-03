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

@SuperBuilder
@ToString(callSuper = true)
@EqualsAndHashCode(callSuper = true)
@Getter
@NoArgsConstructor
@Schema(
    title = "Get a Lambda GPU Cloud instance",
    description = """
        Retrieves details for a specific Lambda Cloud GPU instance by ID.
        """
)
@Plugin(
    examples = {
        @Example(
            title = "Fetch details of an instance",
            full = true,
            code = """
                id: lambda_get_instance
                namespace: company.team

                tasks:
                  - id: get_instance
                    type: io.kestra.plugin.lambda.instances.Get
                    apiKey: "{{ secret('LAMBDA_API_KEY') }}"
                    instanceId: "0920582c7ff041399e34823a0be62549"
                """
        )
    }
)
public class Get extends AbstractLambdaTask implements RunnableTask<Get.Output> {
    @NotNull
    @PluginProperty(group = "main")
    @Schema(
        title = "Instance ID",
        description = """
            The unique identifier of the Lambda Cloud instance.
            """
    )
    private Property<String> instanceId;

    @Override
    public Output run(RunContext runContext) throws Exception {
        String renderedInstanceId = runContext.render(this.instanceId).as(String.class).orElseThrow();
        try (LambdaClient client = createClient(runContext)) {
            Instance instance = client.getInstance(renderedInstanceId);
            return Output.builder()
                .id(instance.getId())
                .status(instance.getStatus())
                .ip(instance.getIp())
                .instance(instance)
                .build();
        }
    }

    @Builder
    @Getter
    public static class Output implements io.kestra.core.models.tasks.Output {
        @Schema(title = "Instance ID")
        private final String id;

        @Schema(title = "Instance status")
        private final String status;

        @Schema(title = "Public IPv4 address")
        private final String ip;

        @Schema(title = "Full instance details")
        private final Instance instance;
    }
}
