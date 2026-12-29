package net.vheerden.archi.mcp.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.List;

import org.eclipse.gef.commands.Command;
import org.eclipse.gef.commands.CommandStack;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.archimatetool.model.FolderType;
import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IArchimateFactory;
import com.archimatetool.model.IArchimateModel;
import com.archimatetool.model.IArchimateRelationship;
import com.archimatetool.model.IFolder;
import com.fasterxml.jackson.databind.ObjectMapper;

import net.vheerden.archi.mcp.response.dto.DeleteResultDto;

/**
 * Pins what a delete reports about an attached relationship that no folder holds.
 *
 * <p>Such a relationship exists only as a cross-reference: the delete cannot take it out of a folder,
 * so it is left in the model as it is. It used to be counted in {@code relationshipsRemoved} all the
 * same, so the reply claimed a removal that never happened. It is now named, by id, under
 * {@code relationshipsLeftBehind}, which is absent when nothing was left behind.</p>
 */
public class DeleteLeftBehindRelationshipTest {

    private static final String SESSION = "delete-left-behind";
    private static final ObjectMapper JSON = new ObjectMapper();

    private final IArchimateFactory factory = IArchimateFactory.eINSTANCE;
    private final MergeElementsCommandTest.StubEditorModelManager models =
            new MergeElementsCommandTest.StubEditorModelManager();
    private AgentAuthoredCompoundCommand.Notices archi;
    private IArchimateModel model;
    private ArchiModelAccessorImpl accessor;
    private IArchimateElement customer;
    private IArchimateElement process;

    @Before
    public void setUp() {
        archi = AgentAuthoredCompoundCommand.notices;
        AgentAuthoredCompoundCommand.notices = (source, property) -> { };
        model = factory.createArchimateModel();
        model.setId("model-left-behind");
        model.setDefaults();
        models.setModels(List.of(model));
        CommandStack stack = new CommandStack();
        model.setAdapter(CommandStack.class, stack);
        MutationDispatcher dispatcher = new MutationDispatcher(() -> model) {
            @Override
            public void dispatchImmediate(Command command) {
                executeEntry(stack, agentEntry(command));
            }

            @Override
            protected void dispatchCommand(Command command) {
                executeEntry(stack, agentEntry(command));
            }
        };
        dispatcher.setApprovalModeProvider(() -> false);
        accessor = new ArchiModelAccessorImpl(models, dispatcher);

        customer = element("customer", factory.createBusinessActor());
        process = element("process", factory.createBusinessProcess());
    }

    @After
    public void tearDown() {
        accessor.dispose();
        AgentAuthoredCompoundCommand.notices = archi;
    }

    private IArchimateElement element(String id, IArchimateElement element) {
        element.setId(id);
        element.setName(id);
        model.getDefaultFolderForObject(element).getElements().add(element);
        return element;
    }

    /** A relationship between the two ends, held by a folder when {@code filed}, else by none. */
    private IArchimateRelationship relationship(String id, com.archimatetool.model.IArchimateConcept source,
            com.archimatetool.model.IArchimateConcept target, boolean filed) {
        IArchimateRelationship rel = factory.createAssociationRelationship();
        rel.setId(id);
        rel.connect(source, target);
        if (filed) {
            model.getFolder(FolderType.RELATIONS).getElements().add(rel);
        }
        return rel;
    }

    @Test
    public void shouldNameTheRelationshipLeftBehind_andNotCountItRemoved_whenDeletingAnElement() throws Exception {
        relationship("rel-filed", customer, process, true);
        IArchimateRelationship orphan = relationship("rel-orphan", customer, process, false);

        DeleteResultDto dto = accessor.deleteElement(SESSION, "customer").entity();

        assertEquals("only the relationship the delete removed is counted", 1, dto.relationshipsRemoved());
        assertEquals(List.of("rel-orphan"), dto.relationshipsLeftBehind());
        assertTrue("fixture check: the orphan was not touched", orphan.getSource() == customer);
        assertTrue(JSON.writeValueAsString(dto), JSON.writeValueAsString(dto).contains("\"relationshipsLeftBehind\""));
    }

    @Test
    public void shouldNameTheRelationshipLeftBehind_whenDeletingARelationship() {
        IArchimateRelationship filed = relationship("rel-filed", customer, process, true);
        relationship("rel-orphan-on-rel", customer, filed, false);

        DeleteResultDto dto = accessor.deleteRelationship(SESSION, "rel-filed").entity();

        assertEquals(0, dto.relationshipsRemoved());
        assertEquals(List.of("rel-orphan-on-rel"), dto.relationshipsLeftBehind());
    }

    @Test
    public void shouldNameTheRelationshipLeftBehind_whenForceDeletingAFolder() {
        IFolder business = model.getFolder(FolderType.BUSINESS);
        IFolder sub = factory.createFolder();
        sub.setId("folder-sub");
        sub.setName("Sub");
        business.getFolders().add(sub);
        sub.getElements().add(customer);
        relationship("rel-filed", customer, process, true);
        relationship("rel-orphan", customer, process, false);

        DeleteResultDto dto = accessor.deleteFolder(SESSION, "folder-sub", true).entity();

        assertEquals("only the relationship the delete removed is counted", 1, dto.relationshipsRemoved());
        assertEquals(List.of("rel-orphan"), dto.relationshipsLeftBehind());
    }

    @Test
    public void shouldKeepTheRelationshipsLeftBehind_whenTheReplyIsRenamed() {
        DeleteResultDto dto = new DeleteResultDto("e", "old", "BusinessActor", 1, 0, 0, null, null, null,
                List.of("rel-orphan"));

        assertEquals(List.of("rel-orphan"), dto.withName("new").relationshipsLeftBehind());
        assertEquals("new", dto.withName("new").name());
    }

    @Test
    public void shouldOmitTheField_whenNothingIsLeftBehind() throws Exception {
        relationship("rel-filed", customer, process, true);

        DeleteResultDto dto = accessor.deleteElement(SESSION, "customer").entity();

        assertEquals(1, dto.relationshipsRemoved());
        assertNull(dto.relationshipsLeftBehind());
        assertFalse(JSON.writeValueAsString(dto).contains("relationshipsLeftBehind"));
    }
}
