package com.v7878.dex.util;

import com.v7878.collections.ArrayIndexedSet;
import com.v7878.collections.IndexedSet;
import com.v7878.dex.immutable.Annotation;
import com.v7878.dex.immutable.AnnotationElement;
import com.v7878.dex.immutable.FieldDef;
import com.v7878.dex.immutable.MethodDef;
import com.v7878.dex.immutable.ProtoId;
import com.v7878.dex.immutable.TryBlock;
import com.v7878.dex.immutable.TypeId;
import com.v7878.dex.immutable.bytecode.SwitchElement;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.function.BiConsumer;

public class MemberUtils {

    public static IndexedSet<FieldDef> getStaticFieldsSubset(IndexedSet<FieldDef> set) {
        return set.subSet(0, set.lowerBound(f -> f.isStatic() ? -1 : 1));
    }

    public static IndexedSet<FieldDef> getInstanceFieldsSubset(IndexedSet<FieldDef> set) {
        return set.subSet(set.lowerBound(f -> f.isStatic() ? -1 : 1), set.size());
    }

    public static IndexedSet<MethodDef> getDirectMethodsSubset(IndexedSet<MethodDef> set) {
        return set.subSet(0, set.lowerBound(m -> m.isDirect() ? -1 : 1));
    }

    public static IndexedSet<MethodDef> getVirtualMethodsSubset(IndexedSet<MethodDef> set) {
        return set.subSet(set.lowerBound(m -> m.isDirect() ? -1 : 1), set.size());
    }

    public static IndexedSet<FieldDef> mergeFields(List<FieldDef> static_, List<FieldDef> instance) {
        var out = new ArrayIndexedSet<FieldDef>(sizeOf(static_) + sizeOf(instance));
        if (static_ != null) for (var field : static_) {
            MemberUtils.addField(out, field);
        }
        if (instance != null) for (var field : instance) {
            MemberUtils.addField(out, field);
        }
        return out.freeze();
    }

    public static IndexedSet<MethodDef> mergeMethods(List<MethodDef> direct, List<MethodDef> virtual) {
        var out = new ArrayIndexedSet<MethodDef>(sizeOf(direct) + sizeOf(virtual));
        if (direct != null) for (var method : direct) {
            MemberUtils.addMethod(out, method);
        }
        if (virtual != null) for (var method : virtual) {
            MemberUtils.addMethod(out, method);
        }
        return out.freeze();
    }

    private static int sizeOf(List<?> list) {
        return list == null ? 0 : list.size();
    }

    public static FieldDef findField(IndexedSet<FieldDef> fields, boolean is_static,
                                     String name, TypeId type) {
        Objects.requireNonNull(name);
        Objects.requireNonNull(type);
        return fields.find(f -> {
            // static fields come first, as in compareTo
            int out = -Boolean.compare(f.isStatic(), is_static);
            if (out != 0) return out;
            out = f.getName().compareTo(name);
            if (out != 0) return out;
            return f.getType().compareTo(type);
        });
    }

    public static MethodDef findMethod(IndexedSet<MethodDef> methods, boolean is_direct,
                                       String name, ProtoId proto) {
        Objects.requireNonNull(name);
        Objects.requireNonNull(proto);
        var ret = proto.getReturnType();
        var params = proto.getParameterTypes();
        return methods.find(m -> {
            // direct methods come first, as in compareTo
            int out = -Boolean.compare(m.isDirect(), is_direct);
            if (out != 0) return out;
            out = m.getName().compareTo(name);
            if (out != 0) return out;
            out = m.getReturnType().compareTo(ret);
            if (out != 0) return out;
            var parameters = m.getParameters();
            int min = Math.min(parameters.size(), params.size());
            for (int i = 0; i < min; i++) {
                out = parameters.get(i).getType().compareTo(params.get(i));
                if (out != 0) return out;
            }
            return Integer.compare(parameters.size(), params.size());
        });
    }

    public static Annotation findAnnotation(IndexedSet<Annotation> annotations, TypeId type) {
        Objects.requireNonNull(type);
        return annotations.find(a -> a.getType().compareTo(type));
    }

    public static AnnotationElement findElement(IndexedSet<AnnotationElement> annotations, String name) {
        Objects.requireNonNull(name);
        return annotations.find(e -> e.getName().compareTo(name));
    }

    public static TryBlock findTryBlock(IndexedSet<TryBlock> blocks, int address) {
        Preconditions.checkCodeAddress(address);
        var floor = blocks.floor(b -> {
            int out = Integer.compare(b.getStartAddress(), address);
            if (out != 0) return out;
            // the probe has zero length, so every real block with the same
            // start sorts before it, the longest first as in compareTo
            return -Integer.compare(b.getUnitCount(), 0);
        });
        if (floor == null) return null;
        if (floor.getStartAddress() <= address
                && address < floor.getEndAddress()) {
            return floor;
        }
        return null;
    }

    public static void addAnnotationElement(IndexedSet<AnnotationElement> elements, AnnotationElement value) {
        if (!elements.append(value)) {
            throw duplicate(value);
        }
    }

    public static void addAnnotation(IndexedSet<Annotation> annotations, Annotation value) {
        if (!annotations.append(value)) {
            throw duplicate(value);
        }
    }

    public static void addMethod(IndexedSet<MethodDef> methods, MethodDef value) {
        if (!methods.append(value)) {
            throw duplicate(value);
        }
    }

    public static void addField(IndexedSet<FieldDef> fields, FieldDef value) {
        if (!fields.append(value)) {
            throw duplicate(value);
        }
    }

    public static void addTryBlock(IndexedSet<TryBlock> blocks, TryBlock value) {
        if (!blocks.append(value)) {
            throw duplicate(value);
        }
    }

    public static void addSwitchElement(IndexedSet<SwitchElement> elements, SwitchElement value) {
        if (!elements.append(value)) {
            throw duplicate(value);
        }
    }

    // The duplicate message of each member kind is constructed here and
    // nowhere else: the add* helpers and the toSet reporters both throw it
    private static IllegalArgumentException duplicate(AnnotationElement value) {
        return new IllegalArgumentException(String.format(
                "Duplicate annotation element with name %s", value.getName()));
    }

    private static IllegalArgumentException duplicate(Annotation value) {
        return new IllegalArgumentException(String.format(
                "Duplicate annotation with type %s", value.getType()));
    }

    private static IllegalArgumentException duplicate(MethodDef value) {
        return new IllegalArgumentException(String.format(
                "Duplicate method with signature %s", value.getName() + value.getProto()));
    }

    private static IllegalArgumentException duplicate(FieldDef value) {
        return new IllegalArgumentException(String.format(
                "Duplicate field with signature %s", value.getName() + ":" + value.getType()));
    }

    private static IllegalArgumentException duplicate(TryBlock value) {
        return new IllegalArgumentException(String.format(
                "Duplicate try block %s", value));
    }

    private static IllegalArgumentException duplicate(SwitchElement value) {
        return new IllegalArgumentException(
                "Duplicate switch key: " + value.getKey());
    }

    /**
     * Builds a frozen set, so a duplicate is rejected with a message that
     * names the second of the colliding pair.
     * <p>
     * An {@link ArrayIndexedSet} argument needs no duplicate check: a
     * frozen one is reused as is and a mutable one copied, since its
     * natural ordering already rejects duplicates. Any
     * other source is sorted and checked for adjacent {@code compareTo}
     * pairs, so a set with a custom comparator cannot hide one.
     */
    @SuppressWarnings("unchecked")
    private static <T extends Comparable<? super T>> IndexedSet<T> toSet(
            Iterable<T> values, BiConsumer<T, T> duplicateReporter) {
        if (values == null) {
            return IndexedSet.empty();
        }
        if (values instanceof ArrayIndexedSet<T> set) {
            return set.duplicate().freeze();
        }
        var list = new ArrayList<T>(
                values instanceof Collection<T> c ? c.size() : 0
        );
        for (var value : values) {
            list.add(Objects.requireNonNull(value));
        }
        Object[] array = list.toArray();
        Arrays.sort(array);
        for (int i = 1; i < array.length; i++) {
            T prev = (T) array[i - 1], cur = (T) array[i];
            if (prev.compareTo(cur) == 0) {
                duplicateReporter.accept(prev, cur);
            }
        }
        return ArrayIndexedSet.ofSorted(array);
    }

    public static IndexedSet<FieldDef> toFieldSet(Iterable<FieldDef> fields) {
        return toSet(fields, (prev, cur) -> {
            throw duplicate(cur);
        });
    }

    public static IndexedSet<MethodDef> toMethodSet(Iterable<MethodDef> methods) {
        return toSet(methods, (prev, cur) -> {
            throw duplicate(cur);
        });
    }

    public static IndexedSet<Annotation> toAnnotationSet(Iterable<Annotation> annotations) {
        return toSet(annotations, (prev, cur) -> {
            throw duplicate(cur);
        });
    }

    public static IndexedSet<AnnotationElement> toAnnotationElementSet(
            Iterable<AnnotationElement> elements) {
        return toSet(elements, (prev, cur) -> {
            throw duplicate(cur);
        });
    }

    public static IndexedSet<TryBlock> toTryBlockSet(Iterable<TryBlock> blocks) {
        return toSet(blocks, (prev, cur) -> {
            throw duplicate(cur);
        });
    }

    public static IndexedSet<SwitchElement> toSwitchElementSet(
            Iterable<SwitchElement> elements) {
        return toSet(elements, (prev, cur) -> {
            throw duplicate(cur);
        });
    }
}
