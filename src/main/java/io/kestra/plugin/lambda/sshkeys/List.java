package io.kestra.plugin.lambda.sshkeys;

import io.kestra.core.models.annotations.Example;
import io.kestra.core.models.annotations.Plugin;
import io.kestra.core.models.tasks.RunnableTask;
import io.kestra.core.runners.RunContext;
import io.kestra.plugin.lambda.AbstractLambdaTask;
import io.kestra.plugin.lambda.LambdaClient;
import io.kestra.plugin.lambda.models.LambdaModels.SshKey;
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
    title = "List Lambda GPU Cloud SSH keys",
    description = """
        Lists all SSH public keys registered in the Lambda Cloud account.
        """
)
@Plugin(
    examples = {
        @Example(
            title = "List registered SSH keys",
            full = true,
            code = """
                id: lambda_list_ssh_keys
                namespace: company.team

                tasks:
                  - id: list_keys
                    type: io.kestra.plugin.lambda.sshkeys.List
                    apiKey: "{{ secret('LAMBDA_API_KEY') }}"
                """
        )
    }
)
public class List extends AbstractLambdaTask implements RunnableTask<List.Output> {
    @Override
    public Output run(RunContext runContext) throws Exception {
        try (LambdaClient client = createClient(runContext)) {
            java.util.List<SshKey> sshKeys = client.listSshKeys();
            return Output.builder()
                .sshKeys(sshKeys)
                .size(sshKeys.size())
                .build();
        }
    }

    @Builder
    @Getter
    public static class Output implements io.kestra.core.models.tasks.Output {
        @Schema(title = "Registered SSH keys")
        private final java.util.List<SshKey> sshKeys;

        @Schema(title = "Total number of SSH keys")
        private final Integer size;
    }
}
