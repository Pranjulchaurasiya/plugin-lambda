package io.kestra.plugin.lambda.volumes;

import io.kestra.core.models.annotations.Example;
import io.kestra.core.models.annotations.Plugin;
import io.kestra.core.models.annotations.PluginProperty;
import io.kestra.core.models.property.Property;
import io.kestra.core.models.tasks.RunnableTask;
import io.kestra.core.runners.RunContext;
import io.kestra.plugin.lambda.AbstractLambdaTask;
import io.kestra.plugin.lambda.models.LambdaModels.CreateFilesystemRequest;
import io.kestra.plugin.lambda.models.LambdaModels.Filesystem;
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
    title = "Create a Lambda GPU Cloud filesystem",
    description = """
        Creates a persistent NFS filesystem in the specified Lambda Cloud region.
        """
)
@Plugin(
    examples = {
        @Example(
            title = "Create a persistent filesystem",
            full = true,
            code = """
                id: lambda_create_filesystem
                namespace: company.team

                tasks:
                  - id: create_fs
                    type: io.kestra.plugin.lambda.volumes.Create
                    apiKey: "{{ secret('LAMBDA_API_KEY') }}"
                    name: shared-datasets
                    region: us-west-1
                """
        )
    }
)
public class Create extends AbstractLambdaTask implements RunnableTask<Create.Output> {
    @NotNull
    @PluginProperty(group = "main")
    @Schema(
        title = "Filesystem name",
        description = """
            The unique name for the persistent filesystem.
            """
    )
    private Property<String> name;

    @NotNull
    @PluginProperty(group = "main")
    @Schema(
        title = "Region name",
        description = """
            Target Lambda Cloud region code (e.g., `us-west-1`).
            """
    )
    private Property<String> region;

    @Override
    public Output run(RunContext runContext) throws Exception {
        var rName = renderRequired(runContext, this.name, "name");
        var rRegion = renderRequired(runContext, this.region, "region");

        try (var client = createClient(runContext)) {
            var fs = client.createFilesystem(
                CreateFilesystemRequest.builder()
                    .name(rName)
                    .region(rRegion)
                    .build()
            );
            runContext.logger().info("Created Lambda filesystem '{}' ({})", fs.getName(), fs.getId());
            return Output.builder()
                .id(fs.getId())
                .filesystem(fs)
                .build();
        }
    }

    @Builder
    @Getter
    public static class Output implements io.kestra.core.models.tasks.Output {
        @Schema(title = "Created filesystem ID")
        private final String id;

        @Schema(title = "Created filesystem details")
        private final Filesystem filesystem;
    }
}
