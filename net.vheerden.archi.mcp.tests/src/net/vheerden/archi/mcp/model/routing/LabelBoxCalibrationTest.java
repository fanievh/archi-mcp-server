package net.vheerden.archi.mcp.model.routing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.junit.Test;

import net.vheerden.archi.mcp.model.RoutingRect;
import net.vheerden.archi.mcp.model.routing.RenderedLabelWidths.Row;
import net.vheerden.archi.mcp.response.dto.AbsoluteBendpointDto;

/**
 * The box a connection label is scored with is the size Archi draws it, checked against {@link RenderedLabelWidths}.
 * An estimate that is too narrow hides collisions, so the bound on that side is the tighter one; one that is too wide
 * reports collisions with empty canvas and makes the label optimizer pass over a clear position.
 */
public class LabelBoxCalibrationTest {

    private static final double MEDIAN_ERROR = 0.10;
    private static final double WORST_UNDER_ESTIMATE = 0.05;

    @Test
    public void width_isWhatArchiDraws_forTheLabelsOfRealViews() {
        assertCalibrated(RenderedLabelWidths.VIEW_LABELS);
    }

    @Test
    public void width_isWhatArchiDraws_forTextsTheEstimateWasNotFittedTo() {
        assertCalibrated(RenderedLabelWidths.UNSEEN_LABELS);
    }

    @Test
    public void height_isOneDrawnLine() {
        // Measured on all four faces: the last row of a descender is 15 px from the edge the label is placed by.
        RoutingRect a = new RoutingRect(0, 0, 100, 60, null);
        RoutingRect b = new RoutingRect(400, 0, 100, 60, null);
        for (int position = 0; position <= 2; position++) {
            assertEquals("textPosition " + position, 15, LabelClearance.computeRenderedLabelRect(
                    List.<AbsoluteBendpointDto>of(), a, b, "supplies bureau data", position).height());
        }
    }

    @Test
    public void inset_leavesTheDrawnTextInTheTestedBox() {
        // A Source label going out from an East face: its text starts on the left edge, so the far edge is the only
        // one across that is inset. At most 3 px of the text may lie past the tested box, on any measured label.
        List<String> hidden = new ArrayList<>();
        for (Row row : all()) {
            double[] box = LabelInset.shrunk(0, 0, LabelBoxEstimate.renderedWidth(row.text()), 15,
                    LabelInset.LEFT | LabelInset.TOP);
            double missed = row.inkWidth() - box[2];
            if (missed > 3.1) {
                hidden.add(row.text() + " by " + missed + " px");
            }
        }
        assertEquals("labels with text outside the tested box", List.of(), hidden);
    }

    @Test
    public void inset_leavesTheDescendersInTheTestedBox() {
        double[] box = LabelInset.shrunk(0, 0, 100, 15, LabelInset.LEFT | LabelInset.TOP);
        assertTrue("a descender's last row is row 14; the tested box ends at " + box[3],
                box[3] >= 14);
    }

    private static List<Row> all() {
        List<Row> rows = new ArrayList<>(RenderedLabelWidths.VIEW_LABELS);
        rows.addAll(RenderedLabelWidths.UNSEEN_LABELS);
        return rows;
    }

    private static void assertCalibrated(List<Row> rows) {
        List<Double> errors = new ArrayList<>();
        List<String> tooNarrow = new ArrayList<>();
        for (Row row : rows) {
            double error = LabelBoxEstimate.renderedWidth(row.text()) / row.inkWidth() - 1;
            errors.add(Math.abs(error));
            if (error < -WORST_UNDER_ESTIMATE) {
                tooNarrow.add(row.text() + " by " + Math.round(-100 * error) + " %");
            }
        }
        Collections.sort(errors);
        double median = errors.get(errors.size() / 2);
        assertTrue("median width error is " + Math.round(1000 * median) / 10.0 + " %", median <= MEDIAN_ERROR);
        assertEquals("labels estimated more than 5 % too narrow", List.of(), tooNarrow);
    }
}
