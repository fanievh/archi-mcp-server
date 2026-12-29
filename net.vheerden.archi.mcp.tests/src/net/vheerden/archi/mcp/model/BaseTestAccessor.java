package net.vheerden.archi.mcp.model;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import net.vheerden.archi.mcp.response.dto.AbsoluteBendpointDto;
import net.vheerden.archi.mcp.response.dto.MergeClusterRequest;
import net.vheerden.archi.mcp.response.dto.MergeElementsResultDto;
import net.vheerden.archi.mcp.response.dto.ChangeElementTypeResultDto;
import net.vheerden.archi.mcp.response.dto.ChangeRelationshipTypeResultDto;
import net.vheerden.archi.mcp.response.dto.ElementTypeChangeRequest;
import net.vheerden.archi.mcp.response.dto.AddImageResultDto;
import net.vheerden.archi.mcp.response.dto.AddToViewResultDto;
import net.vheerden.archi.mcp.response.dto.ArrangeGroupsResultDto;
import net.vheerden.archi.mcp.response.dto.ApplyViewLayoutResultDto;
import net.vheerden.archi.mcp.response.dto.AssessLayoutResultDto;
import net.vheerden.archi.mcp.response.dto.DetectHubElementsResultDto;
import net.vheerden.archi.mcp.response.dto.AutoConnectResultDto;
import net.vheerden.archi.mcp.response.dto.AdjustViewSpacingResultDto;
import net.vheerden.archi.mcp.response.dto.ApplyElementSpacingRecommendationsResultDto;
import net.vheerden.archi.mcp.response.dto.ApplyGroupSpacingRecommendationsResultDto;
import net.vheerden.archi.mcp.response.dto.ApplySpacingRecommendationsResultDto;
import net.vheerden.archi.mcp.response.dto.AutoLayoutAndRouteResultDto;
import net.vheerden.archi.mcp.response.dto.AutoRouteResultDto;
import net.vheerden.archi.mcp.response.dto.BendpointDto;
import net.vheerden.archi.mcp.response.dto.BulkMutationResult;
import net.vheerden.archi.mcp.response.dto.BulkOperation;
import net.vheerden.archi.mcp.response.dto.ClearViewResultDto;
import net.vheerden.archi.mcp.response.dto.ConceptUsageDto;
import net.vheerden.archi.mcp.response.dto.DeleteResultDto;
import net.vheerden.archi.mcp.response.dto.DiagramImageDto;
import net.vheerden.archi.mcp.response.dto.DuplicateCandidate;
import net.vheerden.archi.mcp.response.dto.ElementDto;
import net.vheerden.archi.mcp.response.dto.EmbeddedViewDto;
import net.vheerden.archi.mcp.response.dto.FolderDto;
import net.vheerden.archi.mcp.response.dto.FolderTreeDto;
import net.vheerden.archi.mcp.response.dto.LayoutFlatViewResultDto;
import net.vheerden.archi.mcp.response.dto.ResizeElementsResultDto;
import net.vheerden.archi.mcp.response.dto.LayoutWithinGroupResultDto;
import net.vheerden.archi.mcp.response.dto.MoveResultDto;
import net.vheerden.archi.mcp.response.dto.OptimizeGroupOrderResultDto;
import net.vheerden.archi.mcp.response.dto.ModelImageDto;
import net.vheerden.archi.mcp.response.dto.ModelInfoDto;
import net.vheerden.archi.mcp.response.dto.RelationshipDto;
import net.vheerden.archi.mcp.response.dto.RelationshipSemanticAttributes;
import net.vheerden.archi.mcp.response.dto.RelationshipTypeChangeRequest;
import net.vheerden.archi.mcp.response.dto.RemoveFromViewResultDto;
import net.vheerden.archi.mcp.response.dto.UndoRedoResultDto;
import net.vheerden.archi.mcp.response.dto.ViewConnectionDto;
import net.vheerden.archi.mcp.response.dto.ViewContentsDto;
import net.vheerden.archi.mcp.response.dto.ViewDto;
import net.vheerden.archi.mcp.response.dto.ViewGroupDto;
import net.vheerden.archi.mcp.response.dto.ViewNoteDto;
import net.vheerden.archi.mcp.response.dto.ViewConnectionSpec;
import net.vheerden.archi.mcp.response.dto.ViewObjectDto;
import net.vheerden.archi.mcp.response.dto.ViewPositionSpec;

/**
 * Base test accessor with default no-op implementations for all
 * {@link ArchiModelAccessor} methods. Test-specific stub accessors
 * extend this class and override only the methods they need.
 *
 * <p>Supports a {@code modelLoaded} flag that controls whether query
 * methods throw {@link NoModelLoadedException} (matching the pattern
 * established by existing test stubs).</p>
 *
 * <p>Created to prevent existing test
 * StubAccessor classes from breaking when new accessor methods are
 * added (e.g., folder navigation methods).</p>
 */
public class BaseTestAccessor implements ArchiModelAccessor {

    private final boolean modelLoaded;

    public BaseTestAccessor() {
        this(true);
    }

    public BaseTestAccessor(boolean modelLoaded) {
        this.modelLoaded = modelLoaded;
    }

    @Override
    public boolean isModelLoaded() {
        return modelLoaded;
    }

    @Override
    public ModelInfoDto getModelInfo() {
        if (!modelLoaded) throw new NoModelLoadedException();
        return null;
    }

    @Override
    public Optional<ElementDto> getElementById(String id) {
        if (!modelLoaded) throw new NoModelLoadedException();
        return Optional.empty();
    }

    @Override
    public Optional<ConceptUsageDto> findConceptUsage(String conceptId) {
        if (!modelLoaded) throw new NoModelLoadedException();
        return Optional.empty();
    }

    @Override
    public List<ElementDto> getElementsByIds(List<String> ids) {
        if (!modelLoaded) throw new NoModelLoadedException();
        return Collections.emptyList();
    }

    @Override
    public List<ElementDto> searchElements(String query, String typeFilter, String layerFilter,
                                           String specializationFilter) {
        if (!modelLoaded) throw new NoModelLoadedException();
        return Collections.emptyList();
    }

    @Override
    public List<RelationshipDto> searchRelationships(String query, String typeFilter,
                                                      String sourceLayerFilter, String targetLayerFilter,
                                                      String specializationFilter) {
        if (!modelLoaded) throw new NoModelLoadedException();
        return Collections.emptyList();
    }

    @Override
    public List<Map<String, Object>> listSpecializations(String conceptTypeFilter) {
        if (!modelLoaded) throw new NoModelLoadedException();
        return Collections.emptyList();
    }

    @Override
    public MutationResult<Map<String, Object>> createSpecialization(String sessionId,
            String name, String conceptType, String imagePath) {
        if (!modelLoaded) throw new NoModelLoadedException();
        Map<String, Object> dto = new java.util.LinkedHashMap<>();
        dto.put("name", name);
        dto.put("conceptType", conceptType);
        dto.put("created", true);
        if (imagePath != null) {
            dto.put("imagePath", imagePath);
        }
        return new MutationResult<>(dto, null);
    }

    @Override
    public MutationResult<Map<String, Object>> updateSpecialization(String sessionId,
            String name, String conceptType, String newName,
            String imagePath, boolean clearImagePath) {
        if (!modelLoaded) throw new NoModelLoadedException();
        // STUB LIMITATION: does NOT enforce the
        // production "at least one of newName/imagePath/clearImagePath" guard
        // that lives in ArchiModelAccessorImpl.prepareUpdateSpecialization.
        // Any handler test that relies on this stub MUST exercise the field
        // it cares about (newName / imagePath / clearImagePath) explicitly —
        // do NOT use this stub to verify the at-least-one-of rejection path
        // (that requires the real accessor or a guard-bearing fake).
        Map<String, Object> dto = new java.util.LinkedHashMap<>();
        dto.put("name", (newName != null && !newName.isBlank()) ? newName : name);
        dto.put("conceptType", conceptType);
        if (imagePath != null) {
            dto.put("imagePath", imagePath);
        }
        return new MutationResult<>(dto, null);
    }

    @Override
    public MutationResult<Map<String, Object>> deleteSpecialization(String sessionId,
            String name, String conceptType, boolean force) {
        if (!modelLoaded) throw new NoModelLoadedException();
        Map<String, Object> dto = new java.util.LinkedHashMap<>();
        dto.put("name", name);
        dto.put("conceptType", conceptType);
        dto.put("deleted", true);
        dto.put("clearedFromConcepts", 0);
        return new MutationResult<>(dto, null);
    }

    @Override
    public Map<String, Object> getSpecializationUsage(String name, String conceptType) {
        if (!modelLoaded) throw new NoModelLoadedException();
        Map<String, Object> dto = new java.util.LinkedHashMap<>();
        dto.put("name", name);
        dto.put("conceptType", conceptType);
        dto.put("totalUsageCount", 0);
        dto.put("elements", java.util.Collections.emptyList());
        dto.put("relationships", java.util.Collections.emptyList());
        return dto;
    }

    @Override
    public List<RelationshipDto> getRelationshipsForElement(String elementId) {
        if (!modelLoaded) throw new NoModelLoadedException();
        return Collections.emptyList();
    }

    @Override
    public List<ViewDto> getViews(String viewpointFilter) {
        if (!modelLoaded) throw new NoModelLoadedException();
        return Collections.emptyList();
    }

    @Override
    public Optional<ViewContentsDto> getViewContents(String viewId) {
        if (!modelLoaded) throw new NoModelLoadedException();
        return Optional.empty();
    }

    @Override
    public List<FolderDto> getRootFolders() {
        if (!modelLoaded) throw new NoModelLoadedException();
        return Collections.emptyList();
    }

    @Override
    public Optional<FolderDto> getFolderById(String id) {
        if (!modelLoaded) throw new NoModelLoadedException();
        return Optional.empty();
    }

    @Override
    public List<FolderDto> getFolderChildren(String parentId) {
        if (!modelLoaded) throw new NoModelLoadedException();
        return Collections.emptyList();
    }

    @Override
    public List<FolderTreeDto> getFolderTree(String rootId, int maxDepth) {
        if (!modelLoaded) throw new NoModelLoadedException();
        return Collections.emptyList();
    }

    @Override
    public List<FolderDto> searchFolders(String nameQuery) {
        if (!modelLoaded) throw new NoModelLoadedException();
        return Collections.emptyList();
    }

    @Override
    public List<DuplicateCandidate> findDuplicates(String type, String name, String specialization) {
        if (!modelLoaded) throw new NoModelLoadedException();
        return Collections.emptyList();
    }

    @Override
    public Optional<ElementDto> findExactMatch(String type, String name) {
        if (!modelLoaded) throw new NoModelLoadedException();
        return Optional.empty();
    }

    @Override
    public BulkMutationResult executeBulk(String sessionId, List<BulkOperation> operations,
            String description, boolean continueOnError) {
        throw new UnsupportedOperationException("executeBulk not implemented in test accessor");
    }

    @Override
    public BulkMutationResult executeBulk(String sessionId, List<BulkOperation> operations,
            String description, boolean continueOnError, String intent) {
        // Delegate to the four-arg overload so test doubles that override only that one (the
        // earlier contract) are honoured — intent is metadata the test double does not need.
        return executeBulk(sessionId, operations, description, continueOnError);
    }

    @Override
    public MutationResult<ElementDto> createElement(String sessionId, String type, String name,
            String documentation, Map<String, String> properties, String folderId,
            Map<String, String> source, String specialization) {
        throw new UnsupportedOperationException("createElement not implemented in test accessor");
    }

    @Override
    public MutationResult<RelationshipDto> createRelationship(String sessionId, String type,
            String sourceId, String targetId, String name, String specialization,
            RelationshipSemanticAttributes semanticAttributes,
            String documentation, Map<String, String> properties, Map<String, String> source) {
        throw new UnsupportedOperationException("createRelationship not implemented in test accessor");
    }

    @Override
    public MutationResult<ViewDto> createView(String sessionId, String name,
            String viewpoint, String folderId, String connectionRouterType) {
        throw new UnsupportedOperationException("createView not implemented in test accessor");
    }

    @Override
    public MutationResult<ViewDto> cloneView(String sessionId, String sourceViewId,
            String newName, String folderId) {
        throw new UnsupportedOperationException("cloneView not implemented in test accessor");
    }

    @Override
    public MutationResult<ElementDto> updateElement(String sessionId, String id, String name,
            String documentation, Map<String, String> properties, String specialization) {
        throw new UnsupportedOperationException("updateElement not implemented in test accessor");
    }

    @Override
    public MutationResult<RelationshipDto> updateRelationship(String sessionId, String id,
            String name, String documentation, Map<String, String> properties, String specialization,
            RelationshipSemanticAttributes semanticAttributes) {
        throw new UnsupportedOperationException("updateRelationship not implemented in test accessor");
    }

    @Override
    public MutationResult<ViewDto> updateView(String sessionId, String id, String name,
            String viewpoint, String documentation, Map<String, String> properties,
            String connectionRouterType) {
        throw new UnsupportedOperationException("updateView not implemented in test accessor");
    }

    @Override
    public MutationResult<ModelInfoDto> updateModel(String sessionId, String name,
            String purpose, Map<String, String> properties) {
        throw new UnsupportedOperationException("updateModel not implemented in test accessor");
    }

    @Override
    public MutationResult<AddToViewResultDto> addToView(String sessionId, String viewId,
            String elementId, Integer x, Integer y, Integer width, Integer height,
            boolean autoConnect, String parentViewObjectId, StylingParams styling,
            ImageParams imageParams) {
        throw new UnsupportedOperationException("addToView not implemented in test accessor");
    }

    /** Forwards to the form a test overrides. */
    @Override
    public MutationResult<AddToViewResultDto> addToView(String sessionId, String viewId,
            String elementId, Integer x, Integer y, Integer width, Integer height,
            boolean autoConnect, String parentViewObjectId, StylingParams styling,
            ImageParams imageParams, String labelExpression) {
        return addToView(sessionId, viewId, elementId, x, y, width, height, autoConnect, parentViewObjectId,
                styling, imageParams);
    }

    /** Forwards to the form a test overrides. */
    @Override
    public MutationResult<AddToViewResultDto> addToView(String sessionId, String viewId,
            String elementId, Integer x, Integer y, Integer width, Integer height,
            boolean autoConnect, String parentViewObjectId, StylingParams styling,
            ImageParams imageParams, String labelExpression, boolean sizedFromName) {
        return addToView(sessionId, viewId, elementId, x, y, width, height, autoConnect, parentViewObjectId,
                styling, imageParams, labelExpression);
    }

    @Override
    public MutationResult<ViewGroupDto> addGroupToView(String sessionId, String viewId,
            String label, Integer x, Integer y, Integer width, Integer height,
            String parentViewObjectId, StylingParams styling, ImageParams imageParams) {
        throw new UnsupportedOperationException("addGroupToView not implemented in test accessor");
    }

    @Override
    public MutationResult<ViewNoteDto> addNoteToView(String sessionId, String viewId,
            String content, String position, Integer gap, Integer x, Integer y,
            Integer width, Integer height,
            String parentViewObjectId, StylingParams styling, ImageParams imageParams) {
        throw new UnsupportedOperationException("addNoteToView not implemented in test accessor");
    }

    @Override
    public MutationResult<EmbeddedViewDto> addViewReferenceToView(String sessionId,
            String viewId, String referencedViewId, Integer x, Integer y,
            Integer width, Integer height, String parentViewObjectId,
            StylingParams styling, ImageParams imageParams) {
        throw new UnsupportedOperationException(
                "addViewReferenceToView not implemented in test accessor");
    }

    @Override
    public MutationResult<DiagramImageDto> addImageToView(String sessionId,
            String viewId, String imagePath, Integer x, Integer y,
            Integer width, Integer height, String parentViewObjectId,
            StylingParams styling, String borderColor, String documentation) {
        throw new UnsupportedOperationException(
                "addImageToView not implemented in test accessor");
    }

    @Override
    public MutationResult<ViewConnectionDto> addConnectionToView(String sessionId, String viewId,
            String relationshipId, String sourceViewObjectId, String targetViewObjectId,
            List<BendpointDto> bendpoints, List<AbsoluteBendpointDto> absoluteBendpoints,
            StylingParams styling, Boolean showLabel, Integer textPosition) {
        throw new UnsupportedOperationException("addConnectionToView not implemented in test accessor");
    }

    @Override
    public MutationResult<ViewObjectDto> updateViewObject(String sessionId, String viewObjectId,
            Integer x, Integer y, Integer width, Integer height, String text,
            StylingParams styling, ImageParams imageParams, String labelExpression,
            String anchorTarget, String anchorEdge, Integer anchorDx, Integer anchorDy) {
        throw new UnsupportedOperationException("updateViewObject not implemented in test accessor");
    }

    /** Forwards to the form a test overrides. */
    @Override
    public MutationResult<ViewObjectDto> updateViewObject(String sessionId, String viewObjectId,
            Integer x, Integer y, Integer width, Integer height, String text,
            StylingParams styling, ImageParams imageParams, String labelExpression,
            String anchorTarget, String anchorEdge, Integer anchorDx, Integer anchorDy, String parentViewObjectId) {
        return updateViewObject(sessionId, viewObjectId, x, y, width, height, text, styling, imageParams,
                labelExpression, anchorTarget, anchorEdge, anchorDx, anchorDy);
    }

    @Override
    public MutationResult<ViewConnectionDto> updateViewConnection(String sessionId,
            String viewConnectionId, List<BendpointDto> bendpoints,
            List<AbsoluteBendpointDto> absoluteBendpoints, StylingParams styling,
            Boolean showLabel, Integer textPosition) {
        throw new UnsupportedOperationException("updateViewConnection not implemented in test accessor");
    }

    @Override
    public MutationResult<RemoveFromViewResultDto> removeFromView(String sessionId,
            String viewId, String viewObjectId) {
        throw new UnsupportedOperationException("removeFromView not implemented in test accessor");
    }

    @Override
    public MutationResult<ClearViewResultDto> clearView(String sessionId, String viewId) {
        throw new UnsupportedOperationException("clearView not implemented in test accessor");
    }

    @Override
    public MutationResult<ApplyViewLayoutResultDto> applyViewLayout(String sessionId,
            String viewId, List<ViewPositionSpec> positions,
            List<ViewConnectionSpec> connections, String description) {
        throw new UnsupportedOperationException(
                "applyViewLayout not implemented in test accessor");
    }

    @Override
    public AssessLayoutResultDto assessLayout(String viewId) {
        throw new UnsupportedOperationException(
                "assessLayout not implemented in test accessor");
    }

    @Override
    public AssessLayoutResultDto assessLayout(String viewId, boolean includeViolatorIds) {
        throw new UnsupportedOperationException(
                "assessLayout not implemented in test accessor");
    }

    @Override
    public ContentBounds getContentBounds(String viewId) {
        throw new UnsupportedOperationException(
                "getContentBounds not implemented in test accessor");
    }

    @Override
    public MutationResult<LayoutFlatViewResultDto> layoutFlatView(
            String sessionId, String viewId, String arrangement,
            Integer spacing, Integer padding, String sortBy,
            String categoryField, Integer columns,
            boolean autoLayoutChildren) {
        throw new UnsupportedOperationException(
                "layoutFlatView not implemented in test accessor");
    }

    @Override
    public MutationResult<ResizeElementsResultDto> resizeElementsToFit(
            String sessionId, String viewId, List<String> elementIds, boolean wrapFit) {
        throw new UnsupportedOperationException(
                "resizeElementsToFit not implemented in test accessor");
    }

    @Override
    public DetectHubElementsResultDto detectHubElements(String viewId) {
        throw new UnsupportedOperationException(
                "detectHubElements not implemented in test accessor");
    }

    @Override
    public MutationResult<AutoRouteResultDto> autoRouteConnections(
            String sessionId, String viewId,
            List<String> connectionIds, String strategy, boolean force,
            boolean autoNudge, int snapThreshold, int perimeterMargin, String mode) {
        throw new UnsupportedOperationException(
                "autoRouteConnections not implemented in test accessor");
    }

    @Override
    public MutationResult<AutoRouteResultDto> autoRouteConnections(
            String sessionId, String viewId,
            List<String> connectionIds, String strategy, boolean force,
            boolean autoNudge, int snapThreshold, int perimeterMargin, String mode,
            boolean enableChannelNudging, String labelPolicy) {
        throw new UnsupportedOperationException(
                "autoRouteConnections not implemented in test accessor");
    }

    @Override
    public MutationResult<AutoLayoutAndRouteResultDto> autoLayoutAndRoute(
            String sessionId, String viewId, String mode,
            String direction, int spacing, String targetRating, String labelPolicy,
            Boolean keepArrangements) {
        throw new UnsupportedOperationException(
                "autoLayoutAndRoute not implemented in test accessor");
    }

    @Override
    public MutationResult<AdjustViewSpacingResultDto> adjustViewSpacing(
            String sessionId, String viewId,
            Integer interElementDelta, Integer paddingDelta,
            Integer interGroupDelta, boolean recursive) {
        throw new UnsupportedOperationException(
                "adjustViewSpacing not implemented in test accessor");
    }

    @Override
    public MutationResult<ApplyElementSpacingRecommendationsResultDto>
            applyElementSpacingRecommendations(
                    String sessionId, String viewId,
                    boolean dryRun, Integer targetSpacingOverride) {
        throw new UnsupportedOperationException(
                "applyElementSpacingRecommendations not implemented in test accessor");
    }

    @Override
    public MutationResult<ApplyGroupSpacingRecommendationsResultDto>
            applyGroupSpacingRecommendations(
                    String sessionId, String viewId,
                    boolean dryRun, Integer targetSpacingOverride) {
        throw new UnsupportedOperationException(
                "applyGroupSpacingRecommendations not implemented in test accessor");
    }

    @Override
    public MutationResult<ApplySpacingRecommendationsResultDto>
            applySpacingRecommendations(
                    String sessionId, String viewId,
                    String scope, boolean dryRun,
                    Integer elementTargetSpacingOverride,
                    Integer groupTargetSpacingOverride) {
        throw new UnsupportedOperationException(
                "applySpacingRecommendations not implemented in test accessor");
    }

    @Override
    public MutationResult<AutoConnectResultDto> autoConnectView(
            String sessionId, String viewId,
            List<String> elementIds, List<String> relationshipTypes,
            List<String> relationshipIds,
            Boolean showLabel, StylingParams styling) {
        throw new UnsupportedOperationException(
                "autoConnectView not implemented in test accessor");
    }

    /** Forwards to the form a test overrides. */
    @Override
    public MutationResult<AutoConnectResultDto> autoConnectView(
            String sessionId, String viewId,
            List<String> elementIds, List<String> relationshipTypes,
            List<String> relationshipIds,
            Boolean showLabel, StylingParams styling, String direction) {
        return autoConnectView(sessionId, viewId, elementIds, relationshipTypes, relationshipIds, showLabel, styling);
    }

    @Override
    public MutationResult<LayoutWithinGroupResultDto> layoutWithinGroup(
            String sessionId, String viewId, String groupViewObjectId,
            String arrangement, Integer spacing, Integer padding,
            Integer elementWidth, Integer elementHeight, boolean autoResize,
            boolean autoWidth, Integer columns, boolean recursive,
            boolean recursiveChildren) {
        throw new UnsupportedOperationException(
                "layoutWithinGroup not implemented in test accessor");
    }

    @Override
    public MutationResult<ArrangeGroupsResultDto> arrangeGroups(
            String sessionId, String viewId, String arrangement,
            Integer columns, Integer spacing, java.util.List<String> groupIds,
            String direction) {
        throw new UnsupportedOperationException(
                "arrangeGroups not implemented in test accessor");
    }

    @Override
    public MutationResult<OptimizeGroupOrderResultDto> optimizeGroupOrder(
            String sessionId, String viewId, String arrangement,
            Integer spacing, Integer padding, Integer elementWidth,
            Integer elementHeight, boolean autoWidth, Integer columns,
            Map<String, String> groupArrangements) {
        throw new UnsupportedOperationException(
                "optimizeGroupOrder not implemented in test accessor");
    }

    @Override
    public MutationResult<FolderDto> createFolder(String sessionId, String parentId, String name,
            String documentation, Map<String, String> properties) {
        throw new UnsupportedOperationException("createFolder not implemented in test accessor");
    }

    @Override
    public MutationResult<FolderDto> updateFolder(String sessionId, String id, String name,
            String documentation, Map<String, String> properties) {
        throw new UnsupportedOperationException("updateFolder not implemented in test accessor");
    }

    @Override
    public MutationResult<MoveResultDto> moveToFolder(String sessionId,
            String objectId, String targetFolderId) {
        throw new UnsupportedOperationException("moveToFolder not implemented in test accessor");
    }

    @Override
    public MutationResult<DeleteResultDto> deleteElement(String sessionId, String elementId) {
        throw new UnsupportedOperationException("deleteElement not implemented in test accessor");
    }

    @Override
    public MutationResult<DeleteResultDto> deleteRelationship(String sessionId,
            String relationshipId) {
        throw new UnsupportedOperationException("deleteRelationship not implemented in test accessor");
    }

    @Override
    public MutationResult<DeleteResultDto> deleteView(String sessionId, String viewId) {
        throw new UnsupportedOperationException("deleteView not implemented in test accessor");
    }

    @Override
    public MutationResult<DeleteResultDto> deleteFolder(String sessionId, String folderId,
            boolean force) {
        throw new UnsupportedOperationException("deleteFolder not implemented in test accessor");
    }

    @Override
    public MutationResult<MergeElementsResultDto> mergeElements(String sessionId,
            List<MergeClusterRequest> merges, String propertyPolicy, String selfRelationships,
            boolean recordMergedIds, boolean collapseParallel) {
        throw new UnsupportedOperationException("mergeElements not implemented in test accessor");
    }

    @Override
    public MutationResult<ChangeElementTypeResultDto> changeElementType(String sessionId,
            List<ElementTypeChangeRequest> changes, String invalidRelationships) {
        throw new UnsupportedOperationException("changeElementType not implemented in test accessor");
    }

    @Override
    public MutationResult<ChangeRelationshipTypeResultDto> changeRelationshipType(String sessionId,
            List<RelationshipTypeChangeRequest> changes) {
        throw new UnsupportedOperationException("changeRelationshipType not implemented in test accessor");
    }

    @Override
    public UndoRedoResultDto undo(String sessionId, int steps) {
        throw new UnsupportedOperationException("undo not implemented in test accessor");
    }

    @Override
    public UndoRedoResultDto redo(String sessionId, int steps) {
        throw new UnsupportedOperationException("redo not implemented in test accessor");
    }

    @Override
    public ExportResult exportView(String viewId, String format, double scale, int quality,
            boolean inline, String outputDirectory) {
        throw new UnsupportedOperationException("exportView not implemented in test accessor");
    }

    /** Forwards to the six-argument form, which a test overrides; the bounds check is the real accessor's. */
    @Override
    public ExportResult exportView(String viewId, String format, double scale, int quality,
            boolean inline, String outputDirectory, java.util.function.Consumer<ContentBounds> rasterBoundsCheck) {
        return exportView(viewId, format, scale, quality, inline, outputDirectory);
    }

    @Override
    public String getModelVersion() {
        return "42";
    }

    @Override
    public Optional<String> getCurrentModelName() {
        return modelLoaded ? Optional.of("Test Model") : Optional.empty();
    }

    @Override
    public Optional<String> getCurrentModelId() {
        return modelLoaded ? Optional.of("test-id") : Optional.empty();
    }

    @Override
    public MutationDispatcher getMutationDispatcher() {
        return null;
    }

    @Override
    public void addModelChangeListener(ModelChangeListener listener) {
        // no-op
    }

    @Override
    public void removeModelChangeListener(ModelChangeListener listener) {
        // no-op
    }

    @Override
    public AddImageResultDto addImageToModel(String sessionId, byte[] imageData, String filenameHint) {
        throw new UnsupportedOperationException("addImageToModel not implemented in test accessor");
    }

    @Override
    public AddImageResultDto addImageFromFilePath(String sessionId, String filePath) {
        throw new UnsupportedOperationException("addImageFromFilePath not implemented in test accessor");
    }

    @Override
    public AddImageResultDto addImageFromUrl(String sessionId, String url) {
        throw new UnsupportedOperationException("addImageFromUrl not implemented in test accessor");
    }

    @Override
    public List<ModelImageDto> listModelImages(String sessionId) {
        throw new UnsupportedOperationException("listModelImages not implemented in test accessor");
    }

    @Override
    public void dispose() {
        // no-op
    }
}
