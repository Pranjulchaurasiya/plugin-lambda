# Kestra Lambda GPU Cloud Plugin

Kestra plugin for managing **Lambda GPU Cloud** (`cloud.lambda.ai`) resources from workflows.

> **Note:** `io.kestra.plugin.lambda` targets **Lambda GPU Cloud** (GPU instances, persistent filesystems, SSH keys, and GPU capacity). For AWS Lambda, use `io.kestra.plugin.aws.lambda` in `plugin-aws`.

## Sub-plugins

- **`instances`** (`Create`, `Get`, `List`, `Restart`, `Delete`)
- **`volumes`** (`Create`, `List`, `Delete`) — persistent NFS filesystems
- **`sshkeys`** (`List`, `Create`, `Delete`)
- **`gpu`** (`List`, `CapacityTrigger`)

## Build & Test

```bash
./gradlew lintPluginDocs test --console=plain
```
