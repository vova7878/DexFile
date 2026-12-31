package com.v7878.dex.ir.analysis;

import com.v7878.dex.analysis.TypeResolver;
import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.IRRewriter;
import com.v7878.dex.ir.code.IRValue;
import com.v7878.dex.ir.code.InstanceOf;
import com.v7878.dex.ir.code.IntConstant;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Objects;

/**
 * Replaces instance-test results for known nulls and proven non-null instances.
 */
public final class ReferenceTypePropagationPass implements IRPass {
    private final TypeResolver resolver;

    public ReferenceTypePropagationPass(TypeResolver resolver) {
        this.resolver = Objects.requireNonNull(resolver);
    }

    @Override
    public void pass(IRMethod method) {
        Objects.requireNonNull(method);
        var replacements = new LinkedHashMap<IRValue, IRValue>();
        var candidates = new LinkedHashSet<IRValue>();
        for (var node : IRRewriter.reachable(method)) {
            if (node instanceof InstanceOf test && test.requirements().isEmpty())
                candidates.add(test.value());
        }
        if (candidates.isEmpty()) return;
        var facts = ReferenceFactAnalysis.analyze(method, resolver, candidates);
        for (var node : IRRewriter.reachable(method)) {
            if (!(node instanceof InstanceOf test) || !test.requirements().isEmpty()) continue;
            var answer = facts.isInstanceOf(test, test);
            if (answer != null) replacements.put(test, IntConstant.of(answer ? 1 : 0));
        }
        if (!replacements.isEmpty()) IRRewriter.substitute(method, replacements);
    }
}
