package net.vheerden.archi.mcp.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import org.junit.Assume;
import org.junit.Test;

import com.archimatetool.model.IBounds;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IDiagramModelConnection;
import com.archimatetool.model.IDiagramModelObject;
import com.archimatetool.model.IIdentifier;

import net.vheerden.archi.mcp.response.dto.HubElementEntryDto;

/**
 * Two views with the same geometry and the same order of objects and connections get the same routes and
 * the same spacing, whatever ids their objects carry and whichever JVM works them out. Archi gives every
 * object a random id, so a tie broken by id, or by the order of a hash table, is broken by chance.
 */
public class SameViewSameRoutesTest {

    /** Captured views on which the chosen routes moved with the ids. */
    private static final List<String> VIEWS = List.of(
            "testdata/meridian-b-typed-fixture.json",
            "testdata/meridian-d-typed-fixture.json",
            "testdata/meridian-i-typed-fixture.json",
            "testdata/meridian-k-typed-fixture.json");

    private static final int BUILDS = 20;

    @Test
    public void shouldGiveTheSameRoutes_whateverTheIds() throws Exception {
        for (String fixture : VIEWS) {
            Set<String> routes = new LinkedHashSet<>();
            for (int build = 0; build < BUILDS; build++) {
                CapturedViewHarness.Ctx view = withRandomIds(fixture, build);
                CapturedViewHarness.route(view);
                routes.add(geometry(view));
            }
            assertEquals("different routes over " + BUILDS + " builds of " + fixture, 1, routes.size());
        }
    }

    @Test
    public void shouldGiveTheSameSpacing_whateverTheIds() throws Exception {
        for (String fixture : List.of("testdata/meridian-d-typed-fixture.json",
                "testdata/meridian-j-typed-fixture.json")) {
            Set<String> results = new LinkedHashSet<>();
            for (int build = 0; build < 6; build++) {
                CapturedViewHarness.Ctx view = withRandomIds(fixture, build);
                var reply = CapturedViewHarness.spacing(view, "both");
                results.add(reply.elementTerminationReason() + reply.elementAppliedDeltas()
                        + reply.groupTerminationReason() + reply.groupAppliedDeltas() + geometry(view));
            }
            assertEquals("different spacing results over builds of " + fixture, 1, results.size());
        }
    }

    @Test
    public void shouldNameTheSameHubFirst_whateverTheIds() {
        // Two boxes with the same number of connections: the spacing tools enlarge the first of them.
        for (int build = 0; build < BUILDS; build++) {
            AccessorViewFixture fx = new AccessorViewFixture();
            IDiagramModelArchimateObject first = fx.box("First", 0, 0, 120, 55, null);
            IDiagramModelArchimateObject second = fx.box("Second", 600, 0, 120, 55, null);
            for (int i = 0; i < 3; i++) {
                IDiagramModelArchimateObject leaf = fx.box("Leaf" + i, 300, i * 100, 120, 55, null);
                fx.connect(first, leaf);
                fx.connect(second, leaf);
            }
            Random random = new Random(build);
            for (IDiagramModelObject object : List.of(first, second)) {
                object.setId(id(random));
            }
            List<HubElementEntryDto> hubs = fx.accessor.detectHubElements(fx.viewId()).elements();
            fx.dispose();
            assertEquals(first.getId(), hubs.get(0).viewObjectId());
            assertEquals(second.getId(), hubs.get(1).viewObjectId());
        }
    }

    /**
     * An enum's hash code is made up per JVM, so a hash table keyed by one has an order of its own in each.
     * A JVM starts its hash codes from the same seed, so each of these is told to make them another way.
     */
    @Test
    public void shouldGiveTheSameRoutes_inAnotherJvm() throws Exception {
        String classPath = System.getProperty("java.class.path");
        Assume.assumeTrue("the class path of a plug-in test run cannot start a second JVM",
                classPath.contains("com.archimatetool.model"));
        Set<String> routes = new LinkedHashSet<>();
        for (int jvm = 0; jvm < 3; jvm++) {
            File out = File.createTempFile("routes", ".txt");
            try {
                Process process = new ProcessBuilder(
                        System.getProperty("java.home") + File.separator + "bin" + File.separator + "java",
                        "-XX:+UnlockExperimentalVMOptions", "-XX:hashCode=" + List.of(5, 0, 3).get(jvm),
                        "-cp", classPath, SameViewSameRoutesTest.class.getName(), out.getPath())
                        .redirectErrorStream(true)
                        .redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
                boolean ended = process.waitFor(100, TimeUnit.SECONDS);
                if (!ended) {
                    process.destroyForcibly();
                }
                assertEquals("the second JVM ended", true, ended);
                assertEquals("the second JVM routed the views", 0, process.exitValue());
                String written = Files.readString(out.toPath(), StandardCharsets.UTF_8);
                assertFalse("the second JVM wrote its routes", written.isEmpty());
                routes.add(written);
            } finally {
                Files.deleteIfExists(out.toPath());
            }
        }
        assertEquals("different routes in different JVMs", 1, routes.size());
    }

    /** Routes the captured views with fixed ids and writes their routes to the file named. */
    public static void main(String[] args) throws IOException {
        StringBuilder all = new StringBuilder();
        for (String fixture : VIEWS) {
            CapturedViewHarness.Ctx view = CapturedViewHarness.fromFixture(fixture);
            CapturedViewHarness.route(view);
            all.append(geometry(view)).append('\n');
        }
        Files.writeString(new File(args[0]).toPath(), all, StandardCharsets.UTF_8);
        System.exit(0);
    }

    private static CapturedViewHarness.Ctx withRandomIds(String fixture, long seed) throws IOException {
        CapturedViewHarness.Ctx view = CapturedViewHarness.fromFixture(fixture);
        Random random = new Random(seed);
        List<IIdentifier> all = new ArrayList<>();
        view.model.eAllContents().forEachRemaining(o -> {
            if (o instanceof IIdentifier identified && o != view.view) {
                all.add(identified);
            }
        });
        all.forEach(identified -> identified.setId(id(random)));
        return view;
    }

    private static String id(Random random) {
        return String.format("id-%016x%016x", random.nextLong(), random.nextLong());
    }

    /** Every box and every route in the order the view holds them, without any id. */
    private static String geometry(CapturedViewHarness.Ctx view) {
        StringBuilder text = new StringBuilder();
        view.view.eAllContents().forEachRemaining(o -> {
            if (o instanceof IDiagramModelObject object) {
                IBounds b = object.getBounds();
                text.append("\n[").append(b.getX()).append(',').append(b.getY()).append(' ')
                        .append(b.getWidth()).append('x').append(b.getHeight()).append(']');
            } else if (o instanceof IDiagramModelConnection connection) {
                text.append("\n(").append(connection.getTextPosition()).append(')');
                connection.getBendpoints().forEach(p -> text.append(' ').append(p.getStartX()).append(',')
                        .append(p.getStartY()).append('/').append(p.getEndX()).append(',').append(p.getEndY()));
            }
        });
        return text.toString();
    }
}
