package net.vheerden.archi.mcp.model;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.emf.ecore.EClass;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.archimatetool.editor.ui.textrender.TextRenderer;
import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IBounds;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IDiagramModelGroup;
import com.archimatetool.model.IDiagramModelObject;
import com.archimatetool.model.ITextPosition;
import com.archimatetool.model.util.ArchimateModelUtils;

import net.vheerden.archi.mcp.response.dto.AssessLayoutResultDto;

/**
 * Checks where the server thinks Archi draws a name, and which names it reports as cut off, against Archi's own
 * figures ({@link ArchiFigureFixture}). It needs a display.
 */
public class DrawnTitleTest {

    /** Large enough that a long word does not fit beside the icon, on every platform. */
    private static final String WIDE_FONT = "1|Arial|14.0|0|";
    private static final String TWO_LINES = "Loan Document Management";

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

    @Test
    public void shouldPlaceEveryName_whereArchisFigureDrawsIt() {
        List<String> differences = new ArrayList<>();
        int compared = 0;
        for (EClass type : ArchimateModelUtils.getAllArchimateClasses()) {
            IDiagramModelArchimateObject box = fx.box(
                    (IArchimateElement) fx.factory.create(type), "Loan Document Management Platform "
                            + type.getName(), 0, 0, 170, 90, null);
            // An object that holds something is always measured.
            fx.box("In " + type.getName(), 10, 60, 20, 10, box);
            compared += compare(box, type.getName(), differences);
        }
        IDiagramModelGroup group = fx.group("Loan Document Management Platform", 0, 0, 170, 90, null);
        compared += compare(group, "group", differences);

        assertEquals(List.of(), differences);
        assertTrue("compared " + compared, compared > 400);
    }

    private static int compare(IDiagramModelObject object, String type, List<String> differences) {
        int compared = 0;
        for (int position : new int[] {0, 1, 2}) {
            for (int alignment : new int[] {1, 2, 4}) {
                ((ITextPosition) object).setTextPosition(position);
                object.setTextAlignment(alignment);
                IBounds b = object.getBounds();
                DrawnTitle title = DrawnTitle.of(object, b.getWidth(), b.getHeight(), 0, false);
                int[] drawn = ArchiFigureFixture.nameBox(object);
                compared++;
                if (title == null || Math.abs(title.x() - drawn[0]) > 1.5 || Math.abs(title.y() - drawn[1]) > 1.5
                        || Math.abs(title.width() - drawn[2]) > 1.5 || Math.abs(title.height() - drawn[3]) > 1.5) {
                    differences.add(type + " position " + position + " alignment " + alignment + ": " + title
                            + ", drawn at " + java.util.Arrays.toString(drawn));
                }
            }
        }
        return compared;
    }

    @Test
    public void shouldReportAWrappedName_whenItsBoxIsTooLow() {
        IDiagramModelArchimateObject box = service(TWO_LINES, 200, 36);
        box.setFont("1|Arial|14.0|0|"); // large enough to wrap at this width on every platform
        IDiagramModelArchimateObject other = service("Other", 120, 55);

        assertTrue("precondition: Archi cuts the name", ArchiFigureFixture.cut(box) > 0);
        assertTrue("precondition: the other name shows", ArchiFigureFixture.cut(other) <= 0);
        AssessLayoutResultDto reply = fx.accessor.assessLayout(fx.viewId(), false);
        assertEquals(1, reply.labelTruncationCount());
        assertTrue(reply.labelTruncations().toString(), reply.labelTruncations().get(0).contains(TWO_LINES));
        assertEquals("fair", reply.ratingBreakdown().get("labelTruncations"));

        box.getBounds().setHeight(
                DrawnTitle.fitted(box, TWO_LINES, box.getFont(), 200, 36, DrawnTitle.Grow.HEIGHT)[1]);
        assertEquals("at its fitted height", 0,
                fx.accessor.assessLayout(fx.viewId(), false).labelTruncationCount());
    }

    /** Both verdicts, for every element type, figure, place of the name and a range of boxes around its size. */
    @Test
    public void shouldAgreeWithArchisFigure_aboutEveryCutAndEveryBrokenName() {
        List<String> differences = new ArrayList<>();
        int cut = 0;
        int broken = 0;
        int whole = 0;
        for (IDiagramModelArchimateObject box : boxesOfEveryType()) {
            for (String name : List.of("Authentication", "Strong Customer Authentication")) {
                box.getArchimateElement().setName(name);
                for (int place = 0; place < 9; place++) {
                    box.setTextPosition(place / 3);
                    box.setTextAlignment(1 << place % 3);
                    for (int width = 78; width <= 132; width += 18) {
                        for (int height = 21; height <= 90; height += 17) {
                            box.setBounds(0, 0, width, height);
                            ArchiFigureFixture.Shown shown = ArchiFigureFixture.shown(box);
                            DrawnTitle title = DrawnTitle.of(box, width, height, 0, false);
                            cut += shown.cut() > 0 ? 1 : 0;
                            broken += shown.broken() ? 1 : 0;
                            whole += shown.whole() ? 1 : 0;
                            if (title.cut() != shown.cut() > 0 || title.broken() != shown.broken()) {
                                differences.add(describe(box) + ": " + title + ", drawn " + shown);
                            }
                        }
                    }
                }
            }
        }
        assertEquals(differences.size() + " differences", List.of(), first(differences));
        assertTrue(cut + " cut, " + broken + " broken, " + whole + " whole",
                cut > 1000 && broken > 1000 && whole > 1000);
    }

    /** One box for each element type in its first figure, one in its second and one without its icon. */
    private List<IDiagramModelArchimateObject> boxesOfEveryType() {
        List<IDiagramModelArchimateObject> boxes = new ArrayList<>();
        for (EClass type : ArchimateModelUtils.getAllArchimateClasses()) {
            for (int variant = 0; variant < 3; variant++) {
                IDiagramModelArchimateObject box = fx.box((IArchimateElement) fx.factory.create(type),
                        type.getName() + variant, 0, 0, 120, 55, null);
                box.setType(variant == 1 ? 1 : 0);
                box.setIconVisibleState(variant == 2 ? IDiagramModelObject.ICON_VISIBLE_NEVER
                        : IDiagramModelObject.ICON_VISIBLE_IF_NO_IMAGE_DEFINED);
                boxes.add(box);
            }
        }
        return boxes;
    }

    private static List<String> first(List<String> differences) {
        return differences.subList(0, Math.min(10, differences.size()));
    }

    private static String describe(IDiagramModelArchimateObject box) {
        return box.getArchimateElement().eClass().getName() + " figure " + box.getType() + " icon "
                + box.getIconVisibleState() + " position " + box.getTextPosition() + " alignment "
                + box.getTextAlignment() + " '" + box.getName() + "' at " + box.getBounds().getWidth() + "x"
                + box.getBounds().getHeight();
    }

    /** A box sized to its name shows all of it, and one whose first size does so keeps that size. */
    @Test
    public void shouldFitEveryName_growingOnlyABoxThatDoesNotShowIt() {
        List<String> wrong = new ArrayList<>();
        int grown = 0;
        int kept = 0;
        for (IDiagramModelArchimateObject box : boxesOfEveryType()) {
            for (String font : new String[] {null, "1|Arial|14.0|1|"}) {
                box.setFont(font);
                for (String name : List.of("Strong Customer Authentication", "Multi-Channel Message Delivery",
                        "WWWWWWWWWWWWWW", "Billing", "Identity and Access Management",
                        "Internationalisation-and-localisation-of-everything")) {
                    box.getArchimateElement().setName(name);
                    int[] sized = ElementSizer.computeAutoSize(name, font);
                    for (int place = 0; place < 9; place++) {
                        box.setTextPosition(place / 3);
                        box.setTextAlignment(1 << place % 3);
                        box.setBounds(0, 0, sized[0], sized[1]);
                        boolean whole = ArchiFigureFixture.shown(box).whole();
                        int[] fitted = DrawnTitle.fitted(box, name, font, sized[0], sized[1], DrawnTitle.Grow.BOTH);
                        box.setBounds(0, 0, fitted[0], fitted[1]);
                        ArchiFigureFixture.Shown shown = ArchiFigureFixture.shown(box);
                        boolean same = fitted[0] == sized[0] && fitted[1] == sized[1];
                        grown += same ? 0 : 1;
                        kept += same ? 1 : 0;
                        if (!shown.whole() || same != whole || fitted[0] < sized[0] || fitted[1] < sized[1]) {
                            wrong.add(describe(box) + " from " + sized[0] + "x" + sized[1] + ": " + shown);
                        }
                    }
                }
            }
        }
        assertEquals(wrong.size() + " wrong", List.of(), first(wrong));
        assertTrue(grown + " grown, " + kept + " kept", grown > 100 && kept > 100);
    }

    /** {@code autoWidth} keeps the height, {@code wrapFit} the width; the other side makes the room there is. */
    @Test
    public void shouldGrowOneSideOnly_whenTheOtherIsKept() {
        List<String> wrong = new ArrayList<>();
        for (IDiagramModelArchimateObject box : boxesOfEveryType()) {
            String name = "Strong Customer Authentication";
            box.getArchimateElement().setName(name);
            for (int[] size : new int[][] {{100, 55}, {123, 65}, {150, 36}}) {
                int[] wide = DrawnTitle.fitted(box, name, null, size[0], size[1], DrawnTitle.Grow.WIDTH);
                box.setBounds(0, 0, wide[0], wide[1]);
                if (wide[1] != size[1] || !ArchiFigureFixture.shown(box).whole()) {
                    wrong.add("width " + describe(box) + ": " + ArchiFigureFixture.shown(box));
                }
                box.setBounds(0, 0, wide[0] - 1, wide[1]);
                if (wide[0] > size[0] && ArchiFigureFixture.shown(box).whole()) {
                    wrong.add("wider than needed " + describe(box));
                }
                int[] high = DrawnTitle.fitted(box, name, null, size[0], size[1], DrawnTitle.Grow.HEIGHT);
                box.setBounds(0, 0, high[0], high[1]);
                if (high[0] != size[0] || ArchiFigureFixture.shown(box).cut() > 0) {
                    wrong.add("height " + describe(box) + ": " + ArchiFigureFixture.shown(box));
                }
            }
        }
        assertEquals(wrong.size() + " wrong", List.of(), first(wrong));
    }

    /** An image hides the type icon, so the name has the whole width and the first size is enough. */
    @Test
    public void shouldLeaveNoRoomForTheIcon_whenAnImageHidesIt() {
        String name = "Strong Customer Authentication";
        IDiagramModelArchimateObject box = fx.box(fx.factory.createApplicationFunction(), name, 0, 0, 10, 10, null);
        int[] sized = ElementSizer.computeAutoSize(name, WIDE_FONT);
        int[] withIcon = DrawnTitle.fitted(box, name, WIDE_FONT, sized[0], sized[1], DrawnTitle.Grow.BOTH);
        box.setImagePath("images/none.png");

        int[] withImage = DrawnTitle.fitted(box, name, WIDE_FONT, sized[0], sized[1], DrawnTitle.Grow.BOTH);
        assertTrue(withIcon[0] + " > " + withImage[0], withIcon[0] > withImage[0]);
    }

    @Test
    public void shouldKeepTheSize_whenTheObjectDrawsNoNameInItsBox() {
        IDiagramModelArchimateObject junction = fx.box(fx.factory.createJunction(), "A name", 0, 0, 15, 15, null);

        assertArrayEquals(new int[] {15, 15},
                DrawnTitle.fitted(junction, "A name", null, 15, 15, DrawnTitle.Grow.BOTH));
    }

    /** The size automatic sizing gave this name: high enough for its lines, too narrow for the icon beside it. */
    @Test
    public void shouldReportABoxOfAutomaticSize_whenArchiCutsItsName() {
        String name = "Strong Customer Authentication";
        IDiagramModelArchimateObject box = fx.box(fx.factory.createApplicationFunction(), name, 0, 0, 1, 1, null);
        box.setFont(WIDE_FONT);
        int[] sized = ElementSizer.computeAutoSize(name, WIDE_FONT);
        box.setBounds(0, 0, sized[0], sized[1]);

        assertFalse("precondition", ArchiFigureFixture.shown(box).whole());
        connectToAnother(box);
        AssessLayoutResultDto reply = fx.accessor.assessLayout(fx.viewId(), false);
        assertEquals(1, reply.labelTruncationCount());
        assertEquals("fair", reply.ratingBreakdown().get("labelTruncations"));
    }

    /** One object alone is not rated. */
    private void connectToAnother(IDiagramModelArchimateObject box) {
        IDiagramModelArchimateObject other = service("Other", 120, 55);
        other.getBounds().setX(500);
        fx.connect(box, other);
    }

    /** High enough for every line, and too narrow for the longest word. */
    @Test
    public void shouldReportABrokenWord_whenEveryLineFits() {
        String name = "Strong Customer Authentication";
        IDiagramModelArchimateObject box = fx.box(fx.factory.createApplicationFunction(), name, 0, 0, 110, 200, null);
        box.setFont(WIDE_FONT);
        ArchiFigureFixture.Shown shown = ArchiFigureFixture.shown(box);

        assertTrue("precondition: " + shown, shown.broken() && shown.cut() == 0);
        connectToAnother(box);
        AssessLayoutResultDto reply = fx.accessor.assessLayout(fx.viewId(), false);
        assertEquals(1, reply.labelTruncationCount());
        String described = reply.labelTruncations().get(0);
        assertTrue(described, described.contains("inside a word") && !described.contains("cut off"));
        assertEquals("fair", reply.ratingBreakdown().get("labelTruncations"));
    }

    /** A short name on one line: its height was never looked at, and neither was a wide word in a narrow box. */
    @Test
    public void shouldReportAShortName_whenItsBoxIsTooLowOrTooNarrow() {
        IDiagramModelArchimateObject low = service("Billing", 200, 12);
        IDiagramModelArchimateObject narrow = service("Authentication", 80, 120);

        assertTrue("precondition", ArchiFigureFixture.shown(low).cut() > 0);
        assertTrue("precondition", ArchiFigureFixture.shown(narrow).broken());
        assertEquals(2, fx.accessor.assessLayout(fx.viewId(), false).labelTruncationCount());
    }

    /** One line in a box of the default height, in letters higher than the box. */
    @Test
    public void shouldReportAShortName_whenItsOwnFontIsHigherThanTheBox() {
        IDiagramModelArchimateObject box = service("Billing", 300, 55);
        box.setFont("1|Arial|48.0|0|");

        assertTrue("precondition", ArchiFigureFixture.shown(box).cut() > 0);
        assertEquals(1, fx.accessor.assessLayout(fx.viewId(), false).labelTruncationCount());
    }

    /** A name passed over without measuring is whole in every figure, down to the narrowest box where that happens. */
    @Test
    public void shouldPassOverOnlyNamesArchiShowsWhole_whateverTheFigureTakes() {
        List<String> wrong = new ArrayList<>();
        int passedOver = 0;
        for (IDiagramModelArchimateObject box : boxesOfEveryType()) {
            box.getArchimateElement().setName("Authentication");
            int line = ElementSizer.measureText("Authentication", null).textWidth();
            for (int place = 0; place < 9; place++) {
                box.setTextPosition(place / 3);
                box.setTextAlignment(1 << place % 3);
                int width = line + 45;
                while (width < line + 60 && DrawnTitle.of(box, width, 55, line, false) != null) {
                    width++;
                }
                if (width == line + 60) {
                    continue; // always measured
                }
                passedOver++;
                box.setBounds(0, 0, width, 55);
                ArchiFigureFixture.Shown shown = ArchiFigureFixture.shown(box);
                if (!shown.whole()) {
                    wrong.add(describe(box) + ": " + shown);
                }
            }
        }
        assertEquals(wrong.size() + " wrong", List.of(), first(wrong));
        assertTrue("passed over " + passedOver, passedOver > 1000);
    }

    @Test
    public void shouldNeverReportAName_thatArchiShowsInFull() {
        List<String> wrong = new ArrayList<>();
        int cut = 0;
        for (int width = 100; width <= 240; width += 10) {
            for (int height = 24; height <= 70; height += 3) {
                IDiagramModelArchimateObject box = service(TWO_LINES, width, height);
                DrawnTitle title = DrawnTitle.of(box, width, height, 0, false);
                if (title != null && title.cut()) {
                    cut++;
                    if (ArchiFigureFixture.cut(box) <= 0) {
                        wrong.add(width + "x" + height);
                    }
                }
            }
        }
        assertEquals(List.of(), wrong);
        assertTrue("some of the boxes are too low", cut > 20);
    }

    @Test
    public void shouldNotMeasureAShortName_inABoxThatHoldsNothing() {
        IDiagramModelArchimateObject box = service("Billing", 200, 55);

        assertEquals(null, DrawnTitle.of(box, 200, 55, 40, false));
        assertFalse(DrawnTitle.of(box, 200, 55, 0, false).cut());
    }

    private IDiagramModelArchimateObject service(String name, int width, int height) {
        int count = fx.view.getChildren().size();
        IDiagramModelArchimateObject box = fx.box(fx.factory.createApplicationService(), name, 0, count * 200,
                width, height, null);
        box.setId(box.getId() + count);
        return box;
    }

    /** Every element's second figure, and its first one without the icon, which leaves a name at the top more room. */
    @Test
    public void shouldPlaceEveryName_inTheSecondFigureAndWithoutTheIcon() {
        List<String> differences = new ArrayList<>();
        int compared = 0;
        for (EClass type : ArchimateModelUtils.getAllArchimateClasses()) {
            IDiagramModelArchimateObject box = fx.box(
                    (IArchimateElement) fx.factory.create(type), "Loan Document Management Platform "
                            + type.getName(), 0, 0, 170, 90, null);
            fx.box("In " + type.getName(), 10, 60, 20, 10, box);
            box.setType(1);
            compared += compare(box, type.getName() + ", second figure", differences);
            box.setBounds(0, 0, 260, 140);
            compared += compare(box, type.getName() + ", large second figure", differences);
            box.setBounds(0, 0, 170, 90);
            box.setType(0);
            box.setIconVisibleState(IDiagramModelObject.ICON_VISIBLE_NEVER);
            compared += compare(box, type.getName() + ", no icon", differences);
        }

        assertEquals(List.of(), differences);
        assertTrue("compared " + compared, compared > 1200);
    }

    @Test
    public void shouldMeasureTheTextOfAnExpression_whenTheNameIsShort() {
        IDiagramModelArchimateObject box = service("Billing", 170, 90);
        draw(box, "Loan Document Management Platform of the northern region");
        List<String> differences = new ArrayList<>();

        assertTrue("measured although the name fits on one line", DrawnTitle.of(box, 170, 90, 40, false) != null);
        compare(box, "expression", differences);
        assertEquals(List.of(), differences);

        box.setTextPosition(0);
        box.getBounds().setHeight(24);
        assertTrue("precondition: Archi cuts it", ArchiFigureFixture.cut(box) > 0);
        assertEquals(1, fx.accessor.assessLayout(fx.viewId(), false).labelTruncationCount());
    }

    @Test
    public void shouldKnowThatABlankTextDrawsNothing() {
        IDiagramModelArchimateObject box = service(TWO_LINES, 100, 20);
        draw(box, " ");

        assertSame(DrawnTitle.NONE, DrawnTitle.of(box, 100, 20, 0, false));
        assertEquals(0, fx.accessor.assessLayout(fx.viewId(), false).labelTruncationCount());
    }

    /** One of Archi's own renderers fails like this where a class it needs is missing. */
    @Test
    public void shouldMeasureTheName_whenTheExpressionCannotBeRendered() throws Exception {
        IDiagramModelArchimateObject box = service(TWO_LINES, 120, 55);
        DrawnTitle plain = DrawnTitle.of(box, 120, 55, 0, false);
        draw(box, "${name} and more");
        figures.addRenderer((object, text) -> {
            throw new NoClassDefFoundError("missing");
        });

        assertEquals(plain, DrawnTitle.of(box, 120, 55, 0, false));
    }

    private static void draw(IDiagramModelObject object, String expression) {
        object.getFeatures().putString(TextRenderer.FEATURE_NAME, expression);
    }
}
