package io.github.luisleznd.incident;

import io.camunda.client.CamundaClient;
import java.nio.file.*;
import java.time.*;
import java.util.*;

/** Real SaaS commands, real engine timers. No simulated token animation. */
public final class ScenarioRunner {
    private ScenarioRunner() {}

    public static void run(CamundaClient client, String scenario) throws Exception {
        if (scenario.equals("both")) {
            run(client, "happy");
            Thread.sleep(3000);
            run(client, "breach");
            return;
        }
        if (!(scenario.equals("happy") || scenario.equals("breach"))) {
            throw new IllegalArgumentException("Scenario must be happy, breach or both");
        }
        String id = "INC-" + scenario + "-" + UUID.randomUUID().toString().substring(0, 8);
        Instant reported = Instant.now();
        var instance = client.newCreateInstanceCommand().bpmnProcessId("incident-escalation").latestVersion()
                .variables(Map.of("incident_id", id, "service", "payments", "severity", "SEV1",
                        "reported_at", reported.toString(), "profile", "demo")).send().join();
        long instanceKey = instance.getProcessInstanceKey();
        System.out.printf("%s ALERT %s instance=%s reported_at=%s%n", scenario.toUpperCase(Locale.ROOT), id, instanceKey, reported);
        System.out.println("Open this process instance in SaaS Operate; both message waits should be active.");
        // Schedule against the original alert, so client latency never adds a fresh SLA budget.
        waitUntil(reported.plusSeconds(scenario.equals("happy") ? 5 : 18));
        publish(client, id, "incident.ack", "acknowledged_at");
        waitUntil(reported.plusSeconds(scenario.equals("happy") ? 14 : 40));
        publish(client, id, "incident.resolved", "resolved_at");
        Path directory = Path.of(System.getenv().getOrDefault("INCIDENT_REPORT_DIR", "reports"));
        Path report = directory.resolve(id + "--" + instanceKey + ".json");
        Instant timeout = Instant.now().plusSeconds(45);
        while (!Files.isRegularFile(report)) {
            if (Instant.now().isAfter(timeout)) throw new IllegalStateException("No report within 45 seconds; check workers and Operate: " + report);
            Thread.sleep(200);
        }
        var json = JsonFiles.MAPPER.readTree(report.toFile());
        boolean breach = scenario.equals("breach");
        if (json.path("ack_timer_fired").asBoolean() != breach || json.path("mttr_timer_fired").asBoolean() != breach
                || json.path("ack_target_met").asBoolean() == breach || json.path("mttr_target_met").asBoolean() == breach
                || json.path("owners").size() != (breach ? 2 : 1)) {
            throw new IllegalStateException("Scenario outcome differs from expected timer path; inspect " + report);
        }
        if (breach && !Files.isRegularFile(Path.of(json.path("notification_file").asText()))) {
            throw new IllegalStateException("Breach report has no durable stakeholder notification");
        }
        System.out.printf("PASS %s TTA=%ss MTTR=%ss owners=%d report=%s%n", scenario,
                json.path("time_to_acknowledge_seconds"), json.path("mttr_seconds"), json.path("owners").size(), report);
        Files.createDirectories(Path.of("runtime"));
        JsonFiles.write(Path.of("runtime"), "latest-" + scenario + ".json",
                Map.of("incident_id", id, "process_instance_key", Long.toString(instanceKey), "report", report.toString()));
    }

    private static void publish(CamundaClient client, String id, String name, String timestampField) {
        String timestamp = Instant.now().toString();
        client.newPublishMessageCommand().messageName(name).correlationKey(id).messageId(id + "-" + name)
                .timeToLive(Duration.ofMinutes(5)).variables(Map.of(timestampField, timestamp)).send().join();
        System.out.printf("MESSAGE %s incident=%s %s=%s%n", name, id, timestampField, timestamp);
    }

    private static void waitUntil(Instant deadline) throws InterruptedException {
        long milliseconds = Duration.between(Instant.now(), deadline).toMillis();
        if (milliseconds > 0) Thread.sleep(milliseconds);
    }
}
