package com.v7878.dex.raw.legacy;

import static com.v7878.dex.DexConstants.NO_OFFSET;

import com.v7878.collections.IndexedSet;
import com.v7878.dex.DexVersion;
import com.v7878.dex.Opcode;
import com.v7878.dex.ReferenceType;
import com.v7878.dex.WriteOptions.RawFix;
import com.v7878.dex.WriteOptions.StringFix;
import com.v7878.dex.immutable.Annotation;
import com.v7878.dex.immutable.ClassDef;
import com.v7878.dex.immutable.CommonAnnotation;
import com.v7878.dex.immutable.Dex;
import com.v7878.dex.immutable.FieldDef;
import com.v7878.dex.immutable.FieldId;
import com.v7878.dex.immutable.MethodDef;
import com.v7878.dex.immutable.MethodId;
import com.v7878.dex.immutable.MethodImplementation;
import com.v7878.dex.immutable.Parameter;
import com.v7878.dex.immutable.TryBlock;
import com.v7878.dex.immutable.TypeId;
import com.v7878.dex.immutable.bytecode.Instruction;
import com.v7878.dex.immutable.bytecode.iface.DualReferenceInstruction;
import com.v7878.dex.immutable.bytecode.iface.SingleReferenceInstruction;
import com.v7878.dex.immutable.debug.DebugItem;
import com.v7878.dex.immutable.debug.SetFile;
import com.v7878.dex.immutable.debug.StartLocal;
import com.v7878.dex.immutable.value.EncodedAnnotation;
import com.v7878.dex.immutable.value.EncodedArray;
import com.v7878.dex.immutable.value.EncodedEnum;
import com.v7878.dex.immutable.value.EncodedMethodHandle;
import com.v7878.dex.immutable.value.EncodedMethodType;
import com.v7878.dex.immutable.value.EncodedString;
import com.v7878.dex.immutable.value.EncodedType;
import com.v7878.dex.immutable.value.EncodedValue;
import com.v7878.dex.raw.DebugInfo;
import com.v7878.dex.raw.DexCollector.StringIndexer;
import com.v7878.dex.raw.FixupRewriter;
import com.v7878.dex.util.Converter;
import com.v7878.dex.util.ShortyUtils;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;

/**
 * Pool collection for the {@code dex\n012} and {@code dex\n013}
 * writers. The two phases run around the constants-first string index
 * split: the first walk pools every string, type, member id and
 * constant-object mark the file needs, the string index is then final,
 * and the second walk builds the member containers of the 012/013
 * model so that instruction fixups already see the final string
 * indexes.
 *
 * <p>
 * The id model differs from the modern one: a member id carries the
 * descriptor strings of the field type or method prototype in place of
 * type and proto indexes, so field types and prototype components enter
 * the string pool only; a debug local carries its type as a descriptor
 * string; and the class source file is pooled for the code items of the
 * class's methods. Annotations are collected in full, because the two
 * formats write them. A call site, method handle or proto reference
 * anywhere in the model fails the collection at the point it is met:
 * no milestone format carries any of the three.
 */
public class Dex012Collector {
    private final DexVersion version;
    private final boolean debug;

    public final LinkedHashSet<String> strings;
    public final LinkedHashSet<String> constant_strings;
    public final LinkedHashSet<TypeId> types;
    public final LinkedHashSet<FieldId> fields;
    public final LinkedHashSet<MethodId> methods;

    public final List<ClassDef> classes;
    public final List<ClassContainer> class_defs;

    /**
     * One field of a class: its model value and its member id.
     */
    public record FieldContainer(FieldDef value, FieldId id) {
    }

    /**
     * One distinct code item: the implementation with its try blocks,
     * its debug info and the register counts the code item carries.
     * Equal implementations share one item.
     */
    public static final class CodeContainer {
        public final MethodImplementation value;
        public final DebugInfo debug_info;
        public final TryBlock[] tries;
        public final int ins;
        public final int outs;

        private final int hash;

        public CodeContainer(MethodImplementation value, DebugInfo debug_info,
                             TryBlock[] tries, int ins, int outs) {
            this.value = Objects.requireNonNull(value);
            this.debug_info = debug_info;
            this.tries = Objects.requireNonNull(tries);
            this.ins = ins;
            // 'outs' depends on the instructions, so it takes no part
            // in the equality of two code items
            this.outs = outs;

            int h = 1;
            h = 31 * h + Integer.hashCode(ins);
            h = 31 * h + Integer.hashCode(value.getRegisterCount());
            h = 31 * h + Objects.hashCode(value.getInstructions());
            h = 31 * h + Arrays.hashCode(tries);
            h = 31 * h + Objects.hashCode(debug_info);
            this.hash = h;
        }

        @Override
        public boolean equals(Object obj) {
            if (this == obj) return true;
            return obj instanceof CodeContainer other
                    // This check is needed to speed up comparison
                    && hash == other.hash
                    && ins == other.ins
                    && value.getRegisterCount() == other.value.getRegisterCount()
                    && Objects.equals(value.getInstructions(), other.value.getInstructions())
                    && Arrays.equals(tries, other.tries)
                    // This comparison is at the end because it should never fail
                    && Objects.equals(debug_info, other.debug_info);
        }

        @Override
        public int hashCode() {
            return hash;
        }
    }

    /**
     * One method of a class: its model value, its member id, its code
     * item, the throws type list its method item carries, and the
     * annotation set its directory entry holds - the canonical
     * {@code dalvik.annotation.Throws} leaves the set for the throws
     * list.
     */
    public record MethodContainer(MethodDef value, MethodId id,
                                  CodeContainer code, List<TypeId> throws_list,
                                  List<Annotation> annotations) {
    }

    /**
     * One class of the file: its model value and the uniform member
     * lists of the legacy class def, with one static value per static
     * field and the write-time offsets of the lists.
     */
    public static final class ClassContainer {
        public final ClassDef value;
        public final List<TypeId> interfaces;
        public final FieldContainer[] static_fields;
        public final EncodedValue[] static_values;
        public final FieldContainer[] instance_fields;
        public final MethodContainer[] direct_methods;
        public final MethodContainer[] virtual_methods;

        // Write-time offsets of the uniform member lists,
        // 0 when the list is absent
        public int static_fields_offset;
        public int instance_fields_offset;
        public int direct_methods_offset;
        public int virtual_methods_offset;

        public ClassContainer(ClassDef value, List<TypeId> interfaces,
                              FieldContainer[] static_fields,
                              EncodedValue[] static_values,
                              FieldContainer[] instance_fields,
                              MethodContainer[] direct_methods,
                              MethodContainer[] virtual_methods) {
            this.value = Objects.requireNonNull(value);
            this.interfaces = interfaces;
            this.static_fields = static_fields;
            this.static_values = static_values;
            this.instance_fields = instance_fields;
            this.direct_methods = direct_methods;
            this.virtual_methods = virtual_methods;

            this.static_fields_offset = NO_OFFSET;
            this.instance_fields_offset = NO_OFFSET;
            this.direct_methods_offset = NO_OFFSET;
            this.virtual_methods_offset = NO_OFFSET;
        }
    }

    public Dex012Collector(DexVersion version, boolean debug) {
        this.version = version;
        this.debug = debug;

        strings = new LinkedHashSet<>();
        constant_strings = new LinkedHashSet<>();
        types = new LinkedHashSet<>();
        fields = new LinkedHashSet<>();
        methods = new LinkedHashSet<>();

        classes = new ArrayList<>();
        class_defs = new ArrayList<>();
    }

    public void collectPools(Dex dex) {
        for (var clazz : dex.getClasses()) {
            classes.add(clazz);
            fillClassDef(clazz);
        }
    }

    public void collectContainers(StringIndexer indexer, StringFix string_fix,
                                  RawFix raw_fix) {
        for (var clazz : classes) {
            class_defs.add(toClassContainer(indexer, string_fix,
                    raw_fix, clazz));
        }
    }

    private void addString(String value) {
        strings.add(value);
    }

    private void addType(TypeId value) {
        if (types.add(value)) {
            addString(value.getDescriptor());
        }
    }

    private void addFieldId(FieldId value) {
        if (fields.add(value)) {
            addType(value.getDeclaringClass());
            addString(value.getName());
            addString(value.getType().getDescriptor());
        }
    }

    private void addMethodId(MethodId value) {
        if (methods.add(value)) {
            addType(value.getDeclaringClass());
            addString(value.getName());
            addString(value.getProto().getDescriptor());
        }
    }

    private ClassContainer toClassContainer(StringIndexer indexer,
                                            StringFix string_fix, RawFix raw_fix,
                                            ClassDef value) {
        var type = value.getType();
        var interfaces = value.getInterfaces();
        var static_fields = toFieldsArray(type, value.getStaticFields());
        var instance_fields = toFieldsArray(type, value.getInstanceFields());
        var direct_methods = toMethodsArray(indexer, string_fix, raw_fix,
                type, value.getDirectMethods());
        var virtual_methods = toMethodsArray(indexer, string_fix, raw_fix,
                type, value.getVirtualMethods());
        return new ClassContainer(value,
                interfaces.isEmpty() ? null : interfaces,
                static_fields, expandStaticValues(static_fields),
                instance_fields, direct_methods, virtual_methods);
    }


    private static FieldContainer[] toFieldsArray(
            TypeId declaring_class, IndexedSet<FieldDef> fields) {
        var out = new FieldContainer[fields.size()];
        int i = 0;
        for (var field : fields) {
            out[i++] = new FieldContainer(field, FieldId.of(
                    declaring_class, field.getName(), field.getType()));
        }
        return out;
    }

    private MethodContainer[] toMethodsArray(StringIndexer indexer,
                                             StringFix string_fix, RawFix raw_fix,
                                             TypeId declaring_class,
                                             IndexedSet<MethodDef> methods) {
        var out = new MethodContainer[methods.size()];
        int i = 0;
        for (var method : methods) {
            out[i++] = toMethodContainer(indexer, string_fix, raw_fix,
                    declaring_class, method);
        }
        return out;
    }

    private MethodContainer toMethodContainer(StringIndexer indexer,
                                              StringFix string_fix, RawFix raw_fix,
                                              TypeId declaring_class, MethodDef value) {
        var impl = value.getImplementation();
        if (impl != null) {
            impl = FixupRewriter.process(impl, indexer,
                    string_fix, raw_fix, debug, true);
        }
        var parameters = value.getParameters();
        var debug_info = (impl == null || !debug) ? null
                : toDebugInfo(parameters, impl.getDebugItems());
        var id = MethodId.of(declaring_class, value.getName(),
                value.getReturnType(), value.getParameterTypes());
        var code = impl == null ? null : new CodeContainer(impl, debug_info,
                impl.getTryBlocks().toArray(new TryBlock[0]),
                ShortyUtils.getInputRegisterCount(id.getParameterTypes(),
                        value.getAccessFlags()),
                ShortyUtils.getOutputRegisters(impl.getInstructions()));
        var annotations = value.getAnnotations();
        var throws_annotation = Dex007Collector
                .legacyThrowsAnnotation(value);
        List<TypeId> throws_list = null;
        List<Annotation> directory = null;
        if (throws_annotation == null) {
            if (!annotations.isEmpty()) {
                directory = Converter.toList(annotations);
            }
        } else {
            throws_list = Dex007Collector.throwsList(throws_annotation);
            var filtered = new ArrayList<Annotation>(annotations.size());
            for (var annotation : annotations) {
                if (!annotation.equals(throws_annotation)) {
                    filtered.add(annotation);
                }
            }
            if (!filtered.isEmpty()) {
                directory = List.copyOf(filtered);
            }
        }
        return new MethodContainer(value, id, code, throws_list, directory);
    }

    /**
     * The debug info of one method: the parameter names and the debug
     * items, or {@code null} when both are empty.
     */
    private static DebugInfo toDebugInfo(List<Parameter> parameters,
                                         List<DebugItem> items) {
        var names = Converter.transformList(parameters, Parameter::getName);
        if (items.isEmpty()) {
            boolean empty = true;
            for (int i = 0, n = names.size(); i < n; i++) {
                if (names.get(i) != null) {
                    empty = false;
                    break;
                }
            }
            if (empty) {
                return null;
            }
        }
        return new DebugInfo(names, items);
    }

    /**
     * One static value per static field in list order, with the model
     * default of the field's type filling a field without an initial
     * value.
     */
    private static EncodedValue[] expandStaticValues(FieldContainer[] fields) {
        var out = new EncodedValue[fields.length];
        for (int i = 0; i < fields.length; i++) {
            var value = fields[i].value().getInitialValue();
            out[i] = value == null
                    ? EncodedValue.defaultValue(fields[i].value().getType()) : value;
        }
        return out;
    }

    private void fillClassDef(ClassDef value) {
        addType(value.getType());
        var superclass = value.getSuperclass();
        if (superclass != null) addType(superclass);
        var interfaces = value.getInterfaces();
        for (int i = 0, n = interfaces.size(); i < n; i++) {
            addType(interfaces.get(i));
        }
        var source_file = value.getSourceFile();
        if (source_file != null) {
            // the code items of the class's methods carry the source
            addString(source_file);
        }
        for (var field : value.getFields()) {
            fillFieldDef(value.getType(), field);
        }
        for (var method : value.getMethods()) {
            fillMethodDef(value.getType(), method);
        }
        fillAnnotationSet(value.getAnnotations());
    }

    private void fillFieldDef(TypeId declaring_class, FieldDef value) {
        addFieldId(FieldId.of(declaring_class, value.getName(), value.getType()));
        var initial_value = value.getInitialValue();
        if (initial_value != null) fillEncodedValue(initial_value);
        fillAnnotationSet(value.getAnnotations());
    }

    private void fillMethodDef(TypeId declaring_class, MethodDef value) {
        addMethodId(MethodId.of(declaring_class, value.getName(),
                value.getReturnType(), value.getParameterTypes()));
        var impl = value.getImplementation();
        if (impl != null) {
            fillMethodImplementation(impl);
            if (debug) {
                for (var parameter : value.getParameters()) {
                    var name = parameter.getName();
                    if (name != null) addString(name);
                }
                var items = impl.getDebugItems();
                for (int i = 0, n = items.size(); i < n; i++) {
                    fillDebugItem(items.get(i));
                }
            }
        }
        for (var parameter : value.getParameters()) {
            fillAnnotationSet(parameter.getAnnotations());
        }
        fillAnnotationSet(value.getAnnotations());
    }

    private void fillMethodImplementation(MethodImplementation impl) {
        var instructions = impl.getInstructions();
        for (int i = 0, n = instructions.size(); i < n; i++) {
            fillInstruction(instructions.get(i));
        }
        for (var block : impl.getTryBlocks()) {
            for (var handler : block.getHandlers()) {
                addType(handler.getExceptionType());
            }
        }
    }

    private void fillInstruction(Instruction value) {
        var opcode = value.getOpcode();
        if (value instanceof SingleReferenceInstruction ref1) {
            collect(ref1.getReferenceType1(), ref1.getReference1(),
                    opcode == Opcode.CONST_STRING);
        }
        if (value instanceof DualReferenceInstruction ref2) {
            collect(ref2.getReferenceType2(), ref2.getReference2(), false);
        }
    }

    private void collect(ReferenceType type, Object value, boolean constant) {
        Objects.requireNonNull(value);
        switch (type) {
            case STRING -> {
                addString((String) value);
                if (constant) constant_strings.add((String) value);
            }
            case TYPE -> addType((TypeId) value);
            case FIELD -> addFieldId((FieldId) value);
            case METHOD -> addMethodId((MethodId) value);
            case PROTO -> throw new IllegalStateException("A model with proto"
                    + " references cannot be written to " + version);
            case CALLSITE -> throw new IllegalStateException("A model with call"
                    + " sites cannot be written to " + version);
            case METHOD_HANDLE -> throw new IllegalStateException("A model with"
                    + " method handles cannot be written to " + version);
            // No legacy instruction format carries the remaining reference
            // kinds: the opcode itself fails at write time
            case CLASS_DEF, RAW_INDEX -> {
            }
        }
    }

    private void fillDebugItem(DebugItem value) {
        if (value instanceof SetFile item) {
            var name = item.getName();
            if (name != null) addString(name);
        } else if (value instanceof StartLocal item) {
            var name = item.getName();
            if (name != null) addString(name);
            var type = item.getType();
            if (type != null) addString(type.getDescriptor());
        }
    }

    private void fillAnnotationSet(IndexedSet<Annotation> value) {
        for (var tmp : value) {
            fillCommonAnnotation(tmp);
        }
    }

    private void fillCommonAnnotation(CommonAnnotation value) {
        addType(value.getType());
        for (var element : value.getElements()) {
            addString(element.getName());
            fillEncodedValue(element.getValue());
        }
    }

    /**
     * Pools the strings, types and member ids of one encoded value. The
     * walk is flattened onto a queue, because array and sub-annotation
     * nesting depth is unbounded.
     */
    private void fillEncodedValue(EncodedValue value) {
        var queue = new ArrayDeque<EncodedValue>();
        queue.add(value);
        while (!queue.isEmpty()) {
            var current = queue.poll();
            if (current instanceof EncodedString string) {
                addString(string.getValue());
                constant_strings.add(string.getValue());
            } else if (current instanceof EncodedType type) {
                addType(type.getValue());
            } else if (current instanceof EncodedEnum enum_value) {
                addFieldId(enum_value.getValue());
            } else if (current instanceof EncodedMethodHandle) {
                throw new IllegalStateException("A model with method handles"
                        + " cannot be written to " + version);
            } else if (current instanceof EncodedMethodType) {
                throw new IllegalStateException("A model with proto references"
                        + " cannot be written to " + version);
            } else if (current instanceof EncodedAnnotation annotation) {
                addType(annotation.getType());
                for (var element : annotation.getElements()) {
                    addString(element.getName());
                    queue.add(element.getValue());
                }
            } else if (current instanceof EncodedArray array) {
                queue.addAll(array.getValue());
            }
        }
    }
}
