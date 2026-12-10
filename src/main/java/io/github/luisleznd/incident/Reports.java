package io.github.luisleznd.incident;

import java.time.Duration;
import java.time.Instant;
import java.util.*;

public final class Reports {
    private Reports() {}

    public static Map<String, Object> compute(Map<String, Object> variables, long instanceKey) {
        Instant reported = Instant.parse(Policy.text(variables, "reported_at"));
        Instant resolved = Instant.parse(Policy.text(variables, "resolved_at"));
        if (resolved.isBefore(reported)) throw new IllegalArgumentException("resolved_at precedes reported_at");
        Instant ack = variables.get("acknowledged_at") instanceof String s ? Instant.parse(s) : null;
        boolean invalidAck = ack != null && (ack.isBefore(reported) || ack.isAfter(resolved));
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("schema_version", 1);
        result.put("process_id", "incident-escalation");
        result.put("process_instance_key", Long.toString(instanceKey));
        for (String field : List.of("incident_id", "service", "severity", "profile", "reported_at", "acknowledged_at",
                "resolved_at", "ack_target", "mttr_target", "ack_deadline", "restore_deadline", "owners",
                "stakeholders", "ack_timer_fired", "mttr_timer_fired", "escalation_reason", "notification_file")) {
            result.put(field, variables.get(field));
        }
        result.put("time_to_acknowledge_seconds", ack == null || invalidAck ? null : seconds(reported, ack));
        result.put("mttr_seconds", seconds(reported, resolved));
        result.put("ack_target_met", ack != null && !invalidAck && !ack.isAfter(Instant.parse(Policy.text(variables, "ack_deadline"))));
        result.put("mttr_target_met", !resolved.isAfter(Instant.parse(Policy.text(variables, "restore_deadline"))));
        result.put("timestamp_anomaly", invalidAck ? "acknowledgement_outside_incident_lifetime" : null);
        result.put("status", "resolved");
        return result;
    }

    private static double seconds(Instant start, Instant end) {
        return Duration.between(start, end).toMillis() / 1000.0;
    }
}
