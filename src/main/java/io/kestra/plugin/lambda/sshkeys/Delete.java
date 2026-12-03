package io.kestra.plugin.lambda.sshkeys;

import io.kestra.core.models.annotations.Example;
import io.kestra.core.models.annotations.Plugin;
import io.kestra.core.models.annotations.PluginProperty;
import io.kestra.core.models.property.Property;
import io.kestra.core.models.tasks.RunnableTask;
import io.kestra.core.models.tasks.VoidOutput;
import io.kestra.core.runners.RunContext;
import io.kestra.plugin.lambda.AbstractLambdaTask;
import io.kestra.plugin.lambda.LambdaClient;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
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
    title = "Delete a Lambda GPU Cloud SSH key",
    description = """
        Removes an SSH key from the Lambda Cloud account by ID.
        """
)
@Plugin(
    examples = {
        @Example(
            title = "Delete an SSH key",
            full = true,
            code = """
                id: lambda_delete_ssh_key
                namespace: company.team

                tasks:
                  - id: delete_key
                    type: io.kestra.plugin.lambda.sshkeys.Delete
                    apiKey: "{{ secret('LAMBDA_API_KEY') }}"
                    sshKeyId: "ssh-key-id"
                """
        )
    }
)
public class Delete extends AbstractLambdaTask implements RunnableTask<VoidOutput> {
    @NotNull
    @PluginProperty(group = "main")
    @Schema(
        title = "SSH key ID",
        description = """
            The unique identifier of the SSH key to delete.
            """
    )
    private Property<String> sshKeyId;

    @Override
    public VoidOutput run(RunContext runContext) throws Exception {
        String renderedKeyId = runContext.render(this.sshKeyId).as(String.class).orElseThrow();
        try (LambdaClient client = createClient(runContext)) {
            client.deleteSshKey(renderedKeyId);
            runContext.logger().info("Deleted Lambda SSH key {}", renderedKeyId);
            return null;
        }
    }
}
