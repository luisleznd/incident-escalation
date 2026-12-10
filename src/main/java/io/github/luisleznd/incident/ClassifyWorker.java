package io.github.luisleznd.incident;

import io.camunda.client.api.response.ActivatedJob;
import java.util.Map;

public final class ClassifyWorker extends WorkerSupport {
    private final Policy policy;
    public ClassifyWorker(Policy policy) { this.policy = policy; }
    @Override protected Map<String, Object> execute(ActivatedJob job) {
        return policy.classify(job.getVariablesAsMap());
    }
}
