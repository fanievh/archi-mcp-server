package net.vheerden.archi.mcp.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.archimatetool.model.FolderType;
import com.archimatetool.model.IArchimateElement;

import io.modelcontextprotocol.server.McpSyncServerExchange;
import io.modelcontextprotocol.spec.McpSchema;
import net.vheerden.archi.mcp.RepoFiles;
import net.vheerden.archi.mcp.handlers.HandlerRegistrar;
import net.vheerden.archi.mcp.handlers.SearchHandler;
import net.vheerden.archi.mcp.registry.CommandRegistry;
import net.vheerden.archi.mcp.response.ResponseFormatter;
import net.vheerden.archi.mcp.session.SessionManager;

/**
 * Approval mode is read once per tool call: when the call starts.
 *
 * <p>The approval bit belongs to the human, who can toggle it from Archi while a call runs on a server
 * thread. Every gate asks the dispatcher, so if each gate read the bit afresh, a toggle mid-call could
 * leave a reply whose disclosures and next steps describe one path (applied, or awaiting approval)
 * while the call took the other. Here the provider answers one value on its first read and the other
 * on every later read, which is a toggle at the worst moment; the reply must still be consistent and
 * the provider read exactly once.</p>
 *
 * <p>Driven through the real registry and call scope, as a client call is.</p>
 */
public class ApprovalSnapshotTest {

    private static final String SESSION = "approval-snapshot-session";

    private AutoRouteArmFixture.Ctx ctx;
    private MutationDispatcher dispatcher;
    private ArchiModelAccessorImpl accessor;
    private CommandRegistry registry;
    private final AtomicInteger reads = new AtomicInteger();
    /** What the provider answers on its first read; every later read answers the opposite. */
    private volatile boolean firstAnswer;
    /** When set, the provider answers this on every read, ignoring {@link #firstAnswer}. */
    private volatile Boolean steady;

    private final McpSyncServerExchange exchange = new McpSyncServerExchange(null) {
        @Override
        public String sessionId() {
            return SESSION;
        }
    };

    @Before
    public void setUp() {
        ctx = AutoRouteArmFixture.oneNoteInCorridor();
        dispatcher = AutoRouteArmFixture.newDispatcher(ctx.model);
        dispatcher.setApprovalModeProvider(() -> {
            int n = reads.getAndIncrement();
            Boolean fixed = steady;
            if (fixed != null) {
                return fixed;
            }
            return n == 0 ? firstAnswer : !firstAnswer;
        });
        AutoRouteArmFixture.StubEditorModelManager models = new AutoRouteArmFixture.StubEditorModelManager();
        models.setModels(List.of(ctx.model));
        accessor = new ArchiModelAccessorImpl(models, dispatcher);
        registry = new CommandRegistry();
        HandlerRegistrar.registerAll(accessor, new ResponseFormatter(), registry,
                new SessionManager(SearchHandler.VALID_TYPES, SearchHandler.VALID_LAYERS));
    }

    @After
    public void tearDown() {
        if (accessor != null) {
            accessor.dispose();
        }
    }

    // ---- a toggle during the call ---------------------------------------------------------------

    @Test
    public void shouldApplyAndSaySo_whenApprovalTurnsOnAfterTheCallStarted() {
        firstAnswer = false;

        String reply = call("auto-route-connections", args("viewId", AutoRouteArmFixture.VIEW_ID));

        assertEquals("approval is read once, when the call starts: " + reply, 1, reads.get());
        assertFalse("the call was applied, not proposed: " + reply, reply.contains("\"proposal\""));
        assertTrue("its disclosure says the routes were applied: " + reply,
                reply.contains("routes were applied through it"));
        assertFalse("and nothing speaks of a human decision: " + reply,
                reply.contains("waiting on the human's decision"));
        String steps = nextSteps(reply);
        assertTrue("the next steps speak of routes applied: " + steps, steps.contains("applied routes pass through a note"));
        assertFalse("and point at no approval: " + steps, steps.contains("pending the human's approval")
                || steps.contains("list-pending-approvals") || steps.contains("routes this call proposes"));
    }

    @Test
    public void shouldProposeAndSaySo_whenApprovalTurnsOffAfterTheCallStarted() {
        firstAnswer = true;

        String reply = call("auto-route-connections", args("viewId", AutoRouteArmFixture.VIEW_ID));

        assertEquals("approval is read once, when the call starts: " + reply, 1, reads.get());
        assertTrue("the call was proposed: " + reply, reply.contains("\"proposal\""));
        assertTrue("its disclosure speaks of the human's decision: " + reply,
                reply.contains("waiting on the human's decision"));
        assertFalse("not of routes already applied: " + reply,
                reply.contains("routes were applied through it"));
        String steps = nextSteps(reply);
        assertTrue("the next steps say the change awaits approval: " + steps,
                steps.contains("pending the human's approval and was NOT applied")
                        && steps.contains("list-pending-approvals")
                        && steps.contains("routes this call proposes pass through a note"));
        assertFalse("and not that routes were applied: " + steps, steps.contains("applied routes pass through a note"));
    }

    @Test
    public void shouldFollowTheNewMode_onTheNextCall() {
        firstAnswer = false;   // off for the first read, on from then on: the human turns it on mid-call

        String first = call("create-element", args("type", "BusinessActor", "name", "First"));
        assertEquals("one read for the first call", 1, reads.get());
        steady = Boolean.TRUE;   // and it stays on
        String second = call("create-element", args("type", "BusinessActor", "name", "Second"));

        assertEquals("one read for the second call", 1, reads.get());
        assertFalse("the first call applies: " + first, first.contains("\"proposal\""));
        assertTrue("the second call follows the mode as it now stands: " + second,
                second.contains("\"proposal\""));
        assertEquals("only the first actor exists", 1, actorCount());
    }

    // ---- one read per call, for each kind of change ---------------------------------------------

    @Test
    public void shouldReadTheModeOnce_forAMutatingCall() {
        firstAnswer = false;

        String reply = call("create-element", args("type", "BusinessActor", "name", "Applied"));

        assertEquals(reply, 1, reads.get());
        assertEquals("applied, as the mode stood when the call began: " + reply, 1, actorCount());
    }

    @Test
    public void shouldReadTheModeOnce_forABulkCall() {
        firstAnswer = false;

        String reply = call("bulk-mutate", args("operations", List.of(
                args("tool", "create-element", "params", args("type", "BusinessActor", "name", "One")),
                args("tool", "create-element", "params", args("type", "BusinessActor", "name", "Two")))));

        assertEquals(reply, 1, reads.get());
        assertEquals("both applied: " + reply, 2, actorCount());
    }

    @Test
    public void shouldReadTheModeOnce_forALayoutCall() {
        steady = Boolean.FALSE;

        String reply = call("auto-route-connections", args("viewId", AutoRouteArmFixture.VIEW_ID));

        assertEquals(reply, 1, reads.get());
    }

    // ---- outside a call ---------------------------------------------------------------------------

    @Test
    public void shouldReadTheLiveMode_whenNoCallIsInProgress() {
        steady = Boolean.TRUE;
        assertTrue(dispatcher.isApprovalRequired(SESSION));
        steady = Boolean.FALSE;
        assertFalse("outside a call each read is live", dispatcher.isApprovalRequired(SESSION));

        call("get-model-info", args());
        steady = Boolean.TRUE;

        assertTrue("a finished call leaves nothing pinned on the thread", dispatcher.isApprovalRequired(SESSION));
    }

    @Test
    public void shouldReadTheModeAtScopeEntry_notAtTheFirstGate() {
        steady = Boolean.TRUE;
        dispatcher.selection().enter(SESSION, null);
        try {
            steady = Boolean.FALSE;
            assertTrue("the mode as it stood when the call began", dispatcher.isApprovalRequired(SESSION));
            assertEquals(DispatchArm.AWAITING_APPROVAL, dispatcher.armFor(SESSION));
            assertEquals(Boolean.TRUE, dispatcher.getBatchStatus(SESSION).approvalRequired());
        } finally {
            dispatcher.selection().exit();
        }
        assertFalse(dispatcher.isApprovalRequired(SESSION));
    }

    // ---- source census ----------------------------------------------------------------------------

    /**
     * Only the dispatcher reads the provider, by a call or a method reference, and only in two places:
     * the call's snapshot and the live read outside a call. Any other read could see a value the call
     * did not start with.
     */
    @Test
    public void shouldReadTheProviderOnlyInTheDispatchersSnapshotAndFallback() throws IOException {
        Path root = locateRepoDirectory("net.vheerden.archi.mcp/src/net/vheerden/archi/mcp");
        Pattern read = Pattern.compile("\\.isApprovalModeOn\\(\\)|::isApprovalModeOn\\b");
        List<String> readers = new ArrayList<>();
        int inDispatcher = 0;
        try (Stream<Path> files = Files.walk(root)) {
            for (Path file : (Iterable<Path>) files.filter(p -> p.toString().endsWith(".java"))::iterator) {
                for (String line : Files.readAllLines(file)) {
                    String code = line.strip();
                    if (code.startsWith("*") || code.startsWith("//") || code.startsWith("/*")) {
                        continue;
                    }
                    Matcher m = read.matcher(code);
                    while (m.find()) {
                        if (file.getFileName().toString().equals("MutationDispatcher.java")) {
                            inDispatcher++;
                        } else {
                            readers.add(root.relativize(file) + ": " + code);
                        }
                    }
                }
            }
        }
        assertEquals("no other class reads the provider", List.of(), readers);
        assertEquals("the dispatcher reads it for the snapshot and the out-of-call fallback only",
                2, inDispatcher);
    }

    // ---- harness ----------------------------------------------------------------------------------

    private String call(String tool, Map<String, Object> args) {
        reads.set(0);
        McpSchema.CallToolResult result = registry.getToolSpecifications().stream()
                .filter(spec -> tool.equals(spec.tool().name()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Tool not registered: " + tool))
                .callHandler().apply(exchange, new McpSchema.CallToolRequest(tool, args));
        return ((McpSchema.TextContent) result.content().get(0)).text();
    }

    /** The reply's {@code nextSteps}, as JSON text; empty when it has none. */
    private static String nextSteps(String reply) {
        try {
            com.fasterxml.jackson.databind.JsonNode steps =
                    new com.fasterxml.jackson.databind.ObjectMapper().readTree(reply).path("nextSteps");
            assertTrue("this tool keeps its next steps in a compact reply: " + reply, steps.isArray() && steps.size() > 0);
            return steps.toString();
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }

    private static Map<String, Object> args(Object... keysAndValues) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < keysAndValues.length; i += 2) {
            map.put((String) keysAndValues[i], keysAndValues[i + 1]);
        }
        return map;
    }

    private long actorCount() {
        return ctx.model.getFolder(FolderType.BUSINESS).getElements().stream()
                .filter(e -> e instanceof IArchimateElement element
                        && "BusinessActor".equals(element.eClass().getName()))
                .count();
    }

    private static Path locateRepoDirectory(String relative) {
        return RepoFiles.path(relative);
    }
}
