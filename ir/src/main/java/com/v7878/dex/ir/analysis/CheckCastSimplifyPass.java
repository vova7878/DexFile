package com.v7878.dex.ir.analysis;

import com.v7878.dex.analysis.TypeResolver;
import com.v7878.dex.immutable.FieldId;
import com.v7878.dex.immutable.TypeId;
import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.IRRewriter;
import com.v7878.dex.ir.TypeKind;
import com.v7878.dex.ir.code.CheckCast;
import com.v7878.dex.ir.code.Constant;
import com.v7878.dex.ir.code.IRInstruction;
import com.v7878.dex.ir.code.IRValue;
import com.v7878.dex.ir.code.InstanceGet;
import com.v7878.dex.ir.code.Invoke;
import com.v7878.dex.ir.code.NewInstance;
import com.v7878.dex.ir.code.Parameter;
import com.v7878.dex.ir.code.StaticGet;
import com.v7878.dex.ir.code.enums.InvokeKind;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.Objects;

/**
 * Removes casts whose input already has the target type. Preserves casts with survival
 * requirements and casts of constants. Uses of a removed cast refer to its input.
 */
public final class CheckCastSimplifyPass implements IRPass {
    public static final CheckCastSimplifyPass INSTANCE =
            new CheckCastSimplifyPass();

    private CheckCastSimplifyPass() {
    }

    /**
     * Runs the pass over the method.
     */
    @Override
    public void pass(IRMethod method) {
        Objects.requireNonNull(method);
        simplify(method, null);
    }

    static void simplify(IRMethod method, TypeResolver resolver) {
        var initiallyReachable = IRRewriter.reachable(method);
        var dead = new ArrayList<IRInstruction>();
        var resolved = new IdentityHashMap<IRValue, IRValue>();
        for (var node : initiallyReachable) {
            if (!(node instanceof CheckCast cast) || !cast.requirements().isEmpty()
                    || cast.nextTarget() == cast) continue;
            var input = resolved.getOrDefault(cast.value(), cast.value());
            if (isRedundant(method, cast, input, resolver)) {
                resolved.put(cast, input);
                dead.add(cast);
            }
        }
        if (dead.isEmpty()) return;
        var edits = new IRRewriter.ValueEdits(method);
        for (var cast : dead) edits.replace(cast, resolved.get(cast));
        edits.apply();
        IRRewriter.removeDead(method, dead);
        var reachable = new LinkedHashSet<IRInstruction>();
        reachable.addAll(IRRewriter.reachable(method));
        for (var instruction : initiallyReachable) {
            if (!reachable.contains(instruction)) {
                IRRewriter.clearSuccessors(instruction);
            }
        }
    }

    private static boolean isRedundant(IRMethod method, CheckCast cast, IRValue operand,
                                       TypeResolver resolver) {
        var target = cast.targetType();
        if (target == null || operand == null
                || operand instanceof Constant) {
            return false;
        }
        var known = knownType(method, operand);
        if (known == null) {
            return false;
        }
        if (known.equals(target)) {
            return true;
        }
        return resolver != null
                && resolver.isAssignable(known, target, false, true);
    }

    private static TypeId knownType(IRMethod method, IRValue value) {
        return switch (value) {
            case CheckCast cast -> cast.targetType();
            case NewInstance alloc -> alloc.instanceType();
            case InstanceGet get -> referenceType(get.field());
            case StaticGet get -> referenceType(get.field());
            case Parameter param -> param.kind() == TypeKind.L
                    ? declaredParameterType(method, param) : null;
            case Invoke invoke -> constructorType(method, invoke);
            default -> null;
        };
    }

    private static TypeId referenceType(FieldId field) {
        if (field == null) {
            return null;
        }
        var type = field.getType();
        return type != null && type.isReference() ? type : null;
    }

    private static TypeId declaredParameterType(IRMethod method,
                                                Parameter parameter) {
        var index = parameter.index();
        var parameters = method.parameters();
        if (index < 0 || index >= parameters.size()
                || !parameter.equals(parameters.get(index))) {
            return null;
        }
        var declared = parameter.type();
        return declared.isReference() ? declared : null;
    }

    private static TypeId constructorType(IRMethod method, Invoke invoke) {
        if (invoke.invokeKind() != InvokeKind.DIRECT || invoke.target() == null
                || !invoke.target().isInstanceInitializer()) {
            return null;
        }
        var receiver = invoke.receiver();
        return switch (receiver) {
            case NewInstance alloc -> alloc.instanceType();
            case Parameter param -> declaredParameterType(method, param);
            default -> null;
        };
    }
}
