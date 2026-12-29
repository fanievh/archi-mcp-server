# undo

The full reference for `undo`: its description and every parameter text, in the longer form the tool list carried before it was shortened. The tool's own description keeps its purpose, its required parameters and its warnings; read this for the detail behind them.

## Description

[Mutation] Undo the most recent mutation operation(s). Rolls back changes made by apply-positions, bulk-mutate, auto-route-connections, create-element, etc. Use `steps` to undo multiple operations in one call (e.g., undo layout + routing together with steps=2). Standard sequential undo — most recent operation first. SPECULATIVE EXECUTION: Use undo as a deliberate experimentation strategy — apply layout or routing, run assess-layout to evaluate the result, then undo if unsatisfied. This is the recommended way to 'preview' the effect of any mutation. Undo stops at, and does not cross, a change made by hand in Archi. If an operation fails while it is undone, the rest of it is still reversed, it leaves the undo history, and the call fails with MUTATION_FAILED naming what was undone before it and saying part of it may still be in the model. Refused with MODEL_SHARED while another session is working on the same model, because Archi keeps one undo history per model, not per session.

## Parameters

### `steps`

Number of operations to undo (default: 1). Each step undoes one top-level CommandStack entry — a bulk-mutate with 10 sub-operations is still ONE undo step. A count larger than the history undoes what there is, and stops at a change made by hand.

### `modelId`

The id of the open model this call acts on (get-models lists them). Optional while one model is open. With two or more open, a change that names none is refused, while a read follows the model active in Archi. Inside a batch it defaults to the batch's model; a change naming a different model is refused, while a read may name any open model.
