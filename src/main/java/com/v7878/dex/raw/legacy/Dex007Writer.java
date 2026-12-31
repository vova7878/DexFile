package com.v7878.dex.raw.legacy;

import static com.v7878.dex.DexConstants.NO_INDEX;
import static com.v7878.dex.DexConstants.NO_OFFSET;
import static com.v7878.dex.DexOffsets.DATA_SECTION_ALIGNMENT;
import static com.v7878.dex.DexOffsets.M1_CLASS_DEF_SIZE;
import static com.v7878.dex.DexOffsets.M1_FIELD_ID_SIZE;
import static com.v7878.dex.DexOffsets.M1_METHOD_ID_SIZE;
import static com.v7878.dex.DexOffsets.M1_STRING_ID_SIZE;
import static com.v7878.dex.DexOffsets.M3_STATIC_FIELD_DEF_ALIGNMENT;
import static com.v7878.dex.DexOffsets.TYPE_ID_SIZE;
import static com.v7878.dex.DexOffsets.headerSize;
import static com.v7878.dex.util.MathUtils.roundUp;
import static com.v7878.dex.util.MathUtils.uwidth;

import com.v7878.dex.DexVersion;
import com.v7878.dex.Opcode;
import com.v7878.dex.WriteOptions;
import com.v7878.dex.immutable.Dex;
import com.v7878.dex.immutable.FieldId;
import com.v7878.dex.immutable.MethodId;
import com.v7878.dex.immutable.TypeId;
import com.v7878.dex.immutable.bytecode.iface.SingleReferenceInstruction;
import com.v7878.dex.immutable.debug.AdvancePC;
import com.v7878.dex.immutable.debug.EndLocal;
import com.v7878.dex.immutable.debug.LineNumber;
import com.v7878.dex.immutable.debug.RestartLocal;
import com.v7878.dex.immutable.debug.SetFile;
import com.v7878.dex.immutable.debug.StartLocal;
import com.v7878.dex.raw.InstructionWriter;
import com.v7878.dex.raw.WriterUtils;
import com.v7878.dex.raw.legacy.Dex007Collector.ClassContainer;
import com.v7878.dex.raw.legacy.Dex007Collector.CodeContainer;
import com.v7878.dex.raw.legacy.Dex007Collector.MethodContainer;
import com.v7878.dex.util.EmptyArrays;
import com.v7878.dex.util.IntegerPool;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * The {@code dex007} and {@code dex009} emitter. A 007 file is one
 * flat data area that holds the member lists, type lists, code items,
 * debug tables, instruction arrays and string data in that order; a 009
 * file groups everything but the instruction arrays and the string data
 * into an 8-aligned {@code word_data} area, then a 4-aligned
 * {@code codes} area, then byte-aligned string data.
 */
public final class Dex007Writer extends LegacyDexWriter {

    /**
     * One distinct code item: its container, the source file index its
     * code item carries, its debug table content, and the write-time
     * offsets of the code item and of the items it points at.
     */
    private static final class CodeEntry {
        final CodeContainer container;
        final int source_file_idx;
        int[] positions = EmptyArrays.INT;
        int[] locals = EmptyArrays.INT;
        int offset = -1;
        int insns_field = -1;
        int exceptions_field = -1;
        int positions_field = -1;
        int locals_field = -1;
        int insns_offset = -1;
        int exceptions_offset = NO_OFFSET;
        int positions_offset = NO_OFFSET;
        int locals_offset = NO_OFFSET;

        CodeEntry(CodeContainer container, int source_file_idx) {
            this.container = container;
            this.source_file_idx = source_file_idx;
        }
    }

    private record CodeKey(CodeContainer container, int source_file_idx) {
    }

    private final boolean is_version_007;
    private final ClassContainer[] class_defs;
    private final LinkedHashMap<CodeKey, CodeEntry> code_entries;
    // The file positions of the code_off fields of the method items and
    // the code key of each method, patched once the code items are placed
    private final IdentityHashMap<MethodContainer, Integer> code_off_fields;
    private final IdentityHashMap<MethodContainer, CodeKey> method_codes;

    private int file_size;

    private int string_ids_off;
    private int class_ids_off;
    private int field_ids_off;
    private int method_ids_off;
    private int class_defs_off;
    private int data_start;

    public static byte[] write(WriteOptions options, Dex dex) {
        var writer = new Dex007Writer(options, dex);
        writer.emit();
        return writer.out.toByteArray();
    }

    private Dex007Writer(WriteOptions options, Dex dex) {
        super(options, dex.getClasses().size());
        if (version != DexVersion.DEX007 && version != DexVersion.DEX009) {
            throw new IllegalArgumentException(
                    "Unsupported dex version: " + version);
        }
        is_version_007 = version == DexVersion.DEX007;

        var collector = new Dex007Collector(
                version, options.hasDebugInfo());
        // Phase 1 pools every string, class id, member id and type list,
        // so the constants-first string index is final before the member
        // containers run their instruction fixups
        collector.collectPools(dex);
        buildStringIndex(collector.strings, collector.constant_strings);
        buildTypeIndex(collector.class_ids);
        buildMemberIndexes(collector.fields, collector.methods);
        collector.collectContainers(this, options.getStringFix(),
                options.getRawFix());

        class_defs = options.isClassSorting()
                ? WriterUtils.sort(collector.class_defs, def -> def.value)
                .toArray(new ClassContainer[0])
                : collector.class_defs.toArray(new ClassContainer[0]);
        type_lists = collector.type_lists;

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

    private void buildTypeIndex(Set<TypeId> class_ids) {
        type_index = new LinkedHashMap<>(
                class_ids.size() + (class_ids.size() >> 1) + 1);
        int index = 0;
        for (var type : class_ids) {
            type_index.put(type, IntegerPool.get(index++));
        }
    }

    private void buildMemberIndexes(Set<FieldId> fields, Set<MethodId> methods) {
        // Era files sort both tables by the binary name of the defining
        // class, then the member name, then the descriptor
        var field_array = fields.toArray(EmptyArrays.FIELD_ID);
        Arrays.sort(field_array, (a, b) -> compareMemberIds(
                a.getDeclaringClass(), a.getName(), a.getType().getDescriptor(),
                b.getDeclaringClass(), b.getName(), b.getType().getDescriptor()));
        field_index = new LinkedHashMap<>(
                field_array.length + (field_array.length >> 1) + 1);
        for (int i = 0; i < field_array.length; i++) {
            field_index.put(field_array[i], IntegerPool.get(i));
        }

        var method_array = methods.toArray(EmptyArrays.METHOD_ID);
        Arrays.sort(method_array, (a, b) -> compareMemberIds(
                a.getDeclaringClass(), a.getName(), a.getProto().getDescriptor(),
                b.getDeclaringClass(), b.getName(), b.getProto().getDescriptor()));
        method_index = new LinkedHashMap<>(
                method_array.length + (method_array.length >> 1) + 1);
        for (int i = 0; i < method_array.length; i++) {
            method_index.put(method_array[i], IntegerPool.get(i));
        }
    }

    private static int compareMemberIds(TypeId class1, String name1,
                                        String descriptor1,
                                        TypeId class2, String name2,
                                        String descriptor2) {
        int out = Dex007Collector.eraBinaryName(class1)
                .compareTo(Dex007Collector.eraBinaryName(class2));
        if (out != 0) return out;
        out = name1.compareTo(name2);
        if (out != 0) return out;
        return descriptor1.compareTo(descriptor2);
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
        code_entries.computeIfAbsent(key, k -> {
            var entry = new CodeEntry(k.container, k.source_file_idx);
            buildDebugTables(entry);
            return entry;
        });
    }

    private void emit() {
        initTables();
        out.position(data_start);
        if (is_version_007) {
            emit007DataArea();
        } else {
            emit009DataAreas();
        }
        fixMethodCodeOffsets();
        fixCodeItemOffsets();
        writeMainTables();
        writeHeader();
        writeChecksums(file_size);
    }

    /**
     * The offsets of the main tables and the start of the data area: the
     * tables are fixed-size records, so their span is arithmetic, while
     * every data offset comes from the emission itself.
     */
    private void initTables() {
        string_ids_off = headerSize(version);
        class_ids_off = string_ids_off + string_index.size() * M1_STRING_ID_SIZE;
        field_ids_off = class_ids_off + type_index.size() * TYPE_ID_SIZE;
        method_ids_off = field_ids_off + field_index.size() * M1_FIELD_ID_SIZE;
        class_defs_off = method_ids_off + method_index.size() * M1_METHOD_ID_SIZE;
        int main_end = class_defs_off + class_defs.length * M1_CLASS_DEF_SIZE;
        data_start = is_version_007 ? main_end
                : roundUp(main_end, DATA_SECTION_ALIGNMENT);
    }

    /**
     * The single 007 data area: member lists and type lists, code items,
     * debug tables, instruction arrays and string data in that order.
     * Every structure is 4-aligned, so a structure whose size is 2 modulo
     * 4 is followed by two zero bytes of padding; the string data begins
     * where the last structure ends, with no padding.
     */
    private void emit007DataArea() {
        writeTypeLists();
        writeMemberLists();
        writeCodeItems();
        writeDebugTables();
        writeInsnsItems();
        writeStringDataItems();
        file_size = out.position();
    }

    /**
     * The three 009 data areas: an 8-aligned {@code word_data} area with
     * the type lists, member lists, debug tables and code items, a
     * 4-aligned {@code codes} area with the instruction arrays, and
     * byte-aligned string data that begins where the codes end.
     */
    private void emit009DataAreas() {
        writeTypeLists();
        writeMemberLists();
        writeDebugTables();
        writeCodeItems();
        writeInsnsItems();
        writeStringDataItems();
        file_size = out.position();
    }

    private void writeTypeLists() {
        for (var entry : type_lists.entrySet()) {
            writeTypeList(entry);
        }
    }

    private void writeMemberLists() {
        for (var def : class_defs) {
            writeStaticFieldList(def);
            writeInstanceFieldList(def);
            def.direct_methods_offset = writeMethodList(def.direct_methods);
            def.virtual_methods_offset = writeMethodList(def.virtual_methods);
        }
    }

    private void writeStaticFieldList(ClassContainer def) {
        var fields = def.static_fields;
        if (fields.length == 0) {
            def.static_fields_offset = NO_OFFSET;
            return;
        }
        var values = def.static_values;
        if (is_version_007) {
            // Every item is 4-byte aligned, so the 16-byte items begin
            // right after the count, with no padding
            out.alignPosition(4);
            def.static_fields_offset = out.position();
            out.writeInt(fields.length);
            for (int i = 0; i < fields.length; i++) {
                writeStaticFieldItem(fields[i].id(), fields[i].value(), values[i]);
            }
        } else {
            out.alignPosition(M3_STATIC_FIELD_DEF_ALIGNMENT);
            def.static_fields_offset = out.position();
            out.writeInt(fields.length);
            out.writeInt(0);
            for (int i = 0; i < fields.length; i++) {
                writeStaticFieldItem(fields[i].id(), fields[i].value(), values[i]);
            }
        }
    }

    private void writeInstanceFieldList(ClassContainer def) {
        var fields = def.instance_fields;
        def.instance_fields_offset = NO_OFFSET;
        if (fields.length == 0) {
            return;
        }
        out.alignPosition(4);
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
        out.alignPosition(4);
        int start = out.position();
        out.writeInt(methods.length);
        for (var method : methods) {
            writeMethodItem(method);
        }
        return start;
    }

    private void writeMethodItem(MethodContainer method) {
        out.writeInt(getMethodIndex(method.id()));
        out.writeInt(method.value().getAccessFlags());
        if (!is_version_007) {
            var throws_list = method.throws_list();
            out.writeInt(throws_list == null ? NO_OFFSET
                    : getTypeListOffset(throws_list));
        }
        if (method.code() == null) {
            out.writeInt(NO_OFFSET);
        } else {
            // The code items are placed after the member lists, so the
            // field is patched once they are
            code_off_fields.put(method, out.position());
            out.writeInt(NO_OFFSET);
        }
    }

    private void writeDebugTables() {
        for (var entry : code_entries.values()) {
            var container = entry.container;
            if (container.tries.length != 0) {
                entry.exceptions_offset = writeExceptionHandlerList(container.tries);
            }
            if (entry.positions.length != 0) {
                entry.positions_offset = writePositionsList(entry);
            }
            if (entry.locals.length != 0) {
                entry.locals_offset = writeLocalsList(entry);
            }
        }
    }

    private int writePositionsList(CodeEntry entry) {
        out.alignPosition(4);
        int start = out.position();
        var positions = entry.positions;
        out.writeInt(positions.length / 2);
        for (int i = 0; i < positions.length; i += 2) {
            out.writeInt(positions[i]);
            out.writeShort(positions[i + 1]);
        }
        return start;
    }

    private int writeLocalsList(CodeEntry entry) {
        out.alignPosition(4);
        int start = out.position();
        var locals = entry.locals;
        out.writeInt(locals.length / 5);
        for (int i = 0; i < locals.length; i += 5) {
            out.writeInt(locals[i]);
            out.writeInt(locals[i + 1]);
            out.writeInt(locals[i + 2]);
            out.writeInt(locals[i + 3]);
            out.writeInt(locals[i + 4]);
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
            out.alignPosition(4);
            entry.offset = out.position();
            out.writeShort(container.value.getRegisterCount());
            out.writeShort(container.ins);
            out.writeShort(container.outs);
            out.writeShort(0); // unused
            out.writeInt(entry.source_file_idx);
            // The referenced items are placed after the code item in at
            // least one of the layouts, so all four fields are patched
            // uniformly once everything is placed
            entry.insns_field = out.position();
            out.writeInt(NO_OFFSET); // insns_off
            entry.exceptions_field = out.position();
            out.writeInt(NO_OFFSET); // exceptions_off
            entry.positions_field = out.position();
            out.writeInt(NO_OFFSET); // positions_off
            entry.locals_field = out.position();
            out.writeInt(NO_OFFSET); // locals_off
        }
    }

    private void writeInsnsItems() {
        for (var entry : code_entries.values()) {
            writeInsnsItem(entry);
        }
    }

    private void writeInsnsItem(CodeEntry entry) {
        var insns = entry.container.value.getInstructions();
        // A const-string operand wider than 16 bits has no jumbo escape
        // in a milestone version
        for (var insn : insns) {
            if (insn.getOpcode() == Opcode.CONST_STRING) {
                var string = (String) ((SingleReferenceInstruction) insn)
                        .getReference1();
                int index = getStringIndex(string);
                if (!uwidth(index, 16)) {
                    throw new IllegalStateException("String \"" + string
                            + "\" at index " + index + " does not fit the 16-bit"
                            + " operand of const-string: " + version
                            + " has no const-string/jumbo");
                }
            }
        }
        out.alignPosition(4);
        entry.insns_offset = out.position();
        int insns_count = WriterUtils.countCodeUnits(insns);
        insns_count = insns_count < 0 ? ~insns_count : insns_count;
        out.writeInt(insns_count);
        int insns_start = out.position();
        for (var insn : insns) {
            InstructionWriter.writeInstruction(insn, this, out);
        }
        assert out.position() - insns_start == insns_count * 2 : String.format(
                "Calculated instructions size(%s) != written bytes(%s)",
                insns_count * 2, out.position() - insns_start);
    }

    private void fixMethodCodeOffsets() {
        var fix = out.duplicate();
        for (var field : code_off_fields.entrySet()) {
            int code_offset = code_entries.get(
                    method_codes.get(field.getKey())).offset;
            assert code_offset > 0;
            fix.position(field.getValue());
            fix.writeInt(code_offset);
        }
    }

    private void fixCodeItemOffsets() {
        var fix = out.duplicate();
        for (var entry : code_entries.values()) {
            fix.position(entry.insns_field);
            fix.writeInt(entry.insns_offset);
            fix.position(entry.exceptions_field);
            fix.writeInt(entry.exceptions_offset);
            fix.position(entry.positions_field);
            fix.writeInt(entry.positions_offset);
            fix.position(entry.locals_field);
            fix.writeInt(entry.locals_offset);
        }
    }

    private void writeMainTables() {
        out.position(string_ids_off);
        writeStringIdItems();

        out.position(class_ids_off);
        for (var type : type_index.keySet()) {
            out.writeInt(getStringIndex(
                    Dex007Collector.eraBinaryName(type)));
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
        for (var def : class_defs) {
            writeClassDefItem(def);
        }
    }

    private void writeClassDefItem(ClassContainer def) {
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
        out.writeInt(type_index.isEmpty() ? NO_OFFSET : class_ids_off);
        out.writeInt(field_index.size());
        out.writeInt(field_index.isEmpty() ? NO_OFFSET : field_ids_off);
        out.writeInt(method_index.size());
        out.writeInt(method_index.isEmpty() ? NO_OFFSET : method_ids_off);
        out.writeInt(class_defs.length);
        out.writeInt(class_defs.length == 0 ? NO_OFFSET : class_defs_off);
    }

    /**
     * Builds the debug table content of one code item from its debug
     * items the way the legacy readers reconstruct them: a leading named
     * SetFile, or the class's source file, becomes the source file
     * index, every LineNumber one positions entry at its accumulated
     * address, and every StartLocal pairs with the nearest still-open
     * EndLocal of the same register. A RestartLocal re-opens the last
     * started local of its register as a new range with the remembered
     * name and type; a restart of a still-live local changes nothing,
     * because the open range already carries them. Debug items the two
     * tables cannot carry - any other SetFile, a local signature, a
     * prologue or epilogue marker, a restart without a started local, a
     * line outside the unsigned short range, or an unpaired, unclosed or
     * empty-ranged local - drop.
     */
    private void buildDebugTables(CodeEntry entry) {
        var debug_info = entry.container.debug_info;
        if (debug_info == null) {
            return;
        }
        int address = 0;
        var positions = new ArrayList<Integer>();
        // One entry per StartLocal: register, start address, end address,
        // name index, descriptor index; the end address is filled in by
        // the pairing EndLocal
        var entries = new ArrayList<int[]>();
        var alive = new ArrayList<Boolean>();
        var successors = new ArrayList<List<Integer>>();
        // The open StartLocal stack, as entry indexes
        var open_starts = new ArrayList<Integer>();
        // The locals items seen at the current address, as entry indexes
        // in model order: the reader orders same-position locals items by
        // their entry order in the list, so consecutive items of one
        // position group order their entries
        var position_group = new ArrayList<Integer>();
        for (var item : debug_info.items()) {
            if (item instanceof AdvancePC op) {
                address += op.getAddrDiff();
                linkPositionGroup(position_group, successors);
            } else if (item instanceof LineNumber op) {
                int line = op.getLine();
                if (line >= 0 && line <= 0xFFFF) {
                    positions.add(address);
                    positions.add(line);
                }
            } else if (item instanceof StartLocal op) {
                int entry_index = entries.size();
                entries.add(new int[]{op.getRegister(), address, 0,
                        op.getName() == null ? NO_INDEX : getStringIndex(op.getName()),
                        op.getType() == null ? NO_INDEX
                                : getStringIndex(op.getType().getDescriptor())});
                alive.add(true);
                successors.add(new ArrayList<>());
                open_starts.add(entry_index);
                position_group.add(entry_index);
            } else if (item instanceof EndLocal op) {
                int found = indexOfOpenStart(entries, open_starts,
                        op.getRegister());
                if (found < 0) continue;
                int entry_index = open_starts.remove(found);
                if (address <= entries.get(entry_index)[1]) {
                    alive.set(entry_index, false);
                    continue;
                }
                entries.get(entry_index)[2] = address;
                position_group.add(entry_index);
            } else if (item instanceof RestartLocal op) {
                int register = op.getRegister();
                // A restart of a still-open local changes nothing: the
                // open range already carries the remembered name and
                // type
                if (indexOfOpenStart(entries, open_starts, register) >= 0) {
                    continue;
                }
                int remembered = -1;
                for (int i = entries.size() - 1; i >= 0; i--) {
                    if (entries.get(i)[0] == register) {
                        remembered = i;
                        break;
                    }
                }
                // A restart without a started local has no remembered
                // name and type and drops
                if (remembered < 0) continue;
                var source = entries.get(remembered);
                int entry_index = entries.size();
                entries.add(new int[]{register, address, 0,
                        source[3], source[4]});
                alive.add(true);
                successors.add(new ArrayList<>());
                open_starts.add(entry_index);
                position_group.add(entry_index);
            }
            // A SetFile, a local signature and a prologue or epilogue
            // marker have no 007/009 table form and drop
        }
        linkPositionGroup(position_group, successors);
        for (int i = open_starts.size() - 1; i >= 0; i--) {
            alive.set(open_starts.get(i), false);
        }
        entry.positions = toIntArray(positions);
        entry.locals = localsListOrder(entries, alive, successors);
    }

    /**
     * The index in open_starts of the most recent still-open entry of
     * the register, or -1 when the register has no open local.
     */
    private static int indexOfOpenStart(ArrayList<int[]> entries,
                                        ArrayList<Integer> open_starts,
                                        int register) {
        for (int i = open_starts.size() - 1; i >= 0; i--) {
            if (entries.get(open_starts.get(i))[0] == register) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Links the locals items of one position group: consecutive items
     * order their entries in the list, because the reader sorts
     * same-position items by their entry position.
     */
    private static void linkPositionGroup(ArrayList<Integer> position_group,
                                          ArrayList<List<Integer>> successors) {
        for (int i = 1, n = position_group.size(); i < n; i++) {
            int from = position_group.get(i - 1);
            int to = position_group.get(i);
            if (from != to) successors.get(from).add(to);
        }
        position_group.clear();
    }

    /**
     * A linear extension of the position-group ordering constraints over
     * the live locals entries.
     */
    private static int[] localsListOrder(ArrayList<int[]> entries,
                                         ArrayList<Boolean> alive,
                                         ArrayList<List<Integer>> successors) {
        int count = entries.size();
        var live_successors = new ArrayList<List<Integer>>(count);
        for (int i = 0; i < count; i++) {
            live_successors.add(new ArrayList<>());
        }
        var live_indegree = new int[count];
        int live = 0;
        for (int source = 0; source < count; source++) {
            if (!alive.get(source)) continue;
            live++;
            var seen = new boolean[count];
            var pending = new ArrayDeque<>(successors.get(source));
            while (!pending.isEmpty()) {
                int next = pending.poll();
                if (seen[next]) continue;
                seen[next] = true;
                if (alive.get(next)) {
                    live_successors.get(source).add(next);
                    live_indegree[next]++;
                } else {
                    pending.addAll(successors.get(next));
                }
            }
        }
        var order = new ArrayList<Integer>(live);
        var queue = new ArrayDeque<Integer>();
        for (int i = 0; i < count; i++) {
            if (alive.get(i) && live_indegree[i] == 0) {
                queue.add(i);
            }
        }
        while (!queue.isEmpty()) {
            int entry_index = queue.poll();
            order.add(entry_index);
            for (var next : live_successors.get(entry_index)) {
                int degree = --live_indegree[next];
                if (degree == 0) {
                    queue.add(next);
                }
            }
        }
        if (order.size() != live) {
            throw new IllegalStateException(
                    "Locals of a code item cannot be ordered for " + live
                            + " entries");
        }
        var out = new int[live * 5];
        for (int i = 0; i < live; i++) {
            var entry = entries.get(order.get(i));
            out[i * 5] = entry[1];
            out[i * 5 + 1] = entry[2];
            out[i * 5 + 2] = entry[3];
            out[i * 5 + 3] = entry[4];
            out[i * 5 + 4] = entry[0];
        }
        return out;
    }

    private static int[] toIntArray(ArrayList<Integer> values) {
        var out = new int[values.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = values.get(i);
        }
        return out;
    }
}
