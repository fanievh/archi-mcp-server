package net.vheerden.archi.mcp.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.junit.Test;

import net.vheerden.archi.mcp.RepoFiles;

/**
 * The rule a deferred response follows, and the one family it cannot reach.
 *
 * <h2>The rule</h2>
 *
 * <p>A tool measures the same things whichever arm it is on: the router computes the routes a
 * queued call will lay down, and the quality loop ranks the attempt a human has not yet approved.
 * So a deferred arm <em>keeps the measurement and rescopes the remedy</em>. It never asserts the
 * write landed, and it names only a recovery that exists on that arm — {@code undo} once applied,
 * {@code end-batch} while queued, and no tool at all while awaiting approval, where the agent
 * cannot approve or reject its own change.</p>
 *
 * <p>Rescoping is not withdrawing: a queued re-route still counted its crossings, so the counts are
 * owed. The exception is a claim about <em>coverage</em> rather than about state — where the
 * comparison never ran, the honest disclosure is an abstention.</p>
 *
 * <h2>The spacing family</h2>
 *
 * <p>The four spacing tools try their steps on the view, measure them and take them back before they
 * decide anything. They used to apply what they kept even in approval mode; now each stores a
 * proposal instead. Its card compares a real pair of measurements: the kept steps are run once more
 * together, assessed and undone. So on this arm the family reports the comparison, where on its
 * queued arm it abstains. That the model is untouched and the card is right is pinned in
 * {@code SpacingToolsApprovalTest}; here, that no spacing tool can land a write any other way.</p>
 */
public class DeferredArmDisclosureTest {

	private static final String IMPL_FILE =
			"net.vheerden.archi.mcp/src/net/vheerden/archi/mcp/model/ArchiModelAccessorImpl.java";

	private static final String MUTATION_MODEL_DOC = "docs/mutation-model.md";

	/**
	 * The spacing tools, and how many declarations each has: the three that iterate are delegating
	 * pairs. Counted, so a parse cannot read one half of a pair and answer for both.
	 */
	private static final Map<String, Integer> SPACING_METHODS = Map.of(
			"applyElementSpacingRecommendations", 2,
			"applyGroupSpacingRecommendations", 2,
			"applySpacingRecommendations", 2,
			"adjustViewSpacing", 1);

	/**
	 * A method known to gate on approval, so the probe proves it can see one.
	 *
	 * <p>Without this, a parse that silently matched nothing — a renamed method, a changed
	 * signature shape — would read as a finding about the spacing family and be believed.</p>
	 */
	private static final String GATED_METHOD = "layoutWithinGroup";

	private static final String GATE = "isApprovalRequired";
	private static final String STORE = "storeAsProposal";

	@Test
	public void theProbeMustBeAbleToSeeAnApprovalGateBeforeItReportsTheAbsenceOfOne() {
		List<String> bodies = bodiesOf(GATED_METHOD);

		assertEquals("the parse must find " + GATED_METHOD + "'s single declaration, or it "
				+ "certifies nothing about any other method", 1, bodies.size());
		String body = String.join("\n", bodies);
		assertTrue("a parse this shallow proves nothing: " + body.length() + " chars",
				body.length() > 500);
		assertTrue(GATED_METHOD + " stores a proposal behind the approval gate; a probe that "
				+ "cannot see it there cannot be trusted to report its absence elsewhere",
				body.contains(GATE) && body.contains(STORE));
	}

	/**
	 * Every write a spacing tool makes goes through the one helper that asks the approval gate, and
	 * every tool that uses it stores a proposal. A tool that dispatched for itself would apply its
	 * change while the human is still deciding.
	 */
	@Test
	public void everySpacingToolLandsItsWriteThroughTheApprovalGate() {
		String gate = stripComments(String.join("\n", bodiesOf("landSpacing")));
		assertTrue("landSpacing must ask the approval gate before it dispatches: " + gate,
				gate.contains(GATE) && gate.indexOf(GATE) < gate.indexOf("dispatchOrQueue"));
		assertTrue("proposeSpacing must store the proposal",
				String.join("\n", bodiesOf("proposeSpacing")).contains(STORE));

		for (Map.Entry<String, Integer> entry : SPACING_METHODS.entrySet()) {
			String method = entry.getKey();
			List<String> bodies = bodiesOf(method);
			assertEquals("the parse must find every overload of " + method,
					(int) entry.getValue(), bodies.size());
			String code = stripComments(String.join("\n", bodies));
			assertTrue("the parse found no real body for " + method, code.length() > 500);
			assertTrue(method + " must land its write through landSpacing", code.contains("landSpacing("));
			assertTrue(method + " must store a proposal when the write waits for approval",
					code.contains("proposeSpacing("));
			assertFalse(method + " must not dispatch around the gate",
					code.contains("dispatchOrQueue(") || code.contains("dispatchImmediate("));
		}
	}

	/** Comments are prose, not code: a javadoc naming a constructor must not trip the census. */
	private static String stripComments(String java) {
		return java.replaceAll("(?s)/\\*.*?\\*/", " ").replaceAll("(?m)//.*$", " ");
	}

	/**
	 * The contract, written where the next author will meet it.
	 *
	 * <p>A rule that lives only in the shape of six call sites is re-learned by the seventh tool
	 * thirty days later, which is how the batched arm of {@code auto-route-connections} came to
	 * reuse four applied-arm sentences verbatim. The paragraph is guarded rather than merely
	 * written, because prose that nothing reads is prose that quietly goes.</p>
	 */
	@Test
	public void theDeferredArmRuleMustBePublishedInTheMutationModelDoc() {
		String doc = read(MUTATION_MODEL_DOC).toLowerCase(Locale.ROOT);

		assertTrue(MUTATION_MODEL_DOC + " must state that a deferred arm keeps what it measured",
				doc.contains("keeps the measurement"));
		assertTrue(MUTATION_MODEL_DOC + " must state that it rescopes the remedy rather than "
				+ "deleting the fact", doc.contains("rescopes the remedy"));
		assertTrue(MUTATION_MODEL_DOC + " must forbid asserting applied state on a deferred arm",
				doc.contains("never asserts applied state"));
		assertTrue(MUTATION_MODEL_DOC + " must require the remedy to name a recovery that exists "
				+ "on the arm", doc.contains("a recovery that exists"));
	}

	/**
	 * The limit on "keeps the measurement", published where the next author will meet it.
	 *
	 * <p>The rule above is read as license to re-tense every number, and for most tools it is: the
	 * command is frozen at prepare and will do exactly what the prepare-time report describes. Two
	 * shapes break that. A command that re-reads the model in {@code execute()} describes a
	 * different model than the one it will act on, and an identifier the approval rebuild re-mints
	 * is not merely uncertain but guaranteed wrong. Both must be omitted rather than restated, and
	 * the paragraph has to say so — the tool most likely to get it wrong is the next one, written
	 * by someone who read only the first clause.</p>
	 *
	 * <p>Guarded in both directions: the omission rule must be stated, and the reason a frozen
	 * command keeps its count must be stated beside it. A paragraph carrying only the first half
	 * reads as a licence to withdraw every deferred measurement.</p>
	 */
	@Test
	public void theDeferredArmRuleMustBoundWhatMayBeStatedAsMeasured() {
		String doc = read(MUTATION_MODEL_DOC).toLowerCase(Locale.ROOT);

		assertTrue(MUTATION_MODEL_DOC + " must limit a deferred arm to what the queued command "
				+ "will actually do", doc.contains("only what the command it queued will actually do"));
		assertTrue(MUTATION_MODEL_DOC + " must name the re-deriving command as one of the two "
				+ "shapes that lose the right to state a measurement",
				doc.contains("re-derives at execute"));
		assertTrue(MUTATION_MODEL_DOC + " must name the re-minted id as the other",
				doc.contains("re-mint"));
		assertTrue(MUTATION_MODEL_DOC + " must require omission rather than a future-tense "
				+ "restatement", doc.contains("omits it rather than restating it in the future tense"));
		assertTrue(MUTATION_MODEL_DOC + " must also say that a command frozen at prepare KEEPS "
				+ "its count — a rule stating only the omission reads as licence to withdraw "
				+ "every deferred measurement", doc.contains("frozen at prepare"));
	}

	@Test
	public void theDeferredArmRuleMustNameWhatRecoversEachArm() {
		String doc = read(MUTATION_MODEL_DOC);

		assertTrue("the applied arm's recovery must be named", doc.contains("undo"));
		assertTrue("the queued arm's recovery must be named", doc.contains("end-batch"));
		assertFalse("the awaiting-approval arm must not be given a tool that cannot recover it — "
				+ "no MCP call approves or rejects a proposal",
				doc.contains("approval arm with undo") || doc.contains("undo to recover a proposal"));
	}

	// ---- parsing --------------------------------------------------------------------------------

	/**
	 * Every overload of {@code methodName}, brace-matched, concatenated.
	 *
	 * <p>Overloads are unioned rather than picked: a four-argument convenience that delegates to a
	 * five-argument body is one tool as far as the approval gate is concerned, and reading only one
	 * of the pair would answer the question about half the code.</p>
	 */
	private static List<String> bodiesOf(String methodName) {
		List<String> lines = List.of(read(IMPL_FILE).split("\n", -1));
		List<String> bodies = new ArrayList<>();
		for (int i = 0; i < lines.size(); i++) {
			if (!isDeclarationOf(lines, i, methodName)) {
				continue;
			}
			StringBuilder body = new StringBuilder();
			int depth = 0;
			boolean opened = false;
			for (int j = i; j < lines.size(); j++) {
				String line = lines.get(j);
				body.append(line).append('\n');
				for (char c : line.toCharArray()) {
					if (c == '{') {
						depth++;
						opened = true;
					} else if (c == '}') {
						depth--;
					}
				}
				if (opened && depth <= 0) {
					break;
				}
			}
			bodies.add(body.toString());
		}
		return bodies;
	}

	/**
	 * True when line {@code i} opens a declaration of {@code methodName}.
	 *
	 * <p>The impl wraps its long return types, so the name sits on its own line under the type and
	 * a naive one-line regex over {@code MutationResult<…> name(} finds nothing at all. The
	 * discriminator is therefore the name followed by an open parenthesis, with the previous line
	 * carrying a modifier or a return type — never a call, which is preceded by {@code =},
	 * {@code return} or a dot on the same line.</p>
	 */
	private static boolean isDeclarationOf(List<String> lines, int i, String methodName) {
		String line = lines.get(i);
		int at = line.indexOf(methodName + "(");
		if (at < 0) {
			return false;
		}
		String beforeName = line.substring(0, at);
		if (beforeName.endsWith(".")) {
			return false;                       // a call on a receiver, not a declaration
		}
		if (beforeName.isBlank()) {
			// The wrapped shape: the long return type sits on the line above and the name alone
			// on this one. A delegating CALL wrapped the same way always has 'return ' or '= '
			// before it on its own line, so a blank prefix here is a declaration.
			String previous = i > 0 ? lines.get(i - 1) : "";
			return previous.contains("public ") || previous.contains("private ")
					|| previous.contains("protected ");
		}
		// The unwrapped shape: modifier, return type and name on one line.
		return !beforeName.contains("return ") && !beforeName.contains("=")
				&& (beforeName.contains("public ") || beforeName.contains("private ")
						|| beforeName.contains("protected "));
	}

	private static String read(String relativePath) {
		Path path = locate(relativePath);
		try {
			return new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
		} catch (IOException e) {
			throw new UncheckedIOException("Failed to read " + path, e);
		}
	}

	/** Walks up from the working directory until the repo-relative path resolves. */
	private static Path locate(String relativePath) {
		return RepoFiles.path(relativePath);
	}
}
