package io.github.luisleznd.incident;

import io.camunda.client.api.response.ActivatedJob;
import java.util.Map;

public final class OnCallWorker extends WorkerSupport {
    private final Policy policy;
    public OnCallWorker(Policy policy) { this.policy = policy; }
    @Override protected Map<String, Object> execute(ActivatedJob job) {
        Map<String, Object> output = switch (job.getCustomHeaders().getOrDefault("action", "")) {
            case "assign" -> policy.assign(job.getVariablesAsMap());
            case "escalate" -> policy.escalate(job.getVariablesAsMap());
            default -> throw new IllegalArgumentException("Unknown on-call action");
        };
        if (output.containsKey("escalation_reason")) {
            System.out.printf("L2 escalation incident=%s reason=%s%n", job.getVariablesAsMap().get("incident_id"), output.get("escalation_reason"));
        }
        return output;
    }
}
