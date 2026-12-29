package net.vheerden.archi.mcp.registry;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;
import net.vheerden.archi.mcp.handlers.HandlerRegistrar;
import net.vheerden.archi.mcp.handlers.SearchHandler;
import net.vheerden.archi.mcp.model.BaseTestAccessor;
import net.vheerden.archi.mcp.response.ResponseFormatter;
import net.vheerden.archi.mcp.session.SessionManager;

/**
 * The text every registered tool serves, read the way the text checks need it: the description, each
 * parameter text keyed by its path ({@code operations.tool} for a nested one), the sentences a text is made
 * of, and whether a sentence stands whole in a longer text.
 */
public final class ToolTexts {

    /**
     * Where one sentence ends and the next starts: after {@code . ! ? :} and whitespace, before a capital, a
     * quote, a backtick, a bracket or an asterisk; or at a line break.
     */
    private static final Pattern SENTENCE_BREAK =
            Pattern.compile("(?<=[.!?:])\\s+(?=[A-Z`'\"(*\\[])|\\n+");

    private ToolTexts() {
    }

    /** Every tool the server registers, in registration order. */
    public static List<McpSchema.Tool> registeredTools() {
        CommandRegistry registry = new CommandRegistry();
        SessionManager sessions = new SessionManager(SearchHandler.VALID_TYPES, SearchHandler.VALID_LAYERS);
        HandlerRegistrar.registerAll(new BaseTestAccessor(), new ResponseFormatter(), registry, sessions);
        List<McpSchema.Tool> tools = new ArrayList<>();
        for (McpServerFeatures.SyncToolSpecification spec : registry.getToolSpecifications()) {
            tools.add(spec.tool());
        }
        return tools;
    }

    /** The tool's parameter texts keyed by path, in schema order, nested object and array-item ones included. */
    public static Map<String, String> parameterTexts(McpSchema.Tool tool) {
        Map<String, String> texts = new LinkedHashMap<>();
        if (tool.inputSchema() != null && tool.inputSchema().properties() != null) {
            collect(tool.inputSchema().properties(), "", texts);
        }
        return texts;
    }

    @SuppressWarnings("unchecked")
    private static void collect(Map<String, Object> properties, String prefix, Map<String, String> texts) {
        for (Map.Entry<String, Object> entry : properties.entrySet()) {
            if (!(entry.getValue() instanceof Map)) {
                continue;
            }
            Map<String, Object> schema = (Map<String, Object>) entry.getValue();
            String path = prefix + entry.getKey();
            if (schema.get("description") instanceof String text && !text.isEmpty()) {
                texts.put(path, text);
            }
            if (schema.get("properties") instanceof Map<?, ?> nested) {
                collect((Map<String, Object>) nested, path + ".", texts);
            }
            if (schema.get("items") instanceof Map<?, ?> items && items.get("properties") instanceof Map<?, ?> nested) {
                collect((Map<String, Object>) nested, path + ".", texts);
            }
        }
    }

    /**
     * The parameter texts several tools share word for word under the same parameter name, such as
     * {@code modelId}: written once for all of them, so no one tool's pre-cut text is their source.
     */
    public static Map<String, Integer> sharedTextCounts(List<McpSchema.Tool> tools) {
        Map<String, Integer> counts = new HashMap<>();
        for (McpSchema.Tool tool : tools) {
            for (Map.Entry<String, String> p : parameterTexts(tool).entrySet()) {
                counts.merge(sharedKey(p.getKey(), p.getValue()), 1, Integer::sum);
            }
        }
        return counts;
    }

    /** The key {@link #sharedTextCounts} counts a parameter text under. */
    public static String sharedKey(String path, String text) {
        return path.substring(path.lastIndexOf('.') + 1) + "\u0000" + text;
    }

    /** The sentences {@code text} is made of. */
    public static List<String> sentences(String text) {
        List<String> out = new ArrayList<>();
        for (String piece : SENTENCE_BREAK.split(text)) {
            String s = piece.strip();
            if (!s.isEmpty()) {
                out.add(s);
            }
        }
        return out;
    }

    /**
     * Whether {@code sentence} stands whole in {@code text}: it starts at the start of a line or after the
     * end of another sentence, and ends at a line break, the end, or a space after its own closing
     * {@code . ! ? :}. A fragment cut from inside a
     * sentence, or a sentence reworded by one word, does not.
     */
    public static boolean standsWholeIn(String sentence, String text) {
        for (int i = text.indexOf(sentence); i >= 0; i = text.indexOf(sentence, i + 1)) {
            boolean start = i == 0 || text.charAt(i - 1) == '\n'
                    || (text.charAt(i - 1) == ' ' && i >= 2 && ".!?:".indexOf(text.charAt(i - 2)) >= 0);
            int end = i + sentence.length();
            boolean stop = end == text.length() || text.charAt(end) == '\n'
                    || (text.charAt(end) == ' ' && ".!?:".indexOf(sentence.charAt(sentence.length() - 1)) >= 0);
            if (start && stop) {
                return true;
            }
        }
        return false;
    }
}
