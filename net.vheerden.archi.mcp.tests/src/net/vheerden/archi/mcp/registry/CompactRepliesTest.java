package net.vheerden.archi.mcp.registry;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.Test;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;
import net.vheerden.archi.mcp.response.ErrorCode;
import net.vheerden.archi.mcp.response.ErrorResponse;
import net.vheerden.archi.mcp.response.ResponseFormatter;

/**
 * Compact and full replies, shaped by {@link CommandRegistry} for every tool.
 *
 * <p>Compact (the shipped default): a success leaves out {@code nextSteps}, {@code _meta.sessionActive},
 * {@code _meta.resultCount} and {@code _meta.durationMs}, and its warnings, the steps a handler recorded with
 * {@link CallWarnings} and {@code _meta.warning}, are in a top-level {@code warnings} array.
 * The tools in {@link CommandRegistry#KEEP_NEXT_STEPS} keep the rest of their {@code nextSteps}. Full: the
 * reply as before compact replies, byte for byte. An error is the same in both.</p>
 */
public class CompactRepliesTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final ResponseFormatter FORMATTER = new ResponseFormatter();
    private static final String WARNING = "WARNING: Children overflow the group bounds.";
    private static final String HINT = "Use get-view-contents to verify the layout";

    /** A tool whose success reply carries a recorded warning, a hint and a query warning. */
    private static McpServerFeatures.SyncToolSpecification warningTool() {
        return warningTool("warning-tool");
    }

    private static McpServerFeatures.SyncToolSpecification warningTool(String name) {
        McpSchema.Tool tool = McpSchema.Tool.builder().name(name).description("d")
                .inputSchema(new McpSchema.JsonSchema("object", Map.of(), List.of(), null, null, null)).build();
        return McpServerFeatures.SyncToolSpecification.builder().tool(tool).callHandler((exchange, request) -> {
            Map<String, Object> envelope = FORMATTER.formatSuccess(Map.of("id", "x"),
                    List.of(CallWarnings.record(WARNING), HINT), "7", 1, 1, false);
            @SuppressWarnings("unchecked")
            Map<String, Object> meta = (Map<String, Object>) envelope.get("_meta");
            meta.put("warning", "Unknown fields preset 'tiny'; used 'standard'");
            return McpSchema.CallToolResult.builder()
                    .content(List.of(new McpSchema.TextContent(FORMATTER.toJsonString(envelope)))).isError(false)
                    .build();
        }).build();
    }

    private static McpServerFeatures.SyncToolSpecification errorTool() {
        McpSchema.Tool tool = McpSchema.Tool.builder().name("error-tool").description("d")
                .inputSchema(new McpSchema.JsonSchema("object", Map.of(), List.of(), null, null, null)).build();
        return McpServerFeatures.SyncToolSpecification.builder().tool(tool).callHandler((exchange, request) ->
                McpSchema.CallToolResult.builder().content(List.of(new McpSchema.TextContent(FORMATTER.toJsonString(
                        FORMATTER.formatError(new ErrorResponse(ErrorCode.INVALID_PARAMETER, "bad")))))).isError(true)
                        .build()).build();
    }

    private static String call(boolean full, McpServerFeatures.SyncToolSpecification spec) {
        CommandRegistry registry = new CommandRegistry();
        registry.setFullReplies(full);
        registry.registerTool(spec);
        McpSchema.CallToolResult result = registry.getToolSpecifications().get(0).callHandler()
                .apply(null, new McpSchema.CallToolRequest(spec.tool().name(), Map.of()));
        return ((McpSchema.TextContent) result.content().get(0)).text();
    }

    private static Map<String, Object> parse(String json) throws Exception {
        return MAPPER.readValue(json, new TypeReference<Map<String, Object>>() {});
    }

    @Test
    public void compactSuccess_shouldDropEnvelopeNoise_andCarryWarningsInTheirOwnField() throws Exception {
        Map<String, Object> reply = parse(call(false, warningTool()));

        assertFalse(reply.containsKey("nextSteps"));
        assertEquals(List.of(WARNING, "Unknown fields preset 'tiny'; used 'standard'"), reply.get("warnings"));
        @SuppressWarnings("unchecked")
        Map<String, Object> meta = (Map<String, Object>) reply.get("_meta");
        assertEquals(Map.of("modelVersion", "7", "isTruncated", false, "totalCount", 1), meta);
        assertEquals(List.of("result", "warnings", "_meta"), List.copyOf(reply.keySet()));
    }

    /** These tools' steps say what the call found or left to fix, so a compact reply keeps them. */
    @Test
    public void compactSuccess_shouldKeepNextSteps_forTheToolsWhoseStepsReportWhatTheCallFound() throws Exception {
        List<String> tools = List.of("assess-layout", "detect-hub-elements", "apply-spacing-recommendations",
                "apply-element-spacing-recommendations", "apply-group-spacing-recommendations",
                "auto-layout-and-route", "auto-route-connections", "optimize-group-order", "find-concept-usage",
                "merge-elements", "change-element-type", "change-relationship-type", "get-specialization-usage",
                "delete-specialization");
        assertEquals(Set.copyOf(tools), CommandRegistry.KEEP_NEXT_STEPS);
        for (String name : tools) {
            Map<String, Object> reply = parse(call(false, warningTool(name)));

            assertEquals(name, List.of(HINT), reply.get("nextSteps"));
            assertEquals(name, List.of(WARNING, "Unknown fields preset 'tiny'; used 'standard'"),
                    reply.get("warnings"));
        }
    }

    @Test
    public void compactSuccess_shouldOmitWarnings_whenThereAreNone() throws Exception {
        McpSchema.Tool tool = McpSchema.Tool.builder().name("plain-tool").description("d")
                .inputSchema(new McpSchema.JsonSchema("object", Map.of(), List.of(), null, null, null)).build();
        Map<String, Object> reply = parse(call(false, McpServerFeatures.SyncToolSpecification.builder().tool(tool)
                .callHandler((exchange, request) -> McpSchema.CallToolResult.builder()
                        .content(List.of(new McpSchema.TextContent(FORMATTER.toJsonString(
                                FORMATTER.formatSuccess(Map.of("id", "x"), List.of(HINT), "1", 1, 1, false)))))
                        .isError(false).build()).build()));

        assertFalse(reply.containsKey("warnings"));
        assertFalse(reply.containsKey("nextSteps"));
    }

    @Test
    public void fullSuccess_shouldBeTheReplyAsItWasBeforeCompactReplies() throws Exception {
        String full = call(true, warningTool());
        Map<String, Object> reply = parse(full);

        assertEquals(List.of(WARNING, HINT), reply.get("nextSteps"));
        assertFalse(reply.containsKey("warnings"));
        @SuppressWarnings("unchecked")
        Map<String, Object> meta = (Map<String, Object>) reply.get("_meta");
        assertEquals(List.of("modelVersion", "resultCount", "isTruncated", "totalCount", "sessionActive", "warning",
                "durationMs"), List.copyOf(meta.keySet()));
        // Byte for byte what the earlier registry produced: the same envelope with durationMs added last.
        String handlerOutput = ((McpSchema.TextContent) warningTool().callHandler().apply(null,
                new McpSchema.CallToolRequest("warning-tool", Map.of())).content().get(0)).text();
        String expected = handlerOutput.substring(0, handlerOutput.length() - 2) + ",\"durationMs\":"
                + meta.get("durationMs") + "}}";
        assertEquals(expected, full);
    }

    @Test
    public void errorReply_shouldBeTheSameInBothModes() throws Exception {
        Map<String, Object> compact = parse(call(false, errorTool()));
        Map<String, Object> full = parse(call(true, errorTool()));
        @SuppressWarnings("unchecked")
        Map<String, Object> compactMeta = (Map<String, Object>) compact.get("_meta");
        @SuppressWarnings("unchecked")
        Map<String, Object> fullMeta = (Map<String, Object>) full.get("_meta");
        compactMeta.remove("durationMs");
        assertTrue("an error keeps durationMs in both modes", fullMeta.remove("durationMs") != null);
        assertEquals(full, compact);
        assertEquals(true, compactMeta.get("sessionActive"));
    }

    @Test
    public void recordedWarning_shouldNotLeak_intoTheNextCall() throws Exception {
        CallWarnings.record(HINT);
        Map<String, Object> reply = parse(call(false, warningTool()));

        assertEquals(List.of(WARNING, "Unknown fields preset 'tiny'; used 'standard'"), reply.get("warnings"));
    }
}
