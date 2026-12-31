package com.v7878.dex.builder;

import com.v7878.collections.ArrayIndexedSet;
import com.v7878.collections.IndexedSet;
import com.v7878.dex.AccessFlag;
import com.v7878.dex.immutable.Annotation;
import com.v7878.dex.immutable.FieldDef;
import com.v7878.dex.immutable.FieldId;
import com.v7878.dex.immutable.TypeId;
import com.v7878.dex.immutable.value.EncodedValue;
import com.v7878.dex.util.Converter;
import com.v7878.dex.util.Preconditions;

import java.util.Objects;
import java.util.function.Consumer;

public final class FieldBuilder {
    private String name;
    private TypeId type;
    private int access_flags;
    private int hiddenapi_flags;
    private EncodedValue initial_value;
    private final ArrayIndexedSet<Annotation> annotations;

    public String getName() {
        return name;
    }

    public TypeId getType() {
        return type;
    }

    public int getAccessFlags() {
        return access_flags;
    }

    public int getHiddenApiFlags() {
        return hiddenapi_flags;
    }

    public EncodedValue getInitialValue() {
        return initial_value;
    }

    public IndexedSet<Annotation> getAnnotations() {
        return annotations;
    }

    private FieldBuilder() {
        this.annotations = new ArrayIndexedSet<>();
    }

    public static FieldBuilder newInstance() {
        return new FieldBuilder();
    }

    public FieldDef finish() {
        return FieldDef.of(name, type, access_flags,
                hiddenapi_flags, initial_value, annotations);
    }

    public static FieldDef build(Consumer<FieldBuilder> consumer) {
        var builder = new FieldBuilder();
        consumer.accept(builder);
        return builder.finish();
    }

    public FieldBuilder if_(boolean value, Consumer<FieldBuilder> true_branch,
                            Consumer<FieldBuilder> false_branch) {
        if (value) {
            true_branch.accept(this);
        } else {
            false_branch.accept(this);
        }
        return this;
    }

    public FieldBuilder if_(boolean value, Consumer<FieldBuilder> true_branch) {
        if (value) {
            true_branch.accept(this);
        }
        return this;
    }

    public FieldBuilder commit(Consumer<FieldBuilder> branch) {
        branch.accept(this);
        return this;
    }

    public FieldBuilder of(FieldDef def) {
        Objects.requireNonNull(def);
        return withName(def.getName())
                .withType(def.getType())
                .withFlags(def.getAccessFlags())
                .withHiddenApiFlags(def.getHiddenApiFlags())
                .withInitialValue(def.getInitialValue())
                .setAnnotations(def.getAnnotations());
    }

    public FieldBuilder of(FieldId id) {
        Objects.requireNonNull(id);
        return withName(id.getName())
                .withType(id.getType());
    }

    public FieldBuilder of(String descriptor) {
        Objects.requireNonNull(descriptor);
        if (descriptor.contains("->")) {
            throw new IllegalArgumentException(
                    "Expected a field definition name:type, got a member reference: "
                            + descriptor);
        }
        int colon = descriptor.lastIndexOf(':');
        if (colon < 0) {
            throw new IllegalArgumentException(
                    "Not a field def descriptor: " + descriptor);
        }
        return withName(descriptor.substring(0, colon))
                .withType(TypeId.of(descriptor.substring(colon + 1)));
    }

    public FieldBuilder withName(String name) {
        this.name = Objects.requireNonNull(name);
        return this;
    }

    public FieldBuilder withType(TypeId type) {
        this.type = Objects.requireNonNull(type);
        return this;
    }

    public FieldBuilder withFlags(int flags) {
        this.access_flags = Preconditions.checkFieldAccessFlags(flags);
        return this;
    }

    public FieldBuilder withFlags(AccessFlag... flags) {
        return withFlags(AccessFlag.combine(flags));
    }

    public FieldBuilder withHiddenApiFlags(int flags) {
        this.hiddenapi_flags = Preconditions.checkHiddenApiFlags(flags);
        return this;
    }

    public FieldBuilder withInitialValue(EncodedValue value) {
        this.initial_value = value;
        return this;
    }

    /**
     * {@code null} is treated as an empty collection.
     */
    public FieldBuilder setAnnotations(Iterable<Annotation> annotations) {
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
    public FieldBuilder setAnnotations(Annotation... annotations) {
        return setAnnotations(Converter.toList(annotations));
    }

    /**
     * {@code null} is treated as an empty collection.
     */
    public FieldBuilder withAnnotations(Iterable<Annotation> annotations) {
        this.annotations.replaceAll(annotations);
        return this;
    }

    /**
     * {@code null} is treated as an empty collection.
     */
    public FieldBuilder withAnnotations(Annotation... annotations) {
        return withAnnotations(Converter.toList(annotations));
    }

    /**
     * {@code null} is treated as an empty collection.
     */
    public FieldBuilder withoutAnnotations(Iterable<Annotation> annotations) {
        this.annotations.removeAll(annotations);
        return this;
    }

    /**
     * {@code null} is treated as an empty collection.
     */
    public FieldBuilder withoutAnnotations(Annotation... annotations) {
        return withoutAnnotations(Converter.toList(annotations));
    }
}
