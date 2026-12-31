package com.v7878.dex.ir.code;

import com.v7878.dex.immutable.CallSiteId;
import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.TypeKind;
import com.v7878.dex.ir.code.iface.VariableOperand;
import com.v7878.dex.ir.util.InvokeArguments;

import java.util.List;
import java.util.Objects;

/**
 * A call through a call site: no receiver, and the arguments and the result follow the
 * call site's method type.
 */
public final class InvokeCustom extends PlainThrowingInstruction implements VariableOperand {
    private final InvokeArguments arguments = new InvokeArguments();

    private CallSiteId callSite;

    public InvokeCustom(IRMethod owner) {
        super(owner);
    }

    /**
     * Constructs an instruction with every declarative slot unset.
     */
    public static InvokeCustom of(IRMethod owner) {
        return new InvokeCustom(owner);
    }

    /**
     * Constructs a complete instruction from its declarative slots; an empty argument
     * list is legal.
     */
    public static InvokeCustom of(IRMethod owner, CallSiteId callSite, IRValue... arguments) {
        var instruction = new InvokeCustom(owner);
        instruction.setCallSite(Objects.requireNonNull(callSite));
        for (var argument : arguments) {
            instruction.addArgument(Objects.requireNonNull(argument));
        }
        return instruction;
    }

    /**
     * The call site, or {@code null} when the slot is unset.
     */
    public CallSiteId callSite() {
        return callSite;
    }

    /**
     * Fills or clears the call-site slot.
     */
    public void setCallSite(CallSiteId callSite) {
        this.callSite = callSite;
    }

    /**
     * The call arguments; a live view.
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
        return callSite == null ? TypeKind.V : TypeKind.of(
                callSite.getMethodProto().getReturnType());
    }

    @Override
    public List<IRValue> operands() {
        return arguments.view();
    }
}
