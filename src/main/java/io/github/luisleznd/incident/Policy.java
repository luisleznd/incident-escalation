package io.github.luisleznd.incident;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.*;

/** Immutable, file-backed rule table and roster. Reload by restarting workers. */
public final class Policy {
    private final JsonNode rules;
    private final JsonNode roster;

    public Policy(Path directory) throws IOException {
        rules = JsonFiles.MAPPER.readTree(directory.resolve("severity-rules.json").toFile());
        roster = JsonFiles.MAPPER.readTree(directory.resolve("on-call-roster.json").toFile());
        if (!rules.isObject() || rules.isEmpty() || !roster.isObject() || roster.isEmpty()) {
            throw new IllegalArgumentException("Rules and roster must be nonempty JSON objects");
        }
        rules.fields().forEachRemaining(profile -> profile.getValue().fields().forEachRemaining(rule -> {
            Duration ack = Duration.parse(required(rule.getValue(), "acknowledge"));
            Duration restore = Duration.parse(required(rule.getValue(), "restore"));
            if (ack.isNegative() || ack.isZero() || restore.compareTo(ack) <= 0) {
                throw new IllegalArgumentException("Require 0 < acknowledge < restore: " + rule.getKey());
            }
        }));
        roster.fields().forEachRemaining(entry -> {
            JsonNode team = entry.getValue();
            if (required(team, "primary").equals(required(team, "secondary"))) {
                throw new IllegalArgumentException("L1 and L2 must be different: " + entry.getKey());
            }
            if (!team.path("stakeholders").isArray() || team.path("stakeholders").isEmpty()) {
                throw new IllegalArgumentException("Missing stakeholder recipients: " + entry.getKey());
            }
        });
    }

    public Map<String, Object> classify(Map<String, Object> input) {
        String id = text(input, "incident_id");
        if (!id.matches("[A-Za-z0-9][A-Za-z0-9._-]{0,79}")) {
            throw new IllegalArgumentException("incident_id must be a safe 1-80 character identifier");
        }
        team(text(input, "service"));
        String profile = input.containsKey("profile") ? text(input, "profile") : "standard";
        String severity = text(input, "severity");
        JsonNode rule = rules.path(profile).path(severity);
        if (rule.isMissingNode()) throw new IllegalArgumentException("Unknown profile/severity: " + profile + "/" + severity);
        Instant reported = Instant.parse(text(input, "reported_at"));
        String ack = required(rule, "acknowledge");
        String restore = required(rule, "restore");
        return Map.of("profile", profile, "ack_target", ack, "mttr_target", restore,
                "ack_deadline", reported.plus(Duration.parse(ack)).toString(),
                "restore_deadline", reported.plus(Duration.parse(restore)).toString(),
                "ack_timer_fired", false, "mttr_timer_fired", false);
    }

    public Map<String, Object> assign(Map<String, Object> input) {
        JsonNode team = team(text(input, "service"));
        return Map.of("owners", List.of(required(team, "primary")),
                "stakeholders", JsonFiles.MAPPER.convertValue(team.path("stakeholders"), List.class));
    }

    public Map<String, Object> escalate(Map<String, Object> input) {
        JsonNode team = team(text(input, "service"));
        Set<String> owners = new LinkedHashSet<>();
        Object existing = input.get("owners");
        if (existing instanceof List<?> list) list.forEach(owner -> owners.add(owner.toString()));
        owners.add(required(team, "primary"));
        owners.add(required(team, "secondary"));
        return Map.of("owners", List.copyOf(owners), "ack_timer_fired", true,
                "escalation_reason", "No incident.ack correlated by " + text(input, "ack_deadline")
                        + "; acknowledgement target " + text(input, "ack_target") + " expired; L2 added, L1 retained");
    }

    private JsonNode team(String service) {
        JsonNode result = roster.path(service);
        if (result.isMissingNode()) throw new IllegalArgumentException("No on-call roster for service: " + service);
        return result;
    }

    public static String text(Map<String, Object> values, String key) {
        Object value = values.get(key);
        if (!(value instanceof String s) || s.isBlank()) throw new IllegalArgumentException("Required string: " + key);
        return s;
    }

    private static String required(JsonNode object, String key) {
        if (!object.path(key).isTextual() || object.path(key).asText().isBlank()) {
            throw new IllegalArgumentException("Required config string: " + key);
        }
        return object.path(key).asText();
    }
}
