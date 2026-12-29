package net.vheerden.archi.mcp.handlers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.Before;
import org.junit.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import io.modelcontextprotocol.server.McpServerFeatures.SyncToolSpecification;
import io.modelcontextprotocol.spec.McpSchema;
import net.vheerden.archi.mcp.model.BaseTestAccessor;
import net.vheerden.archi.mcp.registry.CommandRegistry;
import net.vheerden.archi.mcp.response.CostEstimator;
import net.vheerden.archi.mcp.response.ResponseFormatter;
import net.vheerden.archi.mcp.response.dto.ElementDto;
import net.vheerden.archi.mcp.response.dto.RelationshipDto;
import net.vheerden.archi.mcp.response.dto.ViewContentsDto;
import net.vheerden.archi.mcp.response.dto.ViewDto;

/**
 * Runs each tool that offers a dry run twice, once dry and once for real, and compares what the estimate
 * said with the reply that came back, whatever the elements hold.
 */
public class DryRunAgainstTheReplyTest {

    private static final double TOLERANCE = 0.20;
    private static final int ROWS = 120;
    private static final List<String> PRESETS = List.of("minimal", "standard", "full");

    private final ObjectMapper mapper = new ObjectMapper();
    private HubModel model;
    private CommandRegistry registry;

    @Before
    public void setUp() {
        model = new HubModel();
        registry = new CommandRegistry();
        ResponseFormatter formatter = new ResponseFormatter();
        new SearchHandler(model, formatter, registry, null).registerTools();
        new ViewHandler(model, formatter, registry, null).registerTools();
        new TraversalHandler(model, formatter, registry, null).registerTools();
    }

    @Test
    public void elementEstimates_shouldFollowTheReply_whateverTheElementsHold() throws Exception {
        for (Map.Entry<String, Map<String, Object>> call : elementCalls().entrySet()) {
            for (String preset : PRESETS) {
                for (int documentation : new int[] {0, 117, 900}) {
                    model.documentation = "d".repeat(documentation);
                    Map<String, Object> args = new HashMap<>(call.getValue());
                    args.put("fields", preset);
                    assertWithinContract(call.getKey(), args, "documentation of " + documentation);
                }
            }
        }
    }

    @Test
    public void elementEstimates_shouldFollowAnExcludedField() throws Exception {
        model.documentation = "d".repeat(900);
        for (Map.Entry<String, Map<String, Object>> call : elementCalls().entrySet()) {
            Map<String, Object> args = new HashMap<>(call.getValue());
            args.put("exclude", List.of("documentation"));
            assertWithinContract(call.getKey(), args, "documentation excluded");
        }
    }

    @Test
    public void elementEstimates_shouldDiffer_atOneCount_whenTheDocumentationDoes() throws Exception {
        for (Map.Entry<String, Map<String, Object>> call : elementCalls().entrySet()) {
            model.documentation = "";
            JsonNode brief = dryRun(call.getKey(), call.getValue());
            model.documentation = "d".repeat(900);
            JsonNode wordy = dryRun(call.getKey(), call.getValue());
            assertEquals(brief.get("estimatedResultCount"), wordy.get("estimatedResultCount"));
            assertTrue(call.getKey() + " " + brief + " " + wordy,
                    wordy.get("estimatedTokens").asInt() - brief.get("estimatedTokens").asInt() > ROWS * 900 / 4);
        }
    }

    @Test
    public void traversalAndDepthOne_shouldFollowTheReply() throws Exception {
        for (String preset : PRESETS) {
            assertWithinContract("get-relationships",
                    Map.of("elementId", id(0), "depth", 1, "fields", preset), "depth 1");
            assertWithinContract("get-relationships",
                    Map.of("elementId", id(0), "traverse", true, "maxDepth", 1, "fields", preset), "traverse");
        }
    }

    @Test
    public void statedSaving_shouldBeTheOneAMinimalDryRunShows() throws Exception {
        Map<String, Map<String, Object>> calls = new HashMap<>(elementCalls());
        calls.put("get-relationships  ", Map.of("elementId", id(0), "traverse", true, "maxDepth", 1));
        model.documentation = "d".repeat(900);
        model.elements = 400; // large enough at standard for every call to be offered the smaller preset
        for (Map.Entry<String, Map<String, Object>> call : calls.entrySet()) {
            JsonNode standard = dryRun(call.getKey(), withFields(call.getValue(), "standard"));
            int minimal = dryRun(call.getKey(), withFields(call.getValue(), "minimal")).get("estimatedTokens").asInt();
            Matcher stated = Pattern.compile("fields=minimal \\(~(\\d+) tokens, ~(\\d+)% reduction\\)")
                    .matcher(standard.get("recommendation").asText());
            assertTrue(call + ": " + standard, stated.find());
            assertEquals(call + ": tokens", minimal, Integer.parseInt(stated.group(1)));
            assertEquals(call + ": saving", (int) ((1.0 - (double) minimal / standard.get("estimatedTokens").asInt())
                    * 100), Integer.parseInt(stated.group(2)));
        }
    }

    @Test
    public void recommendedPreset_shouldFollowTheStandardFigure_whateverPresetIsAskedFor() throws Exception {
        for (String tool : List.of("search-elements", "get-view-contents")) {
            for (int documentation : new int[] {0, 900}) {
                model.documentation = "d".repeat(documentation);
                model.elements = documentation == 0 ? 30 : ROWS;
                String expected = CostEstimator.recommendPreset(dryRun(tool,
                        withFields(elementCalls().get(tool), "standard")).get("estimatedTokens").asInt());
                assertEquals("fixture: " + tool, documentation == 0 ? "standard" : "minimal with filters", expected);
                for (String preset : PRESETS) {
                    JsonNode dryRun = dryRun(tool, withFields(elementCalls().get(tool), preset));
                    assertEquals(tool + " " + preset + ": " + dryRun, expected,
                            dryRun.get("recommendedPreset").asText());
                }
            }
        }
    }

    private static Map<String, Object> withFields(Map<String, Object> args, String preset) {
        Map<String, Object> all = new HashMap<>(args);
        all.put("fields", preset);
        return all;
    }

    @Test
    public void aSearchThatFindsNothing_shouldCostTheEnvelopeAlone() throws Exception {
        model.elements = 0;
        assertEquals(70, dryRun("search-elements", Map.of("query", "")).get("estimatedTokens").asInt());
    }

    @Test
    public void fourTools_shouldSayTheyPriceJson_forAGraphOrASummary() throws Exception {
        for (String tool : List.of("search-elements", "search-relationships", "get-views", "get-relationships")) {
            for (String format : List.of("graph", "summary")) {
                Map<String, Object> args = new HashMap<>(argumentsOf(tool));
                args.put("format", format);
                String stated = String.valueOf(dryRun(tool, args).get("assumptions"));
                assertTrue(tool + " " + format + ": " + stated,
                        stated.contains("prices format=json") && stated.contains("format=" + format));
            }
            assertNull(tool, dryRun(tool, argumentsOf(tool)).get("assumptions"));
        }
        Map<String, Object> traverse = Map.of("elementId", id(0), "traverse", true, "format", "graph");
        assertTrue(String.valueOf(dryRun("get-relationships", traverse).get("assumptions"))
                .contains("prices format=json"));
    }

    @Test
    public void viewContents_shouldNotSayItPricesJson_becauseItPricesEveryFormat() throws Exception {
        for (String format : List.of("json", "graph", "summary", "tree")) {
            assertNull(format, dryRun("get-view-contents", Map.of("viewId", "view", "format", format))
                    .get("assumptions"));
        }
    }

    @Test
    public void pagedTools_shouldStateThePageAndTheCursor_whenTheMatchesExceedTheLimit() throws Exception {
        for (String tool : List.of("search-elements", "search-relationships", "get-views")) {
            Map<String, Object> args = new HashMap<>(argumentsOf(tool));
            args.put("limit", 2);
            JsonNode dryRun = dryRun(tool, args);
            String stated = String.valueOf(dryRun.get("assumptions"));
            assertTrue(tool + ": " + stated, stated.contains("all " + dryRun.get("estimatedResultCount").asInt())
                    && stated.contains("at most 2") && stated.contains("cursor"));
        }
    }

    @Test
    public void depthThree_shouldStateTheConnectivityItAssumes() throws Exception {
        assertTrue(String.valueOf(dryRun("get-relationships", Map.of("elementId", id(0), "depth", 3))
                .get("assumptions")).contains("assumes a typical"));
        assertNull(dryRun("get-relationships", Map.of("elementId", id(0), "depth", 2)).get("assumptions"));
    }

    @Test
    public void aTraversal_shouldCountOnlyTheElementsItReturns() throws Exception {
        // The last relationship of the hub ends on another relationship, which is not an element.
        model.elements = 4;
        model.endsOnRelationship = true;
        Map<String, Object> args = Map.of("elementId", id(0), "traverse", true, "maxDepth", 1);
        JsonNode result = mapper.readTree(call("get-relationships", args)).get("result");
        int summaries = 0;
        for (JsonNode relationship : result.get("hops").get(0).get("relationships")) {
            summaries += relationship.has("connectedElement") ? 1 : 0;
        }
        assertEquals(3, summaries);
        assertEquals(3, result.get("traversalSummary").get("totalElementsDiscovered").asInt());
        assertEquals(4, result.get("traversalSummary").get("totalRelationships").asInt());
        assertEquals(7, dryRun("get-relationships", args).get("estimatedResultCount").asInt());
    }

    /** Every call whose reply carries whole element rows. */
    private static Map<String, Map<String, Object>> elementCalls() {
        return Map.of("search-elements", argumentsOf("search-elements"),
                "get-view-contents", Map.of("viewId", "view"),
                "get-relationships", Map.of("elementId", id(0), "depth", 2),
                "get-relationships ", Map.of("elementId", id(0), "depth", 3));
    }

    private static Map<String, Object> argumentsOf(String tool) {
        return switch (tool) {
            case "search-elements", "search-relationships" -> Map.of("query", "", "limit", 500);
            case "get-views" -> Map.of();
            default -> Map.of("elementId", id(0));
        };
    }

    private void assertWithinContract(String tool, Map<String, Object> args, String shape) throws Exception {
        String reply = call(tool, args);
        JsonNode envelope = mapper.readTree(reply);
        assertEquals(tool + ": the reply must be whole to be compared",
                envelope.get("_meta").get("totalCount"), envelope.get("_meta").get("resultCount"));
        int estimated = dryRun(tool, args).get("estimatedTokens").asInt();
        double served = reply.length() / 4.0;
        assertTrue(String.format("%s %s with %s: estimated %d, served %.0f", tool, args, shape, estimated, served),
                Math.abs(estimated - served) <= TOLERANCE * served);
    }

    private JsonNode dryRun(String tool, Map<String, Object> args) throws Exception {
        Map<String, Object> dry = new HashMap<>(args);
        dry.put("dryRun", true);
        return mapper.readTree(call(tool, dry)).get("dryRun");
    }

    private String call(String tool, Map<String, Object> args) {
        String name = tool.trim();
        SyncToolSpecification spec = registry.getToolSpecifications().stream()
                .filter(s -> s.tool().name().equals(name)).findFirst().orElseThrow();
        McpSchema.CallToolResult result = spec.callHandler().apply(null,
                new McpSchema.CallToolRequest(name, args));
        String text = ((McpSchema.TextContent) result.content().get(0)).text();
        assertFalse(text, Boolean.TRUE.equals(result.isError()));
        return text;
    }

    private static String id(int index) {
        return String.format("id-%032d", index);
    }

    /** One element related to every other, in ids and names as long as the ones Archi writes. */
    private static final class HubModel extends BaseTestAccessor {

        private int elements = ROWS;
        private String documentation = "";
        private boolean endsOnRelationship;

        HubModel() {
            super(true);
        }

        private ElementDto element(int index) {
            return ElementDto.standard(id(index), String.format("An application named %05d", index),
                    "ApplicationComponent", null, "Application",
                    documentation.isEmpty() ? null : documentation, List.of());
        }

        private RelationshipDto spoke(int index) {
            String target = endsOnRelationship && index == elements ? id(100_001) : id(index);
            // The widths of relationship rows are typical ones, so these are typical relationships.
            return new RelationshipDto(id(100_000 + index), "", "AssociationRelationship", null, id(0), target,
                    false, "r".repeat(79), List.of(Map.of("key", "criticality", "value", "high")),
                    "An application named 00000", "An application named 00001", null, null, null);
        }

        private List<ElementDto> all() {
            List<ElementDto> all = new ArrayList<>();
            for (int i = 0; i < elements; i++) {
                all.add(element(i));
            }
            return all;
        }

        private List<RelationshipDto> spokes() {
            List<RelationshipDto> spokes = new ArrayList<>();
            for (int i = 1; i < elements + (endsOnRelationship ? 1 : 0); i++) {
                spokes.add(spoke(i));
            }
            return spokes;
        }

        @Override
        public Optional<ElementDto> getElementById(String id) {
            return all().stream().filter(e -> e.id().equals(id)).findFirst();
        }

        @Override
        public List<ElementDto> getElementsByIds(List<String> ids) {
            return all().stream().filter(e -> ids.contains(e.id())).toList();
        }

        @Override
        public List<ElementDto> searchElements(String query, String typeFilter, String layerFilter,
                String specializationFilter) {
            return all();
        }

        @Override
        public List<RelationshipDto> searchRelationships(String query, String typeFilter, String sourceLayerFilter,
                String targetLayerFilter, String specializationFilter) {
            return spokes();
        }

        @Override
        public List<RelationshipDto> getRelationshipsForElement(String elementId) {
            return id(0).equals(elementId) ? spokes() : spokes().stream()
                    .filter(r -> r.targetId().equals(elementId)).flatMap(r -> List.of(r, r).stream()).toList();
        }

        @Override
        public List<ViewDto> getViews(String viewpointFilter) {
            return List.of(view(1), view(2), view(3));
        }

        private static ViewDto view(int index) {
            return new ViewDto(id(200_000 + index), "A view of applications " + index, null, "Views");
        }

        @Override
        public Optional<ViewContentsDto> getViewContents(String viewId) {
            return Optional.of(new ViewContentsDto("view", "A view of applications", null, null, all(), spokes(),
                    List.of(), List.of(), null, null, null, null, null));
        }
    }
}
