package net.vheerden.archi.mcp.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.emf.common.notify.Notification;
import org.eclipse.emf.common.notify.Notifier;
import org.eclipse.emf.ecore.util.EContentAdapter;
import org.eclipse.gef.commands.CommandStack;
import org.eclipse.gef.commands.CompoundCommand;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.archimatetool.model.FolderType;
import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IArchimateFactory;
import com.archimatetool.model.IArchimateModel;
import com.archimatetool.model.IArchimateRelationship;
import com.archimatetool.model.IDiagramModelArchimateConnection;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IFolder;

/**
 * Pins that a {@code clone-view} whose copy throws part-way leaves no part-made clone behind.
 *
 * <p>The copy writes the clone's metadata, then its objects, then wires its connections. A throw part-way
 * through left what was written so far in the clone, and since the clone's undo and redo act only on a
 * copy that completed, nothing could take it out again: copied boxes and half-wired connections drew the
 * source's concepts from a view no undo entry covered. The copy now takes back what it wrote before the
 * failure reaches the caller, and the original failure is the one that does.</p>
 */
public class CloneViewPartialCopyRollbackTest {

    private final IArchimateFactory factory = IArchimateFactory.eINSTANCE;
    private AgentAuthoredCompoundCommand.Notices archi;
    private IArchimateModel model;
    private IArchimateDiagramModel source;
    private IArchimateDiagramModel clone;
    private IArchimateElement ledger;
    private IArchimateElement billing;
    private IArchimateRelationship serves;

    @Before
    public void setUp() {
        archi = AgentAuthoredCompoundCommand.notices;
        AgentAuthoredCompoundCommand.notices = (s, p) -> { };
    }

    @After
    public void tearDown() {
        AgentAuthoredCompoundCommand.notices = archi;
    }

    /** A source view with two boxes, a connection between them, and documentation; an empty clone beside it. */
    private void fixture() {
        model = factory.createArchimateModel();
        model.setDefaults();
        ledger = factory.createApplicationComponent();
        ledger.setName("Ledger");
        billing = factory.createApplicationComponent();
        billing.setName("Billing");
        model.getFolder(FolderType.APPLICATION).getElements().add(ledger);
        model.getFolder(FolderType.APPLICATION).getElements().add(billing);
        serves = factory.createServingRelationship();
        serves.connect(ledger, billing);
        model.getFolder(FolderType.RELATIONS).getElements().add(serves);

        IFolder views = model.getFolder(FolderType.DIAGRAMS);
        source = factory.createArchimateDiagramModel();
        source.setName("Source");
        source.setDocumentation("about the source");
        views.getElements().add(source);
        IDiagramModelArchimateObject a = box(ledger, 10);
        IDiagramModelArchimateObject b = box(billing, 200);
        IDiagramModelArchimateConnection conn = factory.createDiagramModelArchimateConnection();
        conn.setArchimateRelationship(serves);
        conn.connect(a, b);

        clone = factory.createArchimateDiagramModel();
        clone.setName("Clone");
        clone.setDocumentation("before");
    }

    private IDiagramModelArchimateObject box(IArchimateElement element, int x) {
        IDiagramModelArchimateObject box = factory.createDiagramModelArchimateObject();
        box.setArchimateElement(element);
        box.setBounds(x, 10, 120, 55);
        source.getChildren().add(box);
        return box;
    }

    /** Throws on the k-th change to what it watches. */
    private static final class FailingAt extends EContentAdapter {
        private final int k;
        private int seen;
        private RuntimeException thrown;

        FailingAt(int k) {
            this.k = k;
        }

        @Override
        public void notifyChanged(Notification n) {
            super.notifyChanged(n);
            if (!n.isTouch() && ++seen == k && thrown == null) {
                thrown = new IllegalStateException("listener failed at change " + k);
                throw thrown;
            }
        }

        @Override
        protected void removeAdapter(Notifier notifier) {
            // stays on what it watched until the test drops it
        }
    }

    @Test
    public void shouldTakeBackThePartialCopy_whenTheCopyThrowsAtAnyStep() {
        List<String> wrong = new ArrayList<>();
        int k = 1;
        for (; k < 200; k++) {
            fixture();
            model.getFolder(FolderType.DIAGRAMS).getElements().add(clone);
            CloneViewContentsCommand copy = new CloneViewContentsCommand(source, clone, model);
            FailingAt failing = new FailingAt(k);
            clone.eAdapters().add(failing);
            try {
                copy.execute();
            } catch (IllegalStateException e) {
                if (e != failing.thrown) {
                    wrong.add("change " + k + ": another failure reached the caller: " + e);
                }
            } finally {
                clone.eAdapters().remove(failing);
            }
            if (failing.thrown == null) {
                break; // the copy completed: every step before this one has been swept
            }
            if (!clone.getChildren().isEmpty()) {
                wrong.add("change " + k + ": " + clone.getChildren().size() + " copied object(s) left in the clone");
            }
            if (!"before".equals(clone.getDocumentation())) {
                wrong.add("change " + k + ": the clone's metadata was not restored: " + clone.getDocumentation());
            }
            if (serves.getReferencingDiagramComponents().size() != 1) {
                wrong.add("change " + k + ": the relationship is drawn " + serves.getReferencingDiagramComponents()
                        .size() + " times");
            }
            if (ledger.getReferencingDiagramComponents().size() != 1) {
                wrong.add("change " + k + ": Ledger is drawn " + ledger.getReferencingDiagramComponents().size()
                        + " times");
            }
        }
        assertTrue("fixture check: the copy makes several changes to sweep, swept " + (k - 1), k > 4);
        assertEquals(List.of(), wrong);
    }

    @Test
    public void shouldLeaveNoUndoEntry_andReportTheOriginalFailure_whenACloneFailsPartWay() {
        fixture();
        CompoundCommand pair = new CompoundCommand("Clone view");
        CloneViewContentsCommand.addTo(pair, source, clone, model.getFolder(FolderType.DIAGRAMS), model);
        FailingAt failing = new FailingAt(6); // while a connection is wired
        clone.eAdapters().add(failing);
        CommandStack stack = new CommandStack();

        try {
            MutationDispatcher.executeEntry(stack, new AgentAuthoredCompoundCommand(pair));
            fail("a clone that failed part-way must not succeed");
        } catch (AgentAuthoredCompoundCommand.Failed failed) {
            assertSame("the original failure is kept", failing.thrown, failed.getCause());
        } finally {
            clone.eAdapters().remove(failing);
        }

        assertEquals("no undo entry", 0, stack.getCommands().length);
        assertTrue("no clone left in the model", !model.getFolder(FolderType.DIAGRAMS).getElements().contains(clone));
        assertTrue("no part of the copy left in the clone", clone.getChildren().isEmpty());
        assertEquals(1, serves.getReferencingDiagramComponents().size());
    }
}
