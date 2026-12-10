package io.github.luisleznd.incident;

import io.camunda.client.CamundaClient;

/** Only Camunda's hosted cloud client; there is no self-managed or Camunda 7 fallback. */
public final class Saas {
    private Saas() {}
    public static CamundaClient connect() {
        return CamundaClient.newCloudClientBuilder()
                .withClusterId(required("CAMUNDA_CLUSTER_ID"))
                .withClientId(required("CAMUNDA_CLIENT_ID"))
                .withClientSecret(required("CAMUNDA_CLIENT_SECRET"))
                .withRegion(required("CAMUNDA_CLUSTER_REGION"))
                .build();
    }
    private static String required(String key) {
        String value = System.getenv(key);
        if (value == null || value.isBlank()) throw new IllegalArgumentException("Set " + key + " from Camunda SaaS Console");
        return value;
    }
}
