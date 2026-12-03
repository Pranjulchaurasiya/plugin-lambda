## Lambda GPU Cloud

Kestra's Lambda GPU Cloud plugin allows you to provision and manage on-demand GPU instances, persistent filesystems, SSH keys, and GPU capacity triggers directly from your Kestra flows.

> **Note:** `io.kestra.plugin.lambda` targets **Lambda GPU Cloud** (`cloud.lambda.ai`), not AWS Lambda. For AWS Lambda, use `io.kestra.plugin.aws.lambda`.

### Authentication

Provide your Lambda Cloud API key via the `apiKey` property (recommended via Kestra secrets: `{{ secret('LAMBDA_API_KEY') }}`).

### Available Capabilities

- **Instances (`io.kestra.plugin.lambda.instances`):** Launch (`Create` with optional `waitForStatus`), inspect (`Get`, `List`), `Restart`, and terminate (`Delete`) GPU instances.
- **Volumes (`io.kestra.plugin.lambda.volumes`):** Create, list, and delete persistent NFS filesystems.
- **SSH Keys (`io.kestra.plugin.lambda.sshkeys`):** List, register or generate (`Create`), and delete SSH keys.
- **GPU Capacity (`io.kestra.plugin.lambda.gpu`):** List available GPU instance types with pricing and regions (`List`), or react when capacity becomes available (`CapacityTrigger`).
