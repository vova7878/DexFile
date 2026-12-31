package com.v7878.dex.ir.analysis;

import static com.v7878.dex.DexConstants.ACC_STATIC;

import com.v7878.dex.immutable.ClassDef;
import com.v7878.dex.ir.IRCloner;
import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.IRRewriter;
import com.v7878.dex.ir.TypeKind;
import com.v7878.dex.ir.code.CatchHandlerEntry;
import com.v7878.dex.ir.code.IRInstruction;
import com.v7878.dex.ir.code.IRValue;
import com.v7878.dex.ir.code.Invoke;
import com.v7878.dex.ir.code.Monitor;
import com.v7878.dex.ir.code.Nop;
import com.v7878.dex.ir.code.PhiCollector;
import com.v7878.dex.ir.code.PhiNode;
import com.v7878.dex.ir.code.ReturnValue;
import com.v7878.dex.ir.code.ReturnVoid;
import com.v7878.dex.ir.code.StaticGet;
import com.v7878.dex.ir.code.StaticPut;
import com.v7878.dex.ir.code.Transition;
import com.v7878.dex.ir.code.enums.InvokeKind;
import com.v7878.dex.ir.code.iface.Throwing;
import com.v7878.dex.ir.convert.FromDex;
import com.v7878.dex.ir.util.ReachablePhis;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Objects;

/**
 * Inlines eligible static calls with a known target. The caller supplies resolution, access
 * and class-initialization evidence. Returns and exception handlers are spliced into the caller.
 * A rejected call is left unchanged; a failure during an accepted rewrite is not rolled back.
 * The input callee is never modified.
 */
public final class InlinePass {
    private InlinePass() {
    }

    /**
     * Inlines same-class static calls from a known immutable class definition.
     */
    public static int inlineClass(ClassDef owner, IRMethod method, boolean release) {
        Objects.requireNonNull(owner);
        Objects.requireNonNull(method);
        int count = 0;
        for (var node : IRRewriter.reachable(method)) {
            if (!(node instanceof Invoke call) || call.target() == null
                    || !owner.getType().equals(call.target().getDeclaringClass())) continue;
            for (var candidate : owner.getMethods()) {
                if (!candidate.getName().equals(call.target().getName())
                        || !candidate.getProto().equals(call.target().getProto())
                        || candidate.getImplementation() == null
                        || (candidate.getAccessFlags() & ACC_STATIC) == 0
                        || candidate.isConstructor()) continue;
                var callee = FromDex.convert(owner, candidate, release);
                if (inline(call, callee)) {
                    count++;
                    break;
                }
            }
        }
        return count;
    }

    /**
     * Replaces one call and returns whether it was inlined.
     */
    public static boolean inline(Invoke call, IRMethod callee) {
        Objects.requireNonNull(call);
        Objects.requireNonNull(callee);
        if (call.invokeKind() != InvokeKind.STATIC || call.receiver() != null
                || call.target() == null || callee.hasThis() || callee.isConstructor()
                || call.arguments().size() != callee.parameters().size()) return false;
        var originals = IRRewriter.reachable(callee);
        if (originals.isEmpty() || originals.size() > 64) return false;
        for (var node : originals) {
            if (node instanceof Invoke nested && nested.target() != null
                    && nested.target().equals(call.target())) return false;
            if (node instanceof Invoke || node instanceof Monitor
                    || node instanceof StaticGet
                    || node instanceof StaticPut) return false;
        }
        var returns = originals.stream().filter(node -> node instanceof ReturnValue || node instanceof ReturnVoid).toList();
        if (returns.isEmpty()) return false;
        boolean hasValue = returns.getFirst() instanceof ReturnValue;
        for (var ret : returns) if ((ret instanceof ReturnValue) != hasValue) return false;
        if (call.kind() != TypeKind.V && !hasValue
                || call.kind() == TypeKind.V && hasValue) return false;
        var caller = call.owner();
        var continuation = call.nextTarget();
        if (continuation == null) return false;
        var old = call.next();
        var cloner = new IRCloner(caller);
        for (int i = 0; i < callee.parameters().size(); i++)
            cloner.map(callee.parameters().get(i), call.arguments().get(i));
        var outer = call.successors().stream().filter(Transition::isCatch).toList();
        cloner.copySubgraph(callee);
        forwardCatches(cloner, originals, outer);
        var join = PhiCollector.of(caller);
        var result = hasValue ? PhiNode.of(join) : null;
        var returnMarkers = new java.util.IdentityHashMap<IRInstruction, Nop>();
        join.setNext(continuation);
        var fresh = join.next();
        for (var originalReturn : returns) {
            var copiedReturn = cloner.instruction(originalReturn);
            var marker = Nop.of(caller);
            returnMarkers.put(originalReturn, marker);
            var edge = marker.setNext(join);
            if (result != null)
                result.add(edge, cloner.value(((ReturnValue) originalReturn).value()));
            IRRewriter.redirectPredecessors(copiedReturn, marker);
            IRRewriter.clearSuccessors(copiedReturn);
        }
        var originalFirst = callee.entry().nextTarget();
        var first = originalFirst instanceof ReturnValue || originalFirst instanceof ReturnVoid
                ? returnMarkers.get(originalFirst) : cloner.instruction(originalFirst);
        if (first == null) return false;
        for (var requirement : call.requirements()) first.require(cloner.value(requirement));
        IRRewriter.redirectPredecessors(call, first);
        IRRewriter.rekeyPhiPairs(old, fresh);
        if (result != null) {
            var substitutions = new IdentityHashMap<IRValue, IRValue>();
            substitutions.put(call, result);
            IRRewriter.substitute(caller, substitutions);
        }
        IRRewriter.clearSuccessors(call);
        return true;
    }

    private static void forwardCatches(IRCloner cloner, List<IRInstruction> originals,
                                       List<Transition> outer) {
        for (var original : originals) {
            if (!(original instanceof Throwing throwing) || !original.canThrow()) continue;
            if (!(cloner.instruction(original) instanceof Throwing copy)) continue;
            var uncaught = throwing.catchAllBranch();
            if (uncaught != null && uncaught.to() != original.owner().exit()) continue;
            if (uncaught != null) copy.removeCatchAll();
            for (var edge : outer) {
                Transition fresh = switch (edge.kind()) {
                    case Transition.Catch type -> {
                        if (copy.catchBranch(type.exception()) != null) yield null;
                        yield copy.addCatch(type.exception(), edge.to());
                    }
                    case Transition.CatchAll ignored -> copy.addCatchAll(edge.to());
                    default -> throw new AssertionError("Unexpected catch edge");
                };
                if (fresh != null) copyHandlerInputs(edge, fresh);
            }
        }
    }

    private static void copyHandlerInputs(Transition oldEdge, Transition newEdge) {
        if (!(oldEdge.to() instanceof CatchHandlerEntry handler)) return;
        for (var phi : ReachablePhis.of(oldEdge.from().owner())
                .getOrDefault(handler, List.of())) {
            var value = phi.get(oldEdge);
            if (value != null) phi.add(newEdge, value);
        }
    }

}
