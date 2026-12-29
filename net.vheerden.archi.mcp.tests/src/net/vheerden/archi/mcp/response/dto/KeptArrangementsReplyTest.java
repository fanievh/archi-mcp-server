package net.vheerden.archi.mcp.response.dto;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import java.util.List;

import org.junit.Test;

import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * {@code keptArrangements} on the auto-layout reply: absent when null, written when empty, and carried by
 * every copy the reply is made through on its way out.
 */
public class KeptArrangementsReplyTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private static AutoLayoutAndRouteResultDto reply() {
        return new AutoLayoutAndRouteResultDto("v", "grouped", "DOWN", 40, 3, 2, false, 5, 2, 0, 0, null, null,
                null, null, null, null, null, null, List.of(), false, List.of(), List.of(), List.of());
    }

    @Test
    public void shouldLeaveTheFieldOut_whenItIsNull() throws Exception {
        assertFalse(JSON.writeValueAsString(reply()).contains("keptArrangements"));
    }

    @Test
    public void shouldWriteAnEmptyList() throws Exception {
        String json = JSON.writeValueAsString(reply().withKeptArrangements(List.of()));
        assertEquals("[]", JSON.readTree(json).get("keptArrangements").toString());
    }

    @Test
    public void shouldCarryTheListThroughEveryCopy() {
        List<KeptArrangementDto> kept = List.of(new KeptArrangementDto("g1", "Timeline", "row"));
        AutoLayoutAndRouteResultDto dto = reply().withKeptArrangements(kept)
                .withHiddenLabels(List.of())
                .withStructuredWarnings(List.of(new StructuredWarningDto("C", "m", null, null)));
        assertEquals(kept, dto.keptArrangements());
        assertEquals("{\"viewObjectId\":\"g1\",\"name\":\"Timeline\",\"arrangement\":\"row\"}",
                JSON.valueToTree(dto).get("keptArrangements").get(0).toString());
    }
}
