package com.v7878.dex.ir;

import com.v7878.dex.immutable.ProtoId;
import com.v7878.dex.immutable.TypeId;
import com.v7878.dex.ir.code.MethodEntry;
import com.v7878.dex.ir.code.MethodExit;
import com.v7878.dex.ir.code.Parameter;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * One method's IR: the full call prototype, the parameters and the instruction graph.
 * <p>
 * Each method owns a {@link MethodEntry} and a {@link MethodExit} node. The entry
 * node starts with a normal edge to the exit node; the first real instruction is
 * installed as the entry's normal successor. Every instruction belongs to exactly
 * one method; edges never cross methods.
 */
public final class IRMethod {
    private final ProtoId callProto;
    private final boolean hasThis;
    private final boolean isConstructor;
    private final List<Parameter> parameters;

    private final MethodEntry entry;
    private final MethodExit exit;
    private String sourceFile;
    private final String[] parameterNames;

    /**
     * Creates a method graph with its canonical entry and exit.
     */
    public IRMethod(ProtoId callProto, boolean hasThis, boolean isConstructor) {
        this.callProto = Objects.requireNonNull(callProto);
        if (isConstructor && callProto.getReturnType() != TypeId.V) {
            throw new IllegalArgumentException("A constructor must return void");
        }
        if (hasThis) {
            if (callProto.getParametersCount() < 1) {
                throw new IllegalArgumentException(
                        "A virtual method needs a call-proto parameter for this");
            }
            var type = callProto.getParameterTypes().getFirst();
            if (!type.isReference() || type.isArray()) {
                throw new IllegalArgumentException("this must be a plain reference: " + type);
            }
        }
        this.hasThis = hasThis;
        this.isConstructor = isConstructor;

        var types = callProto.getParameterTypes();
        this.parameterNames = new String[types.size()];
        if (hasThis) {
            parameterNames[0] = "this";
        }
        var params = new ArrayList<Parameter>(types.size());
        for (int i = 0; i < types.size(); i++) {
            params.add(new Parameter(this, i));
        }
        this.parameters = Collections.unmodifiableList(params);

        this.exit = new MethodExit(this);
        this.entry = new MethodEntry(this);
        this.entry.setNext(exit);
    }

    /**
     * The full call prototype, including {@code this} where {@link #hasThis()} is true.
     */
    public ProtoId callProto() {
        return callProto;
    }

    public boolean hasThis() {
        return hasThis;
    }

    public boolean isConstructor() {
        return isConstructor;
    }

    /**
     * One parameter per call-proto slot, in call-proto order.
     */
    public List<Parameter> parameters() {
        return parameters;
    }

    /**
     * The name implicitly opened by the debug header for a call-prototype
     * parameter, or {@code null} for an unnamed parameter. The receiver,
     * when present, occupies index zero and defaults to {@code this}.
     */
    public String parameterName(int index) {
        return parameterNames[index];
    }

    /**
     * Sets the implicit debug name for a call-prototype parameter.
     * Pass {@code null} to clear it.
     */
    public void setParameterName(int index, String name) {
        parameterNames[index] = name;
    }

    /**
     * The entry pseudo-instruction of this method.
     */
    public MethodEntry entry() {
        return entry;
    }

    /**
     * The exit node of this method.
     */
    public MethodExit exit() {
        return exit;
    }

    /**
     * The source file name shown for this method's class, or {@code null} when unknown.
     */
    public String sourceFile() {
        return sourceFile;
    }

    /**
     * Sets or clears the source file name.
     */
    public void setSourceFile(String sourceFile) {
        this.sourceFile = sourceFile;
    }
}
