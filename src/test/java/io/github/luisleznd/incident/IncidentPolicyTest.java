package io.github.luisleznd.incident;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class IncidentPolicyTest {
    @TempDir Path temporary;
    private final Policy policy = new Policy(Path.of("config"));
    IncidentPolicyTest() throws Exception {}

    private Map<String, Object> incident() {
        Map<String, Object> result = new LinkedHashMap<>(Map.of("incident_id", "INC-test", "service", "payments",
                "severity", "SEV1", "reported_at", "2026-12-10T12:00:00Z", "profile", "demo"));
        result.putAll(policy.classify(result));
        result.putAll(policy.assign(result));
        return result;
    }

    @Test void deadlinesAreBasedOnReportedTimeAndDoNotResetWhenEscalating() {
        Map<String, Object> values = incident();
        assertEquals("2026-12-10T12:00:10Z", values.get("ack_deadline"));
        assertEquals("2026-12-10T12:00:30Z", values.get("restore_deadline"));
        Map<String, Object> escalation = policy.escalate(values);
        values.putAll(escalation);
        assertFalse(escalation.containsKey("restore_deadline"));
        assertEquals("2026-12-10T12:00:30Z", values.get("restore_deadline"));
        assertEquals(List.of("payments-l1@example.invalid", "payments-l2@example.invalid"), values.get("owners"));
        assertEquals(values.get("owners"), policy.escalate(values).get("owners"));
        assertTrue(values.get("escalation_reason").toString().contains("12:00:10Z"));
    }

    @Test void defaultsToStandardAndRejectsUnknownServiceSeverityProfileOrUnsafeId() {
        Map<String, Object> values = incident();
        values.remove("profile");
        assertEquals("2026-12-10T12:05:00Z", policy.classify(values).get("ack_deadline"));
        for (var invalid : List.of(Map.entry("service", "missing"), Map.entry("severity", "SEV9"),
                Map.entry("profile", "typo"), Map.entry("incident_id", "../outside"))) {
            Map<String, Object> changed = new HashMap<>(values);
            changed.put(invalid.getKey(), invalid.getValue());
            assertThrows(IllegalArgumentException.class, () -> policy.classify(changed));
        }
    }

    @Test void happyPathHasMeasuredMetricsAndNoBreach() {
        Map<String, Object> values = incident();
        values.put("acknowledged_at", "2026-12-10T12:00:05Z");
        values.put("resolved_at", "2026-12-10T12:00:14Z");
        Map<String, Object> report = Reports.compute(values, 42);
        assertEquals(5.0, report.get("time_to_acknowledge_seconds"));
        assertEquals(14.0, report.get("mttr_seconds"));
        assertEquals(true, report.get("ack_target_met"));
        assertEquals(true, report.get("mttr_target_met"));
        assertEquals(false, report.get("ack_timer_fired"));
    }

    @Test void breachMetricsComeFromEventTimesRatherThanWhichTimerWonARace() {
        Map<String, Object> values = incident();
        values.putAll(policy.escalate(values));
        values.put("acknowledged_at", "2026-12-10T12:00:18Z");
        values.put("resolved_at", "2026-12-10T12:00:40Z");
        values.put("mttr_timer_fired", true);
        Map<String, Object> report = Reports.compute(values, 43);
        assertEquals(18.0, report.get("time_to_acknowledge_seconds"));
        assertEquals(40.0, report.get("mttr_seconds"));
        assertEquals(false, report.get("ack_target_met"));
        assertEquals(false, report.get("mttr_target_met"));
        // At the deadline, source-time success can coexist with an engine timeout route.
        values.put("acknowledged_at", "2026-12-10T12:00:10Z");
        assertEquals(true, Reports.compute(values, 43).get("ack_target_met"));
        assertEquals(true, Reports.compute(values, 43).get("ack_timer_fired"));
    }

    @Test void resolutionWithoutAcknowledgementDoesNotInventTta() {
        Map<String, Object> values = incident();
        values.put("resolved_at", "2026-12-10T12:00:20Z");
        assertNull(Reports.compute(values, 44).get("time_to_acknowledge_seconds"));
        assertEquals(false, Reports.compute(values, 44).get("ack_target_met"));
        values.put("acknowledged_at", "2026-12-10T12:00:21Z");
        assertEquals("acknowledgement_outside_incident_lifetime", Reports.compute(values, 44).get("timestamp_anomaly"));
        assertNull(Reports.compute(values, 44).get("time_to_acknowledge_seconds"));
        values.put("resolved_at", "2026-12-10T11:59:59Z");
        assertThrows(IllegalArgumentException.class, () -> Reports.compute(values, 44));
    }

    @Test void reportsAreAtomicRepeatableAndSeparateRepeatedIncidentIds() throws Exception {
        Map<String, Object> values = incident();
        values.put("resolved_at", "2026-12-10T12:00:20Z");
        Map<String, Object> report = Reports.compute(values, 45);
        Path first = JsonFiles.write(temporary, JsonFiles.key(values, 45) + ".json", report);
        String original = Files.readString(first);
        JsonFiles.write(temporary, JsonFiles.key(values, 45) + ".json", report);
        assertEquals(original, Files.readString(first));
        Path second = JsonFiles.write(temporary, JsonFiles.key(values, 46) + ".json", Reports.compute(values, 46));
        assertNotEquals(first, second);
        try (var files = Files.list(temporary)) { assertEquals(2, files.count()); }
        assertEquals("resolved", JsonFiles.MAPPER.readTree(first.toFile()).path("status").asText());
    }

    @Test void malformedOrNonPositiveTargetsFailAtStartup() throws Exception {
        Files.copy(Path.of("config/on-call-roster.json"), temporary.resolve("on-call-roster.json"));
        for (String ack : List.of("PT0S", "-PT1S", "PT2H", "garbage")) {
            Files.writeString(temporary.resolve("severity-rules.json"),
                    "{\"standard\":{\"SEV1\":{\"acknowledge\":\"" + ack + "\",\"restore\":\"PT1H\"}}}");
            assertThrows(RuntimeException.class, () -> new Policy(temporary));
        }
    }
}
