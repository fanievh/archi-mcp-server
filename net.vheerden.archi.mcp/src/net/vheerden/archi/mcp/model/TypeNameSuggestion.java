package net.vheerden.archi.mcp.model;

import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EClassifier;

import com.archimatetool.model.IArchimatePackage;

/**
 * Names the one concrete type a caller probably meant when the name they gave names no type. Reading
 * stays strict: the refusal stands and only carries the correction, so a second spelling of a type
 * is never accepted. A name matches a concrete type of the wanted kind when it equals the type's name
 * ignoring case, or, for relationships, when it does once {@code Relationship} is appended. A name
 * matching no type, or more than one, gets no correction.
 */
final class TypeNameSuggestion {

    private static final String RELATIONSHIP_SUFFIX = "Relationship";

    private TypeNameSuggestion() {}

    /** The correction for an unknown element type name, or {@code null} when none is certain. */
    static String forElement(String name) {
        return suggest(name, IArchimatePackage.eINSTANCE.getArchimateElement(), false);
    }

    /** The correction for an unknown relationship type name, or {@code null} when none is certain. */
    static String forRelationship(String name) {
        return suggest(name, IArchimatePackage.eINSTANCE.getArchimateRelationship(), true);
    }

    private static String suggest(String name, EClass kind, boolean appendSuffix) {
        if (name == null || name.isEmpty()) {
            return null;
        }
        String match = null;
        for (EClassifier classifier : IArchimatePackage.eINSTANCE.getEClassifiers()) {
            if (!(classifier instanceof EClass eClass) || eClass.isAbstract() || eClass.isInterface()
                    || !kind.isSuperTypeOf(eClass)) {
                continue;
            }
            String typeName = eClass.getName();
            boolean matches = typeName.equalsIgnoreCase(name)
                    || (appendSuffix && typeName.equalsIgnoreCase(name + RELATIONSHIP_SUFFIX));
            if (matches) {
                if (match != null) {
                    return null;
                }
                match = typeName;
            }
        }
        return match == null ? null : "Did you mean '" + match + "'?";
    }
}
