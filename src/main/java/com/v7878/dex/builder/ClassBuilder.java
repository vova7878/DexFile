package com.v7878.dex.builder;

import com.v7878.collections.ArrayIndexedSet;
import com.v7878.collections.IndexedSet;
import com.v7878.dex.AccessFlag;
import com.v7878.dex.immutable.Annotation;
import com.v7878.dex.immutable.ClassDef;
import com.v7878.dex.immutable.FieldDef;
import com.v7878.dex.immutable.MethodDef;
import com.v7878.dex.immutable.MethodImplementation;
import com.v7878.dex.immutable.ProtoId;
import com.v7878.dex.immutable.TypeId;
import com.v7878.dex.immutable.value.EncodedValue;
import com.v7878.dex.util.CollectionUtils;
import com.v7878.dex.util.Converter;
import com.v7878.dex.util.Preconditions;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

public final class ClassBuilder {
    private TypeId type;
    private int access_flags;
    private TypeId superclass;
    private final List<TypeId> interfaces;
    private String source_file;
    private final ArrayIndexedSet<FieldDef> fields;
    private final ArrayIndexedSet<MethodDef> methods;
    private final ArrayIndexedSet<Annotation> annotations;

    public TypeId getType() {
        return type;
    }

    public int getAccessFlags() {
        return access_flags;
    }

    public TypeId getSuperclass() {
        return superclass;
    }

    public List<TypeId> getInterfaces() {
        return interfaces;
    }

    public String getSourceFile() {
        return source_file;
    }

    public IndexedSet<FieldDef> getFields() {
        return fields;
    }

    public IndexedSet<MethodDef> getMethods() {
        return methods;
    }

    public IndexedSet<Annotation> getAnnotations() {
        return annotations;
    }

    private ClassBuilder() {
        this.interfaces = new ArrayList<>();
        this.fields = new ArrayIndexedSet<>();
        this.methods = new ArrayIndexedSet<>();
        this.annotations = new ArrayIndexedSet<>();
    }

    public static ClassBuilder newInstance() {
        return new ClassBuilder();
    }

    public ClassDef finish() {
        return ClassDef.of(type, access_flags, superclass, interfaces,
                source_file, fields, methods, annotations);
    }

    public static ClassDef build(Consumer<ClassBuilder> consumer) {
        var builder = new ClassBuilder();
        consumer.accept(builder);
        return builder.finish();
    }

    public static ClassDef build(TypeId type, Consumer<ClassBuilder> consumer) {
        return build(b -> consumer.accept(b.withType(type)));
    }

    public ClassBuilder if_(boolean value, Consumer<ClassBuilder> true_branch,
                            Consumer<ClassBuilder> false_branch) {
        if (value) {
            true_branch.accept(this);
        } else {
            false_branch.accept(this);
        }
        return this;
    }

    public ClassBuilder if_(boolean value, Consumer<ClassBuilder> true_branch) {
        if (value) {
            true_branch.accept(this);
        }
        return this;
    }

    public ClassBuilder commit(Consumer<ClassBuilder> branch) {
        branch.accept(this);
        return this;
    }

    public ClassBuilder of(ClassDef def) {
        Objects.requireNonNull(def);
        return withType(def.getType())
                .withFlags(def.getAccessFlags())
                .withSuperclass(def.getSuperclass())
                .setInterfaces(def.getInterfaces())
                .withSourceFile(def.getSourceFile())
                .setFields(def.getFields())
                .setMethods(def.getMethods())
                .setAnnotations(def.getAnnotations());
    }

    public ClassBuilder withType(TypeId type) {
        this.type = Objects.requireNonNull(type);
        return this;
    }

    public ClassBuilder withFlags(int flags) {
        this.access_flags = Preconditions.checkClassAccessFlags(flags);
        return this;
    }

    public ClassBuilder withFlags(AccessFlag... flags) {
        return withFlags(AccessFlag.combine(flags));
    }

    public ClassBuilder withSourceFile(String source_file) {
        this.source_file = source_file;
        return this;
    }

    public ClassBuilder withSuperclass(TypeId superclass) {
        this.superclass = superclass;
        return this;
    }

    /**
     * {@code null} is treated as an empty collection.
     */
    public ClassBuilder setInterfaces(Iterable<TypeId> interfaces) {
        var copy = Converter.toList(interfaces);
        this.interfaces.clear();
        this.interfaces.addAll(copy);
        return this;
    }

    /**
     * {@code null} is treated as an empty collection.
     */
    public ClassBuilder setInterfaces(TypeId... interfaces) {
        return setInterfaces(Converter.toList(interfaces));
    }

    /**
     * {@code null} is treated as an empty collection.
     */
    public ClassBuilder withInterfaces(Iterable<TypeId> interfaces) {
        this.interfaces.addAll(Converter.toList(interfaces));
        return this;
    }

    /**
     * {@code null} is treated as an empty collection.
     */
    public ClassBuilder withInterfaces(TypeId... interfaces) {
        return withInterfaces(Converter.toList(interfaces));
    }

    /**
     * {@code null} is treated as an empty collection.
     */
    public ClassBuilder withoutInterfaces(Iterable<TypeId> interfaces) {
        CollectionUtils.removeAll(this.interfaces, interfaces);
        return this;
    }

    /**
     * {@code null} is treated as an empty collection.
     */
    public ClassBuilder withoutInterfaces(TypeId... interfaces) {
        return withoutInterfaces(Converter.toList(interfaces));
    }

    /**
     * {@code null} is treated as an empty collection.
     */
    public ClassBuilder setAnnotations(Iterable<Annotation> annotations) {
        if (!this.annotations.isEmpty()) {
            annotations = Converter.toList(annotations);
            this.annotations.clear();
        }
        this.annotations.addAll(annotations);
        return this;
    }

    /**
     * {@code null} is treated as an empty collection.
     */
    public ClassBuilder setAnnotations(Annotation... annotations) {
        return setAnnotations(Converter.toList(annotations));
    }

    /**
     * {@code null} is treated as an empty collection.
     */
    public ClassBuilder withAnnotations(Iterable<Annotation> annotations) {
        this.annotations.replaceAll(annotations);
        return this;
    }

    /**
     * {@code null} is treated as an empty collection.
     */
    public ClassBuilder withAnnotations(Annotation... annotations) {
        return withAnnotations(Converter.toList(annotations));
    }

    /**
     * {@code null} is treated as an empty collection.
     */
    public ClassBuilder withoutAnnotations(Iterable<Annotation> annotations) {
        this.annotations.removeAll(annotations);
        return this;
    }

    /**
     * {@code null} is treated as an empty collection.
     */
    public ClassBuilder withoutAnnotations(Annotation... annotations) {
        return withoutAnnotations(Converter.toList(annotations));
    }

    /**
     * {@code null} is treated as an empty collection.
     */
    public ClassBuilder setFields(Iterable<FieldDef> fields) {
        if (!this.fields.isEmpty()) {
            fields = Converter.toList(fields);
            this.fields.clear();
        }
        this.fields.addAll(fields);
        return this;
    }

    /**
     * {@code null} is treated as an empty collection.
     */
    public ClassBuilder setFields(FieldDef... fields) {
        return setFields(Converter.toList(fields));
    }

    /**
     * {@code null} is treated as an empty collection.
     */
    public ClassBuilder withFields(Iterable<FieldDef> fields) {
        this.fields.replaceAll(fields);
        return this;
    }

    /**
     * {@code null} is treated as an empty collection.
     */
    public ClassBuilder withFields(FieldDef... fields) {
        return withFields(Converter.toList(fields));
    }

    public ClassBuilder withField(Consumer<FieldBuilder> consumer) {
        return withFields(FieldBuilder.build(consumer));
    }

    public ClassBuilder withField(String name, TypeId type, int flags) {
        return withField(fb -> fb
                .withName(name)
                .withType(type)
                .withFlags(flags)
        );
    }

    public ClassBuilder withField(String descriptor, int flags) {
        return withField(fb -> fb
                .of(descriptor)
                .withFlags(flags)
        );
    }

    public ClassBuilder withField(String name, TypeId type, int flags, EncodedValue value) {
        return withField(fb -> fb
                .withName(name)
                .withType(type)
                .withFlags(flags)
                .withInitialValue(value)
        );
    }

    public ClassBuilder withField(String descriptor, int flags, EncodedValue value) {
        return withField(fb -> fb
                .of(descriptor)
                .withFlags(flags)
                .withInitialValue(value)
        );
    }

    /**
     * {@code null} is treated as an empty collection.
     */
    public ClassBuilder withoutFields(Iterable<FieldDef> fields) {
        this.fields.removeAll(fields);
        return this;
    }

    /**
     * {@code null} is treated as an empty collection.
     */
    public ClassBuilder withoutFields(FieldDef... fields) {
        return withoutFields(Converter.toList(fields));
    }

    /**
     * {@code null} is treated as an empty collection.
     */
    public ClassBuilder setMethods(Iterable<MethodDef> methods) {
        if (!this.methods.isEmpty()) {
            methods = Converter.toList(methods);
            this.methods.clear();
        }
        this.methods.addAll(methods);
        return this;
    }

    /**
     * {@code null} is treated as an empty collection.
     */
    public ClassBuilder setMethods(MethodDef... methods) {
        return setMethods(Converter.toList(methods));
    }

    /**
     * {@code null} is treated as an empty collection.
     */
    public ClassBuilder withMethods(Iterable<MethodDef> methods) {
        this.methods.replaceAll(methods);
        return this;
    }

    /**
     * {@code null} is treated as an empty collection.
     */
    public ClassBuilder withMethods(MethodDef... methods) {
        return withMethods(Converter.toList(methods));
    }

    public ClassBuilder withMethod(Consumer<MethodBuilder> consumer) {
        return withMethods(MethodBuilder.build(consumer));
    }

    public ClassBuilder withMethodBody(String name, ProtoId proto,
                                       int flags, MethodImplementation code) {
        return withMethod(b -> b
                .withName(name)
                .withProto(proto)
                .withFlags(flags)
                .withCode(code)
        );
    }

    public ClassBuilder withMethodBody(String descriptor, int flags,
                                       MethodImplementation code) {
        return withMethod(b -> b
                .of(descriptor)
                .withFlags(flags)
                .withCode(code)
        );
    }

    public ClassBuilder withMethodBody(String name, ProtoId proto, int flags,
                                       int locals, Consumer<CodeBuilder> consumer) {
        return withMethod(b -> b
                .withName(name)
                .withProto(proto)
                .withFlags(flags)
                .withCode(locals, consumer)
        );
    }

    public ClassBuilder withMethodBody(String descriptor, int flags,
                                       int locals, Consumer<CodeBuilder> consumer) {
        return withMethod(b -> b
                .of(descriptor)
                .withFlags(flags)
                .withCode(locals, consumer)
        );
    }

    /**
     * {@code null} is treated as an empty collection.
     */
    public ClassBuilder withoutMethods(Iterable<MethodDef> methods) {
        this.methods.removeAll(methods);
        return this;
    }

    /**
     * {@code null} is treated as an empty collection.
     */
    public ClassBuilder withoutMethods(MethodDef... methods) {
        return withoutMethods(Converter.toList(methods));
    }
}
