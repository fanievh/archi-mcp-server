package net.vheerden.archi.mcp.server;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;

import org.eclipse.jetty.server.Handler;
import org.eclipse.jetty.server.Request;
import org.eclipse.jetty.server.Response;
import org.eclipse.jetty.server.Server;
import org.eclipse.jetty.server.ServerConnector;
import org.eclipse.jetty.util.Callback;
import org.junit.After;
import org.junit.Test;

/**
 * Tests for {@link SessionEndHandler}: a client's successful HTTP {@code DELETE} of its streamable
 * session is reported, and nothing else is.
 *
 * <p>Three layers: the Jetty-free decision; a real Jetty server whose inner handler answers a chosen
 * status, so the wrapper is seen reacting to the status the response completed with; and the real
 * {@link TransportConfig} server, where the MCP SDK itself answers the {@code DELETE}.</p>
 */
public class SessionEndHandlerTest {

    private static final String LOOPBACK = "127.0.0.1";

    private Server server;
    private final TransportConfig transportConfig = new TransportConfig();
    private final List<String> ended = new CopyOnWriteArrayList<>();

    @After
    public void tearDown() throws Exception {
        if (server != null) {
            server.stop();
        }
        transportConfig.stopServer();
    }

    // ---- the decision ---------------------------------------------------------------------------

    @Test
    public void shouldNameTheSession_onlyForADeleteOnTheStreamableEndpoint() {
        assertEquals("abc", SessionEndHandler.endedSessionId("DELETE", "/mcp", "abc"));
        assertEquals("abc", SessionEndHandler.endedSessionId("DELETE", "/mcp/", "abc"));
        assertNull("not a DELETE", SessionEndHandler.endedSessionId("POST", "/mcp", "abc"));
        assertNull("not a DELETE", SessionEndHandler.endedSessionId("GET", "/mcp", "abc"));
        assertNull("no session named", SessionEndHandler.endedSessionId("DELETE", "/mcp", null));
        assertNull("no session named", SessionEndHandler.endedSessionId("DELETE", "/mcp", " "));
        assertNull("the /sse transport has no such request", SessionEndHandler.endedSessionId("DELETE", "/sse", "abc"));
        assertNull("a path that only starts with the name", SessionEndHandler.endedSessionId("DELETE", "/mcpx", "abc"));
    }

    @Test
    public void shouldCountOnlyA2xxAsSuccess() {
        assertTrue(SessionEndHandler.isSuccess(200));
        assertTrue(SessionEndHandler.isSuccess(204));
        assertFalse(SessionEndHandler.isSuccess(404));
        assertFalse(SessionEndHandler.isSuccess(400));
        assertFalse(SessionEndHandler.isSuccess(500));
    }

    // ---- over HTTP, with a chosen inner status -----------------------------------------------------

    @Test(timeout = 15_000)
    public void shouldTellTheListener_whenTheDeleteSucceeds() throws Exception {
        int port = startAnswering(200);

        assertEquals(200, send(port, "DELETE", "/mcp", "session-a"));

        assertEquals("told before the reply was written", List.of("session-a"), ended);
    }

    @Test(timeout = 15_000)
    public void shouldTellTheListener_whenASuccessfulDeleteFailsToBeWritten() throws Exception {
        int port = startAnswering(200, true);

        send(port, "DELETE", "/mcp", "session-a");   // whatever the client sees of a failed exchange

        awaitEnded(1);
        assertEquals("the session was ended though its reply was lost", List.of("session-a"), ended);
    }

    @Test(timeout = 15_000)
    public void shouldTellNothing_whenARefusedDeleteFailsToBeWritten() throws Exception {
        int port = startAnswering(404, true);

        send(port, "DELETE", "/mcp", "unknown-session");

        assertEquals(List.of(), ended);
    }

    @Test(timeout = 15_000)
    public void shouldTellNothing_whenTheDeleteIsRefused() throws Exception {
        int port = startAnswering(404);

        // The inner handler here completes the exchange itself, and the wrapper tells before passing that
        // completion on, which is when Jetty writes this reply: any tell has happened once the status is read.
        assertEquals(404, send(port, "DELETE", "/mcp", "unknown-session"));

        assertEquals(List.of(), ended);
    }

    @Test(timeout = 15_000)
    public void shouldTellNothing_forARequestThatIsNotADelete() throws Exception {
        int port = startAnswering(200);   // any tell happens before the reply is written, as above

        assertEquals(200, send(port, "GET", "/mcp", "session-a"));
        assertEquals(200, send(port, "POST", "/mcp", "session-a"));

        assertEquals(List.of(), ended);
    }

    @Test(timeout = 15_000)
    public void shouldTellNothing_whenNoSessionIsNamed() throws Exception {
        int port = startAnswering(200);   // any tell happens before the reply is written, as above

        assertEquals(200, send(port, "DELETE", "/mcp", null));

        assertEquals(List.of(), ended);
    }

    // ---- over HTTP, through the real transport ----------------------------------------------------

    @Test(timeout = 20_000)
    public void shouldTellTheTransportsListener_whenAClientEndsItsSession() throws Exception {
        transportConfig.setSessionEndedListener(ended::add);
        transportConfig.startServer(0, LOOPBACK);
        int port = transportConfig.getPort();
        String sessionId = initialize(port);

        int status = send(port, "DELETE", "/mcp", sessionId);

        assertTrue("the SDK ends the session with a 2xx, got " + status, SessionEndHandler.isSuccess(status));
        awaitEnded(1);
        assertEquals("the id told is the one the session's calls carry", List.of(sessionId), ended);

        int again = send(port, "DELETE", "/mcp", sessionId);
        assertFalse("an ended session is unknown: " + again, SessionEndHandler.isSuccess(again));
        assertEquals("and ending it again tells nothing", List.of(sessionId), ended);
    }

    @Test(timeout = 20_000)
    public void shouldTellNothing_whenTheTransportDoesNotKnowTheSession() throws Exception {
        transportConfig.setSessionEndedListener(ended::add);
        transportConfig.startServer(0, LOOPBACK);

        int status = send(transportConfig.getPort(), "DELETE", "/mcp", "no-such-session");

        assertFalse("refused: " + status, SessionEndHandler.isSuccess(status));
        assertEquals(List.of(), ended);
    }

    // ---- harness ----------------------------------------------------------------------------------

    private int startAnswering(int status) throws Exception {
        return startAnswering(status, false);
    }

    /** With {@code fail}, the inner handler sets the status and then fails the exchange, as a lost write does. */
    private int startAnswering(int status, boolean fail) throws Exception {
        server = new Server();
        ServerConnector connector = new ServerConnector(server);
        connector.setHost(LOOPBACK);
        connector.setPort(0);
        server.addConnector(connector);
        server.setHandler(new SessionEndHandler(new Handler.Abstract() {
            @Override
            public boolean handle(Request request, Response response, Callback callback) {
                response.setStatus(status);
                if (fail) {
                    callback.failed(new java.io.IOException("the client went away"));
                } else {
                    callback.succeeded();
                }
                return true;
            }
        }, ended::add));
        server.start();
        return connector.getLocalPort();
    }

    private static int send(int port, String method, String path, String sessionId) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://" + LOOPBACK + ":" + port + path))
                .method(method, "POST".equals(method)
                        ? HttpRequest.BodyPublishers.ofString("{}") : HttpRequest.BodyPublishers.noBody());
        if (sessionId != null) {
            request.header(SessionEndHandler.SESSION_HEADER, sessionId);
        }
        try (HttpClient client = HttpClient.newHttpClient()) {
            return client.send(request.build(), HttpResponse.BodyHandlers.discarding()).statusCode();
        } catch (java.io.IOException lost) {
            return -1;   // the exchange failed before a reply arrived
        }
    }

    private static String initialize(int port) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://" + LOOPBACK + ":" + port + "/mcp"))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json, text/event-stream")
                .POST(HttpRequest.BodyPublishers.ofString("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\","
                        + "\"params\":{\"protocolVersion\":\"2025-06-18\",\"capabilities\":{},"
                        + "\"clientInfo\":{\"name\":\"test\",\"version\":\"1\"}}}"))
                .build();
        try (HttpClient client = HttpClient.newHttpClient()) {
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            assertEquals("initialize, body: " + response.body(), 200, response.statusCode());
            return response.headers().firstValue(SessionEndHandler.SESSION_HEADER).orElseThrow();
        }
    }

    /** The tell runs once the response has completed, which can be just after the client has read it. */
    private void awaitEnded(int count) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (ended.size() < count && System.nanoTime() < deadline) {
            Thread.sleep(10);
        }
    }
}
