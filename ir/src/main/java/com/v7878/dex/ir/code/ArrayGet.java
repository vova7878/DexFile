package com.v7878.dex.ir.code;

import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.TypeKind;
import com.v7878.dex.ir.code.enums.ValueKind;
import com.v7878.dex.ir.code.iface.ArrayIndexAccess;
import com.v7878.dex.ir.code.iface.GetOperation;

import java.util.Objects;

/**
 * An array element read of a declared component type.
 */
public final class ArrayGet extends BinaryThrowingInstruction
        implements GetOperation, ArrayIndexAccess {
    private ValueKind component;

    public ArrayGet(IRMethod owner) {
        super(owner);
    }

    /**
     * Constructs an instruction with every declarative slot unset.
     */
    public static ArrayGet of(IRMethod owner) {
        return new ArrayGet(owner);
    }

    /**
     * Constructs a complete instruction from its declarative slots.
     */
    public static ArrayGet of(IRMethod owner, ValueKind component, IRValue array, IRValue index) {
        var instruction = new ArrayGet(owner);
        instruction.setComponentKind(Objects.requireNonNull(component));
        instruction.setArray(Objects.requireNonNull(array));
        instruction.setIndex(Objects.requireNonNull(index));
        return instruction;
    }

    @Override
    public ValueKind componentKind() {
        return component;
    }

    @Override
    public void setComponentKind(ValueKind component) {
        this.component = component;
    }

    @Override
    public boolean canThrow() {
        return true;
    }

    @Override
    public TypeKind kind() {
        return component == null ? TypeKind.V : component.typeKind();
    }
}
