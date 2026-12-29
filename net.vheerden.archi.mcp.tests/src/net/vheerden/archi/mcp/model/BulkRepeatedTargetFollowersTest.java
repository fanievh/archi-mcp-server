package net.vheerden.archi.mcp.model;

import static org.junit.Assert.assertEquals;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.archimatetool.model.IDiagramModelArchimateObject;

import net.vheerden.archi.mcp.response.dto.BulkMutationResult;
import net.vheerden.archi.mcp.response.dto.BulkOperation;

/**
 * One {@code bulk-mutate} call that moves the same object more than once: what is anchored to it ends
 * where the last position puts it. No operation of the call has run while the next is prepared, so each
 * has to compare the follower with where the operation before left it, not with the model.
 */
public class BulkRepeatedTargetFollowersTest {

    private static final String SESSION = AccessorViewFixture.SESSION;

    private AccessorViewFixture fixture;
    private IDiagramModelArchimateObject target;
    private IDiagramModelArchimateObject follower;
    private Map<String, String> before;

    @Before
    public void setUp() {
        fixture = new AccessorViewFixture();
        target = fixture.box("Target", 100, 100, 120, 55, null);
        follower = fixture.box("Follower", 100, 165, 120, 55, null);
        follower.getFeatures().putString(AnchorResolver.ANCHOR_TARGET_FEATURE, target.getId());
        follower.getFeatures().putString(AnchorResolver.ANCHOR_EDGE_FEATURE, "below");
        follower.getFeatures().putString(AnchorResolver.ANCHOR_DY_FEATURE, "10");
        before = fixture.boxes();
    }

    @After
    public void tearDown() {
        fixture.dispose();
    }

    @Test
    public void bulk_shouldReturnTheFollower_whenItsTargetGoesAwayAndBack() {
        bulk(false, moveTo(400, 300), moveTo(100, 100));

        assertEquals(before, fixture.boxes());
        fixture.stack.undo();
        assertEquals("undo", before, fixture.boxes());
    }

    @Test
    public void bulk_shouldLeaveTheFollowerAtTheLastPosition_whenALaterOperationMovesNothing() {
        bulk(false, moveTo(400, 300), moveTo(100, 100), op("x", 100, "y", 100, "opacity", 200), op("opacity", 100));

        assertEquals(before, fixture.boxes());
    }

    @Test
    public void bulk_shouldReturnTheFollower_whenTheLastOperationFails() {
        BulkMutationResult result = bulk(true, moveTo(400, 300), moveTo(100, 100), op("x", 700, "width", -5));

        assertEquals("the last operation must fail, or the test proves nothing", 1, result.failedOperations().size());
        assertEquals(before, fixture.boxes());
    }

    @Test
    public void bulk_shouldKeepTheFollowersNewPlace_whenALaterOperationResizesIt() {
        bulk(false, moveTo(400, 300), new BulkOperation("update-view-object",
                params("viewObjectId", follower.getId(), "width", 200)));

        assertEquals("400,365 200x55", fixture.boxes().get(follower.getId()));
    }

    private BulkMutationResult bulk(boolean continueOnError, BulkOperation... operations) {
        return fixture.accessor.executeBulk(SESSION, List.of(operations), "repeat", continueOnError);
    }

    private BulkOperation moveTo(int x, int y) {
        return op("x", x, "y", y);
    }

    private BulkOperation op(Object... fields) {
        Map<String, Object> params = params(fields);
        params.put("viewObjectId", target.getId());
        return new BulkOperation("update-view-object", params);
    }

    private static Map<String, Object> params(Object... fields) {
        Map<String, Object> params = new LinkedHashMap<>();
        for (int i = 0; i < fields.length; i += 2) {
            params.put((String) fields[i], fields[i + 1]);
        }
        return params;
    }
}
