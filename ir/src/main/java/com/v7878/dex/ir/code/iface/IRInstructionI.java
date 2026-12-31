package com.v7878.dex.ir.code.iface;

import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.code.IRInstruction;
import com.v7878.dex.ir.code.IRValue;
import com.v7878.dex.ir.code.Transition;

import java.util.List;
import java.util.Set;

public sealed interface IRInstructionI extends IRValueI
        permits IRInstruction, ArrayAccess, FieldAccess, GetOperation,
        OneOperand, PlainExecution, SizeOperand, Throwing, ValueOperand, VariableOperand {
    /**
     * The method this instruction belongs to.
     */
    IRMethod owner();

    /**
     * Whether the instruction may raise an exception.
     */
    boolean canThrow();

    /**
     * A live, read-only list of successors: normal edges first, then catch edges in table order.
     * Do not mutate the graph while traversing this view.
     */
    List<Transition> successors();

    /**
     * A live, read-only set of incoming edges in attachment order.
     */
    Set<Transition> predecessors();

    /**
     * A live, read-only list with one entry per operand slot. An unset slot is null.
     */
    List<IRValue> operands();

    /**
     * A live, read-only view of the survival requirements in recording order.
     * Duplicate requirements occupy separate positions.
     */
    List<IRValue> requirements();
}
