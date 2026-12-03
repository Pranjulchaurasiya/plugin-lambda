package io.kestra.plugin.lambda.instances;

import com.github.tomakehurst.wiremock.junit5.WireMockRuntimeInfo;
import com.github.tomakehurst.wiremock.junit5.WireMockTest;
import com.github.tomakehurst.wiremock.stubbing.Scenario;
import io.kestra.core.junit.annotations.KestraTest;
import io.kestra.core.models.property.Property;
import io.kestra.core.models.tasks.Output;
import io.kestra.core.models.tasks.RunnableTask;
import io.kestra.core.models.tasks.Task;
import io.kestra.core.runners.RunContextFactory;
import io.kestra.core.utils.Await;
import io.kestra.core.utils.IdUtils;
import io.kestra.core.utils.TestsUtils;
import io.kestra.plugin.lambda.LambdaApiException;
import io.kestra.plugin.lambda.gpu.CapacityTrigger;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.assertThrows;

@KestraTest
@WireMockTest
class LambdaInstancesTest {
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
    void testCreateAndWaitForActive() throws Exception {
        stubFor(post(urlEqualTo("/api/v1/instance-operations/launch"))
            .withHeader("Authorization", equalTo("Bearer test-secret-key"))
            .willReturn(aResponse()
                .withStatus(200)
                .withHeader("Content-Type", "application/json")
                .withBody("{\"data\": {\"instance_ids\": [\"0920582c7ff041399e34823a0be62549\"]}}")));

        stubFor(get(urlEqualTo("/api/v1/instances/0920582c7ff041399e34823a0be62549"))
            .inScenario("InstanceBoot")
            .whenScenarioStateIs(Scenario.STARTED)
            .willReturn(aResponse()
                .withStatus(200)
                .withHeader("Content-Type", "application/json")
                .withBody("""
                    {
                      "data": {
                        "id": "0920582c7ff041399e34823a0be62549",
                        "name": "train-gpu",
                        "status": "booting",
                        "region": {"name": "us-west-1", "description": "California, US"},
                        "instance_type": {"name": "gpu_1x_h100_pcie", "description": "1x H100 PCIe"}
                      }
                    }
                    """))
            .willSetStateTo("ACTIVE"));

        stubFor(get(urlEqualTo("/api/v1/instances/0920582c7ff041399e34823a0be62549"))
            .inScenario("InstanceBoot")
            .whenScenarioStateIs("ACTIVE")
            .willReturn(aResponse()
                .withStatus(200)
                .withHeader("Content-Type", "application/json")
                .withBody("""
                    {
                      "data": {
                        "id": "0920582c7ff041399e34823a0be62549",
                        "name": "train-gpu",
                        "ip": "192.0.2.10",
                        "status": "active",
                        "ssh_key_names": ["ci-key"],
                        "region": {"name": "us-west-1", "description": "California, US"},
                        "instance_type": {"name": "gpu_1x_h100_pcie", "description": "1x H100 PCIe"}
                      }
                    }
                    """)));

        var task = Create.builder()
            .id("launch_" + IdUtils.create())
            .type(Create.class.getName())
            .apiKey(Property.ofValue("test-secret-key"))
            .apiUrl(Property.ofValue(apiUrl))
            .instanceType(Property.ofValue("gpu_1x_h100_pcie"))
            .region(Property.ofValue("us-west-1"))
            .sshKeyNames(Property.ofValue(java.util.List.of("ci-key")))
            .waitForStatus(Property.ofValue("active"))
            .pollInterval(Property.ofValue(Duration.ofMillis(50)))
            .waitTimeout(Property.ofValue(Duration.ofSeconds(5)))
            .build();

        var output = runTask(task);
        assertThat(output.getId(), is("0920582c7ff041399e34823a0be62549"));
        assertThat(output.getStatus(), is("active"));
        assertThat(output.getIp(), is("192.0.2.10"));
        assertThat(output.getInstanceIds(), contains("0920582c7ff041399e34823a0be62549"));
    }

    @Test
    void testGetListRestartAndDeleteInstances() throws Exception {
        stubFor(get(urlEqualTo("/api/v1/instances/inst-1"))
            .willReturn(aResponse()
                .withStatus(200)
                .withHeader("Content-Type", "application/json")
                .withBody("""
                    {
                      "data": {
                        "id": "inst-1",
                        "name": "worker-1",
                        "ip": "198.51.100.2",
                        "status": "active"
                      }
                    }
                    """)));

        stubFor(get(urlEqualTo("/api/v1/instances"))
            .willReturn(aResponse()
                .withStatus(200)
                .withHeader("Content-Type", "application/json")
                .withBody("""
                    {
                      "data": [
                        {"id": "inst-1", "status": "active"},
                        {"id": "inst-2", "status": "booting"}
                      ]
                    }
                    """)));

        stubFor(post(urlEqualTo("/api/v1/instance-operations/restart"))
            .willReturn(aResponse()
                .withStatus(200)
                .withHeader("Content-Type", "application/json")
                .withBody("""
                    {
                      "data": {
                        "restarted_instances": [
                          {"id": "inst-1", "status": "booting"}
                        ]
                      }
                    }
                    """)));

        stubFor(post(urlEqualTo("/api/v1/instance-operations/terminate"))
            .willReturn(aResponse()
                .withStatus(200)
                .withHeader("Content-Type", "application/json")
                .withBody("""
                    {
                      "data": {
                        "terminated_instances": [
                          {"id": "inst-1", "status": "terminated"}
                        ]
                      }
                    }
                    """)));


        var getOut = runTask(Get.builder()
            .id("get_" + IdUtils.create())
            .type(Get.class.getName())
            .apiKey(Property.ofValue("test-secret-key"))
            .apiUrl(Property.ofValue(apiUrl))
            .instanceId(Property.ofValue("inst-1"))
            .build());
        assertThat(getOut.getIp(), is("198.51.100.2"));

        var listOut = runTask(List.builder()
            .id("list_" + IdUtils.create())
            .type(List.class.getName())
            .apiKey(Property.ofValue("test-secret-key"))
            .apiUrl(Property.ofValue(apiUrl))
            .build());
        assertThat(listOut.getSize(), is(2));

        var restartOut = runTask(Restart.builder()
            .id("restart_" + IdUtils.create())
            .type(Restart.class.getName())
            .apiKey(Property.ofValue("test-secret-key"))
            .apiUrl(Property.ofValue(apiUrl))
            .instanceId(Property.ofValue("inst-1"))
            .build());
        assertThat(restartOut.getRestartedInstances(), hasSize(1));
        assertThat(restartOut.getRestartedInstances().getFirst().getStatus(), is("booting"));

        var deleteOut = runTask(Delete.builder()
            .id("delete_" + IdUtils.create())
            .type(Delete.class.getName())
            .apiKey(Property.ofValue("test-secret-key"))
            .apiUrl(Property.ofValue(apiUrl))
            .instanceId(Property.ofValue("inst-1"))
            .build());
        assertThat(deleteOut.getTerminatedInstances(), hasSize(1));
        assertThat(deleteOut.getTerminatedInstances().getFirst().getStatus(), is("terminated"));
    }

    @Test
    void testErrorResponsesDecodeUtf8Body() {
        stubFor(get(urlEqualTo("/api/v1/instances/missing-id"))
            .willReturn(aResponse()
                .withStatus(404)
                .withHeader("Content-Type", "application/json")
                .withBody("{\"error\": {\"code\": \"instance-operations/instance-not-found\", \"message\": \"Instance not found.\"}}")));

        var task = Get.builder()
            .id("get_missing_" + IdUtils.create())
            .type(Get.class.getName())
            .apiKey(Property.ofValue("test-secret-key"))
            .apiUrl(Property.ofValue(apiUrl))
            .instanceId(Property.ofValue("missing-id"))
            .build();

        var ex = assertThrows(LambdaApiException.class, () -> runTask(task));
        assertThat(ex.getMessage(), containsString("HTTP 404"));
        assertThat(ex.getMessage(), containsString("Instance not found."));
        assertThat(ex.getMessage(), not(containsString("[B@")));
    }

    @Test
    void testSecretRedactionInToString() {
        var task = Get.builder()
            .id("secret_check_" + IdUtils.create())
            .type(Get.class.getName())
            .apiKey(Property.ofValue("super-secret-lambda-key"))
            .instanceId(Property.ofValue("inst-1"))
            .build();
        assertThat(task.toString(), not(containsString("super-secret-lambda-key")));

        var trigger = CapacityTrigger.builder()
            .id("trigger_secret_check_" + IdUtils.create())
            .apiKey(Property.ofValue("super-secret-trigger-key"))
            .instanceType(Property.ofValue("gpu_1x_h100_pcie"))
            .build();
        assertThat(trigger.toString(), not(containsString("super-secret-trigger-key")));
    }

    @Test
    void testHttpErrorDecoding401_409_500() {

        stubFor(get(urlEqualTo("/api/v1/instances/unauth-id"))
            .willReturn(aResponse()
                .withStatus(401)
                .withHeader("Content-Type", "application/json")
                .withBody("{\"error\": {\"code\": \"global/invalid-api-key\", \"message\": \"Invalid API key.\"}}")));
        var ex401 = assertThrows(LambdaApiException.class, () -> runTask(Get.builder()
            .id("get_401_" + IdUtils.create())
            .type(Get.class.getName())
            .apiKey(Property.ofValue("bad-key"))
            .apiUrl(Property.ofValue(apiUrl))
            .instanceId(Property.ofValue("unauth-id"))
            .build()));
        assertThat(ex401.getMessage(), containsString("HTTP 401"));
        assertThat(ex401.getMessage(), containsString("Invalid API key."));

        stubFor(post(urlEqualTo("/api/v1/instance-operations/launch"))
            .willReturn(aResponse()
                .withStatus(409)
                .withHeader("Content-Type", "application/json")
                .withBody("{\"error\": {\"code\": \"instance-operations/launch/insufficient-capacity\", \"message\": \"Not enough capacity.\"}}")));
        var ex409 = assertThrows(LambdaApiException.class, () -> runTask(Create.builder()
            .id("launch_409_" + IdUtils.create())
            .type(Create.class.getName())
            .apiKey(Property.ofValue("test-secret-key"))
            .apiUrl(Property.ofValue(apiUrl))
            .instanceType(Property.ofValue("gpu_1x_h100_pcie"))
            .region(Property.ofValue("us-west-1"))
            .sshKeyNames(Property.ofValue(java.util.List.of("ci-key")))
            .build()));
        assertThat(ex409.getMessage(), containsString("HTTP 409"));
        assertThat(ex409.getMessage(), containsString("Not enough capacity."));

        stubFor(get(urlEqualTo("/api/v1/instances/err-500"))
            .willReturn(aResponse()
                .withStatus(500)
                .withHeader("Content-Type", "application/json")
                .withBody("{\"error\": {\"message\": \"Internal server error\"}}")));
        var ex500 = assertThrows(RuntimeException.class, () -> runTask(Get.builder()
            .id("get_500_" + IdUtils.create())
            .type(Get.class.getName())
            .apiKey(Property.ofValue("test-secret-key"))
            .apiUrl(Property.ofValue(apiUrl))
            .instanceId(Property.ofValue("err-500"))
            .build()));
        assertThat(ex500.getMessage(), containsString("HTTP 500"));
        assertThat(ex500.getMessage(), containsString("Internal server error"));
    }

    @Test
    void testPathTraversalAndBlankIdRejected() {
        for (String badId : java.util.List.of("..", "../other", "a/b", "a\\b", "   ", "")) {
            var task = Get.builder()
                .id("get_bad_" + IdUtils.create())
                .type(Get.class.getName())
                .apiKey(Property.ofValue("test-secret-key"))
                .apiUrl(Property.ofValue(apiUrl))
                .instanceId(Property.ofValue(badId))
                .build();
            assertThrows(IllegalArgumentException.class, () -> runTask(task));
        }
    }

    @Test
    void testCreateWaitForStatusAbortsOnTerminatedAndTimesOutAndTolerates404() throws Exception {

        stubFor(post(urlEqualTo("/api/v1/instance-operations/terminate"))
            .willReturn(aResponse()
                .withStatus(200)
                .withHeader("Content-Type", "application/json")
                .withBody("{\"data\": {\"terminated_instances\": []}}")));

        // 1. Aborts immediately when instance enters terminated
        stubFor(post(urlEqualTo("/api/v1/instance-operations/launch"))
            .willReturn(aResponse()
                .withStatus(200)
                .withHeader("Content-Type", "application/json")
                .withBody("{\"data\": {\"instance_ids\": [\"inst-term\"]}}")));
        stubFor(get(urlEqualTo("/api/v1/instances/inst-term"))
            .willReturn(aResponse()
                .withStatus(200)
                .withHeader("Content-Type", "application/json")
                .withBody("{\"data\": {\"id\": \"inst-term\", \"status\": \"terminated\"}}")));

        var termEx = assertThrows(IllegalStateException.class, () -> runTask(Create.builder()
            .id("launch_term_" + IdUtils.create())
            .type(Create.class.getName())
            .apiKey(Property.ofValue("test-secret-key"))
            .apiUrl(Property.ofValue(apiUrl))
            .instanceType(Property.ofValue("gpu_1x_h100_pcie"))
            .region(Property.ofValue("us-west-1"))
            .sshKeyNames(Property.ofValue(java.util.List.of("ci-key")))
            .waitForStatus(Property.ofValue("active"))
            .pollInterval(Property.ofValue(Duration.ofMillis(50)))
            .waitTimeout(Property.ofValue(Duration.ofSeconds(2)))
            .build()));
        assertThat(termEx.getMessage(), containsString("terminated"));

        // 2. Times out when instance stays booting past timeout
        stubFor(post(urlEqualTo("/api/v1/instance-operations/launch"))
            .willReturn(aResponse()
                .withStatus(200)
                .withHeader("Content-Type", "application/json")
                .withBody("{\"data\": {\"instance_ids\": [\"inst-timeout\"]}}")));
        stubFor(get(urlEqualTo("/api/v1/instances/inst-timeout"))
            .willReturn(aResponse()
                .withStatus(200)
                .withHeader("Content-Type", "application/json")
                .withBody("{\"data\": {\"id\": \"inst-timeout\", \"status\": \"booting\"}}")));

        var timeoutEx = assertThrows(IllegalStateException.class, () -> runTask(Create.builder()
            .id("launch_timeout_" + IdUtils.create())
            .type(Create.class.getName())
            .apiKey(Property.ofValue("test-secret-key"))
            .apiUrl(Property.ofValue(apiUrl))
            .instanceType(Property.ofValue("gpu_1x_h100_pcie"))
            .region(Property.ofValue("us-west-1"))
            .sshKeyNames(Property.ofValue(java.util.List.of("ci-key")))
            .waitForStatus(Property.ofValue("active"))
            .pollInterval(Property.ofValue(Duration.ofMillis(50)))
            .waitTimeout(Property.ofValue(Duration.ofMillis(120)))
            .build()));
        assertThat(timeoutEx.getMessage(), containsString("Timed out"));
        assertThat(timeoutEx.getMessage(), containsString("[inst-timeout]"));

        // Both failed launches were cleaned up so they do not keep billing
        verify(postRequestedFor(urlEqualTo("/api/v1/instance-operations/terminate"))
            .withRequestBody(equalToJson("{\"instance_ids\": [\"inst-term\"]}")));
        verify(postRequestedFor(urlEqualTo("/api/v1/instance-operations/terminate"))
            .withRequestBody(equalToJson("{\"instance_ids\": [\"inst-timeout\"]}")));

        // 3. Tolerates transient 404 right after launch before becoming active
        stubFor(post(urlEqualTo("/api/v1/instance-operations/launch"))
            .willReturn(aResponse()
                .withStatus(200)
                .withHeader("Content-Type", "application/json")
                .withBody("{\"data\": {\"instance_ids\": [\"inst-404-then-active\"]}}")));
        stubFor(get(urlEqualTo("/api/v1/instances/inst-404-then-active"))
            .inScenario("EventualConsistency")
            .whenScenarioStateIs(Scenario.STARTED)
            .willReturn(aResponse().withStatus(404).withBody("{\"error\": {\"message\": \"Not found yet\"}}"))
            .willSetStateTo("READY"));
        stubFor(get(urlEqualTo("/api/v1/instances/inst-404-then-active"))
            .inScenario("EventualConsistency")
            .whenScenarioStateIs("READY")
            .willReturn(aResponse()
                .withStatus(200)
                .withHeader("Content-Type", "application/json")
                .withBody("{\"data\": {\"id\": \"inst-404-then-active\", \"status\": \"active\", \"ip\": \"192.0.2.55\"}}")));

        var eventualOut = runTask(Create.builder()
            .id("launch_eventual_" + IdUtils.create())
            .type(Create.class.getName())
            .apiKey(Property.ofValue("test-secret-key"))
            .apiUrl(Property.ofValue(apiUrl))
            .instanceType(Property.ofValue("gpu_1x_h100_pcie"))
            .region(Property.ofValue("us-west-1"))
            .sshKeyNames(Property.ofValue(java.util.List.of("ci-key")))
            .waitForStatus(Property.ofValue("active"))
            .pollInterval(Property.ofValue(Duration.ofMillis(50)))
            .waitTimeout(Property.ofValue(Duration.ofSeconds(2)))
            .build());
        assertThat(eventualOut.getStatus(), is("active"));
        assertThat(eventualOut.getIp(), is("192.0.2.55"));
    }

    @Test
    void testKillTerminatesLaunchedInstance() throws Exception {
        stubFor(post(urlEqualTo("/api/v1/instance-operations/launch"))
            .willReturn(aResponse()
                .withStatus(200)
                .withHeader("Content-Type", "application/json")
                .withBody("{\"data\": {\"instance_ids\": [\"inst-kill\"]}}")));
        stubFor(get(urlEqualTo("/api/v1/instances/inst-kill"))
            .willReturn(aResponse()
                .withStatus(200)
                .withHeader("Content-Type", "application/json")
                .withBody("{\"data\": {\"id\": \"inst-kill\", \"status\": \"booting\"}}")));
        stubFor(post(urlEqualTo("/api/v1/instance-operations/terminate"))
            .willReturn(aResponse()
                .withStatus(200)
                .withHeader("Content-Type", "application/json")
                .withBody("{\"data\": {\"terminated_instances\": []}}")));

        var task = Create.builder()
            .id("launch_kill_" + IdUtils.create())
            .type(Create.class.getName())
            .apiKey(Property.ofValue("test-secret-key"))
            .apiUrl(Property.ofValue(apiUrl))
            .instanceType(Property.ofValue("gpu_1x_h100_pcie"))
            .region(Property.ofValue("us-west-1"))
            .sshKeyNames(Property.ofValue(java.util.List.of("ci-key")))
            .waitForStatus(Property.ofValue("active"))
            .pollInterval(Property.ofValue(Duration.ofSeconds(1)))
            .waitTimeout(Property.ofValue(Duration.ofSeconds(30)))
            .build();

        var result = CompletableFuture.supplyAsync(() -> {
            try {
                return runTask(task);
            } catch (Exception e) {
                throw new CompletionException(e);
            }
        });

        Await.until(
            () -> !findAll(getRequestedFor(urlEqualTo("/api/v1/instances/inst-kill"))).isEmpty(),
            Duration.ofMillis(50),
            Duration.ofSeconds(10)
        );
        task.kill();

        var ex = assertThrows(ExecutionException.class, () -> result.get(10, TimeUnit.SECONDS));
        assertThat(ex.getCause().getMessage(), containsString("killed"));
        verify(1, postRequestedFor(urlEqualTo("/api/v1/instance-operations/terminate"))
            .withRequestBody(equalToJson("{\"instance_ids\": [\"inst-kill\"]}")));
    }

    @Test
    void testGetInstanceMissingDataThrowsIllegalState() {
        stubFor(get(urlEqualTo("/api/v1/instances/null-data"))
            .willReturn(aResponse()
                .withStatus(200)
                .withHeader("Content-Type", "application/json")
                .withBody("{\"data\": null}")));

        var ex = assertThrows(IllegalStateException.class, () -> runTask(Get.builder()
            .id("get_null_" + IdUtils.create())
            .type(Get.class.getName())
            .apiKey(Property.ofValue("test-secret-key"))
            .apiUrl(Property.ofValue(apiUrl))
            .instanceId(Property.ofValue("null-data"))
            .build()));
        assertThat(ex.getMessage(), containsString("missing 'data'"));
    }

    @Test
    void testCreateRejectsQuantityOutOfRange() {
        var ex = assertThrows(IllegalArgumentException.class, () -> runTask(Create.builder()
            .id("launch_qty_" + IdUtils.create())
            .type(Create.class.getName())
            .apiKey(Property.ofValue("test-secret-key"))
            .apiUrl(Property.ofValue(apiUrl))
            .instanceType(Property.ofValue("gpu_1x_h100_pcie"))
            .region(Property.ofValue("us-west-1"))
            .sshKeyNames(Property.ofValue(java.util.List.of("ci-key")))
            .quantity(Property.ofValue(9))
            .build()));
        assertThat(ex.getMessage(), containsString("quantity"));
    }

    @Test
    void testCreateReportsFailedTermination() {
        stubFor(post(urlEqualTo("/api/v1/instance-operations/launch"))
            .willReturn(aResponse()
                .withStatus(200)
                .withHeader("Content-Type", "application/json")
                .withBody("{\"data\": {\"instance_ids\": [\"inst-stuck\"]}}")));
        stubFor(get(urlEqualTo("/api/v1/instances/inst-stuck"))
            .willReturn(aResponse()
                .withStatus(200)
                .withHeader("Content-Type", "application/json")
                .withBody("{\"data\": {\"id\": \"inst-stuck\", \"status\": \"terminated\"}}")));
        stubFor(post(urlEqualTo("/api/v1/instance-operations/terminate"))
            .willReturn(aResponse().withStatus(500).withBody("{\"error\": {\"message\": \"boom\"}}")));

        var ex = assertThrows(IllegalStateException.class, () -> runTask(Create.builder()
            .id("launch_stuck_" + IdUtils.create())
            .type(Create.class.getName())
            .apiKey(Property.ofValue("test-secret-key"))
            .apiUrl(Property.ofValue(apiUrl))
            .instanceType(Property.ofValue("gpu_1x_h100_pcie"))
            .region(Property.ofValue("us-west-1"))
            .sshKeyNames(Property.ofValue(java.util.List.of("ci-key")))
            .waitForStatus(Property.ofValue("active"))
            .build()));
        assertThat(ex.getMessage(), containsString("termination failed, terminate them manually"));
        assertThat(ex.getMessage(), not(containsString("they were terminated")));
    }
}
