package com.v7878.dex.immutable;

import static com.v7878.dex.DexConstants.ACC_INTERFACE;
import static com.v7878.dex.DexIO.ClassHeader;
import static com.v7878.dex.immutable.TypeId.OBJECT;
import static com.v7878.dex.immutable.TypeId.V;

import com.v7878.collections.IndexedSet;
import com.v7878.dex.AccessFlag;
import com.v7878.dex.Internal;
import com.v7878.dex.util.CollectionUtils;
import com.v7878.dex.util.MemberUtils;
import com.v7878.dex.util.Preconditions;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;

public final class ClassDef implements Annotatable, ClassHeader {
    private final TypeId type;
    private final int access_flags;
    private final TypeId superclass;
    // The order of interfaces can matter, for example when classes are
    // redefined
    private final List<TypeId> interfaces;
    private final String source_file;
    private final IndexedSet<FieldDef> fields;
    private final IndexedSet<MethodDef> methods;
    private final IndexedSet<Annotation> annotations;

    // Lazy views of the four member subsets, like MethodDef.proto
    private IndexedSet<FieldDef> static_fields_view;
    private IndexedSet<FieldDef> instance_fields_view;
    private IndexedSet<MethodDef> direct_methods_view;
    private IndexedSet<MethodDef> virtual_methods_view;

    // Remove duplicates but keep order
    private static List<TypeId> toInterfacesList(Iterable<TypeId> interfaces) {
        if (interfaces == null) {
            return Collections.emptyList();
        }

        int capacity = interfaces instanceof Collection<?> c ? c.size() : 0;
        var list = new ArrayList<TypeId>(capacity);
        var set = new HashSet<TypeId>(capacity); // The order does not matter

        for (var value : interfaces) {
            Objects.requireNonNull(value);
            if (set.add(value)) {
                list.add(value);
            }
        }

        list.trimToSize();
        return Collections.unmodifiableList(list);
    }

    private static void checkClassType(TypeId type, String position) {
        if (type.isPrimitive() || type.isArray()) {
            throw new IllegalArgumentException("Invalid " + position + ": " + type);
        }
    }

    private ClassDef(TypeId type, int access_flags, TypeId superclass, List<TypeId> interfaces,
                     String source_file, IndexedSet<FieldDef> fields,
                     IndexedSet<MethodDef> methods, IndexedSet<Annotation> annotations) {
        // null checks first, as in the other factories
        this.type = Objects.requireNonNull(type);
        this.interfaces = Objects.requireNonNull(interfaces);
        this.fields = Objects.requireNonNull(fields).freeze();
        this.methods = Objects.requireNonNull(methods).freeze();
        this.annotations = Objects.requireNonNull(annotations).freeze();
        this.access_flags = Preconditions.checkClassAccessFlags(access_flags);
        checkClassType(type, "class type");
        if (superclass != null) {
            checkClassType(superclass, "superclass");
        }
        for (int i = 0; i < interfaces.size(); i++) {
            checkClassType(interfaces.get(i), "interface");
        }
        if (isInterface() && !OBJECT.equals(superclass)) {
            throw new IllegalArgumentException("Interface " + type +
                    " must have java.lang.Object as superclass, got " + superclass);
        }
        if (isJavaLangObject() && superclass != null) {
            throw new IllegalArgumentException(
                    "java.lang.Object must not have a superclass, got " + superclass);
        }
        if (superclass == null && !isJavaLangObject()) {
            throw new IllegalArgumentException(
                    "Missing superclass for " + type);
        }
        this.superclass = superclass; // may be null
        this.source_file = source_file; // may be null
    }

    @Internal
    public static ClassDef raw(
            TypeId type, int access_flags, TypeId superclass, List<TypeId> interfaces,
            String source_file, IndexedSet<FieldDef> fields,
            IndexedSet<MethodDef> methods, IndexedSet<Annotation> annotations) {
        Objects.requireNonNull(interfaces);
        // raw() skips the copying of the collections, but the interface list
        // is rebuilt anyway: duplicates there would produce an invalid class_def.
        return new ClassDef(type, access_flags, superclass, toInterfacesList(interfaces),
                source_file, fields, methods, annotations);
    }

    /**
     * {@code null} is treated as an empty collection.
     */
    public static ClassDef of(
            TypeId type, int access_flags, TypeId superclass, Iterable<TypeId> interfaces,
            String source_file, Iterable<FieldDef> fields,
            Iterable<MethodDef> methods, Iterable<Annotation> annotations) {
        return new ClassDef(type, access_flags, superclass, toInterfacesList(interfaces),
                source_file, MemberUtils.toFieldSet(fields),
                MemberUtils.toMethodSet(methods), MemberUtils.toAnnotationSet(annotations));
    }

    @Override
    public TypeId getType() {
        return type;
    }

    public boolean isJavaLangObject() {
        return OBJECT.equals(type);
    }

    @Override
    public int getAccessFlags() {
        return access_flags;
    }

    public boolean isInterface() {
        return (access_flags & ACC_INTERFACE) != 0;
    }

    @Override
    public TypeId getSuperclass() {
        return superclass;
    }

    @Override
    public List<TypeId> getInterfaces() {
        return interfaces;
    }

    public String getSourceFile() {
        return source_file;
    }

    public IndexedSet<FieldDef> getFields() {
        return fields;
    }

    public IndexedSet<FieldDef> getStaticFields() {
        var out = static_fields_view;
        if (out == null) {
            static_fields_view = out = MemberUtils.getStaticFieldsSubset(fields);
        }
        return out;
    }

    public FieldDef findStaticField(String name, TypeId type) {
        return MemberUtils.findField(getStaticFields(), true, name, type);
    }

    public FieldDef findStaticField(FieldId id) {
        if (!getType().equals(id.getDeclaringClass())) {
            return null;
        }
        return findStaticField(id.getName(), id.getType());
    }

    public IndexedSet<FieldDef> getInstanceFields() {
        var out = instance_fields_view;
        if (out == null) {
            instance_fields_view = out = MemberUtils.getInstanceFieldsSubset(fields);
        }
        return out;
    }

    public FieldDef findInstanceField(String name, TypeId type) {
        return MemberUtils.findField(getInstanceFields(), false, name, type);
    }

    public FieldDef findInstanceField(FieldId id) {
        if (!getType().equals(id.getDeclaringClass())) {
            return null;
        }
        return findInstanceField(id.getName(), id.getType());
    }

    /**
     * Instance list first; cross-list duplicates are invalid in a dex but are not checked.
     */
    public FieldDef findField(String name, TypeId type) {
        var out = findInstanceField(name, type);
        if (out != null) return out;
        return findStaticField(name, type);
    }

    /**
     * @see #findField(String, TypeId)
     */
    public FieldDef findField(FieldId id) {
        if (!getType().equals(id.getDeclaringClass())) {
            return null;
        }
        return findField(id.getName(), id.getType());
    }

    public IndexedSet<MethodDef> getMethods() {
        return methods;
    }

    public IndexedSet<MethodDef> getDirectMethods() {
        var out = direct_methods_view;
        if (out == null) {
            direct_methods_view = out = MemberUtils.getDirectMethodsSubset(methods);
        }
        return out;
    }

    public MethodDef findDirectMethod(String name, ProtoId proto) {
        return MemberUtils.findMethod(getDirectMethods(), true, name, proto);
    }

    public MethodDef findDirectMethod(MethodId id) {
        if (!getType().equals(id.getDeclaringClass())) {
            return null;
        }
        return findDirectMethod(id.getName(), id.getProto());
    }

    public MethodDef findClassInitializer() {
        return findDirectMethod("<clinit>", ProtoId.of(V));
    }

    public IndexedSet<MethodDef> getVirtualMethods() {
        var out = virtual_methods_view;
        if (out == null) {
            virtual_methods_view = out = MemberUtils.getVirtualMethodsSubset(methods);
        }
        return out;
    }

    public MethodDef findVirtualMethod(String name, ProtoId proto) {
        return MemberUtils.findMethod(getVirtualMethods(), false, name, proto);
    }

    public MethodDef findVirtualMethod(MethodId id) {
        if (!getType().equals(id.getDeclaringClass())) {
            return null;
        }
        return findVirtualMethod(id.getName(), id.getProto());
    }

    /**
     * Virtual list first; cross-list duplicates are invalid in a dex but are not checked.
     */
    public MethodDef findMethod(String name, ProtoId proto) {
        var out = findVirtualMethod(name, proto);
        if (out != null) return out;
        return findDirectMethod(name, proto);
    }

    /**
     * @see #findMethod(String, ProtoId)
     */
    public MethodDef findMethod(MethodId id) {
        if (!getType().equals(id.getDeclaringClass())) {
            return null;
        }
        return findMethod(id.getName(), id.getProto());
    }

    @Override
    public IndexedSet<Annotation> getAnnotations() {
        return annotations;
    }

    /**
     * Debug view, not part of the API contract.
     */
    @Override
    public String toString() {
        // TODO: replace with the smali printer
        var builder = new StringBuilder("ClassDef{type=").append(getType());
        builder.append(" flags=[").append(
                AccessFlag.formatAccessFlagsForClass(getAccessFlags())).append(']');
        if (getSuperclass() != null) {
            builder.append(" superclass=").append(getSuperclass());
        }
        if (!getInterfaces().isEmpty()) {
            builder.append(" interfaces=").append(getInterfaces());
        }
        if (getSourceFile() != null) {
            builder.append(" source=").append(getSourceFile());
        }
        builder.append(" fields=").append(getFields().size());
        builder.append(" methods=").append(getMethods().size());
        builder.append(" annotations=").append(getAnnotations().size());
        return builder.append('}').toString();
    }

    @Override
    public int hashCode() {
        int h = 1;
        h = 31 * h + Objects.hashCode(getType());
        h = 31 * h + Integer.hashCode(getAccessFlags());
        h = 31 * h + Objects.hashCode(getSuperclass());
        h = 31 * h + Objects.hashCode(getInterfaces());
        h = 31 * h + Objects.hashCode(getSourceFile());
        h = 31 * h + Integer.hashCode(Objects.hashCode(getFields()));
        h = 31 * h + Integer.hashCode(Objects.hashCode(getMethods()));
        h = 31 * h + Integer.hashCode(Objects.hashCode(getAnnotations()));
        return h;
    }

    @Override
    public boolean equals(Object obj) {
        if (obj == this) return true;
        return obj instanceof ClassDef other
                && getAccessFlags() == other.getAccessFlags()
                && Objects.equals(getType(), other.getType())
                && Objects.equals(getSuperclass(), other.getSuperclass())
                && Objects.equals(getSourceFile(), other.getSourceFile())
                && Objects.equals(getInterfaces(), other.getInterfaces())
                && CollectionUtils.setEquals(getFields(), other.getFields())
                && CollectionUtils.setEquals(getMethods(), other.getMethods())
                && CollectionUtils.setEquals(getAnnotations(), other.getAnnotations());
    }
}
