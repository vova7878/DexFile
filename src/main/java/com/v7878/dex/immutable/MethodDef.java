package com.v7878.dex.immutable;

import static com.v7878.dex.DexConstants.ACC_ABSTRACT;
import static com.v7878.dex.DexConstants.ACC_BRIDGE;
import static com.v7878.dex.DexConstants.ACC_CONSTRUCTOR;
import static com.v7878.dex.DexConstants.ACC_DIRECT_MASK;
import static com.v7878.dex.DexConstants.ACC_FINAL;
import static com.v7878.dex.DexConstants.ACC_NATIVE;
import static com.v7878.dex.DexConstants.ACC_STATIC;
import static com.v7878.dex.DexConstants.ACC_SYNCHRONIZED;

import com.v7878.collections.IndexedSet;
import com.v7878.dex.AccessFlag;
import com.v7878.dex.Internal;
import com.v7878.dex.util.CollectionUtils;
import com.v7878.dex.util.Converter;
import com.v7878.dex.util.MemberUtils;
import com.v7878.dex.util.Preconditions;
import com.v7878.dex.util.ShortyUtils;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

public final class MethodDef extends MemberDef implements Comparable<MethodDef> {
    private final String name;
    private final TypeId return_type;
    private final List<Parameter> parameters;
    private final int access_flags;
    private final int hiddenapi_flags;
    private final MethodImplementation implementation;
    private final IndexedSet<Annotation> annotations;

    private ProtoId proto; // not part of equals/hashCode/compareTo

    private MethodDef(
            String name, TypeId return_type, List<Parameter> parameters,
            int access_flags, int hiddenapi_flags, MethodImplementation implementation,
            IndexedSet<Annotation> annotations) {
        this.name = Objects.requireNonNull(name);
        this.return_type = Objects.requireNonNull(return_type);
        // The Parameter constructor has already rejected void
        this.parameters = Objects.requireNonNull(parameters);
        this.access_flags = access_flags;
        this.hiddenapi_flags = hiddenapi_flags;
        this.implementation = implementation; // may be null
        this.annotations = Objects.requireNonNull(annotations).freeze();
    }

    @Internal
    public static MethodDef unchecked(
            String name, TypeId return_type, List<Parameter> parameters,
            int access_flags, int hiddenapi_flags, MethodImplementation implementation,
            IndexedSet<Annotation> annotations) {
        return new MethodDef(name, return_type, parameters,
                access_flags, hiddenapi_flags, implementation, annotations);
    }

    @Internal
    public static MethodDef raw(
            String name, TypeId return_type, List<Parameter> parameters,
            int access_flags, int hiddenapi_flags, MethodImplementation implementation,
            IndexedSet<Annotation> annotations) {
        //noinspection DataFlowIssue
        access_flags = Preconditions.checkMethodAccessFlags(access_flags);
        //noinspection DataFlowIssue
        hiddenapi_flags = Preconditions.checkHiddenApiFlags(hiddenapi_flags);
        if ((access_flags & (ACC_ABSTRACT | ACC_NATIVE)) != 0) {
            if (implementation != null) {
                throw new IllegalArgumentException("Abstract or native methods should not have implementation");
            }
        } else {
            if (implementation == null) {
                throw new IllegalArgumentException("Implementation is null");
            }
            int ins = ShortyUtils.getDefInputRegisterCount(parameters, access_flags);
            int regs = implementation.getRegisterCount();
            if (regs < ins) {
                throw new IllegalArgumentException(String.format(
                        "Not enough registers for parameters. Required: %d, available: %d", ins, regs));
            }
        }
        // Android decides that a method is a constructor by either the 'constructor'
        // flag or one of the special names (<init> or <clinit>). The special name is
        // required, but the flag is optional.
        MemberId.checkName(name);
        switch (name) {
            case "<init>" -> {
                if ((access_flags & ACC_STATIC) != 0) {
                    throw new IllegalArgumentException(
                            "<init> must not have the 'static' flag");
                }
                if (!TypeId.V.equals(return_type)) {
                    throw new IllegalArgumentException("<init> must be void");
                }
                // Constructors must always have code
                if ((access_flags & (ACC_ABSTRACT | ACC_NATIVE)) != 0) {
                    throw new IllegalArgumentException(
                            "<init> must not be abstract or native");
                }
                // Everything outside the verifier's kInitAllowed whitelist:
                // private, protected, public, strictfp, varargs, synthetic
                if ((access_flags & (ACC_FINAL | ACC_SYNCHRONIZED | ACC_BRIDGE)) != 0) {
                    throw new IllegalArgumentException(String.format(
                            "<init> may not have flags: 0x%08X(%s)",
                            access_flags, AccessFlag.formatAccessFlagsForMethod(access_flags)));
                }
                access_flags |= ACC_CONSTRUCTOR;
            }
            case "<clinit>" -> {
                // Note: without the 'static' flag, dex035 treats <clinit> as a
                // regular non-static constructor. The model rejects that even
                // though Android allows it
                if ((access_flags & ACC_STATIC) == 0) {
                    throw new IllegalArgumentException(
                            "<clinit> must have the 'static' flag");
                }
                if (!(TypeId.V.equals(return_type) && parameters.isEmpty())) {
                    throw new IllegalArgumentException(
                            "<clinit> must have descriptor ()V");
                }
                // Constructors must always have code
                if ((access_flags & (ACC_ABSTRACT | ACC_NATIVE)) != 0) {
                    throw new IllegalArgumentException(
                            "<clinit> must not be abstract or native");
                }
                access_flags |= ACC_CONSTRUCTOR;
            }
            default -> {
                if ((access_flags & ACC_CONSTRUCTOR) != 0) {
                    throw new IllegalArgumentException(
                            "The constructor must be named <init> or <clinit>");
                }
            }
        }
        return new MethodDef(name, return_type, parameters,
                access_flags, hiddenapi_flags, implementation, annotations);
    }

    /**
     * {@code null} is treated as an empty collection.
     */
    public static MethodDef of(
            String name, TypeId return_type, Iterable<Parameter> parameters,
            int access_flags, int hiddenapi_flags, MethodImplementation implementation,
            Iterable<Annotation> annotations) {
        return raw(name, return_type, Converter.toList(parameters), access_flags,
                hiddenapi_flags, implementation, MemberUtils.toAnnotationSet(annotations));
    }

    @Override
    public String getName() {
        return name;
    }

    public TypeId getReturnType() {
        return return_type;
    }

    public List<Parameter> getParameters() {
        return parameters;
    }

    public List<TypeId> getParameterTypes() {
        return Converter.transformList(parameters, Parameter::getType);
    }

    public ProtoId getProto() {
        ProtoId out = proto;
        if (out == null) {
            proto = out = ProtoId.raw(return_type, getParameterTypes());
        }
        return out;
    }

    public ProtoId callProto(TypeId declaring_class) {
        Objects.requireNonNull(declaring_class);
        var proto = getProto();
        if ((access_flags & ACC_STATIC) == 0) {
            return proto.insertThis(declaring_class);
        }
        return proto;
    }

    public String computeShorty() {
        return getProto().computeShorty();
    }

    public String computeFullShorty() {
        String shorty = computeShorty();
        if ((access_flags & ACC_STATIC) != 0) return shorty;
        return shorty.charAt(0) + "L" + shorty.substring(1);
    }

    public int countInputRegisters() {
        return ShortyUtils.getDefInputRegisterCount(parameters);
    }

    public int countFullInputRegisters() {
        return ShortyUtils.getDefInputRegisterCount(parameters, access_flags);
    }

    @Override
    public int getAccessFlags() {
        return access_flags;
    }

    public boolean isConstructor() {
        return (getAccessFlags() & ACC_CONSTRUCTOR) != 0;
    }

    public boolean isInstanceInitializer() {
        var flags = ACC_CONSTRUCTOR | ACC_STATIC;
        return (getAccessFlags() & flags) == ACC_CONSTRUCTOR;
    }

    public boolean isClassInitializer() {
        var flags = ACC_CONSTRUCTOR | ACC_STATIC;
        return (getAccessFlags() & flags) == flags;
    }

    public boolean isDirect() {
        return (getAccessFlags() & ACC_DIRECT_MASK) != 0;
    }

    public boolean isVirtual() {
        return !isDirect();
    }

    @Override
    public int getHiddenApiFlags() {
        return hiddenapi_flags;
    }

    public MethodImplementation getImplementation() {
        return implementation;
    }

    @Override
    public IndexedSet<Annotation> getAnnotations() {
        return annotations;
    }

    @Override
    public int hashCode() {
        int h = 1;
        h = 31 * h + Objects.hashCode(getName());
        h = 31 * h + Integer.hashCode(getAccessFlags());
        h = 31 * h + Integer.hashCode(getHiddenApiFlags());
        h = 31 * h + Objects.hashCode(getReturnType());
        h = 31 * h + Objects.hashCode(getParameters());
        h = 31 * h + Objects.hashCode(getImplementation());
        h = 31 * h + Objects.hashCode(getAnnotations());
        return h;
    }

    @Override
    public boolean equals(Object obj) {
        if (obj == this) return true;
        return obj instanceof MethodDef other
                && getAccessFlags() == other.getAccessFlags()
                && getHiddenApiFlags() == other.getHiddenApiFlags()
                && Objects.equals(getName(), other.getName())
                && Objects.equals(getReturnType(), other.getReturnType())
                && Objects.equals(getParameters(), other.getParameters())
                && Objects.equals(getImplementation(), other.getImplementation())
                && CollectionUtils.setEquals(getAnnotations(), other.getAnnotations());
    }

    /**
     * Debug view, not part of the API contract.
     */
    @Override
    public String toString() {
        // TODO: replace with the smali printer
        return "MethodDef{flags=[" + AccessFlag.formatAccessFlagsForMethod(getAccessFlags())
                + "] name=" + getName()
                + " proto=" + getProto()
                + " hiddenapi=" + String.format(Locale.ROOT, "0x%08X", getHiddenApiFlags())
                + " annotations=" + getAnnotations().size()
                + "}";
    }

    @Override
    public int compareTo(MethodDef other) {
        if (other == this) return 0;
        // First direct methods, then virtual methods
        int out = -Boolean.compare(isDirect(), other.isDirect());
        if (out != 0) return out;
        out = CollectionUtils.compareNonNull(getName(), other.getName());
        if (out != 0) return out;
        out = CollectionUtils.compareNonNull(getReturnType(), other.getReturnType());
        if (out != 0) return out;
        return CollectionUtils.compareLexicographically(
                Comparator.comparing(Parameter::getType),
                getParameters(), other.getParameters());
    }
}
