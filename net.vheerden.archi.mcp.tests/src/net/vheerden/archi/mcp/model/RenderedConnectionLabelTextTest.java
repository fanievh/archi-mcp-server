package net.vheerden.archi.mcp.model;

import static org.junit.Assert.assertEquals;

import java.util.List;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.archimatetool.model.FolderType;
import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IArchimateFactory;
import com.archimatetool.model.IArchimateModel;
import com.archimatetool.model.IAssociationRelationship;
import com.archimatetool.model.IBusinessActor;
import com.archimatetool.model.IDiagramModelArchimateConnection;
import com.archimatetool.model.IDiagramModelArchimateObject;

/**
 * A connection whose label expression draws more than its relationship's name is measured by the
 * text Archi draws, not by the name and not by the expression's source: the assessor, the label
 * optimizer and the router's label stage size a label box from it. Before they shared one reader,
 * each took the relationship name, so a label drawn several times wider than the name was scored
 * and cleared at the name's width.
 */
public class RenderedConnectionLabelTextTest {

    private static final String EXPRESSION = "${name} realises the payments ledger";
    private static final String DRAWN = "Pays realises the payments ledger";

    private IArchimateDiagramModel view;
    private IDiagramModelArchimateConnection conn;
    private ArchiFigureFixture renderer;

    @Before
    public void setUp() throws Exception {
        // Archi's label renderers, as the editor installs them, less the one that reads its bundle.
        renderer = ArchiFigureFixture.install();
        IArchimateFactory f = IArchimateFactory.eINSTANCE;
        IArchimateModel model = f.createArchimateModel();
        model.setDefaults();
        view = f.createArchimateDiagramModel();
        view.setId("view-1");
        model.getFolder(FolderType.DIAGRAMS).getElements().add(view);
        IDiagramModelArchimateObject a = place(f, model, "a", 40);
        IDiagramModelArchimateObject b = place(f, model, "b", 600);
        IAssociationRelationship rel = f.createAssociationRelationship();
        rel.setId("rel-1");
        rel.setName("Pays");
        rel.setSource(a.getArchimateElement());
        rel.setTarget(b.getArchimateElement());
        model.getFolder(FolderType.RELATIONS).getElements().add(rel);
        conn = f.createDiagramModelArchimateConnection();
        conn.setId("conn-1");
        conn.setArchimateRelationship(rel);
        conn.connect(a, b);
        conn.getFeatures().putString("labelExpression", EXPRESSION);
    }

    @After
    public void tearDown() throws Exception {
        renderer.close();
    }

    @Test
    public void drawnLabelText_shouldBeTheRenderedExpression() {
        assertEquals(DRAWN, LabelVisibilityReadback.drawnLabelText(conn, null));
    }

    @Test
    public void drawnLabelText_shouldBeTheName_whenThereIsNoExpression() {
        conn.getFeatures().remove("labelExpression");
        assertEquals("Pays", LabelVisibilityReadback.drawnLabelText(conn, null));
    }

    @Test
    public void drawnLabelText_shouldBeEmpty_whenTheLabelIsHidden() {
        assertEquals("", LabelVisibilityReadback.drawnLabelText(conn,
                new QueuedLabels(java.util.Map.of("conn-1", false), java.util.Map.of())));
    }

    @Test
    public void drawnLabelText_shouldStayTheRenderedExpression_whenTheBatchRenamesTheRelationship() {
        QueuedLabels renamed = new QueuedLabels(java.util.Map.of(), java.util.Map.of("rel-1", "Settles"));
        assertEquals(DRAWN, LabelVisibilityReadback.drawnLabelText(conn, renamed));
        conn.getFeatures().remove("labelExpression");
        assertEquals("Settles", LabelVisibilityReadback.drawnLabelText(conn, renamed));
    }

    /**
     * An expression Archi cannot evaluate renders as a fixed error sentence, not as the label: a
     * property whose value names itself grows on every pass until Archi gives up. The text the
     * label is measured as is then the name.
     */
    @Test
    public void drawnLabelText_shouldBeTheName_whenArchiCannotEvaluateTheExpression() {
        com.archimatetool.model.IProperty loop = IArchimateFactory.eINSTANCE.createProperty();
        loop.setKey("loop");
        loop.setValue("${property:loop}+");
        conn.getArchimateRelationship().getProperties().add(loop);
        conn.getFeatures().putString("labelExpression", "${property:loop}");
        assertEquals("Pays", LabelVisibilityReadback.drawnLabelText(conn, null));
    }

    @Test
    public void assessor_shouldMeasureTheDrawnText() {
        List<AssessmentConnection> connections = AssessmentCollector.collectAssessmentConnections(view,
                AssessmentCollector.collectAssessmentNodes(view), null);
        assertEquals(DRAWN, connections.get(0).labelText());
    }

    @Test
    public void labelOptimizer_shouldPlaceTheDrawnText() {
        assertEquals(DRAWN, LabelOptimizationPass.buildInput(view, null).batchInput().get(0).labelText());
    }

    private IDiagramModelArchimateObject place(IArchimateFactory f, IArchimateModel model, String id, int x) {
        IBusinessActor actor = f.createBusinessActor();
        actor.setId(id);
        model.getFolder(FolderType.BUSINESS).getElements().add(actor);
        IDiagramModelArchimateObject o = f.createDiagramModelArchimateObject();
        o.setId("obj-" + id);
        o.setArchimateElement(actor);
        o.setBounds(x, 100, 120, 55);
        view.getChildren().add(o);
        return o;
    }
}
