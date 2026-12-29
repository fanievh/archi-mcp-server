package net.vheerden.archi.mcp.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.List;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.archimatetool.editor.ui.textrender.TextRenderer;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IDiagramModelGroup;
import com.archimatetool.model.IDiagramModelObject;
import com.archimatetool.model.ITextPosition;

import net.vheerden.archi.mcp.response.dto.AssessLayoutResultDto;

/**
 * {@code assess-layout} tests children, connection labels and connections against a container's title where
 * Archi draws it: at the top, in the middle or at the bottom. It needs a display, to measure the titles.
 */
public class ContainerTitleAssessmentTest {

    private ArchiFigureFixture figures;
    private AccessorViewFixture fx;

    @Before
    public void setUp() throws Exception {
        figures = ArchiFigureFixture.install();
        fx = new AccessorViewFixture();
    }

    @After
    public void tearDown() throws Exception {
        fx.dispose();
        figures.close();
    }

    private AssessLayoutResultDto assess() {
        return fx.accessor.assessLayout(fx.viewId(), true);
    }

    private IDiagramModelArchimateObject grouping(String name, int x, int y, int w, int h, int position) {
        IDiagramModelArchimateObject box = fx.box(fx.factory.createGrouping(), name, x, y, w, h, null);
        box.setTextPosition(position);
        return box;
    }

    // ---- Children

    @Test
    public void shouldNotReportAChildNearTheTop_whenTheTitleIsElsewhere() {
        for (int position : new int[] {ITextPosition.TEXT_POSITION_CENTRE, ITextPosition.TEXT_POSITION_BOTTOM}) {
            IDiagramModelArchimateObject container = grouping("Stage " + position, 400 * position, 0, 300, 300,
                    position);
            fx.box("Child " + position, 20, 8, 200, 60, container);
            IDiagramModelGroup group = fx.group("Group " + position, 400 * position, 400, 300, 300, null);
            group.setTextPosition(position);
            fx.box("Grouped " + position, 20, 8, 200, 60, group);
        }

        AssessLayoutResultDto reply = assess();

        assertNull(reply.parentLabelObscuredDescriptions());
        assertEquals(0, reply.parentLabelObscuredCount());
    }

    @Test
    public void shouldReportAChildOverABottomTitle() {
        IDiagramModelArchimateObject container = grouping("Stage", 0, 0, 300, 200,
                ITextPosition.TEXT_POSITION_BOTTOM);
        fx.box("Clear", 20, 40, 100, 50, container);
        IDiagramModelArchimateObject over = fx.box("Over", 20, 110, 260, 80, container);
        fx.box("Outside", 500, 0, 100, 50, null);

        AssessLayoutResultDto reply = assess();

        assertEquals(1, reply.parentLabelObscuredCount());
        String finding = reply.parentLabelObscuredDescriptions().get(0);
        assertTrue(finding, finding.contains("'Stage'") && finding.contains("bottom edge of child '"
                + over.getId() + "' at y=190"));
    }

    @Test
    public void shouldReportAChildOverAMiddleTitle_butNotOneBesideIt() {
        IDiagramModelArchimateObject container = grouping("Stage", 0, 0, 400, 200,
                ITextPosition.TEXT_POSITION_CENTRE);
        container.setTextAlignment(AssessmentNode.TEXT_ALIGNMENT_CENTRE);
        IDiagramModelArchimateObject child = fx.box("Child", 10, 60, 100, 80, container);
        fx.box("Outside", 500, 0, 100, 50, null);

        assertEquals("beside the title", 0, assess().parentLabelObscuredCount());

        child.getBounds().setX(150);
        assertEquals("over the title", 1, assess().parentLabelObscuredCount());
    }

    @Test
    public void shouldStillReportAChildOverATopTitle() {
        IDiagramModelArchimateObject container = grouping("Stage", 0, 0, 300, 200,
                ITextPosition.TEXT_POSITION_TOP);
        fx.box("Child", 150, 12, 100, 50, container);
        fx.box("Outside", 500, 0, 100, 50, null);

        AssessLayoutResultDto reply = assess();

        assertEquals(1, reply.parentLabelObscuredCount());
        assertEquals("Parent 'Stage' label obscured by child at y=12 (label needs 20px, child starts at 12px relative)",
                reply.parentLabelObscuredDescriptions().get(0));
    }

    // ---- Connection labels

    /** Two boxes at that height with a labelled connection across a grouping between them. */
    private void labelledLine(int y) {
        IDiagramModelArchimateObject left = fx.box("Left", 0, y - 25, 100, 50, null);
        IDiagramModelArchimateObject right = fx.box("Right", 900, y - 25, 100, 50, null);
        fx.connect(left, right);
        left.getSourceConnections().get(0).setName("sends");
    }

    @Test
    public void shouldTestAConnectionLabel_againstTheTitleWhereItIs() {
        IDiagramModelArchimateObject container = grouping("Stage", 300, 0, 400, 300,
                ITextPosition.TEXT_POSITION_BOTTOM);
        labelledLine(288);
        assertEquals("on the bottom title", 1, assess().labelOnGroupCount());

        container.setTextPosition(ITextPosition.TEXT_POSITION_TOP);
        assertEquals("on the empty bottom strip", 0, assess().labelOnGroupCount());
    }

    @Test
    public void shouldNotCountAConnectionLabel_onTheEmptyTopStrip() {
        IDiagramModelArchimateObject container = grouping("Stage", 300, 0, 400, 300,
                ITextPosition.TEXT_POSITION_BOTTOM);
        labelledLine(10);
        assertEquals("the title is at the bottom", 0, assess().labelOnGroupCount());

        container.setTextPosition(ITextPosition.TEXT_POSITION_TOP);
        assertEquals("the title is at the top", 1, assess().labelOnGroupCount());
    }

    // ---- Connections

    /**
     * A box in the container, reached from above by a straight line at this x. The names are short enough to show
     * whole in every platform's font: a broken one would lower the routing rating too.
     */
    private String lineFromAbove(com.archimatetool.model.IDiagramModelContainer container, String name, int x) {
        IDiagramModelArchimateObject child = fx.box("In " + name, x - 40, 120, 80, 50, container);
        IDiagramModelArchimateObject above = fx.box("Up " + name, 0, 0, 80, 50, null);
        int[] at = fx.absolute(child);
        above.getBounds().setLocation(at[0], at[1] - 400);
        fx.connect(above, child);
        return child.getTargetConnections().get(0).getId();
    }

    @Test
    public void shouldReportALineThroughATitlesText_ofEveryKindOfContainer() {
        IDiagramModelGroup group = fx.group("Customer channels", 0, 500, 400, 200, null);
        group.setTextAlignment(AssessmentNode.TEXT_ALIGNMENT_LEFT);
        IDiagramModelArchimateObject element = fx.box(fx.factory.createApplicationComponent(),
                "Payments platform", 600, 500, 400, 200, null);
        element.setTextAlignment(AssessmentNode.TEXT_ALIGNMENT_CENTRE);
        String throughGroup = lineFromAbove(group, "G", 45);
        String throughElement = lineFromAbove(element, "E", 200);

        AssessLayoutResultDto reply = assess();

        assertEquals(reply.connectionThroughTitleDescriptions().toString(), 2, reply.connectionThroughTitleCount());
        assertEquals(List.of(
                "Connection '" + throughGroup + "' runs through the title of 'Customer channels' (container '"
                        + group.getId() + "')",
                "Connection '" + throughElement + "' runs through the title of 'Payments platform' (container '"
                        + element.getId() + "')"), reply.connectionThroughTitleDescriptions());
        assertEquals(List.of(throughGroup, throughElement), reply.violatorIds().get("connectionThroughTitle"));
        assertEquals("good", reply.ratingBreakdown().get("connectionThroughTitle"));
        assertEquals("nothing else is wrong", 0, reply.labelTruncationCount());
        assertEquals("good", reply.routingRating());
        assertEquals("checked", reply.coverage().get("connectionThroughTitle"));
        assertTrue(reply.suggestions().toString(), reply.suggestions().stream()
                .anyMatch(s -> s.contains("2 connections run through the text of a container's title")));
    }

    @Test
    public void shouldNotReportALine_throughTheEmptyPartOfTheTitleStrip() {
        IDiagramModelGroup group = fx.group("Customer channels", 0, 500, 400, 200, null);
        group.setTextAlignment(AssessmentNode.TEXT_ALIGNMENT_LEFT);
        lineFromAbove(group, "G", 330);

        AssessLayoutResultDto reply = assess();

        assertEquals(0, reply.connectionThroughTitleCount());
        assertEquals("pass", reply.ratingBreakdown().get("connectionThroughTitle"));
        assertEquals("checked", reply.coverage().get("connectionThroughTitle"));
    }

    @Test
    public void shouldDeclarePartialCoverage_whenATitleCannotBeMeasured() {
        AssessmentNode container = new AssessmentNode("c", 0, 0, 400, 200, null, true, false, "Channels", 0,
                null, null, 0, 0, 0);
        AssessmentNode child = new AssessmentNode("in", 20, 80, 100, 50, "c", false, false, "In", 10,
                null, null, 0, 0, 0);
        AssessmentNode above = new AssessmentNode("up", 20, -300, 100, 50, null, false, false, "Up", 10,
                null, null, 0, 0, 0);
        AssessmentConnection line = new AssessmentConnection("l", "up", "in",
                List.of(new double[] {70, -275}, new double[] {70, 105}), "", 1);

        LayoutAssessmentResult result = new LayoutQualityAssessor()
                .assess(List.of(container, child, above), List.of(line), false);

        assertEquals(0, result.connectionThroughTitleCount());
        assertEquals("partial", result.coverage().get("connectionThroughTitle"));
    }

    @Test
    public void shouldNotCountAConnectionLabel_besideAMiddleOrBottomTitle() {
        IDiagramModelArchimateObject container = grouping("Stage", 300, 0, 400, 300,
                ITextPosition.TEXT_POSITION_BOTTOM);
        container.setTextAlignment(AssessmentNode.TEXT_ALIGNMENT_LEFT);
        labelledLine(288); // its label is in the middle of the bottom strip
        assertEquals("beside the bottom title", 0, assess().labelOnGroupCount());

        container.setTextPosition(ITextPosition.TEXT_POSITION_CENTRE);
        container.getBounds().setY(138);
        assertEquals("beside the middle title", 0, assess().labelOnGroupCount());

        container.setTextAlignment(AssessmentNode.TEXT_ALIGNMENT_CENTRE);
        assertEquals("on the middle title", 1, assess().labelOnGroupCount());
    }

    // ---- Label expressions

    private static void draw(IDiagramModelObject object, String expression) {
        object.getFeatures().putString(TextRenderer.FEATURE_NAME, expression);
    }

    @Test
    public void shouldTestNothing_whenAnExpressionDrawsNoTitle() {
        IDiagramModelGroup group = fx.group("Customer channels", 0, 500, 400, 200, null);
        draw(group, " ");
        lineFromAbove(group, "G", 200);
        fx.box("High", 20, 2, 100, 50, group);

        AssessLayoutResultDto reply = assess();

        assertEquals(0, reply.connectionThroughTitleCount());
        assertEquals("checked", reply.coverage().get("connectionThroughTitle"));
        assertEquals(0, reply.parentLabelObscuredCount());
        assertEquals("checked", reply.coverage().get("parentLabelObscured"));
    }

    @Test
    public void shouldTestTheDrawnText_ofAnUnnamedContainer() {
        IDiagramModelGroup group = fx.group("Unnamed", 0, 500, 400, 200, null);
        group.setName("");
        draw(group, "Customer channels");
        group.setTextAlignment(AssessmentNode.TEXT_ALIGNMENT_LEFT);
        String through = lineFromAbove(group, "G", 45);

        AssessLayoutResultDto reply = assess();

        assertEquals(List.of("Connection '" + through + "' runs through the title of '" + group.getId()
                + "' (container '" + group.getId() + "')"), reply.connectionThroughTitleDescriptions());
        assertEquals("checked", reply.coverage().get("connectionThroughTitle"));
    }

    // ---- Coverage

    /** Only the band a title at the top is given depends on a width that a native group has not got. */
    @Test
    public void shouldDeclareTheChildCheckPartial_onlyForAGroupWithATopTitle() {
        IDiagramModelGroup group = fx.group("Customer channels", 0, 0, 400, 200, null);
        fx.box("Child", 20, 60, 100, 50, group);
        fx.box("Outside", 500, 0, 100, 50, null);

        group.setTextPosition(ITextPosition.TEXT_POSITION_BOTTOM);
        assertEquals("checked", assess().coverage().get("parentLabelObscured"));

        group.setTextPosition(ITextPosition.TEXT_POSITION_TOP);
        assertEquals("partial", assess().coverage().get("parentLabelObscured"));
    }
}
