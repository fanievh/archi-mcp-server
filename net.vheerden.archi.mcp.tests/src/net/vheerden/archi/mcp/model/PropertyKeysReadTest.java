package net.vheerden.archi.mcp.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.archimatetool.model.FolderType;
import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IArchimateFactory;
import com.archimatetool.model.IArchimateModel;
import com.archimatetool.model.IArchimateRelationship;
import com.archimatetool.model.IBusinessActor;
import com.archimatetool.model.IDiagramModelArchimateConnection;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IProperties;
import com.archimatetool.model.IProperty;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import io.modelcontextprotocol.spec.McpSchema;
import net.vheerden.archi.mcp.handlers.HandlerRegistrar;
import net.vheerden.archi.mcp.handlers.SearchHandler;
import net.vheerden.archi.mcp.registry.CommandRegistry;
import net.vheerden.archi.mcp.response.ResponseFormatter;
import net.vheerden.archi.mcp.session.SessionManager;

/**
 * {@code propertyKeys} on every read that returns element or relationship properties: only the named keys
 * come back, a named key set to an empty value comes back as {@code ""}, and an unnamed key does not.
 */
public class PropertyKeysReadTest {

    private static final List<String> KEYS = List.of("a", "b");
    private static final List<Map<String, Object>> WANTED =
            List.of(Map.of("key", "a", "value", "1"), Map.of("key", "b", "value", ""));

    private IArchimateModel model;
    private ArchiModelAccessorImpl accessor;
    private CommandRegistry registry;

    @Before
    public void setUp() {
        IArchimateFactory factory = IArchimateFactory.eINSTANCE;
        model = factory.createArchimateModel();
        model.setName("Property keys");
        model.setDefaults();
        IBusinessActor actor = factory.createBusinessActor();
        actor.setId("actor-1");
        actor.setName("Keyed Actor");
        IBusinessActor peer = factory.createBusinessActor();
        peer.setId("actor-2");
        peer.setName("Peer");
        model.getFolder(FolderType.BUSINESS).getElements().add(actor);
        model.getFolder(FolderType.BUSINESS).getElements().add(peer);
        IArchimateRelationship rel = factory.createAssociationRelationship();
        rel.setId("rel-1");
        rel.setSource(actor);
        rel.setTarget(peer);
        model.getFolder(FolderType.RELATIONS).getElements().add(rel);
        keyed(actor);
        keyed(rel);
        IArchimateDiagramModel view = factory.createArchimateDiagramModel();
        view.setId("view-1");
        view.setName("Keys");
        model.getFolder(FolderType.DIAGRAMS).getElements().add(view);
        IDiagramModelArchimateObject a = factory.createDiagramModelArchimateObject();
        a.setArchimateElement(actor);
        a.setBounds(10, 10, 120, 55);
        IDiagramModelArchimateObject b = factory.createDiagramModelArchimateObject();
        b.setArchimateElement(peer);
        b.setBounds(300, 10, 120, 55);
        view.getChildren().add(a);
        view.getChildren().add(b);
        IDiagramModelArchimateConnection c = factory.createDiagramModelArchimateConnection();
        c.setArchimateRelationship(rel);
        c.connect(a, b);

        AutoRouteArmFixture.StubEditorModelManager manager = new AutoRouteArmFixture.StubEditorModelManager();
        manager.setModels(List.of(model));
        MutationDispatcher dispatcher = new MutationDispatcher(() -> model);
        dispatcher.setApprovalModeProvider(() -> false);
        accessor = new ArchiModelAccessorImpl(manager, dispatcher);
        registry = new CommandRegistry();
        HandlerRegistrar.registerAll(accessor, new ResponseFormatter(), registry,
                new SessionManager(SearchHandler.VALID_TYPES, SearchHandler.VALID_LAYERS));
    }

    @After
    public void tearDown() {
        accessor.dispose();
    }

    private static void keyed(IProperties concept) {
        for (String[] kv : new String[][] {{"a", "1"}, {"b", ""}, {"c", "3"}}) {
            IProperty p = IArchimateFactory.eINSTANCE.createProperty();
            p.setKey(kv[0]);
            p.setValue(kv[1]);
            concept.getProperties().add(p);
        }
    }

    private Map<String, Object> call(String tool, Map<String, Object> args) throws Exception {
        McpSchema.CallToolResult result = registry.getToolSpecifications().stream()
                .filter(s -> s.tool().name().equals(tool)).findFirst().orElseThrow()
                .callHandler().apply(null, new McpSchema.CallToolRequest(tool, args));
        return new ObjectMapper().readValue(((McpSchema.TextContent) result.content().get(0)).text(),
                new TypeReference<Map<String, Object>>() {});
    }

    /** Every property list in the reply, wherever it sits. */
    @SuppressWarnings("unchecked")
    private static void collect(Object node, List<Object> lists) {
        if (node instanceof List<?> list) {
            list.forEach(item -> collect(item, lists));
        } else if (node instanceof Map<?, ?> map) {
            if (map.get("properties") instanceof List<?> props) {
                lists.add(props);
            }
            ((Map<String, Object>) map).values().forEach(v -> collect(v, lists));
        }
    }

    private void assertOnlyAskedKeys(String tool, Map<String, Object> args, int expectedLists) throws Exception {
        Map<String, Object> reply = call(tool, args);
        assertFalse(tool + " answered an error: " + reply, reply.containsKey("error"));
        List<Object> lists = new ArrayList<>();
        collect(reply.get("result"), lists);
        assertEquals(tool + ": property lists in " + reply, expectedLists, lists.size());
        for (Object list : lists) {
            assertEquals(tool + ": " + reply, WANTED, list);
        }
    }

    @Test
    public void getElement_shouldReturnOnlyTheAskedKeys() throws Exception {
        assertOnlyAskedKeys("get-element", Map.of("id", "actor-1", "propertyKeys", KEYS), 1);
    }

    @Test
    public void searchElements_shouldReturnOnlyTheAskedKeys() throws Exception {
        assertOnlyAskedKeys("search-elements", Map.of("query", "Keyed", "propertyKeys", KEYS), 1);
    }

    @Test
    public void searchRelationships_shouldReturnOnlyTheAskedKeys() throws Exception {
        assertOnlyAskedKeys("search-relationships", Map.of("query", "", "fields", "full", "propertyKeys", KEYS), 1);
    }

    @Test
    public void getRelationships_shouldReturnOnlyTheAskedKeys() throws Exception {
        assertOnlyAskedKeys("get-relationships", Map.of("elementId", "actor-2", "depth", 2, "propertyKeys", KEYS), 1);
    }

    @Test
    public void getViewContents_shouldReturnOnlyTheAskedKeys() throws Exception {
        assertOnlyAskedKeys("get-view-contents", Map.of("viewId", "view-1", "fields", "full", "propertyKeys", KEYS), 2);
    }

    @Test
    public void withoutPropertyKeys_everyPropertyIsReturned() throws Exception {
        Map<String, Object> reply = call("get-element", Map.of("id", "actor-1"));
        @SuppressWarnings("unchecked")
        Map<String, Object> result = (Map<String, Object>) reply.get("result");
        assertEquals(3, ((List<?>) result.get("properties")).size());
    }

    @Test
    public void aKeyTheConceptLacks_isAbsent() throws Exception {
        Map<String, Object> reply = call("get-element", Map.of("id", "actor-1", "propertyKeys", List.of("zzz")));
        @SuppressWarnings("unchecked")
        Map<String, Object> result = (Map<String, Object>) reply.get("result");
        assertFalse(result.containsKey("properties"));
    }

    @Test
    public void anEmptyKeyList_isRefused() throws Exception {
        Map<String, Object> reply = call("get-element", Map.of("id", "actor-1", "propertyKeys", List.of()));
        assertTrue("refused: " + reply, reply.containsKey("error"));
    }
}
