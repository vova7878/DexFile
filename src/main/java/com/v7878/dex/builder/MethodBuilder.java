package com.v7878.dex.builder;

import static com.v7878.dex.DexConstants.ACC_STATIC;

import com.v7878.collections.ArrayIndexedSet;
import com.v7878.collections.IndexedSet;
import com.v7878.dex.AccessFlag;
import com.v7878.dex.immutable.Annotation;
import com.v7878.dex.immutable.MethodDef;
import com.v7878.dex.immutable.MethodId;
import com.v7878.dex.immutable.MethodImplementation;
import com.v7878.dex.immutable.Parameter;
import com.v7878.dex.immutable.ProtoId;
import com.v7878.dex.immutable.TypeId;
import com.v7878.dex.util.Converter;
import com.v7878.dex.util.Preconditions;
import com.v7878.dex.util.ShortyUtils;

import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

public final class MethodBuilder {
    private String name;
    private TypeId return_type;
    // Note: non-final
    private List<Parameter> parameters;
    private int access_flags;
    private int hiddenapi_flags;
    private MethodImplementation implementation;
    private final ArrayIndexedSet<Annotation> annotations;

    public String getName() {
        return name;
    }

    public TypeId getReturnType() {
        return return_type;
    }

    public List<Parameter> getParameters() {
        return parameters;
    }

    public int getAccessFlags() {
        return access_flags;
    }

    public int getHiddenApiFlags() {
        return hiddenapi_flags;
    }

    public MethodImplementation getImplementation() {
        return implementation;
    }

    public IndexedSet<Annotation> getAnnotations() {
        return annotations;
    }

    private MethodBuilder() {
        this.annotations = new ArrayIndexedSet<>();
    }

    public static MethodBuilder newInstance() {
        return new MethodBuilder();
    }

    public MethodDef finish() {
        // Reported here instead of an NPE
        if (return_type == null) {
            throw new IllegalStateException(
                    "Method return type is not set");
        }
        if (name == null) {
            throw new IllegalStateException(
                    "Method name is not set");
        }
        return MethodDef.of(name, return_type, parameters, access_flags,
                hiddenapi_flags, implementation, annotations);
    }

    public static MethodDef build(Consumer<MethodBuilder> consumer) {
        var builder = new MethodBuilder();
        consumer.accept(builder);
        return builder.finish();
    }

    public MethodBuilder if_(boolean value, Consumer<MethodBuilder> true_branch,
                             Consumer<MethodBuilder> false_branch) {
        if (value) {
            true_branch.accept(this);
        } else {
            false_branch.accept(this);
        }
        return this;
    }

    public MethodBuilder if_(boolean value, Consumer<MethodBuilder> true_branch) {
        if (value) {
            true_branch.accept(this);
        }
        return this;
    }

    public MethodBuilder commit(Consumer<MethodBuilder> branch) {
        branch.accept(this);
        return this;
    }

    public MethodBuilder of(MethodDef def) {
        Objects.requireNonNull(def);
        return withName(def.getName())
                .withReturnType(def.getReturnType())
                .withParametersInternal(def.getParameters())
                .withFlags(def.getAccessFlags())
                .withHiddenApiFlags(def.getHiddenApiFlags())
                .withCode(def.getImplementation())
                .setAnnotations(def.getAnnotations());
    }

    public MethodBuilder of(MethodId id) {
        Objects.requireNonNull(id);
        return withName(id.getName())
                .withReturnType(id.getReturnType())
                .withParameterTypes(id.getParameterTypes());
    }

    public MethodBuilder of(String descriptor) {
        Objects.requireNonNull(descriptor);
        if (descriptor.contains("->")) {
            throw new IllegalArgumentException(
                    "Expected a method definition name(proto)ret, got a member reference: "
                            + descriptor);
        }
        int bracket = descriptor.lastIndexOf('(');
        if (bracket < 0) {
            throw new IllegalArgumentException(
                    "Not a method def descriptor: " + descriptor);
        }
        return withName(descriptor.substring(0, bracket))
                .withProto(ProtoId.of(descriptor.substring(bracket)));
    }

    public MethodBuilder withName(String name) {
        this.name = Objects.requireNonNull(name);
        return this;
    }

    public MethodBuilder withReturnType(TypeId type) {
        this.return_type = Objects.requireNonNull(type);
        return this;
    }

    public MethodBuilder withConstructorSignature() {
        return withName("<init>").withReturnType(TypeId.V);
    }

    public MethodBuilder withStaticConstructorSignature() {
        return withName("<clinit>").withReturnType(TypeId.V).withParameters();
    }

    // Note: parameters are set only as a whole, as a single collection
    private MethodBuilder withParametersInternal(List<Parameter> parameters) {
        this.parameters = parameters;
        return this;
    }

    /**
     * {@code null} is treated as an empty collection.
     */
    public MethodBuilder withParameters(Iterable<Parameter> parameters) {
        return withParametersInternal(Converter.toList(parameters));
    }

    /**
     * {@code null} is treated as an empty collection.
     */
    public MethodBuilder withParameters(Parameter... parameters) {
        return withParametersInternal(Converter.toList(parameters));
    }

    /**
     * {@code null} is treated as an empty collection.
     */
    public MethodBuilder withParameterTypes(Iterable<TypeId> parameters) {
        return withParametersInternal(Parameter.listOf(parameters));
    }

    /**
     * {@code null} is treated as an empty collection.
     */
    public MethodBuilder withParameterTypes(TypeId... parameters) {
        return withParametersInternal(Parameter.listOf(parameters));
    }

    public MethodBuilder withProto(ProtoId proto) {
        return withReturnType(proto.getReturnType())
                .withParameterTypes(proto.getParameterTypes());
    }

    public MethodBuilder withProto(String descriptor) {
        return withProto(ProtoId.of(descriptor));
    }

    /**
     * {@code null} is treated as an empty collection.
     */
    public MethodBuilder withProto(TypeId return_type, Iterable<TypeId> parameters) {
        return withProto(ProtoId.of(return_type, parameters));
    }

    /**
     * {@code null} is treated as an empty collection.
     */
    public MethodBuilder withProto(TypeId return_type, TypeId... parameters) {
        return withProto(ProtoId.of(return_type, parameters));
    }

    public MethodBuilder withFlags(int flags) {
        this.access_flags = Preconditions.checkMethodAccessFlags(flags);
        return this;
    }

    public MethodBuilder withFlags(AccessFlag... flags) {
        return withFlags(AccessFlag.combine(flags));
    }

    public MethodBuilder withHiddenApiFlags(int flags) {
        this.hiddenapi_flags = Preconditions.checkHiddenApiFlags(flags);
        return this;
    }

    public MethodBuilder withCode(MethodImplementation implementation) {
        this.implementation = implementation;
        return this;
    }

    public MethodBuilder withCode(int locals, Consumer<CodeBuilder> consumer) {
        // Reported here instead of an NPE
        if (parameters == null) {
            throw new IllegalStateException(
                    "Method parameters are not set");
        }
        int ins_size = ShortyUtils.getDefInputRegisterCount(parameters);
        return withCode(CodeBuilder.build(ins_size + locals, ins_size,
                (access_flags & ACC_STATIC) == 0, consumer));
    }

    /**
     * {@code null} is treated as an empty collection.
     */
    public MethodBuilder setAnnotations(Iterable<Annotation> annotations) {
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
    public MethodBuilder setAnnotations(Annotation... annotations) {
        return setAnnotations(Converter.toList(annotations));
    }

    /**
     * {@code null} is treated as an empty collection.
     */
    public MethodBuilder withAnnotations(Iterable<Annotation> annotations) {
        this.annotations.replaceAll(annotations);
        return this;
    }

    /**
     * {@code null} is treated as an empty collection.
     */
    public MethodBuilder withAnnotations(Annotation... annotations) {
        return withAnnotations(Converter.toList(annotations));
    }

    /**
     * {@code null} is treated as an empty collection.
     */
    public MethodBuilder withoutAnnotations(Iterable<Annotation> annotations) {
        this.annotations.removeAll(annotations);
        return this;
    }

    /**
     * {@code null} is treated as an empty collection.
     */
    public MethodBuilder withoutAnnotations(Annotation... annotations) {
        return withoutAnnotations(Converter.toList(annotations));
    }
}
