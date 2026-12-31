package com.v7878.dex.ir.code;

import com.v7878.dex.immutable.MethodId;
import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.TypeKind;
import com.v7878.dex.ir.code.enums.InvokeKind;
import com.v7878.dex.ir.code.iface.VariableOperand;
import com.v7878.dex.ir.util.InvokeArguments;
import com.v7878.dex.ir.util.LiveAbstractList;

import java.util.List;
import java.util.Objects;

/**
 * A method call. A direct constructor call defines the initialized receiver as its
 * value - kind {@code L}, whatever class the constructor belongs to; every other call
 * produces the target's return kind, which is {@code V} when the proto returns none.
 */
public final class Invoke extends PlainThrowingInstruction implements VariableOperand {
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

    private InvokeKind kind;
    private MethodId target;
    private IRValue receiver;

    public Invoke(IRMethod owner) {
        super(owner);
    }

    /**
     * Constructs an instruction with every declarative slot unset.
     */
    public static Invoke of(IRMethod owner) {
        return new Invoke(owner);
    }

    /**
     * Constructs a complete instruction from its declarative slots; a {@code null}
     * receiver is an absent receiver.
     */
    public static Invoke of(IRMethod owner, InvokeKind kind, MethodId target,
                            IRValue receiver, IRValue... arguments) {
        var instruction = new Invoke(owner);
        instruction.setInvokeKind(Objects.requireNonNull(kind));
        instruction.setTarget(Objects.requireNonNull(target));
        instruction.setReceiver(receiver);
        for (var argument : arguments) {
            instruction.addArgument(Objects.requireNonNull(argument));
        }
        return instruction;
    }

    /**
     * The dispatch kind, or {@code null} when the slot is unset.
     */
    public InvokeKind invokeKind() {
        return kind;
    }

    /**
     * Fills or clears the dispatch kind slot.
     */
    public void setInvokeKind(InvokeKind kind) {
        this.kind = kind;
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
     * The receiver, or {@code null} when absent.
     */
    public IRValue receiver() {
        return receiver;
    }

    /**
     * Fills or clears the receiver slot; a {@code null} receiver is an absent receiver.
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
        if (kind == null || target == null) {
            return TypeKind.V;
        }
        if (kind == InvokeKind.DIRECT && target.isInstanceInitializer()) {
            return TypeKind.L;
        }
        return TypeKind.of(target.getReturnType());
    }

    @Override
    public List<IRValue> operands() {
        return operands;
    }
}
