package net.vheerden.archi.mcp.registry;

import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.BeforeClass;
import org.junit.Test;

import com.fasterxml.jackson.databind.ObjectMapper;

import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;
import net.vheerden.archi.mcp.handlers.HandlerRegistrar;
import net.vheerden.archi.mcp.handlers.SearchHandler;
import net.vheerden.archi.mcp.model.BaseTestAccessor;
import net.vheerden.archi.mcp.response.ResponseFormatter;
import net.vheerden.archi.mcp.session.SessionManager;

/**
 * Size budget for the tool list a client loads into its context.
 *
 * <p>Every tool's definition is sent to the client when it connects, and a client that shows only the
 * first 4,096 characters of a description hides whatever comes after. So the serialized {@code tools/list}
 * has a total budget, each description a ceiling under that client limit, and each parameter description
 * a small one. Detail that does not fit belongs in the tool's guidance topic, read with
 * {@code get-guidance}.</p>
 *
 * <p>The budgets yield to the warnings a description keeps (each a refusal, precondition, side effect, limit or
 * instruction an agent needs, most of them written after an agent made the mistake they prevent): text is cut
 * only where cutting cannot make an agent build a worse model. Every place the text goes past a budget is named
 * below with its reason: {@link #TOTAL_CEILING} for the whole list, {@link #LONG_DESCRIPTION_EXCEPTIONS} for a
 * description and {@link #LONG_PARAMETER_EXCEPTIONS} for a parameter text. An entry is a deliberate,
 * reviewable exception; it is not a way to make the test pass.</p>
 */
public class ToolListBudgetTest {

    /** The whole serialized tool list, in characters: the target. */
    static final int TOTAL_BUDGET = 230_000;
    /**
     * The whole serialized tool list, in characters: the ceiling it may not pass. It is above
     * {@link #TOTAL_BUDGET} because agents work better with the longer text. With shortened texts on most tools
     * the list was 313,000 characters, and in repeated runs of one view-building task fewer agents looked up
     * each component's relationships and more left elements out of the view. So only the nine tools in
     * {@link #LONG_DESCRIPTION_EXCEPTIONS} keep a rewritten text; every other tool serves its full text. The
     * ceiling is the size of the list as it stands: a new tool raises it by its own size, in the same reviewed
     * change, so that adding one does not mean cutting another's warnings.
     */
    static final int TOTAL_CEILING = 385_936;
    /** One tool description, in characters: under the 4,096 a client shows. */
    static final int DESCRIPTION_BUDGET = 4_000;
    /** One tool description, in characters: where Claude Code cuts it when it loads tools on demand. */
    static final int SEARCH_CLIENT_CUT = 16_384;
    /** One parameter description, in characters. */
    static final int PARAMETER_BUDGET = 200;

    private static final String KEPT_LONG = "its kept warnings do not fit 4,000 characters, and moving one to a "
            + "parameter or the topic would hide it from an agent, so the text stays long and its most damaging "
            + "warnings come first, for a client that cuts it at 4,096 (GuardPlacementTest pins the order)";

    private static final String FULL_TEXT = "serves its full text: agents did worse at building a view when most "
            + "tools' texts were shortened";

    /** Rewritten descriptions allowed past {@link #DESCRIPTION_BUDGET}, keyed by tool, with the reason. */
    static final Map<String, String> LONG_DESCRIPTION_EXCEPTIONS = Map.ofEntries(
            Map.entry("apply-element-spacing-recommendations", KEPT_LONG),
            Map.entry("apply-group-spacing-recommendations", KEPT_LONG),
            Map.entry("apply-spacing-recommendations", KEPT_LONG),
            Map.entry("arrange-groups", KEPT_LONG),
            Map.entry("assess-layout", KEPT_LONG),
            Map.entry("auto-route-connections", KEPT_LONG),
            Map.entry("bulk-mutate", KEPT_LONG),
            Map.entry("get-view-contents", KEPT_LONG),
            Map.entry("update-view-object", KEPT_LONG)
    );

    /**
     * Descriptions served whole and in their original order although they pass {@link #DESCRIPTION_BUDGET}. A
     * client that cuts at 4,096 characters loses their last sentences, which the tool's topic holds.
     */
    static final Map<String, String> FULL_TEXT_DESCRIPTIONS = Map.of(
            "add-to-view", FULL_TEXT,
            "adjust-view-spacing", FULL_TEXT,
            "auto-layout-and-route", FULL_TEXT,
            "layout-within-group", FULL_TEXT
    );

    private static String warnings(int count) {
        return "holds " + count + " kept warning" + (count == 1 ? "" : "s") + " about this parameter, which "
                + "belong in its own text";
    }

    private static final String VALUES = "names the values and meaning an agent needs to call it correctly, "
            + "restored after review found the shorter text left the agent guessing";

    /** Parameter texts allowed past {@link #PARAMETER_BUDGET}, keyed {@code tool.parameter}, with the reason. */
    static final Map<String, String> LONG_PARAMETER_EXCEPTIONS = Map.ofEntries(
            Map.entry("add-group-to-view.label", warnings(2)),
            Map.entry("add-group-to-view.parentViewObjectId", warnings(2)),
            Map.entry("add-group-to-view.recede", warnings(3)),
            Map.entry("add-image-to-model.images", warnings(7)),
            Map.entry("add-image-to-view.imagePath", warnings(2)),
            Map.entry("add-image-to-view.parentViewObjectId", warnings(1)),
            Map.entry("add-note-to-view.height", warnings(2)),
            Map.entry("add-note-to-view.parentViewObjectId", warnings(3)),
            Map.entry("add-to-view.autoSize", warnings(2)),
            Map.entry("add-to-view.autoConnect", warnings(1)),
            Map.entry("add-to-view.parentViewObjectId", warnings(3)),
            Map.entry("add-to-view.recede", warnings(3)),
            Map.entry("add-view-reference-to-view.parentViewObjectId", warnings(1)),
            Map.entry("apply-element-spacing-recommendations.iterationBudget", warnings(3)),
            Map.entry("apply-group-spacing-recommendations.dryRun", VALUES),
            Map.entry("apply-group-spacing-recommendations.iterationBudget", warnings(3)),
            Map.entry("apply-positions.connections.bendpoints", warnings(1)),
            Map.entry("apply-positions.connections.absoluteBendpoints", warnings(1)),
            Map.entry("apply-positions.positions.height", warnings(3)),
            Map.entry("apply-spacing-recommendations.iterationBudget", warnings(5)),
            Map.entry("arrange-groups.arrangement", VALUES),
            Map.entry("arrange-groups.spacing", warnings(2)),
            Map.entry("arrange-groups.groupIds", warnings(5)),
            Map.entry("assess-layout.includeViolatorIds", warnings(5)),
            Map.entry("assess-layout.scope", warnings(7)),
            Map.entry("auto-layout-and-route.mode", VALUES),
            Map.entry("auto-layout-and-route.targetRating", warnings(6)),
            Map.entry("auto-layout-and-route.labelPolicy", warnings(1)),
            Map.entry("auto-layout-and-route.keepArrangements", warnings(1)),
            Map.entry("auto-route-connections.force", warnings(2)),
            Map.entry("auto-route-connections.autoNudge", warnings(8)),
            Map.entry("auto-route-connections.mode", warnings(8)),
            Map.entry("bulk-mutate.operations", warnings(2)),
            Map.entry("bulk-mutate.operations.tool", warnings(1)),
            Map.entry("bulk-mutate.operations.as", warnings(1)),
            Map.entry("bulk-mutate.continueOnError", warnings(2)),
            Map.entry("change-element-type.changes.type", warnings(1)),
            Map.entry("change-element-type.invalidRelationships", warnings(4)),
            Map.entry("change-relationship-type.changes.type", warnings(1)),
            Map.entry("create-element.folderId", warnings(2)),
            Map.entry("create-element.source", warnings(1)),
            Map.entry("create-element.specialization", warnings(1)),
            Map.entry("create-relationship.specialization", warnings(1)),
            Map.entry("create-relationship.source", warnings(1)),
            Map.entry("create-specialization.imagePath", warnings(2)),
            Map.entry("export-view.format", warnings(1)),
            Map.entry("export-view.scale", warnings(3)),
            Map.entry("get-element.fields", warnings(1)),
            Map.entry("get-relationships.direction", VALUES),
            Map.entry("get-relationships.fields", warnings(3)),
            Map.entry("get-view-contents.fields", warnings(4)),
            Map.entry("get-view-contents.exclude", warnings(1)),
            Map.entry("get-view-contents.format", warnings(4)),
            Map.entry("layout-flat-view.autoLayoutChildren", warnings(1)),
            Map.entry("layout-within-group.groupViewObjectId", VALUES),
            Map.entry("layout-within-group.autoWidth", warnings(2)),
            Map.entry("layout-within-group.columns", warnings(13)),
            Map.entry("layout-within-group.recursive", warnings(6)),
            Map.entry("layout-within-group.recursiveChildren", warnings(5)),
            Map.entry("merge-elements.propertyPolicy", warnings(1)),
            Map.entry("merge-elements.selfRelationships", warnings(2)),
            Map.entry("merge-elements.collapseParallel", warnings(2)),
            Map.entry("optimize-group-order.arrangement", VALUES),
            Map.entry("remove-from-view.viewObjectId", VALUES),
            Map.entry("resize-elements-to-fit.wrapFit", warnings(1)),
            Map.entry("search-elements.format", VALUES),
            Map.entry("search-elements.fields", warnings(1)),
            Map.entry("search-relationships.fields", VALUES),
            Map.entry("search-relationships.query", warnings(1)),
            Map.entry("undo.steps", warnings(2)),
            Map.entry("update-element.specialization", warnings(3)),
            Map.entry("update-model.purpose", warnings(1)),
            Map.entry("update-relationship.specialization", warnings(3)),
            Map.entry("update-specialization.imagePath", warnings(4)),
            Map.entry("update-view-connection.bendpoints", warnings(2)),
            Map.entry("update-view-connection.absoluteBendpoints", warnings(3)),
            Map.entry("update-view-connection.labelPosition", VALUES),
            Map.entry("update-view-object.x", warnings(1)),
            Map.entry("update-view-object.y", warnings(1)),
            Map.entry("update-view-object.height", warnings(1)),
            Map.entry("update-view-object.text", warnings(3)),
            Map.entry("update-view-object.labelExpression", warnings(5)),
            Map.entry("update-view-object.anchorTarget", warnings(2)),
            Map.entry("update-view-object.anchorEdge", warnings(1)),
            Map.entry("add-connection-to-view.absoluteBendpoints", FULL_TEXT),
            Map.entry("add-connection-to-view.bendpoints", FULL_TEXT),
            Map.entry("add-connection-to-view.labelPosition", FULL_TEXT),
            Map.entry("add-image-to-model.filePath", FULL_TEXT),
            Map.entry("add-image-to-model.filename", FULL_TEXT),
            Map.entry("add-image-to-model.imageData", FULL_TEXT),
            Map.entry("add-image-to-model.images.filePath", FULL_TEXT),
            Map.entry("add-image-to-model.images.filename", FULL_TEXT),
            Map.entry("add-image-to-model.images.imageData", FULL_TEXT),
            Map.entry("add-image-to-model.images.url", FULL_TEXT),
            Map.entry("add-image-to-model.url", FULL_TEXT),
            Map.entry("add-image-to-view.borderColor", FULL_TEXT),
            Map.entry("add-note-to-view.position", FULL_TEXT),
            Map.entry("add-view-reference-to-view.referencedViewId", FULL_TEXT),
            Map.entry("adjust-view-spacing.recursive", FULL_TEXT),
            Map.entry("auto-connect-view.relationshipIds", FULL_TEXT),
            Map.entry("begin-batch.intent", FULL_TEXT),
            Map.entry("create-relationship.accessType", FULL_TEXT),
            Map.entry("create-relationship.influenceStrength", FULL_TEXT),
            Map.entry("delete-specialization.force", FULL_TEXT),
            Map.entry("export-view.inline", FULL_TEXT),
            Map.entry("export-view.outputDirectory", FULL_TEXT),
            Map.entry("get-or-create-element.folderId", FULL_TEXT),
            Map.entry("get-relationships.filterLayer", FULL_TEXT),
            Map.entry("get-relationships.format", FULL_TEXT),
            Map.entry("get-views.format", FULL_TEXT),
            Map.entry("layout-flat-view.categoryField", FULL_TEXT),
            Map.entry("layout-flat-view.sortBy", FULL_TEXT),
            Map.entry("search-and-create.createFolderId", FULL_TEXT),
            Map.entry("search-elements.dryRun", FULL_TEXT),
            Map.entry("search-relationships.format", FULL_TEXT),
            Map.entry("search-relationships.targetLayer", FULL_TEXT),
            Map.entry("set-session-filter.exclude", FULL_TEXT),
            Map.entry("set-session-filter.fields", FULL_TEXT),
            Map.entry("update-model.properties", FULL_TEXT),
            Map.entry("update-relationship.accessType", FULL_TEXT),
            Map.entry("update-relationship.influenceStrength", FULL_TEXT),
            Map.entry("update-specialization.clearImagePath", FULL_TEXT),
            Map.entry("update-specialization.newName", FULL_TEXT)
    );

    /**
     * Parameters several tools share whose full text passes {@link #PARAMETER_BUDGET}, keyed by parameter name,
     * with the longest text allowed.
     */
    static final Map<String, Integer> SHARED_LONG_PARAMETERS = Map.ofEntries(
            Map.entry("borderType", 519),
            Map.entry("deriveLineColor", 326),
            Map.entry("figureType", 821),
            Map.entry("fontName", 487),
            Map.entry("gradient", 339),
            Map.entry("imagePosition", 271),
            Map.entry("lineStyle", 662),
            Map.entry("modelId", 342),
            Map.entry("outlineOpacity", 286),
            Map.entry("textAlignment", 814),
            Map.entry("verticalTextAlignment", 428),
            Map.entry("x", 279),
            Map.entry("y", 279)
    );

    private static List<McpSchema.Tool> tools;
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @BeforeClass
    public static void registerEveryTool() {
        CommandRegistry registry = new CommandRegistry();
        SessionManager sessions = new SessionManager(SearchHandler.VALID_TYPES, SearchHandler.VALID_LAYERS);
        HandlerRegistrar.registerAll(new BaseTestAccessor(), new ResponseFormatter(), registry, sessions);
        tools = new ArrayList<>();
        for (McpServerFeatures.SyncToolSpecification spec : registry.getToolSpecifications()) {
            tools.add(spec.tool());
        }
    }

    @Test
    public void toolListShouldFitTheTotalBudget() throws Exception {
        String serialized = MAPPER.writeValueAsString(Map.of("tools", tools));
        assertTrue("tools/list is " + serialized.length() + " characters, over the ceiling of " + TOTAL_CEILING
                + ". Largest tools (whole definition, description):\n" + perToolSizes(),
                serialized.length() <= TOTAL_CEILING);
        assertTrue("tools/list is " + serialized.length() + " characters, within the budget of " + TOTAL_BUDGET
                + ": lower TOTAL_CEILING to the budget", serialized.length() > TOTAL_BUDGET);
    }

    @Test
    public void everyDescriptionShouldFitItsBudget() {
        List<String> over = new ArrayList<>();
        for (McpSchema.Tool tool : tools) {
            int length = tool.description() == null ? 0 : tool.description().length();
            if (length > DESCRIPTION_BUDGET && !LONG_DESCRIPTION_EXCEPTIONS.containsKey(tool.name())
                    && !FULL_TEXT_DESCRIPTIONS.containsKey(tool.name())) {
                over.add(tool.name() + " " + length);
            }
        }
        assertTrue(over.size() + " description(s) over " + DESCRIPTION_BUDGET + " characters:\n  "
                + String.join("\n  ", over), over.isEmpty());
    }

    /** Past this a client that loads tools on demand cuts a description, and an agent never sees the rest. */
    @Test
    public void everyDescriptionShouldFitWhatAClientThatSearchesToolsShows() {
        List<String> over = new ArrayList<>();
        for (McpSchema.Tool tool : tools) {
            if (tool.description() != null && tool.description().length() > SEARCH_CLIENT_CUT) {
                over.add(tool.name() + " " + tool.description().length());
            }
        }
        assertTrue(over.size() + " description(s) over " + SEARCH_CLIENT_CUT + " characters: " + over,
                over.isEmpty());
    }

    @Test
    public void everyParameterTextShouldFitItsBudget() {
        List<String> over = new ArrayList<>();
        for (McpSchema.Tool tool : tools) {
            Map<String, Object> properties = tool.inputSchema() == null ? null : tool.inputSchema().properties();
            if (properties != null) {
                collectLongTexts(tool.name(), properties, over);
            }
        }
        assertTrue(over.size() + " parameter text(s) over " + PARAMETER_BUDGET + " characters:\n  "
                + String.join("\n  ", over), over.isEmpty());
    }

    @Test
    public void everyExceptionShouldStillBeNeeded() {
        Map<String, Integer> lengths = new LinkedHashMap<>();
        for (McpSchema.Tool tool : tools) {
            Map<String, Object> properties = tool.inputSchema() == null ? null : tool.inputSchema().properties();
            if (properties != null) {
                collectLengths(tool.name(), properties, lengths);
            }
        }
        List<String> stale = new ArrayList<>();
        for (String key : LONG_PARAMETER_EXCEPTIONS.keySet()) {
            Integer length = lengths.get(key);
            if (length == null || length <= PARAMETER_BUDGET) {
                stale.add(key + (length == null ? " (no such parameter)" : " (" + length + ", within budget)"));
            }
        }
        for (Map.Entry<String, Integer> shared : SHARED_LONG_PARAMETERS.entrySet()) {
            int longest = lengths.entrySet().stream().filter(e -> e.getKey().endsWith("." + shared.getKey()))
                    .mapToInt(Map.Entry::getValue).filter(length -> length <= shared.getValue()).max().orElse(0);
            if (longest != shared.getValue()) {
                stale.add(shared.getKey() + " (longest shared text " + longest + ", listed " + shared.getValue() + ")");
            }
        }
        for (McpSchema.Tool tool : tools) {
            if ((LONG_DESCRIPTION_EXCEPTIONS.containsKey(tool.name())
                    || FULL_TEXT_DESCRIPTIONS.containsKey(tool.name())) && tool.description().length() <= DESCRIPTION_BUDGET) {
                stale.add(tool.name() + " (" + tool.description().length() + ", within budget)");
            }
        }
        List<String> named = new ArrayList<>(LONG_DESCRIPTION_EXCEPTIONS.keySet());
        named.addAll(FULL_TEXT_DESCRIPTIONS.keySet());
        for (String name : named) {
            if (tools.stream().noneMatch(t -> t.name().equals(name))) {
                stale.add(name + " (no such tool)");
            }
        }
        assertTrue("Exceptions no longer needed, remove them:\n  " + String.join("\n  ", stale), stale.isEmpty());
    }

    @SuppressWarnings("unchecked")
    private static void collectLongTexts(String path, Map<String, Object> properties, List<String> over) {
        for (Map.Entry<String, Object> entry : properties.entrySet()) {
            if (!(entry.getValue() instanceof Map)) {
                continue;
            }
            Map<String, Object> schema = (Map<String, Object>) entry.getValue();
            String key = path + "." + entry.getKey();
            Object description = schema.get("description");
            if (description instanceof String text && text.length() > PARAMETER_BUDGET
                    && !LONG_PARAMETER_EXCEPTIONS.containsKey(key)
                    && text.length() > SHARED_LONG_PARAMETERS.getOrDefault(entry.getKey(), 0)) {
                over.add(key + " " + text.length());
            }
            nested(schema).forEach(child -> collectLongTexts(key, child, over));
        }
    }

    @SuppressWarnings("unchecked")
    private static void collectLengths(String path, Map<String, Object> properties, Map<String, Integer> lengths) {
        for (Map.Entry<String, Object> entry : properties.entrySet()) {
            if (!(entry.getValue() instanceof Map)) {
                continue;
            }
            Map<String, Object> schema = (Map<String, Object>) entry.getValue();
            String key = path + "." + entry.getKey();
            if (schema.get("description") instanceof String text) {
                lengths.put(key, text.length());
            }
            nested(schema).forEach(child -> collectLengths(key, child, lengths));
        }
    }

    /** The property maps nested in a parameter: an object's properties, or an array's item properties. */
    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> nested(Map<String, Object> schema) {
        List<Map<String, Object>> children = new ArrayList<>();
        if (schema.get("properties") instanceof Map<?, ?> props) {
            children.add((Map<String, Object>) props);
        }
        if (schema.get("items") instanceof Map<?, ?> items && items.get("properties") instanceof Map<?, ?> props) {
            children.add((Map<String, Object>) props);
        }
        return children;
    }

    private static String perToolSizes() throws Exception {
        List<String[]> rows = new ArrayList<>();
        for (McpSchema.Tool tool : tools) {
            int whole = MAPPER.writeValueAsString(tool).length();
            int description = tool.description() == null ? 0 : tool.description().length();
            rows.add(new String[] {tool.name(), String.valueOf(whole), String.valueOf(description)});
        }
        rows.sort(Comparator.comparingInt((String[] row) -> Integer.parseInt(row[1])).reversed());
        StringBuilder out = new StringBuilder();
        for (String[] row : rows) {
            out.append("  ").append(row[0]).append(' ').append(row[1]).append(' ').append(row[2]).append('\n');
        }
        return out.toString();
    }
}
