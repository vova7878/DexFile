package com.v7878.dex.ir.analysis;

import com.v7878.dex.analysis.TypeInfo;
import com.v7878.dex.analysis.TypeResolver;
import com.v7878.dex.immutable.TypeId;
import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.IRRewriter;
import com.v7878.dex.ir.TypeKind;
import com.v7878.dex.ir.UseIndex;
import com.v7878.dex.ir.code.ArrayGet;
import com.v7878.dex.ir.code.BranchIf;
import com.v7878.dex.ir.code.CheckCast;
import com.v7878.dex.ir.code.FilledNewArray;
import com.v7878.dex.ir.code.IRInstruction;
import com.v7878.dex.ir.code.IRValue;
import com.v7878.dex.ir.code.InstanceGet;
import com.v7878.dex.ir.code.InstanceOf;
import com.v7878.dex.ir.code.Invoke;
import com.v7878.dex.ir.code.MethodHandleConstant;
import com.v7878.dex.ir.code.MethodTypeConstant;
import com.v7878.dex.ir.code.NewArray;
import com.v7878.dex.ir.code.NewInstance;
import com.v7878.dex.ir.code.NullConstant;
import com.v7878.dex.ir.code.Parameter;
import com.v7878.dex.ir.code.PhiCollector;
import com.v7878.dex.ir.code.PhiNode;
import com.v7878.dex.ir.code.StaticGet;
import com.v7878.dex.ir.code.StringConstant;
import com.v7878.dex.ir.code.ThrowingIdentity;
import com.v7878.dex.ir.code.Transition;
import com.v7878.dex.ir.code.TypeConstant;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Reference bounds and exactness layered over the exact-edge null facts.
 */
public final class ReferenceFactAnalysis {
    public record Fact(NullFactAnalysis.Nullability nullability, TypeInfo bound, boolean exact) {
        public Fact {
            Objects.requireNonNull(nullability);
            Objects.requireNonNull(bound);
            if (bound.isUnresolved()) exact = false;
        }

        private Fact withNullability(NullFactAnalysis.Nullability value) {
            return nullability == value ? this : new Fact(value, bound, exact);
        }
    }

    /**
     * Snapshot for the analyzed graph and type hierarchy. Recompute after either changes.
     */
    public static final class Facts {
        private final Map<IRInstruction, List<Transition>> predecessors;
        private final NullFactAnalysis.Facts nulls;
        private final TypeResolver resolver;
        private final Map<IRValue, Fact> values;
        private final Map<Transition, Map<IRValue, Fact>> edges;

        private Facts(Map<IRInstruction, List<Transition>> predecessors,
                      NullFactAnalysis.Facts nulls, TypeResolver resolver,
                      Map<IRValue, Fact> values,
                      Map<Transition, Map<IRValue, Fact>> edges) {
            this.predecessors = predecessors;
            this.nulls = nulls;
            this.resolver = resolver;
            this.values = values;
            this.edges = edges;
        }

        public Fact get(IRValue value) {
            var fact = values.get(value);
            return fact != null ? fact : base(value, nulls.get(value), resolver);
        }

        public Fact on(Transition edge, IRValue value) {
            var overrides = edges.get(edge);
            var fact = overrides == null ? null : overrides.get(value);
            return (fact == null ? get(value) : fact).withNullability(nulls.on(edge, value));
        }

        public Fact before(IRInstruction instruction, IRValue value) {
            Fact result = null;
            for (var edge : predecessors.getOrDefault(instruction, List.of())) {
                if (edges.containsKey(edge)) {
                    var fact = on(edge, value);
                    result = result == null ? fact : join(result, fact, resolver);
                }
            }
            return result == null ? get(value) : result;
        }

        /**
         * False for a known null; true for a positive hierarchy proof for a known non-null;
         * null otherwise.
         */
        public Boolean isInstanceOf(InstanceOf test, IRInstruction point) {
            var input = before(point, test.value());
            if (input.nullability() == NullFactAnalysis.Nullability.NULL) return false;
            if (input.nullability() != NullFactAnalysis.Nullability.NON_NULL
                    || input.bound().isUnresolved()) return null;
            return resolver.isAssignable(input.bound(), test.targetType(), false, true) ? true : null;
        }
    }

    private ReferenceFactAnalysis() {
    }

    private static Map<IRInstruction, List<Transition>> predecessors(IRMethod method) {
        var result = new LinkedHashMap<IRInstruction, List<Transition>>();
        for (var node : IRRewriter.reachableFrom(method.entry())) {
            result.put(node, List.copyOf(node.predecessors()));
        }
        return result;
    }

    public static Facts analyze(IRMethod method, TypeResolver resolver) {
        return analyze(method, resolver, null);
    }

    static Facts analyze(IRMethod method, TypeResolver resolver, Set<IRValue> candidates) {
        Objects.requireNonNull(method);
        Objects.requireNonNull(resolver);
        var nulls = NullFactAnalysis.analyze(method, candidates);
        var index = UseIndex.compute(method);
        var tracked = candidates == null ? null : NullFactAnalysis.close(index, candidates);
        var values = new LinkedHashMap<IRValue, Fact>();
        for (var value : index.values()) {
            if (value instanceof PhiNode || tracked != null && !tracked.contains(value)) continue;
            var fact = value instanceof ThrowingIdentity identity ? values.get(identity.value()) : null;
            values.put(value, fact == null ? base(value, nulls.get(value), resolver)
                    : fact.withNullability(nulls.get(value)));
        }
        var states = NullFactAnalysis.<Fact>propagate(method, (a, b) -> join(a, b, resolver),
                (incoming, edge, input, result) -> {
                    var node = incoming.to();
                    if (node instanceof PhiCollector collector) {
                        for (var phi : index.phis(collector)) {
                            if (tracked != null && !tracked.contains(phi)) continue;
                            var argument = phi.get(incoming);
                            var fact = input.getOrDefault(argument, fallback(argument, values))
                                    .withNullability(nulls.on(incoming, argument));
                            values.merge(phi, fact, (a, b) -> join(a, b, resolver));
                            result.put(phi, fact);
                        }
                    } else if (edge.isNormal()) {
                        transfer(node, edge, result, values, nulls, resolver, tracked);
                    }
                });
        return new Facts(predecessors(method), nulls, resolver, values, states);
    }

    private static Fact fallback(IRValue value, Map<IRValue, Fact> values) {
        return values.getOrDefault(value, new Fact(NullFactAnalysis.Nullability.UNKNOWN,
                TypeInfo.UNKNOWN, false));
    }

    private static Fact base(IRValue value, NullFactAnalysis.Nullability nullability,
                             TypeResolver resolver) {
        while (value instanceof ThrowingIdentity identity && identity.value() != null) {
            value = identity.value();
        }
        return switch (value) {
            case NullConstant ignored ->
                    new Fact(NullFactAnalysis.Nullability.NULL, TypeInfo.UNKNOWN, false);
            case NewInstance allocation -> exact(allocation.instanceType(), nullability);
            case NewArray allocation -> exact(allocation.arrayType(), nullability);
            case FilledNewArray allocation -> exact(allocation.arrayType(), nullability);
            case Parameter parameter -> declared(parameter.type(), nullability, resolver);
            case CheckCast cast -> declared(cast.targetType(), nullability, resolver);
            case InstanceGet get -> declared(get.field().getType(), nullability, resolver);
            case StaticGet get -> declared(get.field().getType(), nullability, resolver);
            case ArrayGet get when get.kind() == TypeKind.L ->
                    declared(TypeId.OBJECT, nullability, resolver);
            case Invoke call when call.target() != null && !call.target().isInstanceInitializer() ->
                    declared(call.target().getReturnType(), nullability, resolver);
            case StringConstant ignored -> exact(TypeId.of("Ljava/lang/String;"), nullability);
            case TypeConstant ignored -> exact(TypeId.of("Ljava/lang/Class;"), nullability);
            case MethodTypeConstant ignored ->
                    exact(TypeId.of("Ljava/lang/invoke/MethodType;"), nullability);
            case MethodHandleConstant ignored ->
                    declared(TypeId.of("Ljava/lang/invoke/MethodHandle;"), nullability, resolver);
            default -> new Fact(nullability, TypeInfo.UNKNOWN, false);
        };
    }

    private static Fact exact(TypeId type, NullFactAnalysis.Nullability nullability) {
        return new Fact(nullability, TypeInfo.of(type), true);
    }

    private static Fact declared(TypeId type, NullFactAnalysis.Nullability nullability,
                                 TypeResolver resolver) {
        if (type == null || !type.isReference())
            return new Fact(nullability, TypeInfo.UNKNOWN, false);
        return new Fact(nullability, TypeInfo.of(type), resolver.isFinal(type, false));
    }

    private static Fact join(Fact a, Fact b, TypeResolver resolver) {
        var nullability = NullFactAnalysis.join(a.nullability(), b.nullability());
        // Only a definitely null alternative contributes no possible runtime type.
        if (nullability == NullFactAnalysis.Nullability.NULL) {
            return new Fact(nullability, TypeInfo.UNKNOWN, false);
        }
        if (a.nullability() == NullFactAnalysis.Nullability.NULL)
            return b.withNullability(nullability);
        if (b.nullability() == NullFactAnalysis.Nullability.NULL)
            return a.withNullability(nullability);
        if (a.bound().equals(b.bound())) {
            return new Fact(nullability, a.bound(), a.exact() && b.exact());
        }
        return new Fact(nullability, resolver.join(a.bound(), b.bound()), false);
    }

    private static void transfer(IRInstruction node, Transition edge, Map<IRValue, Fact> result,
                                 Map<IRValue, Fact> values, NullFactAnalysis.Facts nulls,
                                 TypeResolver resolver, Set<IRValue> tracked) {
        if (node instanceof CheckCast cast) {
            var prior = result.getOrDefault(cast.value(), fallback(cast.value(), values));
            var refined = refine(prior, cast.targetType(), nulls.on(edge, cast.value()), resolver);
            if (tracked == null || tracked.contains(cast)) result.put(cast, refined);
            if (tracked == null || tracked.contains(cast.value()))
                result.put(cast.value(), refined);
        } else if (node instanceof BranchIf branch) {
            var test = NullFactAnalysis.successfulTest(branch, edge);
            if (test != null && (tracked == null || tracked.contains(test.value()))) {
                var prior = result.getOrDefault(test.value(), fallback(test.value(), values));
                result.put(test.value(), refine(prior, test.targetType(),
                        NullFactAnalysis.Nullability.NON_NULL, resolver));
            }
        }
    }

    private static Fact refine(Fact prior, TypeId target,
                               NullFactAnalysis.Nullability nullability,
                               TypeResolver resolver) {
        if (!prior.bound().isUnresolved()
                && resolver.isAssignable(prior.bound(), target, false, true)) {
            return new Fact(nullability, prior.bound(), prior.exact());
        }
        return declared(target, nullability, resolver);
    }
}
