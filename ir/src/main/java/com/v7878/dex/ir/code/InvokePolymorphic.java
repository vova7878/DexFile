package com.v7878.dex.ir.code;

import com.v7878.dex.immutable.MethodId;
import com.v7878.dex.immutable.ProtoId;
import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.TypeKind;
import com.v7878.dex.ir.code.iface.VariableOperand;
import com.v7878.dex.ir.util.InvokeArguments;
import com.v7878.dex.ir.util.LiveAbstractList;

import java.util.List;
import java.util.Objects;

/**
 * A signature-polymorphic method call: the target names the polymorphic method and the
 * call proto is the actual call signature. The result type is the call proto's return
 * type.
 */
public final class InvokePolymorphic extends PlainThrowingInstruction implements VariableOperand {
    private final InvokeArguments arguments = new InvokeArguments();

    private final List<IRValue> operands = new LiveAbstractList<>() {
        @Override
        public IRValue get(int index) {
            Objects.checkIndex(index, size());
            if (receiver != null) {
                if (index == 0) return receiver;
                index--;
            }
            return arguments.get(index);
        }

        @Override
        public int size() {
            return (receiver == null ? 0 : 1) + arguments.size();
        }
    };

    private MethodId target;
    private ProtoId callProto;
    private IRValue receiver;

    public InvokePolymorphic(IRMethod owner) {
        super(owner);
    }

    /**
     * Constructs an instruction with every declarative slot unset.
     */
    public static InvokePolymorphic of(IRMethod owner) {
        return new InvokePolymorphic(owner);
    }

    /**
     * Constructs a complete instruction from its declarative slots.
     */
    public static InvokePolymorphic of(IRMethod owner, MethodId target, ProtoId callProto,
                                       IRValue receiver, IRValue... arguments) {
        var instruction = new InvokePolymorphic(owner);
        instruction.setTarget(Objects.requireNonNull(target));
        instruction.setCallProto(Objects.requireNonNull(callProto));
        instruction.setReceiver(Objects.requireNonNull(receiver));
        for (var argument : arguments) {
            instruction.addArgument(Objects.requireNonNull(argument));
        }
        return instruction;
    }

    /**
     * The called method, or {@code null} when the slot is unset.
     */
    public MethodId target() {
        return target;
    }

    /**
     * Fills or clears the target slot.
     */
    public void setTarget(MethodId target) {
        this.target = target;
    }

    /**
     * The call-site prototype, excluding the receiver, or {@code null} when unset.
     */
    public ProtoId callProto() {
        return callProto;
    }

    /**
     * Fills or clears the call-proto slot.
     */
    public void setCallProto(ProtoId callProto) {
        this.callProto = callProto;
    }

    /**
     * The receiver, or {@code null} when the slot is unset.
     */
    public IRValue receiver() {
        return receiver;
    }

    /**
     * Fills or clears the receiver slot.
     */
    public void setReceiver(IRValue receiver) {
        this.receiver = receiver;
    }

    /**
     * A live view of the arguments, excluding the receiver. When present, the
     * receiver precedes them in {@link #operands()}.
     */
    public List<IRValue> arguments() {
        return arguments.view();
    }

    /**
     * Appends one call argument.
     */
    public void addArgument(IRValue argument) {
        arguments.add(argument);
    }

    /**
     * Replaces the call argument at {@code index}.
     */
    public void setArgument(int index, IRValue argument) {
        arguments.set(index, argument);
    }

    /**
     * Removes the call argument at {@code index} and returns it.
     */
    public IRValue removeArgument(int index) {
        return arguments.remove(index);
    }

    public void dropArguments() {
        arguments.clear();
    }

    @Override
    public boolean canThrow() {
        return true;
    }

    @Override
    public TypeKind kind() {
        return callProto == null ? TypeKind.V : TypeKind.of(callProto.getReturnType());
    }

    @Override
    public List<IRValue> operands() {
        return operands;
    }
}
