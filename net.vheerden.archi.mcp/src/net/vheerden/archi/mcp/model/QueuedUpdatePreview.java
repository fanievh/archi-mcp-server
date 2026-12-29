package net.vheerden.archi.mcp.model;

import java.util.Map;

import org.eclipse.emf.ecore.util.EcoreUtil;

import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IArchimateFactory;
import com.archimatetool.model.IArchimateRelationship;
import com.archimatetool.model.IProperty;

import net.vheerden.archi.mcp.response.dto.ElementDto;
import net.vheerden.archi.mcp.response.dto.RelationshipDto;
import net.vheerden.archi.mcp.response.dto.RelationshipSemanticAttributes;
import net.vheerden.archi.mcp.response.dto.ViewDto;

/**
 * The entity a queued update leaves once its batch commits, for the preview a batched caller is
 * given. Nothing has been written yet, so the preview is built by running the update's own command
 * on a detached copy of the entity: the copy is in no model and on no command stack, so the model is
 * untouched, and the values are the ones the commit writes because the same command writes them. A
 * specialization is set by its own commands, which touch the model's profiles, so it is named
 * directly instead: {@code ""} clears it, any other name is the profile the commit assigns.
 */
final class QueuedUpdatePreview {

    private QueuedUpdatePreview() {}

    static ElementDto element(IArchimateElement live, String name, String documentation,
            Map<String, String> properties, String specialization) {
        IArchimateElement copy = EcoreUtil.copy(live);
        new UpdateElementCommand(copy, name, documentation, properties).execute();
        ElementDto dto = DtoMapper.convertToElementDto(copy);
        return specialization == null ? dto : new ElementDto(dto.id(), dto.name(), dto.type(),
                specialization.isEmpty() ? null : specialization, dto.layer(), dto.documentation(), dto.properties());
    }

    static RelationshipDto relationship(IArchimateRelationship live, String name, String documentation,
            Map<String, String> properties, String specialization, RelationshipSemanticAttributes attrs) {
        IArchimateRelationship copy = EcoreUtil.copy(live);
        new UpdateRelationshipCommand(copy, name, documentation, properties, attrs).execute();
        RelationshipDto dto = DtoMapper.convertToRelationshipDto(copy, true);
        return specialization == null ? dto : new RelationshipDto(dto.id(), dto.name(), dto.type(),
                specialization.isEmpty() ? null : specialization, dto.sourceId(), dto.targetId(),
                dto.alreadyExisted(), dto.documentation(), dto.properties(), dto.sourceName(), dto.targetName(),
                dto.accessType(), dto.associationDirected(), dto.influenceStrength());
    }

    /** A view's own fields only, so its contents are not copied with it. */
    static ViewDto view(IArchimateDiagramModel live, String folderPath, String name, String viewpoint,
            boolean clearViewpoint, String documentation, Map<String, String> properties, Integer routerType) {
        IArchimateDiagramModel copy = IArchimateFactory.eINSTANCE.createArchimateDiagramModel();
        copy.setId(live.getId());
        copy.setName(live.getName());
        copy.setViewpoint(live.getViewpoint());
        copy.setDocumentation(live.getDocumentation());
        copy.setConnectionRouterType(live.getConnectionRouterType());
        for (IProperty p : live.getProperties()) {
            copy.getProperties().add(EcoreUtil.copy(p));
        }
        new UpdateViewCommand(copy, name, viewpoint, clearViewpoint, documentation, properties, routerType).execute();
        return DtoMapper.buildViewDto(copy, folderPath);
    }
}
