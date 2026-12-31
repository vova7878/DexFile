package com.v7878.dex.immutable.bytecode;

import static com.v7878.dex.Format.MPackedSwitchPayload;
import static com.v7878.dex.Format.MSparseSwitchPayload;
import static com.v7878.dex.Format.PackedSwitchPayload;
import static com.v7878.dex.Format.SparseSwitchPayload;
import static com.v7878.dex.util.Checks.shouldNotReachHere;

import com.v7878.collections.IndexedSet;
import com.v7878.dex.Internal;
import com.v7878.dex.Opcode;
import com.v7878.dex.immutable.bytecode.iface.SwitchPayloadInstruction;
import com.v7878.dex.util.CollectionUtils;
import com.v7878.dex.util.MemberUtils;
import com.v7878.dex.util.Preconditions;

import java.util.Objects;
import java.util.stream.Collectors;

public final class SwitchPayload extends Instruction implements SwitchPayloadInstruction {
    private final IndexedSet<SwitchElement> elements;

    private SwitchPayload(Opcode opcode, IndexedSet<SwitchElement> elements) {
        super(Preconditions.checkFormat(opcode, "SwitchPayload",
                PackedSwitchPayload, SparseSwitchPayload,
                MPackedSwitchPayload, MSparseSwitchPayload));
        Objects.requireNonNull(elements);
        if (opcode.format() == MPackedSwitchPayload || opcode.format() == MSparseSwitchPayload) {
            for (var element : elements) {
                Preconditions.checkShortCodeOffset(element.getOffset());
            }
        }
        this.elements = elements.freeze();
    }

    @Internal
    public static SwitchPayload raw(Opcode opcode, IndexedSet<SwitchElement> elements) {
        return new SwitchPayload(opcode, elements);
    }

    /**
     * {@code null} is treated as an empty collection.
     *
     * @throws IllegalArgumentException if a milestone switch target offset does not fit
     *                                  in a signed 16-bit code-unit displacement
     */
    public static SwitchPayload of(Opcode opcode, Iterable<SwitchElement> elements) {
        Preconditions.checkFormat(opcode, "SwitchPayload",
                PackedSwitchPayload, SparseSwitchPayload,
                MPackedSwitchPayload, MSparseSwitchPayload);
        var result = MemberUtils.toSwitchElementSet(elements);
        return new SwitchPayload(opcode, switch (opcode.format()) {
            case MPackedSwitchPayload, PackedSwitchPayload ->
                    Preconditions.checkSequentialOrderedKeys(result);
            case MSparseSwitchPayload, SparseSwitchPayload -> result;
            default -> throw shouldNotReachHere();
        });
    }

    @Override
    public IndexedSet<SwitchElement> getSwitchElements() {
        return elements;
    }

    @Override
    public int getUnitCount() {
        var size = getSwitchElements().size();
        return Preconditions.getSwitchPayloadUnitCount(getOpcode(), size);
    }

    @Override
    public int hashCode() {
        int h = 1;
        h = 31 * h + Objects.hashCode(getOpcode());
        h = 31 * h + Objects.hashCode(getSwitchElements());
        return h;
    }

    @Override
    public boolean equals(Object obj) {
        if (obj == this) return true;
        return obj instanceof SwitchPayload other
                && Objects.equals(getOpcode(), other.getOpcode())
                && CollectionUtils.setEquals(getSwitchElements(), other.getSwitchElements());
    }

    @Override
    public String toString() {
        var builder = new StringBuilder();
        builder.append(getName());
        builder.append(" {");
        var cases = elements;
        if (!cases.isEmpty()) {
            builder.append(cases.stream().map(Objects::toString)
                    .collect(Collectors.joining("\n\t", "\n\t", "\n")));
        }
        builder.append("}");
        return builder.toString();
    }
}
