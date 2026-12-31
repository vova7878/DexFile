package com.v7878.dex.ir.convert;

import com.v7878.collections.IntMap;
import com.v7878.dex.builder.CodeBuilder;
import com.v7878.dex.immutable.MethodImplementation;
import com.v7878.dex.immutable.TypeId;
import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.TypeKind;
import com.v7878.dex.ir.code.ArrayGet;
import com.v7878.dex.ir.code.ArrayLength;
import com.v7878.dex.ir.code.ArrayPut;
import com.v7878.dex.ir.code.BinaryOperator;
import com.v7878.dex.ir.code.BranchIf;
import com.v7878.dex.ir.code.CatchHandlerEntry;
import com.v7878.dex.ir.code.CheckCast;
import com.v7878.dex.ir.code.Cmp;
import com.v7878.dex.ir.code.Constant;
import com.v7878.dex.ir.code.Convert;
import com.v7878.dex.ir.code.DefineLocal;
import com.v7878.dex.ir.code.DoubleConstant;
import com.v7878.dex.ir.code.FillArrayData;
import com.v7878.dex.ir.code.FilledNewArray;
import com.v7878.dex.ir.code.FloatConstant;
import com.v7878.dex.ir.code.IRInstruction;
import com.v7878.dex.ir.code.IRValue;
import com.v7878.dex.ir.code.InstanceGet;
import com.v7878.dex.ir.code.InstanceOf;
import com.v7878.dex.ir.code.InstancePut;
import com.v7878.dex.ir.code.IntConstant;
import com.v7878.dex.ir.code.Invoke;
import com.v7878.dex.ir.code.InvokeCustom;
import com.v7878.dex.ir.code.InvokePolymorphic;
import com.v7878.dex.ir.code.LocalPut;
import com.v7878.dex.ir.code.LongConstant;
import com.v7878.dex.ir.code.MethodEntry;
import com.v7878.dex.ir.code.MethodHandleConstant;
import com.v7878.dex.ir.code.MethodTypeConstant;
import com.v7878.dex.ir.code.Monitor;
import com.v7878.dex.ir.code.NewArray;
import com.v7878.dex.ir.code.NewInstance;
import com.v7878.dex.ir.code.Nop;
import com.v7878.dex.ir.code.NullConstant;
import com.v7878.dex.ir.code.PhiCollector;
import com.v7878.dex.ir.code.ReturnValue;
import com.v7878.dex.ir.code.ReturnVoid;
import com.v7878.dex.ir.code.SourcePosition;
import com.v7878.dex.ir.code.StaticGet;
import com.v7878.dex.ir.code.StaticPut;
import com.v7878.dex.ir.code.StringConstant;
import com.v7878.dex.ir.code.Switch;
import com.v7878.dex.ir.code.Throw;
import com.v7878.dex.ir.code.ThrowingIdentity;
import com.v7878.dex.ir.code.Transition;
import com.v7878.dex.ir.code.TypeConstant;
import com.v7878.dex.ir.code.UnaryOperator;
import com.v7878.dex.ir.code.enums.BinOp;
import com.v7878.dex.ir.code.enums.CmpOp;
import com.v7878.dex.ir.code.enums.Cnv;
import com.v7878.dex.ir.code.enums.Condition;
import com.v7878.dex.ir.code.enums.InvokeKind;
import com.v7878.dex.ir.code.enums.MonitorOp;
import com.v7878.dex.ir.code.enums.UnOp;
import com.v7878.dex.ir.code.enums.ValueKind;

import java.util.Arrays;
import java.util.BitSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

final class DexWriterPlan {
    private final DexPlan plan;
    private final DexRegisters regs;
    private final CodeBuilder builder;
    private final Map<Transition, Object> pads = new LinkedHashMap<>();
    private final Map<Transition, Object> catchPads = new LinkedHashMap<>();
    private final Map<IRInstruction, Object> catchBodies = new LinkedHashMap<>();
    private Set<DefineLocal> locals = Set.of();
    private final Map<Integer, DefineLocal> history = new LinkedHashMap<>();
    private final IRValue[] contents;
    private boolean headerPending;
    private String file;
    private Integer line;

    private DexWriterPlan(DexPlan plan) {
        this.plan = plan;
        regs = new DexRegisters(plan);
        contents = new IRValue[Math.min(regs.count, 256)];
        builder = CodeBuilder.newInstance(regs.count, regs.incoming);
        headerPending = !plan.release;
        file = plan.ir.sourceFile();
    }

    static MethodImplementation run(IRMethod ir, boolean release) {
        return new DexWriterPlan(new DexPlan(ir, release)).write();
    }

    private MethodImplementation write() {
        regs.literals.forEach((constant, reg) -> load(reg, constant));
        for (var pos : plan.order) {
            var node = pos.node;
            builder.label(node);
            // Only a unique, adjacent normal predecessor can carry cached
            // values. In particular a handler sees the state before the throw.
            if (node.predecessors().size() != 1 || node instanceof CatchHandlerEntry
                    || !fallsThrough(node.predecessors().iterator().next(), pos.index)) {
                Arrays.fill(contents, null);
            }
            if (node == plan.ir.exit()) {
                continue;
            }
            for (var edge : node.successors()) {
                if (edge.isCatch() && !plan.positions.get(edge.to()).phis.isEmpty()) {
                    debug(pos, node);
                    copies(edge);
                }
            }
            boolean emitted = !(node instanceof SourcePosition || node instanceof DefineLocal
                    || node instanceof Nop || node instanceof MethodEntry
                    || node instanceof PhiCollector && !(node instanceof CatchHandlerEntry)
                    || node instanceof CatchHandlerEntry h && pos.phis.isEmpty()
                    && !plan.exceptions.contains(h.exceptionValue())
                    || node instanceof LocalPut p && (plan.release || !(p.operand2() instanceof Constant)
                    && regs.reg(p.operand1()) == regs.reg(p.operand2())));
            if (emitted) {
                if (node instanceof LocalPut put && put.operand1() instanceof DefineLocal local
                        && local.nextTarget() == put && !locals.contains(local)) {
                    var before = new DexPlan.Position(pos.index, node);
                    before.file = pos.file;
                    before.line = pos.line;
                    before.locals.addAll(pos.locals);
                    before.locals.remove(local);
                    debug(before, node);
                } else {
                    debug(pos, node);
                }
                instruction(node);
            }
            if (node.canThrow()) {
                var end = new Object();
                builder.label(end);
                for (var edge : node.successors()) {
                    if (!edge.isCatch() || edge.to() == plan.ir.exit()) {
                        continue;
                    }
                    Object target = regs.separateEntry(edge)
                            ? catchPads.computeIfAbsent(edge, ignored -> new Object()) : edge.to();
                    if (edge.kind() instanceof Transition.Catch(TypeId type)) {
                        builder.try_catch(node, end, type, target);
                    } else {
                        builder.try_catch_all(node, end, target);
                    }
                }
            }
            for (var edge : node.successors()) {
                if (!edge.isNormal() || edge.to() == plan.ir.exit()
                        || node instanceof BranchIf b && edge != b.falseBranch()
                        || node instanceof Switch s && edge != s.defaultBranch()) {
                    continue;
                }
                if (regs.transfers.hasCopies(edge)
                        || plan.positions.get(edge.to()).index != pos.index + 1) {
                    var label = new Object();
                    builder.label(label);
                    debug(pos, label);
                } else if (!plan.release && (!emitted || node instanceof LocalPut)
                        && needsAnchor(pos, plan.positions.get(edge.to()))) {
                    // A range confined to collapsed instructions still needs
                    // a nonempty address interval after its initial write.
                    var label = new Object();
                    builder.label(label);
                    debug(pos, label);
                    builder.raw_nop();
                }
                copies(edge);
                if (plan.positions.get(edge.to()).index != pos.index + 1) {
                    builder.goto_(edge.to());
                }
            }
        }
        for (var entry : pads.entrySet()) {
            Arrays.fill(contents, null);
            builder.label(entry.getValue());
            debug(plan.positions.get(entry.getKey().from()), entry.getValue());
            copies(entry.getKey());
            builder.goto_(entry.getKey().to());
        }
        for (var entry : catchPads.entrySet()) {
            var edge = entry.getKey();
            var handler = (CatchHandlerEntry) edge.to();
            builder.label(entry.getValue());
            debug(plan.positions.get(handler), entry.getValue());
            enterHandler(handler, edge);
            builder.goto_(catchBodies.get(handler));
        }
        return builder.finish();
    }

    private boolean fallsThrough(Transition edge, int index) {
        var from = edge.from();
        return from == plan.order.get(index - 1).node && edge.isNormal()
                && (!(from instanceof BranchIf b) || edge == b.falseBranch())
                && (!(from instanceof Switch s) || edge == s.defaultBranch());
    }

    private boolean needsAnchor(DexPlan.Position pos, DexPlan.Position next) {
        for (var local : pos.locals) {
            if (!locals.contains(local) && !next.locals.contains(local)
                    && (pos.node.requirements().contains(local)
                    || pos.node instanceof LocalPut put && put.operand1() == local)) {
                return true;
            }
        }
        return false;
    }

    private Object target(Transition edge) {
        if (!regs.transfers.hasCopies(edge)) {
            return edge.to();
        }
        return pads.computeIfAbsent(edge, ignored -> new Object());
    }

    private void copies(Transition edge) {
        var phis = plan.positions.get(edge.to()).phis;
        if (phis.isEmpty()) {
            return;
        }
        if (edge.isCatch()) {
            for (var phi : phis) {
                int dst = regs.ingress(edge, phi);
                var source = phi.get(edge);
                if (!holds(dst, source)) load(dst, source);
            }
            return;
        }
        var transfers = regs.transfers.get(edge);
        if (transfers == null) {
            return;
        }
        for (var copy : transfers) {
            if (copy.destination() == null) {
                load(regs.staging + copy.offset(), copy.source());
            } else if (copy.offset() >= 0) {
                move(regs.reg(copy.destination()), regs.staging + copy.offset(), copy.source());
            } else {
                load(regs.reg(copy.destination()), copy.source());
            }
        }
    }

    private void debug(DexPlan.Position pos, Object label) {
        boolean atEntry = headerPending;
        if (atEntry) {
            headerPending = false;
            // The enclosing method supplies these rows even when no local
            // events survive at PC zero. An explicit start replaces its row.
            var opened = new BitSet();
            for (var local : pos.locals) {
                opened.set(regs.reg(local));
            }
            for (var parameter : plan.ir.parameters()) {
                if (plan.ir.parameterName(parameter.index()) != null
                        && !opened.get(regs.reg(parameter))) {
                    builder.end_local(label, regs.reg(parameter));
                }
            }
        }
        boolean fileChanged = !Objects.equals(file, pos.file);
        if (fileChanged) {
            builder.source(label, pos.file);
            file = pos.file;
        }
        if (pos.line != null && (fileChanged || !Objects.equals(line, pos.line))) {
            builder.line(label, pos.line);
            line = pos.line;
        }
        for (var local : locals) {
            if (!pos.locals.contains(local)) {
                builder.end_local(label, regs.reg(local));
            }
        }
        for (var local : pos.locals) {
            if (!locals.contains(local)) {
                int reg = regs.reg(local);
                var previous = history.put(reg, local);
                if (atEntry && local.signature() == null) {
                    var parameter = plan.parameters.get(local);
                    if (parameter != null && local.name() != null
                            && local.name().equals(plan.ir.parameterName(parameter.index()))
                            && (!parameter.isThis() || "this".equals(local.name()))) {
                        continue;
                    }
                }
                if (previous != null && Objects.equals(previous.name(), local.name())
                        && Objects.equals(previous.type(), local.type())
                        && Objects.equals(previous.signature(), local.signature())) {
                    builder.restart_local(label, reg);
                } else {
                    builder.local(label, reg, local.name(), local.type(), local.signature());
                }
            }
        }
        locals = pos.locals;
    }

    // Track only low words. A write to either half invalidates a wide pair.
    // Reference constants have observable resolution, even given equal keys.
    private void written(int reg, IRValue value) {
        if (reg >= contents.length) return;
        if (reg > 0 && contents[reg - 1] != null && plan.width(contents[reg - 1]) == 2) {
            contents[reg - 1] = null;
        }
        contents[reg] = reg + plan.width(value) <= contents.length ? value : null;
        if (plan.width(value) == 2 && reg + 1 < contents.length) contents[reg + 1] = null;
    }

    private boolean holds(int reg, IRValue value) {
        return reg < contents.length && value.equals(contents[reg])
                && (!(value instanceof Constant) || value instanceof NullConstant || value.kind() != TypeKind.L)
                && plan.kind(value) != TypeKind.U;
    }

    private void move(int dst, int src, IRValue value) {
        if (dst != src) {
            written(dst, value);
            switch (plan.kind(value)) {
                case J, D -> builder.move_wide(dst, src);
                case U, L -> builder.move_object(dst, src);
                default -> builder.move(dst, src);
            }
        }
    }

    private void load(int dst, IRValue value) {
        if (!(value instanceof Constant constant)) {
            move(dst, regs.reg(value), value);
            return;
        }
        int reg = dst > 255 ? regs.scratchBase : dst;
        written(reg, value);
        switch (constant) {
            case IntConstant c -> builder.const_(reg, c.value());
            case LongConstant c -> builder.const_wide(reg, c.value());
            case FloatConstant c -> builder.const_(reg, Float.floatToRawIntBits(c.value()));
            case DoubleConstant c -> builder.const_wide(reg, Double.doubleToRawLongBits(c.value()));
            case NullConstant ignored -> builder.const_(reg, 0);
            case StringConstant c -> builder.const_string(reg, c.value());
            case TypeConstant c -> builder.const_class(reg, c.value());
            case MethodHandleConstant c -> builder.const_method_handle(reg, c.value());
            case MethodTypeConstant c -> builder.const_method_type(reg, c.value());
            default -> throw new IRConversionException("Unsupported constant");
        }
        move(dst, reg, value);
    }

    private int nextScratch;

    private int read(IRValue value, int max) {
        if (value instanceof Constant c) {
            var shared = regs.literals.get(c);
            if (shared != null) return shared;
        } else if (regs.reg(value) <= max) {
            return regs.reg(value);
        }
        int scratch = nextScratch;
        nextScratch += plan.width(value);
        if (!holds(scratch, value)) {
            for (int i = 0; i + plan.width(value) <= nextScratch && i <= max; i++) {
                if (holds(i, value)) return i;
            }
            load(scratch, value);
        }
        return scratch;
    }

    private void enterHandler(CatchHandlerEntry h, Transition edge) {
        if (plan.exceptions.contains(h.exceptionValue())) {
            int home = regs.reg(h.exceptionValue());
            int temp = home <= 255 ? home : regs.scratchBase;
            builder.move_exception(temp);
            written(temp, h.exceptionValue());
            move(home, temp, h.exceptionValue());
        }
        for (var phi : plan.positions.get(h).phis) {
            move(regs.reg(phi), regs.ingress(edge, phi), phi);
        }
    }

    private void instruction(IRInstruction node) {
        if (DexRegisters.call(node)) {
            call(node);
            return;
        }
        int dst = node.kind() == TypeKind.V ? 0 : regs.reg(node);
        nextScratch = plan.positions.get(node).scratchStart;
        int out = dst <= 255 ? dst : nextScratch;
        int low = dst <= 15 ? dst : nextScratch;
        switch (node) {
            case CatchHandlerEntry h -> {
                enterHandler(h, null);
                for (var edge : h.predecessors()) {
                    if (regs.separateEntry(edge)) {
                        var body = new Object();
                        catchBodies.put(h, body);
                        builder.label(body);
                        break;
                    }
                }
            }
            case LocalPut p -> load(regs.reg(p.operand1()), p.operand2());
            case ReturnVoid ignored -> builder.return_void();
            case ReturnValue r -> {
                int reg = read(r.value(), 255);
                switch (plan.kind(r.value())) {
                    case J, D -> builder.return_wide(reg);
                    case L, U -> builder.return_object(reg);
                    default -> builder.return_(reg);
                }
            }
            case Throw t -> builder.throw_(read(t.exception(), 255));
            case BranchIf b -> {
                var label = target(b.trueBranch());
                if (DexRegisters.zeroTest(b)) {
                    builder.if_testz(test(b.condition()), read(b.operand1(), 255), label);
                } else {
                    builder.if_test(test(b.condition()), read(b.operand1(), 15), read(b.operand2(), 15), label);
                }
            }
            case Switch s -> {
                var table = new IntMap<>(s.cases().size());
                for (int key : s.cases().keySet()) {
                    table.put(key, target(s.caseBranch(key)));
                }
                int key = read(s.key(), 255);
                if (table.size() == 1 && table.get(0) != null) {
                    builder.if_testz(CodeBuilder.Test.EQ, key, table.get(0));
                } else {
                    builder.switch_(key, table);
                }
            }
            case BinaryOperator b -> binary(b, out);
            case Cmp c -> builder.cmp_kind(cmpKind(c.op()), out,
                    read(c.operand1(), 255), read(c.operand2(), 255));
            case UnaryOperator u -> {
                int src = read(u.operand1(), 15);
                out = low;
                builder.unop(unop(u.op(), u.kind()), out, src);
            }
            case Convert c -> builder.unop(cnv(c.op()), out = low, read(c.operand1(), 15));
            case NewInstance n -> builder.new_instance(out, n.instanceType());
            case NewArray n -> builder.new_array(out = low, read(n.size(), 15), n.arrayType());
            case ArrayLength a -> builder.array_length(out = low, read(a.array(), 15));
            case ArrayGet a -> builder.aget(shortyOf(a.componentKind()), out,
                    read(a.operand1(), 255), read(a.operand2(), 255));
            case ArrayPut a -> builder.aput(shortyOf(a.componentKind()), read(a.value(), 255),
                    read(a.operand1(), 255), read(a.operand2(), 255));
            case CheckCast c -> {
                load(out, c.value());
                builder.check_cast(out, c.targetType());
            }
            case ThrowingIdentity i -> {
                if (i.value() instanceof NullConstant) {
                    throw new IRConversionException("The throwing identity holds no reference constant");
                }
                load(out, i.value());
            }
            case InstanceOf i ->
                    builder.instance_of(out = low, read(i.value(), 15), i.targetType());
            case InstanceGet g -> builder.iget(out = low, read(g.operand1(), 15), g.field());
            case InstancePut p ->
                    builder.iput(read(p.operand2(), 15), read(p.operand1(), 15), p.field());
            case StaticGet g -> builder.sget(out, g.field());
            case StaticPut p -> builder.sput(read(p.value(), 255), p.field());
            case Monitor m -> {
                int object = read(m.operand1(), 255);
                if (m.operation() == MonitorOp.ENTER) {
                    builder.monitor_enter(object);
                } else {
                    builder.monitor_exit(object);
                }
            }
            case FillArrayData fill -> emitFillArrayData(fill);
            default -> throw new IRConversionException("Unsupported IR instruction");
        }
        if (node.kind() != TypeKind.V) {
            written(out, node);
            move(dst, out, node);
        }
    }

    private void binary(BinaryOperator b, int out) {
        var op = binopKind(b.op(), b.kind());
        boolean commute = (b.kind() == TypeKind.I || b.kind() == TypeKind.J) && switch (b.op()) {
            case ADD, MUL, AND, OR, XOR -> true;
            default -> false;
        };
        var left = b.operand1();
        var right = b.operand2();
        if (b.kind() == TypeKind.I) {
            boolean reverse = left instanceof IntConstant && !(right instanceof Constant)
                    && (commute || b.op() == BinOp.SUB);
            if ((reverse ? left : right) instanceof IntConstant c) {
                var input = reverse ? right : left;
                int value = c.value();
                if (b.op() == BinOp.SUB) {
                    op = reverse ? CodeBuilder.BinOp.RSUB_INT : CodeBuilder.BinOp.ADD_INT;
                    if (!reverse) value = -value;
                } else if (b.op() == BinOp.SHL || b.op() == BinOp.SHR || b.op() == BinOp.USHR) {
                    value &= 31;
                }
                if (value == (byte) value) {
                    builder.raw_binop_lit8(op, out, read(input, 255), value);
                    return;
                }
                if (value == (short) value && out < 16 && !(input instanceof Constant) && regs.reg(input) < 16) {
                    builder.raw_binop_lit16(op, out, regs.reg(input), value);
                    return;
                }
                op = binopKind(b.op(), b.kind());
            }
        }
        int a = read(left, 255);
        int c = read(right, 255);
        if (commute && out == c) builder.binop(op, out, c, a);
        else builder.binop(op, out, a, c);
    }

    private void call(IRInstruction node) {
        int window = regs.callWindow(node, 0);
        boolean direct = window == 0;
        int words = 0;
        for (var arg : node.operands()) {
            words += plan.width(arg);
        }
        int[] arguments = new int[words];
        int next = 0;
        var pos = plan.positions.get(node);
        int scratch = words > 5 ? pos.rangeStart : pos.scratchStart;
        for (var arg : node.operands()) {
            int start;
            if (words <= 5 && arg instanceof Constant c && regs.literals.containsKey(c)) {
                start = regs.literals.get(c);
            } else if (direct || words <= 5 && !(arg instanceof Constant) && regs.reg(arg) + plan.width(arg) <= 16) {
                start = regs.reg(arg);
            } else {
                start = scratch;
                scratch += plan.width(arg);
                if (!holds(start, arg)) {
                    if (words <= 5) {
                        // Other scratch words may still be overwritten by later arguments.
                        for (int i = 0; i + plan.width(arg) <= Math.min(contents.length, 16); i++) {
                            if (i < pos.scratchStart + window && i + plan.width(arg) > scratch)
                                continue;
                            if (holds(i, arg)) {
                                start = i;
                                break;
                            }
                        }
                    }
                    if (!holds(start, arg)) load(start, arg);
                }
            }
            arguments[next++] = start;
            if (plan.width(arg) == 2) {
                arguments[next++] = start + 1;
            }
        }
        int first = words == 0 ? 0 : arguments[0];
        boolean range = words > 5;
        for (int argument : arguments) {
            range |= argument > 15;
        }
        switch (node) {
            case Invoke i -> {
                if (range) {
                    builder.invoke_range(invokeKind(i.invokeKind()), i.target(), first);
                } else {
                    builder.invoke(invokeKind(i.invokeKind()), i.target(), arguments);
                }
                if (i.target().isInstanceInitializer()) {
                    if (plan.positions.get(i).resultUsed) {
                        move(regs.reg(i), arguments[0], i);
                    }
                    return;
                }
            }
            case InvokeCustom i -> {
                if (range) {
                    builder.invoke_custom_range(i.callSite(), first);
                } else {
                    builder.invoke_custom(i.callSite(), arguments);
                }
            }
            case InvokePolymorphic i -> {
                if (range) {
                    builder.invoke_polymorphic_range(i.target(), i.callProto(), first);
                } else {
                    builder.invoke_polymorphic(i.target(), i.callProto(), arguments);
                }
            }
            case FilledNewArray a -> {
                if (range) {
                    builder.filled_new_array_range(a.arrayType(), words, first);
                } else {
                    builder.filled_new_array(a.arrayType(), arguments);
                }
            }
            default -> throw new AssertionError();
        }
        if (node.kind() != TypeKind.V && plan.positions.get(node).resultUsed) {
            int home = regs.reg(node);
            int out = home <= 255 ? home : regs.scratchBase;
            switch (node.kind()) {
                case J, D -> builder.move_result_wide(out);
                case L, U -> builder.move_result_object(out);
                default -> builder.move_result(out);
            }
            written(out, node);
            move(home, out, node);
        }
    }

    private CodeBuilder.BinOp binopKind(BinOp op, TypeKind kind) {
        // the four sorts of the binary operations: long, double,
        // float and int; the double and float forms differ, and a
        // double operation emitted as float reads half of the wide
        // pair
        boolean wide = kind == TypeKind.J;
        if (op == BinOp.ADD) {
            return switch (kind) {
                case J -> CodeBuilder.BinOp.ADD_LONG;
                case D -> CodeBuilder.BinOp.ADD_DOUBLE;
                case F -> CodeBuilder.BinOp.ADD_FLOAT;
                default -> CodeBuilder.BinOp.ADD_INT;
            };
        }
        if (op == BinOp.SUB) {
            return switch (kind) {
                case J -> CodeBuilder.BinOp.SUB_LONG;
                case D -> CodeBuilder.BinOp.SUB_DOUBLE;
                case F -> CodeBuilder.BinOp.SUB_FLOAT;
                default -> CodeBuilder.BinOp.SUB_INT;
            };
        }
        if (op == BinOp.MUL) {
            return switch (kind) {
                case J -> CodeBuilder.BinOp.MUL_LONG;
                case D -> CodeBuilder.BinOp.MUL_DOUBLE;
                case F -> CodeBuilder.BinOp.MUL_FLOAT;
                default -> CodeBuilder.BinOp.MUL_INT;
            };
        }
        if (op == BinOp.DIV) {
            return switch (kind) {
                case J -> CodeBuilder.BinOp.DIV_LONG;
                case D -> CodeBuilder.BinOp.DIV_DOUBLE;
                case F -> CodeBuilder.BinOp.DIV_FLOAT;
                default -> CodeBuilder.BinOp.DIV_INT;
            };
        }
        if (op == BinOp.REM) {
            return switch (kind) {
                case J -> CodeBuilder.BinOp.REM_LONG;
                case D -> CodeBuilder.BinOp.REM_DOUBLE;
                case F -> CodeBuilder.BinOp.REM_FLOAT;
                default -> CodeBuilder.BinOp.REM_INT;
            };
        }
        if (op == BinOp.AND) {
            return wide ? CodeBuilder.BinOp.AND_LONG
                    : CodeBuilder.BinOp.AND_INT;
        }
        if (op == BinOp.OR) {
            return wide ? CodeBuilder.BinOp.OR_LONG
                    : CodeBuilder.BinOp.OR_INT;
        }
        if (op == BinOp.XOR) {
            return wide ? CodeBuilder.BinOp.XOR_LONG
                    : CodeBuilder.BinOp.XOR_INT;
        }
        if (op == BinOp.SHL) {
            return wide ? CodeBuilder.BinOp.SHL_LONG
                    : CodeBuilder.BinOp.SHL_INT;
        }
        if (op == BinOp.SHR) {
            return wide ? CodeBuilder.BinOp.SHR_LONG
                    : CodeBuilder.BinOp.SHR_INT;
        }
        if (op == BinOp.USHR) {
            return wide ? CodeBuilder.BinOp.USHR_LONG
                    : CodeBuilder.BinOp.USHR_INT;
        }
        throw new IllegalStateException("Unexpected operation " + op);
    }

    private CodeBuilder.UnOp unop(UnOp op, TypeKind kind) {
        if (op == UnOp.NEG) {
            return switch (kind) {
                case J -> CodeBuilder.UnOp.NEG_LONG;
                case F -> CodeBuilder.UnOp.NEG_FLOAT;
                case D -> CodeBuilder.UnOp.NEG_DOUBLE;
                default -> CodeBuilder.UnOp.NEG_INT;
            };
        }
        return kind == TypeKind.J
                ? CodeBuilder.UnOp.NOT_LONG : CodeBuilder.UnOp.NOT_INT;
    }

    private CodeBuilder.UnOp cnv(Cnv cnv) {
        return switch (cnv) {
            case INT_TO_LONG -> CodeBuilder.UnOp.INT_TO_LONG;
            case INT_TO_FLOAT -> CodeBuilder.UnOp.INT_TO_FLOAT;
            case INT_TO_DOUBLE -> CodeBuilder.UnOp.INT_TO_DOUBLE;
            case LONG_TO_INT -> CodeBuilder.UnOp.LONG_TO_INT;
            case LONG_TO_FLOAT -> CodeBuilder.UnOp.LONG_TO_FLOAT;
            case LONG_TO_DOUBLE -> CodeBuilder.UnOp.LONG_TO_DOUBLE;
            case FLOAT_TO_INT -> CodeBuilder.UnOp.FLOAT_TO_INT;
            case FLOAT_TO_LONG -> CodeBuilder.UnOp.FLOAT_TO_LONG;
            case FLOAT_TO_DOUBLE -> CodeBuilder.UnOp.FLOAT_TO_DOUBLE;
            case DOUBLE_TO_INT -> CodeBuilder.UnOp.DOUBLE_TO_INT;
            case DOUBLE_TO_LONG -> CodeBuilder.UnOp.DOUBLE_TO_LONG;
            case DOUBLE_TO_FLOAT -> CodeBuilder.UnOp.DOUBLE_TO_FLOAT;
            case INT_TO_BYTE -> CodeBuilder.UnOp.INT_TO_BYTE;
            case INT_TO_CHAR -> CodeBuilder.UnOp.INT_TO_CHAR;
            case INT_TO_SHORT -> CodeBuilder.UnOp.INT_TO_SHORT;
            // the beyond-dex members were expanded before the lowering
            default -> throw new IllegalStateException(
                    "The conversion " + cnv + " was expanded by the "
                            + "beyond-dex pass");
        };
    }

    private CodeBuilder.Cmp cmpKind(CmpOp op) {
        return switch (op) {
            case FCMPL -> CodeBuilder.Cmp.CMPL_FLOAT;
            case FCMPG -> CodeBuilder.Cmp.CMPG_FLOAT;
            case DCMPL -> CodeBuilder.Cmp.CMPL_DOUBLE;
            case DCMPG -> CodeBuilder.Cmp.CMPG_DOUBLE;
            case JCMPS -> CodeBuilder.Cmp.CMP_LONG;
            default -> throw new IllegalStateException(
                    "The comparison " + op + " was expanded by the "
                            + "beyond-dex pass");
        };
    }

    private void emitFillArrayData(FillArrayData fill) {
        int array = read(fill.array(), 255);
        var values = fill.values();
        switch (fill.componentKind()) {
            case Z -> {
                var data = new boolean[values.size()];
                for (int i = 0; i < data.length; i++) {
                    data[i] = constantInt(values.get(i)) != 0;
                }
                builder.fill_array_data(array, data);
            }
            case B -> {
                var data = new byte[values.size()];
                for (int i = 0; i < data.length; i++) {
                    data[i] = (byte) constantInt(values.get(i));
                }
                builder.fill_array_data(array, data);
            }
            case S -> {
                var data = new short[values.size()];
                for (int i = 0; i < data.length; i++) {
                    data[i] = (short) constantInt(values.get(i));
                }
                builder.fill_array_data(array, data);
            }
            case C -> {
                var data = new char[values.size()];
                for (int i = 0; i < data.length; i++) {
                    data[i] = (char) constantInt(values.get(i));
                }
                builder.fill_array_data(array, data);
            }
            case I -> {
                var data = new int[values.size()];
                for (int i = 0; i < data.length; i++) {
                    data[i] = constantInt(values.get(i));
                }
                builder.fill_array_data(array, data);
            }
            case F -> {
                var data = new float[values.size()];
                for (int i = 0; i < data.length; i++) {
                    data[i] = FloatConstant.ofInt(
                            constantInt(values.get(i))).value();
                }
                builder.fill_array_data(array, data);
            }
            case J -> {
                var data = new long[values.size()];
                for (int i = 0; i < data.length; i++) {
                    data[i] = constantLong(values.get(i));
                }
                builder.fill_array_data(array, data);
            }
            case D -> {
                var data = new double[values.size()];
                for (int i = 0; i < data.length; i++) {
                    data[i] = Double.longBitsToDouble(
                            constantLong(values.get(i)));
                }
                builder.fill_array_data(array, data);
            }
        }
    }

    private int constantInt(IRValue value) {
        var constant = value;
        if (constant instanceof IntConstant intConstant) {
            return intConstant.value();
        }
        if (constant instanceof FloatConstant floatConstant) {
            return Float.floatToRawIntBits(floatConstant.value());
        }
        if (constant instanceof NullConstant) {
            return 0;
        }
        throw new IRConversionException(
                "The array element " + value + " is not a constant");
    }

    private long constantLong(IRValue value) {
        var constant = value;
        if (constant instanceof LongConstant longConstant) {
            return longConstant.value();
        }
        if (constant instanceof DoubleConstant doubleConstant) {
            return Double.doubleToRawLongBits(doubleConstant.value());
        }
        throw new IRConversionException(
                "The array element " + value + " is not a constant");
    }

    private CodeBuilder.InvokeKind invokeKind(InvokeKind kind) {
        return switch (kind) {
            case VIRTUAL -> CodeBuilder.InvokeKind.VIRTUAL;
            case SUPER -> CodeBuilder.InvokeKind.SUPER;
            case DIRECT -> CodeBuilder.InvokeKind.DIRECT;
            case STATIC -> CodeBuilder.InvokeKind.STATIC;
            case INTERFACE -> CodeBuilder.InvokeKind.INTERFACE;
        };
    }

    private CodeBuilder.Test test(Condition condition) {
        return switch (condition) {
            case EQ_OBJ, EQ_INT -> CodeBuilder.Test.EQ;
            case NE_OBJ, NE_INT -> CodeBuilder.Test.NE;
            case LT_INT -> CodeBuilder.Test.LT;
            case GE_INT -> CodeBuilder.Test.GE;
            case GT_INT -> CodeBuilder.Test.GT;
            case LE_INT -> CodeBuilder.Test.LE;
        };
    }

    private char shortyOf(ValueKind kind) {
        return switch (kind) {
            case Z -> 'Z';
            case B -> 'B';
            case S -> 'S';
            case C -> 'C';
            case I -> 'I';
            case F -> 'F';
            case J -> 'J';
            case D -> 'D';
            case L -> 'L';
        };
    }
}
