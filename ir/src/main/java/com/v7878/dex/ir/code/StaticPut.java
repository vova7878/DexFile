package com.v7878.dex.ir.code;

import com.v7878.dex.immutable.FieldId;
import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.TypeKind;
import com.v7878.dex.ir.code.iface.PutOperation;
import com.v7878.dex.ir.code.iface.StaticFieldAccess;

import java.util.Objects;

/**
 * A static field write.
 */
public final class StaticPut extends UnaryThrowingInstruction
        implements StaticFieldAccess, PutOperation {
    private FieldId field;

    public StaticPut(IRMethod owner) {
        super(owner);
    }

    /**
     * Constructs an instruction with every declarative slot unset.
     */
    public static StaticPut of(IRMethod owner) {
        return new StaticPut(owner);
    }

    /**
     * Constructs a complete instruction from its declarative slots.
     */
    public static StaticPut of(IRMethod owner, FieldId field, IRValue value) {
        var instruction = new StaticPut(owner);
        instruction.setField(Objects.requireNonNull(field));
        instruction.setValue(Objects.requireNonNull(value));
        return instruction;
    }

    @Override
    public FieldId field() {
        return field;
    }

    @Override
    public void setField(FieldId field) {
        this.field = field;
    }

    @Override
    public IRValue value() {
        return operand1();
    }

    @Override
    public void setValue(IRValue value) {
        setOperand1(value);
    }

    @Override
    public boolean canThrow() {
        return true;
    }

    @Override
    public TypeKind kind() {
        return TypeKind.V;
    }
}
