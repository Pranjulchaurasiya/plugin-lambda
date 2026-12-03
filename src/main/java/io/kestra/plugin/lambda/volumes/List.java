package io.kestra.plugin.lambda.volumes;

import io.kestra.core.models.annotations.Example;
import io.kestra.core.models.annotations.Plugin;
import io.kestra.core.models.tasks.RunnableTask;
import io.kestra.core.runners.RunContext;
import io.kestra.plugin.lambda.AbstractLambdaTask;
import io.kestra.plugin.lambda.LambdaClient;
import io.kestra.plugin.lambda.models.LambdaModels.Filesystem;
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
    title = "List Lambda GPU Cloud filesystems",
    description = """
        Lists all persistent filesystems in the Lambda Cloud account.
        """
)
@Plugin(
    examples = {
        @Example(
            title = "List persistent filesystems",
            full = true,
            code = """
                id: lambda_list_filesystems
                namespace: company.team

                tasks:
                  - id: list_fs
                    type: io.kestra.plugin.lambda.volumes.List
                    apiKey: "{{ secret('LAMBDA_API_KEY') }}"
                """
        )
    }
)
public class List extends AbstractLambdaTask implements RunnableTask<List.Output> {
    @Override
    public Output run(RunContext runContext) throws Exception {
        try (LambdaClient client = createClient(runContext)) {
            java.util.List<Filesystem> filesystems = client.listFilesystems();
            return Output.builder()
                .filesystems(filesystems)
                .size(filesystems.size())
                .build();
        }
    }

    @Builder
    @Getter
    public static class Output implements io.kestra.core.models.tasks.Output {
        @Schema(title = "Filesystems in the account")
        private final java.util.List<Filesystem> filesystems;

        @Schema(title = "Total number of filesystems")
        private final Integer size;
    }
}
