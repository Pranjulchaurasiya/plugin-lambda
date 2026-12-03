package io.kestra.plugin.lambda;

import io.kestra.core.exceptions.IllegalVariableEvaluationException;
import io.kestra.core.models.annotations.PluginProperty;
import io.kestra.core.models.property.Property;
import io.kestra.core.models.tasks.Task;
import io.kestra.core.runners.RunContext;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.ToString;
import lombok.experimental.SuperBuilder;

/**
 * Shared base task providing Lambda GPU Cloud API authentication and client construction.
 */
@SuperBuilder
@ToString
@EqualsAndHashCode
@Getter
@NoArgsConstructor
public abstract class AbstractLambdaTask extends Task {
    @NotNull
    @ToString.Exclude
    @EqualsAndHashCode.Exclude
    @PluginProperty(group = "connection", secret = true)
    @Schema(
        title = "Lambda Cloud API key",
        description = """
            The API key used to authenticate against the Lambda GPU Cloud REST API.
            """
    )
    private Property<String> apiKey;

    @Builder.Default
    @PluginProperty(group = "connection")
    @Schema(
        title = "Lambda Cloud API base URL",
        description = """
            Base URL for the Lambda Cloud REST API v1. Override only when targeting a mock or custom endpoint.
            """
    )
    private Property<String> apiUrl = Property.ofValue(LambdaClient.DEFAULT_API_URL);

    protected LambdaClient createClient(RunContext runContext) throws IllegalVariableEvaluationException {
        String renderedKey = runContext.render(this.apiKey).as(String.class).orElseThrow();
        String renderedUrl = runContext.render(this.apiUrl).as(String.class).orElse(LambdaClient.DEFAULT_API_URL);
        return new LambdaClient(runContext, renderedUrl, renderedKey);
    }
}
