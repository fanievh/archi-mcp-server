package net.vheerden.archi.mcp.handlers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.Test;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;
import net.vheerden.archi.mcp.RepoFiles;
import net.vheerden.archi.mcp.model.BaseTestAccessor;
import net.vheerden.archi.mcp.registry.CommandRegistry;
import net.vheerden.archi.mcp.registry.ToolTexts;
import net.vheerden.archi.mcp.response.ResponseFormatter;
import net.vheerden.archi.mcp.session.SessionManager;

/**
 * A shortened tool description names a topic, {@code archimate://tools/<name>}, that holds the longer text it
 * used to carry. That promise is only worth something if the topic is there and still says more than the
 * description: this class reads every topic through {@code get-guidance}, as an agent would, and checks it
 * against the tool it belongs to.
 *
 * <p>The topic keeps the text the tool list carried before it was shortened, word for word: a
 * {@code ## Description} section and, under {@code ## Parameters}, one {@code ### `path`} section per parameter
 * text. So for each tool this asserts that every sentence the tool list serves (description and parameter
 * texts) stands whole in the topic as {@code get-guidance} returns it, so the topic holds everything the
 * description says and more, and that each parameter the topic names still exists. Parameter texts several
 * tools share word for word live in the shared-parameters topic instead. A parameter added after the cut (none
 * of whose text was removed) is the only kind a topic may leave out.</p>
 */
public class GuidanceTopicCoverageTest {

    private static final Pattern POINTER = Pattern.compile("archimate://tools/([a-z0-9-]+)");
    private static final Pattern PARAM_HEADING = Pattern.compile("(?m)^### `([^`]+)`\\n\\n");

    /** Parameters added after the descriptions were cut; no text was removed from them, so no topic holds them. */
    private static final List<String> ADDED_AFTER_THE_CUT = List.of(PropertyKeys.KEY);

    @Test
    public void everyShortenedDescription_shouldNameItsOwnTopic_andEveryTopicABelongingTool() {
        CommandRegistry commands = productionRegistry();
        TreeSet<String> named = new TreeSet<>();
        for (McpServerFeatures.SyncToolSpecification spec : commands.getToolSpecifications()) {
            Matcher m = POINTER.matcher(spec.tool().description());
            while (m.find()) {
                assertEquals(spec.tool().name() + " names another tool's topic", spec.tool().name(), m.group(1));
                named.add(m.group(1));
            }
        }
        assertEquals("the tools whose description names a topic are exactly the tools that have one",
                new TreeSet<>(ResourceHandler.TOOL_TOPICS), named);
    }

    @Test
    public void everyNamedTopic_shouldResolveThroughGetGuidance_andHoldEverySentenceTheToolServes() throws Exception {
        CommandRegistry commands = productionRegistry();
        Map<String, Integer> shared = ToolTexts.sharedTextCounts(commands.getToolSpecifications().stream()
                .map(McpServerFeatures.SyncToolSpecification::tool).toList());
        List<String> problems = new ArrayList<>();
        for (String name : ResourceHandler.TOOL_TOPICS) {
            McpSchema.Tool tool = toolSpec(commands, name).tool();
            String body = guidance(commands, "archimate://tools/" + name);
            if (body == null) {
                problems.add(name + ": get-guidance does not serve its topic");
                continue;
            }
            String served = tool.description().replace(ResourceHandler.toolTopicPointer(name), "\n");
            if (section(body, "## Description", "## Parameters") == null) {
                problems.add(name + ": the topic has no Description section");
            }
            for (String sentence : ToolTexts.sentences(served)) {
                if (!ToolTexts.standsWholeIn(sentence, body)) {
                    problems.add(name + ": the topic does not hold the served sentence \"" + sentence + "\"");
                }
            }

            Map<String, String> topicParams = parameters(body);
            Map<String, String> servedParams = new LinkedHashMap<>();
            collect(tool.inputSchema().properties(), "", servedParams);
            for (String param : topicParams.keySet()) {
                if (!servedParams.containsKey(param)) {
                    problems.add(name + ": the topic describes `" + param + "`, which the tool no longer has");
                }
            }
            for (Map.Entry<String, String> p : servedParams.entrySet()) {
                if (shared.getOrDefault(ToolTexts.sharedKey(p.getKey(), p.getValue()), 0) > 1) {
                    continue;
                }
                for (String sentence : ToolTexts.sentences(p.getValue())) {
                    if (!ToolTexts.standsWholeIn(sentence, body)) {
                        problems.add(name + ": the topic does not hold `" + p.getKey() + "`'s served sentence \""
                                + sentence + "\"");
                    }
                }
            }
            for (String param : servedParams.keySet()) {
                String leaf = param.substring(param.lastIndexOf('.') + 1);
                if (!topicParams.containsKey(param) && !ADDED_AFTER_THE_CUT.contains(leaf)) {
                    problems.add(name + ": the topic does not cover the parameter `" + param + "`");
                }
            }
        }
        assertEquals("Every topic a description names must be served and hold the detail the description left out",
                List.of(), problems);
    }

    /**
     * What the shorter assess-layout description left out is one call away. The fixture is the description as it
     * was before the cut, one sentence a line, so it does not move with the topic it checks.
     */
    @Test
    public void everySentenceOfTheFullAssessLayoutDescription_shouldBeReadThroughGetGuidance() throws Exception {
        String body = guidance(productionRegistry(), "archimate://tools/assess-layout");
        String[] sentences = RepoFiles.read(
                "net.vheerden.archi.mcp.tests/testdata/assess-layout-full-description.txt").split("\n");
        assertTrue("the fixture holds " + sentences.length + " sentences", sentences.length > 140);
        List<String> missing = new ArrayList<>();
        for (String sentence : sentences) {
            if (!ToolTexts.standsWholeIn(sentence, body)) {
                missing.add(sentence);
            }
        }
        assertEquals("Sentences get-guidance no longer returns", List.of(), missing);
    }

    @Test
    public void theSharedParameterTopic_shouldResolveThroughGetGuidance() throws Exception {
        String body = guidance(productionRegistry(), "archimate://tools/shared-parameters");
        assertNotNull("get-guidance must serve the shared-parameters topic", body);
        assertTrue(body.contains("`modelId`"));
    }

    @Test
    public void anUnknownTopic_shouldBeAnError_asAnyUnknownUriIs() throws Exception {
        Map<String, Object> envelope = invoke(productionRegistry(), "archimate://tools/no-such-tool");
        assertNull(envelope.get("result"));
        Map<?, ?> error = (Map<?, ?>) envelope.get("error");
        assertNotNull("an unknown topic must return a structured error", error);
        assertEquals("INVALID_PARAMETER", error.get("code"));
    }

    @Test
    public void theTopicPointer_shouldNameTheTopicAndTheToolThatReadsIt() {
        String pointer = ResourceHandler.toolTopicPointer("get-views");
        assertTrue(pointer.contains("archimate://tools/get-views"));
        assertTrue(pointer.contains("get-guidance"));
        assertFalse("the pointer is one short sentence", pointer.length() > 90);
    }

    // ---- helpers ------------------------------------------------------------------------------------

    private static String section(String body, String heading, String next) {
        int start = body.indexOf(heading + "\n\n");
        if (start < 0) {
            return null;
        }
        start += heading.length() + 2;
        int end = body.indexOf("\n\n" + next, start);
        return (end < 0 ? body.substring(start) : body.substring(start, end)).strip();
    }

    private static Map<String, String> parameters(String body) {
        Map<String, String> params = new LinkedHashMap<>();
        Matcher m = PARAM_HEADING.matcher(body);
        List<int[]> spans = new ArrayList<>();
        List<String> names = new ArrayList<>();
        while (m.find()) {
            spans.add(new int[] { m.start(), m.end() });
            names.add(m.group(1));
        }
        for (int i = 0; i < names.size(); i++) {
            int end = i + 1 < spans.size() ? spans.get(i + 1)[0] : body.length();
            params.put(names.get(i), body.substring(spans.get(i)[1], end).strip());
        }
        return params;
    }

    @SuppressWarnings("unchecked")
    private static void collect(Map<String, Object> properties, String prefix, Map<String, String> out) {
        if (properties == null) {
            return;
        }
        for (Map.Entry<String, Object> e : properties.entrySet()) {
            if (!(e.getValue() instanceof Map)) {
                continue;
            }
            Map<String, Object> prop = (Map<String, Object>) e.getValue();
            if (prop.get("description") instanceof String text && !text.isEmpty()) {
                out.put(prefix + e.getKey(), text);
            }
            collect((Map<String, Object>) prop.get("properties"), prefix + e.getKey() + ".", out);
            if (prop.get("items") instanceof Map<?, ?> items) {
                collect((Map<String, Object>) items.get("properties"), prefix + e.getKey() + ".", out);
            }
        }
    }

    private static String guidance(CommandRegistry commands, String uri) throws Exception {
        Map<?, ?> result = (Map<?, ?>) invoke(commands, uri).get("result");
        return result == null ? null : (String) result.get("content");
    }

    private static Map<String, Object> invoke(CommandRegistry commands, String uri) throws Exception {
        McpSchema.CallToolResult result = toolSpec(commands, "get-guidance").callHandler()
                .apply(null, new McpSchema.CallToolRequest("get-guidance", Map.of("uri", uri)));
        McpSchema.TextContent text = (McpSchema.TextContent) result.content().get(0);
        return new ObjectMapper().readValue(text.text(), new TypeReference<Map<String, Object>>() {});
    }

    private static McpServerFeatures.SyncToolSpecification toolSpec(CommandRegistry commands, String name) {
        return commands.getToolSpecifications().stream()
                .filter(s -> s.tool().name().equals(name))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Tool not registered: " + name));
    }

    private static CommandRegistry productionRegistry() {
        CommandRegistry commands = new CommandRegistry();
        HandlerRegistrar.registerAll(new BaseTestAccessor(), new ResponseFormatter(), commands,
                new SessionManager(SearchHandler.VALID_TYPES, SearchHandler.VALID_LAYERS));
        return commands;
    }
}
