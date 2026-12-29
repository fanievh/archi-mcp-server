#!/usr/bin/env bash
#
# Refresh the local GitNexus code index and check that it is usable.
#
# WHY THIS EXISTS
#   `gitnexus analyze` can end successfully over an index that is missing most of its content: the
#   graph write lost relationships, an incremental run was cut short, or a source file was left out.
#   Every query then answers from what is there, which looks like code without callers. This script
#   passes only when
#     1. analyze itself exits 0,
#     2. the index metadata marks nothing as incomplete, and
#     3. one class and one method of the largest source file can be looked up. That file is the first
#        one a size limit drops.
#   Otherwise it exits 1 and says which check failed. --index-only is always passed, so a run never
#   rewrites AGENTS.md, CLAUDE.md or the installed skills.
#
# Usage:
#   tools/gitnexus-analyze.sh            # analyze --index-only, then check
#   tools/gitnexus-analyze.sh --force    # arguments are added: analyze --index-only --force
#
# Env vars:
#   GITNEXUS_REPO   the checkout to index (default: the one this script is in)

set -uo pipefail

REPO="${GITNEXUS_REPO:-$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)}"
RUNNER="$REPO/.gitnexus/run.cjs"
META="$REPO/.gitnexus/meta.json"
LARGEST="net.vheerden.archi.mcp/src/net/vheerden/archi/mcp/model/ArchiModelAccessorImpl.java"

fail() {
    echo "FAIL: $*" >&2
    exit 1
}

cd "$REPO" || fail "no such checkout: $REPO"
command -v node >/dev/null 2>&1 || fail "node is not on PATH"
[ -f "$RUNNER" ] || fail "$RUNNER does not exist; run 'npx gitnexus analyze' once to create it"

node "$RUNNER" analyze --index-only "$@"
rc=$?
[ "$rc" -eq 0 ] || fail "analyze exited $rc"

[ -f "$META" ] || fail "analyze wrote no index metadata at $META"
# The same flags GitNexus reads to decide that an index cannot be called complete.
incomplete="$(node -e '
    const meta = JSON.parse(require("fs").readFileSync(process.argv[1], "utf8"));
    const reasons = ["incrementalInProgress", "graphWriteCollapsed", "embeddingCheckpoint"].filter(k => meta[k]);
    if (meta.scopeExtractionReceipt !== 1) reasons.push("scopeExtractionReceipt missing");
    const failures = meta.scopeExtractionFailures;
    if (failures !== undefined && failures?.total !== 0) reasons.push("scopeExtractionFailures");
    console.log(reasons.join(", "));
' "$META")" || fail "the index metadata at $META cannot be read"
[ -z "$incomplete" ] || fail "the index metadata marks the index incomplete: $incomplete"

# An ambiguous name also exits 0, so the answer itself has to say it was found.
resolves() {
    node "$RUNNER" context "$2" --file "$LARGEST" --repo . 2>/dev/null | grep '"status": "found"' >/dev/null \
        || fail "the index does not resolve the $1 $2 in $LARGEST"
}
resolves class ArchiModelAccessorImpl
resolves method resizeElementsToFit

echo "OK: analyze succeeded, the index is marked complete and the known symbols resolve"
