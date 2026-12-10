package io.github.luisleznd.incident;

import io.camunda.client.CamundaClient;
import java.net.URI;

/** Explicit connection mode; both modes use the Camunda 8 Java client. */
public final class ClientFactory {
    private ClientFactory() {}
    public static CamundaClient connect() {
        String mode = System.getenv().getOrDefault("CAMUNDA_MODE", "self-managed");
        if (mode.equals("self-managed")) {
            return CamundaClient.newClientBuilder()
                    .restAddress(URI.create(required("CAMUNDA_REST_ADDRESS")))
                    .grpcAddress(URI.create(required("CAMUNDA_GRPC_ADDRESS")))
                    .build();
        }
        if (!mode.equals("saas")) throw new IllegalArgumentException("CAMUNDA_MODE must be saas or self-managed");
        return CamundaClient.newCloudClientBuilder()
                .withClusterId(required("CAMUNDA_CLUSTER_ID"))
                .withClientId(required("CAMUNDA_CLIENT_ID"))
                .withClientSecret(required("CAMUNDA_CLIENT_SECRET"))
                .withRegion(required("CAMUNDA_CLUSTER_REGION"))
                .build();
    }
    private static String required(String key) {
        String value = System.getenv(key);
        if (value == null || value.isBlank()) throw new IllegalArgumentException("Set " + key + " for the selected Camunda connection mode");
        return value;
    }
}
