package com.v7878.dex.raw.legacy;

import static com.v7878.dex.DexConstants.LEGACY_VALUE_ANNOTATION;
import static com.v7878.dex.DexConstants.LEGACY_VALUE_ARRAY;
import static com.v7878.dex.DexConstants.LEGACY_VALUE_ENUM;
import static com.v7878.dex.DexConstants.LEGACY_VALUE_LITERAL;
import static com.v7878.dex.DexConstants.LEGACY_VALUE_LITERAL_BASE;
import static com.v7878.dex.DexConstants.LEGACY_VALUE_STRING;
import static com.v7878.dex.DexConstants.LEGACY_VALUE_TYPE;
import static com.v7878.dex.DexConstants.M4_DBG_ADVANCE_LINE;
import static com.v7878.dex.DexConstants.M4_DBG_ADVANCE_PC;
import static com.v7878.dex.DexConstants.M4_DBG_END_LOCAL;
import static com.v7878.dex.DexConstants.M4_DBG_END_SEQUENCE;
import static com.v7878.dex.DexConstants.M4_DBG_FIRST_SPECIAL;
import static com.v7878.dex.DexConstants.M4_DBG_LAST_SPECIAL;
import static com.v7878.dex.DexConstants.M4_DBG_LINE_BASE;
import static com.v7878.dex.DexConstants.M4_DBG_LINE_RANGE;
import static com.v7878.dex.DexConstants.M4_DBG_RESTART_LOCAL;
import static com.v7878.dex.DexConstants.M4_DBG_SET_EPILOGUE_BEGIN;
import static com.v7878.dex.DexConstants.M4_DBG_SET_PROLOGUE_END;
import static com.v7878.dex.DexConstants.M4_DBG_START_LOCAL;
import static com.v7878.dex.DexConstants.M5_DBG_ADVANCE_LINE;
import static com.v7878.dex.DexConstants.M5_DBG_ADVANCE_PC;
import static com.v7878.dex.DexConstants.M5_DBG_END_LOCAL;
import static com.v7878.dex.DexConstants.M5_DBG_END_SEQUENCE;
import static com.v7878.dex.DexConstants.M5_DBG_FIRST_SPECIAL;
import static com.v7878.dex.DexConstants.M5_DBG_LAST_SPECIAL;
import static com.v7878.dex.DexConstants.M5_DBG_LINE_BASE;
import static com.v7878.dex.DexConstants.M5_DBG_LINE_RANGE;
import static com.v7878.dex.DexConstants.M5_DBG_RESTART_LOCAL;
import static com.v7878.dex.DexConstants.M5_DBG_SET_EPILOGUE_BEGIN;
import static com.v7878.dex.DexConstants.M5_DBG_SET_PROLOGUE_END;
import static com.v7878.dex.DexConstants.M5_DBG_START_LOCAL;
import static com.v7878.dex.DexConstants.NO_INDEX;
import static com.v7878.dex.DexConstants.NO_OFFSET;
import static com.v7878.dex.DexOffsets.DATA_SECTION_ALIGNMENT;
import static com.v7878.dex.DexOffsets.M4_CLASS_DEF_SIZE;
import static com.v7878.dex.DexOffsets.M4_FIELD_ID_SIZE;
import static com.v7878.dex.DexOffsets.M4_INSTANCE_FIELD_DEF_ALIGNMENT;
import static com.v7878.dex.DexOffsets.M4_METHOD_ID_SIZE;
import static com.v7878.dex.DexOffsets.M4_STATIC_FIELD_DEF_ALIGNMENT;
import static com.v7878.dex.DexOffsets.M4_STRING_ID_SIZE;
import static com.v7878.dex.DexOffsets.TYPE_ID_SIZE;
import static com.v7878.dex.DexOffsets.headerSize;
import static com.v7878.dex.util.MathUtils.roundUp;

import com.v7878.collections.IndexedSet;
import com.v7878.dex.DexVersion;
import com.v7878.dex.WriteOptions;
import com.v7878.dex.immutable.Annotation;
import com.v7878.dex.immutable.AnnotationElement;
import com.v7878.dex.immutable.Dex;
import com.v7878.dex.immutable.FieldId;
import com.v7878.dex.immutable.MethodId;
import com.v7878.dex.immutable.TypeId;
import com.v7878.dex.immutable.debug.AdvancePC;
import com.v7878.dex.immutable.debug.DebugItem;
import com.v7878.dex.immutable.debug.EndLocal;
import com.v7878.dex.immutable.debug.LineNumber;
import com.v7878.dex.immutable.debug.RestartLocal;
import com.v7878.dex.immutable.debug.SetEpilogueBegin;
import com.v7878.dex.immutable.debug.SetFile;
import com.v7878.dex.immutable.debug.SetPrologueEnd;
import com.v7878.dex.immutable.debug.StartLocal;
import com.v7878.dex.immutable.value.EncodedAnnotation;
import com.v7878.dex.immutable.value.EncodedArray;
import com.v7878.dex.immutable.value.EncodedByte;
import com.v7878.dex.immutable.value.EncodedEnum;
import com.v7878.dex.immutable.value.EncodedInt;
import com.v7878.dex.immutable.value.EncodedLong;
import com.v7878.dex.immutable.value.EncodedShort;
import com.v7878.dex.immutable.value.EncodedString;
import com.v7878.dex.immutable.value.EncodedType;
import com.v7878.dex.immutable.value.EncodedValue;
import com.v7878.dex.io.ByteArrayIO;
import com.v7878.dex.io.RandomOutput;
import com.v7878.dex.raw.DebugInfo;
import com.v7878.dex.raw.InstructionWriter;
import com.v7878.dex.raw.WriterUtils;
import com.v7878.dex.raw.legacy.Dex012Collector.ClassContainer;
import com.v7878.dex.raw.legacy.Dex012Collector.CodeContainer;
import com.v7878.dex.raw.legacy.Dex012Collector.FieldContainer;
import com.v7878.dex.raw.legacy.Dex012Collector.MethodContainer;
import com.v7878.dex.util.CollectionUtils;
import com.v7878.dex.util.Converter;
import com.v7878.dex.util.EmptyArrays;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;

/**
 * The {@code dex\n012} and {@code dex\n013} emitter. The two versions
 * differ only in their magic and the debug state machine; everything
 * else - the 124-byte header, the id tables, the 36-byte class defs, the
 * uniform member lists, the 24-byte code items and the annotation chain
 * - is shared. The file is laid out as the main tables padded to an
 * 8-boundary, an 8-aligned {@code word_data} area with the type lists,
 * annotation structures, member lists, exception handler lists and code
 * items, a 4-aligned {@code codes} area with the instruction arrays,
 * byte-aligned {@code string_data} and byte-aligned {@code byte_data}
 * with the debug streams and the annotation items. The data areas are
 * emitted first, every forward offset is patched from what was written,
 * and the main tables, the header and the checksums follow.
 */
public final class Dex012Writer extends LegacyDexWriter {

    // The largest line delta one special opcode can carry; clamping to
    // the first special instead would narrow the m4 machine, whose
    // first special sits below this bound
    private static final int DBG_MAX_LINE_DIFF =
            M4_DBG_LINE_BASE + M4_DBG_LINE_RANGE - 1;

    // The uniform-list alignment of every word_data item whose elements
    // are 4-byte aligned
    private static final int MEMBER_LIST_ALIGNMENT = M4_INSTANCE_FIELD_DEF_ALIGNMENT;

    private static final Integer NO_OFFSET_I = NO_OFFSET;

    /**
     * The encoded annotation item of one distinct annotation.
     */
    private static final class AnnotationData {
        final byte[] data;
        int offset = -1;

        AnnotationData(byte[] data) {
            this.data = data;
        }
    }

    /**
     * One annotation set: its key, the offset it was written at, and the
     * patch positions of its entries, which point at the byte_data
     * annotation items placed after the set.
     */
    private static final class AnnotationSetData {
        final List<Annotation> key;
        final int[] entry_fields;
        int offset = -1;

        AnnotationSetData(List<Annotation> key) {
            this.key = key;
            this.entry_fields = new int[key.size()];
        }
    }

    /**
     * The identity of one annotations directory: a class with member
     * annotations is named by its type, while a directory with only
     * class annotations is shared by every class with the same set.
     */
    private record DirectoryKey(TypeId declaring_class,
                                IndexedSet<Annotation> class_set) {
    }

    /**
     * One annotations directory and the uniform member lists it points
     * at, in the model member order of the declaring class. Directories
     * with only class annotations have no declaring class, so identical
     * ones share a single item across classes.
     */
    private static final class DirectoryData {
        final List<Annotation> class_set;
        final List<FieldId> field_ids;
        final List<List<Annotation>> field_sets;
        final List<MethodId> method_ids;
        final List<List<Annotation>> method_sets;
        final List<MethodId> parameter_ids;
        final List<List<List<Annotation>>> parameter_lists;

        int offset = -1;
        int field_list_offset = NO_OFFSET;
        int method_list_offset = NO_OFFSET;
        int parameter_list_offset = NO_OFFSET;

        DirectoryData(List<Annotation> class_set,
                      List<FieldId> field_ids, List<List<Annotation>> field_sets,
                      List<MethodId> method_ids, List<List<Annotation>> method_sets,
                      List<MethodId> parameter_ids,
                      List<List<List<Annotation>>> parameter_lists) {
            this.class_set = class_set;
            this.field_ids = field_ids;
            this.field_sets = field_sets;
            this.method_ids = method_ids;
            this.method_sets = method_sets;
            this.parameter_ids = parameter_ids;
            this.parameter_lists = parameter_lists;
        }
    }

    // One queued piece of an annotation item: a value to encode, or an
    // element name to write before the value that follows it
    private record ValueWork(EncodedValue value) {
    }

    private record NameWork(String name) {
    }

    /**
     * One distinct code item: its container, the source file index its
     * code item carries, and the write-time offsets of the code item and
     * of the items it points at.
     */
    private static final class CodeEntry {
        final CodeContainer container;
        final int source_file_idx;
        DebugInfo stream;
        int synthetic_params;
        int offset = -1;
        int insns_field = -1;
        int debug_field = -1;
        int insns_offset = -1;
        int exceptions_offset = NO_OFFSET;

        CodeEntry(CodeContainer container, int source_file_idx) {
            this.container = container;
            this.source_file_idx = source_file_idx;
        }
    }

    private record CodeKey(CodeContainer container, int source_file_idx) {
    }

    private final ClassContainer[] class_defs;
    private final LinkedHashMap<DebugInfo, Integer> debug_infos;
    private final LinkedHashMap<DebugInfo, byte[]> debug_streams;
    private final DirectoryData[] directories;

    private final LinkedHashMap<Annotation, AnnotationData> annotations;
    private final LinkedHashMap<List<Annotation>, AnnotationSetData> annotation_sets;
    private final LinkedHashMap<List<List<Annotation>>, Integer> annotation_set_lists;
    private final LinkedHashMap<DirectoryKey, DirectoryData> annotation_directories;

    private final LinkedHashMap<CodeKey, CodeEntry> code_entries;
    // The file positions of the code_off fields of the method items and
    // the code key of each method, patched once the code items are placed
    private final IdentityHashMap<MethodContainer, Integer> code_off_fields;
    private final IdentityHashMap<MethodContainer, CodeKey> method_codes;

    private int file_size;

    private int string_ids_off;
    private int type_ids_off;
    private int field_ids_off;
    private int method_ids_off;
    private int class_defs_off;

    private int word_data_start;
    private int word_data_size;
    private int codes_start;
    private int codes_size;
    private int string_data_start;
    private int string_data_size;
    private int byte_data_start;
    private int byte_data_size;

    public static byte[] write(WriteOptions options, Dex dex) {
        var writer = new Dex012Writer(options, dex);
        writer.emit();
        return writer.out.toByteArray();
    }

    private Dex012Writer(WriteOptions options, Dex dex) {
        super(options, dex.getClasses().size());
        if (version != DexVersion.DEX012 && version != DexVersion.DEX013) {
            throw new IllegalArgumentException(
                    "Unsupported dex version: " + version);
        }

        // The pool walk runs before the index is built, so the member
        // containers run their instruction fixups against the final
        // string index
        var collector = new Dex012Collector(
                version, options.hasDebugInfo());
        collector.collectPools(dex);
        buildStringIndex(collector.strings, collector.constant_strings);
        collector.collectContainers(this, options.getStringFix(),
                options.getRawFix());

        type_index = CollectionUtils.sortedIndexMap(collector.types,
                EmptyArrays.TYPE_ID);
        field_index = CollectionUtils.sortedIndexMap(collector.fields,
                EmptyArrays.FIELD_ID);
        method_index = CollectionUtils.sortedIndexMap(collector.methods,
                EmptyArrays.METHOD_ID);

        class_defs = options.isClassSorting()
                ? WriterUtils.sort(collector.class_defs, def -> def.value)
                .toArray(new ClassContainer[0])
                : collector.class_defs.toArray(new ClassContainer[0]);
        type_lists = new LinkedHashMap<>();
        debug_infos = new LinkedHashMap<>();
        annotations = new LinkedHashMap<>();
        annotation_sets = new LinkedHashMap<>();
        annotation_set_lists = new LinkedHashMap<>();
        annotation_directories = new LinkedHashMap<>();

        directories = new DirectoryData[class_defs.length];
        for (int i = 0; i < class_defs.length; i++) {
            var def = class_defs[i];
            if (def.interfaces != null) {
                type_lists.putIfAbsent(def.interfaces, NO_OFFSET_I);
            }
            directories[i] = buildDirectory(def);
        }

        debug_streams = new LinkedHashMap<>();
        code_entries = new LinkedHashMap<>();
        method_codes = new IdentityHashMap<>();
        for (var def : collector.class_defs) {
            for (var method : def.direct_methods) {
                registerMethodCode(def, method);
            }
            for (var method : def.virtual_methods) {
                registerMethodCode(def, method);
            }
        }
        for (var entry : code_entries.values()) {
            if (entry.stream != null || entry.source_file_idx == NO_INDEX
                    || !options.hasDebugInfo()) {
                continue;
            }
            // Every source-bearing code item of the era carries a debug
            // stream, so a source on a debug-less method gets a minimal
            // one, sized for the largest parameter list of the methods
            // sharing the item: without it the reader would drop the
            // source, because it reaches the file name through the
            // stream
            var names = new ArrayList<String>(Collections.nCopies(
                    entry.synthetic_params, null));
            var synthetic = new DebugInfo(names, List.of());
            entry.stream = synthetic;
            debug_infos.putIfAbsent(synthetic, NO_OFFSET_I);
        }
        for (var info : debug_infos.keySet()) {
            debug_streams.put(info, encodeDebugInfo(info));
        }
        code_off_fields = new IdentityHashMap<>();
    }

    @Override
    public int getClassDefIndex(TypeId value) {
        Objects.requireNonNull(value);
        var defs = class_defs;
        for (int i = 0; i < defs.length; i++) {
            var type = defs[i].value.getType();
            if (value.equals(type)) {
                return i;
            }
        }
        throw new IllegalArgumentException(
                "Unable to find class def \"" + value + "\"");
    }

    // ---- structure building ----

    private DirectoryData buildDirectory(ClassContainer def) {
        var value = def.value;

        var class_set = value.getAnnotations();
        List<Annotation> class_key = class_set.isEmpty() ? null
                : internAnnotationSet(class_set);

        var field_ids = new ArrayList<FieldId>();
        var field_keys = new ArrayList<List<Annotation>>();
        collectFieldSets(def.static_fields, field_ids, field_keys);
        collectFieldSets(def.instance_fields, field_ids, field_keys);

        var method_ids = new ArrayList<MethodId>();
        var method_keys = new ArrayList<List<Annotation>>();
        var parameter_ids = new ArrayList<MethodId>();
        var parameter_keys = new ArrayList<List<List<Annotation>>>();
        collectMethodSets(def.direct_methods, method_ids, method_keys,
                parameter_ids, parameter_keys);
        collectMethodSets(def.virtual_methods, method_ids, method_keys,
                parameter_ids, parameter_keys);

        if (class_key == null && field_ids.isEmpty() && method_ids.isEmpty()
                && parameter_ids.isEmpty()) {
            return null;
        }
        var key = new DirectoryKey(
                field_ids.isEmpty() && method_ids.isEmpty()
                        && parameter_ids.isEmpty() ? null : value.getType(),
                class_key == null ? null : class_set);
        var existing = annotation_directories.get(key);
        if (existing != null) {
            return existing;
        }
        var data = new DirectoryData(class_key, field_ids, field_keys,
                method_ids, method_keys, parameter_ids, parameter_keys);
        annotation_directories.put(key, data);
        return data;
    }

    private void collectFieldSets(FieldContainer[] fields,
                                  List<FieldId> ids, List<List<Annotation>> keys) {
        for (var field : fields) {
            var set = field.value().getAnnotations();
            if (set.isEmpty()) continue;
            ids.add(field.id());
            keys.add(internAnnotationSet(set));
        }
    }

    /**
     * Collects the annotation sets of the methods of one class: the
     * directory set of every method whose canonical
     * {@code dalvik.annotation.Throws} is already extracted into the
     * throws type list of its method item, and the parameter set-ref
     * lists with one entry per parameter and no entry for a parameter
     * without annotations.
     */
    private void collectMethodSets(MethodContainer[] methods,
                                   List<MethodId> method_ids, List<List<Annotation>> method_keys,
                                   List<MethodId> parameter_ids,
                                   List<List<List<Annotation>>> parameter_keys) {
        for (var method : methods) {
            var throws_list = method.throws_list();
            if (throws_list != null) {
                type_lists.putIfAbsent(throws_list, NO_OFFSET_I);
            }
            var annotations = method.annotations();
            if (annotations != null) {
                method_ids.add(method.id());
                method_keys.add(internAnnotationList(annotations));
            }
            var value = method.value();
            var parameters = value.getParameters();
            List<List<Annotation>> parameter_list = null;
            for (int i = 0, n = parameters.size(); i < n; i++) {
                var set = parameters.get(i).getAnnotations();
                if (set.isEmpty()) continue;
                if (parameter_list == null) {
                    parameter_list = new ArrayList<>(
                            Collections.nCopies(n, null));
                }
                parameter_list.set(i, internAnnotationSet(set));
            }
            if (parameter_list != null) {
                parameter_ids.add(method.id());
                parameter_keys.add(internAnnotationSetList(parameter_list));
            }
        }
    }

    /**
     * Interns one annotation set: the set's elements in their natural
     * order become the key, and every distinct annotation of the set
     * interns its encoded item.
     */
    private List<Annotation> internAnnotationSet(IndexedSet<Annotation> set) {
        return internAnnotationList(Converter.toList(set));
    }

    private List<Annotation> internAnnotationList(List<Annotation> key) {
        var existing = annotation_sets.get(key);
        if (existing == null) {
            annotation_sets.put(key, new AnnotationSetData(key));
            for (var annotation : key) {
                internAnnotationItem(annotation);
            }
        }
        return key;
    }

    private void internAnnotationItem(Annotation annotation) {
        if (annotations.containsKey(annotation)) return;
        annotations.put(annotation, new AnnotationData(
                encodeAnnotationItem(annotation)));
    }

    private List<List<Annotation>> internAnnotationSetList(
            List<List<Annotation>> list) {
        annotation_set_lists.putIfAbsent(list, NO_OFFSET_I);
        return Collections.unmodifiableList(list);
    }

    /**
     * The code key of one method: its code container paired with the
     * source file index its code item carries - the name of a leading
     * SetFile of the method's debug info, else the class's source file.
     * An abstract or native method has no code item.
     */
    private void registerMethodCode(ClassContainer def, MethodContainer method) {
        var code = method.code();
        if (code == null) return;
        int source_file_idx = NO_INDEX;
        var debug_info = code.debug_info;
        if (debug_info != null && !debug_info.items().isEmpty()
                && debug_info.items().get(0) instanceof SetFile head
                && head.getName() != null) {
            source_file_idx = getStringIndex(head.getName());
        } else {
            var source_file = def.value.getSourceFile();
            if (source_file != null) source_file_idx = getStringIndex(source_file);
        }
        var key = new CodeKey(code, source_file_idx);
        method_codes.put(method, key);
        var entry = code_entries.computeIfAbsent(key,
                k -> new CodeEntry(k.container, k.source_file_idx));
        if (entry.stream != null) return;
        if (debug_info != null) {
            entry.stream = debug_info;
            debug_infos.putIfAbsent(debug_info, NO_OFFSET_I);
        } else if (source_file_idx != NO_INDEX && options.hasDebugInfo()) {
            entry.synthetic_params = Math.max(entry.synthetic_params,
                    method.value().getParameterTypes().size());
        }
    }

    // ---- write ----

    private void emit() {
        // The main tables are fixed-size records, so their span is
        // arithmetic; every data area offset comes from the emission
        string_ids_off = headerSize(version);
        type_ids_off = string_ids_off + string_index.size() * M4_STRING_ID_SIZE;
        field_ids_off = type_ids_off + type_index.size() * TYPE_ID_SIZE;
        method_ids_off = field_ids_off + field_index.size() * M4_FIELD_ID_SIZE;
        class_defs_off = method_ids_off + method_index.size() * M4_METHOD_ID_SIZE;
        int main_end = class_defs_off + class_defs.length * M4_CLASS_DEF_SIZE;

        word_data_start = roundUp(main_end, DATA_SECTION_ALIGNMENT);
        int cursor = word_data_start;
        if (hasWordDataItems()) {
            out.position(cursor);
            writeWordData();
            cursor = out.position();
        }
        word_data_size = cursor - word_data_start;

        codes_start = cursor;
        if (!code_entries.isEmpty()) {
            out.position(cursor);
            writeCodesArea();
            cursor = out.position();
        }
        codes_size = cursor - codes_start;

        string_data_start = cursor;
        if (!string_index.isEmpty()) {
            out.position(cursor);
            writeStringDataItems();
            cursor = out.position();
        }
        string_data_size = cursor - string_data_start;

        byte_data_start = cursor;
        if (!debug_infos.isEmpty() || !annotations.isEmpty()) {
            out.position(cursor);
            writeByteDataArea();
            cursor = out.position();
        }
        byte_data_size = cursor - byte_data_start;

        // An empty file ends at the tables: no area positions the buffer
        // past them
        file_size = cursor > word_data_start ? cursor : main_end;

        patchForwardOffsets();
        writeMainTables();
        writeHeader();
        writeChecksums(file_size);
    }

    private boolean hasWordDataItems() {
        if (!type_lists.isEmpty() || !annotation_sets.isEmpty()
                || !annotation_set_lists.isEmpty()
                || !annotation_directories.isEmpty()
                || !code_entries.isEmpty()) {
            return true;
        }
        for (var def : class_defs) {
            if (def.static_fields.length != 0 || def.instance_fields.length != 0
                    || def.direct_methods.length != 0
                    || def.virtual_methods.length != 0) {
                return true;
            }
        }
        return false;
    }

    private void writeWordData() {
        for (var entry : type_lists.entrySet()) {
            writeTypeList(entry);
        }
        writeAnnotationSets();
        writeAnnotationSetLists();
        for (var data : annotation_directories.values()) {
            writeDirectoryFieldList(data);
            writeDirectoryMethodList(data);
            writeDirectoryParameterList(data);
            writeDirectory(data);
        }
        for (var def : class_defs) {
            writeStaticFieldList(def);
            writeInstanceFieldList(def);
            def.direct_methods_offset = writeMethodList(def.direct_methods);
            def.virtual_methods_offset = writeMethodList(def.virtual_methods);
        }
        for (var entry : code_entries.values()) {
            if (entry.container.tries.length == 0) continue;
            entry.exceptions_offset = writeExceptionHandlerList(entry.container.tries);
        }
        writeCodeItems();
    }

    /**
     * Writes the annotation sets of the file. The entries point at the
     * annotation items of the byte_data area, which follows later, so
     * each entry slot records its position and is patched once the items
     * are placed.
     */
    private void writeAnnotationSets() {
        for (var data : annotation_sets.values()) {
            out.alignPosition(MEMBER_LIST_ALIGNMENT);
            data.offset = out.position();
            out.writeInt(data.key.size());
            for (int i = 0; i < data.entry_fields.length; i++) {
                data.entry_fields[i] = out.position();
                out.writeInt(NO_OFFSET);
            }
        }
    }

    private void writeAnnotationSetLists() {
        for (var entry : annotation_set_lists.entrySet()) {
            out.alignPosition(MEMBER_LIST_ALIGNMENT);
            entry.setValue(out.position());
            var value = entry.getKey();
            out.writeInt(value.size());
            for (var set : value) {
                out.writeInt(set == null ? NO_OFFSET
                        : annotation_sets.get(set).offset);
            }
        }
    }

    private void writeDirectoryFieldList(DirectoryData data) {
        if (data.field_ids.isEmpty()) return;
        out.alignPosition(MEMBER_LIST_ALIGNMENT);
        data.field_list_offset = out.position();
        out.writeInt(data.field_ids.size());
        for (int i = 0; i < data.field_ids.size(); i++) {
            out.writeInt(getFieldIndex(data.field_ids.get(i)));
            out.writeInt(annotation_sets.get(data.field_sets.get(i)).offset);
        }
    }

    private void writeDirectoryMethodList(DirectoryData data) {
        if (data.method_ids.isEmpty()) return;
        out.alignPosition(MEMBER_LIST_ALIGNMENT);
        data.method_list_offset = out.position();
        out.writeInt(data.method_ids.size());
        for (int i = 0; i < data.method_ids.size(); i++) {
            out.writeInt(getMethodIndex(data.method_ids.get(i)));
            out.writeInt(annotation_sets.get(data.method_sets.get(i)).offset);
        }
    }

    private void writeDirectoryParameterList(DirectoryData data) {
        if (data.parameter_ids.isEmpty()) return;
        out.alignPosition(MEMBER_LIST_ALIGNMENT);
        data.parameter_list_offset = out.position();
        out.writeInt(data.parameter_ids.size());
        for (int i = 0; i < data.parameter_ids.size(); i++) {
            out.writeInt(getMethodIndex(data.parameter_ids.get(i)));
            out.writeInt(annotation_set_lists.get(data.parameter_lists.get(i)));
        }
    }

    private void writeDirectory(DirectoryData data) {
        out.alignPosition(MEMBER_LIST_ALIGNMENT);
        data.offset = out.position();
        out.writeInt(data.class_set == null ? NO_OFFSET
                : annotation_sets.get(data.class_set).offset);
        out.writeInt(data.field_list_offset);
        out.writeInt(data.method_list_offset);
        out.writeInt(data.parameter_list_offset);
    }

    private void writeStaticFieldList(ClassContainer def) {
        var fields = def.static_fields;
        if (fields.length == 0) {
            def.static_fields_offset = NO_OFFSET;
            return;
        }
        var values = def.static_values;
        out.alignPosition(M4_STATIC_FIELD_DEF_ALIGNMENT);
        def.static_fields_offset = out.position();
        out.writeInt(fields.length);
        out.writeInt(0);
        for (int i = 0; i < fields.length; i++) {
            writeStaticFieldItem(fields[i].id(), fields[i].value(), values[i]);
        }
    }

    private void writeInstanceFieldList(ClassContainer def) {
        var fields = def.instance_fields;
        def.instance_fields_offset = NO_OFFSET;
        if (fields.length == 0) {
            return;
        }
        out.alignPosition(M4_INSTANCE_FIELD_DEF_ALIGNMENT);
        def.instance_fields_offset = out.position();
        out.writeInt(fields.length);
        for (var field : fields) {
            out.writeInt(getFieldIndex(field.id()));
            out.writeInt(field.value().getAccessFlags());
        }
    }

    private int writeMethodList(MethodContainer[] methods) {
        if (methods.length == 0) {
            return NO_OFFSET;
        }
        out.alignPosition(MEMBER_LIST_ALIGNMENT);
        int start = out.position();
        out.writeInt(methods.length);
        for (var method : methods) {
            out.writeInt(getMethodIndex(method.id()));
            out.writeInt(method.value().getAccessFlags());
            var throws_list = method.throws_list();
            out.writeInt(throws_list == null ? NO_OFFSET
                    : getTypeListOffset(throws_list));
            if (method.code() == null) {
                out.writeInt(NO_OFFSET);
            } else {
                // The code items are placed after the member lists, so
                // the field is patched once they are
                code_off_fields.put(method, out.position());
                out.writeInt(NO_OFFSET);
            }
        }
        return start;
    }

    private void writeCodeItems() {
        for (var entry : code_entries.values()) {
            var container = entry.container;
            WriterUtils.checkCodeItemUShort("registers_size",
                    container.value.getRegisterCount());
            WriterUtils.checkCodeItemUShort("ins_size", container.ins);
            WriterUtils.checkCodeItemUShort("outs_size", container.outs);
            out.alignPosition(MEMBER_LIST_ALIGNMENT);
            entry.offset = out.position();
            out.writeShort(container.value.getRegisterCount());
            out.writeShort(container.ins);
            out.writeShort(container.outs);
            out.writeShort(0); // unused
            out.writeInt(entry.source_file_idx);
            entry.insns_field = out.position();
            out.writeInt(NO_OFFSET); // insns_off, patched
            out.writeInt(entry.exceptions_offset);
            entry.debug_field = out.position();
            out.writeInt(NO_OFFSET); // debug_info_off, patched
        }
    }

    private void writeCodesArea() {
        for (var entry : code_entries.values()) {
            var insns = entry.container.value.getInstructions();
            out.alignPosition(MEMBER_LIST_ALIGNMENT);
            entry.insns_offset = out.position();
            int insns_count = WriterUtils.countCodeUnits(insns);
            insns_count = insns_count < 0 ? ~insns_count : insns_count;
            out.writeInt(insns_count);
            int insns_start = out.position();
            for (var tmp : insns) {
                InstructionWriter.writeInstruction(tmp, this, out);
            }
            assert out.position() - insns_start == insns_count * 2 : String.format(
                    "Calculated instructions size(%s) != written bytes(%s)",
                    insns_count * 2, out.position() - insns_start);
            // an odd unit count is padded so the next item stays aligned
            if ((insns_count & 1) != 0) {
                out.writeShort(0);
            }
        }
    }

    private void writeByteDataArea() {
        for (var entry : debug_infos.entrySet()) {
            entry.setValue(out.position());
            out.writeByteArray(debug_streams.get(entry.getKey()));
        }
        for (var data : annotations.values()) {
            data.offset = out.position();
            out.writeByteArray(data.data);
        }
    }

    /**
     * Fills the offsets that point at items placed after their carrier:
     * the annotation set entries at the byte_data annotation items, the
     * method items at the code items, and the code items at the
     * instruction arrays and debug streams.
     */
    private void patchForwardOffsets() {
        var fix = out.duplicate();
        for (var set : annotation_sets.values()) {
            for (int i = 0; i < set.key.size(); i++) {
                fix.position(set.entry_fields[i]);
                fix.writeInt(annotations.get(set.key.get(i)).offset);
            }
        }
        for (var field : code_off_fields.entrySet()) {
            int offset = code_entries.get(
                    method_codes.get(field.getKey())).offset;
            assert offset > 0;
            fix.position(field.getValue());
            fix.writeInt(offset);
        }
        for (var entry : code_entries.values()) {
            fix.position(entry.insns_field);
            fix.writeInt(entry.insns_offset);
            fix.position(entry.debug_field);
            fix.writeInt(entry.stream == null ? NO_OFFSET
                    : debug_infos.get(entry.stream));
        }
    }

    private void writeMainTables() {
        out.position(string_ids_off);
        writeStringIdItems();

        out.position(type_ids_off);
        for (var type : type_index.keySet()) {
            out.writeInt(getStringIndex(type.getDescriptor()));
        }

        out.position(field_ids_off);
        for (var id : field_index.keySet()) {
            writeMemberIdItem(id.getDeclaringClass(), id.getName(),
                    id.getType().getDescriptor());
        }

        out.position(method_ids_off);
        for (var id : method_index.keySet()) {
            writeMemberIdItem(id.getDeclaringClass(), id.getName(),
                    id.getProto().getDescriptor());
        }

        out.position(class_defs_off);
        for (int i = 0; i < class_defs.length; i++) {
            writeClassDefItem(class_defs[i], directories[i]);
        }
    }

    private void writeClassDefItem(ClassContainer def, DirectoryData directory) {
        var type = def.value.getType();
        int access_flags = def.value.getAccessFlags();
        WriterUtils.checkOdexClassFlags(options, type, access_flags);
        out.writeInt(getTypeIndex(type));
        out.writeInt(access_flags);
        var superclass = def.value.getSuperclass();
        out.writeInt(superclass == null ? NO_INDEX : getTypeIndex(superclass));
        out.writeInt(def.interfaces == null ? NO_OFFSET
                : getTypeListOffset(def.interfaces));
        out.writeInt(def.static_fields_offset);
        out.writeInt(def.instance_fields_offset);
        out.writeInt(def.direct_methods_offset);
        out.writeInt(def.virtual_methods_offset);
        out.writeInt(directory == null ? NO_OFFSET : directory.offset);
    }

    private void writeHeader() {
        out.position(0);
        out.writeByteArray(version.getMagicArray());
        out.addPosition(4); // checksum
        out.addPosition(20); // signature
        out.writeInt(file_size);
        out.writeInt(headerSize(version));
        out.writeInt(0); // link_size
        out.writeInt(0); // link_off
        out.writeInt(string_index.size());
        out.writeInt(string_index.isEmpty() ? NO_OFFSET : string_ids_off);
        out.writeInt(string_objects_size);
        out.writeInt(type_index.size());
        out.writeInt(type_index.isEmpty() ? NO_OFFSET : type_ids_off);
        out.writeInt(field_index.size());
        out.writeInt(field_index.isEmpty() ? NO_OFFSET : field_ids_off);
        out.writeInt(method_index.size());
        out.writeInt(method_index.isEmpty() ? NO_OFFSET : method_ids_off);
        out.writeInt(class_defs.length);
        out.writeInt(class_defs.length == 0 ? NO_OFFSET : class_defs_off);
        out.writeInt(word_data_size);
        out.writeInt(word_data_size == 0 ? NO_OFFSET : word_data_start);
        out.writeInt(codes_size);
        out.writeInt(codes_size == 0 ? NO_OFFSET : codes_start);
        out.writeInt(string_data_size);
        out.writeInt(string_data_size == 0 ? NO_OFFSET : string_data_start);
        out.writeInt(byte_data_size);
        out.writeInt(byte_data_size == 0 ? NO_OFFSET : byte_data_start);
    }

    // ---- debug stream encoding ----

    /**
     * The encoded debug stream of one distinct debug info: the signed
     * line start, one name index per parameter with no count in the
     * stream - the count is the parameter count of the method that owns
     * the stream - and the opcode stream. The source file is no part of
     * the stream: it is the source_file_idx field of the code item.
     */
    private byte[] encodeDebugInfo(DebugInfo value) {
        var sequence = new ByteArrayIO();
        int[] line_start = {1};
        if (version == DexVersion.DEX012) {
            writeDebugItems012(sequence, value.items(), line_start);
        } else {
            writeDebugItems013(sequence, value.items(), line_start);
        }

        var out = new ByteArrayIO();
        out.writeSLeb128(line_start[0]);
        for (var name : value.parameter_names()) {
            out.writeULeb128((name == null ? NO_INDEX : getStringIndex(name)) + 1);
        }
        sequence.position(0);
        sequence.writeTo(out);
        return out.toByteArray();
    }

    /**
     * The opcode stream of the debug items of a dex 012 code item: the
     * m4 machine, whose special opcodes start at 0x08. The line start
     * defaults to 1 when no position item occurs, because the model
     * carries no separate initial line register. A SetFile drops - the
     * machine defines no set-file opcode and the source file is the
     * code item's field - and so does a local signature, because the
     * machine's start-local-extended opcode was never implemented.
     */
    private void writeDebugItems012(RandomOutput out, List<DebugItem> items,
                                    int[] line_start) {
        int[] address = {0, 0};
        Runnable emit_address = () -> {
            if (address[0] != address[1]) {
                out.writeByte(M4_DBG_ADVANCE_PC);
                out.writeULeb128(address[0] - address[1]);
                address[1] = address[0];
            }
        };
        int[] line = {0, -1};
        Runnable emit_position = () -> {
            if (line[0] != line[1]) {
                if (line[1] == -1) line_start[0] = line[1] = line[0];

                int addr_diff = address[0] - address[1];
                int line_diff = line[0] - line[1];

                int adjusted_opcode = Math.max(Math.min(line_diff,
                        DBG_MAX_LINE_DIFF), M4_DBG_LINE_BASE);
                line_diff -= adjusted_opcode;
                adjusted_opcode -= M4_DBG_LINE_BASE;

                int max_addr_diff = M4_DBG_LAST_SPECIAL - M4_DBG_FIRST_SPECIAL;
                max_addr_diff -= adjusted_opcode;
                max_addr_diff /= M4_DBG_LINE_RANGE;
                max_addr_diff = Math.min(max_addr_diff, addr_diff);
                addr_diff -= max_addr_diff;

                adjusted_opcode += max_addr_diff * M4_DBG_LINE_RANGE
                        + M4_DBG_FIRST_SPECIAL;

                if (addr_diff != 0) {
                    out.writeByte(M4_DBG_ADVANCE_PC);
                    out.writeULeb128(addr_diff);
                }
                if (line_diff != 0) {
                    out.writeByte(M4_DBG_ADVANCE_LINE);
                    out.writeSLeb128(line_diff);
                }
                out.writeByte(adjusted_opcode);

                address[1] = address[0];
                line[1] = line[0];
            }
        };
        for (var item : items) {
            if (item instanceof AdvancePC op) {
                address[0] += op.getAddrDiff();
            } else if (item instanceof StartLocal op) {
                var register = op.getRegister();
                var name = op.getName();
                var type = op.getType();
                emit_address.run();
                out.writeByte(M4_DBG_START_LOCAL);
                out.writeULeb128(register);
                out.writeULeb128((name == null ? NO_INDEX : getStringIndex(name)) + 1);
                // the local's type operand is the string index of the
                // type descriptor, not a type index
                out.writeULeb128((type == null ? NO_INDEX
                        : getStringIndex(type.getDescriptor())) + 1);
            } else if (item instanceof EndLocal op) {
                emit_address.run();
                out.writeByte(M4_DBG_END_LOCAL);
                out.writeULeb128(op.getRegister());
            } else if (item instanceof RestartLocal op) {
                emit_address.run();
                out.writeByte(M4_DBG_RESTART_LOCAL);
                out.writeULeb128(op.getRegister());
            } else if (item instanceof SetPrologueEnd) {
                emit_address.run();
                out.writeByte(M4_DBG_SET_PROLOGUE_END);
            } else if (item instanceof SetEpilogueBegin) {
                emit_address.run();
                out.writeByte(M4_DBG_SET_EPILOGUE_BEGIN);
            } else if (item instanceof LineNumber op) {
                line[0] = op.getLine();
                emit_position.run();
            }
        }
        out.writeByte(M4_DBG_END_SEQUENCE);
    }

    /**
     * The opcode stream of the debug items of a dex 013 code item: the
     * m5 machine, whose special opcodes start at 0x0a. The line start
     * defaults to 1 when no position item occurs, because the model
     * carries no separate initial line register. A SetFile drops - the
     * machine's set-file opcode was reserved but never implemented and
     * the source file is the code item's field - and so does a local
     * signature, because the machine's start-local-extended opcode was
     * reserved but never implemented too.
     */
    private void writeDebugItems013(RandomOutput out, List<DebugItem> items,
                                    int[] line_start) {
        int[] address = {0, 0};
        Runnable emit_address = () -> {
            if (address[0] != address[1]) {
                out.writeByte(M5_DBG_ADVANCE_PC);
                out.writeULeb128(address[0] - address[1]);
                address[1] = address[0];
            }
        };
        int[] line = {0, -1};
        Runnable emit_position = () -> {
            if (line[0] != line[1]) {
                if (line[1] == -1) line_start[0] = line[1] = line[0];

                int addr_diff = address[0] - address[1];
                int line_diff = line[0] - line[1];

                int adjusted_opcode = Math.max(Math.min(line_diff,
                        DBG_MAX_LINE_DIFF), M5_DBG_LINE_BASE);
                line_diff -= adjusted_opcode;
                adjusted_opcode -= M5_DBG_LINE_BASE;

                int max_addr_diff = M5_DBG_LAST_SPECIAL - M5_DBG_FIRST_SPECIAL;
                max_addr_diff -= adjusted_opcode;
                max_addr_diff /= M5_DBG_LINE_RANGE;
                max_addr_diff = Math.min(max_addr_diff, addr_diff);
                addr_diff -= max_addr_diff;

                adjusted_opcode += max_addr_diff * M5_DBG_LINE_RANGE
                        + M5_DBG_FIRST_SPECIAL;

                if (addr_diff != 0) {
                    out.writeByte(M5_DBG_ADVANCE_PC);
                    out.writeULeb128(addr_diff);
                }
                if (line_diff != 0) {
                    out.writeByte(M5_DBG_ADVANCE_LINE);
                    out.writeSLeb128(line_diff);
                }
                out.writeByte(adjusted_opcode);

                address[1] = address[0];
                line[1] = line[0];
            }
        };
        for (var item : items) {
            if (item instanceof AdvancePC op) {
                address[0] += op.getAddrDiff();
            } else if (item instanceof StartLocal op) {
                var register = op.getRegister();
                var name = op.getName();
                var type = op.getType();
                emit_address.run();
                out.writeByte(M5_DBG_START_LOCAL);
                out.writeULeb128(register);
                out.writeULeb128((name == null ? NO_INDEX : getStringIndex(name)) + 1);
                // the local's type operand is the string index of the
                // type descriptor, not a type index
                out.writeULeb128((type == null ? NO_INDEX
                        : getStringIndex(type.getDescriptor())) + 1);
            } else if (item instanceof EndLocal op) {
                emit_address.run();
                out.writeByte(M5_DBG_END_LOCAL);
                out.writeULeb128(op.getRegister());
            } else if (item instanceof RestartLocal op) {
                emit_address.run();
                out.writeByte(M5_DBG_RESTART_LOCAL);
                out.writeULeb128(op.getRegister());
            } else if (item instanceof SetPrologueEnd) {
                emit_address.run();
                out.writeByte(M5_DBG_SET_PROLOGUE_END);
            } else if (item instanceof SetEpilogueBegin) {
                emit_address.run();
                out.writeByte(M5_DBG_SET_EPILOGUE_BEGIN);
            } else if (item instanceof LineNumber op) {
                line[0] = op.getLine();
                emit_position.run();
            }
        }
        out.writeByte(M5_DBG_END_SEQUENCE);
    }

    // ---- annotation item encoding ----

    /**
     * The encoded form of one annotation item: the visibility byte
     * followed by the type index, the element count and the elements,
     * each a name index and a legacy encoded value. The walk is
     * flattened onto an explicit work stack, because array and
     * sub-annotation nesting depth is unbounded.
     */
    private byte[] encodeAnnotationItem(Annotation value) {
        var out = new ByteArrayIO();
        out.writeByte(value.getVisibility().value());
        var stack = new ArrayDeque<>();
        pushEncodedAnnotation(out, stack, value.getType(), value.getElements());
        while (!stack.isEmpty()) {
            var work = stack.pop();
            if (work instanceof NameWork name) {
                out.writeULeb128(getStringIndex(name.name()));
            } else {
                writeEncodedValue(out, stack, ((ValueWork) work).value());
            }
        }
        return out.toByteArray();
    }

    /**
     * Writes an encoded annotation header - the type index and the
     * element count - and queues the element name and value work in
     * reverse, so the first element's name pops first.
     */
    private void pushEncodedAnnotation(RandomOutput out, ArrayDeque<Object> stack,
                                       TypeId type, IndexedSet<AnnotationElement> elements) {
        out.writeULeb128(getTypeIndex(type));
        out.writeULeb128(elements.size());
        var it = elements.descendingIterator();
        while (it.hasNext()) {
            var element = it.next();
            stack.push(new ValueWork(element.getValue()));
            stack.push(new NameWork(element.getName()));
        }
    }

    /**
     * The legacy annotation value encoding: a literal carries no type
     * tag and is reported by its encoded width, so the width is chosen
     * by the model value's class - the smallest width the class allows,
     * keeping the value readable as its own class. A byte uses the
     * 7-bit form inside -64..63, a short always takes two bytes, an int
     * three or four, a long at least five; the reference tags are
     * {@code 's'}, {@code 't'} and {@code 'e'} with a pool index, an
     * array is {@code '['} with its count, a sub-annotation is
     * {@code '@'} with no length.
     */
    private void writeEncodedValue(RandomOutput out, ArrayDeque<Object> stack,
                                   EncodedValue value) {
        if (value instanceof EncodedByte v) {
            int bits = v.getValue();
            if (bits >= -64 && bits <= 63) {
                out.writeByte(LEGACY_VALUE_LITERAL | (bits & 0x7f));
            } else {
                out.writeByte(LEGACY_VALUE_LITERAL_BASE + 1);
                out.writeByte(bits);
            }
        } else if (value instanceof EncodedShort v) {
            out.writeByte(LEGACY_VALUE_LITERAL_BASE + 2);
            out.writeShort(v.getValue());
        } else if (value instanceof EncodedInt v) {
            int bits = v.getValue();
            if (bits >= -0x800000 && bits <= 0x7fffff) {
                out.writeByte(LEGACY_VALUE_LITERAL_BASE + 3);
                out.writeByte(bits);
                out.writeShort(bits >> 8);
            } else {
                out.writeByte(LEGACY_VALUE_LITERAL_BASE + 4);
                out.writeInt(bits);
            }
        } else if (value instanceof EncodedLong v) {
            long bits = v.getValue();
            // at least five bytes, so the value reads back as a long
            int required_bits = 65 - Long.numberOfLeadingZeros(bits ^ (bits >> 63));
            int width = Math.max(5, (required_bits + 7) >> 3);
            out.writeByte(LEGACY_VALUE_LITERAL_BASE + width);
            for (int i = 0; i < width; i++) {
                out.writeByte((int) bits);
                bits >>= 8;
            }
        } else if (value instanceof EncodedString v) {
            out.writeByte(LEGACY_VALUE_STRING);
            out.writeULeb128(getStringIndex(v.getValue()));
        } else if (value instanceof EncodedType v) {
            out.writeByte(LEGACY_VALUE_TYPE);
            out.writeULeb128(getTypeIndex(v.getValue()));
        } else if (value instanceof EncodedEnum v) {
            out.writeByte(LEGACY_VALUE_ENUM);
            out.writeULeb128(getFieldIndex(v.getValue()));
        } else if (value instanceof EncodedArray v) {
            out.writeByte(LEGACY_VALUE_ARRAY);
            out.writeULeb128(v.getValue().size());
            var values = v.getValue();
            for (int i = values.size() - 1; i >= 0; i--) {
                stack.push(new ValueWork(values.get(i)));
            }
        } else if (value instanceof EncodedAnnotation v) {
            out.writeByte(LEGACY_VALUE_ANNOTATION);
            pushEncodedAnnotation(out, stack, v.getType(), v.getElements());
        } else {
            throw new IllegalStateException("Annotation value of "
                    + value.getClass().getSimpleName() + " has no " + version
                    + " encoding");
        }
    }
}
