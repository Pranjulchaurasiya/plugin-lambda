package io.kestra.plugin.lambda;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.kestra.core.exceptions.IllegalVariableEvaluationException;
import io.kestra.core.http.HttpRequest;
import io.kestra.core.http.client.HttpClient;
import io.kestra.core.http.client.HttpClientException;
import io.kestra.core.http.client.HttpClientResponseException;
import io.kestra.core.http.client.configurations.HttpConfiguration;
import io.kestra.core.runners.RunContext;
import io.kestra.core.serializers.JacksonMapper;
import io.kestra.plugin.lambda.models.LambdaModels.*;

import java.io.Closeable;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public class LambdaClient implements Closeable {
    public static final String DEFAULT_API_URL = "https://cloud.lambda.ai/api/v1";

    // Plugin configuration key (kestra.plugins.configurations, set by the operator, never by flows)
    // that lifts the apiUrl restriction, for mocks and tests
    static final String ALLOW_CUSTOM_API_URL_CONFIG = "allowCustomApiUrl";

    private static final ObjectMapper MAPPER = JacksonMapper.ofJson();

    private final HttpClient httpClient;
    private final String baseUrl;
    private final String apiKey;

    public LambdaClient(RunContext runContext, String apiUrl, String apiKey) throws IllegalVariableEvaluationException {
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalArgumentException("apiKey is required: set it to {{ secret('LAMBDA_API_KEY') }}");
        }
        var normalizedBase = (apiUrl == null || apiUrl.isBlank() ? DEFAULT_API_URL : apiUrl.trim())
            .replaceAll("/+$", "");
        var allowCustom = runContext.<Object>pluginConfiguration(ALLOW_CUSTOM_API_URL_CONFIG)
            .map(value -> Boolean.parseBoolean(value.toString()))
            .orElse(false);
        validateApiUrl(normalizedBase, allowCustom);
        this.baseUrl = normalizedBase;
        this.apiKey = apiKey;
        this.httpClient = HttpClient.builder()
            .runContext(runContext)
            .configuration(HttpConfiguration.builder().build())
            .build();
    }

    // The API key is sent to apiUrl and flows can set it, so only https on lambda.ai is accepted
    // unless the operator opts in with the allowCustomApiUrl plugin configuration.
    static void validateApiUrl(String apiUrl, boolean allowCustom) {
        if (allowCustom) {
            return;
        }
        URI uri;
        try {
            uri = URI.create(apiUrl);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Lambda Cloud apiUrl is not a valid URL");
        }
        var host = uri.getHost();
        var ok = "https".equalsIgnoreCase(uri.getScheme())
            && uri.getUserInfo() == null
            && host != null
            && (host.equalsIgnoreCase("lambda.ai") || host.toLowerCase().endsWith(".lambda.ai"));
        if (!ok) {
            throw new IllegalArgumentException("Lambda Cloud apiUrl must be an https URL on lambda.ai (default " + DEFAULT_API_URL + ")");
        }
    }

    public List<String> launchInstance(LaunchRequest request) throws IOException, HttpClientException, IllegalVariableEvaluationException {
        var data = executeJson("POST", "/instance-operations/launch", request).path("data");
        if (data.has("instance_ids") && data.get("instance_ids").isArray()) {
            return MAPPER.convertValue(data.get("instance_ids"), new TypeReference<>() {});
        }
        if (data.has("id") && data.get("id").isTextual()) {
            return List.of(data.get("id").asText());
        }
        throw new IllegalStateException("Unexpected Lambda launch response: missing 'data.instance_ids'");
    }

    public Instance getInstance(String instanceId) throws IOException, HttpClientException, IllegalVariableEvaluationException {
        var data = executeJson("GET", "/instances/" + encodePathSegment(instanceId, "instanceId"), null).path("data");
        if (data.isMissingNode() || data.isNull()) {
            throw new IllegalStateException("Unexpected Lambda getInstance response: missing 'data'");
        }
        return MAPPER.treeToValue(data, Instance.class);
    }

    // Like getInstance, but an instance that is not (yet) visible returns empty instead of failing
    public Optional<Instance> findInstance(String instanceId) throws IOException, HttpClientException, IllegalVariableEvaluationException {
        try {
            return Optional.of(getInstance(instanceId));
        } catch (LambdaApiException e) {
            if (e.isNotFound()) {
                return Optional.empty();
            }
            throw e;
        }
    }

    public List<Instance> listInstances() throws IOException, HttpClientException, IllegalVariableEvaluationException {
        var data = executeJson("GET", "/instances", null).path("data");
        if (!data.isArray()) {
            return List.of();
        }
        return MAPPER.convertValue(data, new TypeReference<>() {});
    }

    public List<Instance> restartInstances(List<String> instanceIds) throws IOException, HttpClientException, IllegalVariableEvaluationException {
        var data = executeJson("POST", "/instance-operations/restart", Map.of("instance_ids", instanceIds))
            .path("data")
            .path("restarted_instances");
        if (!data.isArray()) {
            return List.of();
        }
        return MAPPER.convertValue(data, new TypeReference<>() {});
    }

    public List<Instance> terminateInstances(List<String> instanceIds) throws IOException, HttpClientException, IllegalVariableEvaluationException {
        var data = executeJson("POST", "/instance-operations/terminate", Map.of("instance_ids", instanceIds))
            .path("data")
            .path("terminated_instances");
        if (!data.isArray()) {
            return List.of();
        }
        return MAPPER.convertValue(data, new TypeReference<>() {});
    }

    // Paths follow the Lambda Cloud OpenAPI spec (v1.10.0): GET/POST /filesystems and DELETE /filesystems/{id}.
    // The hyphenated GET /file-systems is deprecated there in favor of GET /filesystems.
    public Filesystem createFilesystem(CreateFilesystemRequest request) throws IOException, HttpClientException, IllegalVariableEvaluationException {
        var data = executeJson("POST", "/filesystems", request).path("data");
        if (data.isMissingNode() || data.isNull()) {
            throw new IllegalStateException("Unexpected Lambda createFilesystem response: missing 'data'");
        }
        return MAPPER.treeToValue(data, Filesystem.class);
    }

    public List<Filesystem> listFilesystems() throws IOException, HttpClientException, IllegalVariableEvaluationException {
        var data = executeJson("GET", "/filesystems", null).path("data");
        if (!data.isArray()) {
            return List.of();
        }
        return MAPPER.convertValue(data, new TypeReference<>() {});
    }

    public void deleteFilesystem(String filesystemId) throws IOException, HttpClientException, IllegalVariableEvaluationException {
        executeJson("DELETE", "/filesystems/" + encodePathSegment(filesystemId, "filesystemId"), null);
    }

    public List<SshKey> listSshKeys() throws IOException, HttpClientException, IllegalVariableEvaluationException {
        var data = executeJson("GET", "/ssh-keys", null).path("data");
        if (!data.isArray()) {
            return List.of();
        }
        return MAPPER.convertValue(data, new TypeReference<>() {});
    }

    public SshKey createSshKey(CreateSshKeyRequest request) throws IOException, HttpClientException, IllegalVariableEvaluationException {
        var data = executeJson("POST", "/ssh-keys", request).path("data");
        if (data.isMissingNode() || data.isNull()) {
            throw new IllegalStateException("Unexpected Lambda createSshKey response: missing 'data'");
        }
        return MAPPER.treeToValue(data, SshKey.class);
    }

    public void deleteSshKey(String sshKeyId) throws IOException, HttpClientException, IllegalVariableEvaluationException {
        executeJson("DELETE", "/ssh-keys/" + encodePathSegment(sshKeyId, "sshKeyId"), null);
    }

    public List<InstanceTypeAvailability> listInstanceTypes() throws IOException, HttpClientException, IllegalVariableEvaluationException {
        var data = executeJson("GET", "/instance-types", null).path("data");
        var results = new ArrayList<InstanceTypeAvailability>();
        if (data.isArray()) {
            for (var item : data) {
                results.add(MAPPER.treeToValue(item, InstanceTypeAvailability.class));
            }
        } else if (data.isObject()) {
            // Lambda Cloud /api/v1/instance-types returns an object keyed by instance type name
            data.fields().forEachRemaining(entry -> {
                try {
                    results.add(MAPPER.treeToValue(entry.getValue(), InstanceTypeAvailability.class));
                } catch (IOException e) {
                    throw new IllegalStateException("Failed to deserialize instance type '" + entry.getKey() + "'", e);
                }
            });
        }
        return results;
    }

    private JsonNode executeJson(String method, String path, Object body)
        throws IOException, HttpClientException, IllegalVariableEvaluationException {
        var builder = HttpRequest.builder()
            .method(method)
            .uri(URI.create(baseUrl + path))
            .addHeader("Authorization", "Bearer " + apiKey)
            .addHeader("Accept", "application/json");

        if (body != null) {
            var jsonBytes = MAPPER.writeValueAsBytes(body);
            builder.addHeader("Content-Type", "application/json");
            builder.body(HttpRequest.ByteArrayRequestBody.builder().content(jsonBytes).build());
        }

        try {
            var response = httpClient.request(builder.build(), String.class);
            var rawBody = response.getBody();
            if (rawBody == null || rawBody.isBlank()) {
                return MAPPER.createObjectNode();
            }
            return MAPPER.readTree(rawBody);
        } catch (HttpClientResponseException e) {
            throw translateHttpException(e);
        }
    }

    private LambdaApiException translateHttpException(HttpClientResponseException e) {
        var response = e.getResponse();
        var statusCode = response != null && response.getStatus() != null ? response.getStatus().getCode() : 0;
        var errorBody = switch (response != null ? response.getBody() : null) {
            case byte[] bytes -> new String(bytes, StandardCharsets.UTF_8);
            case Object obj -> obj.toString();
            case null -> "";
        };

        var message = switch (statusCode) {
            case 401, 403 -> "Lambda Cloud authentication/authorization failed (HTTP " + statusCode + "). Response: " + errorBody;
            case 400, 404 -> "Lambda Cloud invalid request or resource not found (HTTP " + statusCode + "). Response: " + errorBody;
            case 409 -> "Lambda Cloud conflict (HTTP 409). Response: " + errorBody;
            case 429 -> "Lambda Cloud rate limit exceeded (HTTP 429). Response: " + errorBody;
            default -> "Lambda Cloud HTTP error (HTTP " + statusCode + "): " + e.getMessage()
                + (errorBody.isEmpty() ? "" : " | Response Body: " + errorBody);
        };
        return new LambdaApiException(statusCode, message, e);
    }

    private static String encodePathSegment(String value, String fieldName) {
        if (value == null || value.isBlank() || value.contains("..") || value.contains("/") || value.contains("\\")) {
            throw new IllegalArgumentException("Invalid " + fieldName + ": must be a non-blank single path segment");
        }
        return URLEncoder.encode(value.trim(), StandardCharsets.UTF_8).replace("+", "%20");
    }

    @Override
    public void close() throws IOException {
        if (httpClient != null) {
            httpClient.close();
        }
    }
}
