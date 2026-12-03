package io.kestra.plugin.lambda.sshkeys;

import io.kestra.core.models.annotations.Example;
import io.kestra.core.models.annotations.Plugin;
import io.kestra.core.models.annotations.PluginProperty;
import io.kestra.core.models.property.Property;
import io.kestra.core.models.tasks.RunnableTask;
import io.kestra.core.runners.RunContext;
import io.kestra.plugin.lambda.AbstractLambdaTask;
import io.kestra.plugin.lambda.LambdaClient;
import io.kestra.plugin.lambda.models.LambdaModels.CreateSshKeyRequest;
import io.kestra.plugin.lambda.models.LambdaModels.SshKey;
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
    title = "Create or register a Lambda GPU Cloud SSH key",
    description = """
        Registers an existing OpenSSH public key or generates a new SSH key pair when `publicKey` is omitted.
        """
)
@Plugin(
    examples = {
        @Example(
            title = "Register an SSH public key",
            full = true,
            code = """
                id: lambda_create_ssh_key
                namespace: company.team

                tasks:
                  - id: create_key
                    type: io.kestra.plugin.lambda.sshkeys.Create
                    apiKey: "{{ secret('LAMBDA_API_KEY') }}"
                    name: ci-key
                    publicKey: "{{ secret('LAMBDA_SSH_PUBLIC_KEY') }}"
                """
        )
    }
)
public class Create extends AbstractLambdaTask implements RunnableTask<Create.Output> {
    @NotNull
    @PluginProperty(group = "main")
    @Schema(
        title = "SSH key name",
        description = """
            Unique name for the SSH key in Lambda Cloud.
            """
    )
    private Property<String> name;

    @PluginProperty(group = "advanced")
    @Schema(
        title = "OpenSSH public key",
        description = """
            Optional OpenSSH public key string. Leave empty to let Lambda generate a new key pair.
            """
    )
    private Property<String> publicKey;

    @Override
    public Output run(RunContext runContext) throws Exception {
        String renderedName = runContext.render(this.name).as(String.class).orElseThrow();
        String renderedPublicKey = this.publicKey != null
            ? runContext.render(this.publicKey).as(String.class).orElse(null)
            : null;
        if (renderedPublicKey != null && renderedPublicKey.isBlank()) {
            renderedPublicKey = null;
        }

        try (LambdaClient client = createClient(runContext)) {
            SshKey created = client.createSshKey(
                CreateSshKeyRequest.builder()
                    .name(renderedName)
                    .publicKey(renderedPublicKey)
                    .build()
            );
            runContext.logger().info("Created Lambda SSH key '{}' ({})", created.getName(), created.getId());
            return Output.builder()
                .id(created.getId())
                .name(created.getName())
                .publicKey(created.getPublicKey())
                .privateKey(created.getPrivateKey())
                .build();
        }
    }

    @Builder
    @ToString
    @EqualsAndHashCode
    @Getter
    public static class Output implements io.kestra.core.models.tasks.Output {
        @Schema(title = "SSH key ID")
        private final String id;

        @Schema(title = "SSH key name")
        private final String name;

        @Schema(title = "OpenSSH public key")
        private final String publicKey;

        @ToString.Exclude
        @EqualsAndHashCode.Exclude
        @Schema(title = "Generated private key (populated only when `publicKey` was omitted)")
        private final String privateKey;
    }
}
