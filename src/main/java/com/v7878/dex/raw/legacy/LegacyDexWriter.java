package com.v7878.dex.raw.legacy;

import static com.v7878.dex.DexConstants.NO_INDEX;
import static com.v7878.dex.DexOffsets.TYPE_LIST_ALIGNMENT;
import static com.v7878.dex.util.Ids.CLASS;
import static com.v7878.dex.util.Ids.STRING;

import com.v7878.dex.DexVersion;
import com.v7878.dex.Opcodes;
import com.v7878.dex.WriteOptions;
import com.v7878.dex.immutable.CallSiteId;
import com.v7878.dex.immutable.Dex;
import com.v7878.dex.immutable.FieldDef;
import com.v7878.dex.immutable.FieldId;
import com.v7878.dex.immutable.MethodHandleId;
import com.v7878.dex.immutable.MethodId;
import com.v7878.dex.immutable.ProtoId;
import com.v7878.dex.immutable.TryBlock;
import com.v7878.dex.immutable.TypeId;
import com.v7878.dex.immutable.value.EncodedBoolean;
import com.v7878.dex.immutable.value.EncodedByte;
import com.v7878.dex.immutable.value.EncodedChar;
import com.v7878.dex.immutable.value.EncodedDouble;
import com.v7878.dex.immutable.value.EncodedFloat;
import com.v7878.dex.immutable.value.EncodedInt;
import com.v7878.dex.immutable.value.EncodedLong;
import com.v7878.dex.immutable.value.EncodedNull;
import com.v7878.dex.immutable.value.EncodedShort;
import com.v7878.dex.immutable.value.EncodedString;
import com.v7878.dex.immutable.value.EncodedType;
import com.v7878.dex.immutable.value.EncodedValue;
import com.v7878.dex.io.ByteArrayIO;
import com.v7878.dex.raw.DexCollector.StringIndexer;
import com.v7878.dex.raw.InstructionContext;
import com.v7878.dex.raw.WriterUtils;
import com.v7878.dex.util.IntegerPool;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * The shared half of the legacy dex writers: the pool index maps with
 * their lookups, the constants-first string index split, and the
 * emission primitives every legacy family builds its layout from. The
 * concrete writers own their section chains, headers and member-list
 * shapes.
 */
public abstract class LegacyDexWriter implements InstructionContext, StringIndexer {

    protected final WriteOptions options;
    protected final DexVersion version;
    protected final Opcodes opcodes;
    protected final ByteArrayIO out;

    protected LinkedHashMap<String, Integer> string_index;
    protected int string_objects_size;
    // The data offsets of the pooled strings, in string index order
    protected int[] string_data_offsets;
    protected LinkedHashMap<TypeId, Integer> type_index;
    protected LinkedHashMap<FieldId, Integer> field_index;
    protected LinkedHashMap<MethodId, Integer> method_index;
    protected LinkedHashMap<List<TypeId>, Integer> type_lists;

    protected LegacyDexWriter(WriteOptions options, int class_count) {
        this.options = options;
        this.version = options.getDexVersion();
        this.opcodes = Opcodes.of(version, options);
        this.out = new ByteArrayIO(
                WriterUtils.estimateOutputSize(options, class_count));
    }

    /**
     * Writes a dex in a milestone version. The version dispatch lives
     * here so that the io layer routes every milestone version to one
     * place.
     */
    public static byte[] write(WriteOptions options, Dex dex) {
        Objects.requireNonNull(options);
        Objects.requireNonNull(dex);
        options.validate();
        return switch (options.getDexVersion()) {
            case DEX007, DEX009 -> Dex007Writer.write(options, dex);
            case DEX012, DEX013 -> Dex012Writer.write(options, dex);
            default -> throw new IllegalArgumentException(
                    "Unsupported dex version: " + options.getDexVersion());
        };
    }

    @Override
    public Opcodes opcodes() {
        return opcodes;
    }

    @Override
    public int getStringCount() {
        // TODO?: return only the string_objects_size
        return string_index.size();
    }

    @Override
    public int getStringIndex(String value) {
        Integer out = string_index.get(value);
        if (out == null) {
            throw new IllegalArgumentException(
                    "Unable to find string \"" + value + "\"");
        }
        return out;
    }

    @Override
    public int getTypeIndex(TypeId value) {
        Integer out = type_index.get(value);
        if (out == null) {
            throw new IllegalArgumentException(
                    "Unable to find type \"" + value + "\"");
        }
        return out;
    }

    @Override
    public int getFieldIndex(FieldId value) {
        Integer out = field_index.get(value);
        if (out == null) {
            throw new IllegalArgumentException(
                    "Unable to find field \"" + value + "\"");
        }
        return out;
    }

    @Override
    public int getMethodIndex(MethodId value) {
        Integer out = method_index.get(value);
        if (out == null) {
            throw new IllegalArgumentException(
                    "Unable to find method \"" + value + "\"");
        }
        return out;
    }

    @Override
    public int getProtoIndex(ProtoId value) {
        throw new IllegalStateException("Unable to write proto reference \""
                + value + "\": no legacy instruction format carries one");
    }

    @Override
    public int getCallSiteIndex(CallSiteId value) {
        throw new IllegalStateException("Unable to write call site reference \""
                + value + "\": no legacy instruction format carries one");
    }

    @Override
    public int getMethodHandleIndex(MethodHandleId value) {
        throw new IllegalStateException("Unable to write method handle reference \""
                + value + "\": no legacy instruction format carries one");
    }

    protected int getTypeListOffset(List<TypeId> value) {
        Integer out = type_lists.get(value);
        if (out == null) {
            throw new IllegalArgumentException(
                    "Unable to find type list \"" + value + "\"");
        }
        assert out > 0;
        return out;
    }

    /**
     * Sorts the pooled strings into the legacy identifier order: the
     * constant-object strings first, then the rest, each group ordered
     * by UTF-16 code unit values. The size of the first group becomes
     * {@code string_objects_size}.
     */
    protected void buildStringIndex(Set<String> pool, Set<String> constants) {
        record LegacyString(boolean constant, String value)
                implements Comparable<LegacyString> {
            @Override
            public int compareTo(LegacyString other) {
                int out = Boolean.compare(other.constant, constant);
                if (out != 0) return out;
                return value.compareTo(other.value);
            }
        }
        var array = new LegacyString[pool.size()];
        int size = 0;
        for (var value : pool) {
            array[size++] = new LegacyString(constants.contains(value), value);
        }
        Arrays.sort(array);
        string_index = new LinkedHashMap<>(
                array.length + (array.length >> 1) + 1);
        int objects = 0;
        for (int i = 0; i < array.length; i++) {
            if (array[i].constant) objects++;
            string_index.put(array[i].value(), IntegerPool.get(i));
        }
        string_objects_size = objects;
    }

    /**
     * Writes the string data items in string index order, recording the
     * offset of each item.
     */
    protected void writeStringDataItems() {
        string_data_offsets = new int[string_index.size()];
        int i = 0;
        for (var name : string_index.keySet()) {
            string_data_offsets[i++] = out.position();
            out.writeMUtf8Data(name);
        }
    }

    /**
     * Writes the legacy string identifier table in string index order:
     * the data offset and the decoded length of every string.
     */
    protected void writeStringIdItems() {
        int i = 0;
        for (var name : string_index.keySet()) {
            out.writeInt(string_data_offsets[i++]);
            out.writeInt(name.length());
        }
    }

    /**
     * Writes an interned legacy type list at the current position and
     * records its offset as the entry value.
     */
    protected void writeTypeList(Map.Entry<List<TypeId>, Integer> entry) {
        var value = entry.getKey();
        out.alignPosition(TYPE_LIST_ALIGNMENT);
        int start = out.position();
        out.writeInt(value.size());
        for (var tmp : value) {
            out.writeInt(getTypeIndex(tmp));
        }
        entry.setValue(start);
    }

    /**
     * Writes a legacy member identifier: the type index of the defining
     * class, the string index of the member name and the string index of
     * the descriptor.
     */
    protected void writeMemberIdItem(TypeId declaring_class, String name,
                                     String descriptor) {
        out.writeInt(getTypeIndex(declaring_class));
        out.writeInt(getStringIndex(name));
        out.writeInt(getStringIndex(descriptor));
    }

    /**
     * Encodes a static field initial value into the raw 64-bit
     * {@code constant_value} slot, decoding it by the field's shorty the
     * way the legacy readers do.
     */
    protected long staticFieldValue(FieldDef field, EncodedValue value) {
        var type = field.getType();
        switch (type.getShorty()) {
            case 'Z' -> {
                return ((EncodedBoolean) value).getValue() ? 1 : 0;
            }
            case 'B' -> {
                return ((EncodedByte) value).getValue();
            }
            case 'S' -> {
                return ((EncodedShort) value).getValue();
            }
            case 'C' -> {
                return ((EncodedChar) value).getValue();
            }
            case 'I' -> {
                return ((EncodedInt) value).getValue();
            }
            case 'F' -> {
                return Float.floatToRawIntBits(((EncodedFloat) value).getValue());
            }
            case 'J' -> {
                return ((EncodedLong) value).getValue();
            }
            case 'D' -> {
                return Double.doubleToRawLongBits(((EncodedDouble) value).getValue());
            }
            case 'L' -> {
                if (value instanceof EncodedNull) return -1;
                if (STRING.equals(type)) {
                    if (value instanceof EncodedString string) {
                        return getStringIndex(string.getValue());
                    }
                } else if (CLASS.equals(type)) {
                    if (value instanceof EncodedType class_ref) {
                        return getTypeIndex(class_ref.getValue());
                    }
                }
                throw new IllegalStateException("Field " + field.getName()
                        + " of " + type.getDescriptor() + " has an initial value of "
                        + value.getClass().getSimpleName() + ", which the " + version
                        + " static field item cannot encode");
            }
            default -> throw new IllegalStateException("Field " + field.getName()
                    + " of " + type.getDescriptor() + " has no value form in "
                    + version);
        }
    }

    /**
     * Writes a legacy static field item: the field index, the access
     * flags and the raw 64-bit constant value.
     */
    protected void writeStaticFieldItem(FieldId id, FieldDef field, EncodedValue value) {
        out.writeInt(getFieldIndex(id));
        out.writeInt(field.getAccessFlags());
        out.writeLong(staticFieldValue(field, value));
    }

    /**
     * Writes the legacy exception handler list of a code container,
     * flattening every try block into one 16-byte entry per covered
     * range and caught type pair, with the catch-all entry last.
     */
    protected int writeExceptionHandlerList(TryBlock[] tries) {
        out.alignPosition(4);
        int start = out.position();
        int tries_count = countTryEntries(tries);
        // The modern code_item tries_size is an unsigned short; a legacy
        // code item with more flattened entries than that is rejected
        // instead of silently overflowing the shared carrier
        WriterUtils.checkCodeItemUShort("tries count", tries_count);
        out.writeInt(tries_count);
        for (var block : tries) {
            int start_addr = block.getStartAddress();
            int end_addr = block.getEndAddress();
            for (var handler : block.getHandlers()) {
                writeExceptionHandlerEntry(start_addr, end_addr,
                        handler.getAddress(), handler.getExceptionType());
            }
            var catch_all = block.getCatchAllAddress();
            if (catch_all != null) {
                writeExceptionHandlerEntry(start_addr, end_addr,
                        catch_all, null);
            }
        }
        return start;
    }

    private void writeExceptionHandlerEntry(int start_addr, int end_addr,
                                            int handler_addr, TypeId exception) {
        out.writeInt(start_addr);
        out.writeInt(end_addr);
        out.writeInt(handler_addr);
        out.writeInt(exception == null ? NO_INDEX : getTypeIndex(exception));
    }

    /**
     * The number of exception handler entries a try block array
     * flattens to.
     */
    protected static int countTryEntries(TryBlock[] tries) {
        int out = 0;
        for (var block : tries) {
            out += block.getHandlers().size();
            if (block.getCatchAllAddress() != null) out++;
        }
        return out;
    }

    protected void writeChecksums(int file_size) {
        WriterUtils.writeChecksums(out, 0, file_size);
    }
}
