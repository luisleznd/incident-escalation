package io.github.luisleznd.incident;

import io.camunda.client.api.response.ActivatedJob;
import java.nio.file.Path;
import java.util.*;

public final class IncidentActionsWorker extends WorkerSupport {
    private final Path directory;
    public IncidentActionsWorker(Path directory) { this.directory = directory; }
    @Override protected Map<String, Object> execute(ActivatedJob job) throws Exception {
        Map<String, Object> variables = job.getVariablesAsMap();
        String key = JsonFiles.key(variables, job.getProcessInstanceKey());
        return switch (job.getCustomHeaders().getOrDefault("action", "")) {
            case "notify" -> {
                Map<String, Object> notification = new LinkedHashMap<>();
                notification.put("incident_id", Policy.text(variables, "incident_id"));
                notification.put("recipients", variables.get("stakeholders"));
                notification.put("reason", "No incident.resolved correlated by " + Policy.text(variables, "restore_deadline")
                        + "; MTTR target " + Policy.text(variables, "mttr_target") + " expired; incident remains open");
                Path written = JsonFiles.write(directory.resolve("notifications"), key + ".json", notification);
                System.out.printf("STAKEHOLDER NOTIFICATION %s %s%n", written, notification.get("reason"));
                yield Map.of("mttr_timer_fired", true, "notification_file", written.toString());
            }
            case "report" -> {
                Map<String, Object> report = Reports.compute(variables, job.getProcessInstanceKey());
                Path written = JsonFiles.write(directory, key + ".json", report);
                System.out.printf("REPORT %s%n", written);
                Map<String, Object> result = new LinkedHashMap<>();
                result.put("report_file", written.toString());
                result.put("time_to_acknowledge_seconds", report.get("time_to_acknowledge_seconds"));
                result.put("mttr_seconds", report.get("mttr_seconds"));
                yield result;
            }
            default -> throw new IllegalArgumentException("Unknown incident-actions action");
        };
    }
}
