package com.v7878.dex.ir.code;

import com.v7878.dex.immutable.TypeId;
import com.v7878.dex.ir.code.Transition.Kind;

import java.util.ArrayList;
import java.util.Objects;

/**
 * Catch-edge storage of one throwing instruction, in exception-table order.
 */
final class CatchList {
    private Transition catchAll;
    private ArrayList<Transition> typed;

    private int typedCount() {
        return typed == null ? 0 : typed.size();
    }

    int size() {
        return typedCount() + (catchAll == null ? 0 : 1);
    }

    Transition get(int index) {
        Objects.checkIndex(index, size());
        return index == typedCount() ? catchAll : typed.get(index);
    }

    void checkAdd(Kind kind) {
        if (kind instanceof Transition.Catch(TypeId type) && getCatch(type) != null) {
            throw new IllegalArgumentException("Duplicate catch type " + type);
        }
        if (catchAll != null) {
            throw new IllegalArgumentException("A catch edge cannot follow the catch-all");
        }
    }

    Transition add(IRInstruction from, Kind kind, IRInstruction handler) {
        Objects.requireNonNull(handler);
        if (kind instanceof Transition.Catch(TypeId type)) {
            if (!type.isReference()) {
                throw new IllegalArgumentException("Catch type must be a reference: " + type);
            }
            if (handler instanceof MethodExit) {
                throw new IllegalArgumentException("Only the catch-all edge can target the exit");
            }
        }
        checkAdd(kind);
        var edge = Transition.prepare(kind, from, handler);
        if (kind == Transition.CatchAll.INSTANCE) {
            catchAll = edge;
        } else {
            if (typed == null) typed = new ArrayList<>(2);
            typed.add(edge);
        }
        Transition.attach(edge);
        return edge;
    }

    private int indexOf(TypeId exception) {
        Objects.requireNonNull(exception);
        for (int i = 0; i < typedCount(); i++) {
            if (((Transition.Catch) typed.get(i).kind()).exception().equals(exception)) return i;
        }
        return -1;
    }

    Transition remove(TypeId exception) {
        int index = indexOf(exception);
        if (index < 0) return null;
        var edge = typed.remove(index);
        if (typed.isEmpty()) typed = null;
        Transition.unlink(edge);
        return edge;
    }

    Transition removeCatchAll() {
        var edge = catchAll;
        if (edge != null) {
            catchAll = null;
            Transition.unlink(edge);
        }
        return edge;
    }

    Transition getCatch(TypeId exception) {
        int index = indexOf(exception);
        return index < 0 ? null : typed.get(index);
    }

    Transition getCatchAll() {
        return catchAll;
    }
}
