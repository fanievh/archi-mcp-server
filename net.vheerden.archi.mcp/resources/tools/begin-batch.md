# begin-batch

The full reference for `begin-batch`: its description and every parameter text, in the longer form the tool list carried before it was shortened. The tool's own description keeps its purpose, its required parameters and its warnings; read this for the detail behind them.

## Description

[Mutation] Start batch mode for mutations. Subsequent mutation operations will be queued instead of applied immediately. Use end-batch to commit all changes or rollback to discard. modelId is required: the batch is bound to that model (get-batch-status reports it as boundModelId and boundModelName), and the commit applies to it whichever model is active in Archi. Inside the batch a call that omits modelId acts on the batch's model, and a change that names a different model is refused with BATCH_MODEL_MISMATCH (a read may name any open model). If the bound model is closed, every further mutation and the commit are refused with BOUND_MODEL_CLOSED — nothing is applied and the queue is kept. While a batch is open every mutation response is reshaped: the tool's normal result moves to result.preview, and a result.batch sibling carries sequenceNumber (its success and description fields are constants and carry no information). Harvest created IDs from result.preview — end-batch reports only operationCount, descriptions, duration and rolledBack, never entity IDs, so preview is the only place a created ID is ever offered. The human's approval gate takes precedence over batching: while it is on a mutation is not queued at all and comes back with a result.proposal sibling instead of result.batch — get-batch-status reports both states. Two exceptions to the preview shape: bulk-mutate has no preview and keeps its normal result fields, and get-or-create-element and search-and-create put the element at result.element instead — see their own descriptions. bulk-mutate may be called while a batch is open: the nested call is queued into this batch like any other operation, so what it reports is a preview and whether its operations run is decided at end-batch. An id harvested from result.preview resolves inside it on every tool that places something on a view — as the viewId placed on, as the parentViewObjectId nested into, and as the element being placed — and as the target of update-view-object and update-view-connection, and as any of add-connection-to-view's relationship, view and endpoint ids — whether or not that operation also carries a back-reference of its own. Tools that update, delete or re-file a concept rather than place it — update-element, update-relationship, remove-from-view, delete-element, delete-relationship, delete-view, delete-folder, move-to-folder and create-relationship's endpoints — report such an id as not found; queue those operations here instead, or end-batch first and then use bulk-mutate on its own. A queued merge-elements closes the batch to every operation but another merge-elements until end-batch, so queue merges last. Related: end-batch (commit/rollback), get-batch-status (check queue).

## Parameters

### `modelId`

Required. The id of the open model this batch is bound to (get-models lists them). Every operation queued into the batch acts on it, and the commit applies to it.

### `description`

Optional description for this batch operation

### `intent`

Optional plain-language intent for this batch (the WHY). Recorded on the batch; distinct from 'description'. Never required, never affects behaviour. (The agent's-note card line is rendered for 'bulk-mutate' intent.)
