package net.vheerden.archi.mcp.model;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eclipse.emf.ecore.EObject;

import com.archimatetool.model.IArchimateConcept;
import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IArchimateModel;
import com.archimatetool.model.IArchimateRelationship;
import com.archimatetool.model.IBounds;
import com.archimatetool.model.IDiagramModel;
import com.archimatetool.model.IDiagramModelArchimateConnection;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IDiagramModelConnection;
import com.archimatetool.model.IDiagramModelContainer;
import com.archimatetool.model.IDiagramModelObject;
import com.archimatetool.model.IDiagramModelReference;
import com.archimatetool.model.IFolder;
import com.archimatetool.model.IProfile;
import com.archimatetool.model.util.ArchimateModelUtils;

import net.vheerden.archi.mcp.response.dto.AddToViewResultDto;
import net.vheerden.archi.mcp.response.dto.ClearViewResultDto;
import net.vheerden.archi.mcp.response.dto.DeleteResultDto;
import net.vheerden.archi.mcp.response.dto.DiagramImageDto;
import net.vheerden.archi.mcp.response.dto.ElementDto;
import net.vheerden.archi.mcp.response.dto.EmbeddedViewDto;
import net.vheerden.archi.mcp.response.dto.FolderDto;
import net.vheerden.archi.mcp.response.dto.ModelInfoDto;
import net.vheerden.archi.mcp.response.dto.MoveResultDto;
import net.vheerden.archi.mcp.response.dto.RelationshipDto;
import net.vheerden.archi.mcp.response.dto.ViewConnectionDto;
import net.vheerden.archi.mcp.response.dto.ViewDto;
import net.vheerden.archi.mcp.response.dto.ViewGroupDto;
import net.vheerden.archi.mcp.response.dto.ViewNoteDto;
import net.vheerden.archi.mcp.response.dto.ViewObjectDto;

/**
 * The one post-write reader behind every immediate and approved reply.
 *
 * <p>A prepare builds its entity before the command runs, so the entity describes what the write
 * was going to do. A reply has to describe what the model holds once it ran, so every reply that
 * follows a write that ran goes through here: {@link #before} takes what a measured count needs to
 * know about the model ahead of the write, and {@link Before#after} reads the entity back by its
 * id. A queued write has not run and keeps its projection, which the reply labels as a preview.</p>
 *
 * <p>Read by kind. An element, relationship, view or folder is mapped by the same mapper its read
 * tool uses. A placed or updated view object (element box, group, note, view reference, image) keeps
 * the styling its prepare read off the object and takes its bounds and parent from live containment;
 * an add-to-view also re-reads each auto-connection still on the view. A view connection is read
 * back whole, ends and bendpoints included. A model update reads the model's name, purpose and
 * properties; a created or updated specialization its name, concept type and image. A deletion's counts and a
 * cleared view's counts are differences between a census taken before the write and one taken
 * after, never the counts the prepare projected. A spacing result is read by the {@link Rereader}
 * its tool hands over, which assesses the view again. An entity of any other kind, or one whose id no
 * longer resolves to the kind the projection describes, is returned as projected.</p>
 */
final class EffectiveReadback {

    private EffectiveReadback() {}

    /**
     * Reads a reply back that only its own tool can: a spacing result is a fresh assessment of the
     * view. A prepare hands one over as {@link PreparedMutation#rawObject}.
     */
    interface Rereader {
        /** The reply entity, read from the model after the write. */
        Object reread();
    }

    /**
     * What the reply needs from the model before the write: the census a count is measured from.
     * Only a deletion, a cleared view and a deleted specialization take one; a null {@code model}
     * (a queued write) takes none, and its reply keeps the projection.
     */
    static <T> Before<T> before(IArchimateModel model, PreparedMutation<T> prepared) {
        Object projected = prepared.entity();
        Census census = null;
        if (model == null) {
            // A queued write: nothing runs now, so nothing is measured and the projection is kept.
        } else if (projected instanceof DeleteResultDto) {
            census = Census.of(model);
        } else if (projected instanceof ClearViewResultDto
                && ArchimateModelUtils.getObjectByID(model, prepared.entityId()) instanceof IDiagramModel view) {
            census = Census.ofView(view);
        } else if (prepared.rawObject() instanceof IProfile profile && projected instanceof Map<?, ?> map
                && Boolean.TRUE.equals(map.get("deleted"))) {
            census = Census.ofProfile(model, profile);
        }
        return new Before<>(model, prepared, census);
    }

    /** The reply entity of a write that ran, read back from {@code model}. */
    static <T> T entity(IArchimateModel model, PreparedMutation<T> prepared) {
        return before(model, prepared).after();
    }

    /** The state read before a write, from which {@link #after} measures the reply. */
    static final class Before<T> {
        private final IArchimateModel model;
        private final PreparedMutation<T> prepared;
        private final Census census;

        private Before(IArchimateModel model, PreparedMutation<T> prepared, Census census) {
            this.model = model;
            this.prepared = prepared;
            this.census = census;
        }

        /** The entity the reply carries once the write ran: the model's state, not the request's. */
        @SuppressWarnings("unchecked")
        T after() {
            T projected = prepared.entity();
            // A command that does nothing (a create that found its duplicate) wrote nothing to read
            // back; its entity already says what the model holds, alreadyExisted included.
            if (model == null || prepared.entityId() == null || projected == null
                    || prepared.command() instanceof NoOpCommand) {
                return projected;
            }
            if (prepared.rawObject() instanceof Rereader rereader) {
                return (T) rereader.reread();
            }
            EObject live = ArchimateModelUtils.getObjectByID(model, prepared.entityId());
            Object read = switch (projected) {
                case ElementDto e when live instanceof IArchimateElement element ->
                        DtoMapper.convertToElementDto(element);
                case RelationshipDto r when live instanceof IArchimateRelationship relationship ->
                        DtoMapper.convertToRelationshipDto(relationship, true);
                case ViewDto v when live instanceof IArchimateDiagramModel view -> DtoMapper.buildViewDto(view);
                case FolderDto f when live instanceof IFolder folder -> FolderOperations.convertToFolderDto(folder);
                case MoveResultDto m when live != null && live.eContainer() instanceof IFolder folder ->
                        new MoveResultDto(m.id(), m.name(), m.objectType(), m.elementType(),
                                m.sourceFolderPath(), FolderOperations.buildFolderPath(folder));
                case ViewGroupDto g when live instanceof IDiagramModelObject o && o.getBounds() != null -> group(g, o);
                case ViewNoteDto n when live instanceof IDiagramModelObject o && o.getBounds() != null -> note(n, o);
                case EmbeddedViewDto r when live instanceof IDiagramModelObject o && o.getBounds() != null ->
                        reference(r, o);
                case DiagramImageDto i when live instanceof IDiagramModelObject o && o.getBounds() != null -> image(i, o);
                case ViewObjectDto v when live instanceof IDiagramModelObject o && o.getBounds() != null ->
                        viewObject(v, o);
                case AddToViewResultDto a when a.viewObject() != null
                        && ArchimateModelUtils.getObjectByID(model, a.viewObject().viewObjectId())
                                instanceof IDiagramModelObject o && o.getBounds() != null -> added(a, o, model);
                case ViewConnectionDto c when live instanceof IDiagramModelArchimateConnection conn
                        && BulkResultProjection.readConnection(conn) != null -> BulkResultProjection.readConnection(conn);
                case ModelInfoDto i -> modelInfo(i, model);
                case Map<?, ?> m when census == null && prepared.rawObject() instanceof IProfile profile
                        && model.getProfiles().contains(profile) -> profile((Map<String, Object>) m, profile);
                case DeleteResultDto d when census != null -> deleted(d, census, Census.of(model));
                case ClearViewResultDto c when census != null && live instanceof IDiagramModel view ->
                        cleared(c, census, Census.ofView(view));
                case Map<?, ?> m when census != null && prepared.rawObject() instanceof IProfile profile ->
                        profileDeleted((Map<String, Object>) m, census, model, profile);
                default -> projected;
            };
            return (T) read;
        }
    }

    // ---- view objects: bounds and parent from live containment ----

    private static ViewGroupDto group(ViewGroupDto d, IDiagramModelObject o) {
        IBounds b = o.getBounds();
        return new ViewGroupDto(d.viewObjectId(), d.label(), b.getX(), b.getY(), b.getWidth(), b.getHeight(),
                PlacementParent.liveOf(o), childIds(o), d.fillColor(), d.lineColor(), d.fontColor(),
                d.opacity(), d.lineWidth(), d.imagePath(), d.imagePosition(), d.showIcon(), d.figureType(),
                d.textAlignment(), d.verticalTextAlignment(), d.labelExpression(), d.fontName(), d.fontSize(),
                d.fontStyle(), d.gradient(), d.deriveLineColor(), d.outlineOpacity(), d.lineStyle(),
                d.recededParent());
    }

    private static ViewNoteDto note(ViewNoteDto d, IDiagramModelObject o) {
        IBounds b = o.getBounds();
        return new ViewNoteDto(d.viewObjectId(), d.content(), b.getX(), b.getY(), b.getWidth(), b.getHeight(),
                PlacementParent.liveOf(o), d.fillColor(), d.lineColor(), d.fontColor(), d.opacity(),
                d.lineWidth(), d.note(), d.imagePath(), d.imagePosition(), d.showIcon(), d.textAlignment(),
                d.verticalTextAlignment(), d.labelExpression(), d.fontName(), d.fontSize(), d.fontStyle(),
                d.gradient(), d.borderType(), d.deriveLineColor(), d.outlineOpacity(), d.lineStyle(),
                d.structuredWarnings());
    }

    private static EmbeddedViewDto reference(EmbeddedViewDto d, IDiagramModelObject o) {
        IBounds b = o.getBounds();
        return new EmbeddedViewDto(d.viewObjectId(), d.referencedViewId(), b.getX(), b.getY(), b.getWidth(),
                b.getHeight(), PlacementParent.liveOf(o), d.fillColor(), d.lineColor(), d.fontColor(),
                d.opacity(), d.lineWidth(), d.fontName(), d.fontSize(), d.fontStyle(), d.gradient(),
                d.deriveLineColor(), d.outlineOpacity(), d.lineStyle(), d.textAlignment(),
                d.verticalTextAlignment(), d.imagePath(), d.imagePosition(), d.showIcon(), d.note(),
                d.structuredWarnings(), d.labelExpression());
    }

    private static DiagramImageDto image(DiagramImageDto d, IDiagramModelObject o) {
        IBounds b = o.getBounds();
        return new DiagramImageDto(d.viewObjectId(), d.imagePath(), b.getX(), b.getY(), b.getWidth(),
                b.getHeight(), PlacementParent.liveOf(o), d.borderColor(), d.documentation(),
                d.structuredWarnings(), d.opacity(), d.outlineOpacity(), d.lineWidth(), d.lineStyle());
    }

    private static ViewObjectDto viewObject(ViewObjectDto d, IDiagramModelObject o) {
        IBounds b = o.getBounds();
        return new ViewObjectDto(d.viewObjectId(), d.elementId(), d.elementName(), d.elementType(), b.getX(),
                b.getY(), b.getWidth(), b.getHeight(), d.fillColor(), d.lineColor(), d.fontColor(), d.opacity(),
                d.lineWidth(), d.imagePath(), d.imagePosition(), d.showIcon(), d.imageCoveragePercent(),
                d.imageCoverageWarning(), d.figureType(), d.textAlignment(), d.verticalTextAlignment(),
                d.labelExpression(), d.fontName(), d.fontSize(), d.fontStyle(), d.gradient(), d.borderType(),
                d.deriveLineColor(), d.outlineOpacity(), d.lineStyle(), d.anchorTarget(), d.anchorEdge(),
                d.anchorDx(), d.anchorDy(), PlacementParent.liveOf(o), d.movedObjects(), d.resizedAncestors(),
                d.structuredWarnings());
    }

    /**
     * The placed object read back, and only the auto-connections the model still holds, each in the
     * published shape: its ids, type and ends, which the draw fixes, checked by the connection still
     * resolving with the same ends.
     */
    private static AddToViewResultDto added(AddToViewResultDto d, IDiagramModelObject o, IArchimateModel model) {
        List<ViewConnectionDto> connections = d.autoConnections() == null ? null : d.autoConnections().stream()
                .filter(c -> ArchimateModelUtils.getObjectByID(model, c.viewConnectionId())
                        instanceof IDiagramModelArchimateConnection conn
                        && conn.getSource() != null && c.sourceViewObjectId().equals(conn.getSource().getId())
                        && conn.getTarget() != null && c.targetViewObjectId().equals(conn.getTarget().getId()))
                .toList();
        return new AddToViewResultDto(viewObject(d.viewObject(), o), connections, d.skippedAutoConnections(),
                d.resizedAncestors(), d.skippedDueToNesting(), d.skippedByCap(), d.structuredWarnings(),
                d.recededParent());
    }

    /** The model's name, purpose and properties as it holds them; the counts are the projection's. */
    private static ModelInfoDto modelInfo(ModelInfoDto d, IArchimateModel model) {
        String purpose = model.getPurpose() == null || model.getPurpose().isEmpty() ? null : model.getPurpose();
        Map<String, String> properties = null;
        if (!model.getProperties().isEmpty()) {
            properties = new LinkedHashMap<>();
            for (com.archimatetool.model.IProperty p : model.getProperties()) {
                properties.put(p.getKey(), p.getValue());
            }
        }
        return new ModelInfoDto(model.getName(), purpose, properties, d.elementCount(), d.relationshipCount(),
                d.viewCount(), d.specializationCount(), d.elementTypeDistribution(),
                d.relationshipTypeDistribution(), d.layerDistribution(), d.approvalMode(), d.readOnly());
    }

    /** A created or updated specialization's name, concept type and image as the profile holds them. */
    private static Map<String, Object> profile(Map<String, Object> m, IProfile profile) {
        Map<String, Object> out = new LinkedHashMap<>(m);
        out.put("name", profile.getName());
        out.put("conceptType", profile.getConceptType());
        if (profile.getImagePath() != null) {
            out.put("imagePath", profile.getImagePath());
        } else {
            out.remove("imagePath");
        }
        return out;
    }

    private static List<String> childIds(IDiagramModelObject o) {
        if (!(o instanceof IDiagramModelContainer container)) {
            return List.of();
        }
        return container.getChildren().stream().map(IDiagramModelObject::getId).toList();
    }

    // ---- measured counts ----

    /**
     * A deletion's counts, each the difference between the census before and after. The subject is
     * not its own cascade, so it is taken out of the kind it belongs to. A view object counts as a
     * removed view reference when it was removed from a view that still exists, or when it showed a
     * concept or view the delete removed (and was not that view's own); objects that went with a
     * deleted view are counted by {@code viewsRemoved}. A count the projection leaves out stays out.
     */
    private static DeleteResultDto deleted(DeleteResultDto d, Census before, Census after) {
        int relationships = removed(before.relationships, after.relationships, d.id());
        int connections = removed(before.connections, after.connections, d.id());
        int references = 0;
        Set<String> remaining = after.all();
        for (Map.Entry<String, String[]> ref : before.viewReferences.entrySet()) {
            if (after.viewReferences.containsKey(ref.getKey())) {
                continue;
            }
            String owner = ref.getValue()[0];
            String referent = ref.getValue()[1];
            boolean ownerSurvives = after.views.contains(owner);
            boolean referentRemoved = !remaining.contains(referent) && !referent.equals(owner);
            if (ownerSurvives || referentRemoved) {
                references++;
            }
        }
        return new DeleteResultDto(d.id(), d.name(), d.type(), relationships, references, connections,
                d.elementsRemoved() == null ? null : removed(before.elements, after.elements, d.id()),
                d.viewsRemoved() == null ? null : removed(before.views, after.views, d.id()),
                d.foldersRemoved() == null ? null : removed(before.folders, after.folders, d.id()),
                d.relationshipsLeftBehind());
    }

    private static ClearViewResultDto cleared(ClearViewResultDto c, Census before, Census after) {
        int archimate = before.elements.size() - after.elements.size();
        int other = before.folders.size() - after.folders.size();
        return new ClearViewResultDto(c.viewId(), c.viewName(), archimate + other,
                removed(before.connections, after.connections, null), other);
    }

    private static Map<String, Object> profileDeleted(Map<String, Object> m, Census before,
            IArchimateModel model, IProfile profile) {
        Census after = Census.ofProfile(model, profile);
        Map<String, Object> out = new LinkedHashMap<>(m);
        out.put("deleted", !model.getProfiles().contains(profile));
        out.put("clearedFromConcepts", removed(before.elements, after.elements, null));
        return out;
    }

    /** How many of {@code before} are gone from {@code after}, not counting the subject itself. */
    private static int removed(Set<String> before, Set<String> after, String subject) {
        int n = 0;
        for (String id : before) {
            if (!after.contains(id) && !id.equals(subject)) {
                n++;
            }
        }
        return n;
    }

    /**
     * Ids of what a model or a view holds, by kind. Over a view the two object sets are reused:
     * {@code elements} holds its top-level ArchiMate boxes and {@code folders} its other top-level
     * objects. Over a profile, {@code elements} holds the concepts that carry it.
     */
    private static final class Census {
        final Set<String> elements = new HashSet<>();
        final Set<String> relationships = new HashSet<>();
        final Set<String> views = new HashSet<>();
        final Set<String> folders = new HashSet<>();
        final Set<String> connections = new HashSet<>();
        /** view object id -> {owning view id, id of the concept or view it shows} */
        final Map<String, String[]> viewReferences = new HashMap<>();

        Set<String> all() {
            Set<String> ids = new HashSet<>(elements);
            ids.addAll(relationships);
            ids.addAll(views);
            ids.addAll(folders);
            return ids;
        }

        static Census of(IArchimateModel model) {
            Census c = new Census();
            for (Iterator<EObject> it = model.eAllContents(); it.hasNext();) {
                EObject each = it.next();
                if (each instanceof IArchimateElement e) {
                    c.elements.add(e.getId());
                } else if (each instanceof IArchimateRelationship r) {
                    c.relationships.add(r.getId());
                } else if (each instanceof IFolder f) {
                    c.folders.add(f.getId());
                } else if (each instanceof IDiagramModel v) {
                    c.views.add(v.getId());
                } else if (each instanceof IDiagramModelConnection conn) {
                    c.connections.add(conn.getId());
                } else if (each instanceof IDiagramModelArchimateObject box && box.getArchimateElement() != null) {
                    c.viewReferences.put(box.getId(),
                            new String[] {box.getDiagramModel().getId(), box.getArchimateElement().getId()});
                } else if (each instanceof IDiagramModelReference ref && ref.getReferencedModel() != null) {
                    c.viewReferences.put(ref.getId(),
                            new String[] {ref.getDiagramModel().getId(), ref.getReferencedModel().getId()});
                }
            }
            return c;
        }

        static Census ofView(IDiagramModel view) {
            Census c = new Census();
            for (IDiagramModelObject child : view.getChildren()) {
                (child instanceof IDiagramModelArchimateObject ? c.elements : c.folders).add(child.getId());
            }
            for (Iterator<EObject> it = view.eAllContents(); it.hasNext();) {
                if (it.next() instanceof IDiagramModelConnection conn) {
                    c.connections.add(conn.getId());
                }
            }
            return c;
        }

        static Census ofProfile(IArchimateModel model, IProfile profile) {
            Census c = new Census();
            for (Iterator<EObject> it = model.eAllContents(); it.hasNext();) {
                if (it.next() instanceof IArchimateConcept concept && concept.getProfiles().contains(profile)) {
                    c.elements.add(concept.getId());
                }
            }
            return c;
        }
    }
}
