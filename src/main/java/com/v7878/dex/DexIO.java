package com.v7878.dex;

import static com.v7878.dex.util.Checks.checkIndex;

import com.v7878.collections.IndexedSet;
import com.v7878.dex.immutable.Annotatable;
import com.v7878.dex.immutable.Annotation;
import com.v7878.dex.immutable.CallSiteId;
import com.v7878.dex.immutable.ClassDef;
import com.v7878.dex.immutable.Dex;
import com.v7878.dex.immutable.FieldId;
import com.v7878.dex.immutable.MethodHandleId;
import com.v7878.dex.immutable.MethodId;
import com.v7878.dex.immutable.ProtoId;
import com.v7878.dex.immutable.TypeId;
import com.v7878.dex.io.ByteArrayIO;
import com.v7878.dex.io.ByteArrayInput;
import com.v7878.dex.raw.DexBalancer;
import com.v7878.dex.raw.DexReader;
import com.v7878.dex.raw.DexReader.ClassDefHeader;
import com.v7878.dex.raw.DexWriter;
import com.v7878.dex.raw.MapItem;
import com.v7878.dex.raw.SharedData;
import com.v7878.dex.raw.WriterUtils;
import com.v7878.dex.raw.legacy.Dex007Reader.ClassDefHeader007;
import com.v7878.dex.raw.legacy.Dex009Reader.ClassDefHeader009;
import com.v7878.dex.raw.legacy.Dex012Reader.ClassDefHeader012;
import com.v7878.dex.raw.legacy.Dex013Reader.ClassDefHeader013;
import com.v7878.dex.raw.legacy.LegacyDexWriter;
import com.v7878.dex.util.EmptyArrays;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Reads and writes dex files and containers. Reading does not verify the
 * checksum or signature stored in the header.
 */
public final class DexIO {
    private DexIO() {
    }

    public sealed interface DexMapEntry permits MapItem {
        int type();

        int size();

        int offset();
    }

    public sealed interface ClassHeader extends Annotatable permits ClassDef, ClassDefHeader,
            ClassDefHeader007, ClassDefHeader009, ClassDefHeader012, ClassDefHeader013 {
        TypeId getType();

        int getAccessFlags();

        TypeId getSuperclass();

        List<TypeId> getInterfaces();

        IndexedSet<Annotation> getAnnotations();
    }

    /**
     * A lazy view of a dex file. Keep the input array unchanged while using the
     * cache or its lists. Malformed content may raise {@link InvalidDexFile}
     * when the affected element is first accessed.
     */
    public sealed interface DexReaderCache permits DexReader {
        private static <T> T getValue(List<T> section, int index, String name) {
            checkIndex(index, section.size(), name);
            return section.get(index);
        }

        DexVersion version();

        /**
         * Returns the byte count declared by this header's {@code file_size}.
         * In a DEX041 container, add it to the current header offset to reach
         * the next header or the end of the container. Shared data referenced
         * by this component may lie outside that span.
         */
        int getFileSize();

        List<String> getStrings();

        List<TypeId> getTypes();

        List<FieldId> getFields();

        List<ProtoId> getProtos();

        List<MethodId> getMethods();

        List<? extends ClassHeader> getClassHeaders();

        List<ClassDef> getClasses();

        List<MethodHandleId> getMethodHandles();

        List<CallSiteId> getCallSites();

        List<? extends DexMapEntry> getMapItems();

        default int getStringCount() {
            return getStrings().size();
        }

        default int getTypeCount() {
            return getTypes().size();
        }

        default int getFieldCount() {
            return getFields().size();
        }

        default int getProtoCount() {
            return getProtos().size();
        }

        default int getMethodCount() {
            return getMethods().size();
        }

        default int getClassHeaderCount() {
            return getClassHeaders().size();
        }

        default int getClassCount() {
            return getClasses().size();
        }

        default int getMethodHandleCount() {
            return getMethodHandles().size();
        }

        default int getCallSiteCount() {
            return getCallSites().size();
        }

        default String getString(int index) {
            return getValue(getStrings(), index, "string");
        }

        default TypeId getType(int index) {
            return getValue(getTypes(), index, "type");
        }

        default FieldId getField(int index) {
            return getValue(getFields(), index, "field");
        }

        default ProtoId getProto(int index) {
            return getValue(getProtos(), index, "proto");
        }

        default MethodId getMethod(int index) {
            return getValue(getMethods(), index, "method");
        }

        default ClassHeader getClassHeader(int index) {
            return DexReaderCache.getValue(getClassHeaders(), index, "class header");
        }

        default ClassDef getClass(int index) {
            return getValue(getClasses(), index, "class");
        }

        default MethodHandleId getMethodHandle(int index) {
            return getValue(getMethodHandles(), index, "method handle");
        }

        default CallSiteId getCallSite(int index) {
            return getValue(getCallSites(), index, "callsite");
        }

        // TODO: Other sections?
    }

    public static class InvalidDexFile extends RuntimeException {
        public InvalidDexFile() {
        }

        public InvalidDexFile(String message) {
            super(message);
        }

        public InvalidDexFile(String message, Throwable cause) {
            super(message, cause);
        }

        public InvalidDexFile(Throwable cause) {
            super(cause);
        }
    }

    public static class NotADexFile extends RuntimeException {
        public NotADexFile() {
        }

        public NotADexFile(String message) {
            super(message);
        }

        public NotADexFile(String message, Throwable cause) {
            super(message, cause);
        }

        public NotADexFile(Throwable cause) {
            super(cause);
        }
    }

    /**
     * Wraps a raw file-content error into an {@link InvalidDexFile} that carries
     * the raw message; an error that is already wrapped passes through.
     */
    private static RuntimeException wrapInvalidDexFile(RuntimeException e) {
        if (e instanceof NotADexFile || e instanceof InvalidDexFile) {
            return e;
        }
        return new InvalidDexFile(e.getMessage(), e);
    }

    // The content_offset parameter should always be 0.
    // Other values can be used to read obfuscated dex files.
    public static DexReaderCache readCache(ReadOptions options, byte[] data, int data_offset,
                                           int header_offset, int content_offset) {
        Objects.requireNonNull(options);
        Objects.requireNonNull(data);
        options.validate();
        if (header_offset < 0) {
            throw new IllegalArgumentException("Negative header offset");
        }
        var input = new ByteArrayInput(data).duplicateAt(data_offset).markAsStart();
        try {
            return new DexReader(options, input, header_offset, content_offset);
        } catch (RuntimeException e) {
            throw wrapInvalidDexFile(e);
        }
    }

    /**
     * Opens a component whose header starts at {@code header_offset} bytes
     * relative to {@code data_offset} in the input array.
     */
    public static DexReaderCache readCache(ReadOptions options, byte[] data,
                                           int data_offset, int header_offset) {
        return readCache(options, data, data_offset, header_offset, 0);
    }

    public static DexReaderCache readCache(byte[] data) {
        return readCache(ReadOptions.defaultOptions(), data, 0, 0);
    }

    /**
     * Repeated indices produce repeated classes; no uniqueness check.
     */
    public static Dex read(ReadOptions options, byte[] data,
                           int data_offset, int header_offset, int[] ids) {
        var reader = readCache(options, data, data_offset, header_offset);
        var classes = reader.getClasses();
        if (ids != null) {
            for (int idx : ids) {
                checkIndex(idx, classes.size(), "class");
            }
        }
        try {
            if (ids == null) {
                return Dex.of(classes);
            }
            var out = new ArrayList<ClassDef>(ids.length);
            for (int idx : ids) {
                out.add(classes.get(idx));
            }
            return Dex.raw(Collections.unmodifiableList(out));
        } catch (RuntimeException e) {
            throw wrapInvalidDexFile(e);
        }
    }

    /**
     * Same as {@link #read(ReadOptions, byte[], int, int, int[])} with {@code null} ids.
     */
    public static Dex read(ReadOptions options, byte[] data,
                           int data_offset, int header_offset) {
        return read(options, data, data_offset, header_offset, null);
    }

    public static Dex read(byte[] data) {
        return read(ReadOptions.defaultOptions(), data, 0, 0);
    }

    /**
     * Opens all components in order. The container must occupy the entire
     * remainder of the input array starting at {@code data_offset}.
     */
    public static DexReaderCache[] readDexContainerCache(ReadOptions options, byte[] data, int data_offset) {
        Objects.requireNonNull(options);
        Objects.requireNonNull(data);
        options.validate();
        var input = new ByteArrayInput(data).duplicateAt(data_offset).markAsStart();
        if (input.size() == 0) {
            throw new NotADexFile("Empty dex container");
        }
        var readers = new ArrayList<DexReader>();
        try {
            int header_offset = 0;
            while (header_offset != input.size()) {
                var reader = new DexReader(options, input, header_offset, 0);
                readers.add(reader);
                int next_offset = header_offset + reader.getFileSize();
                if (next_offset <= header_offset) {
                    throw new InvalidDexFile(String.format(
                            "Dex container component at offset %d has invalid size %d",
                            header_offset, reader.getFileSize()));
                }
                header_offset = next_offset;
            }
            return readers.toArray(EmptyArrays.DEX_READER_CACHE);
        } catch (RuntimeException e) {
            throw wrapInvalidDexFile(e);
        }
    }

    // TODO?: public static Dex[] readDexContainer(ReadOptions options, byte[] data, int[][] ids) {}

    public static Dex[] readDexContainer(ReadOptions options, byte[] data, int data_offset) {
        var readers = readDexContainerCache(options, data, data_offset);
        var out = new Dex[readers.length];
        try {
            for (int i = 0; i < out.length; i++) {
                out[i] = Dex.of(readers[i].getClasses());
            }
        } catch (RuntimeException e) {
            throw wrapInvalidDexFile(e);
        }
        return out;
    }

    /**
     * Appends dex files to {@code dexes} and returns the number of classes
     * consumed from the start of {@code classes}, leaving that list unchanged.
     * Set {@code last} to include the final partial batch.
     */
    public static int balance(WriteOptions options, List<ClassDef> classes,
                              List<Dex> dexes, boolean last) {
        var version = options.getDexVersion();
        if (version.isMilestone()) {
            // TODO
            throw new IllegalArgumentException("Unsupported dex version: " + version);
        }
        return DexBalancer.balance(classes, dexes, options, last);
    }

    /**
     * Like {@link #balance}, removing the consumed prefix from {@code classes}.
     */
    public static void balanceMove(WriteOptions options, List<ClassDef> classes,
                                   List<Dex> dexes, boolean last) {
        int count = balance(options, classes, dexes, last);
        classes.subList(0, count).clear();
    }

    public static List<Dex> balanceAll(WriteOptions options, List<ClassDef> classes) {
        var dexes = new ArrayList<Dex>();
        balance(options, classes, dexes, true);
        return Collections.unmodifiableList(dexes);
    }

    public static byte[] write(WriteOptions options, Dex data) {
        Objects.requireNonNull(options);
        Objects.requireNonNull(data);
        if (options.getDexVersion().isMilestone()) {
            return LegacyDexWriter.write(options, data);
        }
        var io = new ByteArrayIO(WriterUtils.estimateOutputSize(
                options, data.getClasses().size()));
        var shared_data = new SharedData();
        DexWriter writer = new DexWriter(options,
                shared_data, io, data, true);
        writer.writePreContent();
        writer.writeContent();
        writer.finish();
        return io.toByteArray();
    }

    public static byte[] write(Dex data) {
        return write(WriteOptions.defaultOptions(), data);
    }

    public static byte[] writeDexContainer(WriteOptions options, Dex... data) {
        Objects.requireNonNull(data);
        if (data.length == 0) {
            throw new IllegalArgumentException(
                    "At least one dex component is required");
        }
        var version = options.getDexVersion();
        if (!version.isDexContainer()) {
            throw new IllegalArgumentException(
                    "Illegal dex container version " + version);
        }
        for (var dex : data) Objects.requireNonNull(dex);
        // components share string data, so the per-component sum
        // over-estimates the container, which is the safe direction for
        // a capacity hint
        long capacity = 0;
        for (var dex : data) {
            capacity += WriterUtils.estimateOutputSize(
                    options, dex.getClasses().size());
        }
        var io = new ByteArrayIO((int) Math.min(capacity, Integer.MAX_VALUE - 8L));
        var shared_data = new SharedData();
        var writers = new DexWriter[data.length];
        for (int i = 0; i < data.length; i++) {
            writers[i] = new DexWriter(options, shared_data,
                    io, data[i], i == data.length - 1);
        }
        for (var writer : writers) {
            writer.writePreContent();
        }
        for (var writer : writers) {
            writer.writeContent();
        }
        for (var writer : writers) {
            writer.finish();
        }
        return io.toByteArray();
    }
}
