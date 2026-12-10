package io.github.luisleznd.incident;

import io.camunda.client.api.response.ActivatedJob;
import io.camunda.client.api.worker.JobClient;
import io.camunda.client.api.worker.JobHandler;
import java.time.Duration;
import java.util.Map;

/** Explicit completion and bounded retry behavior for the three worker handlers. */
abstract class WorkerSupport implements JobHandler {
    protected abstract Map<String, Object> execute(ActivatedJob job) throws Exception;

    @Override
    public final void handle(JobClient client, ActivatedJob job) {
        try {
            Map<String, Object> output = execute(job);
            client.newCompleteCommand(job.getKey()).variables(output).send().join();
            System.out.printf("completed type=%s element=%s instance=%s%n", job.getType(), job.getElementId(), job.getProcessInstanceKey());
        } catch (Exception error) {
            String reason = error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage();
            System.err.printf("failed type=%s element=%s reason=%s%n", job.getType(), job.getElementId(), reason);
            client.newFailCommand(job.getKey()).retries(Math.max(0, job.getRetries() - 1))
                    .retryBackoff(Duration.ofSeconds(5)).errorMessage(reason).send().join();
        }
    }
}
