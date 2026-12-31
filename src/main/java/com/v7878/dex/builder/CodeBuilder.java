package com.v7878.dex.builder;

import static com.v7878.dex.Format.Format21t;
import static com.v7878.dex.Format.Format22t;
import static com.v7878.dex.Format.MPackedSwitchPayload;
import static com.v7878.dex.Format.MSparseSwitchPayload;
import static com.v7878.dex.Format.PackedSwitchPayload;
import static com.v7878.dex.Format.SparseSwitchPayload;
import static com.v7878.dex.Opcode.*;
import static com.v7878.dex.util.Ids.BOOLEAN_TYPE;
import static com.v7878.dex.util.Ids.BYTE_TYPE;
import static com.v7878.dex.util.Ids.CHAR_TYPE;
import static com.v7878.dex.util.Ids.DOUBLE_TYPE;
import static com.v7878.dex.util.Ids.FLOAT_TYPE;
import static com.v7878.dex.util.Ids.INT_TYPE;
import static com.v7878.dex.util.Ids.LONG_TYPE;
import static com.v7878.dex.util.Ids.OBJECT_GET_CLASS;
import static com.v7878.dex.util.Ids.SHORT_TYPE;
import static com.v7878.dex.util.Ids.VOID_TYPE;
import static com.v7878.dex.util.MathUtils.hwidth32;
import static com.v7878.dex.util.MathUtils.hwidth64;
import static com.v7878.dex.util.MathUtils.swidth;
import static com.v7878.dex.util.MathUtils.uwidth;
import static com.v7878.dex.util.ShortyUtils.invalidShorty;

import com.v7878.collections.ArrayIndexedSet;
import com.v7878.collections.IndexedSet;
import com.v7878.collections.IntMap;
import com.v7878.dex.Format;
import com.v7878.dex.Opcode;
import com.v7878.dex.ReferenceType;
import com.v7878.dex.VerificationError;
import com.v7878.dex.immutable.CallSiteId;
import com.v7878.dex.immutable.FieldId;
import com.v7878.dex.immutable.MethodHandleId;
import com.v7878.dex.immutable.MethodId;
import com.v7878.dex.immutable.MethodImplementation;
import com.v7878.dex.immutable.ProtoId;
import com.v7878.dex.immutable.TryBlock;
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
import com.v7878.dex.immutable.debug.DebugItem;
import com.v7878.dex.immutable.debug.EndLocal;
import com.v7878.dex.immutable.debug.LineNumber;
import com.v7878.dex.immutable.debug.RestartLocal;
import com.v7878.dex.immutable.debug.SetEpilogueBegin;
import com.v7878.dex.immutable.debug.SetFile;
import com.v7878.dex.immutable.debug.SetPrologueEnd;
import com.v7878.dex.immutable.debug.StartLocal;
import com.v7878.dex.util.Converter;
import com.v7878.dex.util.DebugInfoMerger;
import com.v7878.dex.util.DebugInfoMerger.MergerDebugItem;
import com.v7878.dex.util.Preconditions;
import com.v7878.dex.util.ShortyUtils;
import com.v7878.dex.util.TryBlocksMerger;
import com.v7878.dex.util.TryBlocksMerger.TryItem;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.IntFunction;
import java.util.function.Supplier;

/**
 * A builder for method bytecode, similar in spirit to the {@code java.lang.classfile} API.
 * <p>
 * Code is a linear sequence of instructions. A <i>position</i> is a point between
 * two adjacent instructions; a <i>label</i> is a named position that can be used as a
 * branch target. A position is a label only within its own builder. Resolving a
 * position from another builder throws {@link IllegalArgumentException}.
 * <p>
 * New instructions are always inserted right after the <i>current</i> position,
 * pushing the code that follows them further; the current position moves forward
 * past each added instruction. The current position starts before the first
 * instruction, and {@link #append_position} moves it to an arbitrary position.
 * <p>
 * The code consists of <i>blocks</i>: the first block exists from the builder's
 * creation, and a new block is started with {@link #append_position} on a fresh
 * label, or cut out of an existing block with {@link #split_block_before} or
 * {@link #split_block_after}. A block is placed into the code with
 * {@link #insert_block} or {@link #attach_block}, and the head of any block can be
 * a target; blocks not inserted explicitly when the code is finished are appended
 * at the end, in the order they appeared.
 * <p>
 * Exception handlers are registered for the code between two labels (either
 * order of the labels means the same range) with {@link #try_catch} or
 * {@link #try_catch_all}; a handler is a label marking the catch code. The
 * registration order matters: exception types are checked in that order, and the
 * first matching handler wins. Ranges may overlap and are split at their borders
 * automatically; an empty range is ignored. Registered handlers can be removed
 * for a range with {@link #remove_try_catch} or {@link #remove_all_try_catch};
 * removals are processed in registration order together with the additions.
 * The methods only queue the handlers: ranges and handlers are resolved when
 * the code is finished, and conflicting registrations fail only then; a removal
 * registered after a conflicting registration comes too late to cancel it.
 */
public final class CodeBuilder {
    private static class Label {
    }

    private class BuilderTryItem implements TryItem {
        private final Object label1, label2, handlerLabel;
        private final TypeId exception;
        private int start = -1, end = -1, handler = -1;

        BuilderTryItem(Object label1, Object label2,
                       TypeId exception, Object handlerLabel) {
            this.label1 = label1;
            this.label2 = label2;
            this.handlerLabel = handlerLabel;
            this.exception = exception;
        }

        private void initLabels() {
            if (start < 0 || end < 0 || (handlerLabel != null && handler < 0)) {
                int l1 = unit(label1);
                int l2 = unit(label2);
                if (l1 < l2) {
                    start = l1;
                    end = l2;
                } else {
                    start = l2;
                    end = l1;
                }
                handler = handlerLabel == null ? -1 : unit(handlerLabel);
            }
        }

        public int start() {
            initLabels();
            return start;
        }

        public int end() {
            initLabels();
            return end;
        }

        public int handler() {
            initLabels();
            return handler;
        }

        public TypeId exception() {
            return exception;
        }
    }

    private class BuilderDebugItem implements MergerDebugItem<BuilderDebugItem> {
        private final Object label;
        private final DebugItem item;
        private final int index;
        private int position = -1;

        BuilderDebugItem(int index, Object label, DebugItem item) {
            this.index = index;
            this.label = label;
            this.item = item;
        }

        private void initLabel() {
            if (position < 0) {
                position = unit(label);
            }
        }

        public int position() {
            initLabel();
            return position;
        }

        public DebugItem item() {
            return item;
        }

        @Override
        public int compareTo(BuilderDebugItem other) {
            if (other == this) return 0;
            int out = Integer.compare(position(), other.position());
            if (out != 0) return out;
            return Integer.compare(index, other.index);
        }
    }

    private interface BuilderNode {
        class Empty implements BuilderNode {
            @Override
            public int units() {
                return 0;
            }

            @Override
            public int count() {
                return 0;
            }

            @Override
            public int generate(Instruction[] out, int index) {
                return index;
            }
        }

        class Metadata extends Empty {
            private final Object value;

            Metadata(Object value) {
                this.value = value;
            }

            public Object metadata() {
                return value;
            }
        }

        BuilderNode PLACEHOLDER = new Empty();
        BuilderNode EMPTY = new Empty();

        default Object metadata() {
            return null;
        }

        default void attach(BuilderPosition position) {
        }

        int units();

        int count();

        int generate(Instruction[] out, int index);
    }

    // Each position is located between two nodes (semantic content, such as an instruction)
    private static class BuilderPosition {
        private final Object owner;

        // Only detached heads have a key. Keep it when the first node changes.
        private Object blockKey;
        private int units, position;
        private BuilderPosition prev, next;
        // Each position contains a pointer to the node following it.
        // The position preceding the first node is called the "head"; the
        // position after the last node is called the "tail", which points
        // to the null node (there is nothing after it).
        //
        // There is a special placeholder node. Such a position is a label: it holds
        // no units, is not part of the chain and only points to the position it names.
        private BuilderNode node;

        BuilderPosition(Object owner) {
            this.owner = owner;
        }

        public boolean is_label() {
            return node == BuilderNode.PLACEHOLDER;
        }

        public boolean is_tail() {
            return next == null && !is_label();
        }

        public BuilderNode node() {
            return node;
        }

        public void node(BuilderNode node, int units) {
            this.node = node;
            this.units = units;
        }

        public void label_to(BuilderPosition to) {
            node(BuilderNode.PLACEHOLDER, 0);
            this.position = 0;
            this.prev = null;
            this.next = to;
        }

        public void copy_node(BuilderPosition pos) {
            node(pos.node(), pos.units());
        }

        public BuilderPosition prev() {
            return prev;
        }

        public BuilderPosition next() {
            return next;
        }

        public static void link(BuilderPosition prev, BuilderPosition next) {
            if (prev != null) prev.next = next;
            if (next != null) next.prev = prev;
        }

        public int units() {
            return units;
        }

        public void update(int units) {
            this.units = units;
        }

        public int position() {
            return position;
        }

        public void position(int position) {
            this.position = position;
        }

        public void add_position(int diff) {
            this.position += diff;
        }
    }

    private static BuilderPosition head(BuilderPosition pos) {
        BuilderPosition prev;
        while ((prev = pos.prev()) != null) {
            pos = prev;
        }
        return pos;
    }

    private static BuilderPosition tail(BuilderPosition pos) {
        BuilderPosition next;
        while ((next = pos.next()) != null) {
            pos = next;
        }
        return pos;
    }

    private static int checkRange(int value, int start, int length) {
        if (length < 0 || value < start || value >= start + length) {
            throw new IndexOutOfBoundsException(
                    String.format("Value %s out of range [%s, %<s + %s)",
                            value, start, length));
        }
        return value;
    }

    private final int regs_size, ins_size;
    private final boolean has_this;
    private final List<BuilderTryItem> try_items;
    private final List<BuilderDebugItem> debug_items;
    private final Object positionOwner = new Object();
    private final Map<Object, BuilderPosition> labels;
    private final Map<Object, BuilderPosition> heads;

    private void addHead(BuilderPosition pos) {
        pos.blockKey = new Object();
        heads.put(pos.blockKey, pos);
    }

    private void replaceHead(BuilderPosition old, BuilderPosition replacement) {
        if (old.blockKey != null) {
            replacement.blockKey = old.blockKey;
            old.blockKey = null;
            heads.put(replacement.blockKey, replacement);
        }
    }

    // TODO: deferred generation
    private final BuilderPosition payloads;
    // Could be a label
    private BuilderPosition current;

    private boolean finished;
    private boolean generate_lines;
    private int synthetic_line;

    private CodeBuilder(int regs_size, int ins_size, boolean add_hidden_this) {
        this.has_this = add_hidden_this;
        int this_reg = add_hidden_this ? 1 : 0;
        this.regs_size = checkRange(regs_size, 0, (1 << 16) - this_reg) + this_reg;
        this.ins_size = checkRange(ins_size, 0, regs_size + 1) + this_reg;
        this.try_items = new ArrayList<>();
        this.debug_items = new ArrayList<>();
        this.labels = new LinkedHashMap<>();
        this.heads = new LinkedHashMap<>();
        addHead(this.current = new BuilderPosition(positionOwner));
        this.payloads = new BuilderPosition(positionOwner);
        this.generate_lines = false;
        this.synthetic_line = 0;
    }

    private List<Instruction> mergeInstructions(BuilderPosition root) {

        boolean changed;
        do {
            changed = false;
            BuilderNode node;
            for (var tmp = root; (node = tmp.node()) != null; tmp = tmp.next()) {
                var node_units = node.units();
                var pos_units = tmp.units();
                if (pos_units != node_units) {
                    changed = true;

                    // The difference can be negative only for two types of corrections:
                    //
                    // 1) If the payload position becomes even
                    // 2) If a zero-size instruction 'expands' and turns the nearest
                    // branch 0 into a non-zero branch (branch 0 is usually large)
                    //
                    // Neither situation should lead to an infinite correction loop
                    //
                    // In the first case, the iterations are finite because the
                    // payloads are located separately and are pointed to only by
                    // fixed-size instructions
                    //
                    // In the second case, an instruction that acquires a
                    // non-zero size never shrinks again
                    int diff = node_units - pos_units;
                    tmp.update(node_units);

                    // Positions are corrected for all nodes, including the last
                    // one (although it contains no instructions)
                    for (var tmp2 = tmp.next(); tmp2 != null; tmp2 = tmp2.next()) {
                        tmp2.add_position(diff);
                    }
                }
            }
        } while (changed);

        int count = 0;
        for (var tmp = root; tmp.node() != null; tmp = tmp.next()) {
            count += tmp.node().count();
        }

        var out = new Instruction[count];
        int index = 0;
        for (var tmp = root; tmp.node() != null; tmp = tmp.next()) {
            index = tmp.node().generate(out, index);
        }
        assert index == count;
        return Converter.asList(out);
    }

    /**
     * Builds the method implementation. Blocks that are not inserted explicitly
     * are appended at the end of the code in the order they appeared.
     *
     * @throws IllegalStateException if called more than once, even if the first call failed
     */
    public MethodImplementation finish() {
        if (finished) {
            throw new IllegalStateException("Code builder already finished");
        }
        finished = true;
        var root = new BuilderPosition(positionOwner);
        {
            var end = root;
            for (var iter = heads.values().iterator(); iter.hasNext(); ) {
                var pos = iter.next();
                iter.remove();
                pos.blockKey = null;
                end = attach(end, pos);
            }
            attach(end, payloads);

            root = exact_position(root);

            int offset = 0;
            for (var tmp = root; tmp != null; tmp = tmp.next()) {
                var node = tmp.node();
                if (node != null) {
                    node.attach(tmp);
                }
                tmp.position(offset);
                offset += tmp.units();
            }
        }

        List<Instruction> insns = mergeInstructions(root);
        IndexedSet<TryBlock> try_blocks = TryBlocksMerger.mergeTryItems(try_items);
        List<DebugItem> debug_info = DebugInfoMerger.mergeDebugItems(debug_items);

        return MethodImplementation.raw(regs_size, insns, try_blocks, debug_info);
    }

    /**
     * Creates a builder with the given register layout, applies {@code consumer}
     * to it and finishes the code; a shortcut for {@code newInstance(...).finish()}.
     *
     * @param regs_size       total number of registers
     * @param ins_size        number of registers holding incoming parameters
     * @param add_hidden_this whether to add an implicit {@code this} register;
     *                        it is added to both sizes
     */
    public static MethodImplementation build(int regs_size, int ins_size, boolean add_hidden_this,
                                             Consumer<CodeBuilder> consumer) {
        var builder = new CodeBuilder(regs_size, ins_size, add_hidden_this);
        consumer.accept(builder);
        return builder.finish();
    }

    /**
     * Shortcut for {@link #build(int, int, boolean, Consumer)} without hidden this.
     */
    public static MethodImplementation build(int regs_size, int ins_size,
                                             Consumer<CodeBuilder> consumer) {
        return build(regs_size, ins_size, false, consumer);
    }

    /**
     * Shortcut for {@link #build(int, int, Consumer)} without parameters.
     */
    public static MethodImplementation build(int regs_size, Consumer<CodeBuilder> consumer) {
        return build(regs_size, 0, consumer);
    }

    /**
     * Creates a builder with the given register layout.
     *
     * @param regs_size       total number of registers
     * @param ins_size        number of registers holding incoming parameters
     * @param add_hidden_this whether to add an implicit {@code this} register;
     *                        it is added to both sizes
     */
    public static CodeBuilder newInstance(int regs_size, int ins_size,
                                          boolean add_hidden_this) {
        return new CodeBuilder(regs_size, ins_size, add_hidden_this);
    }

    /**
     * Shortcut for {@link #newInstance(int, int, boolean)} without hidden this.
     */
    public static CodeBuilder newInstance(int regs_size, int ins_size) {
        return newInstance(regs_size, ins_size, false);
    }

    /**
     * Shortcut for {@link #newInstance(int, int)} without parameters.
     */
    public static CodeBuilder newInstance(int regs_size) {
        return newInstance(regs_size, 0);
    }

    /**
     * Applies exactly one of the branches, depending on {@code value}.
     */
    public CodeBuilder if_(boolean value, Consumer<CodeBuilder> true_branch,
                           Consumer<CodeBuilder> false_branch) {
        if (value) {
            true_branch.accept(this);
        } else {
            false_branch.accept(this);
        }
        return this;
    }

    /**
     * Applies the branch only if {@code value} is true.
     */
    public CodeBuilder if_(boolean value, Consumer<CodeBuilder> true_branch) {
        if (value) {
            true_branch.accept(this);
        }
        return this;
    }

    /**
     * Applies the branch; a plain code block with the builder as context.
     */
    public CodeBuilder commit(Consumer<CodeBuilder> branch) {
        branch.accept(this);
        return this;
    }

    /**
     * Returns the total number of registers.
     */
    public int registers() {
        return regs_size;
    }

    /**
     * Returns the number of registers available for locals.
     */
    public int locals() {
        return regs_size - ins_size;
    }

    /**
     * Returns the number of parameter registers, excluding the implicit this.
     */
    public int parameters() {
        return ins_size - (has_this ? 1 : 0);
    }

    /**
     * Returns the number of parameter registers, including the implicit this.
     */
    public int full_parameters() {
        return ins_size;
    }

    /**
     * Checks that the register index is valid and returns it; uses all registers.
     */
    public int v(int reg) {
        // All registers
        return checkRange(reg, 0, regs_size);
    }

    /**
     * Checks that the register index is valid and returns it; uses only local registers.
     */
    public int l(int reg) {
        // Only local registers
        return checkRange(reg, 0, locals());
    }

    private int p(int reg, boolean include_this) {
        // Only parameter registers
        int this_reg = include_this ? 1 : 0;
        return locals() + checkRange(reg, 0, ins_size - this_reg) + this_reg;
    }

    /**
     * Checks that the register index is valid and returns it;
     * uses only parameter registers, excluding the implicit this.
     */
    public int p(int reg) {
        // Only parameter registers without hidden this
        return p(reg, has_this);
    }

    /**
     * Returns the register holding the implicit {@code this}.
     *
     * @throws IllegalArgumentException if the builder has no implicit this
     */
    public int this_() {
        if (!has_this) {
            throw new IllegalArgumentException("Builder has no 'this' register");
        }
        return p(0, false);
    }

    private int check_reg(int reg) {
        return checkRange(reg, 0, regs_size);
    }

    private int check_reg_pair(int reg_pair) {
        checkRange(reg_pair + 1, 1, regs_size - 1);
        return check_reg(reg_pair);
    }

    private int check_reg_or_pair(int reg_or_pair, boolean isPair) {
        return isPair ? check_reg_pair(reg_or_pair) : check_reg(reg_or_pair);
    }

    // The value register of capture-variable/liberate-variable takes its
    // width from the first character of the type descriptor: Z B C S I F L
    // and array descriptors occupy one register, J D and the lambda
    // descriptor \ a pair.
    private int check_lambda_value_reg(int reg_or_pair, Object constant) {
        if (!(constant instanceof String descriptor)) {
            throw new IllegalArgumentException(
                    "Lambda type descriptor expected, but got: " + constant);
        }
        char first = descriptor.isEmpty() ? 0 : descriptor.charAt(0);
        int width = switch (first) {
            case 'Z', 'B', 'C', 'S', 'I', 'F', 'L', '[' -> 1;
            case 'J', 'D', '\\' -> 2;
            default -> throw new IllegalArgumentException(
                    "Invalid lambda type descriptor: " + descriptor);
        };
        return width == 1 ? check_reg(reg_or_pair) : check_reg_pair(reg_or_pair);
    }

    private int check_reg_empty_range(int first_reg) {
        return checkRange(first_reg, 0, regs_size + 1);
    }

    @SuppressWarnings("UnusedReturnValue")
    private int check_reg_range(int first_reg, int count) {
        if (count == 0) {
            return check_reg_empty_range(first_reg);
        }
        count--;
        checkRange(first_reg + count, count, regs_size - count);
        return check_reg(first_reg);
    }

    private void add(int initial_units, BuilderNode node) {
        assert node != null && node != BuilderNode.PLACEHOLDER;

        if (generate_lines) {
            // Note: Numbering starts from one
            line(++synthetic_line);
        }

        var c = current_();
        var n = new BuilderPosition(positionOwner);

        n.copy_node(c);
        BuilderPosition.link(n, c.next());

        c.node(node, initial_units);
        BuilderPosition.link(c, n);

        current = n;
    }

    private void add(Instruction instruction) {
        int units = instruction.getUnitCount();
        add(units, new BuilderNode() {
            @Override
            public int units() {
                return units;
            }

            @Override
            public int count() {
                return 1;
            }

            @Override
            public int generate(Instruction[] out, int index) {
                out[index] = instruction;
                return index + 1;
            }
        });
    }

    private void add(Format format, IntFunction<Instruction> factory) {
        if (format.isPayload()) {
            throw new AssertionError();
        }
        add(format.getUnitCount(), factory, null);
    }

    private void add(int units, IntFunction<Instruction> factory, Object anchor) {
        add(units, new BuilderNode() {
            BuilderPosition current;

            public void attach(BuilderPosition current) {
                this.current = current;
                if (anchor != null) {
                    labels.put(anchor, current);
                }
            }

            @Override
            public int units() {
                return units;
            }

            @Override
            public int count() {
                return 1;
            }

            @Override
            public int generate(Instruction[] out, int index) {
                var instruction = factory.apply(current.position());
                assert instruction.getUnitCount() == units;
                out[index] = instruction;
                return index + 1;
            }
        });
    }

    private void addPayload(int unit_count, Supplier<Instruction> factory) {
        add(unit_count, new BuilderNode() {
            @Override
            public int units() {
                return unit_count;
            }

            @Override
            public int count() {
                return 1;
            }

            @Override
            public int generate(Instruction[] out, int index) {
                var value = factory.get();
                assert value.getOpcode().isPayload();
                out[index] = value;
                return index + 1;
            }
        });
    }

    // There is at least one non-placeholder position after the placeholder
    private static BuilderPosition exact_position(BuilderPosition pos) {
        while (pos != null && pos.is_label()) {
            // Not a real position
            pos = pos.next();
        }
        return pos;
    }

    private BuilderPosition positionOrNull(Object label) {
        if (label instanceof BuilderPosition bp && bp.owner != positionOwner) {
            throw new IllegalArgumentException("Position belongs to another builder");
        }
        var pos = label instanceof BuilderPosition bp ? bp : labels.get(label);
        if (pos == null) {
            return null;
        }
        return exact_position(pos);
    }

    private BuilderPosition position(Object label) {
        var pos = positionOrNull(label);
        if (pos == null) {
            throw new IllegalStateException("Can't find label: " + label);
        }
        return pos;
    }

    private int unit(Object label) {
        return position(label).position();
    }

    private int branchOffset(int from, Object to, boolean allow_zero) {
        int offset = unit(to) - from;
        if (!allow_zero && offset == 0) {
            throw new IllegalStateException("Zero branch offset is not allowed");
        }
        return offset;
    }

    private int branchOffset(int from, Object to) {
        return branchOffset(from, to, false);
    }

    @SuppressWarnings("SameParameterValue")
    private int branchOffset(Object from, Object to, boolean allow_zero) {
        return branchOffset(unit(from), to, allow_zero);
    }

    /**
     * Creates a fresh label, not attached to any position yet.
     */
    public static Object new_label() {
        return new Label();
    }

    private BuilderPosition current_() {
        return exact_position(current);
    }

    /**
     * Returns the current position as a label.
     */
    public Object current_label() {
        return current_();
    }

    private BuilderPosition attach(BuilderPosition a, BuilderPosition b) {
        assert a != null && b != null && head(a) != head(b);

        var b_tail = tail(b);

        if (!a.is_tail()) {
            b_tail.copy_node(a);
            BuilderPosition.link(b_tail, a.next());
        }

        BuilderPosition.link(a.prev(), b);
        replaceHead(a, b);
        a.label_to(b);

        return b_tail;
    }

    private void insert_block(Object target, boolean move_to_target) {
        BuilderPosition pos = position(target);
        var cur = current_();
        if (head(cur) == head(pos)) {
            throw new IllegalArgumentException(
                    "Attempt to attach '" + target + "' code block to itself");
        }
        if (pos.blockKey == null) {
            throw new IllegalArgumentException(
                    "Attempt to attach non-head block of code '" + target + "'");
        }
        heads.remove(pos.blockKey);
        pos.blockKey = null;
        var new_current = attach(cur, pos);
        if (move_to_target) new_current = pos;
        current = new_current;
    }

    /**
     * Places the block of {@code target} right after the current position.
     * After the call, the current position is right after the inserted block.
     *
     * <pre>
     * A->B-[current]>C->D->#  [target]>E->F->G->#
     *                    ↓
     * A->B-[target]>E->F->G-[current]>C->D->#
     * </pre>
     *
     * @throws IllegalArgumentException if the target is not a block head or is part
     *                                  of the same block as the current position
     */
    public CodeBuilder insert_block(Object target) {
        insert_block(target, false);
        return this;
    }

    /**
     * Places the block of {@code target} right after the current position
     * and moves the current position to the start of the moved block, so that the
     * next instructions are inserted inside it, before its content.
     *
     * <pre>
     * A->B-[current]>C->D->#  [target]>E->F->G->#
     *                    ↓
     * A->B-[current][target]>E->F->G->C->D->#
     * </pre>
     *
     * @throws IllegalArgumentException if the target is not a block head or is part
     *                                  of the same block as the current position
     */
    public CodeBuilder attach_block(Object target) {
        insert_block(target, true);
        return this;
    }

    private Object split_block(Object target, boolean before) {
        BuilderPosition pos = position(target);
        if (pos.is_tail()) {
            throw new IllegalArgumentException(
                    "Attempt to split a block after the last position");
        }
        var prev = pos.prev();
        if (prev == null) {
            throw new IllegalArgumentException(
                    "Attempt to split a block before the first position");
        }

        if (before) {
            var right_head = pos;
            BuilderPosition.link(null, right_head);

            var left_tail = new BuilderPosition(positionOwner);
            BuilderPosition.link(prev, left_tail);

            addHead(right_head);
            return left_tail;
        } else {
            var right_head = new BuilderPosition(positionOwner);
            right_head.copy_node(pos);
            BuilderPosition.link(right_head, pos.next());

            var left_tail = pos;
            BuilderPosition.link(left_tail, null);
            left_tail.node(null, 0);

            addHead(right_head);
            return right_head;
        }
    }

    /**
     * Splits the block of {@code target} in two at the label: the code after the
     * label becomes a new block that starts with {@code target}. Returns the
     * position after the last instruction of the left part: instructions inserted
     * after it extend the left part. The current position is not affected.
     *
     * <pre>
     * A->B-[target]>C->D->#
     *                ↓
     * A->B-[return]># [target]>C->D->#
     * </pre>
     *
     * @throws IllegalArgumentException if {@code target} resolves to a position before
     *                                  the first or after the last instruction of its block
     */
    public Object split_block_before(Object target) {
        return split_block(target, true);
    }

    /**
     * Splits the block of {@code target} in two after the label: the code after
     * the label becomes a new block, while {@code target} stays at the
     * position after the last instruction of the left part. Returns the position
     * before the first instruction of the right part: instructions inserted after
     * it go before its content. The current position is not affected.
     *
     * <pre>
     * A->B-[target]>C->D->#
     *                ↓
     * A->B-[target]># [return]>C->D->#
     * </pre>
     *
     * @throws IllegalArgumentException if {@code target} resolves to a position before
     *                                  the first or after the last instruction of its block
     */
    public Object split_block_after(Object target) {
        return split_block(target, false);
    }

    /**
     * Removes the node following the position of {@code target}. A label bound to
     * that position stays valid and points to the node that followed the removed one.
     * The current position is not moved.
     *
     * @throws IllegalArgumentException if nothing follows the position of {@code target}
     */
    public CodeBuilder remove_node_after(Object target) {
        var pos = position(target);
        var next = pos.next();
        if (next == null) {
            throw new IllegalArgumentException(
                    "The next node doesn't exist");
        }
        BuilderPosition.link(pos.prev(), next);
        replaceHead(pos, next);
        pos.label_to(next);
        return this;
    }

    /**
     * Removes the node following the current position.
     *
     * @throws IllegalArgumentException if nothing follows the current position
     */
    public CodeBuilder remove_next_node() {
        return remove_node_after(current_());
    }

    /**
     * Removes the node preceding the position of {@code target}. A label bound to
     * the preceding position stays valid and points to the position of {@code target}.
     * The current position is not moved.
     *
     * @throws IllegalArgumentException if nothing precedes the position of {@code target}
     */
    public CodeBuilder remove_node_before(Object target) {
        var pos = position(target);
        var prev = pos.prev();
        if (prev == null) {
            throw new IllegalArgumentException(
                    "The previous node doesn't exist");
        }
        BuilderPosition.link(prev.prev(), pos);
        replaceHead(prev, pos);
        prev.label_to(pos);
        return this;
    }

    /**
     * Removes the node preceding the current position.
     *
     * @throws IllegalArgumentException if nothing precedes the current position
     */
    public CodeBuilder remove_prev_node() {
        return remove_node_before(current_());
    }

    /**
     * Returns the position before the first instruction of the block containing {@code label}.
     */
    public Object head_of_block(Object label) {
        return head(position(label));
    }

    /**
     * Returns the position after the last instruction of the block containing {@code label}.
     */
    public Object tail_of_block(Object label) {
        return tail(position(label));
    }

    /**
     * Returns the position after the instruction following {@code label}.
     *
     * @throws IllegalArgumentException if there is no instruction following {@code label}
     */
    public Object next_position(Object label) {
        var pos = position(label).next();
        if (pos == null) {
            throw new IllegalArgumentException(
                    "The next position doesn't exist");
        }
        return pos;
    }

    /**
     * Returns the position before the instruction preceding {@code label}.
     *
     * @throws IllegalArgumentException if there is no instruction preceding {@code label}
     */
    public Object prev_position(Object label) {
        var pos = position(label).prev();
        if (pos == null) {
            throw new IllegalArgumentException(
                    "The previous position doesn't exist");
        }
        return pos;
    }

    // TODO: public ??? position_info(Object label)

    /**
     * Moves the current position to {@code label}. If the label is unknown, starts
     * a new block, attaches the label to its start and moves the current
     * position there.
     *
     * @throws NullPointerException if the label is null
     */
    public CodeBuilder append_position(Object label) {
        Objects.requireNonNull(label);

        var pos = positionOrNull(label);
        if (pos == null) {
            pos = new BuilderPosition(positionOwner);
            addHead(pos);
            labels.put(label, pos);
        }

        current = pos;
        return this;
    }

    /**
     * Attaches {@code label} to the current position.
     *
     * @throws IllegalArgumentException if the label already exists or is a position
     */
    public CodeBuilder label(Object label) {
        Objects.requireNonNull(label);

        if (label instanceof BuilderPosition ||
                labels.putIfAbsent(label, current_()) != null) {
            throw new IllegalArgumentException(
                    "Label " + label + " already exists");
        }

        return this;
    }

    /**
     * Removes {@code label}; until it is attached again,
     * it behaves as if it had never been attached.
     *
     * @throws IllegalArgumentException if the label is a position
     */
    public CodeBuilder remove_label(Object label) {
        Objects.requireNonNull(label);

        if (label instanceof BuilderPosition) {
            throw new IllegalArgumentException(
                    "Label " + label + " can't be removed");
        }
        labels.remove(label);

        return this;
    }

    /**
     * Attaches {@code label} to the current position. If the label was already
     * attached, its attachment point is moved; otherwise this is the same as
     * {@link #label}.
     *
     * @throws IllegalArgumentException if the label is a position
     */
    public CodeBuilder replace_label(Object label) {
        Objects.requireNonNull(label);

        if (label instanceof BuilderPosition) {
            throw new IllegalArgumentException(
                    "Label " + label + " can't be replaced");
        }
        labels.put(label, current_());

        return this;
    }

    private void addTryBlock(Object label1, Object label2, TypeId exceptionType, Object handler) {
        Objects.requireNonNull(label1);
        Objects.requireNonNull(label2);
        try_items.add(new BuilderTryItem(label1, label2, exceptionType, handler));
    }

    /**
     * Registers {@code handler} for {@code exceptionType} thrown inside the range
     * between {@code label1} and {@code label2}.
     *
     * @throws NullPointerException     if any argument is null
     * @throws IllegalArgumentException from {@link #finish} if this exception type
     *                                  is already handled in an overlapping part of
     *                                  the range
     */
    public CodeBuilder try_catch(Object label1, Object label2, TypeId exceptionType, Object handler) {
        Objects.requireNonNull(exceptionType);
        Objects.requireNonNull(handler);
        addTryBlock(label1, label2, exceptionType, handler);
        return this;
    }

    /**
     * Shortcut for {@link #try_catch(Object, Object, TypeId, Object)} that uses
     * the current position as the handler: call it right before emitting the
     * catch code.
     */
    public CodeBuilder try_catch(Object label1, Object label2, TypeId exceptionType) {
        return try_catch(label1, label2, exceptionType, current_label());
    }

    /**
     * Registers a catch-all {@code handler} for any exception thrown inside the
     * range between {@code label1} and {@code label2}.
     *
     * @throws NullPointerException     if any argument is null
     * @throws IllegalArgumentException from {@link #finish} if a catch-all handler
     *                                  is already registered for an overlapping part
     *                                  of the range
     */
    public CodeBuilder try_catch_all(Object label1, Object label2, Object handler) {
        Objects.requireNonNull(handler);
        addTryBlock(label1, label2, null, handler);
        return this;
    }

    /**
     * Shortcut for {@link #try_catch_all(Object, Object, Object)} that uses the
     * current position as the handler: call it right before emitting the catch
     * code.
     */
    public CodeBuilder try_catch_all(Object label1, Object label2) {
        return try_catch_all(label1, label2, current_label());
    }

    /**
     * Registers a handler from {@code table} for each exception type inside the
     * range between {@code label1} and {@code label2}. The iteration order of the
     * table defines the check order, so a map with a predictable order is
     * recommended.
     */
    public CodeBuilder try_catch(Object label1, Object label2, Map<TypeId, ?> table) {
        for (var entry : table.entrySet()) {
            try_catch(label1, label2, entry.getKey(), entry.getValue());
        }
        return this;
    }

    /**
     * Combination of {@link #try_catch_all(Object, Object, Object)} and
     * {@link #try_catch(Object, Object, Map)} for the same range: a catch-all
     * handler plus a table of typed handlers.
     */
    public CodeBuilder try_catch(Object label1, Object label2,
                                 Object catch_all_handler,
                                 Map<TypeId, ?> table) {
        return try_catch_all(label1, label2, catch_all_handler)
                .try_catch(label1, label2, table);
    }

    /**
     * Removes handlers of {@code exceptionType} registered for the range between
     * {@code label1} and {@code label2}; only the parts of earlier registrations
     * that fall inside the range are affected.
     *
     * @throws NullPointerException if any argument is null
     */
    public CodeBuilder remove_try_catch(Object label1, Object label2, TypeId exceptionType) {
        Objects.requireNonNull(exceptionType);
        addTryBlock(label1, label2, exceptionType, null);
        return this;
    }

    /**
     * Removes all exception handlers, typed and catch-all, registered for the
     * range between {@code label1} and {@code label2}; only the parts of earlier
     * registrations that fall inside the range are affected.
     *
     * @throws NullPointerException if label1 or label2 is null
     */
    public CodeBuilder remove_all_try_catch(Object label1, Object label2) {
        addTryBlock(label1, label2, null, null);
        return this;
    }

    private CodeBuilder addDebugItem(Object label, DebugItem item) {
        Objects.requireNonNull(label);
        Objects.requireNonNull(item);
        debug_items.add(new BuilderDebugItem(debug_items.size(), label, item));
        return this;
    }

    public CodeBuilder generate_lines(boolean value) {
        generate_lines = value;
        return this;
    }

    public CodeBuilder generate_lines() {
        return generate_lines(true);
    }

    public CodeBuilder line(Object label, int line) {
        return addDebugItem(label, LineNumber.of(line));
    }

    public CodeBuilder prologue(Object label) {
        return addDebugItem(label, SetPrologueEnd.INSTANCE);
    }

    public CodeBuilder epilogue(Object label) {
        return addDebugItem(label, SetEpilogueBegin.INSTANCE);
    }

    public CodeBuilder source(Object label, String name) {
        return addDebugItem(label, SetFile.of(name));
    }

    public CodeBuilder local(Object label, int register, String name, TypeId type, String signature) {
        return addDebugItem(label, StartLocal.of(register, name, type, signature));
    }

    public CodeBuilder local(Object label, int register, String name, TypeId type) {
        return local(label, register, name, type, null);
    }

    public CodeBuilder end_local(Object label, int register) {
        return addDebugItem(label, EndLocal.of(register));
    }

    public CodeBuilder restart_local(Object label, int register) {
        return addDebugItem(label, RestartLocal.of(register));
    }

    public CodeBuilder line(int line) {
        return line(current_label(), line);
    }

    public CodeBuilder prologue() {
        return prologue(current_label());
    }

    public CodeBuilder epilogue() {
        return epilogue(current_label());
    }

    public CodeBuilder source(String name) {
        return source(current_label(), name);
    }

    public CodeBuilder local(int register, String name, TypeId type, String signature) {
        return local(current_label(), register, name, type, signature);
    }

    public CodeBuilder local(int register, String name, TypeId type) {
        return local(register, name, type, null);
    }

    public CodeBuilder end_local(int register) {
        return end_local(current_label(), register);
    }

    public CodeBuilder restart_local(int register) {
        return restart_local(current_label(), register);
    }

    public CodeBuilder put_metadata(Object value) {
        Objects.requireNonNull(value);
        add(0, new BuilderNode.Metadata(value));
        return this;
    }

    public Object get_metadata(Object label) {
        var node = position(label).node();
        return node == null ? null : node.metadata();
    }

    private void format_v4_checks(int arg_count, int... args) {
        if (arg_count != args.length) {
            throw new IllegalArgumentException("arg_count != args.length");
        }
        checkRange(arg_count, 0, 5);
        if (arg_count >= 4) check_reg(args[3]);
        if (arg_count >= 3) check_reg(args[2]);
        if (arg_count >= 2) check_reg(args[1]);
        if (arg_count >= 1) check_reg(args[0]);
    }

    private void format_v5_checks(int arg_count, int... args) {
        if (arg_count != args.length) {
            throw new IllegalArgumentException("arg_count != args.length");
        }
        checkRange(arg_count, 0, 6);
        if (arg_count >= 5) check_reg(args[4]);
        if (arg_count >= 4) check_reg(args[3]);
        if (arg_count >= 3) check_reg(args[2]);
        if (arg_count >= 2) check_reg(args[1]);
        if (arg_count >= 1) check_reg(args[0]);
    }

    // <ØØ|op> op
    public CodeBuilder f10x(Opcode op) {
        add(InstructionN0x.of(op));
        return this;
    }

    // <B|A|op> op vA, vB
    public CodeBuilder f12x(Opcode op, int reg_or_pair1, int reg_or_pair2) {
        add(InstructionN2x.of(op,
                check_reg_or_pair(reg_or_pair1, op.isRegPair(0)),
                check_reg_or_pair(reg_or_pair2, op.isRegPair(1))));
        return this;
    }

    // <B|A|op> op vA, #+B
    public CodeBuilder f11n(Opcode op, int reg_or_pair, int value) {
        add(InstructionN1i.of(op,
                check_reg_or_pair(reg_or_pair, op.isRegPair(0)),
                value));
        return this;
    }

    // <B|A|op> op vA, {#uB}
    public CodeBuilder f11p(Opcode op, int reg_or_pair, int value) {
        add(InstructionN1p.of(op,
                check_reg_or_pair(reg_or_pair, op.isRegPair(0)),
                value));
        return this;
    }

    // <AA|op> op vAA
    public CodeBuilder f11x(Opcode op, int reg_or_pair) {
        add(InstructionN1x.of(op, check_reg_or_pair(reg_or_pair, op.isRegPair(0))));
        return this;
    }

    // <AA|op> op +AA
    public CodeBuilder f10t(Opcode op, Object target) {
        add(op.format(), position -> InstructionN0t.of(op, branchOffset(position, target)));
        return this;
    }

    // <AA|op BBBB> op AA, kind@BBBB
    public CodeBuilder f20bc(Opcode op, VerificationError error,
                             ReferenceType type, Object reference) {
        add(InstructionN0ci.of(op, error, type, reference));
        return this;
    }

    // <ØØ|op AAAA> op +AAAA
    public CodeBuilder f20t(Opcode op, Object target) {
        add(op.format(), position -> InstructionN0t.of(op, branchOffset(position, target)));
        return this;
    }

    // <AAhi|op AAAAlo> op +AAAAAA
    public CodeBuilder f20t_24(Opcode op, Object target) {
        add(op.format(), position -> InstructionN0t.of(op, branchOffset(position, target)));
        return this;
    }

    // <AA|op BBBB> op vAA, vBBBB
    public CodeBuilder f22x(Opcode op, int reg_or_pair1, int reg_or_pair2) {
        add(InstructionN2x.of(op,
                check_reg_or_pair(reg_or_pair1, op.isRegPair(0)),
                check_reg_or_pair(reg_or_pair2, op.isRegPair(1))));
        return this;
    }

    // <AA|op BBBB> op vAA, +BBBB
    public CodeBuilder f21t(Opcode op, int reg_or_pair, Object target) {
        check_reg_or_pair(reg_or_pair, op.isRegPair(0));
        add(op.format(), position -> InstructionN1t.of(
                op, reg_or_pair, branchOffset(position, target)));
        return this;
    }

    // <AA|op BBBB> op vAA, #+BBBB
    public CodeBuilder f21s(Opcode op, int reg_or_pair, int value) {
        add(InstructionN1i.of(op,
                check_reg_or_pair(reg_or_pair, op.isRegPair(0)),
                value));
        return this;
    }

    // <AA|op BBBB> op vAA, #+BBBB0000
    public CodeBuilder f21ih(Opcode op, int reg, int value) {
        add(InstructionN1i.of(op, check_reg(reg), value));
        return this;
    }

    // <AA|op BBBB> op vAA, #+BBBB000000000000
    public CodeBuilder f21lh(Opcode op, int reg_pair, long value) {
        add(InstructionN1l.of(op, check_reg_pair(reg_pair), value));
        return this;
    }

    // <AA|op BBBB> op vAA, @BBBB
    public CodeBuilder f21c(Opcode op, int reg_or_pair, Object constant) {
        int reg = op == CAPTURE_VARIABLE
                ? check_lambda_value_reg(reg_or_pair, constant)
                : check_reg_or_pair(reg_or_pair, op.isRegPair(0));
        add(InstructionN1c.of(op, reg, constant));
        return this;
    }

    // <AA|op CC|BB> op vAA, vBB, vCC
    public CodeBuilder f23x(Opcode op, int reg_or_pair1, int reg_or_pair2, int reg_or_pair3) {
        add(InstructionN3x.of(op,
                check_reg_or_pair(reg_or_pair1, op.isRegPair(0)),
                check_reg_or_pair(reg_or_pair2, op.isRegPair(1)),
                check_reg_or_pair(reg_or_pair3, op.isRegPair(2))));
        return this;
    }

    // <G|B|op F|E|D|C> op vC, {vD, vE, vF, vG} (B: count)
    public CodeBuilder f25x(Opcode op, int closure_reg, int... args) {
        int arg_count = args.length;
        check_reg_pair(closure_reg);
        Preconditions.check25xRegisterCount(arg_count);
        for (int arg : args) {
            check_reg(arg);
        }
        add(InstructionNv5x.of(op, closure_reg, arg_count,
                arg_count > 0 ? args[0] : 0,
                arg_count > 1 ? args[1] : 0,
                arg_count > 2 ? args[2] : 0,
                arg_count > 3 ? args[3] : 0));
        return this;
    }

    // <AA|op CC|BB> op vAA, vBB, #+CC
    public CodeBuilder f22b(Opcode op, int reg_or_pair1, int reg_or_pair2, int value) {
        add(InstructionN2i.of(op,
                check_reg_or_pair(reg_or_pair1, op.isRegPair(0)),
                check_reg_or_pair(reg_or_pair2, op.isRegPair(1)),
                value));
        return this;
    }

    // <B|A|op CCCC> op vA, vB, +CCCC
    public CodeBuilder f22t(Opcode op, int reg_or_pair1, int reg_or_pair2, Object target) {
        check_reg_or_pair(reg_or_pair1, op.isRegPair(0));
        check_reg_or_pair(reg_or_pair2, op.isRegPair(1));
        add(op.format(), position -> InstructionN2t.of(
                op, reg_or_pair1, reg_or_pair2, branchOffset(position, target)));
        return this;
    }

    // <B|A|op CCCC> op vA, vB, #+CCCC
    public CodeBuilder f22s(Opcode op, int reg_or_pair1, int reg_or_pair2, int value) {
        add(InstructionN2i.of(op,
                check_reg_or_pair(reg_or_pair1, op.isRegPair(0)),
                check_reg_or_pair(reg_or_pair2, op.isRegPair(1)),
                value));
        return this;
    }

    // <B|A|op CCCC> op vA, vB, @CCCC
    public CodeBuilder f22c(Opcode op, int reg_or_pair1, int reg_or_pair2, Object constant) {
        int reg1 = op == LIBERATE_VARIABLE
                ? check_lambda_value_reg(reg_or_pair1, constant)
                : check_reg_or_pair(reg_or_pair1, op.isRegPair(0));
        add(InstructionN2c.of(op, reg1,
                check_reg_or_pair(reg_or_pair2, op.isRegPair(1)),
                constant));
        return this;
    }

    // <ØØ|op AAAAlo AAAAhi> op +AAAAAAAA
    public CodeBuilder f30t(Opcode op, Object target) {
        add(op.format(), position -> InstructionN0t.of(op,
                branchOffset(position, target, true)));
        return this;
    }

    // <ØØ|op AAAA BBBB> op vAAAA, vBBBB
    public CodeBuilder f32x(Opcode op, int reg_or_pair1, int reg_or_pair2) {
        add(InstructionN2x.of(op,
                check_reg_or_pair(reg_or_pair1, op.isRegPair(0)),
                check_reg_or_pair(reg_or_pair2, op.isRegPair(1))));
        return this;
    }

    // <AA|op BBBBlo BBBBhi> op vAA, #+BBBBBBBB
    public CodeBuilder f31i(Opcode op, int reg_or_pair, int value) {
        add(InstructionN1i.of(op,
                check_reg_or_pair(reg_or_pair, op.isRegPair(0)),
                value));
        return this;
    }

    // <AA|op BBBBlo BBBBhi> op vAA, +BBBBBBBB
    public CodeBuilder f31t(Opcode op, int reg_or_pair, Object target) {
        check_reg_or_pair(reg_or_pair, op.isRegPair(0));
        add(op.format(), position -> InstructionN1t.of(
                op, reg_or_pair, branchOffset(position, target)));
        return this;
    }

    // <AA|op BBBBlo BBBBhi> op vAA, @BBBBBBBB
    public CodeBuilder f31c(Opcode op, int reg_or_pair, Object constant) {
        add(InstructionN1c.of(op,
                check_reg_or_pair(reg_or_pair, op.isRegPair(0)),
                constant));
        return this;
    }

    // <Ø|A|op BBBB F|E|D|C> [A] op {vC, vD, vE, vF}, @BBBB
    public CodeBuilder f34c(Opcode op, Object constant, int... args) {
        int arg_count = args.length;
        format_v4_checks(arg_count, args);
        add(InstructionNv4c.of(op, arg_count,
                arg_count > 0 ? args[0] : 0,
                arg_count > 1 ? args[1] : 0,
                arg_count > 2 ? args[2] : 0,
                arg_count > 3 ? args[3] : 0,
                constant));
        return this;
    }

    // <A|G|op BBBB F|E|D|C> [A] op {vC, vD, vE, vF, vG}, @BBBB
    public CodeBuilder f35c(Opcode op, Object constant, int... args) {
        int arg_count = args.length;
        format_v5_checks(arg_count, args);
        add(InstructionNv5c.of(op, arg_count,
                arg_count > 0 ? args[0] : 0,
                arg_count > 1 ? args[1] : 0,
                arg_count > 2 ? args[2] : 0,
                arg_count > 3 ? args[3] : 0,
                arg_count > 4 ? args[4] : 0,
                constant));
        return this;
    }

    // <AA|op BBBB CCCC> op {vCCCC .. vNNNN}, @BBBB (where NNNN = CCCC+AA-1)
    public CodeBuilder f3rc(Opcode op, Object constant, int arg_count, int first_arg_reg) {
        check_reg_range(first_arg_reg, arg_count);
        add(InstructionNrc.of(op, arg_count, first_arg_reg, constant));
        return this;
    }

    // <exop BBBBlo BBBBhi AAAA> exop AAAA, kind@BBBBBBBB
    public CodeBuilder f40sc(Opcode op, VerificationError error,
                             ReferenceType type, Object reference) {
        add(InstructionN0ci.of(op, error, type, reference));
        return this;
    }

    // <exop BBBBlo BBBBhi AAAA> exop vAAAA, @BBBBBBBB
    public CodeBuilder f41c(Opcode op, int reg_or_pair, Object constant) {
        add(InstructionN1c.of(op,
                check_reg_or_pair(reg_or_pair, op.isRegPair(0)),
                constant));
        return this;
    }

    // <A|G|op BBBB F|E|D|C HHHH> [A] op {vC, vD, vE, vF, vG}, @BBBB
    public CodeBuilder f45cc(Opcode op, Object constant1, Object constant2, int... args) {
        int arg_count = args.length;
        format_v5_checks(arg_count, args);
        add(InstructionNv5cc.of(op, arg_count,
                arg_count > 0 ? args[0] : 0,
                arg_count > 1 ? args[1] : 0,
                arg_count > 2 ? args[2] : 0,
                arg_count > 3 ? args[3] : 0,
                arg_count > 4 ? args[4] : 0,
                constant1, constant2));
        return this;
    }

    // <AA|op BBBB CCCC HHHH> op {vCCCC .. vNNNN}, @BBBB, @HHHH (where NNNN = CCCC+AA-1)
    public CodeBuilder f4rcc(Opcode op, Object constant1,
                             Object constant2, int arg_count, int first_arg_reg) {
        check_reg_range(first_arg_reg, arg_count);
        add(InstructionNrcc.of(op, arg_count, first_arg_reg, constant1, constant2));
        return this;
    }

    // <AA|op BBBBlolo BBBBlohi BBBBhilo BBBBhihi> op vAA, #+BBBBBBBBBBBBBBBB
    public CodeBuilder f51l(Opcode op, int reg_pair, long value) {
        add(InstructionN1l.of(op, check_reg_pair(reg_pair), value));
        return this;
    }

    // <exop CCCClo CCCChi AAAA BBBB> exop vAAAA, vBBBB, @CCCCCCCC
    public CodeBuilder f52c(Opcode op, int reg_or_pair1, int reg_or_pair2, Object constant) {
        add(InstructionN2c.of(op,
                check_reg_or_pair(reg_or_pair1, op.isRegPair(0)),
                check_reg_or_pair(reg_or_pair2, op.isRegPair(1)),
                constant));
        return this;
    }

    // <exop BBBBlo BBBBhi AAAA CCCC> exop {vCCCC .. vNNNN}, @BBBBBBBB (where NNNN = CCCC+AAAA-1)
    public CodeBuilder f5rc(Opcode op, Object constant, int arg_count, int first_arg_reg) {
        check_reg_range(first_arg_reg, arg_count);
        add(InstructionNrc.of(op, arg_count, first_arg_reg, constant));
        return this;
    }

    private CodeBuilder switch_payload_internal(Opcode op, Object anchor, IntMap<?> table) {
        Preconditions.checkFormat(op, "SwitchPayload",
                PackedSwitchPayload, SparseSwitchPayload,
                MPackedSwitchPayload, MSparseSwitchPayload);
        switch (op.format()) {
            case PackedSwitchPayload, MPackedSwitchPayload -> {
                if (table.size() <= 1) {
                    break;
                }
                if (table.lastKey() - table.firstKey() == table.size() - 1) {
                    break;
                }
                throw new IllegalArgumentException("Packed switch payload requires"
                        + " consecutive keys: got " + table.size() + " keys spanning "
                        + table.firstKey() + ".." + table.lastKey());
            }
        }

        var size = table.size();
        var units = Preconditions.getSwitchPayloadUnitCount(op, size);

        addPayload(units, () -> {
            var elements = new ArrayIndexedSet<SwitchElement>(size);
            for (int i = 0; i < size; i++) {
                elements.append(SwitchElement.of(table.keyAt(i),
                        branchOffset(anchor, table.valueAt(i), true)));
            }
            return SwitchPayload.raw(op, elements);
        });
        return this;
    }

    public CodeBuilder switch_payload(Opcode op, Object anchor, IntMap<?> table) {
        Objects.requireNonNull(op);
        Objects.requireNonNull(anchor);
        table = table.duplicate();
        int size = table.size();
        for (int i = 0; i < size; i++) {
            Objects.requireNonNull(table.valueAt(i));
        }
        return switch_payload_internal(op, anchor, table);
    }

    public CodeBuilder switch_payload(Opcode op, Object anchor, Map<Integer, ?> table) {
        Objects.requireNonNull(op);
        Objects.requireNonNull(anchor);
        var map = new IntMap<>(table.size());
        table.forEach((key, value) -> map.put(key, Objects.requireNonNull(value)));
        return switch_payload_internal(op, anchor, map);
    }

    public CodeBuilder raw(Instruction instruction) {
        add(instruction);
        return this;
    }

    public CodeBuilder odd_spacer() {
        add(0, new BuilderNode() {
            BuilderPosition current;

            public void attach(BuilderPosition current) {
                this.current = current;
            }

            @Override
            public int units() {
                return current.position() & 0x1;
            }

            @Override
            public int count() {
                return units() == 0 ? 0 : 1;
            }

            @Override
            public int generate(Instruction[] out, int index) {
                if (units() != 0) {
                    out[index++] = InstructionN0x.of(NOP);
                }
                return index;
            }
        });
        return this;
    }

    public CodeBuilder raw_nop() {
        return f10x(NOP);
    }

    public CodeBuilder nop() {
        add(0, BuilderNode.EMPTY);
        return this;
    }

    /**
     * @param obj_reg u16
     */
    public CodeBuilder check_nonnull(int obj_reg) {
        // Present since the very first Android builds
        return invoke_range(InvokeKind.VIRTUAL, OBJECT_GET_CLASS, obj_reg);
    }

    /**
     * @param dst_reg u4
     * @param src_reg u4
     */
    public CodeBuilder raw_move(int dst_reg, int src_reg) {
        return f12x(MOVE, dst_reg, src_reg);
    }

    /**
     * @param dst_reg u8
     * @param src_reg u16
     */
    public CodeBuilder raw_move_from16(int dst_reg, int src_reg) {
        return f22x(MOVE_FROM16, dst_reg, src_reg);
    }

    /**
     * @param dst_reg u16
     * @param src_reg u16
     */
    public CodeBuilder raw_move_16(int dst_reg, int src_reg) {
        return f32x(MOVE_16, dst_reg, src_reg);
    }

    /**
     * @param dst_reg u16
     * @param src_reg u16
     */
    public CodeBuilder move(int dst_reg, int src_reg) {
        if (dst_reg == src_reg) {
            check_reg(dst_reg);
            return nop();
        }
        if (uwidth(src_reg, 4) && uwidth(dst_reg, 4)) {
            return raw_move(dst_reg, src_reg);
        }
        if (uwidth(dst_reg, 8)) {
            return raw_move_from16(dst_reg, src_reg);
        }
        return raw_move_16(dst_reg, src_reg);
    }

    /**
     * @param dst_reg_pair u4
     * @param src_reg_pair u4
     */
    public CodeBuilder raw_move_wide(int dst_reg_pair, int src_reg_pair) {
        return f12x(MOVE_WIDE, dst_reg_pair, src_reg_pair);
    }

    /**
     * @param dst_reg_pair u8
     * @param src_reg_pair u16
     */
    public CodeBuilder raw_move_wide_from16(int dst_reg_pair, int src_reg_pair) {
        return f22x(MOVE_WIDE_FROM16, dst_reg_pair, src_reg_pair);
    }

    /**
     * @param dst_reg_pair u16
     * @param src_reg_pair u16
     */
    public CodeBuilder raw_move_wide_16(int dst_reg_pair, int src_reg_pair) {
        return f32x(MOVE_WIDE_16, dst_reg_pair, src_reg_pair);
    }

    /**
     * @param dst_reg_pair u16
     * @param src_reg_pair u16
     */
    public CodeBuilder move_wide(int dst_reg_pair, int src_reg_pair) {
        if (dst_reg_pair == src_reg_pair) {
            check_reg_pair(dst_reg_pair);
            return nop();
        }
        if (uwidth(src_reg_pair, 4) && uwidth(dst_reg_pair, 4)) {
            return raw_move_wide(dst_reg_pair, src_reg_pair);
        }
        if (uwidth(dst_reg_pair, 8)) {
            return raw_move_wide_from16(dst_reg_pair, src_reg_pair);
        }
        return raw_move_wide_16(dst_reg_pair, src_reg_pair);
    }

    /**
     * @param dst_reg u4
     * @param src_reg u4
     */
    public CodeBuilder raw_move_object(int dst_reg, int src_reg) {
        return f12x(MOVE_OBJECT, dst_reg, src_reg);
    }

    /**
     * @param dst_reg u8
     * @param src_reg u16
     */
    public CodeBuilder raw_move_object_from16(int dst_reg, int src_reg) {
        return f22x(MOVE_OBJECT_FROM16, dst_reg, src_reg);
    }

    /**
     * @param dst_reg u16
     * @param src_reg u16
     */
    public CodeBuilder raw_move_object_16(int dst_reg, int src_reg) {
        return f32x(MOVE_OBJECT_16, dst_reg, src_reg);
    }

    /**
     * @param dst_reg u16
     * @param src_reg u16
     */
    public CodeBuilder move_object(int dst_reg, int src_reg) {
        if (dst_reg == src_reg) {
            check_reg(dst_reg);
            return nop();
        }
        if (uwidth(src_reg, 4) && uwidth(dst_reg, 4)) {
            return raw_move_object(dst_reg, src_reg);
        }
        if (uwidth(dst_reg, 8)) {
            return raw_move_object_from16(dst_reg, src_reg);
        }
        return raw_move_object_16(dst_reg, src_reg);
    }

    /**
     * @param shorty          any of V Z B S C I F J D L
     * @param dst_reg_or_pair u16
     * @param src_reg_or_pair u16
     */
    public CodeBuilder move_shorty(char shorty, int dst_reg_or_pair, int src_reg_or_pair) {
        return switch (shorty) {
            case 'V' -> {
                check_reg_empty_range(dst_reg_or_pair);
                check_reg_empty_range(src_reg_or_pair);
                yield nop();
            }
            case 'Z', 'B', 'C', 'S', 'I', 'F' -> move(dst_reg_or_pair, src_reg_or_pair);
            case 'J', 'D' -> move_wide(dst_reg_or_pair, src_reg_or_pair);
            case 'L' -> move_object(dst_reg_or_pair, src_reg_or_pair);
            default -> throw invalidShorty(shorty);
        };
    }

    /**
     * @param shorty        array of V Z B S C I F J D L
     * @param first_dst_reg u16
     * @param first_src_reg u16
     */
    public CodeBuilder move_range(String shorty, int first_dst_reg, int first_src_reg) {
        char[] chars = shorty.toCharArray();
        int size = 0;
        for (char value : chars) {
            size += ShortyUtils.getRegisterCountWithCheck(value);
        }
        check_reg_range(first_dst_reg, size);
        check_reg_range(first_src_reg, size);
        if (size <= 0 || (first_dst_reg == first_src_reg)) {
            return nop();
        }
        if (first_src_reg < first_dst_reg) {
            // Copy backwards
            int offset = size;
            for (int i = chars.length - 1; i >= 0; i--) {
                char value = chars[i];
                offset -= ShortyUtils.getRegisterCount(value);
                move_shorty(value, first_dst_reg + offset,
                        first_src_reg + offset);
            }
        } else {
            int offset = 0;
            for (char value : chars) {
                move_shorty(value, first_dst_reg + offset,
                        first_src_reg + offset);
                offset += ShortyUtils.getRegisterCount(value);
            }
        }
        return this;
    }

    /**
     * @param dst_reg u8
     */
    public CodeBuilder move_result(int dst_reg) {
        return f11x(MOVE_RESULT, dst_reg);
    }

    /**
     * @param dst_reg_pair u8
     */
    public CodeBuilder move_result_wide(int dst_reg_pair) {
        return f11x(MOVE_RESULT_WIDE, dst_reg_pair);
    }

    /**
     * @param dst_reg u8
     */
    public CodeBuilder move_result_object(int dst_reg) {
        return f11x(MOVE_RESULT_OBJECT, dst_reg);
    }

    /**
     * @param shorty          any of V Z B S C I F J D L
     * @param dst_reg_or_pair u8
     */
    public CodeBuilder move_result_shorty(char shorty, int dst_reg_or_pair) {
        return switch (shorty) {
            case 'V' -> {
                check_reg_empty_range(dst_reg_or_pair);
                yield nop();
            }
            case 'Z', 'B', 'C', 'S', 'I', 'F' -> move_result(dst_reg_or_pair);
            case 'J', 'D' -> move_result_wide(dst_reg_or_pair);
            case 'L' -> move_result_object(dst_reg_or_pair);
            default -> throw invalidShorty(shorty);
        };
    }

    /**
     * @param dst_reg u8
     */
    public CodeBuilder move_exception(int dst_reg) {
        return f11x(MOVE_EXCEPTION, dst_reg);
    }

    public CodeBuilder return_void() {
        return f10x(RETURN_VOID);
    }

    /**
     * @param return_value_reg u8
     */
    public CodeBuilder return_(int return_value_reg) {
        return f11x(RETURN, return_value_reg);
    }

    /**
     * @param return_value_reg_pair u8
     */
    public CodeBuilder return_wide(int return_value_reg_pair) {
        return f11x(RETURN_WIDE, return_value_reg_pair);
    }

    /**
     * @param return_value_reg u8
     */
    public CodeBuilder return_object(int return_value_reg) {
        return f11x(RETURN_OBJECT, return_value_reg);
    }

    /**
     * @param shorty                   any of V Z B S C I F J D L
     * @param return_value_reg_or_pair u8
     */
    public CodeBuilder return_shorty(char shorty, int return_value_reg_or_pair) {
        return switch (shorty) {
            case 'V' -> {
                check_reg_empty_range(return_value_reg_or_pair);
                yield return_void();
            }
            case 'Z', 'B', 'C', 'S', 'I', 'F' -> return_(return_value_reg_or_pair);
            case 'J', 'D' -> return_wide(return_value_reg_or_pair);
            case 'L' -> return_object(return_value_reg_or_pair);
            default -> throw invalidShorty(shorty);
        };
    }

    /**
     * @param dst_reg u4
     * @param value   s4
     */
    public CodeBuilder raw_const_4(int dst_reg, int value) {
        return f11n(CONST_4, dst_reg, value);
    }

    /**
     * @param dst_reg u8
     * @param value   s16
     */
    public CodeBuilder raw_const_16(int dst_reg, int value) {
        return f21s(CONST_16, dst_reg, value);
    }

    /**
     * @param dst_reg u8
     * @param value   s32
     */
    public CodeBuilder raw_const(int dst_reg, int value) {
        return f31i(CONST, dst_reg, value);
    }

    /**
     * @param dst_reg u8
     * @param value   s32 with zeros in low 16 bits
     */
    public CodeBuilder raw_const_high16(int dst_reg, int value) {
        return f21ih(CONST_HIGH16, dst_reg, value);
    }

    /**
     * @param dst_reg u8
     * @param value   s32
     */
    public CodeBuilder const_(int dst_reg, int value) {
        if (uwidth(dst_reg, 4) && swidth(value, 4)) {
            return raw_const_4(dst_reg, value);
        }
        if (swidth(value, 16)) {
            return raw_const_16(dst_reg, value);
        }
        if (hwidth32(value, 16)) {
            return raw_const_high16(dst_reg, value);
        }
        return raw_const(dst_reg, value);
    }

    /**
     * @param dst_reg_pair u8
     * @param value        s16
     */
    public CodeBuilder raw_const_wide_16(int dst_reg_pair, int value) {
        return f21s(CONST_WIDE_16, dst_reg_pair, value);
    }

    /**
     * @param dst_reg_pair u8
     * @param value        s32
     */
    public CodeBuilder raw_const_wide_32(int dst_reg_pair, int value) {
        return f31i(CONST_WIDE_32, dst_reg_pair, value);
    }

    /**
     * @param dst_reg_pair u8
     * @param value        s64
     */
    public CodeBuilder raw_const_wide(int dst_reg_pair, long value) {
        return f51l(CONST_WIDE, dst_reg_pair, value);
    }

    /**
     * @param dst_reg_pair u8
     * @param value        s64 with zeros in low 48 bits
     */
    public CodeBuilder raw_const_wide_high16(int dst_reg_pair, long value) {
        return f21lh(CONST_WIDE_HIGH16, dst_reg_pair, value);
    }

    /**
     * @param dst_reg_pair u8
     * @param value        s64
     */
    public CodeBuilder const_wide(int dst_reg_pair, long value) {
        if (swidth(value, 16)) {
            return raw_const_wide_16(dst_reg_pair, (int) value);
        }
        if (swidth(value, 32)) {
            return raw_const_wide_32(dst_reg_pair, (int) value);
        }
        if (hwidth64(value, 16)) {
            return raw_const_wide_high16(dst_reg_pair, value);
        }
        return raw_const_wide(dst_reg_pair, value);
    }

    /**
     * @param dst_reg u8
     * @param value   u16 ref
     */
    public CodeBuilder raw_const_string(int dst_reg, String value) {
        return f21c(CONST_STRING, dst_reg, value);
    }

    /**
     * @param dst_reg u8
     * @param value   u32 ref
     */
    public CodeBuilder raw_const_string_jumbo(int dst_reg, String value) {
        return f31c(CONST_STRING_JUMBO, dst_reg, value);
    }

    /**
     * @param dst_reg u8
     * @param value   u32 ref
     */
    public CodeBuilder const_string(int dst_reg, String value) {
        // Note: Instruction size will be corrected when writing
        return raw_const_string(dst_reg, value);
    }

    /**
     * @param dst_reg u8
     * @param value   u16 ref
     */
    public CodeBuilder raw_const_class(int dst_reg, TypeId value) {
        return f21c(CONST_CLASS, dst_reg, value);
    }

    /**
     * @param dst_reg u8
     * @param value   u16 ref
     */
    public CodeBuilder const_class(int dst_reg, TypeId value) {
        return switch (value.getShorty()) {
            case 'V' -> sget(dst_reg, VOID_TYPE);
            case 'Z' -> sget(dst_reg, BOOLEAN_TYPE);
            case 'B' -> sget(dst_reg, BYTE_TYPE);
            case 'S' -> sget(dst_reg, SHORT_TYPE);
            case 'C' -> sget(dst_reg, CHAR_TYPE);
            case 'I' -> sget(dst_reg, INT_TYPE);
            case 'F' -> sget(dst_reg, FLOAT_TYPE);
            case 'J' -> sget(dst_reg, LONG_TYPE);
            case 'D' -> sget(dst_reg, DOUBLE_TYPE);
            default -> raw_const_class(dst_reg, value);
        };
    }

    /**
     * @param ref_reg u8
     */
    public CodeBuilder monitor_enter(int ref_reg) {
        return f11x(MONITOR_ENTER, ref_reg);
    }

    /**
     * @param ref_reg u8
     */
    public CodeBuilder monitor_exit(int ref_reg) {
        return f11x(MONITOR_EXIT, ref_reg);
    }

    /**
     * @param ref_reg u8
     * @param value   u16 ref
     */
    public CodeBuilder check_cast(int ref_reg, TypeId value) {
        return f21c(CHECK_CAST, ref_reg, value);
    }

    /**
     * @param dst_reg u4
     * @param ref_reg u4
     * @param value   u16 ref
     */
    public CodeBuilder instance_of(int dst_reg, int ref_reg, TypeId value) {
        return f22c(INSTANCE_OF, dst_reg, ref_reg, value);
    }

    /**
     * @param dst_reg     u4
     * @param arr_ref_reg u4
     */
    public CodeBuilder array_length(int dst_reg, int arr_ref_reg) {
        return f12x(ARRAY_LENGTH, dst_reg, arr_ref_reg);
    }

    /**
     * @param dst_reg u8
     * @param value   u16 ref
     */
    public CodeBuilder new_instance(int dst_reg, TypeId value) {
        return f21c(NEW_INSTANCE, dst_reg, value);
    }

    /**
     * @param dst_reg  u4
     * @param size_reg u4
     * @param value    u16 ref
     */
    public CodeBuilder new_array(int dst_reg, int size_reg, TypeId value) {
        return f22c(NEW_ARRAY, dst_reg, size_reg, value);
    }

    /**
     * @param type u16 ref
     * @param args u4[0 .. 5]
     */
    public CodeBuilder filled_new_array(TypeId type, int... args) {
        return f35c(FILLED_NEW_ARRAY, type, args);
    }

    /**
     * @param type          u16 ref
     * @param arr_size      u8
     * @param first_arg_reg u16
     */
    public CodeBuilder filled_new_array_range(TypeId type, int arr_size, int first_arg_reg) {
        return f3rc(FILLED_NEW_ARRAY_RANGE, type, arr_size, first_arg_reg);
    }

    private CodeBuilder fill_array_data_internal(int arr_ref_reg, ArrayPayload data) {
        var current = current_label();
        var payload = new_label();

        append_position(payloads);

        odd_spacer();
        label(payload);
        add(data);

        append_position(current);

        f31t(FILL_ARRAY_DATA, arr_ref_reg, payload);

        return this;
    }

    /**
     * Unlike the non-raw overloads, {@code null} is not allowed here.
     *
     * @param arr_ref_reg   u8
     * @param element_width 1, 2, 4 or 8
     */
    public CodeBuilder fill_array_data_raw(int arr_ref_reg, int element_width, List<? extends Number> data) {
        Objects.requireNonNull(data);
        return fill_array_data_internal(arr_ref_reg, ArrayPayload.raw(element_width, data));
    }

    /**
     * {@code null} is treated as an empty collection.
     *
     * @param arr_ref_reg   u8
     * @param element_width 1, 2, 4 or 8
     */
    public CodeBuilder fill_array_data(int arr_ref_reg, int element_width, Iterable<? extends Number> data) {
        // element_width + data are validated first
        var payload = ArrayPayload.of(element_width, data);
        if (payload.getElementsCount() == 0) {
            // reached only after the validation has passed
            return check_nonnull(arr_ref_reg);
        }
        return fill_array_data_internal(arr_ref_reg, payload);
    }

    /**
     * {@code null} is treated as an empty collection.
     *
     * @param arr_ref_reg u8
     */
    public CodeBuilder fill_array_data(int arr_ref_reg, boolean[] data) {
        if (data == null || data.length == 0) {
            return check_nonnull(arr_ref_reg);
        }
        List<Byte> list = new ArrayList<>(data.length);
        for (var value : data) {
            list.add((byte) (value ? 1 : 0));
        }
        list = Collections.unmodifiableList(list);
        return fill_array_data_raw(arr_ref_reg, 1, list);
    }

    /**
     * {@code null} is treated as an empty collection.
     *
     * @param arr_ref_reg u8
     */
    public CodeBuilder fill_array_data(int arr_ref_reg, byte[] data) {
        if (data == null || data.length == 0) {
            return check_nonnull(arr_ref_reg);
        }
        List<Byte> list = new ArrayList<>(data.length);
        for (var value : data) {
            list.add(value);
        }
        list = Collections.unmodifiableList(list);
        return fill_array_data_raw(arr_ref_reg, 1, list);
    }

    /**
     * {@code null} is treated as an empty collection.
     *
     * @param arr_ref_reg u8
     */
    public CodeBuilder fill_array_data(int arr_ref_reg, short[] data) {
        if (data == null || data.length == 0) {
            return check_nonnull(arr_ref_reg);
        }
        List<Short> list = new ArrayList<>(data.length);
        for (var value : data) {
            list.add(value);
        }
        list = Collections.unmodifiableList(list);
        return fill_array_data_raw(arr_ref_reg, 2, list);
    }

    /**
     * {@code null} is treated as an empty collection.
     *
     * @param arr_ref_reg u8
     */
    public CodeBuilder fill_array_data(int arr_ref_reg, char[] data) {
        if (data == null || data.length == 0) {
            return check_nonnull(arr_ref_reg);
        }
        List<Short> list = new ArrayList<>(data.length);
        for (var value : data) {
            list.add((short) value);
        }
        list = Collections.unmodifiableList(list);
        return fill_array_data_raw(arr_ref_reg, 2, list);
    }

    /**
     * {@code null} is treated as an empty collection.
     *
     * @param arr_ref_reg u8
     */
    public CodeBuilder fill_array_data(int arr_ref_reg, int[] data) {
        if (data == null || data.length == 0) {
            return check_nonnull(arr_ref_reg);
        }
        List<Integer> list = new ArrayList<>(data.length);
        for (var value : data) {
            list.add(value);
        }
        list = Collections.unmodifiableList(list);
        return fill_array_data_raw(arr_ref_reg, 4, list);
    }

    /**
     * {@code null} is treated as an empty collection.
     *
     * @param arr_ref_reg u8
     */
    public CodeBuilder fill_array_data(int arr_ref_reg, float[] data) {
        if (data == null || data.length == 0) {
            return check_nonnull(arr_ref_reg);
        }
        List<Integer> list = new ArrayList<>(data.length);
        for (var value : data) {
            list.add(Float.floatToRawIntBits(value));
        }
        list = Collections.unmodifiableList(list);
        return fill_array_data_raw(arr_ref_reg, 4, list);
    }

    /**
     * {@code null} is treated as an empty collection.
     *
     * @param arr_ref_reg u8
     */
    public CodeBuilder fill_array_data(int arr_ref_reg, long[] data) {
        if (data == null || data.length == 0) {
            return check_nonnull(arr_ref_reg);
        }
        List<Long> list = new ArrayList<>(data.length);
        for (var value : data) {
            list.add(value);
        }
        list = Collections.unmodifiableList(list);
        return fill_array_data_raw(arr_ref_reg, 8, list);
    }

    /**
     * {@code null} is treated as an empty collection.
     *
     * @param arr_ref_reg u8
     */
    public CodeBuilder fill_array_data(int arr_ref_reg, double[] data) {
        if (data == null || data.length == 0) {
            return check_nonnull(arr_ref_reg);
        }
        List<Long> list = new ArrayList<>(data.length);
        for (var value : data) {
            list.add(Double.doubleToRawLongBits(value));
        }
        list = Collections.unmodifiableList(list);
        return fill_array_data_raw(arr_ref_reg, 8, list);
    }

    /**
     * @param ex_reg u8
     */
    public CodeBuilder throw_(int ex_reg) {
        return f11x(THROW, ex_reg);
    }

    private static boolean isNext(BuilderPosition from,
                                  BuilderPosition to) {
        BuilderPosition next;
        while (from.units() == 0 && (next = from.next()) != null) {
            if (next == to) {
                return true;
            }
            from = next;
        }
        return false;
    }

    /**
     * @param label s32 label
     */
    public CodeBuilder goto_(Object label) {
        add(0, new BuilderNode() {
            BuilderPosition current;
            BuilderPosition target;

            public void attach(BuilderPosition current) {
                this.current = current;
                this.target = position(label);
            }

            private int diff() {
                return target.position() - current.position();
            }

            @Override
            public int units() {
                int diff = diff();
                if (diff == 0 && isNext(current, target)) {
                    return 0;
                }
                if (diff == 0 || !swidth(diff, 16)) {
                    return GOTO_32.getUnitCount();
                }
                if (!swidth(diff, 8)) {
                    return GOTO_16.getUnitCount();
                }
                return GOTO.getUnitCount();
            }

            @Override
            public int count() {
                int diff = diff();
                if (diff == 0 && isNext(current, target)) {
                    return 0;
                }
                return 1;
            }

            @Override
            public int generate(Instruction[] out, int index) {
                int diff = diff();
                if (diff == 0 && isNext(current, target)) {
                    return index;
                }
                if (diff == 0 || !swidth(diff, 16)) {
                    out[index] = InstructionN0t.of(GOTO_32, diff);
                } else if (!swidth(diff, 8)) {
                    out[index] = InstructionN0t.of(GOTO_16, diff);
                } else {
                    out[index] = InstructionN0t.of(GOTO, diff);
                }
                return index + 1;
            }
        });
        return this;
    }

    /**
     * @param label s8 label
     */
    public CodeBuilder raw_goto(Object label) {
        return f10t(GOTO, label);
    }

    /**
     * @param label s16 label
     */
    public CodeBuilder raw_goto_16(Object label) {
        return f20t(GOTO_16, label);
    }

    /**
     * @param label s32 label
     */
    public CodeBuilder raw_goto_32(Object label) {
        return f30t(GOTO_32, label);
    }

    private CodeBuilder switch_internal(int reg_to_test, IntMap<?> table) {
        if (table.isEmpty()) {
            return nop();
        }
        if (table.size() == 1 && table.firstKey() == 0) {
            return if_testz(Test.EQ, reg_to_test, table.firstValue());
        }
        // TODO: what if all targets are the next instruction?
        //  Can nothing be generated?
        boolean packed = table.lastKey() - table.firstKey() == table.size() - 1;

        var op1 = packed ? PACKED_SWITCH : SPARSE_SWITCH;
        var op2 = packed ? PACKED_SWITCH_PAYLOAD : SPARSE_SWITCH_PAYLOAD;
        return addSwitch(reg_to_test, table, op1, op2);
    }

    private CodeBuilder addSwitch(int reg, IntMap<?> table, Opcode op, Opcode payloadOp) {
        // A user label stays before prepended code; the payload base follows the switch.
        var anchor = new_label();
        label(anchor);
        var payload = new_label();

        append_position(payloads);

        odd_spacer();
        label(payload);
        switch_payload_internal(payloadOp, anchor, table);

        append_position(anchor);
        add(op.getUnitCount(), position -> InstructionN1t.of(
                op, reg, branchOffset(position, payload)), anchor);

        return this;
    }

    /**
     * @param reg_to_test u8
     */
    public CodeBuilder switch_(int reg_to_test, IntMap<?> table) {
        check_reg(reg_to_test);
        if (table.isEmpty()) {
            return nop();
        }
        table = table.duplicate();
        int size = table.size();
        for (int i = 0; i < size; i++) {
            Objects.requireNonNull(table.valueAt(i));
        }
        return switch_internal(reg_to_test, table);
    }

    /**
     * @param reg_to_test u8
     */
    public CodeBuilder switch_(int reg_to_test, Map<Integer, ?> table) {
        check_reg(reg_to_test);
        if (table.isEmpty()) {
            return nop();
        }
        var map = new IntMap<>(table.size());
        table.forEach((key, value) -> map.put(key, Objects.requireNonNull(value)));
        return switch_internal(reg_to_test, map);
    }

    public enum Cmp {
        CMPL_FLOAT(Opcode.CMPL_FLOAT, TypeId.F),
        CMPG_FLOAT(Opcode.CMPG_FLOAT, TypeId.F),
        CMPL_DOUBLE(Opcode.CMPL_DOUBLE, TypeId.D),
        CMPG_DOUBLE(Opcode.CMPG_DOUBLE, TypeId.D),
        CMP_LONG(Opcode.CMP_LONG, TypeId.J);

        private final Opcode opcode;
        private final TypeId src;

        Cmp(Opcode opcode, TypeId src) {
            this.opcode = opcode;
            this.src = src;
        }

        public static Cmp of(Opcode op) {
            return switch (op) {
                case CMPL_FLOAT -> CMPL_FLOAT;
                case CMPG_FLOAT -> CMPG_FLOAT;
                case CMPL_DOUBLE -> CMPL_DOUBLE;
                case CMPG_DOUBLE -> CMPG_DOUBLE;
                case CMP_LONG -> CMP_LONG;
                default -> throw new IllegalArgumentException("Unexpected opcode: " + op);
            };
        }

        public Opcode opcode() {
            return opcode;
        }

        public TypeId getSrcId() {
            return src;
        }

        public boolean isWide() {
            return src.isWidePrimitive();
        }
    }

    /**
     * @param dst_reg                u8
     * @param first_src_reg_or_pair  u8
     * @param second_src_reg_or_pair u8
     */
    public CodeBuilder cmp_kind(Cmp kind, int dst_reg, int first_src_reg_or_pair,
                                int second_src_reg_or_pair) {
        return f23x(kind.opcode, dst_reg, first_src_reg_or_pair, second_src_reg_or_pair);
    }

    public enum Test {
        EQ(IF_EQ, IF_EQZ), // ==
        NE(IF_NE, IF_NEZ), // !=
        LT(IF_LT, IF_LTZ), // <
        GE(IF_GE, IF_GEZ), // >=
        GT(IF_GT, IF_GTZ), // >
        LE(IF_LE, IF_LEZ); // <=

        private final Opcode test, testz;

        Test(Opcode test, Opcode testz) {
            this.test = test;
            this.testz = testz;
        }

        public Test inverse() {
            return switch (this) {
                case EQ -> NE; // == -> !=
                case NE -> EQ; // != -> ==
                case LT -> GE; // < -> >=
                case GE -> LT; // >= -> <
                case GT -> LE; // > -> <=
                case LE -> GT; // <= -> >
            };
        }

        public static Test of(Opcode op) {
            return switch (op) {
                case IF_EQ, IF_EQZ -> EQ;
                case IF_NE, IF_NEZ -> NE;
                case IF_LT, IF_LTZ -> LT;
                case IF_GE, IF_GEZ -> GE;
                case IF_GT, IF_GTZ -> GT;
                case IF_LE, IF_LEZ -> LE;
                default -> throw new IllegalArgumentException("Unexpected opcode: " + op);
            };
        }

        public Opcode test() {
            return test;
        }

        public Opcode testz() {
            return testz;
        }
    }

    /**
     * @param first_reg_to_test  u4
     * @param second_reg_to_test u4
     */
    public CodeBuilder if_test(Test test, int first_reg_to_test, int second_reg_to_test,
                               Consumer<CodeBuilder> true_branch, Consumer<CodeBuilder> false_branch) {
        var true_label = new_label();
        var end_label = new_label();
        if_test(test, first_reg_to_test, second_reg_to_test, true_label);
        false_branch.accept(this);
        goto_(end_label);
        label(true_label);
        true_branch.accept(this);
        label(end_label);
        return this;
    }

    /**
     * @param first_reg_to_test  u4
     * @param second_reg_to_test u4
     */
    public CodeBuilder if_test(Test test, int first_reg_to_test, int second_reg_to_test,
                               Consumer<CodeBuilder> true_branch) {
        var end_label = new_label();
        if_test(test.inverse(), first_reg_to_test, second_reg_to_test, end_label);
        true_branch.accept(this);
        label(end_label);
        return this;
    }

    /**
     * @param first_reg_to_test  u4
     * @param second_reg_to_test u4
     * @param label              s32 label
     */
    public CodeBuilder if_test(Test test, int first_reg_to_test,
                               int second_reg_to_test, Object label) {
        Objects.requireNonNull(test);
        check_reg_or_pair(first_reg_to_test, false);
        check_reg_or_pair(second_reg_to_test, false);
        if (first_reg_to_test == second_reg_to_test) {
            return switch (test) {
                case EQ, LE, GE -> goto_(label);
                case NE, LT, GT -> nop();
            };
        }
        add(0, new BuilderNode() {
            BuilderPosition current;
            BuilderPosition target;

            public void attach(BuilderPosition current) {
                this.current = current;
                this.target = position(label);
            }

            private int diff() {
                return target.position() - current.position();
            }

            @Override
            public int units() {
                int diff = diff();
                if (diff == 0 && isNext(current, target)) {
                    return 0;
                }
                int units = Format22t.getUnitCount();
                if (diff == 0) {
                    return units + GOTO.getUnitCount();
                }
                if (!swidth(diff, 16)) {
                    return units + GOTO_32.getUnitCount();
                }
                return units;
            }

            @Override
            public int count() {
                int diff = diff();
                if (diff == 0 && isNext(current, target)) {
                    return 0;
                }
                if (diff == 0) {
                    return 2;
                }
                if (!swidth(diff, 16)) {
                    return 2;
                }
                return 1;
            }

            @Override
            public int generate(Instruction[] out, int index) {
                int diff = diff();
                if (diff == 0 && isNext(current, target)) {
                    return index;
                }
                if (diff == 0) {
                    out[index++] = InstructionN2t.of(test.inverse().test(), first_reg_to_test,
                            second_reg_to_test, Format22t.getUnitCount() + GOTO.getUnitCount());
                    out[index++] = InstructionN0t.of(GOTO, -Format22t.getUnitCount());
                    return index;
                }
                if (!swidth(diff, 16)) {
                    out[index++] = InstructionN2t.of(test.inverse().test(), first_reg_to_test,
                            second_reg_to_test, Format22t.getUnitCount() + GOTO_32.getUnitCount());
                    out[index++] = InstructionN0t.of(GOTO_32, diff - Format22t.getUnitCount());
                    return index;
                }
                out[index] = InstructionN2t.of(test.test(),
                        first_reg_to_test, second_reg_to_test, diff);
                return index + 1;
            }
        });
        return this;
    }

    /**
     * @param first_reg_to_test  u4
     * @param second_reg_to_test u4
     * @param label              s16 label
     */
    public CodeBuilder raw_if_test(Test test, int first_reg_to_test,
                                   int second_reg_to_test, Object label) {
        return f22t(test.test(), first_reg_to_test,
                second_reg_to_test, label);
    }

    /**
     * @param reg_to_test u8
     */
    public CodeBuilder if_testz(Test test, int reg_to_test,
                                Consumer<CodeBuilder> true_branch,
                                Consumer<CodeBuilder> false_branch) {
        var true_label = new_label();
        var end_label = new_label();
        if_testz(test, reg_to_test, true_label);
        false_branch.accept(this);
        goto_(end_label);
        label(true_label);
        true_branch.accept(this);
        label(end_label);
        return this;
    }

    /**
     * @param reg_to_test u8
     */
    public CodeBuilder if_testz(Test test, int reg_to_test,
                                Consumer<CodeBuilder> true_branch) {
        var end_label = new_label();
        if_testz(test.inverse(), reg_to_test, end_label);
        true_branch.accept(this);
        label(end_label);
        return this;
    }

    /**
     * @param reg_to_test u8
     * @param label       s32 label
     */
    public CodeBuilder if_testz(Test test, int reg_to_test, Object label) {
        return if_testz(test, reg_to_test, label, GOTO_32);
    }

    private CodeBuilder if_testz(Test test, int reg_to_test, Object label, Opcode longGoto) {
        Objects.requireNonNull(test);
        check_reg_or_pair(reg_to_test, false);
        add(0, new BuilderNode() {
            BuilderPosition current;
            BuilderPosition target;

            public void attach(BuilderPosition current) {
                this.current = current;
                this.target = position(label);
            }

            private int diff() {
                return target.position() - current.position();
            }

            @Override
            public int units() {
                int diff = diff();
                if (diff == 0 && isNext(current, target)) {
                    return 0;
                }
                int units = Format21t.getUnitCount();
                if (diff == 0) {
                    return units + GOTO.getUnitCount();
                }
                if (!swidth(diff, 16)) {
                    return units + longGoto.getUnitCount();
                }
                return units;
            }

            @Override
            public int count() {
                int diff = diff();
                if (diff == 0 && isNext(current, target)) {
                    return 0;
                }
                if (diff == 0) {
                    return 2;
                }
                if (!swidth(diff, 16)) {
                    return 2;
                }
                return 1;
            }

            @Override
            public int generate(Instruction[] out, int index) {
                int diff = diff();
                if (diff == 0 && isNext(current, target)) {
                    return index;
                }
                if (diff == 0) {
                    out[index++] = InstructionN1t.of(test.inverse().testz(),
                            reg_to_test, Format21t.getUnitCount() + GOTO.getUnitCount());
                    out[index++] = InstructionN0t.of(GOTO, -Format21t.getUnitCount());
                    return index;
                }
                if (!swidth(diff, 16)) {
                    out[index++] = InstructionN1t.of(test.inverse().testz(),
                            reg_to_test, Format21t.getUnitCount() + longGoto.getUnitCount());
                    out[index++] = InstructionN0t.of(longGoto, diff - Format21t.getUnitCount());
                    return index;
                }
                out[index] = InstructionN1t.of(test.testz(), reg_to_test, diff);
                return index + 1;
            }
        });
        return this;
    }

    /**
     * @param reg_to_test u8
     * @param label       s16 label
     */
    public CodeBuilder raw_if_testz(Test test, int reg_to_test, Object label) {
        return f21t(test.testz(), reg_to_test, label);
    }

    public enum Op {
        GET(AGET, IGET, SGET),
        GET_WIDE(AGET_WIDE, IGET_WIDE, SGET_WIDE),
        GET_OBJECT(AGET_OBJECT, IGET_OBJECT, SGET_OBJECT),
        GET_BOOLEAN(AGET_BOOLEAN, IGET_BOOLEAN, SGET_BOOLEAN),
        GET_BYTE(AGET_BYTE, IGET_BYTE, SGET_BYTE),
        GET_CHAR(AGET_CHAR, IGET_CHAR, SGET_CHAR),
        GET_SHORT(AGET_SHORT, IGET_SHORT, SGET_SHORT),
        PUT(APUT, IPUT, SPUT),
        PUT_WIDE(APUT_WIDE, IPUT_WIDE, SPUT_WIDE),
        PUT_OBJECT(APUT_OBJECT, IPUT_OBJECT, SPUT_OBJECT),
        PUT_BOOLEAN(APUT_BOOLEAN, IPUT_BOOLEAN, SPUT_BOOLEAN),
        PUT_BYTE(APUT_BYTE, IPUT_BYTE, SPUT_BYTE),
        PUT_CHAR(APUT_CHAR, IPUT_CHAR, SPUT_CHAR),
        PUT_SHORT(APUT_SHORT, IPUT_SHORT, SPUT_SHORT);

        private final Opcode aop, iop, sop;

        Op(Opcode aop, Opcode iop, Opcode sop) {
            this.aop = aop;
            this.iop = iop;
            this.sop = sop;
        }

        public static Op of(Opcode op) {
            return switch (op) {
                case AGET, IGET, SGET -> GET;
                case AGET_WIDE, IGET_WIDE, SGET_WIDE -> GET_WIDE;
                case AGET_OBJECT, IGET_OBJECT, SGET_OBJECT -> GET_OBJECT;
                case AGET_BOOLEAN, IGET_BOOLEAN, SGET_BOOLEAN -> GET_BOOLEAN;
                case AGET_BYTE, IGET_BYTE, SGET_BYTE -> GET_BYTE;
                case AGET_CHAR, IGET_CHAR, SGET_CHAR -> GET_CHAR;
                case AGET_SHORT, IGET_SHORT, SGET_SHORT -> GET_SHORT;
                case APUT, IPUT, SPUT -> PUT;
                case APUT_WIDE, IPUT_WIDE, SPUT_WIDE -> PUT_WIDE;
                case APUT_OBJECT, IPUT_OBJECT, SPUT_OBJECT -> PUT_OBJECT;
                case APUT_BOOLEAN, IPUT_BOOLEAN, SPUT_BOOLEAN -> PUT_BOOLEAN;
                case APUT_BYTE, IPUT_BYTE, SPUT_BYTE -> PUT_BYTE;
                case APUT_CHAR, IPUT_CHAR, SPUT_CHAR -> PUT_CHAR;
                case APUT_SHORT, IPUT_SHORT, SPUT_SHORT -> PUT_SHORT;
                default -> throw new IllegalArgumentException("Unexpected opcode: " + op);
            };
        }

        public Opcode aop() {
            return aop;
        }

        public Opcode iop() {
            return iop;
        }

        public Opcode sop() {
            return sop;
        }

        public static Op op_get(char shorty) {
            return switch (shorty) {
                case 'Z' -> GET_BOOLEAN;
                case 'B' -> GET_BYTE;
                case 'S' -> GET_SHORT;
                case 'C' -> GET_CHAR;
                case 'I', 'F' -> GET;
                case 'J', 'D' -> GET_WIDE;
                case 'L' -> GET_OBJECT;
                default -> throw invalidShorty(shorty);
            };
        }

        public static Op op_put(char shorty) {
            return switch (shorty) {
                case 'Z' -> PUT_BOOLEAN;
                case 'B' -> PUT_BYTE;
                case 'S' -> PUT_SHORT;
                case 'C' -> PUT_CHAR;
                case 'I', 'F' -> PUT;
                case 'J', 'D' -> PUT_WIDE;
                case 'L' -> PUT_OBJECT;
                default -> throw invalidShorty(shorty);
            };
        }
    }

    /**
     * @param value_reg_or_pair u8
     * @param array_reg         u8
     * @param index_reg         u8
     */
    public CodeBuilder aop(Op op, int value_reg_or_pair, int array_reg, int index_reg) {
        return f23x(op.aop, value_reg_or_pair, array_reg, index_reg);
    }

    /**
     * @param value_reg_or_pair u4
     * @param object_reg        u4
     * @param instance_field    u16 ref
     */
    public CodeBuilder iop(Op op, int value_reg_or_pair, int object_reg, FieldId instance_field) {
        return f22c(op.iop, value_reg_or_pair, object_reg, instance_field);
    }

    /**
     * @param value_reg_or_pair u8
     * @param static_field      u16 ref
     */
    public CodeBuilder sop(Op op, int value_reg_or_pair, FieldId static_field) {
        return f21c(op.sop, value_reg_or_pair, static_field);
    }

    /**
     * @param shorty            any of Z B S C I F J D L
     * @param value_reg_or_pair u8
     * @param array_reg         u8
     * @param index_reg         u8
     */
    public CodeBuilder aget(char shorty, int value_reg_or_pair, int array_reg, int index_reg) {
        return aop(Op.op_get(shorty), value_reg_or_pair, array_reg, index_reg);
    }

    /**
     * @param shorty            any of Z B S C I F J D L
     * @param value_reg_or_pair u8
     * @param array_reg         u8
     * @param index_reg         u8
     */
    public CodeBuilder aput(char shorty, int value_reg_or_pair, int array_reg, int index_reg) {
        return aop(Op.op_put(shorty), value_reg_or_pair, array_reg, index_reg);
    }

    /**
     * @param value_reg_or_pair u4
     * @param object_reg        u4
     * @param instance_field    u16 ref
     */
    public CodeBuilder iget(int value_reg_or_pair, int object_reg, FieldId instance_field) {
        return iop(Op.op_get(instance_field.getType().getShorty()),
                value_reg_or_pair, object_reg, instance_field);
    }

    /**
     * @param value_reg_or_pair u4
     * @param object_reg        u4
     * @param instance_field    u16 ref
     */
    public CodeBuilder iput(int value_reg_or_pair, int object_reg, FieldId instance_field) {
        return iop(Op.op_put(instance_field.getType().getShorty()),
                value_reg_or_pair, object_reg, instance_field);
    }

    /**
     * @param value_reg_or_pair u8
     * @param static_field      u16 ref
     */
    public CodeBuilder sget(int value_reg_or_pair, FieldId static_field) {
        return sop(Op.op_get(static_field.getType().getShorty()),
                value_reg_or_pair, static_field);
    }

    /**
     * @param value_reg_or_pair u8
     * @param static_field      u16 ref
     */
    public CodeBuilder sput(int value_reg_or_pair, FieldId static_field) {
        return sop(Op.op_put(static_field.getType().getShorty()),
                value_reg_or_pair, static_field);
    }

    public enum InvokeKind {
        VIRTUAL(INVOKE_VIRTUAL, INVOKE_VIRTUAL_RANGE),
        SUPER(INVOKE_SUPER, INVOKE_SUPER_RANGE),
        DIRECT(INVOKE_DIRECT, INVOKE_DIRECT_RANGE),
        STATIC(INVOKE_STATIC, INVOKE_STATIC_RANGE),
        INTERFACE(INVOKE_INTERFACE, INVOKE_INTERFACE_RANGE);

        private final Opcode regular, range;

        InvokeKind(Opcode regular, Opcode range) {
            this.regular = regular;
            this.range = range;
        }

        public static InvokeKind of(Opcode op) {
            return switch (op) {
                case INVOKE_VIRTUAL, INVOKE_VIRTUAL_RANGE -> VIRTUAL;
                case INVOKE_SUPER, INVOKE_SUPER_RANGE -> SUPER;
                case INVOKE_DIRECT, INVOKE_DIRECT_RANGE -> DIRECT;
                case INVOKE_STATIC, INVOKE_STATIC_RANGE -> STATIC;
                case INVOKE_INTERFACE, INVOKE_INTERFACE_RANGE -> INTERFACE;
                default -> throw new IllegalArgumentException("Unexpected opcode: " + op);
            };
        }

        public Opcode regular() {
            return regular;
        }

        public Opcode range() {
            return range;
        }
    }

    /**
     * @param method u16 ref
     * @param args   u4[0 .. 5]
     */
    public CodeBuilder invoke(InvokeKind kind, MethodId method, int... args) {
        return f35c(kind.regular, method, args);
    }

    /**
     * @param method        u16 ref
     * @param arg_count     u8
     * @param first_arg_reg u16
     */
    @Deprecated
    public CodeBuilder invoke_range(InvokeKind kind, MethodId method,
                                    int arg_count, int first_arg_reg) {
        return f3rc(kind.range, method, arg_count, first_arg_reg);
    }

    /**
     * @param method        u16 ref
     * @param first_arg_reg u16
     */
    public CodeBuilder invoke_range(InvokeKind kind, MethodId method, int first_arg_reg) {
        int arg_count = method.countInputRegisters();
        arg_count += kind == InvokeKind.STATIC ? 0 : 1;
        return f3rc(kind.range, method, arg_count, first_arg_reg);
    }

    public enum UnOp {
        NEG_INT(Opcode.NEG_INT, TypeId.I, TypeId.I),
        NOT_INT(Opcode.NOT_INT, TypeId.I, TypeId.I),
        NEG_LONG(Opcode.NEG_LONG, TypeId.J, TypeId.J),
        NOT_LONG(Opcode.NOT_LONG, TypeId.J, TypeId.J),
        NEG_FLOAT(Opcode.NEG_FLOAT, TypeId.F, TypeId.F),
        NEG_DOUBLE(Opcode.NEG_DOUBLE, TypeId.D, TypeId.D),
        INT_TO_LONG(Opcode.INT_TO_LONG, TypeId.J, TypeId.I),
        INT_TO_FLOAT(Opcode.INT_TO_FLOAT, TypeId.F, TypeId.I),
        INT_TO_DOUBLE(Opcode.INT_TO_DOUBLE, TypeId.D, TypeId.I),
        LONG_TO_INT(Opcode.LONG_TO_INT, TypeId.I, TypeId.J),
        LONG_TO_FLOAT(Opcode.LONG_TO_FLOAT, TypeId.F, TypeId.J),
        LONG_TO_DOUBLE(Opcode.LONG_TO_DOUBLE, TypeId.D, TypeId.J),
        FLOAT_TO_INT(Opcode.FLOAT_TO_INT, TypeId.I, TypeId.F),
        FLOAT_TO_LONG(Opcode.FLOAT_TO_LONG, TypeId.J, TypeId.F),
        FLOAT_TO_DOUBLE(Opcode.FLOAT_TO_DOUBLE, TypeId.D, TypeId.F),
        DOUBLE_TO_INT(Opcode.DOUBLE_TO_INT, TypeId.I, TypeId.D),
        DOUBLE_TO_LONG(Opcode.DOUBLE_TO_LONG, TypeId.J, TypeId.D),
        DOUBLE_TO_FLOAT(Opcode.DOUBLE_TO_FLOAT, TypeId.F, TypeId.D),
        INT_TO_BYTE(Opcode.INT_TO_BYTE, TypeId.B, TypeId.I),
        INT_TO_CHAR(Opcode.INT_TO_CHAR, TypeId.C, TypeId.I),
        INT_TO_SHORT(Opcode.INT_TO_SHORT, TypeId.S, TypeId.I);

        private final Opcode opcode;
        private final TypeId dst, src;

        UnOp(Opcode opcode, TypeId dst, TypeId src) {
            this.opcode = opcode;
            this.dst = dst;
            this.src = src;
        }

        public static UnOp of(Opcode op) {
            return switch (op) {
                case NEG_INT -> NEG_INT;
                case NOT_INT -> NOT_INT;
                case NEG_LONG -> NEG_LONG;
                case NOT_LONG -> NOT_LONG;
                case NEG_FLOAT -> NEG_FLOAT;
                case NEG_DOUBLE -> NEG_DOUBLE;
                case INT_TO_LONG -> INT_TO_LONG;
                case INT_TO_FLOAT -> INT_TO_FLOAT;
                case INT_TO_DOUBLE -> INT_TO_DOUBLE;
                case LONG_TO_INT -> LONG_TO_INT;
                case LONG_TO_FLOAT -> LONG_TO_FLOAT;
                case LONG_TO_DOUBLE -> LONG_TO_DOUBLE;
                case FLOAT_TO_INT -> FLOAT_TO_INT;
                case FLOAT_TO_LONG -> FLOAT_TO_LONG;
                case FLOAT_TO_DOUBLE -> FLOAT_TO_DOUBLE;
                case DOUBLE_TO_INT -> DOUBLE_TO_INT;
                case DOUBLE_TO_LONG -> DOUBLE_TO_LONG;
                case DOUBLE_TO_FLOAT -> DOUBLE_TO_FLOAT;
                case INT_TO_BYTE -> INT_TO_BYTE;
                case INT_TO_CHAR -> INT_TO_CHAR;
                case INT_TO_SHORT -> INT_TO_SHORT;
                default -> throw new IllegalArgumentException("Unexpected opcode: " + op);
            };
        }

        public Opcode opcode() {
            return opcode;
        }

        public TypeId getDstId() {
            return dst;
        }

        public boolean isDstWide() {
            return dst.isWidePrimitive();
        }

        public TypeId getSrcId() {
            return src;
        }

        public boolean isSrcWide() {
            return src.isWidePrimitive();
        }
    }

    /**
     * @param dst_reg_or_pair u4
     * @param src_reg_or_pair u4
     */
    public CodeBuilder unop(UnOp op, int dst_reg_or_pair, int src_reg_or_pair) {
        return f12x(op.opcode(), dst_reg_or_pair, src_reg_or_pair);
    }

    /**
     * @param shorty          any of B S C I F J D
     * @param dst_reg_or_pair u4
     * @param src_reg_or_pair u4
     */
    public CodeBuilder neg(char shorty, int dst_reg_or_pair, int src_reg_or_pair) {
        return switch (shorty) {
            case 'B' -> unop(UnOp.NEG_INT, dst_reg_or_pair, src_reg_or_pair).
                    unop(UnOp.INT_TO_BYTE, dst_reg_or_pair, dst_reg_or_pair);
            case 'S' -> unop(UnOp.NEG_INT, dst_reg_or_pair, src_reg_or_pair).
                    unop(UnOp.INT_TO_SHORT, dst_reg_or_pair, dst_reg_or_pair);
            case 'C' -> unop(UnOp.NEG_INT, dst_reg_or_pair, src_reg_or_pair).
                    unop(UnOp.INT_TO_CHAR, dst_reg_or_pair, dst_reg_or_pair);
            case 'I' -> unop(UnOp.NEG_INT, dst_reg_or_pair, src_reg_or_pair);
            case 'F' -> unop(UnOp.NEG_FLOAT, dst_reg_or_pair, src_reg_or_pair);
            case 'J' -> unop(UnOp.NEG_LONG, dst_reg_or_pair, src_reg_or_pair);
            case 'D' -> unop(UnOp.NEG_DOUBLE, dst_reg_or_pair, src_reg_or_pair);
            default -> throw invalidShorty(shorty);
        };
    }

    /**
     * @param shorty          any of Z B S C I J
     * @param dst_reg_or_pair u4
     * @param src_reg_or_pair u4
     */
    public CodeBuilder not(char shorty, int dst_reg_or_pair, int src_reg_or_pair) {
        return switch (shorty) {
            case 'Z' -> binop_lit(BinOp.XOR_INT, dst_reg_or_pair, src_reg_or_pair, 0x1);
            case 'B' -> unop(UnOp.NOT_INT, dst_reg_or_pair, src_reg_or_pair).
                    unop(UnOp.INT_TO_BYTE, dst_reg_or_pair, dst_reg_or_pair);
            case 'S' -> unop(UnOp.NOT_INT, dst_reg_or_pair, src_reg_or_pair).
                    unop(UnOp.INT_TO_SHORT, dst_reg_or_pair, dst_reg_or_pair);
            case 'C' -> unop(UnOp.NOT_INT, dst_reg_or_pair, src_reg_or_pair).
                    unop(UnOp.INT_TO_CHAR, dst_reg_or_pair, dst_reg_or_pair);
            case 'I' -> unop(UnOp.NOT_INT, dst_reg_or_pair, src_reg_or_pair);
            case 'J' -> unop(UnOp.NOT_LONG, dst_reg_or_pair, src_reg_or_pair);
            default -> throw invalidShorty(shorty);
        };
    }

    /**
     * @param dst_shorty      any of Z B S C I F J D
     * @param dst_reg_or_pair u4
     * @param src_shorty      any of Z B S C I F J D
     * @param src_reg_or_pair u4
     */
    public CodeBuilder cast_numeric(char dst_shorty, int dst_reg_or_pair,
                                    char src_shorty, int src_reg_or_pair) {
        return switch (dst_shorty) {
            case 'Z' -> switch (src_shorty) {
                case 'Z' -> move_shorty(dst_shorty, dst_reg_or_pair, src_reg_or_pair);
                case 'B', 'S', 'C', 'I' ->
                        binop_lit(BinOp.AND_INT, dst_reg_or_pair, src_reg_or_pair, 0x1);
                case 'F', 'J', 'D' ->
                        cast_numeric('I', dst_reg_or_pair, src_shorty, src_reg_or_pair)
                                .binop_lit(BinOp.AND_INT, dst_reg_or_pair, dst_reg_or_pair, 0x1);
                default -> throw invalidShorty(src_shorty);
            };
            case 'B' -> switch (src_shorty) {
                case 'Z', 'B' -> move_shorty(dst_shorty, dst_reg_or_pair, src_reg_or_pair);
                case 'S', 'C', 'I' -> unop(UnOp.INT_TO_BYTE, dst_reg_or_pair, src_reg_or_pair);
                case 'F' -> unop(UnOp.FLOAT_TO_INT, dst_reg_or_pair, src_reg_or_pair)
                        .unop(UnOp.INT_TO_BYTE, dst_reg_or_pair, dst_reg_or_pair);
                case 'J' -> unop(UnOp.LONG_TO_INT, dst_reg_or_pair, src_reg_or_pair)
                        .unop(UnOp.INT_TO_BYTE, dst_reg_or_pair, dst_reg_or_pair);
                case 'D' -> unop(UnOp.DOUBLE_TO_INT, dst_reg_or_pair, src_reg_or_pair)
                        .unop(UnOp.INT_TO_BYTE, dst_reg_or_pair, dst_reg_or_pair);
                default -> throw invalidShorty(src_shorty);
            };
            case 'S' -> switch (src_shorty) {
                case 'Z', 'B', 'S' -> move_shorty(dst_shorty, dst_reg_or_pair, src_reg_or_pair);
                case 'C', 'I' -> unop(UnOp.INT_TO_SHORT, dst_reg_or_pair, src_reg_or_pair);
                case 'F' -> unop(UnOp.FLOAT_TO_INT, dst_reg_or_pair, src_reg_or_pair)
                        .unop(UnOp.INT_TO_SHORT, dst_reg_or_pair, dst_reg_or_pair);
                case 'J' -> unop(UnOp.LONG_TO_INT, dst_reg_or_pair, src_reg_or_pair)
                        .unop(UnOp.INT_TO_SHORT, dst_reg_or_pair, dst_reg_or_pair);
                case 'D' -> unop(UnOp.DOUBLE_TO_INT, dst_reg_or_pair, src_reg_or_pair)
                        .unop(UnOp.INT_TO_SHORT, dst_reg_or_pair, dst_reg_or_pair);
                default -> throw invalidShorty(src_shorty);
            };
            case 'C' -> switch (src_shorty) {
                case 'Z', 'C' -> move_shorty(dst_shorty, dst_reg_or_pair, src_reg_or_pair);
                case 'B', 'S', 'I' -> unop(UnOp.INT_TO_CHAR, dst_reg_or_pair, src_reg_or_pair);
                case 'F' -> unop(UnOp.FLOAT_TO_INT, dst_reg_or_pair, src_reg_or_pair)
                        .unop(UnOp.INT_TO_CHAR, dst_reg_or_pair, dst_reg_or_pair);
                case 'J' -> unop(UnOp.LONG_TO_INT, dst_reg_or_pair, src_reg_or_pair)
                        .unop(UnOp.INT_TO_CHAR, dst_reg_or_pair, dst_reg_or_pair);
                case 'D' -> unop(UnOp.DOUBLE_TO_INT, dst_reg_or_pair, src_reg_or_pair)
                        .unop(UnOp.INT_TO_CHAR, dst_reg_or_pair, dst_reg_or_pair);
                default -> throw invalidShorty(src_shorty);
            };
            case 'I' -> switch (src_shorty) {
                case 'Z', 'B', 'S', 'C', 'I' ->
                        move_shorty(dst_shorty, dst_reg_or_pair, src_reg_or_pair);
                case 'F' -> unop(UnOp.FLOAT_TO_INT, dst_reg_or_pair, src_reg_or_pair);
                case 'J' -> unop(UnOp.LONG_TO_INT, dst_reg_or_pair, src_reg_or_pair);
                case 'D' -> unop(UnOp.DOUBLE_TO_INT, dst_reg_or_pair, src_reg_or_pair);
                default -> throw invalidShorty(src_shorty);
            };
            case 'F' -> switch (src_shorty) {
                case 'Z', 'B', 'S', 'C', 'I' ->
                        unop(UnOp.INT_TO_FLOAT, dst_reg_or_pair, src_reg_or_pair);
                case 'F' -> move_shorty(dst_shorty, dst_reg_or_pair, src_reg_or_pair);
                case 'J' -> unop(UnOp.LONG_TO_FLOAT, dst_reg_or_pair, src_reg_or_pair);
                case 'D' -> unop(UnOp.DOUBLE_TO_FLOAT, dst_reg_or_pair, src_reg_or_pair);
                default -> throw invalidShorty(src_shorty);
            };
            case 'J' -> switch (src_shorty) {
                case 'Z', 'B', 'S', 'C', 'I' ->
                        unop(UnOp.INT_TO_LONG, dst_reg_or_pair, src_reg_or_pair);
                case 'F' -> unop(UnOp.FLOAT_TO_LONG, dst_reg_or_pair, src_reg_or_pair);
                case 'J' -> move_shorty(dst_shorty, dst_reg_or_pair, src_reg_or_pair);
                case 'D' -> unop(UnOp.DOUBLE_TO_LONG, dst_reg_or_pair, src_reg_or_pair);
                default -> throw invalidShorty(src_shorty);
            };
            case 'D' -> switch (src_shorty) {
                case 'Z', 'B', 'S', 'C', 'I' ->
                        unop(UnOp.INT_TO_DOUBLE, dst_reg_or_pair, src_reg_or_pair);
                case 'F' -> unop(UnOp.FLOAT_TO_DOUBLE, dst_reg_or_pair, src_reg_or_pair);
                case 'J' -> unop(UnOp.LONG_TO_DOUBLE, dst_reg_or_pair, src_reg_or_pair);
                case 'D' -> move_shorty(dst_shorty, dst_reg_or_pair, src_reg_or_pair);
                default -> throw invalidShorty(src_shorty);
            };
            default -> throw invalidShorty(dst_shorty);
        };
    }

    public enum BinOp {
        ADD_INT(Opcode.ADD_INT, ADD_INT_2ADDR, ADD_INT_LIT16, ADD_INT_LIT8, TypeId.I, TypeId.I, false),
        RSUB_INT(null, null, Opcode.RSUB_INT, RSUB_INT_LIT8, TypeId.I, TypeId.I, false),
        SUB_INT(Opcode.SUB_INT, SUB_INT_2ADDR, null, null, TypeId.I, TypeId.I, false),
        MUL_INT(Opcode.MUL_INT, MUL_INT_2ADDR, MUL_INT_LIT16, MUL_INT_LIT8, TypeId.I, TypeId.I, false),
        DIV_INT(Opcode.DIV_INT, DIV_INT_2ADDR, DIV_INT_LIT16, DIV_INT_LIT8, TypeId.I, TypeId.I, true),
        REM_INT(Opcode.REM_INT, REM_INT_2ADDR, REM_INT_LIT16, REM_INT_LIT8, TypeId.I, TypeId.I, true),
        AND_INT(Opcode.AND_INT, AND_INT_2ADDR, AND_INT_LIT16, AND_INT_LIT8, TypeId.I, TypeId.I, false),
        OR_INT(Opcode.OR_INT, OR_INT_2ADDR, OR_INT_LIT16, OR_INT_LIT8, TypeId.I, TypeId.I, false),
        XOR_INT(Opcode.XOR_INT, XOR_INT_2ADDR, XOR_INT_LIT16, XOR_INT_LIT8, TypeId.I, TypeId.I, false),
        SHL_INT(Opcode.SHL_INT, SHL_INT_2ADDR, null, SHL_INT_LIT8, TypeId.I, TypeId.I, false),
        SHR_INT(Opcode.SHR_INT, SHR_INT_2ADDR, null, SHR_INT_LIT8, TypeId.I, TypeId.I, false),
        USHR_INT(Opcode.USHR_INT, USHR_INT_2ADDR, null, USHR_INT_LIT8, TypeId.I, TypeId.I, false),

        ADD_LONG(Opcode.ADD_LONG, ADD_LONG_2ADDR, TypeId.J, TypeId.J, false),
        RSUB_LONG(null, null, TypeId.J, TypeId.J, false),
        SUB_LONG(Opcode.SUB_LONG, SUB_LONG_2ADDR, TypeId.J, TypeId.J, false),
        MUL_LONG(Opcode.MUL_LONG, MUL_LONG_2ADDR, TypeId.J, TypeId.J, false),
        DIV_LONG(Opcode.DIV_LONG, DIV_LONG_2ADDR, TypeId.J, TypeId.J, true),
        REM_LONG(Opcode.REM_LONG, REM_LONG_2ADDR, TypeId.J, TypeId.J, true),
        AND_LONG(Opcode.AND_LONG, AND_LONG_2ADDR, TypeId.J, TypeId.J, false),
        OR_LONG(Opcode.OR_LONG, OR_LONG_2ADDR, TypeId.J, TypeId.J, false),
        XOR_LONG(Opcode.XOR_LONG, XOR_LONG_2ADDR, TypeId.J, TypeId.J, false),
        SHL_LONG(Opcode.SHL_LONG, SHL_LONG_2ADDR, TypeId.J, TypeId.I, false),
        SHR_LONG(Opcode.SHR_LONG, SHR_LONG_2ADDR, TypeId.J, TypeId.I, false),
        USHR_LONG(Opcode.USHR_LONG, USHR_LONG_2ADDR, TypeId.J, TypeId.I, false),

        ADD_FLOAT(Opcode.ADD_FLOAT, ADD_FLOAT_2ADDR, TypeId.F, TypeId.F, false),
        RSUB_FLOAT(null, null, TypeId.F, TypeId.F, false),
        SUB_FLOAT(Opcode.SUB_FLOAT, SUB_FLOAT_2ADDR, TypeId.F, TypeId.F, false),
        MUL_FLOAT(Opcode.MUL_FLOAT, MUL_FLOAT_2ADDR, TypeId.F, TypeId.F, false),
        DIV_FLOAT(Opcode.DIV_FLOAT, DIV_FLOAT_2ADDR, TypeId.F, TypeId.F, false),
        REM_FLOAT(Opcode.REM_FLOAT, REM_FLOAT_2ADDR, TypeId.F, TypeId.F, false),

        ADD_DOUBLE(Opcode.ADD_DOUBLE, ADD_DOUBLE_2ADDR, TypeId.D, TypeId.D, false),
        RSUB_DOUBLE(null, null, TypeId.D, TypeId.D, false),
        SUB_DOUBLE(Opcode.SUB_DOUBLE, SUB_DOUBLE_2ADDR, TypeId.D, TypeId.D, false),
        MUL_DOUBLE(Opcode.MUL_DOUBLE, MUL_DOUBLE_2ADDR, TypeId.D, TypeId.D, false),
        DIV_DOUBLE(Opcode.DIV_DOUBLE, DIV_DOUBLE_2ADDR, TypeId.D, TypeId.D, false),
        REM_DOUBLE(Opcode.REM_DOUBLE, REM_DOUBLE_2ADDR, TypeId.D, TypeId.D, false);

        private final Opcode regular, _2addr, lit16, lit8;
        private final TypeId dst_src1, src2;
        private final boolean can_throw;

        BinOp(Opcode regular, Opcode _2addr, Opcode lit16, Opcode lit8,
              TypeId dst_src1, TypeId src2, boolean can_throw) {
            this.regular = regular;
            this._2addr = _2addr;
            this.lit16 = lit16;
            this.lit8 = lit8;
            this.dst_src1 = dst_src1;
            this.src2 = src2;
            this.can_throw = can_throw;
        }

        BinOp(Opcode regular, Opcode _2addr, TypeId dst_src1, TypeId src2, boolean can_throw) {
            this(regular, _2addr, null, null, dst_src1, src2, can_throw);
        }

        public static BinOp of(Opcode op) {
            return switch (op) {
                case ADD_INT, ADD_INT_2ADDR, ADD_INT_LIT16, ADD_INT_LIT8 -> ADD_INT;
                case RSUB_INT, RSUB_INT_LIT8 -> RSUB_INT;
                case SUB_INT, SUB_INT_2ADDR -> SUB_INT;
                case MUL_INT, MUL_INT_2ADDR, MUL_INT_LIT16, MUL_INT_LIT8 -> MUL_INT;
                case DIV_INT, DIV_INT_2ADDR, DIV_INT_LIT16, DIV_INT_LIT8 -> DIV_INT;
                case REM_INT, REM_INT_2ADDR, REM_INT_LIT16, REM_INT_LIT8 -> REM_INT;
                case AND_INT, AND_INT_2ADDR, AND_INT_LIT16, AND_INT_LIT8 -> AND_INT;
                case OR_INT, OR_INT_2ADDR, OR_INT_LIT16, OR_INT_LIT8 -> OR_INT;
                case XOR_INT, XOR_INT_2ADDR, XOR_INT_LIT16, XOR_INT_LIT8 -> XOR_INT;
                case SHL_INT, SHL_INT_2ADDR, SHL_INT_LIT8 -> SHL_INT;
                case SHR_INT, SHR_INT_2ADDR, SHR_INT_LIT8 -> SHR_INT;
                case USHR_INT, USHR_INT_2ADDR, USHR_INT_LIT8 -> USHR_INT;

                case ADD_LONG, ADD_LONG_2ADDR -> ADD_LONG;
                case SUB_LONG, SUB_LONG_2ADDR -> SUB_LONG;
                case MUL_LONG, MUL_LONG_2ADDR -> MUL_LONG;
                case DIV_LONG, DIV_LONG_2ADDR -> DIV_LONG;
                case REM_LONG, REM_LONG_2ADDR -> REM_LONG;
                case AND_LONG, AND_LONG_2ADDR -> AND_LONG;
                case OR_LONG, OR_LONG_2ADDR -> OR_LONG;
                case XOR_LONG, XOR_LONG_2ADDR -> XOR_LONG;
                case SHL_LONG, SHL_LONG_2ADDR -> SHL_LONG;
                case SHR_LONG, SHR_LONG_2ADDR -> SHR_LONG;
                case USHR_LONG, USHR_LONG_2ADDR -> USHR_LONG;

                case ADD_FLOAT, ADD_FLOAT_2ADDR -> ADD_FLOAT;
                case SUB_FLOAT, SUB_FLOAT_2ADDR -> SUB_FLOAT;
                case MUL_FLOAT, MUL_FLOAT_2ADDR -> MUL_FLOAT;
                case DIV_FLOAT, DIV_FLOAT_2ADDR -> DIV_FLOAT;
                case REM_FLOAT, REM_FLOAT_2ADDR -> REM_FLOAT;

                case ADD_DOUBLE, ADD_DOUBLE_2ADDR -> ADD_DOUBLE;
                case SUB_DOUBLE, SUB_DOUBLE_2ADDR -> SUB_DOUBLE;
                case MUL_DOUBLE, MUL_DOUBLE_2ADDR -> MUL_DOUBLE;
                case DIV_DOUBLE, DIV_DOUBLE_2ADDR -> DIV_DOUBLE;
                case REM_DOUBLE, REM_DOUBLE_2ADDR -> REM_DOUBLE;
                default -> throw new IllegalArgumentException("Unexpected opcode: " + op);
            };
        }

        public Opcode regular() {
            return regular;
        }

        public Opcode _2addr() {
            return _2addr;
        }

        public Opcode lit16() {
            return lit16;
        }

        public Opcode lit8() {
            return lit8;
        }

        public TypeId getDstAndSrc1Id() {
            return dst_src1;
        }

        public boolean isDstAndSrc1Wide() {
            return dst_src1.isWidePrimitive();
        }

        public TypeId getSrc2Id() {
            return src2;
        }

        public boolean isSrc2Wide() {
            return src2.isWidePrimitive();
        }

        public boolean canThrow() {
            return can_throw;
        }
    }

    /**
     * @param dst_reg_or_pair        u8
     * @param first_src_reg_or_pair  u8
     * @param second_src_reg_or_pair u8
     */
    public CodeBuilder raw_binop(BinOp op, int dst_reg_or_pair,
                                 int first_src_reg_or_pair, int second_src_reg_or_pair) {
        if (op.regular() == null) {
            throw new IllegalArgumentException("There is no regular version of " + op);
        }
        return f23x(op.regular(), dst_reg_or_pair,
                first_src_reg_or_pair, second_src_reg_or_pair);
    }

    /**
     * @param dst_and_first_src_reg_or_pair u4
     * @param second_src_reg_or_pair        u4
     */
    public CodeBuilder raw_binop_2addr(BinOp op, int dst_and_first_src_reg_or_pair,
                                       int second_src_reg_or_pair) {
        if (op._2addr() == null) {
            throw new IllegalArgumentException("There is no 2addr version of " + op);
        }
        return f12x(op._2addr(), dst_and_first_src_reg_or_pair,
                second_src_reg_or_pair);
    }

    /**
     * @param dst_reg_or_pair        u8
     * @param first_src_reg_or_pair  u8
     * @param second_src_reg_or_pair u8
     */
    public CodeBuilder binop(BinOp op, int dst_reg_or_pair,
                             int first_src_reg_or_pair, int second_src_reg_or_pair) {
        boolean swap_src = true;
        switch (op) {
            case RSUB_INT -> op = BinOp.SUB_INT;
            case RSUB_FLOAT -> op = BinOp.SUB_FLOAT;
            case RSUB_LONG -> op = BinOp.SUB_LONG;
            case RSUB_DOUBLE -> op = BinOp.SUB_DOUBLE;
            default -> swap_src = false;
        }
        if (swap_src) {
            int tmp = first_src_reg_or_pair;
            first_src_reg_or_pair = second_src_reg_or_pair;
            second_src_reg_or_pair = tmp;
        }

        if (first_src_reg_or_pair == second_src_reg_or_pair) {
            switch (op) {
                // x & x == x and x | x == x: the result is the source
                // value, so a different destination still needs the move
                case AND_INT, OR_INT -> {
                    return move(dst_reg_or_pair, first_src_reg_or_pair);
                }
                case AND_LONG, OR_LONG -> {
                    return move_wide(dst_reg_or_pair, first_src_reg_or_pair);
                }
                // x - x == 0 and x ^ x == 0 regardless of the destination
                case XOR_INT, SUB_INT -> {
                    check_reg(first_src_reg_or_pair);
                    return const_(dst_reg_or_pair, 0);
                }
                case XOR_LONG, SUB_LONG -> {
                    check_reg_pair(first_src_reg_or_pair);
                    return const_wide(dst_reg_or_pair, 0L);
                }
            }
        }

        if (dst_reg_or_pair == first_src_reg_or_pair
                && uwidth(first_src_reg_or_pair, 4)
                && uwidth(second_src_reg_or_pair, 4)) {
            return raw_binop_2addr(op, first_src_reg_or_pair, second_src_reg_or_pair);
        }
        return raw_binop(op, dst_reg_or_pair, first_src_reg_or_pair, second_src_reg_or_pair);
    }

    /**
     * @param dst_and_first_src_reg_or_pair u8
     * @param second_src_reg_or_pair        u8
     */
    public CodeBuilder binop_2addr(BinOp op, int dst_and_first_src_reg_or_pair,
                                   int second_src_reg_or_pair) {
        return binop(op, dst_and_first_src_reg_or_pair,
                dst_and_first_src_reg_or_pair, second_src_reg_or_pair);
    }

    /**
     * @param dst_reg u4
     * @param src_reg u4
     * @param value   s16
     */
    public CodeBuilder raw_binop_lit16(BinOp op, int dst_reg, int src_reg, int value) {
        if (op.lit16() == null) {
            throw new IllegalArgumentException("There is no lit16 version of " + op);
        }
        return f22s(op.lit16(), dst_reg, src_reg, value);
    }

    /**
     * @param dst_reg u8
     * @param src_reg u8
     * @param value   s8
     */
    public CodeBuilder raw_binop_lit8(BinOp op, int dst_reg, int src_reg, int value) {
        if (op.lit8() == null) {
            throw new IllegalArgumentException("There is no lit8 version of " + op);
        }
        return f22b(op.lit8(), dst_reg, src_reg, value);
    }

    /**
     * @param dst_reg_or_pair u8
     * @param src_reg_or_pair u8
     * @param value           s32
     * @throws IllegalArgumentException if loading the literal into the destination
     *                                  would overwrite any part of the source
     */
    public CodeBuilder binop_lit(BinOp op, int dst_reg_or_pair, int src_reg_or_pair, int value) {
        if (op.isSrc2Wide()) {
            return binop_lit_wide(op, dst_reg_or_pair, src_reg_or_pair, value);
        }
        if (op == BinOp.SUB_INT) {
            op = BinOp.ADD_INT;
            value = -value;
        }
        if (op == BinOp.SHL_INT || op == BinOp.SHR_INT || op == BinOp.USHR_INT) {
            value &= 0x1f;
        }
        if (op == BinOp.SHL_LONG || op == BinOp.SHR_LONG || op == BinOp.USHR_LONG) {
            value &= 0x3f;
        }
        switch (value) {
            case 0 -> {
                switch (op) {
                    case ADD_INT, /*SUB_INT,*/ OR_INT, XOR_INT,
                         SHL_INT, SHR_INT, USHR_INT -> {
                        return move(dst_reg_or_pair, src_reg_or_pair);
                    }
                    case SHL_LONG, SHR_LONG, USHR_LONG -> {
                        return move_wide(dst_reg_or_pair, src_reg_or_pair);
                    }
                    case MUL_INT, AND_INT -> {
                        check_reg(src_reg_or_pair);
                        return const_(dst_reg_or_pair, 0);
                    }
                    case RSUB_INT -> {
                        if (uwidth(dst_reg_or_pair, 4) && uwidth(src_reg_or_pair, 4)) {
                            return unop(UnOp.NEG_INT, dst_reg_or_pair, src_reg_or_pair);
                        }
                    }
                }
            }
            case -1 -> {
                switch (op) {
                    case AND_INT -> {
                        return move(dst_reg_or_pair, src_reg_or_pair);
                    }
                    case OR_INT -> {
                        check_reg(src_reg_or_pair);
                        return const_(dst_reg_or_pair, -1);
                    }
                    case XOR_INT -> {
                        if (uwidth(dst_reg_or_pair, 4) && uwidth(src_reg_or_pair, 4)) {
                            return unop(UnOp.NOT_INT, dst_reg_or_pair, src_reg_or_pair);
                        }
                    }
                    case MUL_INT -> {
                        if (uwidth(dst_reg_or_pair, 4) && uwidth(src_reg_or_pair, 4)) {
                            return unop(UnOp.NEG_INT, dst_reg_or_pair, src_reg_or_pair);
                        }
                    }
                }
            }
        }
        if (op.lit8() != null && swidth(value, 8)) {
            return raw_binop_lit8(op, dst_reg_or_pair, src_reg_or_pair, value);
        }
        // These operations should always be placed as binop_lit8
        assert !(op == BinOp.SHL_INT || op == BinOp.SHR_INT || op == BinOp.USHR_INT);
        if (op.lit16() != null
                && uwidth(dst_reg_or_pair, 4)
                && uwidth(src_reg_or_pair, 4)
                && swidth(value, 16)) {
            return raw_binop_lit16(op, dst_reg_or_pair, src_reg_or_pair, value);
        }
        if (dst_reg_or_pair == src_reg_or_pair
                || (op.isDstAndSrc1Wide() && dst_reg_or_pair == src_reg_or_pair + 1)) {
            throw new IllegalArgumentException("Literal would overwrite the source register");
        }
        return const_(dst_reg_or_pair, value)
                .binop(op, dst_reg_or_pair, src_reg_or_pair, dst_reg_or_pair);
    }

    /**
     * @param dst_reg_pair u8
     * @param src_reg_pair u8
     * @param value        s64
     * @throws IllegalArgumentException if loading the literal into the destination
     *                                  would overwrite any part of the source
     */
    public CodeBuilder binop_lit_wide(BinOp op, int dst_reg_pair, int src_reg_pair, long value) {
        if (!op.isDstAndSrc1Wide()) {
            throw new IllegalArgumentException(op + " is not wide operation");
        }
        if (!op.isSrc2Wide()) {
            // only shift operations
            return binop_lit(op, dst_reg_pair, src_reg_pair, (int) value);
        }
        if (value == 0L) {
            switch (op) {
                case ADD_LONG, SUB_LONG, OR_LONG, XOR_LONG -> {
                    return move_wide(dst_reg_pair, src_reg_pair);
                }
                case MUL_LONG, AND_LONG -> {
                    check_reg_pair(src_reg_pair);
                    return const_wide(dst_reg_pair, 0);
                }
                case RSUB_LONG -> {
                    if (uwidth(dst_reg_pair, 4) && uwidth(src_reg_pair, 4)) {
                        return unop(UnOp.NEG_LONG, dst_reg_pair, src_reg_pair);
                    }
                }
            }
        } else if (value == -1L) {
            switch (op) {
                case AND_LONG -> {
                    return move_wide(dst_reg_pair, src_reg_pair);
                }
                case OR_LONG -> {
                    check_reg_pair(src_reg_pair);
                    return const_wide(dst_reg_pair, -1L);
                }
                case XOR_LONG -> {
                    if (uwidth(dst_reg_pair, 4) && uwidth(src_reg_pair, 4)) {
                        return unop(UnOp.NOT_LONG, dst_reg_pair, src_reg_pair);
                    }
                }
                case MUL_LONG -> {
                    if (uwidth(dst_reg_pair, 4) && uwidth(src_reg_pair, 4)) {
                        return unop(UnOp.NEG_LONG, dst_reg_pair, src_reg_pair);
                    }
                }
            }
        }
        if (Math.abs((long) dst_reg_pair - src_reg_pair) < 2) {
            throw new IllegalArgumentException("Wide literal would overwrite the source pair");
        }
        return const_wide(dst_reg_pair, value)
                .binop(op, dst_reg_pair, src_reg_pair, dst_reg_pair);
    }

    /**
     * @param method u16 ref
     * @param proto  u16 ref
     * @param args   u4[0 .. 5]
     */
    public CodeBuilder invoke_polymorphic(MethodId method, ProtoId proto, int... args) {
        return f45cc(INVOKE_POLYMORPHIC, method, proto, args);
    }

    /**
     * @param method        u16 ref
     * @param proto         u16 ref
     * @param arg_count     u8
     * @param first_arg_reg u16
     */
    @Deprecated
    public CodeBuilder invoke_polymorphic_range(
            MethodId method, ProtoId proto, int arg_count, int first_arg_reg) {
        return f4rcc(INVOKE_POLYMORPHIC_RANGE, method, proto, arg_count, first_arg_reg);
    }

    /**
     * @param method        u16 ref
     * @param proto         u16 ref
     * @param first_arg_reg u16
     */
    public CodeBuilder invoke_polymorphic_range(
            MethodId method, ProtoId proto, int first_arg_reg) {
        int arg_count = proto.countInputRegisters() + 1;
        return f4rcc(INVOKE_POLYMORPHIC_RANGE, method, proto, arg_count, first_arg_reg);
    }

    /**
     * @param callsite u16 ref
     * @param args     u4[0 .. 5]
     */
    public CodeBuilder invoke_custom(CallSiteId callsite, int... args) {
        return f35c(INVOKE_CUSTOM, callsite, args);
    }

    /**
     * @param callsite      u16 ref
     * @param arg_count     u8
     * @param first_arg_reg u16
     */
    @Deprecated
    public CodeBuilder invoke_custom_range(CallSiteId callsite, int arg_count, int first_arg_reg) {
        return f3rc(INVOKE_CUSTOM_RANGE, callsite, arg_count, first_arg_reg);
    }

    /**
     * @param callsite      u16 ref
     * @param first_arg_reg u16
     */
    public CodeBuilder invoke_custom_range(CallSiteId callsite, int first_arg_reg) {
        int arg_count = callsite.getMethodProto().countInputRegisters();
        return f3rc(INVOKE_CUSTOM_RANGE, callsite, arg_count, first_arg_reg);
    }

    /**
     * @param value   u16 ref
     * @param dst_reg u8
     */
    public CodeBuilder const_method_handle(int dst_reg, MethodHandleId value) {
        return f21c(CONST_METHOD_HANDLE, dst_reg, value);
    }

    /**
     * @param value   u16 ref
     * @param dst_reg u8
     */
    public CodeBuilder const_method_type(int dst_reg, ProtoId value) {
        return f21c(CONST_METHOD_TYPE, dst_reg, value);
    }

    public final RawExtension RAW = new RawExtension();

    public final class RawExtension {
        private RawExtension() { /* singleton */ }

        public CodeBuilder f_raw(Opcode op, short instruction) {
            add(InstructionRaw0x.of(op, instruction));
            return CodeBuilder.this;
        }

        public CodeBuilder f_raw_ref(Opcode op, ReferenceType type, Object reference) {
            add(InstructionRaw0c.of(op, type, reference));
            return CodeBuilder.this;
        }

        public CodeBuilder f_raw_tt(Opcode op, Object dst, Object src) {
            add(op.format(), position -> InstructionRaw0tt.of(
                    op, branchOffset(position, dst, true),
                    branchOffset(position, src, true)));
            return CodeBuilder.this;
        }

        public CodeBuilder raw(short instruction) {
            return f_raw(Opcode.RAW, instruction);
        }

        public CodeBuilder raw_aligned(short instruction) {
            return f_raw(RAW_ALIGNED, instruction);
        }

        public CodeBuilder wrapper_raw(short instruction) {
            return f_raw(WRAPPER_RAW, instruction);
        }

        public CodeBuilder wrapper_raw_aligned(short instruction) {
            return f_raw(WRAPPER_RAW_ALIGNED, instruction);
        }

        /**
         * @param reference u16 ref
         */
        public CodeBuilder raw_ref(ReferenceType type, Object reference) {
            return f_raw_ref(RAW_REF, type, reference);
        }

        /**
         * @param reference u32 ref
         */
        public CodeBuilder raw_ref_jumbo(ReferenceType type, Object reference) {
            return f_raw_ref(RAW_REF_JUMBO, type, reference);
        }

        /**
         * @param reference u16 ref
         */
        public CodeBuilder wrapper_raw_ref(ReferenceType type, Object reference) {
            return f_raw_ref(WRAPPER_RAW_REF, type, reference);
        }

        /**
         * @param reference u32 ref
         */
        public CodeBuilder wrapper_raw_ref_jumbo(ReferenceType type, Object reference) {
            return f_raw_ref(WRAPPER_RAW_REF_JUMBO, type, reference);
        }

        public CodeBuilder raw_branch_16(Object dst, Object src) {
            return f_raw_tt(RAW_BRANCH_16, dst, src);
        }

        public CodeBuilder raw_branch_32(Object dst, Object src) {
            return f_raw_tt(RAW_BRANCH_32, dst, src);
        }

        public CodeBuilder wrapper_raw_branch_16(Object dst, Object src) {
            return f_raw_tt(WRAPPER_RAW_BRANCH_16, dst, src);
        }

        public CodeBuilder wrapper_raw_branch_32(Object dst, Object src) {
            return f_raw_tt(WRAPPER_RAW_BRANCH_32, dst, src);
        }
    }

    public final LegacyExtension LEGACY = new LegacyExtension();

    public final class LegacyExtension {
        private LegacyExtension() { /* singleton */ }

        private CodeBuilder switch_internal(int reg_to_test, IntMap<?> table) {
            if (table.isEmpty()) {
                return nop();
            }
            if (table.size() == 1 && table.firstKey() == 0) {
                return if_testz(Test.EQ, reg_to_test, table.firstValue(), M_GOTO_24);
            }

            boolean packed = table.lastKey() - table.firstKey() == table.size() - 1;

            var op1 = packed ? M_PACKED_SWITCH : M_SPARSE_SWITCH;
            var op2 = packed ? M_PACKED_SWITCH_PAYLOAD : M_SPARSE_SWITCH_PAYLOAD;
            var anchor = new_label();
            label(anchor);
            var payload = new_label();
            int dataUnits = Preconditions.getSwitchPayloadUnitCount(op2, table.size());

            // The dispatch site always occupies two units. If a signed short overflows,
            // move the switch next to its data and jump back for the default case.
            class LegacyPayload implements BuilderNode {
                private boolean relocated;
                private final Map<BuilderPosition, Integer> jumps = new LinkedHashMap<>();

                private int prefixUnits() {
                    return op1.getUnitCount() + (1 + jumps.size()) * M_GOTO_24.getUnitCount();
                }

                @Override
                public int units() {
                    int site = unit(anchor);
                    int data = unit(payload);
                    if (!swidth(data - site, 16)) relocated = true;
                    for (var entry : table) {
                        var target = position(entry.value());
                        if (!swidth(target.position() - site, 16)) relocated = true;
                    }
                    if (!relocated) return dataUnits;
                    for (var entry : table) {
                        var target = position(entry.value());
                        if (!swidth(target.position() - data, 16)) {
                            jumps.putIfAbsent(target, prefixUnits());
                        }
                    }
                    return prefixUnits() + dataUnits;
                }

                @Override
                public int count() {
                    return relocated ? 3 + jumps.size() : 1;
                }

                @Override
                public int generate(Instruction[] out, int index) {
                    int base = unit(anchor);
                    if (relocated) {
                        int next = base + op1.getUnitCount();
                        base = unit(payload);
                        out[index++] = InstructionN1t.of(op1, reg_to_test, prefixUnits());
                        out[index++] = InstructionN0t.of(M_GOTO_24, next - base - op1.getUnitCount());
                        for (var jump : jumps.entrySet()) {
                            out[index++] = InstructionN0t.of(M_GOTO_24,
                                    jump.getKey().position() - base - jump.getValue());
                        }
                    }
                    var elements = new ArrayIndexedSet<SwitchElement>(table.size());
                    for (var entry : table) {
                        var target = position(entry.value());
                        int offset = jumps.getOrDefault(target, target.position() - base);
                        elements.append(SwitchElement.of(entry.key(), offset));
                    }
                    out[index++] = SwitchPayload.raw(op2, elements);
                    return index;
                }
            }

            var data = new LegacyPayload();
            append_position(payloads).odd_spacer().label(payload);
            add(dataUnits, data);
            append_position(anchor);
            add(op1.getUnitCount(), site -> data.relocated
                    ? InstructionN0t.of(M_GOTO_24, branchOffset(site, payload))
                    : InstructionN1t.of(op1, reg_to_test, branchOffset(site, payload)), anchor);
            return CodeBuilder.this;
        }

        /**
         * @param reg_to_test u8
         */
        public CodeBuilder switch_(int reg_to_test, IntMap<?> table) {
            check_reg(reg_to_test);
            if (table.isEmpty()) {
                return nop();
            }
            table = table.duplicate();
            int size = table.size();
            for (int i = 0; i < size; i++) {
                Objects.requireNonNull(table.valueAt(i));
            }
            return switch_internal(reg_to_test, table);
        }

        /**
         * @param reg_to_test u8
         */
        public CodeBuilder switch_(int reg_to_test, Map<Integer, ?> table) {
            check_reg(reg_to_test);
            if (table.isEmpty()) {
                return nop();
            }
            var map = new IntMap<>(table.size());
            table.forEach((key, value) -> map.put(key, Objects.requireNonNull(value)));
            return switch_internal(reg_to_test, map);
        }
    }
}
