# How to use the Lambda GPU Cloud plugin

The Lambda GPU Cloud plugin lets Kestra flows launch and manage on-demand GPU instances, persistent filesystems and SSH keys on [Lambda Cloud](https://cloud.lambda.ai), and start a flow when GPU capacity becomes available.

> **Note:** `io.kestra.plugin.lambda` targets **Lambda GPU Cloud** (`cloud.lambda.ai`), not AWS Lambda. For AWS Lambda, use `io.kestra.plugin.aws.lambda`.

## Authentication

Every task and the trigger take an `apiKey`. Create a key in the Lambda Cloud dashboard, store it as a [Kestra secret](https://kestra.io/docs/concepts/secret) and reference it with `{{ secret('LAMBDA_API_KEY') }}`.

To avoid repeating it on every task, set it once with [plugin defaults](https://kestra.io/docs/workflow-components/plugin-defaults):

```yaml
pluginDefaults:
  - type: io.kestra.plugin.lambda
    values:
      apiKey: "{{ secret('LAMBDA_API_KEY') }}"
```

`apiUrl` defaults to `https://cloud.lambda.ai/api/v1`. Only https URLs on `lambda.ai` are accepted.

To point the plugin at a mock or proxy endpoint, an operator can lift this check by setting `allowCustomApiUrl: true` under `kestra.plugins.configurations` in the Kestra configuration, with one entry per task or trigger type. Flows cannot set it.

```yaml
kestra:
  plugins:
    configurations:
      - type: io.kestra.plugin.lambda.instances.Create
        values:
          allowCustomApiUrl: true
```

## Tasks

### Instances (`io.kestra.plugin.lambda.instances`)

- `Create` launches GPU instances.
  - Required: `instanceType` (e.g. `gpu_1x_h100_pcie`), `region` (e.g. `us-west-1`), `sshKeyNames`.
  - Optional: `name`, `filesystems`, `quantity` (1 to 8, default 1), `waitForStatus` (e.g. `active`), `pollInterval` (default `PT5S`, minimum `PT1S`), `waitTimeout` (default `PT10M`).
  - Outputs: `id`, `instanceIds`, `status`, `ip`.
- `Get` returns `id`, `status` and `ip` for one `instanceId`.
- `List` returns all instances.
- `Restart` restarts one `instanceId`.
- `Delete` terminates one `instanceId`.

### Volumes (`io.kestra.plugin.lambda.volumes`)

- `Create` creates a persistent NFS filesystem. Required: `name`, `region`.
- `List` returns all filesystems.
- `Delete` deletes one `filesystemId`. The filesystem must not be mounted on a running instance.

### SSH keys (`io.kestra.plugin.lambda.sshkeys`)

- `Create` registers an existing public key. Required: `name`, `publicKey`.
- `List` returns all registered keys.
- `Delete` deletes one `sshKeyId`.

### GPU types (`io.kestra.plugin.lambda.gpu`)

- `List` returns instance types with pricing and the regions that have capacity. Set `onlyAvailable: true` to keep only types with capacity somewhere.

## Triggers

`io.kestra.plugin.lambda.gpu.CapacityTrigger` polls the instance types every `interval` (default `PT2M`) and starts an execution when `instanceType` gets capacity in a region it did not have capacity in on the previous poll.

- Required: `instanceType`.
- Optional: `regions` to only watch some regions, `interval`.
- Outputs: `{{ trigger.instanceType }}`, `{{ trigger.regions }}`, `{{ trigger.priceCentsPerHour }}`.

The last seen regions are kept in the namespace KV store, so the trigger fires once per new region, not on every poll.

## Things to know

- GPU instances bill until they are terminated. Put an `instances.Delete` task in the flow's `finally` block, using `{{ outputs.<create task id>.id }}`.
- If `Create` fails while waiting for `waitForStatus` (timeout, `terminated` status, API error) or the execution is killed, it terminates the instances it launched and puts their IDs in the error message.
- `sshkeys.Create` does not generate key pairs. Generate the key outside Kestra and keep the private key in your own secret store.
