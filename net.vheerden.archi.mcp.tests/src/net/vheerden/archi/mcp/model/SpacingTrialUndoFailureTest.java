package net.vheerden.archi.mcp.model;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.fail;

import java.util.List;

import org.eclipse.gef.commands.Command;
import org.eclipse.gef.commands.CommandStack;
import org.eclipse.gef.commands.CompoundCommand;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.archimatetool.model.FolderType;
import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IArchimateFactory;
import com.archimatetool.model.IArchimateModel;
import com.archimatetool.model.IBusinessActor;
import com.archimatetool.model.IFolder;

import net.vheerden.archi.mcp.response.ErrorCode;
import net.vheerden.archi.mcp.response.dto.AssessLayoutResultDto;

/**
 * Pins what {@code adjust-view-spacing} reports when its trial pass fails and undoing the trial fails
 * too.
 *
 * <p>The tool applies its spacing for a moment, routes and assesses the view, and undoes the trial in
 * a {@code finally}. When the assessment threw and the undo then threw as well, the undo's exception
 * replaced the assessment's, so the caller was told about the second failure and never about the one
 * that started it. The original failure must reach the caller with the undo's failure suppressed on
 * it; an undo failure with nothing before it still reaches the caller on its own.</p>
 */
public class SpacingTrialUndoFailureTest {

    private static final String SESSION = "spacing-trial-undo-failure-session";

    private MergeElementsCommandTest.StubEditorModelManager stubModelManager;
    private ArchiModelAccessorImpl accessor;
    private CommandStack stack;
    private IArchimateModel model;
    private IArchimateDiagramModel view;

    /** Thrown by the assessment of the trial, when set. */
    private RuntimeException assessmentFailure;
    /** Thrown by the trial's undo, when set. */
    private RuntimeException undoFailure;
    /** Set once the call under test has applied its trial; the assessments before it run as usual. */
    private boolean armed;
    private boolean trialApplied;

    @Before
    public void setUp() {
        IArchimateFactory factory = IArchimateFactory.eINSTANCE;
        stubModelManager = new MergeElementsCommandTest.StubEditorModelManager();
        model = factory.createArchimateModel();
        model.setName("Spacing Trial Fixture");
        model.setId("model-spacing-trial");
        model.setDefaults();
        IFolder diagrams = model.getFolder(FolderType.DIAGRAMS);
        view = factory.createArchimateDiagramModel();
        view.setId("view-1");
        view.setName("Trial");
        diagrams.getElements().add(view);
        IFolder business = model.getFolder(FolderType.BUSINESS);
        for (int i = 1; i <= 3; i++) {
            IBusinessActor a = factory.createBusinessActor();
            a.setId("actor-" + i);
            business.getElements().add(a);
        }
        stubModelManager.setModels(List.of(model));

        stack = new CommandStack();
        MutationDispatcher dispatcher = new MutationDispatcher(() -> model) {
            @Override
            public void dispatchImmediate(Command command) {
                stack.execute(new AgentAuthoredCompoundCommand(toPlainCompound(command)));
                trialApplied = armed;
            }
            @Override
            protected void dispatchCommand(Command command) {
                stack.execute(new AgentAuthoredCompoundCommand(toPlainCompound(command)));
            }
            @Override
            public UndoRedoState undo(int steps) {
                if (undoFailure != null) {
                    throw undoFailure;
                }
                for (int i = 0; i < steps && stack.canUndo(); i++) {
                    stack.undo();
                }
                return null;
            }
        };
        dispatcher.setApprovalModeProvider(() -> false);
        accessor = new ArchiModelAccessorImpl(stubModelManager, dispatcher) {
            @Override
            public AssessLayoutResultDto assessLayout(String viewId, boolean includeViolatorIds) {
                if (trialApplied && assessmentFailure != null) {
                    throw assessmentFailure;
                }
                return super.assessLayout(viewId, includeViolatorIds);
            }
        };
    }

    @After
    public void tearDown() {
        if (accessor != null) {
            accessor.dispose();
        }
    }

    private static Command toPlainCompound(Command command) {
        if (command instanceof CompoundCommand compound) {
            CompoundCommand plain = new CompoundCommand(compound.getLabel());
            for (Object child : compound.getCommands()) {
                plain.add(toPlainCompound((Command) child));
            }
            return plain;
        }
        return command;
    }

    /** One group holding three elements, so the spacing pass has something to space. */
    private void groupOfThree() {
        String group = accessor.addGroupToView(SESSION, view.getId(), "Group", 0, 0, 400, 200, null, null,
                null).entity().viewObjectId();
        for (int i = 1; i <= 3; i++) {
            accessor.addToView(SESSION, view.getId(), "actor-" + i, 10 + (i - 1) * 90, 30, 60, 30, false, group,
                    null, null);
        }
    }

    @Test
    public void shouldReportTheTrialsOwnFailure_withTheUndoFailureSuppressedOnIt() {
        groupOfThree();
        assessmentFailure = new ModelAccessException("the trial's assessment failed", ErrorCode.INTERNAL_ERROR);
        undoFailure = new IllegalStateException("undoing the trial failed too");
        armed = true;

        try {
            accessor.adjustViewSpacing(SESSION, view.getId(), 40, null, null, true);
            fail("a failed trial must reach the caller");
        } catch (RuntimeException thrown) {
            assertSame("the failure that started it must reach the caller, not the undo's", assessmentFailure,
                    thrown);
            assertArrayEquals("the undo's failure must not be lost", new Throwable[] {undoFailure},
                    thrown.getSuppressed());
        }
    }

    @Test
    public void shouldStillReportAnUndoFailure_whenNothingFailedBeforeIt() {
        groupOfThree();
        undoFailure = new IllegalStateException("undoing the trial failed");
        armed = true;

        try {
            accessor.adjustViewSpacing(SESSION, view.getId(), 40, null, null, true);
            fail("a failed undo must reach the caller");
        } catch (RuntimeException thrown) {
            Throwable reached = thrown == undoFailure ? thrown : thrown.getCause();
            assertSame("an undo failure with nothing before it still reaches the caller", undoFailure, reached);
        }
    }
}
