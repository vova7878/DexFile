package com.v7878.dex.raw;

import static com.v7878.dex.DexConstants.ACC_OPTIMIZED;
import static com.v7878.dex.DexConstants.ACC_VERIFIED;
import static com.v7878.dex.DexOffsets.CHECKSUM_DATA_START_OFFSET;
import static com.v7878.dex.DexOffsets.CHECKSUM_OFFSET;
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

    public static void writeChecksums(ByteArrayIO buffer, int header_offset,
                                      int file_size) {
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

        buffer.position(header_offset + CHECKSUM_OFFSET);
        Adler32 adler = new Adler32();
        int adler_length = file_size - CHECKSUM_DATA_START_OFFSET;
        buffer.updateDigest(adler, header_offset + CHECKSUM_DATA_START_OFFSET, adler_length);
        buffer.writeInt((int) adler.getValue());
    }
}
