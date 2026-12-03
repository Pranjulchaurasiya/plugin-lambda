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
            Store it as a secret and reference it with `{{ secret('LAMBDA_API_KEY') }}`.
            """
    )
    private Property<String> apiKey;

    @Builder.Default
    @PluginProperty(group = "connection")
    @Schema(
        title = "Lambda Cloud API base URL",
        description = """
            Base URL for the Lambda Cloud REST API v1. Defaults to `https://cloud.lambda.ai/api/v1`.
            Only https URLs on lambda.ai are accepted.
            """
    )
    private Property<String> apiUrl = Property.ofValue(LambdaClient.DEFAULT_API_URL);

    protected LambdaClient createClient(RunContext runContext) throws IllegalVariableEvaluationException {
        var rApiKey = renderRequired(runContext, this.apiKey, "apiKey");
        var rApiUrl = runContext.render(this.apiUrl).as(String.class).orElse(LambdaClient.DEFAULT_API_URL);
        return new LambdaClient(runContext, rApiUrl, rApiKey);
    }

    public static String renderRequired(RunContext runContext, Property<String> property, String name)
        throws IllegalVariableEvaluationException {
        return runContext.render(property).as(String.class)
            .filter(value -> !value.isBlank())
            .orElseThrow(() -> new IllegalArgumentException(name + " is required and rendered to an empty value"));
    }
}
