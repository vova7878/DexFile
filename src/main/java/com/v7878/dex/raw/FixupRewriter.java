package com.v7878.dex.raw;

import static com.v7878.dex.Opcode.CONST_STRING_JUMBO;
import static com.v7878.dex.Opcode.FILL_ARRAY_DATA;
import static com.v7878.dex.Opcode.GOTO_16;
import static com.v7878.dex.Opcode.GOTO_32;
import static com.v7878.dex.Opcode.M_GOTO_24;
import static com.v7878.dex.Opcode.M_PACKED_SWITCH;
import static com.v7878.dex.Opcode.M_PACKED_SWITCH_PAYLOAD;
import static com.v7878.dex.Opcode.M_SPARSE_SWITCH;
import static com.v7878.dex.Opcode.M_SPARSE_SWITCH_PAYLOAD;
import static com.v7878.dex.WriteOptions.RawFix.DO_NOT_TOUCH;
import static com.v7878.dex.WriteOptions.RawFix.USE_RAW;
import static com.v7878.dex.WriteOptions.RawFix.USE_WRAPPER;
import static com.v7878.dex.WriteOptions.StringFix.FIX_ALL;
import static com.v7878.dex.WriteOptions.StringFix.FIX_JUMBO;
import static com.v7878.dex.raw.DexCollector.StringIndexer;
import static com.v7878.dex.util.Checks.shouldNotReachHere;
import static com.v7878.dex.util.MathUtils.uwidth;

import com.v7878.collections.IntMap;
import com.v7878.collections.IntSet;
import com.v7878.dex.WriteOptions.RawFix;
import com.v7878.dex.WriteOptions.StringFix;
import com.v7878.dex.builder.CodeBuilder;
import com.v7878.dex.builder.CodeBuilder.Test;
import com.v7878.dex.immutable.MethodImplementation;
import com.v7878.dex.immutable.TryBlock;
import com.v7878.dex.immutable.bytecode.Instruction;
import com.v7878.dex.immutable.bytecode.InstructionN0t;
import com.v7878.dex.immutable.bytecode.InstructionN1c;
import com.v7878.dex.immutable.bytecode.InstructionN1t;
import com.v7878.dex.immutable.bytecode.InstructionN2t;
import com.v7878.dex.immutable.bytecode.InstructionRaw0tt;
import com.v7878.dex.immutable.bytecode.SwitchPayload;
import com.v7878.dex.immutable.bytecode.iface.RawInstruction;
import com.v7878.dex.immutable.debug.AdvancePC;
import com.v7878.dex.immutable.debug.DebugItem;
import com.v7878.dex.immutable.debug.EndLocal;
import com.v7878.dex.immutable.debug.LineNumber;
import com.v7878.dex.immutable.debug.RestartLocal;
import com.v7878.dex.immutable.debug.SetEpilogueBegin;
import com.v7878.dex.immutable.debug.SetFile;
import com.v7878.dex.immutable.debug.SetPrologueEnd;
import com.v7878.dex.immutable.debug.StartLocal;

import java.util.LinkedHashMap;
import java.util.function.IntFunction;

public class FixupRewriter {
    private static Integer label(int offset) {
        return offset;
    }

    private static Integer debugLabel(int offset, IntSet positions, int after) {
        // TODO: Choosing the right location for debug elements within instructions
        int index = positions.indexOf(offset);
        if (index < 0) {
            index = ~index - 1;
        }
        if (index >= positions.size()) {
            return after;
        }
        return label(positions.at(index));
    }

    private static void copyTryBlocks(CodeBuilder ib, Iterable<TryBlock> blocks) {
        for (var block : blocks) {
            int start = block.getStartAddress();
            int end = block.getEndAddress();
            for (var handler : block.getHandlers()) {
                ib.try_catch(
                        label(start),
                        label(end),
                        handler.getExceptionType(),
                        label(handler.getAddress())
                );
            }
            var catch_all = block.getCatchAllAddress();
            if (catch_all != null) {
                ib.try_catch_all(
                        label(start),
                        label(end),
                        label(catch_all)
                );
            }
        }
    }

    private static void copyDebugItems(
            CodeBuilder ib, Iterable<DebugItem> items, IntSet positions, int after) {
        int offset = 0;
        for (var debug : items) {
            if (debug instanceof AdvancePC item) {
                offset += item.getAddrDiff();
            } else if (debug instanceof LineNumber item) {
                ib.line(debugLabel(offset, positions, after), item.getLine());
            } else if (debug instanceof SetFile item) {
                ib.source(debugLabel(offset, positions, after), item.getName());
            } else if (debug instanceof StartLocal item) {
                ib.local(debugLabel(offset, positions, after), item.getRegister(), item.getName(),
                        item.getType(), item.getSignature());
            } else if (debug instanceof RestartLocal item) {
                ib.restart_local(debugLabel(offset, positions, after), item.getRegister());
            } else if (debug instanceof EndLocal item) {
                ib.end_local(debugLabel(offset, positions, after), item.getRegister());
            } else if (debug instanceof SetPrologueEnd) {
                ib.prologue(debugLabel(offset, positions, after));
            } else if (debug instanceof SetEpilogueBegin) {
                ib.epilogue(debugLabel(offset, positions, after));
            }
        }
    }

    private static void copyInstruction(CodeBuilder ib, StringIndexer strings, boolean legacy,
                                        StringFix string_fix, RawFix raw_fix, int offset,
                                        Instruction insn, IntFunction<Instruction> code_map) {
        var opcode = insn.getOpcode();
        switch (opcode) {
            case CONST_STRING, CONST_STRING_JUMBO -> {
                if (opcode == CONST_STRING_JUMBO && string_fix != FIX_ALL) {
                    ib.raw(insn);
                    break;
                }
                var tmp = (InstructionN1c) insn;
                var str = (String) tmp.getReference1();
                var reg = tmp.getRegister1();
                if (legacy || uwidth(strings.getStringIndex(str), 16)) {
                    ib.raw_const_string(reg, str);
                } else {
                    ib.raw_const_string_jumbo(reg, str);
                }
            }
            case GOTO, GOTO_16, M_GOTO_24, GOTO_32 -> {
                var tmp = ((InstructionN0t) insn);
                var target = label(offset + tmp.getBranchOffset());
                boolean raw = false;
                if (legacy) {
                    if (opcode == GOTO_16 || opcode == GOTO_32) {
                        raw = true; // fails at write time
                    }
                } else {
                    if (opcode == M_GOTO_24) {
                        raw = true; // fails at write time
                    }
                }
                if (raw) {
                    // Emit the largest variant of the family, so the failure
                    // happens when the instruction is written, and definitely
                    // not inside CodeBuilder (if the offset does not fit it)
                    switch (opcode) {
                        case M_GOTO_24 -> ib.f20t_24(M_GOTO_24, target);
                        case GOTO_16, GOTO_32 -> ib.raw_goto_32(target);
                        default -> throw shouldNotReachHere();
                    }
                } else {
                    if (legacy) {
                        // TODO: emit a small goto when the offset fits it
                        ib.f20t_24(M_GOTO_24, target);
                    } else {
                        ib.goto_(target);
                    }
                }
            }
            case PACKED_SWITCH, SPARSE_SWITCH -> {
                if (legacy) {
                    // kept as is: the write fails on this instruction
                }
                var tmp = ((InstructionN1t) insn);
                var data = (SwitchPayload) code_map.apply(offset + tmp.getBranchOffset());
                var table = new IntMap<>(data.getSwitchElements().size());
                for (var entry : data.getSwitchElements()) {
                    table.put(entry.getKey(), label(offset + entry.getOffset()));
                }
                ib.switch_(tmp.getRegister1(), table);
            }
            case M_PACKED_SWITCH, M_SPARSE_SWITCH -> {
                if (!legacy) {
                    // kept as is: the write fails on this instruction
                }
                var tmp = ((InstructionN1t) insn);
                var data = (SwitchPayload) code_map.apply(offset + tmp.getBranchOffset());

                // Legacy dex switch instructions and their payloads carry 16-bit offsets.
                // A trampoline is required to make the full 24-bit address range reachable.
                // TODO: create CodeBuilder.LEGACY.switch_(...) for this

                var table = new IntMap<>(data.getSwitchElements().size());
                var branches = new LinkedHashMap<>(data.getSwitchElements().size());
                for (var entry : data.getSwitchElements()) {
                    var intermediate = CodeBuilder.new_label();
                    var target = label(offset + entry.getOffset());
                    table.put(entry.getKey(), intermediate);
                    branches.put(intermediate, target);
                }

                boolean packed = table.lastKey() - table.firstKey() == table.size() - 1;

                var current = ib.current_label();
                var payload = CodeBuilder.new_label();
                var default_br = CodeBuilder.new_label();

                var op1 = packed ? M_PACKED_SWITCH : M_SPARSE_SWITCH;
                var op2 = packed ? M_PACKED_SWITCH_PAYLOAD : M_SPARSE_SWITCH_PAYLOAD;

                var trampoline = CodeBuilder.new_label();
                ib.append_position(trampoline);

                ib.f21t(op1, tmp.getRegister1(), payload);
                ib.f20t_24(M_GOTO_24, default_br);

                for (var br : branches.entrySet()) {
                    ib.label(br.getKey());
                    ib.f20t_24(M_GOTO_24, br.getValue());
                }

                ib.odd_spacer();
                ib.label(payload);
                ib.switch_payload(op2, trampoline, table);

                ib.append_position(current);
                ib.f20t_24(M_GOTO_24, trampoline);
                ib.label(default_br);
            }
            case FILL_ARRAY_DATA -> {
                if (legacy) {
                    // kept as is: the write fails on this instruction
                }
                var tmp = ((InstructionN1t) insn);
                ib.f31t(FILL_ARRAY_DATA, tmp.getRegister1(), label(offset + tmp.getBranchOffset()));
            }
            case IF_EQ, IF_NE, IF_LT, IF_GE, IF_GT, IF_LE -> {
                var tmp = ((InstructionN2t) insn);
                var test = Test.of(opcode);
                ib.if_test(test, tmp.getRegister1(), tmp.getRegister2(), label(offset + tmp.getBranchOffset()));
            }
            case IF_EQZ, IF_NEZ, IF_LTZ, IF_GEZ, IF_GTZ, IF_LEZ -> {
                var tmp = ((InstructionN1t) insn);
                var test = Test.of(opcode);
                ib.if_testz(test, tmp.getRegister1(), label(offset + tmp.getBranchOffset()));
            }
            case ARRAY_PAYLOAD -> {
                ib.odd_spacer();
                ib.replace_label(label(offset));
                ib.raw(insn);
            }
            case RAW_BRANCH_16, RAW_BRANCH_32,
                 WRAPPER_RAW_BRANCH_16, WRAPPER_RAW_BRANCH_32 -> {
                // both operands are code offsets, so the copy follows the
                // labels of the original stream: instructions that change
                // size elsewhere in the method cannot corrupt them. The
                // raw and wrapper spellings follow raw_fix
                var tmp = (InstructionRaw0tt) insn;
                var op = opcode;
                if (raw_fix == USE_WRAPPER) {
                    op = tmp.wrapper().getOpcode();
                } else if (raw_fix == USE_RAW) {
                    op = tmp.raw().getOpcode();
                }
                ib.RAW.f_raw_tt(op, label(offset + tmp.getDstOffset()),
                        label(offset + tmp.getSrcOffset()));
            }
            case RAW, RAW_ALIGNED, RAW_REF, RAW_REF_JUMBO -> {
                var tmp = ((RawInstruction<?>) insn);
                if (raw_fix == USE_WRAPPER) {
                    ib.raw(tmp.wrapper());
                    break;
                }
                if (opcode.isAligned()) {
                    ib.odd_spacer();
                    ib.replace_label(label(offset));
                }
                ib.raw(insn);
            }
            case WRAPPER_RAW, WRAPPER_RAW_ALIGNED,
                 WRAPPER_RAW_REF, WRAPPER_RAW_REF_JUMBO -> {
                var tmp = ((RawInstruction<?>) insn);
                if (raw_fix == USE_RAW) {
                    insn = tmp.raw();
                    if (insn.getOpcode().isAligned()) {
                        ib.odd_spacer();
                        ib.replace_label(label(offset));
                    }
                    ib.raw(insn);
                    break;
                }
                ib.raw(insn);
            }
            // Emit a nop pseudo-instruction so no labels are lost
            case NOP, PACKED_SWITCH_PAYLOAD, SPARSE_SWITCH_PAYLOAD,
                 M_PACKED_SWITCH_PAYLOAD, M_SPARSE_SWITCH_PAYLOAD -> ib.nop();
            default -> ib.raw(insn);
        }
    }

    public static MethodImplementation process(MethodImplementation impl, StringIndexer strings,
                                               StringFix string_fix, RawFix raw_fix,
                                               boolean debug, boolean legacy) {
        check:
        {
            if (raw_fix != DO_NOT_TOUCH) break check;
            if (string_fix == FIX_ALL) break check;
            if (strings.getStringCount() >= 65535) {
                if (string_fix == FIX_JUMBO) {
                    break check;
                } else {
                    // No early failure here: strings with a large index may be
                    // unused by the instructions. The method is left untouched;
                    // if an index does not fit the instruction, the failure
                    // happens exactly when that instruction is written.
                }
            }
            return impl;
        }

        boolean needs_fix = false;
        loop:
        for (var i : impl.getInstructions()) {
            var opcode = i.getOpcode();
            switch (opcode) {
                case CONST_STRING -> {
                    if (legacy) {
                        // Not checked: there is no replacement. If a large index
                        // is used, the write of the instruction fails.
                    } else {
                        var tmp = (InstructionN1c) i;
                        var str = (String) tmp.getReference1();
                        if (!uwidth(strings.getStringIndex(str), 16)) {
                            needs_fix = true;
                            break loop;
                        }
                    }
                }
                case CONST_STRING_JUMBO -> {
                    if (string_fix == FIX_ALL) {
                        if (legacy) {
                            // explicitly allowed for FIX_ALL
                            needs_fix = true;
                            break loop;
                        }
                        var tmp = (InstructionN1c) i;
                        var str = (String) tmp.getReference1();
                        if (uwidth(strings.getStringIndex(str), 16)) {
                            needs_fix = true;
                            break loop;
                        }
                    }
                }
                case RAW, RAW_ALIGNED, RAW_REF, RAW_REF_JUMBO,
                     RAW_BRANCH_16, RAW_BRANCH_32 -> {
                    if (raw_fix == USE_WRAPPER) {
                        needs_fix = true;
                        break loop;
                    }
                }
                case WRAPPER_RAW, WRAPPER_RAW_ALIGNED,
                     WRAPPER_RAW_REF, WRAPPER_RAW_REF_JUMBO,
                     WRAPPER_RAW_BRANCH_16, WRAPPER_RAW_BRANCH_32 -> {
                    if (raw_fix == USE_RAW) {
                        needs_fix = true;
                        break loop;
                    }
                }
            }
        }
        if (!needs_fix) return impl;

        return CodeBuilder.build(impl.getRegisterCount(), ib -> {
            int size = impl.getInstructions().size();
            var code_map = new IntMap<Instruction>(size);
            int offset = 0;
            for (var i : impl.getInstructions()) {
                code_map.append(offset, i);
                offset += i.getUnitCount();
            }

            for (int i = 0; i < size; i++) {
                int position = code_map.keyAt(i);
                var insn = code_map.valueAt(i);
                ib.label(label(position));
                copyInstruction(ib, strings, legacy, string_fix,
                        raw_fix, position, insn, code_map::get);
            }
            ib.label(label(offset));

            copyTryBlocks(ib, impl.getTryBlocks());
            if (debug) {
                copyDebugItems(ib, impl.getDebugItems(), code_map.keysSet(), offset);
            }
        });
    }
}
