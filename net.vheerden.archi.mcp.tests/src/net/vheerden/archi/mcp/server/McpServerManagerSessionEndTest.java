package net.vheerden.archi.mcp.server;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Field;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;

import org.junit.After;
import org.junit.Test;

import net.vheerden.archi.mcp.handlers.SearchHandler;
import net.vheerden.archi.mcp.session.SessionManager;

/**
 * The manager connects its transport to its session manager: a client ending its streamable session
 * with a successful HTTP {@code DELETE} reaches the session manager, which tells its eviction listener.
 *
 * <p>Runs without OSGi. The manager's own start needs the platform, so, as in
 * {@link McpServerManagerFailedStartTest}, the session manager is written into its private field and
 * the transport is started directly.</p>
 */
public class McpServerManagerSessionEndTest {

    private static final String LOOPBACK = "127.0.0.1";

    private final TransportConfig transport = new TransportConfig();
    private final McpServerManager manager = new McpServerManager(transport);
    private final List<String> evicted = new CopyOnWriteArrayList<>();

    @After
    public void tearDown() {
        transport.stopServer();
    }

    @Test(timeout = 20_000)
    public void shouldForgetTheSessionInTheSessionManager_whenItsClientEndsIt() throws Exception {
        SessionManager sessions = new SessionManager(SearchHandler.VALID_TYPES, SearchHandler.VALID_LAYERS);
        sessions.setSessionEvictionListener(evicted::add);
        Field field = McpServerManager.class.getDeclaredField("sessionManager");
        field.setAccessible(true);
        field.set(manager, sessions);
        transport.startServer(0, LOOPBACK);
        URI endpoint = URI.create("http://" + LOOPBACK + ":" + transport.getPort() + "/mcp");

        String sessionId;
        int status;
        try (HttpClient client = HttpClient.newHttpClient()) {
            HttpResponse<String> initialized = client.send(HttpRequest.newBuilder(endpoint)
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json, text/event-stream")
                    .POST(HttpRequest.BodyPublishers.ofString("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\","
                            + "\"params\":{\"protocolVersion\":\"2025-06-18\",\"capabilities\":{},"
                            + "\"clientInfo\":{\"name\":\"test\",\"version\":\"1\"}}}"))
                    .build(), HttpResponse.BodyHandlers.ofString());
            assertEquals("initialize, body: " + initialized.body(), 200, initialized.statusCode());
            sessionId = initialized.headers().firstValue(SessionEndHandler.SESSION_HEADER).orElseThrow();
            status = client.send(HttpRequest.newBuilder(endpoint).DELETE()
                    .header(SessionEndHandler.SESSION_HEADER, sessionId).build(),
                    HttpResponse.BodyHandlers.discarding()).statusCode();
        }

        assertTrue("the transport ends the session: " + status, SessionEndHandler.isSuccess(status));
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (evicted.isEmpty() && System.nanoTime() < deadline) {
            Thread.sleep(10);
        }
        assertEquals(List.of(sessionId), evicted);
    }
}
