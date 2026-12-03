# Kestra Lambda GPU Cloud Plugin

## What

- Provides Kestra plugin tasks and triggers under `io.kestra.plugin.lambda` for **Lambda GPU Cloud** (`cloud.lambda.ai`).
- Sub-packages:
  - `instances`: `Create`, `Get`, `List`, `Restart`, `Delete`
  - `volumes`: `Create`, `List`, `Delete` (persistent NFS filesystems)
  - `sshkeys`: `Create`, `List`, `Delete`
  - `gpu`: `List`, `CapacityTrigger`

> Note: `io.kestra.plugin.lambda` targets Lambda GPU Cloud. For AWS Lambda, use `io.kestra.plugin.aws.lambda` in `plugin-aws`.

## Why

- Enables Kestra workflows to provision, inspect, restart, and terminate GPU instances, manage persistent filesystems and SSH keys, and react to GPU capacity availability via `CapacityTrigger`.

## How

### Architecture

Single-module Kestra plugin using Kestra's `io.kestra.core.http.client.HttpClient` via `LambdaClient` and `AbstractLambdaTask`, with Jackson DTOs in `io.kestra.plugin.lambda.models.LambdaModels`.

Source packages under `io.kestra.plugin.lambda`:

- `gpu`
- `instances`
- `models`
- `sshkeys`
- `volumes`

### Key Classes

- `io.kestra.plugin.lambda.AbstractLambdaTask` — base task with `apiKey` (secret), `apiUrl`, and shared client factory.
- `io.kestra.plugin.lambda.LambdaClient` — authenticated HTTP client for the Lambda Cloud REST API (`/api/v1/...`).
- `io.kestra.plugin.lambda.gpu.CapacityTrigger` — polling trigger (`PollingTriggerInterface`) for GPU instance type availability.

### Project Structure

```
plugin-lambda/
├── src/main/java/io/kestra/plugin/lambda/
├── src/main/resources/
│   ├── doc/io.kestra.plugin.lambda.md
│   ├── icons/
│   └── metadata/
├── src/test/java/io/kestra/plugin/lambda/
├── build.gradle
└── README.md
```

## Build & Test

All unit tests run hermetically offline using WireMock (`@KestraTest` + `WireMockRuntimeInfo`).

```bash
./gradlew lintPluginDocs test shadowJar --console=plain
```

## Local Rules

- Keep all credentials (`apiKey`) annotated with `@ToString.Exclude`, `@EqualsAndHashCode.Exclude`, and `@PluginProperty(group = "connection", secret = true)`.
- Declare dynamic task/trigger properties as `Property<T>` and render via `runContext.render(...)`.
- Use text blocks (`"""..."""`) for `@Schema(description = ...)` annotations and keep `lintPluginDocs` passing with 0 errors.

## References

- https://kestra.io/docs/plugin-developer-guide
- https://kestra.io/docs/plugin-developer-guide/contribution-guidelines
