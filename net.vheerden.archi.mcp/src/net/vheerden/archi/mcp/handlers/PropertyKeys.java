package net.vheerden.archi.mcp.handlers;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import io.modelcontextprotocol.server.McpSyncServerExchange;
import io.modelcontextprotocol.spec.McpSchema;
import net.vheerden.archi.mcp.model.ModelAccessException;
import net.vheerden.archi.mcp.model.ToolArguments;
import net.vheerden.archi.mcp.response.ResponseFormatter;

/**
 * The {@code propertyKeys} argument of the reads that return element or relationship properties: when a
 * caller names keys, every property list in the reply keeps only the properties with those keys.
 *
 * <p>It narrows the reply after the read, so the read, its session cache and its paging are exactly what
 * they are without it. A property list is an array of {@code {key, value}} objects; a kept property whose
 * value is missing is given {@code ""}, so an asked-for key that is set but empty is shown, never dropped.
 * A key the concept does not carry is absent, as any unset key is, and a list left with nothing is removed.
 * Maps of properties (a model's, a view's) are not element or relationship properties and are left alone.</p>
 */
final class PropertyKeys {

    private static final Logger logger = LoggerFactory.getLogger(PropertyKeys.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();
    static final String KEY = "propertyKeys";

    private PropertyKeys() {
    }

    /** The parameter's schema: an array of property keys. */
    static Map<String, Object> parameter() {
        Map<String, Object> param = new LinkedHashMap<>();
        param.put("type", "array");
        param.put("items", Map.of("type", "string"));
        param.put("description", "Return only the properties with these keys (an empty value as \"\"). "
                + "Omit for all properties.");
        return param;
    }

    /** Wraps a read's call handler so its reply honours {@code propertyKeys}. */
    static BiFunction<McpSyncServerExchange, McpSchema.CallToolRequest, McpSchema.CallToolResult> filtering(
            BiFunction<McpSyncServerExchange, McpSchema.CallToolRequest, McpSchema.CallToolResult> read,
            ResponseFormatter formatter) {
        return (exchange, request) -> {
            List<String> keys;
            try {
                keys = ToolArguments.names(request.arguments(), KEY, "property key");
            } catch (ModelAccessException e) {
                return HandlerUtils.buildModelAccessError(formatter, e);
            }
            McpSchema.CallToolResult result = read.apply(exchange, request);
            if (keys == null || result == null || Boolean.TRUE.equals(result.isError())
                    || result.content() == null || result.content().isEmpty()
                    || !(result.content().get(0) instanceof McpSchema.TextContent text)) {
                return result;
            }
            try {
                Map<String, Object> envelope = MAPPER.readValue(text.text(),
                        new TypeReference<LinkedHashMap<String, Object>>() {});
                for (Map.Entry<String, Object> entry : envelope.entrySet()) {
                    if (!"_meta".equals(entry.getKey())) {
                        narrow(entry.getValue(), Set.copyOf(keys));
                    }
                }
                List<McpSchema.Content> content = new ArrayList<>(result.content());
                content.set(0, new McpSchema.TextContent(MAPPER.writeValueAsString(envelope)));
                return McpSchema.CallToolResult.builder().content(content).isError(false).build();
            } catch (JsonProcessingException e) {
                logger.warn("propertyKeys: reply is not JSON, left as it is", e);
                return result;
            }
        };
    }

    @SuppressWarnings("unchecked")
    private static void narrow(Object node, Set<String> keys) {
        if (node instanceof List<?> list) {
            list.forEach(item -> narrow(item, keys));
            return;
        }
        if (!(node instanceof Map<?, ?> raw)) {
            return;
        }
        Map<String, Object> map = (Map<String, Object>) raw;
        if (map.get("properties") instanceof List<?> properties && isPropertyList(properties)) {
            List<Map<String, Object>> kept = new ArrayList<>();
            for (Object item : properties) {
                Map<String, Object> property = new LinkedHashMap<>((Map<String, Object>) item);
                if (keys.contains(String.valueOf(property.get("key")))) {
                    property.putIfAbsent("value", "");
                    if (property.get("value") == null) {
                        property.put("value", "");
                    }
                    kept.add(property);
                }
            }
            if (kept.isEmpty()) {
                map.remove("properties");
            } else {
                map.put("properties", kept);
            }
        }
        for (Object value : map.values()) {
            narrow(value, keys);
        }
    }

    private static boolean isPropertyList(List<?> list) {
        for (Object item : list) {
            if (!(item instanceof Map<?, ?> m) || !m.containsKey("key")) {
                return false;
            }
        }
        return true;
    }
}
