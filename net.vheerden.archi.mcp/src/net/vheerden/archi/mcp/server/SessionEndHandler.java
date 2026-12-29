package net.vheerden.archi.mcp.server;

import java.util.Objects;
import java.util.function.Consumer;

import org.eclipse.jetty.http.HttpMethod;
import org.eclipse.jetty.server.Handler;
import org.eclipse.jetty.server.Request;
import org.eclipse.jetty.server.Response;
import org.eclipse.jetty.util.Callback;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Jetty core {@link Handler.Wrapper} that notices a client ending its streamable MCP session, and tells
 * a listener the session's id so what the server keeps for that session can go with it.
 *
 * <p>A client ends a streamable session with an HTTP {@code DELETE} on {@code /mcp} carrying the
 * session's {@code Mcp-Session-Id}. The MCP SDK's transport closes the session but offers no hook to
 * learn of it, so this wrapper watches for the request at the HTTP layer instead. The listener is told
 * only when the response completes (or fails to be written) with a 2xx status, and before that
 * completion is passed on, so a reply Jetty writes on completion follows the release. An unknown
 * or refused id (a 404, or a 401/403 from an outer guard, which never reaches here) forgets
 * nothing. Every request passes through unchanged; this wrapper never writes a response of its
 * own.</p>
 *
 * <p>The legacy {@code /sse} transport has no such request: a session there ends only by going idle.</p>
 *
 * <p><b>Chain position.</b> Innermost, just above the servlet context, so only a request every guard
 * has admitted is observed.</p>
 */
public class SessionEndHandler extends Handler.Wrapper {

    private static final Logger logger = LoggerFactory.getLogger(SessionEndHandler.class);

    /** The header a streamable MCP request names its session with. */
    static final String SESSION_HEADER = "Mcp-Session-Id";

    private static final String STREAMABLE_PATH = "/mcp";

    private final Consumer<String> sessionEnded;

    /**
     * @param wrapped      the downstream handler (the servlet context holding both transports)
     * @param sessionEnded told the id of each session its client has ended
     */
    public SessionEndHandler(Handler wrapped, Consumer<String> sessionEnded) {
        super(wrapped);
        this.sessionEnded = Objects.requireNonNull(sessionEnded, "sessionEnded must not be null");
    }

    @Override
    public boolean handle(Request request, Response response, Callback callback) throws Exception {
        String sessionId = endedSessionId(request.getMethod(),
                request.getHttpURI() == null ? null : request.getHttpURI().getPath(),
                request.getHeaders().get(SESSION_HEADER));
        if (sessionId == null) {
            return super.handle(request, response, callback);
        }
        // Told before the completion is passed on, so the release does not trail it.
        Callback observed = new Callback.Nested(callback) {
            @Override
            public void succeeded() {
                tellIfEnded(response, sessionId);
                super.succeeded();
            }

            @Override
            public void failed(Throwable failure) {
                // the transport may have closed the session before the reply could be written
                tellIfEnded(response, sessionId);
                super.failed(failure);
            }
        };
        return super.handle(request, response, observed);
    }

    /**
     * The session a request would end if it succeeds: the {@code Mcp-Session-Id} of a {@code DELETE} on
     * the streamable endpoint; null for any other request. Jetty-free for unit testing.
     */
    static String endedSessionId(String method, String path, String sessionHeader) {
        if (!HttpMethod.DELETE.is(method) || path == null || sessionHeader == null || sessionHeader.isBlank()) {
            return null;
        }
        boolean streamable = path.equals(STREAMABLE_PATH) || path.startsWith(STREAMABLE_PATH + "/");
        return streamable ? sessionHeader.strip() : null;
    }

    static boolean isSuccess(int status) {
        return status >= 200 && status < 300;
    }

    private void tellIfEnded(Response response, String sessionId) {
        if (!isSuccess(response.getStatus())) {
            return;
        }
        try {
            sessionEnded.accept(sessionId);
        } catch (RuntimeException e) {
            logger.warn("Session-ended listener threw (ignored)", e);
        }
    }
}
