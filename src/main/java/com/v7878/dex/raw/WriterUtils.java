package com.v7878.dex.raw;

import static com.v7878.dex.DexConstants.ACC_OPTIMIZED;
import static com.v7878.dex.DexConstants.ACC_VERIFIED;
import static com.v7878.dex.DexOffsets.CHECKSUM_DATA_START_OFFSET;
import static com.v7878.dex.DexOffsets.CHECKSUM_OFFSET;
import static com.v7878.dex.DexOffsets.COMPACT_HEADER_SIZE;
import static com.v7878.dex.DexOffsets.DATA_SIZE_OFFSET;
import static com.v7878.dex.DexOffsets.DATA_START_OFFSET;
import static com.v7878.dex.DexOffsets.SIGNATURE_DATA_START_OFFSET;
import static com.v7878.dex.DexOffsets.SIGNATURE_OFFSET;

import com.v7878.dex.WriteOptions;
import com.v7878.dex.immutable.ClassDef;
import com.v7878.dex.immutable.TypeId;
import com.v7878.dex.immutable.bytecode.Instruction;
import com.v7878.dex.io.ByteArrayIO;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.zip.Adler32;

/**
 * Writer helpers shared by the modern and the legacy dex writers.
 */
public final class WriterUtils {
    private WriterUtils() {
    }

    /**
     * Anchor loads of the single-dex capacity surface, measured on a
     * combined corpus of seven Android applications (315,794 classes,
     * written with default options at DEX038). At ANCHOR_LOADS[i], the
     * largest class set that still balances into one dex holds Nbind[i]
     * classes and takes WALL[i] bytes; ANCHOR_SLOPE[i] = WALL[i] /
     * Nbind[i] is the boundary chord slope in bytes per class, and
     * ANCHOR_S_CAP[i] = 1.4 * WALL[i] carries the headroom real balanced
     * dexes need: they mix class sizes, which fills the method pool
     * with the small classes' methods while the large ones carry the
     * bytes, so a mixed dex at its wall is up to 1.4x larger than a
     * uniform-size cohort at the same load. The top row is the
     * giant-class regime and gets no headroom: its cap is measured
     * directly.
     */
    private static final float[] ANCHOR_LOADS = {
            0f, 0.1f, 0.25f, 0.5f, 0.75f, 0.9f, 0.95f, 0.975f, 1f};

    private static final long[] ANCHOR_S_CAP = {
            10725691L, 10128586L, 10713405L, 10596578L, 11649366L,
            12319429L, 11997507L, 11775624L, 14215304L};

    private static final double[] ANCHOR_SLOPE = {
            150.75, 176.44, 309.41, 601.19, 1165.24,
            2318.73, 3626.60, 5479.58, 46455.24};

    /**
     * The measured size of an empty dex and the floor of the estimate;
     * ByteArrayIO starts at 4 KiB when created without a capacity.
     */
    private static final long EMPTY_DEX_SIZE = 144L;

    private static final int MIN_CAPACITY = 4096;

    /**
     * The debug-off surface multiplier: without debug info every wall and
     * chord of the capacity surface shrinks by this factor (measured
     * 0.928..0.996 across the anchor loads, 0.985 in the body median).
     */
    private static final double DEBUG_OFF_FACTOR = 0.985;

    private static final int MAX_CAPACITY = Integer.MAX_VALUE - 8;

    /**
     * Initial output buffer capacity for writing a dex: a statistical
     * prior built from the class count and the class size hint of the
     * options. The estimate never affects the written bytes; a wrong
     * value only costs growth of the output buffer. Both factors of the
     * surface are interpolated linearly between the anchor loads, except
     * the top bracket above 0.975: it is the giant-class regime, where the
     * measured slope jumps 8.5x, so the last anchor row is used verbatim
     * and over-allocates that bracket, the safe direction. Writing without
     * debug info scales the whole surface by DEBUG_OFF_FACTOR.
     */
    public static int estimateOutputSize(WriteOptions options, int class_count) {
        float load = options.getClassSizeHint();
        final double slope;
        final long cap;
        if (load > 0.975f) {
            slope = ANCHOR_SLOPE[ANCHOR_LOADS.length - 1];
            cap = ANCHOR_S_CAP[ANCHOR_LOADS.length - 1];
        } else {
            int i = 1;
            while (ANCHOR_LOADS[i] < load) {
                i++;
            }
            float t = (load - ANCHOR_LOADS[i - 1])
                    / (ANCHOR_LOADS[i] - ANCHOR_LOADS[i - 1]);
            slope = ANCHOR_SLOPE[i - 1]
                    + t * (ANCHOR_SLOPE[i] - ANCHOR_SLOPE[i - 1]);
            cap = Math.round(ANCHOR_S_CAP[i - 1]
                    + t * (ANCHOR_S_CAP[i] - ANCHOR_S_CAP[i - 1]));
        }
        double chord = slope;
        long wall = cap;
        if (!options.hasDebugInfo()) {
            // without debug info the binding pools stay the same (methods
            // bind in the body, fields at the top) and only the debug
            // streams disappear: the measured wall ratio is 0.928..0.996
            // with a 3.3% spread over the body loads, so one multiplier
            // covers the whole surface, over-allocating the giant regime
            chord *= DEBUG_OFF_FACTOR;
            wall = Math.round(wall * DEBUG_OFF_FACTOR);
        }
        long estimate = EMPTY_DEX_SIZE + (long) (chord * class_count);
        estimate = Math.min(estimate, wall);
        if (estimate < MIN_CAPACITY) {
            estimate = MIN_CAPACITY;
        }
        return (int) Math.min(estimate, MAX_CAPACITY);
    }

    /**
     * The code-unit size of an instruction list, negated with {@code ~}
     * when the list contains payload instructions.
     */
    public static int countCodeUnits(List<Instruction> insns) {
        boolean has_payloads = false;
        int out = 0;
        for (var tmp : insns) {
            out += tmp.getUnitCount();
            has_payloads = has_payloads || tmp.getOpcode().isPayload();
        }
        return has_payloads ? ~out : out;
    }

    public static void checkCodeItemUShort(String field, int value) {
        if (value < 0 || value > 0xFFFF) {
            throw new IllegalStateException("Unable to write code item "
                    + field + " " + value
                    + ": value does not fit into unsigned short");
        }
    }

    /**
     * ACC_VERIFIED and ACC_OPTIMIZED are ODEX-only markers: they are
     * written only for a Dalvik target with odex instructions.
     */
    public static void checkOdexClassFlags(WriteOptions options,
                                           TypeId type, int access_flags) {
        int odex_flags = access_flags & (ACC_VERIFIED | ACC_OPTIMIZED);
        if (odex_flags == 0
                || (options.isTargetForDalvik() && options.hasOdexInstructions())) {
            return;
        }
        throw new IllegalStateException(String.format(
                "Class %s has odex access flags 0x%08X,"
                        + " expected a Dalvik target with odex instructions",
                type.getDescriptor(), odex_flags));
    }

    /**
     * One frame of the class-sorting walk: a type to visit or, once its
     * superclass and interfaces are done, a container to emit.
     */
    private record Frame<T>(TypeId type, T container) {
    }

    /**
     * "The classes must be ordered such that a given class's superclass and
     * implemented interfaces appear in the list earlier than the referring class".
     */
    public static <T> List<T> sort(List<T> class_defs, Function<T, ClassDef> value) {
        Map<TypeId, T> map = new LinkedHashMap<>();
        for (var container : class_defs) {
            var type = value.apply(container).getType();
            if (map.putIfAbsent(type, container) != null) {
                throw new IllegalStateException(
                        "Duplicated class: " + type.getDescriptor());
            }
        }

        // The recursion of the hierarchy walk is flattened into a two-phase
        // stack: a type is first visited (children pushed above the emit
        // frame), then emitted once its superclass and interfaces are done.
        var stack = new ArrayList<Frame<T>>(class_defs.size());
        var queue = new LinkedHashSet<TypeId>();
        var out = new ArrayList<T>(class_defs.size());

        for (var container : class_defs) {
            stack.add(new Frame<>(value.apply(container).getType(), null));
        }
        while (!stack.isEmpty()) {
            var frame = stack.remove(stack.size() - 1);
            var type = frame.type();
            if (frame.container() != null) {
                out.add(frame.container());
                queue.remove(type);
                continue;
            }
            if (!queue.add(type)) {
                throw new IllegalStateException("Cycle: "
                        + Stream.concat(queue.stream(), Stream.of(type))
                        .map(Object::toString)
                        .collect(Collectors.joining(" -> ", "[", "]")));
            }
            var container = map.remove(type);
            if (container == null) {
                queue.remove(type);
                continue;
            }
            stack.add(new Frame<>(type, container));
            var def = value.apply(container);
            // LIFO order: the superclass lands on top and is walked first,
            // then the interfaces, then the class itself is emitted.
            for (int i = def.getInterfaces().size() - 1; i >= 0; i--) {
                stack.add(new Frame<>(def.getInterfaces().get(i), null));
            }
            var superclass = def.getSuperclass();
            if (superclass != null) {
                stack.add(new Frame<>(superclass, null));
            }
        }

        assert out.size() == class_defs.size();
        return out;
    }

    private static void writeSignature(ByteArrayIO buffer, int header_offset, int file_size) {
        Objects.requireNonNull(buffer);
        buffer.position(header_offset + SIGNATURE_OFFSET);
        MessageDigest md;
        try {
            md = MessageDigest.getInstance("SHA-1");
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException("Unable to find SHA-1 MessageDigest", e);
        }
        buffer.updateDigest(md, header_offset + SIGNATURE_DATA_START_OFFSET,
                file_size - SIGNATURE_DATA_START_OFFSET);
        buffer.writeByteArray(md.digest());
    }

    static void writeCompactChecksums(ByteArrayIO buffer, int file_size, int data_off, int data_size) {
        // The model has no source dex signature to copy into the compact header.
        writeSignature(buffer, 0, file_size);

        // ART CompactDexFile::CalculateChecksum excludes the data location and size.
        buffer.position(0);
        byte[] header = buffer.readByteArray(COMPACT_HEADER_SIZE);
        Arrays.fill(header, CHECKSUM_OFFSET, CHECKSUM_OFFSET + Integer.BYTES, (byte) 0);
        Arrays.fill(header, DATA_SIZE_OFFSET, DATA_START_OFFSET + Integer.BYTES, (byte) 0);
        var adler = new Adler32();
        adler.update(header);
        int checksum = (int) adler.getValue();
        adler.reset();
        buffer.updateDigest(adler, COMPACT_HEADER_SIZE, file_size - COMPACT_HEADER_SIZE);
        checksum = (checksum * 31) ^ (int) adler.getValue();
        adler.reset();
        buffer.updateDigest(adler, data_off, data_size);
        checksum = (checksum * 31) ^ (int) adler.getValue();
        buffer.position(CHECKSUM_OFFSET);
        buffer.writeInt(checksum);
    }

    public static void writeChecksums(ByteArrayIO buffer, int header_offset,
                                      int file_size) {
        writeSignature(buffer, header_offset, file_size);
        buffer.position(header_offset + CHECKSUM_OFFSET);
        Adler32 adler = new Adler32();
        int adler_length = file_size - CHECKSUM_DATA_START_OFFSET;
        buffer.updateDigest(adler, header_offset + CHECKSUM_DATA_START_OFFSET, adler_length);
        buffer.writeInt((int) adler.getValue());
    }
}
