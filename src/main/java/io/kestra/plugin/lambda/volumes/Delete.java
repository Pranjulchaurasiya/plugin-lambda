package io.kestra.plugin.lambda.volumes;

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
    title = "Delete a Lambda GPU Cloud filesystem",
    description = """
        Permanently deletes a persistent Lambda Cloud filesystem by ID.
        """
)
@Plugin(
    examples = {
        @Example(
            title = "Delete a persistent filesystem",
            full = true,
            code = """
                id: lambda_delete_filesystem
                namespace: company.team

                tasks:
                  - id: delete_fs
                    type: io.kestra.plugin.lambda.volumes.Delete
                    apiKey: "{{ secret('LAMBDA_API_KEY') }}"
                    filesystemId: "398578a2336b49079e74043f0bd2cfe8"
                """
        )
    }
)
public class Delete extends AbstractLambdaTask implements RunnableTask<VoidOutput> {
    @NotNull
    @PluginProperty(group = "main")
    @Schema(
        title = "Filesystem ID",
        description = """
            The unique identifier of the filesystem to delete.
            """
    )
    private Property<String> filesystemId;

    @Override
    public VoidOutput run(RunContext runContext) throws Exception {
        String renderedFilesystemId = runContext.render(this.filesystemId).as(String.class).orElseThrow();
        try (LambdaClient client = createClient(runContext)) {
            client.deleteFilesystem(renderedFilesystemId);
            runContext.logger().info("Deleted Lambda filesystem {}", renderedFilesystemId);
            return null;
        }
    }
}
