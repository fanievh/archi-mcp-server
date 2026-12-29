package net.vheerden.archi.mcp.model;

import java.util.List;

import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IDiagramModelObject;

import net.vheerden.archi.mcp.response.dto.StructuredWarningCodes;
import net.vheerden.archi.mcp.response.dto.StructuredWarningDto;

/**
 * The structured warnings an {@code add-to-view} placement carries, in one order on every path: what
 * the placement grew into a sibling, then a label expression reading a property the element does not
 * carry, then a viewpoint that does not allow the element's type. Each is a disclosure, never a refusal.
 */
final class PlacementWarnings {

    private PlacementWarnings() {
    }

    /**
     * Writes {@code labelExpression} onto {@code placed}, a view object not yet on the view, as
     * update-view-object writes one; nothing for null or empty, which leave the object without one.
     *
     * @throws ModelAccessException when the expression holds a character a label cannot carry
     */
    static void applyLabelExpression(IDiagramModelObject placed, String labelExpression) {
        if (labelExpression != null && !labelExpression.isEmpty()) {
            placed.getFeatures().putString(UpdateViewObjectCommand.LABEL_EXPRESSION_FEATURE,
                    InputValidation.reject(labelExpression, "labelExpression"));
        }
    }

    static List<StructuredWarningDto> of(List<StructuredWarningDto> cascade, IArchimateDiagramModel view,
            IArchimateElement element, IDiagramModelObject placed, String labelExpression, boolean sizedFromName,
            DispatchArm arm) {
        return CascadeOverlapWarning.alongside(CascadeOverlapWarning.alongside(CascadeOverlapWarning.alongside(
                cascade, LabelExpressionPropertyCheck.forObject(placed, labelExpression, arm)),
                ViewpointConformance.placementWarning(view, element, placed.getId())),
                measuredName(sizedFromName, labelExpression, placed.getId()));
    }

    /**
     * The warning that autoSize measured the name while a label expression sets the drawn text; none for an
     * expression that draws only the name.
     */
    private static List<StructuredWarningDto> measuredName(boolean sizedFromName, String labelExpression,
            String viewObjectId) {
        if (!sizedFromName || labelExpression == null || labelExpression.isEmpty()
                || "${name}".equals(labelExpression)) {
            return List.of();
        }
        return List.of(new StructuredWarningDto(StructuredWarningCodes.AUTO_SIZE_MEASURED_NAME, "autoSize "
                + "measured the element's name, not the label expression, which is the text Archi draws, so the "
                + "label may not fit. Set width and height with update-view-object if it is cut.",
                "update-view-object", List.of(viewObjectId)));
    }
}
