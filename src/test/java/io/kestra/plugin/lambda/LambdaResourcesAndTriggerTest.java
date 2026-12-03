package io.kestra.plugin.lambda;

import com.github.tomakehurst.wiremock.junit5.WireMockRuntimeInfo;
import com.github.tomakehurst.wiremock.junit5.WireMockTest;
import com.github.tomakehurst.wiremock.stubbing.Scenario;
import io.kestra.core.junit.annotations.KestraTest;
import io.kestra.core.models.conditions.ConditionContext;
import io.kestra.core.models.flows.Flow;
import io.kestra.core.models.property.Property;
import io.kestra.core.models.tasks.Output;
import io.kestra.core.models.tasks.RunnableTask;
import io.kestra.core.models.tasks.Task;
import io.kestra.core.models.triggers.TriggerContext;
import io.kestra.core.runners.RunContextFactory;
import io.kestra.core.utils.IdUtils;
import io.kestra.core.utils.TestsUtils;
import io.kestra.plugin.lambda.gpu.CapacityTrigger;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@KestraTest
@WireMockTest
class LambdaResourcesAndTriggerTest {
    @Inject
    private RunContextFactory runContextFactory;

    private String apiUrl;

    @BeforeEach
    void setUp(WireMockRuntimeInfo wmRuntimeInfo) {
        this.apiUrl = wmRuntimeInfo.getHttpBaseUrl() + "/api/v1";
    }

    private <T extends Task & RunnableTask<O>, O extends Output> O runTask(T task) throws Exception {
        return task.run(TestsUtils.mockRunContext(runContextFactory, task, Map.of()));
    }

    @Test
    void testVolumesCreateListDelete() throws Exception {
        stubFor(post(urlEqualTo("/api/v1/filesystems"))
            .willReturn(aResponse()
                .withStatus(200)
                .withHeader("Content-Type", "application/json")
                .withBody("""
                    {
                      "data": {
                        "id": "fs-123",
                        "name": "shared-datasets",
                        "mount_point": "/lambda/nfs/shared-datasets",
                        "is_in_use": false,
                        "region": {"name": "us-west-1", "description": "California, US"}
                      }
                    }
                    """)));

        stubFor(get(urlEqualTo("/api/v1/filesystems"))
            .willReturn(aResponse()
                .withStatus(200)
                .withHeader("Content-Type", "application/json")
                .withBody("""
                    {
                      "data": [
                        {"id": "fs-123", "name": "shared-datasets", "is_in_use": false}
                      ]
                    }
                    """)));

        stubFor(delete(urlEqualTo("/api/v1/filesystems/fs-123"))
            .willReturn(aResponse().withStatus(200).withBody("{}")));


        var created = runTask(io.kestra.plugin.lambda.volumes.Create.builder()
            .id("create_fs_" + IdUtils.create())
            .type(io.kestra.plugin.lambda.volumes.Create.class.getName())
            .apiKey(Property.ofValue("test-key"))
            .apiUrl(Property.ofValue(apiUrl))
            .name(Property.ofValue("shared-datasets"))
            .region(Property.ofValue("us-west-1"))
            .build());
        assertThat(created.getId(), is("fs-123"));
        assertThat(created.getFilesystem().getMountPoint(), is("/lambda/nfs/shared-datasets"));

        var listed = runTask(io.kestra.plugin.lambda.volumes.List.builder()
            .id("list_fs_" + IdUtils.create())
            .type(io.kestra.plugin.lambda.volumes.List.class.getName())
            .apiKey(Property.ofValue("test-key"))
            .apiUrl(Property.ofValue(apiUrl))
            .build());
        assertThat(listed.getSize(), is(1));

        runTask(io.kestra.plugin.lambda.volumes.Delete.builder()
            .id("del_fs_" + IdUtils.create())
            .type(io.kestra.plugin.lambda.volumes.Delete.class.getName())
            .apiKey(Property.ofValue("test-key"))
            .apiUrl(Property.ofValue(apiUrl))
            .filesystemId(Property.ofValue("fs-123"))
            .build());
        verify(deleteRequestedFor(urlEqualTo("/api/v1/filesystems/fs-123")));
    }

    @Test
    void testSshKeysListCreateDelete() throws Exception {
        stubFor(post(urlEqualTo("/api/v1/ssh-keys"))
            .willReturn(aResponse()
                .withStatus(200)
                .withHeader("Content-Type", "application/json")
                .withBody("""
                    {
                      "data": {
                        "id": "key-1",
                        "name": "ci-key",
                        "public_key": "ssh-ed25519 AAAA..."
                      }
                    }
                    """)));

        stubFor(get(urlEqualTo("/api/v1/ssh-keys"))
            .willReturn(aResponse()
                .withStatus(200)
                .withHeader("Content-Type", "application/json")
                .withBody("""
                    {
                      "data": [
                        {"id": "key-1", "name": "ci-key", "public_key": "ssh-ed25519 AAAA..."}
                      ]
                    }
                    """)));

        stubFor(delete(urlEqualTo("/api/v1/ssh-keys/key-1"))
            .willReturn(aResponse().withStatus(200).withBody("{}")));


        var created = runTask(io.kestra.plugin.lambda.sshkeys.Create.builder()
            .id("create_key_" + IdUtils.create())
            .type(io.kestra.plugin.lambda.sshkeys.Create.class.getName())
            .apiKey(Property.ofValue("test-key"))
            .apiUrl(Property.ofValue(apiUrl))
            .name(Property.ofValue("ci-key"))
            .publicKey(Property.ofValue("ssh-ed25519 AAAA..."))
            .build());
        assertThat(created.getId(), is("key-1"));

        var listed = runTask(io.kestra.plugin.lambda.sshkeys.List.builder()
            .id("list_keys_" + IdUtils.create())
            .type(io.kestra.plugin.lambda.sshkeys.List.class.getName())
            .apiKey(Property.ofValue("test-key"))
            .apiUrl(Property.ofValue(apiUrl))
            .build());
        assertThat(listed.getSize(), is(1));

        runTask(io.kestra.plugin.lambda.sshkeys.Delete.builder()
            .id("del_key_" + IdUtils.create())
            .type(io.kestra.plugin.lambda.sshkeys.Delete.class.getName())
            .apiKey(Property.ofValue("test-key"))
            .apiUrl(Property.ofValue(apiUrl))
            .sshKeyId(Property.ofValue("key-1"))
            .build());
        verify(deleteRequestedFor(urlEqualTo("/api/v1/ssh-keys/key-1")));
    }

    @Test
    void testGpuListFiltersOnlyAvailable() throws Exception {
        stubFor(get(urlEqualTo("/api/v1/instance-types"))
            .willReturn(aResponse()
                .withStatus(200)
                .withHeader("Content-Type", "application/json")
                .withBody("""
                    {
                      "data": {
                        "gpu_1x_h100_pcie": {
                          "instance_type": {
                            "name": "gpu_1x_h100_pcie",
                            "description": "1x H100 PCIe",
                            "price_cents_per_hour": 249,
                            "specs": {"vcpus": 26, "memory_gib": 200, "storage_gib": 900, "gpus": 1}
                          },
                          "regions_with_capacity_available": [
                            {"name": "us-west-1", "description": "California, US"}
                          ]
                        },
                        "gpu_1x_a10": {
                          "instance_type": {
                            "name": "gpu_1x_a10",
                            "description": "1x A10",
                            "price_cents_per_hour": 60
                          },
                          "regions_with_capacity_available": []
                        }
                      }
                    }
                    """)));


        var allOut = runTask(io.kestra.plugin.lambda.gpu.List.builder()
            .id("all_gpus_" + IdUtils.create())
            .type(io.kestra.plugin.lambda.gpu.List.class.getName())
            .apiKey(Property.ofValue("test-key"))
            .apiUrl(Property.ofValue(apiUrl))
            .onlyAvailable(Property.ofValue(false))
            .build());
        assertThat(allOut.getSize(), is(2));

        var availableOut = runTask(io.kestra.plugin.lambda.gpu.List.builder()
            .id("avail_gpus_" + IdUtils.create())
            .type(io.kestra.plugin.lambda.gpu.List.class.getName())
            .apiKey(Property.ofValue("test-key"))
            .apiUrl(Property.ofValue(apiUrl))
            .onlyAvailable(Property.ofValue(true))
            .build());
        assertThat(availableOut.getSize(), is(1));
        assertThat(availableOut.getInstanceTypes().getFirst().getInstanceType().getName(), is("gpu_1x_h100_pcie"));
    }

    @Test
    void testCapacityTriggerFiresOnNewCapacityAndDeduplicates() throws Exception {
        stubFor(get(urlEqualTo("/api/v1/instance-types"))
            .inScenario("CapacityWatch")
            .whenScenarioStateIs(Scenario.STARTED)
            .willReturn(aResponse()
                .withStatus(200)
                .withHeader("Content-Type", "application/json")
                .withBody("""
                    {
                      "data": [
                        {
                          "instance_type": {"name": "gpu_1x_h100_pcie", "price_cents_per_hour": 249},
                          "regions_with_capacity_available": []
                        }
                      ]
                    }
                    """))
            .willSetStateTo("AVAILABLE"));

        stubFor(get(urlEqualTo("/api/v1/instance-types"))
            .inScenario("CapacityWatch")
            .whenScenarioStateIs("AVAILABLE")
            .willReturn(aResponse()
                .withStatus(200)
                .withHeader("Content-Type", "application/json")
                .withBody("""
                    {
                      "data": [
                        {
                          "instance_type": {"name": "gpu_1x_h100_pcie", "price_cents_per_hour": 249},
                          "regions_with_capacity_available": [{"name": "us-west-1", "description": "California, US"}]
                        }
                      ]
                    }
                    """)));

        var trigger = CapacityTrigger.builder()
            .id("on_h100_" + IdUtils.create())
            .type(CapacityTrigger.class.getName())
            .apiKey(Property.ofValue("test-key"))
            .apiUrl(Property.ofValue(apiUrl))
            .instanceType(Property.ofValue("gpu_1x_h100_pcie"))
            .regions(Property.ofValue(List.of("us-west-1")))
            .build();

        var context = TestsUtils.mockTrigger(runContextFactory, trigger);
        var conditionContext = context.getKey();
        var triggerContext = context.getValue();

        // Poll 1: no capacity -> empty
        assertTrue(trigger.evaluate(conditionContext, triggerContext).isEmpty());

        // Poll 2: us-west-1 becomes available -> triggers
        var fired = trigger.evaluate(conditionContext, triggerContext);
        assertTrue(fired.isPresent());
        assertThat(fired.get().getTrigger().getVariables().get("regions"), is(List.of("us-west-1")));

        // Poll 3: still only us-west-1 -> deduplicated via KV watermark
        assertTrue(trigger.evaluate(conditionContext, triggerContext).isEmpty());
    }

    @Test
    void testCapacityTriggerPartialDropThenReappear() throws Exception {
        // Poll 1: us-west-1 and us-east-1 available (eu-central-1 excluded by region filter) -> fires
        stubFor(get(urlEqualTo("/api/v1/instance-types"))
            .inScenario("PartialDrop")
            .whenScenarioStateIs(Scenario.STARTED)
            .willReturn(aResponse()
                .withStatus(200)
                .withHeader("Content-Type", "application/json")
                .withBody("""
                    {
                      "data": [
                        {
                          "instance_type": {"name": "gpu_1x_h100_pcie", "price_cents_per_hour": 249},
                          "regions_with_capacity_available": [
                            {"name": "us-west-1", "description": "California, US"},
                            {"name": "us-east-1", "description": "Virginia, US"},
                            {"name": "eu-central-1", "description": "Frankfurt, DE"}
                          ]
                        }
                      ]
                    }
                    """))
            .willSetStateTo("DROPPED"));

        // Poll 2: us-east-1 drops, only us-west-1 remains -> empty AND updates watermark
        stubFor(get(urlEqualTo("/api/v1/instance-types"))
            .inScenario("PartialDrop")
            .whenScenarioStateIs("DROPPED")
            .willReturn(aResponse()
                .withStatus(200)
                .withHeader("Content-Type", "application/json")
                .withBody("""
                    {
                      "data": [
                        {
                          "instance_type": {"name": "gpu_1x_h100_pcie", "price_cents_per_hour": 249},
                          "regions_with_capacity_available": [
                            {"name": "us-west-1", "description": "California, US"}
                          ]
                        }
                      ]
                    }
                    """))
            .willSetStateTo("REAPPEARED"));

        // Poll 3: us-east-1 regains capacity -> fires again!
        stubFor(get(urlEqualTo("/api/v1/instance-types"))
            .inScenario("PartialDrop")
            .whenScenarioStateIs("REAPPEARED")
            .willReturn(aResponse()
                .withStatus(200)
                .withHeader("Content-Type", "application/json")
                .withBody("""
                    {
                      "data": [
                        {
                          "instance_type": {"name": "gpu_1x_h100_pcie", "price_cents_per_hour": 249},
                          "regions_with_capacity_available": [
                            {"name": "us-west-1", "description": "California, US"},
                            {"name": "us-east-1", "description": "Virginia, US"}
                          ]
                        }
                      ]
                    }
                    """)));

        var trigger = CapacityTrigger.builder()
            .id("on_h100_partial_" + IdUtils.create())
            .type(CapacityTrigger.class.getName())
            .apiKey(Property.ofValue("test-key"))
            .apiUrl(Property.ofValue(apiUrl))
            .instanceType(Property.ofValue("gpu_1x_h100_pcie"))
            .regions(Property.ofValue(List.of("us-west-1", "us-east-1")))
            .build();

        var context = TestsUtils.mockTrigger(runContextFactory, trigger);
        var conditionContext = context.getKey();
        var triggerContext = context.getValue();

        var poll1 = trigger.evaluate(conditionContext, triggerContext);
        assertTrue(poll1.isPresent());
        assertThat(poll1.get().getTrigger().getVariables().get("regions"), is(List.of("us-west-1", "us-east-1")));

        // Partial drop -> no new capacity, must return empty and shrink watermark to [us-west-1]
        assertTrue(trigger.evaluate(conditionContext, triggerContext).isEmpty());

        // us-east-1 reappears -> must fire again
        var poll3 = trigger.evaluate(conditionContext, triggerContext);
        assertTrue(poll3.isPresent());
        assertThat(poll3.get().getTrigger().getVariables().get("regions"), is(List.of("us-west-1", "us-east-1")));
    }

    @Test
    void testSshKeyBlankPublicKeyRejected() throws Exception {
        assertThrows(IllegalArgumentException.class, () -> runTask(io.kestra.plugin.lambda.sshkeys.Create.builder()
            .id("create_gen_key_" + IdUtils.create())
            .type(io.kestra.plugin.lambda.sshkeys.Create.class.getName())
            .apiKey(Property.ofValue("test-key"))
            .apiUrl(Property.ofValue(apiUrl))
            .name(Property.ofValue("gen-key"))
            .publicKey(Property.ofValue("   "))
            .build()));
    }

    @Test
    void testApiUrlOutsideLambdaRejected() {
        assertThrows(IllegalArgumentException.class, () -> LambdaClient.validateApiUrl("http://169.254.169.254/latest", false));
        assertThrows(IllegalArgumentException.class, () -> LambdaClient.validateApiUrl("http://localhost:8080/api/v1", false));
        assertThrows(IllegalArgumentException.class, () -> LambdaClient.validateApiUrl("https://cloud.lambda.ai.evil.example/api/v1", false));
        assertThrows(IllegalArgumentException.class, () -> LambdaClient.validateApiUrl("https://user@cloud.lambda.ai/api/v1", false));
        LambdaClient.validateApiUrl(LambdaClient.DEFAULT_API_URL, false);
    }

    @Test
    void testVolumeCreateMissingDataRejected() {
        stubFor(post(urlEqualTo("/api/v1/filesystems"))
            .willReturn(aResponse()
                .withStatus(200)
                .withHeader("Content-Type", "application/json")
                .withBody("{}")));

        assertThrows(IllegalStateException.class, () -> runTask(io.kestra.plugin.lambda.volumes.Create.builder()
            .id("create_fs_empty_" + IdUtils.create())
            .type(io.kestra.plugin.lambda.volumes.Create.class.getName())
            .apiKey(Property.ofValue("test-key"))
            .apiUrl(Property.ofValue(apiUrl))
            .name(Property.ofValue("fs"))
            .region(Property.ofValue("us-west-1"))
            .build()));
    }

    @Test
    void testCapacityTriggerRejectsUnsafeInstanceType() throws Exception {
        var trigger = CapacityTrigger.builder()
            .id("on_bad_type_" + IdUtils.create())
            .type(CapacityTrigger.class.getName())
            .apiKey(Property.ofValue("test-key"))
            .apiUrl(Property.ofValue(apiUrl))
            .instanceType(Property.ofValue("gpu 1x/h100"))
            .build();

        var context = TestsUtils.mockTrigger(runContextFactory, trigger);
        assertThrows(IllegalArgumentException.class, () -> trigger.evaluate(context.getKey(), context.getValue()));
    }
}
