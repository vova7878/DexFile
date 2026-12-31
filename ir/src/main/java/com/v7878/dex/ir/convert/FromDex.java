package com.v7878.dex.ir.convert;

import static com.v7878.dex.DexConstants.ACC_STATIC;

import com.v7878.dex.immutable.ClassDef;
import com.v7878.dex.immutable.MethodDef;
import com.v7878.dex.immutable.TypeId;
import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.convert.FromDexException.Stage;

import java.util.Objects;

public final class FromDex {
    private FromDex() {
    }

    /**
     * Converts {@code method} of the class {@code declaringClass}, keeping the
     * local-variable information of the debug stream.
     *
     * @throws IllegalArgumentException if the method has no implementation
     * @throws FromDexException         if the code is empty or the body is not convertible
     */
    public static IRMethod convert(TypeId declaringClass, MethodDef method) {
        return convert(declaringClass, method, false);
    }

    /**
     * Converts a method body, retaining source positions in both modes.
     * Release mode ignores local variables and parameter names. Full mode opens
     * locals for the receiver and named parameters at method entry.
     *
     * @throws IllegalArgumentException if the method has no implementation
     * @throws FromDexException         if the code is empty or the body is not convertible
     */
    public static IRMethod convert(TypeId declaringClass, MethodDef method,
                                   boolean release) {
        return convert(declaringClass, method, release, null);
    }

    /**
     * Converts a method with the declaring class's source file and local information.
     */
    public static IRMethod convert(ClassDef classDef, MethodDef method) {
        return convert(classDef, method, false);
    }

    /**
     * Carries the class source file into the IR. Release mode omits local variables only.
     *
     * @throws IllegalArgumentException if the method has no implementation
     * @throws FromDexException         if the body cannot be converted
     */
    public static IRMethod convert(ClassDef classDef, MethodDef method, boolean release) {
        return convert(classDef.getType(), method, release, classDef.getSourceFile());
    }

    private static IRMethod convert(TypeId owner, MethodDef method, boolean release, String sourceFile) {
        Objects.requireNonNull(owner);
        var body = method.getImplementation();
        if (body == null) {
            throw new IllegalArgumentException("Missing implementation: " + owner.getDescriptor()
                    + "->" + method.getName() + method.getProto().getDescriptor());
        }
        var location = new DexLocation();
        DexControlFlow graph = null;
        try {
            if (body.getInstructions().isEmpty()) throw new IRConversionException("Empty code");
            var ir = new IRMethod(method.callProto(owner),
                    (method.getAccessFlags() & ACC_STATIC) == 0, method.isConstructor());
            ir.setSourceFile(sourceFile);
            graph = new DexControlFlow(ir, body, location);
            location.enter(Stage.SCAN);
            graph.scan();
            location.enter(Stage.CONTROL_FLOW);
            graph.buildControlFlow();
            location.enter(Stage.DEBUG);
            new DexDebugInfo(graph).read(method, release, sourceFile);
            location.enter(Stage.LINK);
            var linker = new DexGraphLinker(graph);
            linker.link();
            location.enter(Stage.DATAFLOW);
            var flow = new DexDataflow(graph);
            flow.propagateRegisters();
            location.enter(Stage.LOCALS);
            flow.initializeLocals();
            linker.applyRequirements();
            return ir;
        } catch (RuntimeException | AssertionError failure) {
            throw location.failure(owner, method, graph, failure);
        }
    }
}
