package io.github.luisleznd.incident;

import io.camunda.client.CamundaClient;
import io.camunda.client.api.worker.JobWorker;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;

public final class Main {
    private Main() {}
    public static void main(String[] args) throws Exception {
        if (args.length == 1 && (args[0].equals("help") || args[0].equals("--help"))) {
            System.out.println("Usage: java -jar target/incident-escalation-0.1.0-SNAPSHOT.jar deploy|workers|scenario happy|breach|both");
            return;
        }
        boolean scenario = args.length == 2 && args[0].equals("scenario")
                && java.util.Set.of("happy", "breach", "both").contains(args[1]);
        if (!scenario && !(args.length == 1 && java.util.Set.of("deploy", "workers").contains(args[0]))) {
            throw new IllegalArgumentException("Usage: deploy | workers | scenario happy|breach|both");
        }
        try (CamundaClient client = ClientFactory.connect()) {
            client.newTopologyRequest().send().join();
            if (scenario) {
                ScenarioRunner.run(client, args[1]);
                return;
            }
            if (args[0].equals("deploy")) {
                var deployed = client.newDeployResourceCommand().addResourceFromClasspath("incident-escalation.bpmn").send().join();
                System.out.println("Deployed incident-escalation to Camunda 8; deployment=" + deployed.getKey());
                return;
            }
            Policy policy = new Policy(Path.of(System.getenv().getOrDefault("INCIDENT_CONFIG_DIR", "config")));
            Path reports = Path.of(System.getenv().getOrDefault("INCIDENT_REPORT_DIR", "reports"));
            try (JobWorker classify = client.newWorker().jobType("classify").handler(new ClassifyWorker(policy))
                         .name("incident-classify").timeout(Duration.ofSeconds(30)).pollInterval(Duration.ofMillis(200)).open();
                 JobWorker onCall = client.newWorker().jobType("on-call").handler(new OnCallWorker(policy))
                         .name("incident-on-call").timeout(Duration.ofSeconds(30)).pollInterval(Duration.ofMillis(200)).open();
                 JobWorker actions = client.newWorker().jobType("incident-actions").handler(new IncidentActionsWorker(reports))
                         .name("incident-actions").timeout(Duration.ofSeconds(30)).pollInterval(Duration.ofMillis(200)).open()) {
                CountDownLatch stop = new CountDownLatch(1);
                Runtime.getRuntime().addShutdownHook(new Thread(stop::countDown));
                System.out.println("Three workers ready: classify, on-call, incident-actions. Ctrl+C to stop.");
                stop.await();
            }
        }
    }
}
