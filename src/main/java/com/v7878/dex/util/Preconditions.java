package com.v7878.dex.util;

import static com.v7878.dex.DexConstants.ACC_ABSTRACT;
import static com.v7878.dex.DexConstants.ACC_FINAL;
import static com.v7878.dex.DexConstants.ACC_NATIVE;
import static com.v7878.dex.DexConstants.ACC_PRIVATE;
import static com.v7878.dex.DexConstants.ACC_STATIC;
import static com.v7878.dex.DexConstants.ACC_STRICTFP;
import static com.v7878.dex.DexConstants.ACC_SYNCHRONIZED;
import static com.v7878.dex.DexConstants.ACC_VISIBILITY_MASK;
import static com.v7878.dex.DexConstants.ACC_VOLATILE;
import static com.v7878.dex.util.Checks.shouldNotReachHere;
import static com.v7878.dex.util.MathUtils.isPowerOfTwo;

import com.v7878.collections.IndexedSet;
import com.v7878.dex.AccessFlag;
import com.v7878.dex.Format;
import com.v7878.dex.Opcode;
import com.v7878.dex.immutable.bytecode.SwitchElement;

import java.util.List;

public class Preconditions {
    public static int getSwitchPayloadUnitCount(Opcode op, int element_count) {
        return switch (op.format()) {
            case MPackedSwitchPayload -> element_count + 4;
            case PackedSwitchPayload -> element_count * 2 + 4;
            case MSparseSwitchPayload -> element_count * 3 + 2;
            case SparseSwitchPayload -> element_count * 4 + 2;
            default -> throw shouldNotReachHere();
        };
    }

    public static int getArrayPayloadUnitCount(int element_width, int element_count) {
        return (element_count * element_width + 1) / 2 + 4;
    }

    private static boolean checkVisibilityFlags(int access_flags) {
        return isPowerOfTwo(access_flags & ACC_VISIBILITY_MASK);
    }

    public static int checkInnerClassAccessFlags(int access_flags) {
        if (!AccessFlag.isValidForInnerClass(access_flags)) {
            throw new IllegalArgumentException(
                    String.format("Bad inner class access flags: 0x%08X(%s)",
                            access_flags, AccessFlag.formatAccessFlagsForInnerClass(access_flags))
            );
        }
        if (!checkVisibilityFlags(access_flags)) {
            throw new IllegalArgumentException(
                    String.format("Inner class may have only one of public/protected/private: 0x%08X(%s)",
                            access_flags, AccessFlag.formatAccessFlagsForInnerClass(access_flags))
            );
        }
        return access_flags;
    }

    public static int checkClassAccessFlags(int access_flags) {
        if (!AccessFlag.isValidForClass(access_flags)) {
            throw new IllegalArgumentException(
                    String.format("Bad class access flags: 0x%08X(%s)",
                            access_flags, AccessFlag.formatAccessFlagsForClass(access_flags))
            );
        }
        // Note: private, protected and static never pass the class mask
        // above, so the "one visibility flag at most" rule needs no separate
        // check here. Abstract+final passes too: the dex verifier rejects
        // only non-Java bits, and accepting the combination is a deliberate
        // model choice – it lets us read a dex that the runtime also accepts;
        // the class then fails to load, a ClassLinker concern.
        return access_flags;
    }

    public static int checkMethodAccessFlags(int access_flags) {
        if (!AccessFlag.isValidForMethod(access_flags)) {
            throw new IllegalArgumentException(
                    String.format("Bad method access flags: 0x%08X(%s)",
                            access_flags, AccessFlag.formatAccessFlagsForMethod(access_flags))
            );
        }
        if (!checkVisibilityFlags(access_flags)) {
            throw new IllegalArgumentException(
                    String.format("Method may have only one of public/protected/private: 0x%08X(%s)",
                            access_flags, AccessFlag.formatAccessFlagsForMethod(access_flags))
            );
        }
        // An abstract method may not be private, static, final, native,
        // synchronized or strictfp (kForbidden in ART verifier)
        if ((access_flags & ACC_ABSTRACT) != 0
                && (access_flags & (ACC_PRIVATE | ACC_STATIC | ACC_FINAL
                | ACC_NATIVE | ACC_SYNCHRONIZED | ACC_STRICTFP)) != 0) {
            throw new IllegalArgumentException(
                    String.format("Abstract method may not have flags: 0x%08X(%s)",
                            access_flags, AccessFlag.formatAccessFlagsForMethod(access_flags))
            );
        }
        return access_flags;
    }

    public static int checkParamaterAccessFlags(int access_flags) {
        if (!AccessFlag.isValidForParameter(access_flags)) {
            throw new IllegalArgumentException(
                    String.format("Bad parameter access flags: 0x%08X(%s)",
                            access_flags, AccessFlag.formatAccessFlagsForParameter(access_flags))
            );
        }
        return access_flags;
    }

    public static int checkFieldAccessFlags(int access_flags) {
        if (!AccessFlag.isValidForField(access_flags)) {
            throw new IllegalArgumentException(
                    String.format("Bad field access flags: 0x%08X(%s)",
                            access_flags, AccessFlag.formatAccessFlagsForField(access_flags))
            );
        }
        if (!checkVisibilityFlags(access_flags)) {
            throw new IllegalArgumentException(
                    String.format("Field may have only one of public/protected/private: 0x%08X(%s)",
                            access_flags, AccessFlag.formatAccessFlagsForField(access_flags))
            );
        }
        // A field may not be volatile and final at the same time
        if ((access_flags & (ACC_FINAL | ACC_VOLATILE)) == (ACC_FINAL | ACC_VOLATILE)) {
            throw new IllegalArgumentException(
                    String.format("Field may not be final and volatile: 0x%08X(%s)",
                            access_flags, AccessFlag.formatAccessFlagsForField(access_flags))
            );
        }
        return access_flags;
    }

    /**
     * Placeholder: hiddenapi bits are version-dependent and stored verbatim.
     */
    public static int checkHiddenApiFlags(int hiddenapi_flags) {
        // TODO: check
        return hiddenapi_flags;
    }

    public static int checkMethodRegisterCount(int registerCount) {
        if ((registerCount & 0xFFFF0000) != 0) {
            throw new IllegalArgumentException(
                    String.format("Invalid register count: %d. Must be between 0 and 65535, inclusive", registerCount));
        }
        return registerCount;
    }

    public static Opcode checkFormat(Opcode opcode, String name, Format expected) {
        if (opcode.format() != expected) {
            throw new IllegalArgumentException(
                    String.format("Invalid opcode %s for %s format", opcode, name));
        }
        return opcode;
    }

    public static Opcode checkFormat(Opcode opcode, String name,
                                     Format expected1, Format expected2) {
        Format format = opcode.format();
        if (format != expected1 && format != expected2) {
            throw new IllegalArgumentException(
                    String.format("Invalid opcode %s for %s format", opcode, name));
        }
        return opcode;
    }

    public static Opcode checkFormat(Opcode opcode, String name, Format expected1,
                                     Format expected2, Format expected3) {
        Format format = opcode.format();
        if (format != expected1 && format != expected2 && format != expected3) {
            throw new IllegalArgumentException(
                    String.format("Invalid opcode %s for %s format", opcode, name));
        }
        return opcode;
    }

    public static Opcode checkFormat(Opcode opcode, String name, Format expected1,
                                     Format expected2, Format expected3, Format expected4) {
        Format format = opcode.format();
        if (format != expected1 && format != expected2
                && format != expected3 && format != expected4) {
            throw new IllegalArgumentException(
                    String.format("Invalid opcode %s for %s format", opcode, name));
        }
        return opcode;
    }

    public static int checkDebugAddrDiff(int addr_diff) {
        if (addr_diff <= 0) {
            throw new IllegalArgumentException(
                    String.format("Invalid address difference: %d. Must be greater than zero", addr_diff));
        }
        return addr_diff;
    }

    public static int checkDebugLine(int line) {
        // Note: the dex documentation requires the line to be at least 1.
        // The runtime does not check it, and some code generators historically
        // exploited that: they number lines from 0, which is invalid by the
        // format but accepted by the runtime
        if (line < 0) {
            throw new IllegalArgumentException(
                    String.format("Invalid line: %d. Must be greater than or equal to zero", line));
        }
        return line;
    }

    public static int checkCodeAddress(int address) {
        if (address < 0) {
            throw new IllegalArgumentException(
                    String.format("Invalid code address: %d. Must be greater than or equal to zero", address));
        }
        return address;
    }

    public static int checkUnitCount(int units) {
        if ((units & 0xFFFF0000) != 0) {
            throw new IllegalArgumentException(
                    String.format("Invalid unit count: %d. Must be between 0 and 65535, inclusive", units));
        }
        return units;
    }

    public static int checkNibbleRegister(int register) {
        if ((register & 0xFFFFFFF0) != 0) {
            throw new IllegalArgumentException(
                    String.format("Invalid register: v%d. Must be between v0 and v15, inclusive", register));
        }
        return register;
    }

    public static int checkByteRegister(int register) {
        if ((register & 0xFFFFFF00) != 0) {
            throw new IllegalArgumentException(
                    String.format("Invalid register: v%d. Must be between v0 and v255, inclusive", register));
        }
        return register;
    }

    public static int checkShortRegister(int register) {
        if ((register & 0xFFFF0000) != 0) {
            throw new IllegalArgumentException(
                    String.format("Invalid register: v%d. Must be between v0 and v65535, inclusive", register));
        }
        return register;
    }

    public static int checkNibbleIndex(int index) {
        if ((index & 0xFFFFFFF0) != 0) {
            throw new IllegalArgumentException(
                    String.format("Invalid index value: %d. Must be between 0 and 15, inclusive", index));
        }
        return index;
    }

    public static int checkNibbleLiteral(int literal) {
        if (literal < -8 || literal > 7) {
            throw new IllegalArgumentException(
                    String.format("Invalid literal value: %d. Must be between -8 and 7, inclusive", literal));
        }
        return literal;
    }

    public static int checkByteLiteral(int literal) {
        if (literal < -128 || literal > 127) {
            throw new IllegalArgumentException(
                    String.format("Invalid literal value: %d. Must be between -128 and 127, inclusive", literal));
        }
        return literal;
    }

    public static int checkShortLiteral(int literal) {
        if (literal < -32768 || literal > 32767) {
            throw new IllegalArgumentException(
                    String.format("Invalid literal value: %d. Must be between -32768 and 32767, inclusive", literal));
        }
        return literal;
    }

    public static int checkIntegerHatLiteral(int literal) {
        if ((literal & 0xFFFF) != 0) {
            throw new IllegalArgumentException(
                    String.format("Invalid literal value: %d. Low 16 bits must be zeroed out", literal));
        }
        return literal;
    }

    public static long checkLongHatLiteral(long literal) {
        if ((literal & 0xFFFFFFFFFFFFL) != 0) {
            throw new IllegalArgumentException(
                    String.format("Invalid literal value: %d. Low 48 bits must be zeroed out", literal));
        }
        return literal;
    }

    public static int checkByteCodeOffset(int offset) {
        if (offset < -128 || offset > 127) {
            throw new IllegalArgumentException(
                    String.format("Invalid code offset: %d. Must be between -128 and 127, inclusive", offset));
        }
        return offset;
    }

    public static int checkShortCodeOffset(int offset) {
        if (offset < -32768 || offset > 32767) {
            throw new IllegalArgumentException(
                    String.format("Invalid code offset: %d. Must be between -32768 and 32767, inclusive", offset));
        }
        return offset;
    }

    public static int checkCodeOffset24(int offset) {
        if (offset < -8388608 || offset > 8388607) {
            throw new IllegalArgumentException(
                    String.format("Invalid code offset: %d. Must be between -8388608 and 8388607, inclusive", offset));
        }
        return offset;
    }

    public static int check35cAnd45ccRegisterCount(int registerCount) {
        if (registerCount < 0 || registerCount > 5) {
            throw new IllegalArgumentException(
                    String.format("Invalid register count: %d. Must be between 0 and 5, inclusive", registerCount));
        }
        return registerCount;
    }

    public static int check34cOrExecuteInlineRegisterCount(int registerCount) {
        if (registerCount < 0 || registerCount > 4) {
            throw new IllegalArgumentException(
                    String.format("Invalid register count: %d. Must be between 0 and 4, inclusive", registerCount));
        }
        return registerCount;
    }

    public static int check25xRegisterCount(int registerCount) {
        if (registerCount < 0 || registerCount > 4) {
            throw new IllegalArgumentException(
                    String.format("Invalid register count: %d. Must be between 0 and 4, inclusive", registerCount));
        }
        return registerCount;
    }

    public static int checkByteRegisterRangeCount(int registerCount) {
        if ((registerCount & 0xFFFFFF00) != 0) {
            throw new IllegalArgumentException(
                    String.format("Invalid register count: %d. Must be between 0 and 255, inclusive", registerCount));
        }
        return registerCount;
    }

    public static int checkShortRegisterRangeCount(int registerCount) {
        if ((registerCount & 0xFFFF0000) != 0) {
            throw new IllegalArgumentException(
                    String.format("Invalid register count: %d. Must be between 0 and 65535, inclusive", registerCount));
        }
        return registerCount;
    }

    public static int checkRawIndex(int index) {
        if ((index & 0xFFFF0000) != 0) {
            throw new IllegalArgumentException(
                    String.format("Invalid raw index: %d. Must be between 0 and 65535, inclusive", index));
        }
        return index;
    }

    public static IndexedSet<SwitchElement> checkSequentialOrderedKeys(IndexedSet<SwitchElement> elements) {
        Integer previousKey = null;
        for (SwitchElement element : elements) {
            int key = element.getKey();
            if (previousKey != null && previousKey + 1 != key) {
                throw new IllegalArgumentException("SwitchElement set is not sequential and ordered");
            }
            previousKey = key;
        }
        return elements;
    }

    // TODO: simplify
    public static <L extends Number> List<L> checkArrayPayloadElements(int elementWidth, List<L> elements) {
        switch (elementWidth) {
            case 1 -> {
                for (Number element : elements) {
                    if (!(element instanceof Byte)) {
                        throw new IllegalArgumentException(
                                String.format("Invalid array payload element type for width %d: %s. Must be byte",
                                        elementWidth, element.getClass()));
                    }
                }
            }
            case 2 -> {
                for (Number element : elements) {
                    if (!(element instanceof Short)) {
                        throw new IllegalArgumentException(
                                String.format("Invalid array payload element type for width %d: %s. Must be short",
                                        elementWidth, element.getClass()));
                    }
                }
            }
            case 4 -> {
                for (Number element : elements) {
                    if (!(element instanceof Integer)) {
                        throw new IllegalArgumentException(
                                String.format("Invalid array payload element type for width %d: %s. Must be int",
                                        elementWidth, element.getClass()));
                    }
                }
            }
            case 8 -> {
                for (Number element : elements) {
                    if (!(element instanceof Long)) {
                        throw new IllegalArgumentException(
                                String.format("Invalid array payload element type for width %d: %s. Must be long",
                                        elementWidth, element.getClass()));
                    }
                }
            }
            default -> throw new IllegalArgumentException(
                    String.format("Not a valid element width: %d", elementWidth));
        }
        return elements;
    }
}
