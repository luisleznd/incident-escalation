package io.github.luisleznd.incident;

import io.camunda.client.api.response.ActivatedJob;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.lang.reflect.Proxy;
import java.nio.file.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class WorkerHandlersTest {
    @TempDir Path reports;

    private ActivatedJob job(Map<String, Object> variables, String action) {
        return (ActivatedJob) Proxy.newProxyInstance(ActivatedJob.class.getClassLoader(), new Class<?>[]{ActivatedJob.class},
                (proxy, method, arguments) -> switch (method.getName()) {
                    case "getVariablesAsMap" -> variables;
                    case "getCustomHeaders" -> Map.of("action", action);
                    case "getProcessInstanceKey" -> 123L;
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }

    @Test void threeHandlersProduceNotificationBeforeFinalReportAndRetryWithoutDuplicateFiles() throws Exception {
        Policy policy = new Policy(Path.of("config"));
        Map<String, Object> variables = new LinkedHashMap<>(Map.of("incident_id", "INC-handlers", "service", "checkout",
                "severity", "SEV1", "profile", "demo", "reported_at", "2026-12-10T12:00:00Z"));
        variables.putAll(new ClassifyWorker(policy).execute(job(variables, "")));
        OnCallWorker onCall = new OnCallWorker(policy);
        variables.putAll(onCall.execute(job(variables, "assign")));
        variables.putAll(onCall.execute(job(variables, "escalate")));
        IncidentActionsWorker actions = new IncidentActionsWorker(reports);
        variables.putAll(actions.execute(job(variables, "notify")));
        actions.execute(job(variables, "notify"));
        assertTrue(Files.isRegularFile(Path.of(variables.get("notification_file").toString())));
        assertEquals(List.of("checkout-l1@example.invalid", "checkout-l2@example.invalid"), variables.get("owners"));
        variables.put("acknowledged_at", "2026-12-10T12:00:18Z");
        variables.put("resolved_at", "2026-12-10T12:00:40Z");
        Map<String, Object> output = actions.execute(job(variables, "report"));
        actions.execute(job(variables, "report"));
        var json = JsonFiles.MAPPER.readTree(Path.of(output.get("report_file").toString()).toFile());
        assertEquals(true, json.path("mttr_timer_fired").asBoolean());
        assertEquals(40.0, json.path("mttr_seconds").asDouble());
        assertFalse(json.path("mttr_target_met").asBoolean());
        try (var files = Files.walk(reports)) {
            assertEquals(2, files.filter(Files::isRegularFile).count());
        }
        assertThrows(IllegalArgumentException.class, () -> actions.execute(job(variables, "typo")));
    }
}
