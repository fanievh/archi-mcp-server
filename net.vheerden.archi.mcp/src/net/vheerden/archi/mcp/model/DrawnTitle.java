package net.vheerden.archi.mcp.model;

import java.util.function.IntUnaryOperator;

import org.eclipse.swt.SWTError;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IDiagramModelContainer;
import com.archimatetool.model.IDiagramModelGroup;
import com.archimatetool.model.IDiagramModelNote;
import com.archimatetool.model.IDiagramModelObject;
import com.archimatetool.model.IDiagramModelReference;
import com.archimatetool.model.IFontAttribute;
import com.archimatetool.model.IJunction;

/**
 * Where Archi draws an object's name, relative to the object's box, and whether the box shows all of it. The size
 * is what Archi's own text layout gives the name at the width the figure leaves for it, in the object's own
 * font, so a name that wraps has the height it is drawn with. Nothing clips the rectangle to the box: a name
 * taller than its box hangs out of it here, and is cut there in Archi.
 *
 * <p>One check decides whether a name fits: automatic sizing grows a box that fails it ({@link #fitted}) and
 * the layout assessment reports one that does, so what the one makes the other never reports.</p>
 *
 * @param cut    the box is too low for the lines of the name
 * @param broken the box is too narrow for the longest word, which Archi breaks
 */
record DrawnTitle(double x, double y, double width, double height, boolean cut, boolean broken) {

    /** The object draws no name: known, unlike null, so there is nothing to test and nothing left unmeasured. */
    static final DrawnTitle NONE = new DrawnTitle(0, 0, 0, 0, false, false);

    private static final Logger logger = LoggerFactory.getLogger(DrawnTitle.class);

    /** The margin a figure keeps on each side of its text. */
    private static final int MARGIN = 4;
    /** How far below its top edge a group's figure starts the text: its tab has a smaller margin than a box. */
    private static final int TAB_MARGIN = 2;
    /** How far the nubs of a component's second figure push its text to the right. */
    private static final int COMPONENT_NUBS = 18;
    /** What the side of a node's second figure, drawn as a box in perspective, takes from the width. */
    private static final int NODE_SIDE = 15;
    /** A single-line name this much narrower than its box cannot wrap, whatever its icon takes. */
    private static final int WIDEST_INSET = 2 * 27;
    /** A box this high shows one line of Archi's view font in every figure. */
    private static final int ONE_LINE_HEIGHT = ElementSizer.DEFAULT_HEIGHT;

    /**
     * Measures the name of {@code object} in a box of the given size.
     *
     * @param lineWidth the width of the name on one line, or 0 where it was not measured
     * @param image     whether the object shows an image, which can hide its type icon
     * @return {@link #NONE} for a blank name; null for an object that draws no name in a box, for a name that
     *         surely shows on one line in an object that holds nothing, and where the text cannot be measured
     */
    static DrawnTitle of(IDiagramModelObject object, int width, int height, double lineWidth, boolean image) {
        if (!drawsItsNameInABox(object)) {
            return null;
        }
        String own = object.getName() == null ? "" : object.getName();
        String name = NoteTextFit.drawnName(object, own);
        if (name.isBlank()) {
            return NONE;
        }
        boolean holds = TopLevelGroupTargets.isTarget(object)
                || object instanceof IDiagramModelContainer container && !container.getChildren().isEmpty();
        if (!holds && name.equals(own) && lineWidth > 0 && lineWidth <= width - WIDEST_INSET
                && height >= ONE_LINE_HEIGHT && fontOf(object) == null) {
            return null;
        }
        try {
            return measure(object, name, width, height, image);
        } catch (RuntimeException | SWTError e) {
            // SWTError too: a runtime without a display raises one or the other.
            logger.debug("Could not measure the title of {}", object.getId(), e);
            return null;
        }
    }

    /** Higher than the lines of any name, for asking about the width alone. */
    private static final int ANY_HEIGHT = 100_000;

    /** Which sides of a box may grow so that its name fits. */
    enum Grow { BOTH, WIDTH, HEIGHT }

    /**
     * The size at which {@code object} shows all of {@code name}: the given one where that does, else a larger one.
     *
     * <p>{@link Grow#BOTH} first adds to the width what the figure takes beyond the room {@link ElementSizer} left
     * beside the name, so the name keeps the lines that size was made for, and then the height those need.
     * {@link Grow#WIDTH} finds the least width, and {@link Grow#HEIGHT} keeps a word broken that is wider than
     * the box.</p>
     *
     * @param name the text the object will draw
     * @param font the font it will draw it in, or null for Archi's view font
     * @return {width, height}; the given size for an object that draws no name in a box, and where the text
     *         cannot be measured
     */
    static int[] fitted(IDiagramModelObject object, String name, String font, int width, int height, Grow grow) {
        int[] given = {width, height};
        if (name == null || name.isBlank() || !drawsItsNameInABox(object)) {
            return given;
        }
        try {
            Frame frame = Frame.of(object, showsImage(object));
            int narrowest = frame.beside() + NoteTextFit.longestWord(name, font);
            if (grow == Grow.HEIGHT) {
                return width <= frame.beside() ? given
                        : new int[] {width, Math.max(height, frame.heightFor(name, width, font, height))};
            }
            if (width >= narrowest && frame.heightFor(name, width, font, height) <= height) {
                return given;
            }
            if (grow == Grow.WIDTH) {
                return new int[] {leastWidth(frame, name, font, Math.max(width, narrowest), height), height};
            }
            int wide = Math.max(narrowest, width + Math.max(0, frame.beside() - ElementSizer.HORIZONTAL_PADDING));
            return new int[] {wide, Math.max(height, frame.heightFor(name, wide, font, height))};
        } catch (RuntimeException | SWTError e) {
            logger.debug("Could not fit the name of {}; its box keeps the estimated size", object.getId(), e);
            return given;
        }
    }

    /**
     * {@link #fitted(IDiagramModelObject, String, String, int, int, Grow)} for the text and the font an object on a
     * view will have once the work staged ahead of the asking operation has run.
     */
    static int[] fitted(IDiagramModelObject object, StagedViewState staged, int width, int height, Grow grow) {
        return fitted(object, drawnName(object, staged), fontOf(object, staged), width, height, grow);
    }

    /** {@code width}, or the width the longest word needs in {@code object} where that is more. */
    static int widthForWords(IDiagramModelObject object, StagedViewState staged, int width) {
        return fitted(object, staged, width, ANY_HEIGHT, Grow.WIDTH)[0];
    }

    /**
     * How much of the top of a container its name takes: {@code reserved} where the name ends within that, else
     * up to a little below its last line. The container's height is asked for because one figure starts its text
     * lower the higher it is, and a deeper band makes the container higher.
     *
     * @param heightFor the height the container gets with a band this deep
     */
    static int nameBand(IDiagramModelObject object, StagedViewState staged, int width, int reserved,
            IntUnaryOperator heightFor) {
        String name = drawnName(object, staged);
        String font = fontOf(object, staged);
        int band = reserved;
        for (int bottom = bottomOfNameAtTop(object, name, font, width, heightFor.applyAsInt(band)); bottom > band;
                bottom = bottomOfNameAtTop(object, name, font, width, heightFor.applyAsInt(band))) {
            band = bottom + ElementSizer.LABEL_CHILD_CLEARANCE;
        }
        return band;
    }

    private static String drawnName(IDiagramModelObject object, StagedViewState staged) {
        String name = staged.layoutNameOf(object);
        return name == null ? null : NoteTextFit.drawnName(object, name);
    }

    private static String fontOf(IDiagramModelObject object, StagedViewState staged) {
        return object instanceof IDiagramModelArchimateObject element ? staged.fontOf(element) : fontOf(object);
    }

    /** The least width from {@code low} up at which the name needs no more than {@code height}, or its fewest lines. */
    private static int leastWidth(Frame frame, String name, String font, int low, int height) {
        int high = Math.max(low, frame.beside() + NoteTextFit.nameSize(name, Integer.MAX_VALUE, font)[0]);
        int allowed = Math.max(height, frame.heightFor(name, high, font, height));
        while (low < high) {
            int middle = (low + high) / 2;
            if (frame.heightFor(name, middle, font, height) <= allowed) {
                high = middle;
            } else {
                low = middle + 1;
            }
        }
        return high;
    }

    /**
     * How far below the top edge the last line of {@code name} ends in a box of this size, or 0 where the name is
     * not at the top or cannot be measured.
     */
    private static int bottomOfNameAtTop(IDiagramModelObject object, String name, String font, int width, int height) {
        if (name == null || name.isBlank() || !drawsItsNameInABox(object)
                || AssessmentCollector.textPosition(object) != AssessmentNode.TEXT_POSITION_TOP) {
            return 0;
        }
        try {
            Frame frame = Frame.of(object, showsImage(object));
            return frame.top(height) + NoteTextFit.nameSize(name, frame.room(width), font)[1];
        } catch (RuntimeException | SWTError e) {
            logger.debug("Could not measure the name of {}", object.getId(), e);
            return 0;
        }
    }

    /** Whether the object shows an image, its own or its specialization's, which can hide its type icon. */
    private static boolean showsImage(IDiagramModelObject object) {
        return ImageHelper.readImagePath(object) != null || ImageHelper.readProfileImagePath(object) != null;
    }

    private static String fontOf(IDiagramModelObject object) {
        return object instanceof IFontAttribute styled ? styled.getFont() : null;
    }

    private static boolean drawsItsNameInABox(IDiagramModelObject object) {
        return object instanceof IDiagramModelGroup || object instanceof IDiagramModelReference
                || object instanceof IDiagramModelArchimateObject element
                        && !(element.getArchimateConcept() instanceof IJunction);
    }

    private static DrawnTitle measure(IDiagramModelObject object, String name, int width, int height,
            boolean image) {
        Frame frame = Frame.of(object, image);
        String font = fontOf(object);
        int room = frame.room(width);
        int[] size = NoteTextFit.nameSize(name, room, font);
        double x = switch (object.getTextAlignment()) {
            case AssessmentNode.TEXT_ALIGNMENT_LEFT -> frame.left();
            case AssessmentNode.TEXT_ALIGNMENT_RIGHT -> width - frame.right() - size[0];
            default -> frame.left() + (room - size[0]) / 2.0;
        };
        double y = switch (frame.position()) {
            case AssessmentNode.TEXT_POSITION_CENTRE -> (height - size[1]) / 2.0 + frame.shift(height);
            case AssessmentNode.TEXT_POSITION_BOTTOM -> height - frame.margin() + frame.shift(height) - size[1];
            default -> frame.top(height);
        };
        return new DrawnTitle(x, y, size[0], size[1], frame.needed(size[1], height) > height,
                room < NoteTextFit.longestWord(name, font));
    }

    /**
     * What an object's figure keeps free around its name.
     *
     * @param left     from the left edge to the text's room
     * @param right    from the right edge to the text's room
     * @param margin   above and below the text's room
     * @param position where the name is, from top to bottom
     * @param second   the type of an element drawn in its second figure, else ""
     */
    private record Frame(int left, int right, int margin, int position, boolean tab, String second) {

        static Frame of(IDiagramModelObject object, boolean image) {
            boolean tab = TopLevelGroupTargets.isTarget(object);
            int position = AssessmentCollector.textPosition(object);
            boolean top = position == AssessmentNode.TEXT_POSITION_TOP;
            int alignment = object.getTextAlignment();
            int left = MARGIN;
            int right = MARGIN;
            int icon = top ? iconInset(object, image) : 0;
            if (alignment == AssessmentNode.TEXT_ALIGNMENT_RIGHT) {
                right += icon;
            } else if (alignment == AssessmentNode.TEXT_ALIGNMENT_CENTRE && !tab) {
                left += icon;
                right += icon;
            }
            String second = secondFigure(object) ? typeOf(object) : ""; // its figures shape the text's room differently
            if (second.equals("ApplicationComponent")) {
                left += COMPONENT_NUBS;
            } else if (second.equals("Node") && alignment != AssessmentNode.TEXT_ALIGNMENT_LEFT) {
                right += top && alignment == AssessmentNode.TEXT_ALIGNMENT_RIGHT ? NODE_SIDE / 2 : NODE_SIDE;
            }
            return new Frame(left, right, marginAbove(second), position, tab, second);
        }

        int beside() {
            return left + right;
        }

        int room(int width) {
            return Math.max(1, width - beside());
        }

        /** How far below its place in a plain box the figure moves the text's room; negative for up. */
        int shift(int height) {
            return switch (position) {
                case AssessmentNode.TEXT_POSITION_CENTRE -> second.equals("Node") ? 7 : 0;
                case AssessmentNode.TEXT_POSITION_BOTTOM -> second.equals("Contract") ? -8 : 0;
                default -> tab ? TAB_MARGIN - margin : drop(second, height);
            };
        }

        int top(int height) {
            return margin + shift(height);
        }

        /**
         * The height a box needs to show {@code text} pixels of lines. The margin is kept on both sides, and the
         * text is clipped to it; a room the figure moved also ends at the edge it was moved towards, on the one
         * side for a name at the top or the bottom and on both for a centred one, which grows both ways.
         */
        int needed(int text, int height) {
            int shift = Math.abs(shift(height));
            int towards = Math.max(margin, shift);
            return text + towards + (position == AssessmentNode.TEXT_POSITION_CENTRE ? towards : margin);
        }

        /** The height at which a box this wide shows every line, from {@code height} up where that depends on it. */
        int heightFor(String name, int width, String font, int height) {
            int text = NoteTextFit.nameSize(name, room(width), font)[1];
            int at = height;
            while (needed(text, at) > at) {
                at++;
            }
            return at == height ? needed(text, height) : at;
        }
    }

    private static boolean secondFigure(IDiagramModelObject object) {
        return object instanceof IDiagramModelArchimateObject element && element.getType() != 0;
    }

    private static String typeOf(IDiagramModelObject object) {
        return object instanceof IDiagramModelArchimateObject element && element.getArchimateElement() != null
                ? element.getArchimateElement().eClass().getName() : "";
    }

    /** The margin above and below the text: none in the second figures whose outline is not a box. */
    private static int marginAbove(String second) {
        return switch (second) {
            case "Assessment", "BusinessActor", "Capability", "CourseOfAction", "Driver", "Equipment", "Facility",
                    "Gap", "Goal", "Location", "Material", "Outcome", "Plateau" -> 0;
            default -> second.endsWith("Interaction") || second.endsWith("Interface") ? 0 : MARGIN;
        };
    }

    /** How much lower a second figure starts a name at the top, below the lid, the bar or the arrow it draws there. */
    private static int drop(String second, int height) {
        return switch (second) {
            case "Node" -> 14;
            case "BusinessObject", "DataObject", "Contract" -> 8;
            case "Product", "Representation" -> 7;
            default -> second.endsWith("Process") ? height / 5 : 0;
        };
    }

    /** What the type icon takes from the width of a name at the top, on the icon's side. */
    private static int iconInset(IDiagramModelObject object, boolean image) {
        int state = object.getIconVisibleState();
        if (state == IDiagramModelObject.ICON_VISIBLE_NEVER
                || state == IDiagramModelObject.ICON_VISIBLE_IF_NO_IMAGE_DEFINED && image) {
            return 0;
        }
        return Math.max(0, iconOffset(object) - MARGIN);
    }

    /** {@code getIconOffset()} of each of Archi's figures, which names no constant for it. */
    private static int iconOffset(IDiagramModelObject object) {
        if (object instanceof IDiagramModelReference) {
            return 22;
        }
        if (!(object instanceof IDiagramModelArchimateObject)) {
            return 0;
        }
        String type = typeOf(object);
        if (type.equals("Artifact")) {
            return 22;
        }
        if (type.endsWith("Collaboration")) {
            return 20;
        }
        if (secondFigure(object)) {
            return 0;
        }
        return switch (type) {
            case "Location" -> 16;
            case "BusinessActor", "Plateau" -> 17;
            case "Capability", "Meaning", "WorkPackage" -> 19;
            case "Assessment", "Deliverable", "Representation", "Value" -> 21;
            case "Constraint", "Driver", "Gap", "Principle", "Stakeholder" -> 23;
            case "CourseOfAction", "ValueStream" -> 25;
            case "Outcome" -> 27;
            case "CommunicationNetwork", "DistributionNetwork", "Path", "Equipment", "Goal", "Material",
                    "Requirement", "Resource" -> 22;
            default -> type.endsWith("Service") || type.endsWith("Interface") || type.endsWith("Event") ? 22 : 20;
        };
    }
}
