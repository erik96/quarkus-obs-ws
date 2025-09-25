import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import config.ObsAction;
import config.ObsAuth;
import config.ObsConfig;
import io.quarkus.websockets.next.BasicWebSocketConnector;
import io.quarkus.websockets.next.WebSocketClientConnection;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.net.URI;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

@ApplicationScoped
public class ObsWsClient {

    @Inject BasicWebSocketConnector connector;
    private static final ObjectMapper M = new ObjectMapper();

    private URI toUri(ObsConfig cfg) {
        String scheme = cfg.tls() ? "wss" : "ws";
        String path = cfg.path().startsWith("/") ? cfg.path() : "/" + cfg.path();
        return URI.create(scheme + "://" + cfg.host() + ":" + cfg.port() + path);
    }

    public int doRecordingAction(ObsConfig cfg, ObsAction action) {
        String requestId = UUID.randomUUID().toString();
        CountDownLatch gotHello = new CountDownLatch(1);
        CountDownLatch identified = new CountDownLatch(1);
        CountDownLatch gotResponse = new CountDownLatch(1);

        final int waitSeconds = Math.max(0, cfg.waitSeconds());
        final Duration wait = waitSeconds == 0 ? Duration.ofDays(3650) : Duration.ofSeconds(waitSeconds);

        final WebSocketClientConnection conn = connector
                .baseUri(toUri(cfg))
                .onTextMessage((c, msg) -> {
                    try {
                        JsonNode root = M.readTree(msg);
                        int op = root.path("op").asInt(-1);
                        JsonNode d = root.path("d");

                        switch (op) {
                            case 0: { // Hello
                                gotHello.countDown();

                                int rpcVersion = d.path("rpcVersion").asInt(1);
                                String authField = null;

                                JsonNode authNode = d.path("authentication");
                                boolean serverRequiresAuth = authNode != null && !authNode.isMissingNode() && !authNode.isNull();

                                if (serverRequiresAuth && cfg.password() != null && !cfg.password().isBlank()) {
                                    String salt = authNode.path("salt").asText("");
                                    String challenge = authNode.path("challenge").asText("");
                                    authField = ObsAuth.compute(cfg.password(), salt, challenge);
                                }

                                ObjectNode identify = M.createObjectNode();
                                identify.put("op", 1);
                                ObjectNode idData = identify.putObject("d");
                                idData.put("rpcVersion", rpcVersion);
                                idData.put("eventSubscriptions", 0); // not listening to events
                                if (authField != null) {
                                    idData.put("authentication", authField);
                                }
                                c.sendTextAndAwait(identify.toString());
                                break;
                            }

                            case 2: // Identified
                                identified.countDown();
                                break;

                            case 7: // RequestResponse
                                if (d.path("requestId").asText("").equals(requestId)) {
                                    System.out.println(d.toPrettyString());
                                    gotResponse.countDown();
                                    c.closeAndAwait();
                                }
                                break;

                            default:
                                // ignore other frames for now
                        }
                    } catch (Exception e) {
                        e.printStackTrace(System.err);
                    }
                })
                .onError((c, t) -> t.printStackTrace(System.err))
                .connectAndAwait();

        try {
            // Wait for Hello → Identify exchange
            gotHello.await(5, TimeUnit.SECONDS);
            // Wait until Identified before sending the request
            identified.await(5, TimeUnit.SECONDS);

            // Build Request (op=6) for the action, empty requestData
            ObjectNode request = M.createObjectNode();
            request.put("op", 6);
            ObjectNode d = request.putObject("d");
            d.put("requestType", action.name());
            d.put("requestId", requestId);
            d.putObject("requestData");

            conn.sendTextAndAwait(request.toString());

            if (!gotResponse.await(wait.toSeconds(), TimeUnit.SECONDS)) {
                System.err.println("Timed out waiting for OBS response to " + action);
                conn.closeAndAwait();
                return 2;
            }
            return 0;
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            System.err.println("Interrupted while waiting.");
            return 1;
        } catch (Exception e) {
            e.printStackTrace(System.err);
            return 1;
        }
    }
}
