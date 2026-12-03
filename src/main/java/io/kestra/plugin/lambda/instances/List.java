package io.kestra.plugin.lambda.instances;

import io.kestra.core.models.annotations.Example;
import io.kestra.core.models.annotations.Plugin;
import io.kestra.core.models.tasks.RunnableTask;
import io.kestra.core.runners.RunContext;
import io.kestra.plugin.lambda.AbstractLambdaTask;
import io.kestra.plugin.lambda.LambdaClient;
import io.kestra.plugin.lambda.models.LambdaModels.Instance;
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
    title = "List Lambda GPU Cloud instances",
    description = """
        Lists all active instances associated with the Lambda Cloud account.
        """
)
@Plugin(
    examples = {
        @Example(
            title = "List active Lambda instances",
            full = true,
            code = """
                id: lambda_list_instances
                namespace: company.team

                tasks:
                  - id: list_instances
                    type: io.kestra.plugin.lambda.instances.List
                    apiKey: "{{ secret('LAMBDA_API_KEY') }}"
                """
        )
    }
)
public class List extends AbstractLambdaTask implements RunnableTask<List.Output> {
    @Override
    public Output run(RunContext runContext) throws Exception {
        try (LambdaClient client = createClient(runContext)) {
            java.util.List<Instance> instances = client.listInstances();
            return Output.builder()
                .instances(instances)
                .size(instances.size())
                .build();
        }
    }

    @Builder
    @Getter
    public static class Output implements io.kestra.core.models.tasks.Output {
        @Schema(title = "Active instances")
        private final java.util.List<Instance> instances;

        @Schema(title = "Total number of instances returned")
        private final Integer size;
    }
}
