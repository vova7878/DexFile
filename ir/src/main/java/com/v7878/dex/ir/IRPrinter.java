package com.v7878.dex.ir;

import com.v7878.dex.immutable.FieldId;
import com.v7878.dex.immutable.MemberId;
import com.v7878.dex.immutable.MethodId;
import com.v7878.dex.immutable.TypeId;
import com.v7878.dex.immutable.value.EncodedAnnotation;
import com.v7878.dex.immutable.value.EncodedArray;
import com.v7878.dex.immutable.value.EncodedBoolean;
import com.v7878.dex.immutable.value.EncodedByte;
import com.v7878.dex.immutable.value.EncodedChar;
import com.v7878.dex.immutable.value.EncodedDouble;
import com.v7878.dex.immutable.value.EncodedEnum;
import com.v7878.dex.immutable.value.EncodedField;
import com.v7878.dex.immutable.value.EncodedFloat;
import com.v7878.dex.immutable.value.EncodedInt;
import com.v7878.dex.immutable.value.EncodedLong;
import com.v7878.dex.immutable.value.EncodedMethod;
import com.v7878.dex.immutable.value.EncodedMethodHandle;
import com.v7878.dex.immutable.value.EncodedMethodType;
import com.v7878.dex.immutable.value.EncodedNull;
import com.v7878.dex.immutable.value.EncodedShort;
import com.v7878.dex.immutable.value.EncodedString;
import com.v7878.dex.immutable.value.EncodedType;
import com.v7878.dex.immutable.value.EncodedValue;
import com.v7878.dex.ir.code.ArrayGet;
import com.v7878.dex.ir.code.ArrayLength;
import com.v7878.dex.ir.code.ArrayPut;
import com.v7878.dex.ir.code.BinaryOperator;
import com.v7878.dex.ir.code.BranchIf;
import com.v7878.dex.ir.code.BranchInstruction;
import com.v7878.dex.ir.code.CatchHandlerEntry;
import com.v7878.dex.ir.code.CheckCast;
import com.v7878.dex.ir.code.Cmp;
import com.v7878.dex.ir.code.Constant;
import com.v7878.dex.ir.code.Convert;
import com.v7878.dex.ir.code.DefineLocal;
import com.v7878.dex.ir.code.DoubleConstant;
import com.v7878.dex.ir.code.ExceptionValue;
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
import com.v7878.dex.ir.code.MethodExit;
import com.v7878.dex.ir.code.MethodHandleConstant;
import com.v7878.dex.ir.code.MethodTypeConstant;
import com.v7878.dex.ir.code.Monitor;
import com.v7878.dex.ir.code.NewArray;
import com.v7878.dex.ir.code.NewInstance;
import com.v7878.dex.ir.code.Nop;
import com.v7878.dex.ir.code.NullConstant;
import com.v7878.dex.ir.code.Parameter;
import com.v7878.dex.ir.code.PhiCollector;
import com.v7878.dex.ir.code.PhiNode;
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
import com.v7878.dex.ir.code.enums.CmpOp;
import com.v7878.dex.ir.code.enums.InvokeKind;
import com.v7878.dex.ir.code.iface.ArrayElementAccess;
import com.v7878.dex.ir.code.iface.FieldAccess;
import com.v7878.dex.ir.util.ReachablePhis;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * The textual form of an {@link IRMethod}: a debug printer over the instruction graph,
 * potentially parseable.
 * <p>
 * Instruction lines are numbered {@code %N}, from {@code %1}, at first mention: an
 * instruction is numbered when first named while a line is rendered - as an operand,
 * a phi-pair source, a debug value or a transition target. The numbers are
 * cross-reference labels, not positions: lines are emitted in traversal order, the
 * worklist following transition targets from the entry, so a line may precede the
 * line of an earlier-numbered instruction. The exit prints {@code %exit} and never
 * gets a line. An instruction mentioned while printing but not reached by the
 * traversal is printed after a {@code # unreachable} separator line, continuing the
 * numbering in first-mention order; an instruction with no references at all is not
 * part of the method and prints nowhere. Phi and exception nodes carry method-global
 * indices assigned the same way, from {@code 0}, and print
 * {@code $node[...]} / {@code $exception[...]}. A collector prints the phi values its
 * uses reach as its operands, in first-discovery order; a phi no use reaches is not
 * part of the method and prints nowhere.
 * <p>
 * Values print short in operands, phi pairs, survival requirements and debug
 * events, full in declarations ({@code $param[type, index]}). A non-empty
 * requirement list prints {@code require(...)} after the operand group. An unset
 * slot prints the empty-set mark; an empty group prints {@code []}, {@code ()} or
 * {@code {}}. Indentation is four spaces per level; separators are {@code ", "}
 * inside inline groups.
 */
public final class IRPrinter {
    private static final String UNSET = "∅";

    private final IRMethod method;
    private final StringBuilder out = new StringBuilder();
    private final Map<IRInstruction, Integer> numbers = new LinkedHashMap<>();
    private final Map<IRValue, Integer> nodeIndices = new LinkedHashMap<>();
    private final Map<PhiCollector, List<PhiNode>> phis;
    private final Set<IRInstruction> printed;
    private final Set<IRInstruction> queued;

    {
        printed = new LinkedHashSet<>();
        queued = new LinkedHashSet<>();
    }

    private final ArrayDeque<IRInstruction> worklist = new ArrayDeque<>();
    private boolean unreachablePhase;
    private int nextNumber = 1;
    private int nextNode = 0;

    private IRPrinter(IRMethod method) {
        this.method = Objects.requireNonNull(method);
        this.phis = ReachablePhis.of(method);
    }

    /**
     * Returns the textual form of {@code method}.
     */
    public static String print(IRMethod method) {
        return new IRPrinter(method).run();
    }

    /**
     * Appends the textual form of {@code method} to {@code out}.
     */
    public static void print(IRMethod method, StringBuilder out) {
        out.append(print(method));
    }

    private String run() {
        printHeader();
        while (!worklist.isEmpty()) {
            printLine(worklist.poll());
        }
        printUnreachable();
        out.append('}');
        return out.toString();
    }

    private void printHeader() {
        out.append(method.isConstructor() ? "@init" : "@");
        var entry = method.entry();
        enqueue(entry);
        out.append('[').append(typeId(method.callProto().getReturnType()))
                .append(", ").append(instruction(entry))
                .append("](");
        var parameters = method.parameters();
        for (int i = 0; i < parameters.size(); i++) {
            if (i > 0) out.append(", ");
            out.append(full(parameters.get(i)));
        }
        out.append(')');
        var source = method.sourceFile();
        if (source != null) {
            out.append(" <source-file[").append(quoted(source)).append("]>");
        }
        out.append(" {\n");
    }

    private void printUnreachable() {
        var pending = new ArrayList<IRInstruction>();
        for (var instruction : numbers.keySet()) {
            if (!printed.contains(instruction)) {
                pending.add(instruction);
            }
        }
        if (pending.isEmpty()) {
            return;
        }
        pending.sort(Comparator.comparingInt(numbers::get));
        out.append("# unreachable\n");
        unreachablePhase = true;
        for (var instruction : pending) {
            enqueue(instruction);
        }
        while (!worklist.isEmpty()) {
            printLine(worklist.poll());
        }
        unreachablePhase = false;
    }

    private void printLine(IRInstruction instruction) {
        printed.add(instruction);
        out.append("    %").append(number(instruction)).append(' ')
                .append(resultType(instruction)).append(" = ")
                .append(opName(instruction)).append(' ')
                .append(bracket(instruction))
                .append(' ');
        if (instruction instanceof PhiCollector collector) {
            printPhis(collector);
        } else {
            printOperands(instruction);
        }
        printRequirements(instruction);
        out.append(' ');
        printTransitions(instruction);
        out.append('\n');
    }

    private String resultType(IRInstruction instruction) {
        return type(instruction.kind());
    }

    private static String opName(IRInstruction instruction) {
        return switch (instruction) {
            case BinaryOperator ignored -> "binop";
            case UnaryOperator ignored -> "unop";
            case Cmp ignored -> "cmp";
            case Convert ignored -> "convert";
            case BranchIf ignored -> "if";
            case Switch ignored -> "switch";
            case Throw ignored -> "throw";
            case ReturnValue ignored -> "return-value";
            case ReturnVoid ignored -> "return-void";
            case Nop ignored -> "nop";
            case MethodEntry ignored -> "entry";
            case NewInstance ignored -> "new-instance";
            case NewArray ignored -> "new-array";
            case FilledNewArray ignored -> "filled-new-array";
            case ArrayLength ignored -> "array-length";
            case ArrayGet ignored -> "array-get";
            case ArrayPut ignored -> "array-put";
            case CheckCast ignored -> "check-cast";
            case InstanceOf ignored -> "instance-of";
            case Monitor ignored -> "monitor";
            case InstanceGet ignored -> "instance-get";
            case InstancePut ignored -> "instance-put";
            case StaticGet ignored -> "static-get";
            case StaticPut ignored -> "static-put";
            case FillArrayData ignored -> "fill-array-data";
            case Invoke ignored -> "invoke";
            case InvokePolymorphic ignored -> "invoke-polymorphic";
            case InvokeCustom ignored -> "invoke-custom";
            case CatchHandlerEntry ignored -> "catch-handler";
            case PhiCollector ignored -> "phi";
            case SourcePosition ignored -> "source";
            case ThrowingIdentity ignored -> "throwing";
            case DefineLocal ignored -> "define-local";
            case LocalPut ignored -> "local-put";
            // TODO: нужно добавить явную печать
            case MethodExit ignored -> throw new IllegalArgumentException(
                    "cannot print " + instruction.getClass().getSimpleName());
        };
    }

    private String bracket(IRInstruction instruction) {
        return switch (instruction) {
            case BinaryOperator i -> arg(i.op());
            case UnaryOperator i -> arg(i.op());
            case Cmp i -> arg(i.op());
            case Convert i -> arg(i.op());
            case BranchIf i -> arg(i.condition());
            case NewInstance alloc -> arg(alloc.instanceType());
            case NewArray alloc -> arg(alloc.arrayType());
            case FilledNewArray fill -> arg(fill.arrayType());
            case ArrayElementAccess access ->
                    args(access.componentKind() == null ? null : access.componentKind().name());
            case CheckCast cast -> arg(cast.targetType());
            case InstanceOf test -> arg(test.targetType());
            case FieldAccess access -> arg(access.field());
            case ArrayLength ignored -> "[]";
            case Monitor monitor -> arg(monitor.operation());
            case Invoke i -> args(i.invokeKind(), i.target());
            case InvokePolymorphic i -> args(
                    i.target() == null ? null : i.target().getDescriptor(),
                    i.callProto() == null ? null : i.callProto().getDescriptor());
            case InvokeCustom i -> {
                var site = i.callSite();
                if (site == null) yield args((String) null);
                var fields = new ArrayList<>(List.of(
                        site.getName(),
                        site.getMethodHandle().getHandleType().toString(),
                        member(site.getMethodHandle().getMember()),
                        site.getMethodName(),
                        site.getMethodProto().getDescriptor()));
                for (var extra : site.getExtraArguments()) fields.add(bootstrapArgument(extra));
                yield args(fields.toArray(String[]::new));
            }
            case Nop ignored -> "[]";
            case MethodEntry ignored -> "[]";
            case MethodExit ignored -> "[]";
            case ReturnVoid ignored -> "[]";
            case ReturnValue ignored -> "[]";
            case Switch ignored -> "[]";
            case Throw ignored -> "[]";
            case CatchHandlerEntry handler -> "[" + full(handler.exceptionValue()) + "]";
            case PhiCollector ignored -> "[]";
            case ThrowingIdentity ignored -> "[]";
            case SourcePosition s -> "[$line[" + (s.line() == null ? UNSET : s.line()) + "]"
                    + ", $file[" + quotedOrUnset(s.file()) + "]]";
            case DefineLocal local -> "[" + "$type["
                    + (local.type() == null ? UNSET : typeId(local.type())) + "]"
                    + ", " + quotedOrUnset(local.name())
                    + ", " + quotedOrUnset(local.signature()) + "]";
            case LocalPut ignored -> "[]";
        };
    }

    private static String arg(Enum<?> value) {
        var kebab = kebab(value);
        return "[" + (kebab == null ? UNSET : kebab) + "]";
    }

    private static String arg(CmpOp value) {
        return "[" + (value == null ? UNSET : switch (value) {
            case ICMPS -> "IS";
            case ICMPU -> "IU";
            case JCMPS -> "JS";
            case JCMPU -> "JU";
            case FCMPL -> "FL";
            case FCMPG -> "FG";
            case DCMPL -> "DL";
            case DCMPG -> "DG";
            case REF_NE -> "L";
        }) + "]";
    }

    private static String arg(TypeId type) {
        return "[" + (type == null ? UNSET : "$type[" + typeId(type) + "]") + "]";
    }

    private static String arg(FieldId field) {
        return "[" + (field == null ? UNSET : field.getDescriptor()) + "]";
    }

    private static String args(InvokeKind kind, MethodId method) {
        return args(
                kind == null ? UNSET : kebab(kind),
                method == null ? null : method.getDescriptor());
    }

    private static String args(String... values) {
        var out = new StringBuilder("[");
        for (int i = 0; i < values.length; i++) {
            if (i > 0) out.append(", ");
            out.append(values[i] == null ? UNSET : values[i]);
        }
        return out.append(']').toString();
    }

    private void printOperands(IRInstruction instruction) {
        var operands = instruction.operands();
        out.append('(');
        for (int i = 0; i < operands.size(); i++) {
            if (i > 0) out.append(", ");
            var operand = operands.get(i);
            out.append(operand == null ? UNSET : value(operand));
        }
        out.append(')');
    }

    private void printRequirements(IRInstruction instruction) {
        var requirements = instruction.requirements();
        if (requirements.isEmpty()) {
            return;
        }
        out.append(" require(");
        for (int i = 0; i < requirements.size(); i++) {
            if (i > 0) out.append(", ");
            out.append(value(requirements.get(i)));
        }
        out.append(')');
    }

    private void printTransitions(IRInstruction instruction) {
        switch (instruction) {
            case Switch sw -> printSwitchSuccessors(sw);
            case BranchInstruction branch -> out.append('{')
                    .append(slot(branch.trueTarget(), "[true]"))
                    .append(", ")
                    .append(slot(branch.falseTarget(), "[false]"))
                    .append('}');
            default -> {
                var successors = instruction.successors();
                out.append('{');
                for (int i = 0; i < successors.size(); i++) {
                    if (i > 0) out.append(", ");
                    var edge = successors.get(i);
                    enqueue(edge.to());
                    out.append(transition(edge));
                }
                out.append('}');
            }
        }
    }

    private void printSwitchSuccessors(Switch sw) {
        var entries = new ArrayList<String>();
        var defaultTarget = sw.defaultTarget();
        if (defaultTarget != null) {
            enqueue(defaultTarget);
        }
        entries.add(defaultTarget == null ? UNSET : instruction(defaultTarget) + "[default]");
        for (var entry : sw.cases().entrySet()) {
            enqueue(entry.getValue());
            entries.add(instruction(entry.getValue()) + "[$int[" + hex(entry.getKey()) + "]]");
        }
        out.append("{\n");
        for (int i = 0; i < entries.size(); i++) {
            out.append("        ").append(entries.get(i));
            if (i < entries.size() - 1) {
                out.append(',');
            }
            out.append('\n');
        }
        out.append("    }");
    }

    private String slot(IRInstruction target, String tag) {
        if (target == null) {
            return UNSET;
        }
        enqueue(target);
        return instruction(target) + tag;
    }

    private void printPhis(PhiCollector collector) {
        var nodes = phis.get(collector);
        if (nodes == null || nodes.isEmpty()) {
            out.append("()");
            return;
        }
        out.append("(\n");
        for (int i = 0; i < nodes.size(); i++) {
            var node = nodes.get(i);
            out.append("        ").append(full(node));
            printPairs(node);
            if (i < nodes.size() - 1) {
                out.append(',');
            }
            out.append('\n');
        }
        out.append("    )");
    }

    private void printPairs(PhiNode node) {
        var pairs = node.pairs();
        if (pairs.isEmpty()) {
            out.append(" ()");
            return;
        }
        out.append(" (\n");
        int index = 0;
        for (var pair : pairs.entrySet()) {
            var edge = pair.getKey();
            out.append("            ")
                    .append(instruction(edge.from()))
                    .append(tag(edge.kind()))
                    .append(" -> ")
                    .append(value(pair.getValue()));
            if (++index < pairs.size()) {
                out.append(',');
            }
            out.append('\n');
        }
        out.append("        )");
    }

    private String instruction(IRInstruction instruction) {
        if (instruction == method.exit()) {
            return "%exit";
        }
        if (unreachablePhase && !numbers.containsKey(instruction)) {
            enqueue(instruction);
        }
        return "%" + number(instruction);
    }

    private void enqueue(IRInstruction instruction) {
        if (instruction == method.exit()) {
            return;
        }
        if (queued.add(instruction)) {
            worklist.add(instruction);
        }
    }

    private int number(IRInstruction instruction) {
        Integer number = numbers.get(instruction);
        if (number == null) {
            number = nextNumber++;
            numbers.put(instruction, number);
        }
        return number;
    }

    private int node(IRValue node) {
        Integer index = nodeIndices.get(node);
        if (index == null) {
            index = nextNode++;
            nodeIndices.put(node, index);
        }
        return index;
    }

    private String value(IRValue v) {
        return switch (v) {
            case IRInstruction i -> instruction(i);
            case Parameter p -> "$param[" + p.index() + "]";
            case PhiNode n -> "$node[" + node(n) + "]";
            case ExceptionValue e -> "$exception[" + node(e) + "]";
            case Constant c -> constant(c);
        };
    }

    private String full(IRValue v) {
        return switch (v) {
            case Parameter p -> "$param[" + paramType(p) + ", " + p.index() + "]";
            case PhiNode n -> "$node[" + type(n.kind()) + ", " + node(n) + "]";
            case ExceptionValue e -> "$exception[" + type(e.kind()) + ", " + node(e) + "]";
            case IRInstruction i -> value(i);
            case Constant c -> constant(c);
        };
    }

    private String constant(Constant c) {
        return switch (c) {
            case IntConstant i -> "$int[" + hex(i.value()) + "]";
            case LongConstant l -> "$long[" + hex(l.value()) + "]";
            case FloatConstant f -> floatForm(f.value());
            case DoubleConstant d -> doubleForm(d.value());
            case NullConstant ignored -> "$null";
            case StringConstant s -> "$string[" + quoted(s.value()) + "]";
            case TypeConstant t -> "$type[" + typeId(t.value()) + "]";
            case MethodTypeConstant m -> "$method-type[" + m.value().getDescriptor() + "]";
            case MethodHandleConstant h -> {
                var handle = h.value();
                yield "$method-handle[" + handle.getHandleType()
                        + ", " + member(handle.getMember()) + "]";
            }
        };
    }

    private static String bootstrapArgument(EncodedValue root) {
        var text = new StringBuilder();
        var pending = new ArrayDeque<>();
        pending.push(root);
        while (!pending.isEmpty()) {
            var item = pending.pop();
            if (item instanceof String token) {
                text.append(token);
                continue;
            }
            var value = (EncodedValue) item;
            text.append('$').append(kebab(value.getValueType())).append('[');
            pending.push("]");
            switch (value) {
                case EncodedArray array -> {
                    var elements = array.getValue();
                    for (int i = elements.size() - 1; i >= 0; i--) {
                        pending.push(elements.get(i));
                        if (i > 0) pending.push(", ");
                    }
                }
                case EncodedAnnotation annotation -> {
                    text.append(annotation.getType().getDescriptor());
                    var elements = annotation.getElements();
                    for (int i = elements.size() - 1; i >= 0; i--) {
                        var element = elements.get(i);
                        pending.push(element.getValue());
                        pending.push(", " + quoted(element.getName()) + "=");
                    }
                }
                case EncodedString v -> text.append(quoted(v.getValue()));
                case EncodedType v -> text.append(v.getValue().getDescriptor());
                case EncodedMethodType v -> text.append(v.getValue().getDescriptor());
                case EncodedMethodHandle v -> text.append(v.getValue().getHandleType())
                        .append(", ").append(member(v.getValue().getMember()));
                case EncodedField v -> text.append(member(v.getValue()));
                case EncodedEnum v -> text.append(member(v.getValue()));
                case EncodedMethod v -> text.append(member(v.getValue()));
                case EncodedByte v -> text.append(hex(v.getValue()));
                case EncodedShort v -> text.append(hex(v.getValue()));
                case EncodedInt v -> text.append(hex(v.getValue()));
                case EncodedChar v -> text.append(hex(v.getValue()));
                case EncodedLong v -> text.append(hex(v.getValue()));
                case EncodedFloat v -> text.append(hex(Float.floatToRawIntBits(v.getValue())));
                case EncodedDouble v -> text.append(hex(Double.doubleToRawLongBits(v.getValue())));
                case EncodedBoolean v -> text.append(v.getValue());
                case EncodedNull ignored -> {
                }
            }
        }
        return text.toString();
    }

    private static String member(MemberId member) {
        return switch (member) {
            case MethodId method -> method.getDescriptor();
            case FieldId field -> field.getDescriptor();
        };
    }

    private String transition(Transition edge) {
        return instruction(edge.to()) + tag(edge.kind());
    }

    private String tag(Transition.Kind kind) {
        return switch (kind) {
            case Transition.Next.INSTANCE -> "";
            case Transition.Branch.TRUE -> "[true]";
            case Transition.Branch.FALSE -> "[false]";
            case Transition.SwitchDefault.INSTANCE -> "[default]";
            case Transition.SwitchCase(int key) -> "[$int[" + hex(key) + "]]";
            case Transition.Catch(TypeId exception) -> "[catch[" + typeId(exception) + "]]";
            case Transition.CatchAll.INSTANCE -> "[catch-all]";
        };
    }

    private static String kebab(Enum<?> value) {
        return value == null ? null
                : value.name().toLowerCase(Locale.ROOT).replace('_', '-');
    }

    private static String type(TypeKind type) {
        return type.toString();
    }

    private String paramType(Parameter p) {
        var type = method.callProto().getParameterTypes().get(p.index());
        return (p.kind() == TypeKind.U ? "@" : "") + typeId(type);
    }

    private static String typeId(TypeId type) {
        var base = type.baseType().getDescriptor();
        int depth = type.getArrayDepth();
        return depth == 0 ? base : base + '[' + depth + ']';
    }

    private static String hex(int value) {
        var text = Integer.toString(value, 16);
        return value < 0 ? "-0x" + text.substring(1) : "0x" + text;
    }

    private static String hex(long value) {
        var text = Long.toString(value, 16);
        return value < 0 ? "-0x" + text.substring(1) : "0x" + text;
    }

    private static String floatForm(float value) {
        var text = Float.toString(value);
        if (Float.floatToRawIntBits(Float.parseFloat(text))
                == Float.floatToRawIntBits(value)) {
            return "$float[" + text + "]";
        }
        return "$float-raw[0x"
                + Integer.toUnsignedString(Float.floatToRawIntBits(value), 16) + "]";
    }

    private static String doubleForm(double value) {
        var text = Double.toString(value);
        if (Double.doubleToRawLongBits(Double.parseDouble(text))
                == Double.doubleToRawLongBits(value)) {
            return "$double[" + text + "]";
        }
        return "$double-raw[0x"
                + Long.toUnsignedString(Double.doubleToRawLongBits(value), 16) + "]";
    }

    private static String quoted(String value) {
        var out = new StringBuilder(value.length() + 2);
        out.append('"');
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < ' ' || c > 0x7f) {
                        out.append("\\u");
                        for (int shift = 12; shift >= 0; shift -= 4) {
                            out.append(Character.forDigit((c >> shift) & 0xf, 16));
                        }
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        return out.append('"').toString();
    }

    private static String quotedOrUnset(String value) {
        return value == null ? UNSET : quoted(value);
    }
}
