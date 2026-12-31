package com.v7878.dex.ir.convert;

import com.v7878.dex.Opcode;
import com.v7878.dex.immutable.MethodDef;
import com.v7878.dex.immutable.MethodId;
import com.v7878.dex.immutable.TypeId;
import com.v7878.dex.ir.code.Transition;
import com.v7878.dex.ir.convert.FromDexException.Input;
import com.v7878.dex.ir.convert.FromDexException.Location;
import com.v7878.dex.ir.convert.FromDexException.Reason;
import com.v7878.dex.ir.convert.FromDexException.Stage;

import java.util.ArrayList;
import java.util.List;

// One cursor per conversion. Materialize the public location only on failure.
final class DexLocation {
    Stage stage = Stage.INPUT;
    Reason reason;
    int pc = -1;
    Opcode opcode;
    int target;
    boolean hasTarget;
    Transition.Kind edge;
    int register = -1;
    int debugIndex = -1;
    int tryStart = -1;
    int tryEnd;

    void enter(Stage stage) {
        this.stage = stage;
        pc = register = debugIndex = tryStart = -1;
        opcode = null;
        edge = null;
        hasTarget = false;
    }

    void at(int address, Opcode op) {
        pc = address;
        opcode = op;
        edge = null;
        hasTarget = false;
        register = tryStart = -1;
    }

    void target(int address, Transition.Kind kind) {
        target = address;
        hasTarget = true;
        edge = kind;
    }

    private List<Input> inputs(DexControlFlow graph) {
        if (graph == null || register < 0 || register >= graph.implementation.getRegisterCount()
                || (stage != Stage.DATAFLOW && stage != Stage.MERGE)) return List.of();
        var at = graph.positions.get(stage == Stage.MERGE && hasTarget ? target : pc);
        if (at == null) return List.of();
        var inputs = new ArrayList<Input>();
        for (var edges : List.of(at.normalInputs, at.exceptionalInputs)) {
            for (var edge : edges) {
                var source = graph.positionAtIndex(edge.from());
                var state = edge.isCatch() ? source.before() : source.after;
                inputs.add(new Input(source.index < 0 ? null : source.address, edge.kind(),
                        state == null ? null : state.describeSlot(source, register)));
            }
        }
        return List.copyOf(inputs);
    }

    FromDexException failure(TypeId owner, MethodDef method, DexControlFlow graph, Throwable cause) {
        var id = MethodId.of(owner, method.getName(), method.getProto());
        var location = new Location(id, stage, pc < 0 ? null : pc, opcode,
                hasTarget ? target : null, edge, register < 0 ? null : register,
                debugIndex < 0 ? null : debugIndex, tryStart < 0 ? null : tryStart,
                tryStart < 0 ? null : tryEnd, inputs(graph));
        if (reason == null) {
            reason = cause instanceof IRConversionException || cause instanceof IllegalArgumentException
                    ? Reason.INVALID_INPUT : Reason.INTERNAL;
        }
        return new FromDexException(location, reason, cause);
    }
}
