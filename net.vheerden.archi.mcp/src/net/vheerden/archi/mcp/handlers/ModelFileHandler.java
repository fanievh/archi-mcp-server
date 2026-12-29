package net.vheerden.archi.mcp.handlers;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.server.McpSyncServerExchange;
import io.modelcontextprotocol.spec.McpSchema;

import net.vheerden.archi.mcp.model.ArchiModelAccessor;
import net.vheerden.archi.mcp.model.ModelAccessException;
import net.vheerden.archi.mcp.model.ModelFiles;
import net.vheerden.archi.mcp.model.MutationDispatcher;
import net.vheerden.archi.mcp.model.MutationResult;
import net.vheerden.archi.mcp.model.NoModelLoadedException;
import net.vheerden.archi.mcp.model.exceptions.MutationException;
import net.vheerden.archi.mcp.registry.CallWarnings;
import net.vheerden.archi.mcp.registry.CommandRegistry;
import net.vheerden.archi.mcp.response.ResponseFormatter;
import net.vheerden.archi.mcp.response.dto.SavedModelDto;
import net.vheerden.archi.mcp.session.SessionManager;

/**
 * Handler for the two tools that act on a model as a whole and on its file: {@code create-model} and
 * {@code save-model}. Neither is undoable, and neither may join a batch.
 *
 * <p><strong>Architecture boundary:</strong> no EMF, GEF, SWT or ArchimateTool types here; the work is done by
 * {@link ModelFiles}, reached through the {@link MutationDispatcher}.</p>
 */
public class ModelFileHandler {

    private static final Logger logger = LoggerFactory.getLogger(ModelFileHandler.class);

    private final ArchiModelAccessor accessor;
    private final ResponseFormatter formatter;
    private final CommandRegistry registry;
    private final SessionManager sessionManager;

    public ModelFileHandler(ArchiModelAccessor accessor, ResponseFormatter formatter, CommandRegistry registry,
            SessionManager sessionManager) {
        this.accessor = Objects.requireNonNull(accessor, "accessor must not be null");
        this.formatter = Objects.requireNonNull(formatter, "formatter must not be null");
        this.registry = Objects.requireNonNull(registry, "registry must not be null");
        this.sessionManager = sessionManager;
    }

    public void registerTools() {
        registry.registerTool(buildCreateModelSpec());
        registry.registerTool(buildSaveModelSpec());
    }

    // ---- create-model ----

    private McpServerFeatures.SyncToolSpecification buildCreateModelSpec() {
        Map<String, Object> name = new LinkedHashMap<>();
        name.put("type", "string");
        name.put("description", "The new model's name; not blank.");
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("name", name);
        return spec("create-model", "[Mutation] Create a new, empty model and open it in Archi, with Archi's default "
                + "folders and one empty view. Use it when the user wants a new model; to change one that is open, "
                + "use the other tools. Returns the new model's id, which you pass as modelId from then on. The "
                + "model has no file until save-model or the user saves it, and Archi can close it without asking "
                + "while it is unchanged. undo does not remove it. Refused inside a batch. When approval is "
                + "needed the reply has no id: once the user approves, get-models lists the model with its id.",
                properties, List.of("name"), this::handleCreateModel);
    }

    McpSchema.CallToolResult handleCreateModel(McpSyncServerExchange exchange, McpSchema.CallToolRequest request) {
        logger.info("Handling create-model request");
        try {
            ModelFiles files = requireModelFiles();
            String sessionId = HandlerUtils.extractSessionId(sessionManager, exchange);
            String name = HandlerUtils.requireStringParam(request.arguments(), "name");
            MutationResult<Object> result = files.create(sessionId, name);
            // No model version in either reply: the call acted on no model that was open before it.
            if (result.isProposal()) {
                List<String> disclosures = new ArrayList<>();
                if (!accessor.getModels(sessionId).isEmpty()) {
                    disclosures.add(CallWarnings.record("Another model is open, so once this one is created a change "
                            + "that names no modelId is refused: pass modelId on every change from then on"));
                }
                disclosures.add("After the approval, get-models lists the new model with its id");
                return HandlerUtils.formatProposalResponse(result.entity(), result.proposalContext(), null, formatter,
                        disclosures);
            }
            List<String> nextSteps = new ArrayList<>();
            int open = accessor.getModels(sessionId).size();
            if (open > 1) {
                nextSteps.add(CallWarnings.record(open + " models are open now, so a change that names no modelId is "
                        + "refused: pass the new model's id as modelId on every change to it"));
            }
            nextSteps.add(CallWarnings.record("The model has no file yet: nothing in it is on disk until it is saved"));
            nextSteps.add("Use create-element and create-view to fill the model, then save-model to save it");
            return HandlerUtils.buildResult(formatter.toJsonString(
                    formatter.formatSuccess(result.entity(), nextSteps, null, 1, 1, false)), false);
        } catch (ModelAccessException e) {
            return HandlerUtils.buildModelAccessError(formatter, e);
        } catch (MutationException e) {
            return HandlerUtils.buildMutationError(formatter, e);
        } catch (Exception e) {
            logger.error("Unexpected error handling create-model", e);
            return HandlerUtils.buildInternalError(formatter, "An unexpected error occurred while creating the model");
        }
    }

    // ---- save-model ----

    private McpServerFeatures.SyncToolSpecification buildSaveModelSpec() {
        Map<String, Object> file = new LinkedHashMap<>();
        file.put("type", "string");
        file.put("description", "Only for a model without a file: the new file's name, ending in .archimate, relative "
                + "to the models folder set in Archi's preferences. A subfolder must already exist. Otherwise "
                + "omit it.");
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("file", file);
        return spec("save-model", "[Mutation] Save a model to its file on disk. The save writes every unsaved change "
                + "in the model, the user's own included, and CANNOT be undone: undo changes the open model, never "
                + "the file. Save only when the user asked for it. By default every save waits for the user's "
                + "approval in Archi, even with approval mode off. A model that has a file is saved to that file; "
                + "there is no \"save as\". A model without one needs file, and is never saved over an existing "
                + "file. Refused, with nothing written, inside a batch, when Archi's integrity check finds problems "
                + "(they are named), and when the file is not allowed. Returns the file, its size and whether "
                + "unsaved changes remain, all read after the write; keptCopy is the server's copy of the version "
                + "it replaced, when one was made. In a Git folder a save can delete unused image files beside the "
                + "model; keptImages holds their copies. After an approval, get-models shows the file and unsaved state.",
                properties, List.of(), this::handleSaveModel);
    }

    McpSchema.CallToolResult handleSaveModel(McpSyncServerExchange exchange, McpSchema.CallToolRequest request) {
        logger.info("Handling save-model request");
        try {
            HandlerUtils.requireModelLoaded(accessor);
            ModelFiles files = requireModelFiles();
            String sessionId = HandlerUtils.extractSessionId(sessionManager, exchange);
            Map<String, Object> args = request.arguments();
            // A blank name is passed on rather than read as absent, so that it is refused and not ignored.
            String file = args == null || args.get("file") == null ? null
                    : HandlerUtils.requireStringParamAllowEmpty(args, "file");
            MutationResult<Object> result = files.save(sessionId, file);
            return HandlerUtils.formatMutationResponse(result.entity(), result, nextStepsAfterSave(result.entity()),
                    List.of("After the approval, get-models shows the model's file and whether it holds unsaved "
                            + "changes"), accessor, formatter);
        } catch (NoModelLoadedException e) {
            return HandlerUtils.buildModelNotLoadedError(formatter, e);
        } catch (ModelAccessException e) {
            return HandlerUtils.buildModelAccessError(formatter, e);
        } catch (MutationException e) {
            return HandlerUtils.buildMutationError(formatter, e);
        } catch (Exception e) {
            logger.error("Unexpected error handling save-model", e);
            return HandlerUtils.buildInternalError(formatter, "An unexpected error occurred while saving the model");
        }
    }

    private static List<String> nextStepsAfterSave(Object entity) {
        List<String> nextSteps = new ArrayList<>();
        if (entity instanceof SavedModelDto saved) {
            if (saved.keptCopy() != null) {
                nextSteps.add("Tell the user that the version this save replaced is kept at keptCopy");
            }
            if (saved.keptImages() != null) {
                nextSteps.add("Tell the user that the image files this save deleted are kept in keptImages");
            }
        }
        nextSteps.add("Use get-models to see every open model's file and unsaved state");
        return nextSteps;
    }

    // ---- Helpers ----

    private static McpServerFeatures.SyncToolSpecification spec(String name, String description,
            Map<String, Object> properties, List<String> required,
            java.util.function.BiFunction<McpSyncServerExchange, McpSchema.CallToolRequest,
                    McpSchema.CallToolResult> handler) {
        return McpServerFeatures.SyncToolSpecification.builder()
                .tool(McpSchema.Tool.builder().name(name).description(description)
                        .inputSchema(new McpSchema.JsonSchema("object", properties, required, null, null, null))
                        .build())
                .callHandler(handler)
                .build();
    }

    private ModelFiles requireModelFiles() {
        MutationDispatcher dispatcher = accessor.getMutationDispatcher();
        ModelFiles files = dispatcher == null ? null : dispatcher.modelFiles();
        if (files == null) {
            throw new MutationException("Creating and saving models is not supported by this accessor");
        }
        return files;
    }
}
