package net.vheerden.archi.mcp.model;

import java.util.List;

import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IBounds;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IDiagramModelContainer;
import com.archimatetool.model.IDiagramModelObject;

/**
 * Reads a view's geometry for {@link SpacingPreconditionInfeasibilityCertificate}: how many ArchiMate
 * elements it holds, the canvas area their boxes span, and their mean size. Groups and notes are left
 * out, since the certificate was calibrated on elements alone. Rectangles are taken on the canvas, not
 * relative to the parent.
 */
final class SpacingPreconditionReader {

    private int count;
    private long minX = Long.MAX_VALUE;
    private long minY = Long.MAX_VALUE;
    private long maxX = Long.MIN_VALUE;
    private long maxY = Long.MIN_VALUE;
    private double sizeSum;

    private SpacingPreconditionReader() {
    }

    /**
     * @param baseline     the metrics the tool starts from; its spacing is quoted in the offer, null tolerated
     * @param hub          the view's dominant hub, quoted in the offer, or null
     * @param routedRating the view's overall rating once routed, or null when it was not measured
     */
    static SpacingPreconditionInfeasibilityCertificate.Decision evaluate(IArchimateDiagramModel view,
            LayoutMetrics baseline, HubExtent hub, String routedRating) {
        SpacingPreconditionReader read = new SpacingPreconditionReader();
        read.walk(view.getChildren(), 0, 0);
        if (read.count == 0) {
            return SpacingPreconditionInfeasibilityCertificate.Decision.proceed();
        }
        double area = (double) (read.maxX - read.minX) * (double) (read.maxY - read.minY);
        return SpacingPreconditionInfeasibilityCertificate.evaluate(
                read.count, area, read.sizeSum / read.count,
                baseline != null ? baseline.avgSpacingPx() : Double.NaN,
                hub != null ? hub.hubWidthPx() : null,
                hub != null ? hub.hubHeightPx() : null,
                hub != null ? hub.maxHubConnectionCount() : null,
                view.getViewpoint(), routedRating);
    }

    private void walk(List<IDiagramModelObject> children, long parentX, long parentY) {
        for (IDiagramModelObject child : children) {
            IBounds b = child.getBounds();
            long x = parentX + b.getX();
            long y = parentY + b.getY();
            if (child instanceof IDiagramModelArchimateObject) {
                count++;
                minX = Math.min(minX, x);
                minY = Math.min(minY, y);
                maxX = Math.max(maxX, x + b.getWidth());
                maxY = Math.max(maxY, y + b.getHeight());
                sizeSum += (b.getWidth() + b.getHeight()) / 2.0;
            }
            if (child instanceof IDiagramModelContainer container) {
                walk(container.getChildren(), x, y);
            }
        }
    }
}
