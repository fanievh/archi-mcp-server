package net.vheerden.archi.mcp.handlers;

import static org.junit.Assert.assertEquals;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.BeforeClass;
import org.junit.Test;

import io.modelcontextprotocol.spec.McpSchema;
import net.vheerden.archi.mcp.registry.PublishedText;
import net.vheerden.archi.mcp.registry.ToolTexts;

/**
 * A shortened tool text is made only of whole sentences copied word for word from the text the tool served
 * before it was shortened, so shortening can drop a sentence but never reword one.
 *
 * <p>The pre-cut text of every shortened tool is its guidance topic {@code archimate://tools/<name>}. Every
 * sentence of the served description and of each parameter text must stand whole in that topic. Three things
 * are exempt: the topic pointer itself; a parameter text several tools share word for word under the same name
 * (such as {@code modelId}), which is written once for all of them; and the sentences in {@link #ALLOWED}, each
 * with its reason. A paraphrase, a merged sentence or a fragment fails.</p>
 *
 * <p>A tool that was not shortened has no topic to compare with. Its own text is pinned instead
 * ({@link #UNSHORTENED_PINS}: a digest of its description and the parameter texts it does not share), so a
 * later edit fails here and must either give the tool a topic, which brings it under the sentence check, or
 * re-pin it in a reviewed change.</p>
 */
public class VerbatimShortTextTest {

    /** Served sentences that are not in the pre-cut text, keyed by tool, each mapped to its reason. */
    static final Map<String, Map<String, String>> ALLOWED = Map.of();

    /** Digest of each unshortened tool's own text: description plus the parameter texts it does not share. */
    static final Map<String, String> UNSHORTENED_PINS = new LinkedHashMap<>();

    private static void pin(String tool, String digest) {
        UNSHORTENED_PINS.put(tool, digest);
    }

    static {
        pin("get-model-info", "d60efc7fda3c74f5");
        pin("create-model", "55b915e30f0418a1");
        pin("save-model", "c88e2bac0a8d57a2");
        pin("get-models", "b5a5f2f06cf8ac42");
        pin("find-concept-usage", "57d36b801bffb0b9");
        pin("list-specializations", "e56dc4cf387805ee");
        pin("update-view", "4ce527ccba275c1a");
        pin("get-folders", "57e9cbdc93396c90");
        pin("get-folder-tree", "af1ec956dc010211");
        pin("end-batch", "0eac3fa6f204a35a");
        pin("get-batch-status", "e7cffd6ff045f0a6");
        pin("create-view", "b30439403bec8f19");
        pin("clone-view", "41138744aa2e7638");
        pin("get-specialization-usage", "d33fd75a19d336d5");
        pin("list-pending-approvals", "0f2b8f6c1d7f5342");
        pin("clear-view", "8558bc85eb503567");
        pin("detect-hub-elements", "e5e42ac514b6cbd7");
        pin("list-model-images", "9c56bf1b410af2e3");
        pin("delete-element", "9e5430f537140b46");
        pin("delete-relationship", "e9de756fb02503bf");
        pin("delete-view", "a7ff628f3a866718");
        pin("delete-folder", "78545e3f9b22b81d");
        pin("create-folder", "e8619a17b72f8cc5");
        pin("update-folder", "94acc9ed2fa4513a");
        pin("move-to-folder", "cfbcca854b1c3b4b");
        pin("get-session-filters", "2f9c78808821635e");
        pin("redo", "86275791b4049cb5");
        pin("get-guidance", "40e0495372a0b058");
    }

    private static List<McpSchema.Tool> tools;
    private static Map<String, Integer> shared;

    @BeforeClass
    public static void registerEveryTool() {
        tools = ToolTexts.registeredTools();
        shared = ToolTexts.sharedTextCounts(tools);
    }

    @Test
    public void everyShortenedText_shouldBeWholeSentencesOfItsPreCutText() {
        List<String> problems = new ArrayList<>();
        int checked = 0;
        for (McpSchema.Tool tool : tools) {
            String name = tool.name();
            if (!ResourceHandler.TOOL_TOPICS.contains(name)) {
                continue;
            }
            checked++;
            String topic = PublishedText.topic(name);
            if (topic.isEmpty()) {
                problems.add(name + ": topic not found");
                continue;
            }
            Map<String, String> allowed = ALLOWED.getOrDefault(name, Map.of());
            String pointer = ResourceHandler.toolTopicPointer(name);
            if (!tool.description().contains(pointer)) {
                problems.add(name + ": description does not name its topic");
            }
            check(name, "description", tool.description().replace(pointer, "\n"), topic, allowed, problems);
            for (Map.Entry<String, String> p : ToolTexts.parameterTexts(tool).entrySet()) {
                if (shared.getOrDefault(ToolTexts.sharedKey(p.getKey(), p.getValue()), 0) > 1) {
                    continue;
                }
                check(name, p.getKey(), p.getValue(), topic, allowed, problems);
            }
        }
        assertEquals("tools with a topic", ResourceHandler.TOOL_TOPICS.size(), checked);
        assertEquals("Served sentences that are not word for word in the tool's pre-cut text (its topic)",
                List.of(), problems);
    }

    private static void check(String tool, String where, String text, String topic, Map<String, String> allowed,
            List<String> problems) {
        for (String sentence : ToolTexts.sentences(text)) {
            if (!allowed.containsKey(sentence) && !ToolTexts.standsWholeIn(sentence, topic)) {
                problems.add(tool + " " + where + ": " + sentence);
            }
        }
    }

    @Test
    public void aReworded_orMergedSentence_shouldNotStandWhole() {
        String topic = "Use the name. A mistyped position resolves to the wrong one.\nNext line.";
        assertEquals(true, ToolTexts.standsWholeIn("A mistyped position resolves to the wrong one.", topic));
        assertEquals(false, ToolTexts.standsWholeIn("A mistyped position resolves wrongly.", topic));
        assertEquals(false, ToolTexts.standsWholeIn("position resolves to the wrong one.", topic));
        assertEquals(false, ToolTexts.standsWholeIn("Use the name. A mistyped", topic));
        assertEquals(List.of("Use the name.", "A mistyped position resolves to the wrong one.", "Next line."),
                ToolTexts.sentences(topic));
    }

    @Test
    public void everyUnshortenedTool_shouldKeepThePinnedText() throws Exception {
        List<String> problems = new ArrayList<>();
        List<String> seen = new ArrayList<>();
        for (McpSchema.Tool tool : tools) {
            if (ResourceHandler.TOOL_TOPICS.contains(tool.name())) {
                continue;
            }
            seen.add(tool.name());
            String digest = digest(tool);
            String pinned = UNSHORTENED_PINS.get(tool.name());
            if (!digest.equals(pinned)) {
                problems.add(tool.name() + " is " + digest + ", pinned " + pinned);
            }
        }
        for (String tool : UNSHORTENED_PINS.keySet()) {
            if (!seen.contains(tool)) {
                problems.add(tool + " is pinned but is no longer an unshortened tool");
            }
        }
        assertEquals("An unshortened tool's text changed: give it a topic (and so the sentence check), "
                + "or re-pin it in a reviewed change", List.of(), problems);
    }

    @Test
    public void everyAllowedSentence_shouldStillBeServed() {
        List<String> stale = new ArrayList<>();
        for (Map.Entry<String, Map<String, String>> entry : ALLOWED.entrySet()) {
            McpSchema.Tool tool = tools.stream().filter(t -> t.name().equals(entry.getKey())).findFirst()
                    .orElse(null);
            String all = tool == null ? "" : tool.description() + "\n"
                    + String.join("\n", ToolTexts.parameterTexts(tool).values());
            for (String sentence : entry.getValue().keySet()) {
                if (!all.contains(sentence)) {
                    stale.add(entry.getKey() + ": " + sentence);
                }
            }
        }
        assertEquals("Allowed sentences no longer served, remove them", List.of(), stale);
    }

    private static String digest(McpSchema.Tool tool) throws Exception {
        StringBuilder own = new StringBuilder(tool.description()).append('\n');
        for (Map.Entry<String, String> p : ToolTexts.parameterTexts(tool).entrySet()) {
            if (shared.getOrDefault(ToolTexts.sharedKey(p.getKey(), p.getValue()), 0) < 2) {
                own.append(p.getKey()).append('=').append(p.getValue()).append('\n');
            }
        }
        byte[] hash = MessageDigest.getInstance("SHA-256").digest(own.toString().getBytes(StandardCharsets.UTF_8));
        return HexFormat.of().formatHex(hash).substring(0, 16);
    }
}
