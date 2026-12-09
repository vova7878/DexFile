package com.v7878.dex.raw;

import static com.v7878.dex.DexOffsets.PAYLOAD_INSTRUCTION_ALIGNMENT;
import static com.v7878.dex.util.Checks.shouldNotReachHere;
import static com.v7878.dex.util.MathUtils.hwidth32;
import static com.v7878.dex.util.MathUtils.hwidth64;
import static com.v7878.dex.util.MathUtils.swidth;
import static com.v7878.dex.util.MathUtils.uwidth;

import com.v7878.collections.IndexedSet;
import com.v7878.dex.ReferenceType;
import com.v7878.dex.immutable.CallSiteId;
import com.v7878.dex.immutable.FieldId;
import com.v7878.dex.immutable.MethodHandleId;
import com.v7878.dex.immutable.MethodId;
import com.v7878.dex.immutable.ProtoId;
import com.v7878.dex.immutable.TypeId;
import com.v7878.dex.immutable.bytecode.ArrayPayload;
import com.v7878.dex.immutable.bytecode.Instruction;
import com.v7878.dex.immutable.bytecode.InstructionN0ci;
import com.v7878.dex.immutable.bytecode.InstructionN0t;
import com.v7878.dex.immutable.bytecode.InstructionN0x;
import com.v7878.dex.immutable.bytecode.InstructionN1c;
import com.v7878.dex.immutable.bytecode.InstructionN1i;
import com.v7878.dex.immutable.bytecode.InstructionN1l;
import com.v7878.dex.immutable.bytecode.InstructionN1p;
import com.v7878.dex.immutable.bytecode.InstructionN1t;
import com.v7878.dex.immutable.bytecode.InstructionN1x;
import com.v7878.dex.immutable.bytecode.InstructionN2c;
import com.v7878.dex.immutable.bytecode.InstructionN2i;
import com.v7878.dex.immutable.bytecode.InstructionN2t;
import com.v7878.dex.immutable.bytecode.InstructionN2x;
import com.v7878.dex.immutable.bytecode.InstructionN3x;
import com.v7878.dex.immutable.bytecode.InstructionNrc;
import com.v7878.dex.immutable.bytecode.InstructionNrcc;
import com.v7878.dex.immutable.bytecode.InstructionNv4c;
import com.v7878.dex.immutable.bytecode.InstructionNv5c;
import com.v7878.dex.immutable.bytecode.InstructionNv5cc;
import com.v7878.dex.immutable.bytecode.InstructionNv5x;
import com.v7878.dex.immutable.bytecode.InstructionRaw0c;
import com.v7878.dex.immutable.bytecode.InstructionRaw0tt;
import com.v7878.dex.immutable.bytecode.InstructionRaw0x;
import com.v7878.dex.immutable.bytecode.SwitchElement;
import com.v7878.dex.immutable.bytecode.SwitchPayload;
import com.v7878.dex.io.RandomOutput;

import java.util.Objects;

public class InstructionWriter {
    public static void writeInstruction(Instruction instruction, InstructionContext writer, RandomOutput out) {
        var opcode = instruction.getOpcode();
        int op = (opcode.isRaw() && !opcode.isRawWrapper()) ?
                -1 : writer.opcodes().getOpcodeValue(opcode);
        switch (opcode.format()) {
            case Format10t -> write_10t(((InstructionN0t) instruction), out, op);
            case Format10x -> write_10x(((InstructionN0x) instruction), out, op);
            case Format11n -> write_11n(((InstructionN1i) instruction), out, op);
            case Format11p -> write_11p(((InstructionN1p) instruction), out, op);
            case Format11x -> write_11x(((InstructionN1x) instruction), out, op);
            case Format12x -> write_12x(((InstructionN2x) instruction), out, op);
            case Format20bc -> write_20bc(((InstructionN0ci) instruction), writer, out, op);
            case Format20t -> write_20t_16(((InstructionN0t) instruction), out, op);
            case Format20t_24 -> write_20t_24(((InstructionN0t) instruction), out, op);
            case Format21c -> write_21c(((InstructionN1c) instruction), writer, out, op);
            case Format21ih -> write_21ih(((InstructionN1i) instruction), out, op);
            case Format21lh -> write_21lh(((InstructionN1l) instruction), out, op);
            case Format21s -> write_21s(((InstructionN1i) instruction), out, op);
            case Format21t -> write_21t(((InstructionN1t) instruction), out, op);
            case Format22b -> write_22b(((InstructionN2i) instruction), out, op);
            case Format22c -> write_22c(((InstructionN2c) instruction), writer, out, op);
            case Format22s -> write_22s(((InstructionN2i) instruction), out, op);
            case Format22t -> write_22t(((InstructionN2t) instruction), out, op);
            case Format22x -> write_22x(((InstructionN2x) instruction), out, op);
            case Format23x -> write_23x(((InstructionN3x) instruction), out, op);
            case Format25x -> write_25x(((InstructionNv5x) instruction), out, op);
            case Format30t -> write_30t(((InstructionN0t) instruction), out, op);
            case Format31c -> write_31c(((InstructionN1c) instruction), writer, out, op);
            case Format31i -> write_31i(((InstructionN1i) instruction), out, op);
            case Format31t -> write_31t(((InstructionN1t) instruction), out, op);
            case Format32x -> write_32x(((InstructionN2x) instruction), out, op);
            case Format34c -> write_34c(((InstructionNv4c) instruction), writer, out, op);
            case Format35c -> write_35c(((InstructionNv5c) instruction), writer, out, op);
            case Format3rc -> write_3rc(((InstructionNrc) instruction), writer, out, op);
            case Format40sc -> write_40sc(((InstructionN0ci) instruction), writer, out, op);
            case Format41c -> write_41c(((InstructionN1c) instruction), writer, out, op);
            case Format45cc -> write_45cc(((InstructionNv5cc) instruction), writer, out, op);
            case Format4rcc -> write_4rcc(((InstructionNrcc) instruction), writer, out, op);
            case Format51l -> write_51l(((InstructionN1l) instruction), out, op);
            case Format52c -> write_52c(((InstructionN2c) instruction), writer, out, op);
            case Format5rc -> write_5rc(((InstructionNrc) instruction), writer, out, op);
            case ArrayPayload -> write_array_payload(((ArrayPayload) instruction), out, op);
            case PackedSwitchPayload ->
                    write_packed_switch_payload(((SwitchPayload) instruction), out, op);
            case SparseSwitchPayload ->
                    write_sparse_switch_payload(((SwitchPayload) instruction), out, op);
            case MPackedSwitchPayload ->
                    write_m_packed_switch_payload(((SwitchPayload) instruction), out, op);
            case MSparseSwitchPayload ->
                    write_m_sparse_switch_payload(((SwitchPayload) instruction), out, op);
            case FormatRaw10x -> write_raw_10x(((InstructionRaw0x) instruction), out);
            case FormatRaw10c -> write_raw_10c(((InstructionRaw0c) instruction), writer, out);
            case FormatRaw20c -> write_raw_20c(((InstructionRaw0c) instruction), writer, out);
            case FormatRaw10tt -> write_raw_10tt(((InstructionRaw0tt) instruction), out);
            case FormatRaw20tt -> write_raw_20tt(((InstructionRaw0tt) instruction), out);
            case FormatWrapper20x -> write_wrapper_20x(((InstructionRaw0x) instruction), out, op);
            case FormatWrapper40ci ->
                    write_wrapper_40ci(((InstructionRaw0c) instruction), writer, out, op);
            case FormatWrapper50tt ->
                    write_wrapper_50tt(((InstructionRaw0tt) instruction), out, op);
            default -> throw shouldNotReachHere();
        }
    }

    private static int refToIndex(ReferenceType type, InstructionContext context, Object value) {
        Objects.requireNonNull(value);
        return switch (type) {
            case STRING -> context.getStringIndex((String) value);
            case TYPE -> context.getTypeIndex((TypeId) value);
            case FIELD -> context.getFieldIndex((FieldId) value);
            case METHOD -> context.getMethodIndex((MethodId) value);
            case PROTO -> context.getProtoIndex((ProtoId) value);
            case CLASS_DEF -> context.getClassDefIndex((TypeId) value);
            case CALLSITE -> context.getCallSiteIndex((CallSiteId) value);
            case METHOD_HANDLE -> context.getMethodHandleIndex((MethodHandleId) value);
            case RAW_INDEX -> (Integer) value;
        };
    }

    private static int verification_error_ref_type_bits(ReferenceType type) {
        return switch (type) {
            case TYPE -> 0;
            case FIELD -> 1;
            case METHOD -> 2;
            default -> throw new IllegalArgumentException(
                    "Illegal verification error reference type: " + type);
        };
    }

    private static int verification_error_kind(InstructionN0ci value) {
        return value.getError().code()
                | (verification_error_ref_type_bits(value.getReferenceType1()) << 6);
    }

    private static int unsigned(int value, int width) {
        if (!uwidth(value, width)) {
            throw new IllegalStateException("Illegal instruction unsigned value 0x"
                    + Integer.toHexString(value) + " for width " + width);
        }
        return value & (~0 >>> (32 - width));
    }

    private static int signed(int value, int width) {
        if (!swidth(value, width)) {
            throw new IllegalStateException("Illegal instruction signed value 0x"
                    + Integer.toHexString(value) + " for width " + width);
        }
        return value & (~0 >>> 32 - width);
    }

    @SuppressWarnings("SameParameterValue")
    private static int hat32(int value, int width) {
        if (!hwidth32(value, width)) {
            throw new IllegalStateException("Illegal instruction hat value 0x"
                    + Integer.toHexString(value) + " for width " + width);
        }
        return value >>> (32 - width);
    }

    @SuppressWarnings("SameParameterValue")
    private static long hat64(long value, int width) {
        if (!hwidth64(value, width)) {
            throw new IllegalStateException("Illegal instruction hat value 0x"
                    + Long.toHexString(value) + " for width " + width);
        }
        return value >>> (64 - width);
    }

    private static void write_base(RandomOutput out, int opcode, int arg) {
        if (!uwidth(opcode, 8)) {
            throw new IllegalStateException("Illegal opcode: " + opcode);
        }
        if (!uwidth(arg, 8)) {
            throw new IllegalStateException("Illegal arg: " + arg);
        }
        out.writeShort((arg << 8) | opcode);
    }

    private static void write_base(RandomOutput out, int opcode) {
        if (!uwidth(opcode, 16)) {
            throw new IllegalStateException("Illegal opcode: " + opcode);
        }
        out.writeShort(opcode);
    }

    public static void write_10x(RandomOutput out, int opcode) {
        write_base(out, opcode, 0);
    }

    public static void write_10x(InstructionN0x value, RandomOutput out, int opcode) {
        Objects.requireNonNull(value);
        write_10x(out, opcode);
    }

    public static void write_12x(RandomOutput out, int opcode, int A, int B) {
        A = unsigned(A, 4);
        B = unsigned(B, 4);
        write_base(out, opcode, (B << 4) | A);
    }

    public static void write_12x(InstructionN2x value, RandomOutput out, int opcode) {
        write_12x(out, opcode, value.getRegister1(), value.getRegister2());
    }

    public static void write_11n(RandomOutput out, int opcode, int A, int sB) {
        A = unsigned(A, 4);
        sB = signed(sB, 4);
        write_base(out, opcode, (sB << 4) | A);
    }

    public static void write_11n(InstructionN1i value, RandomOutput out, int opcode) {
        write_11n(out, opcode, value.getRegister1(), value.getLiteral());
    }

    public static void write_11p(RandomOutput out, int opcode, int A, int B) {
        A = unsigned(A, 4);
        B = unsigned(B, 4);
        write_base(out, opcode, (B << 4) | A);
    }

    public static void write_11p(InstructionN1p value, RandomOutput out, int opcode) {
        write_11p(out, opcode, value.getRegister1(), value.getIndex());
    }

    public static void write_11x(RandomOutput out, int opcode, int AA) {
        AA = unsigned(AA, 8);
        write_base(out, opcode, AA);
    }

    public static void write_11x(InstructionN1x value, RandomOutput out, int opcode) {
        write_11x(out, opcode, value.getRegister1());
    }

    public static void write_10t(RandomOutput out, int opcode, int sAA) {
        sAA = signed(sAA, 8);
        write_base(out, opcode, sAA);
    }

    public static void write_10t(InstructionN0t value, RandomOutput out, int opcode) {
        write_10t(out, opcode, value.getBranchOffset());
    }

    public static void write_20t_16(RandomOutput out, int opcode, int sAAAA) {
        sAAAA = signed(sAAAA, 16);
        write_base(out, opcode, 0);
        out.writeShort(sAAAA);
    }

    public static void write_20t_16(InstructionN0t value, RandomOutput out, int opcode) {
        write_20t_16(out, opcode, value.getBranchOffset());
    }

    public static void write_20t_24(RandomOutput out, int opcode, int sAAAAAA) {
        sAAAAAA = signed(sAAAAAA, 24);
        write_base(out, opcode, sAAAAAA >>> 16);
        out.writeShort(sAAAAAA & 0xffff);
    }

    public static void write_20t_24(InstructionN0t value, RandomOutput out, int opcode) {
        write_20t_24(out, opcode, value.getBranchOffset());
    }

    public static void write_20bc(RandomOutput out, int opcode, int AA, int BBBB) {
        write_base(out, opcode, AA);
        out.writeShort(unsigned(BBBB, 16));
    }

    public static void write_20bc(InstructionN0ci value, InstructionContext indexer,
                                  RandomOutput out, int opcode) {
        write_20bc(out, opcode, verification_error_kind(value),
                refToIndex(value.getReferenceType1(), indexer, value.getReference1()));
    }

    public static void write_22x_21c(RandomOutput out, int opcode, int AA, int BBBB) {
        AA = unsigned(AA, 8);
        BBBB = unsigned(BBBB, 16);
        write_base(out, opcode, AA);
        out.writeShort(BBBB);
    }

    public static void write_22x(InstructionN2x value, RandomOutput out, int opcode) {
        write_22x_21c(out, opcode, value.getRegister1(), value.getRegister2());
    }

    public static void write_21c(InstructionN1c value, InstructionContext indexer, RandomOutput out, int opcode) {
        write_22x_21c(out, opcode, value.getRegister1(), refToIndex(value
                .getReferenceType1(), indexer, value.getReference1()));
    }

    public static void write_21t_21s(RandomOutput out, int opcode, int AA, int sBBBB) {
        AA = unsigned(AA, 8);
        sBBBB = signed(sBBBB, 16);
        write_base(out, opcode, AA);
        out.writeShort(sBBBB);
    }

    public static void write_21t(InstructionN1t value, RandomOutput out, int opcode) {
        write_21t_21s(out, opcode, value.getRegister1(), value.getBranchOffset());
    }

    public static void write_21s(InstructionN1i value, RandomOutput out, int opcode) {
        write_21t_21s(out, opcode, value.getRegister1(), value.getLiteral());
    }

    public static void write_21ih(RandomOutput out, int opcode, int AA, int BBBB0000) {
        AA = unsigned(AA, 8);
        int BBBB = hat32(BBBB0000, 16);
        write_base(out, opcode, AA);
        out.writeShort(BBBB);
    }

    public static void write_21ih(InstructionN1i value, RandomOutput out, int opcode) {
        write_21ih(out, opcode, value.getRegister1(), value.getLiteral());
    }

    public static void write_21lh(RandomOutput out, int opcode, int AA, long BBBB000000000000) {
        AA = unsigned(AA, 8);
        int BBBB = (int) hat64(BBBB000000000000, 16);
        write_base(out, opcode, AA);
        out.writeShort(BBBB);
    }

    public static void write_21lh(InstructionN1l value, RandomOutput out, int opcode) {
        write_21lh(out, opcode, value.getRegister1(), value.getWideLiteral());
    }

    public static void write_22c(RandomOutput out, int opcode, int A, int B, int cCCCC) {
        A = unsigned(A, 4);
        B = unsigned(B, 4);
        cCCCC = unsigned(cCCCC, 16);
        write_base(out, opcode, (B << 4) | A);
        out.writeShort(cCCCC);
    }

    public static void write_22c(InstructionN2c value, InstructionContext indexer, RandomOutput out, int opcode) {
        write_22c(out, opcode, value.getRegister1(), value.getRegister2(),
                refToIndex(value.getReferenceType1(), indexer, value.getReference1()));
    }

    public static void write_23x(RandomOutput out, int opcode, int AA, int BB, int CC) {
        AA = unsigned(AA, 8);
        BB = unsigned(BB, 8);
        CC = unsigned(CC, 8);
        write_base(out, opcode, AA);
        out.writeShort((CC << 8) | BB);
    }

    public static void write_23x(InstructionN3x value, RandomOutput out, int opcode) {
        write_23x(out, opcode, value.getRegister1(), value.getRegister2(), value.getRegister3());
    }

    public static void write_25x(RandomOutput out, int opcode, int C, int B,
                                 int D, int E, int F, int G) {
        C = unsigned(C, 4);
        B = unsigned(B, 4);
        D = unsigned(D, 4);
        E = unsigned(E, 4);
        F = unsigned(F, 4);
        G = unsigned(G, 4);
        write_base(out, opcode, (B << 4) | G);
        out.writeShort((F << 12) | (E << 8) | (D << 4) | C);
    }

    public static void write_25x(InstructionNv5x value, RandomOutput out, int opcode) {
        write_25x(out, opcode, value.getClosureRegister(), value.getRegisterCount(),
                value.getRegister1(), value.getRegister2(),
                value.getRegister3(), value.getRegister4());
    }

    public static void write_22b(RandomOutput out, int opcode, int AA, int BB, int sCC) {
        AA = unsigned(AA, 8);
        BB = unsigned(BB, 8);
        sCC = signed(sCC, 8);
        write_base(out, opcode, AA);
        out.writeShort((sCC << 8) | BB);
    }

    public static void write_22b(InstructionN2i value, RandomOutput out, int opcode) {
        write_22b(out, opcode, value.getRegister1(), value.getRegister2(), value.getLiteral());
    }

    public static void write_22t_22s(RandomOutput out, int opcode, int A, int B, int sCCCC) {
        A = unsigned(A, 4);
        B = unsigned(B, 4);
        sCCCC = signed(sCCCC, 16);
        write_base(out, opcode, (B << 4) | A);
        out.writeShort(sCCCC);
    }

    public static void write_22t(InstructionN2t value, RandomOutput out, int opcode) {
        write_22t_22s(out, opcode, value.getRegister1(), value.getRegister2(), value.getBranchOffset());
    }

    public static void write_22s(InstructionN2i value, RandomOutput out, int opcode) {
        write_22t_22s(out, opcode, value.getRegister1(), value.getRegister2(), value.getLiteral());
    }

    public static void write_30t(RandomOutput out, int opcode, int AAAAAAAA) {
        // no need to check AAAAAAAA
        write_base(out, opcode, 0);
        out.writeShort(AAAAAAAA & 0xffff);
        out.writeShort(AAAAAAAA >>> 16);
    }

    public static void write_30t(InstructionN0t value, RandomOutput out, int opcode) {
        write_30t(out, opcode, value.getBranchOffset());
    }

    public static void write_32x(RandomOutput out, int opcode, int AAAA, int BBBB) {
        AAAA = unsigned(AAAA, 16);
        BBBB = unsigned(BBBB, 16);
        write_base(out, opcode, 0);
        out.writeShort(AAAA);
        out.writeShort(BBBB);
    }

    public static void write_32x(InstructionN2x value, RandomOutput out, int opcode) {
        write_32x(out, opcode, value.getRegister1(), value.getRegister2());
    }

    public static void write_31i_31t_31c(RandomOutput out, int opcode, int AA, int BBBBBBBB) {
        AA = unsigned(AA, 8);
        // no need to check BBBBBBBB
        write_base(out, opcode, AA);
        out.writeShort(BBBBBBBB & 0xffff);
        out.writeShort(BBBBBBBB >>> 16);
    }

    public static void write_31i(InstructionN1i value, RandomOutput out, int opcode) {
        write_31i_31t_31c(out, opcode, value.getRegister1(), value.getLiteral());
    }

    public static void write_31t(InstructionN1t value, RandomOutput out, int opcode) {
        write_31i_31t_31c(out, opcode, value.getRegister1(), value.getBranchOffset());
    }

    public static void write_31c(InstructionN1c value, InstructionContext indexer, RandomOutput out, int opcode) {
        write_31i_31t_31c(out, opcode, value.getRegister1(), refToIndex(value
                .getReferenceType1(), indexer, value.getReference1()));
    }

    public static void write_34c(RandomOutput out, int opcode, int A,
                                 int BBBB, int C, int D, int E, int F) {
        A = unsigned(A, 4);
        BBBB = unsigned(BBBB, 16);
        C = unsigned(C, 4);
        D = unsigned(D, 4);
        E = unsigned(E, 4);
        F = unsigned(F, 4);
        write_base(out, opcode, A);
        out.writeShort(BBBB);
        out.writeShort((F << 12) | (E << 8) | (D << 4) | C);
    }

    public static void write_34c(InstructionNv4c value, InstructionContext indexer, RandomOutput out, int opcode) {
        write_34c(out, opcode, value.getRegisterCount(), refToIndex(value
                        .getReferenceType1(), indexer, value.getReference1()),
                value.getRegister1(), value.getRegister2(),
                value.getRegister3(), value.getRegister4());
    }

    public static void write_35c(RandomOutput out, int opcode, int A,
                                 int BBBB, int C, int D, int E, int F, int G) {
        A = unsigned(A, 4);
        BBBB = unsigned(BBBB, 16);
        C = unsigned(C, 4);
        D = unsigned(D, 4);
        E = unsigned(E, 4);
        F = unsigned(F, 4);
        G = unsigned(G, 4);
        write_base(out, opcode, (A << 4) | G);
        out.writeShort(BBBB);
        out.writeShort((F << 12) | (E << 8) | (D << 4) | C);
    }

    public static void write_35c(InstructionNv5c value, InstructionContext indexer, RandomOutput out, int opcode) {
        write_35c(out, opcode, value.getRegisterCount(), refToIndex(value
                        .getReferenceType1(), indexer, value.getReference1()),
                value.getRegister1(), value.getRegister2(), value.getRegister3(),
                value.getRegister4(), value.getRegister5());
    }

    public static void write_3rc(RandomOutput out, int opcode,
                                 int AA, int BBBB, int CCCC) {
        AA = unsigned(AA, 8);
        BBBB = unsigned(BBBB, 16);
        CCCC = unsigned(CCCC, 16);
        write_base(out, opcode, AA);
        out.writeShort(BBBB);
        out.writeShort(CCCC);
    }

    public static void write_3rc(InstructionNrc value, InstructionContext indexer, RandomOutput out, int opcode) {
        write_3rc(out, opcode, value.getRegisterCount(), refToIndex(value
                .getReferenceType1(), indexer, value.getReference1()), value.getStartRegister());
    }

    public static void write_40sc(InstructionN0ci value, InstructionContext indexer,
                                  RandomOutput out, int opcode) {
        write_41c_40ci(out, opcode, verification_error_kind(value),
                refToIndex(value.getReferenceType1(), indexer, value.getReference1()));
    }

    public static void write_41c_40ci(RandomOutput out, int opcode, int AAAA, int BBBBBBBB) {
        AAAA = unsigned(AAAA, 16);
        // no need to check BBBBBBBB
        write_base(out, opcode);
        out.writeShort(BBBBBBBB & 0xffff);
        out.writeShort(BBBBBBBB >>> 16);
        out.writeShort(AAAA);
    }

    public static void write_41c(InstructionN1c value, InstructionContext indexer, RandomOutput out, int opcode) {
        write_41c_40ci(out, opcode, value.getRegister1(), refToIndex(value
                .getReferenceType1(), indexer, value.getReference1()));
    }

    public static void write_45cc(RandomOutput out, int opcode, int A,
                                  int BBBB, int C, int D, int E, int F, int G, int HHHH) {
        A = unsigned(A, 4);
        BBBB = unsigned(BBBB, 16);
        C = unsigned(C, 4);
        D = unsigned(D, 4);
        E = unsigned(E, 4);
        F = unsigned(F, 4);
        G = unsigned(G, 4);
        HHHH = unsigned(HHHH, 16);
        write_base(out, opcode, (A << 4) | G);
        out.writeShort(BBBB);
        out.writeShort((F << 12) | (E << 8) | (D << 4) | C);
        out.writeShort(HHHH);
    }

    public static void write_45cc(InstructionNv5cc value, InstructionContext indexer, RandomOutput out, int opcode) {
        write_45cc(out, opcode, value.getRegisterCount(), refToIndex(value
                        .getReferenceType1(), indexer, value.getReference1()),
                value.getRegister1(), value.getRegister2(), value.getRegister3(),
                value.getRegister4(), value.getRegister5(), refToIndex(value
                        .getReferenceType2(), indexer, value.getReference2()));
    }

    public static void write_4rcc(RandomOutput out, int opcode,
                                  int AA, int BBBB, int CCCC, int HHHH) {
        AA = unsigned(AA, 8);
        BBBB = unsigned(BBBB, 16);
        CCCC = unsigned(CCCC, 16);
        HHHH = unsigned(HHHH, 16);
        write_base(out, opcode, AA);
        out.writeShort(BBBB);
        out.writeShort(CCCC);
        out.writeShort(HHHH);
    }

    public static void write_4rcc(InstructionNrcc value, InstructionContext indexer, RandomOutput out, int opcode) {
        write_4rcc(out, opcode, value.getRegisterCount(), refToIndex(value
                        .getReferenceType1(), indexer, value.getReference1()), value.getStartRegister(),
                refToIndex(value.getReferenceType2(), indexer, value.getReference2()));
    }

    public static void write_51l(RandomOutput out, int opcode, int AA, long BBBBBBBBBBBBBBBB) {
        AA = unsigned(AA, 8);
        // no need to check BBBBBBBBBBBBBBBB
        write_base(out, opcode, AA);
        out.writeShort((int) (BBBBBBBBBBBBBBBB & 0xffff));
        out.writeShort((int) ((BBBBBBBBBBBBBBBB >>> 16) & 0xffff));
        out.writeShort((int) ((BBBBBBBBBBBBBBBB >>> 32) & 0xffff));
        out.writeShort((int) (BBBBBBBBBBBBBBBB >>> 48));
    }

    public static void write_51l(InstructionN1l value, RandomOutput out, int opcode) {
        write_51l(out, opcode, value.getRegister1(), value.getWideLiteral());
    }

    public static void write_52c(RandomOutput out, int opcode, int AAAA, int BBBB, int CCCCCCCC) {
        AAAA = unsigned(AAAA, 16);
        BBBB = unsigned(BBBB, 16);
        write_base(out, opcode);
        out.writeShort(CCCCCCCC & 0xffff);
        out.writeShort(CCCCCCCC >>> 16);
        out.writeShort(AAAA);
        out.writeShort(BBBB);
    }

    public static void write_52c(InstructionN2c value, InstructionContext indexer, RandomOutput out, int opcode) {
        write_52c(out, opcode, value.getRegister1(), value.getRegister2(),
                refToIndex(value.getReferenceType1(), indexer, value.getReference1()));
    }

    public static void write_5rc(RandomOutput out, int opcode,
                                 int AAAA, int BBBBBBBB, int CCCC) {
        AAAA = unsigned(AAAA, 16);
        CCCC = unsigned(CCCC, 16);
        write_base(out, opcode);
        out.writeShort(BBBBBBBB & 0xffff);
        out.writeShort(BBBBBBBB >>> 16);
        out.writeShort(AAAA);
        out.writeShort(CCCC);
    }

    public static void write_5rc(InstructionNrc value, InstructionContext indexer, RandomOutput out, int opcode) {
        write_5rc(out, opcode, value.getRegisterCount(), refToIndex(value
                .getReferenceType1(), indexer, value.getReference1()), value.getStartRegister());
    }

    public static void write_packed_switch_payload(RandomOutput out, int opcode,
                                                   int first_key, int[] targets) {
        Objects.requireNonNull(targets);
        int size = unsigned(targets.length, 16);
        out.requireAlignment(PAYLOAD_INSTRUCTION_ALIGNMENT);
        write_base(out, opcode);
        out.writeShort(size);
        out.writeInt(first_key);
        out.writeIntArray(targets);
    }

    public static void write_packed_switch_payload(SwitchPayload value, RandomOutput out, int opcode) {
        var elements = value.getSwitchElements();
        int[] targets = elements.stream().mapToInt(SwitchElement::getOffset).toArray();
        write_packed_switch_payload(out, opcode, targets.length == 0 ? 0 : elements.first().getKey(), targets);
    }

    public static void write_sparse_switch_payload(RandomOutput out, int opcode,
                                                   IndexedSet<SwitchElement> elements) {
        Objects.requireNonNull(elements);
        int size = unsigned(elements.size(), 16);
        int[] keys = elements.stream().mapToInt(SwitchElement::getKey).toArray();
        int[] targets = elements.stream().mapToInt(SwitchElement::getOffset).toArray();
        out.requireAlignment(PAYLOAD_INSTRUCTION_ALIGNMENT);
        write_base(out, opcode);
        out.writeShort(size);
        out.writeIntArray(keys);
        out.writeIntArray(targets);
    }

    public static void write_sparse_switch_payload(SwitchPayload value, RandomOutput out, int opcode) {
        write_sparse_switch_payload(out, opcode, value.getSwitchElements());
    }

    public static void write_array_payload(RandomOutput out, int opcode,
                                           int element_width, Object data) {
        Objects.requireNonNull(data);
        out.requireAlignment(PAYLOAD_INSTRUCTION_ALIGNMENT);
        write_base(out, opcode);
        out.writeShort(element_width);
        switch (element_width) {
            case 1 -> {
                byte[] raw_data = (byte[]) data;
                out.writeInt(raw_data.length);
                out.writeByteArray(raw_data);
            }
            case 2 -> {
                short[] raw_data = (short[]) data;
                out.writeInt(raw_data.length);
                out.writeShortArray(raw_data);
            }
            case 4 -> {
                int[] raw_data = (int[]) data;
                out.writeInt(raw_data.length);
                out.writeIntArray(raw_data);
            }
            case 8 -> {
                long[] raw_data = (long[]) data;
                out.writeInt(raw_data.length);
                out.writeLongArray(raw_data);
            }
            default -> throw new AssertionError();
        }
        out.fillZerosToAlignment(2); // unit size
    }

    public static void write_array_payload(ArrayPayload value, RandomOutput out, int opcode) {
        var elements = value.getArrayElements();
        var element_width = value.getElementWidth();
        Object data;
        switch (element_width) {
            case 1 -> {
                byte[] raw_data = new byte[elements.size()];
                for (int i = 0; i < raw_data.length; i++) {
                    raw_data[i] = (Byte) elements.get(i);
                }
                data = raw_data;
            }
            case 2 -> {
                short[] raw_data = new short[elements.size()];
                for (int i = 0; i < raw_data.length; i++) {
                    raw_data[i] = (Short) elements.get(i);
                }
                data = raw_data;
            }
            case 4 -> {
                int[] raw_data = new int[elements.size()];
                for (int i = 0; i < raw_data.length; i++) {
                    raw_data[i] = (Integer) elements.get(i);
                }
                data = raw_data;
            }
            case 8 -> {
                long[] raw_data = new long[elements.size()];
                for (int i = 0; i < raw_data.length; i++) {
                    raw_data[i] = (Long) elements.get(i);
                }
                data = raw_data;
            }
            default -> throw new AssertionError();
        }
        write_array_payload(out, opcode, element_width, data);
    }

    public static void write_m_packed_switch_payload(SwitchPayload value, RandomOutput out, int opcode) {
        var elements = value.getSwitchElements();
        int size = unsigned(elements.size(), 16);
        out.requireAlignment(PAYLOAD_INSTRUCTION_ALIGNMENT);
        write_base(out, opcode);
        out.writeShort(size);
        out.writeInt(elements.isEmpty() ? 0 : elements.first().getKey());
        for (var element : elements) {
            out.writeShort(signed(element.getOffset(), 16));
        }
    }

    public static void write_m_sparse_switch_payload(SwitchPayload value, RandomOutput out, int opcode) {
        var elements = value.getSwitchElements();
        int size = unsigned(elements.size(), 16);
        out.requireAlignment(PAYLOAD_INSTRUCTION_ALIGNMENT);
        write_base(out, opcode);
        out.writeShort(size);
        for (var element : elements) {
            out.writeInt(element.getKey());
        }
        for (var element : elements) {
            out.writeShort(signed(element.getOffset(), 16));
        }
    }

    private static void write_raw_10x(InstructionRaw0x value, RandomOutput out) {
        if (value.isAligned()) {
            out.requireAlignment(PAYLOAD_INSTRUCTION_ALIGNMENT);
        }
        out.writeShort(value.getValue());
    }

    private static void write_raw_10c(InstructionRaw0c value, InstructionContext indexer, RandomOutput out) {
        int AAAA = refToIndex(value.getReferenceType1(), indexer, value.getReference1());
        AAAA = unsigned(AAAA, 16);
        out.writeShort(AAAA);
    }

    private static void write_raw_20c(InstructionRaw0c value, InstructionContext indexer, RandomOutput out) {
        int AAAAAAAA = refToIndex(value.getReferenceType1(), indexer, value.getReference1());
        out.writeShort(AAAAAAAA & 0xffff);
        out.writeShort(AAAAAAAA >>> 16);
    }

    public static void write_wrapper_20x(InstructionRaw0x value, RandomOutput out, int opcode) {
        write_base(out, opcode);
        out.writeShort(value.getValue());
    }

    public static void write_wrapper_40ci(InstructionRaw0c value, InstructionContext indexer, RandomOutput out, int opcode) {
        var rtype = value.getReferenceType1();
        write_41c_40ci(out, opcode, rtype.ordinal(), refToIndex(rtype, indexer, value.getReference1()));
    }

    public static void write_raw_10tt(InstructionRaw0tt value, RandomOutput out) {
        int sAAAA = value.getDstOffset() - value.getSrcOffset();
        sAAAA = signed(sAAAA, 16);
        out.writeShort(sAAAA);
    }

    public static void write_raw_20tt(InstructionRaw0tt value, RandomOutput out) {
        int sAAAAAAAA = value.getDstOffset() - value.getSrcOffset();
        out.writeInt(sAAAAAAAA);
    }

    public static void write_50tt(RandomOutput out, int opcode, int AAAAAAAA, int BBBBBBBB) {
        // no need to check AAAAAAAA
        // no need to check BBBBBBBB
        write_base(out, opcode);
        out.writeShort(AAAAAAAA & 0xffff);
        out.writeShort(AAAAAAAA >>> 16);
        out.writeShort(BBBBBBBB & 0xffff);
        out.writeShort(BBBBBBBB >>> 16);
    }

    public static void write_wrapper_50tt(InstructionRaw0tt value, RandomOutput out, int opcode) {
        write_50tt(out, opcode, value.getDstOffset(), value.getSrcOffset());
    }
}
