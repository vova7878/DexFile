package com.v7878.dex.rewriter;

import com.v7878.collections.ArrayIndexedSet;
import com.v7878.collections.IndexedSet;
import com.v7878.dex.ReferenceType;
import com.v7878.dex.immutable.Annotation;
import com.v7878.dex.immutable.AnnotationElement;
import com.v7878.dex.immutable.CallSiteId;
import com.v7878.dex.immutable.ClassDef;
import com.v7878.dex.immutable.Dex;
import com.v7878.dex.immutable.ExceptionHandler;
import com.v7878.dex.immutable.FieldDef;
import com.v7878.dex.immutable.FieldId;
import com.v7878.dex.immutable.MethodDef;
import com.v7878.dex.immutable.MethodHandleId;
import com.v7878.dex.immutable.MethodId;
import com.v7878.dex.immutable.MethodImplementation;
import com.v7878.dex.immutable.Parameter;
import com.v7878.dex.immutable.ProtoId;
import com.v7878.dex.immutable.TryBlock;
import com.v7878.dex.immutable.TypeId;
import com.v7878.dex.immutable.bytecode.Instruction;
import com.v7878.dex.immutable.bytecode.InstructionN0ci;
import com.v7878.dex.immutable.bytecode.InstructionN1c;
import com.v7878.dex.immutable.bytecode.InstructionN2c;
import com.v7878.dex.immutable.bytecode.InstructionNrc;
import com.v7878.dex.immutable.bytecode.InstructionNrcc;
import com.v7878.dex.immutable.bytecode.InstructionNv4c;
import com.v7878.dex.immutable.bytecode.InstructionNv5c;
import com.v7878.dex.immutable.bytecode.InstructionNv5cc;
import com.v7878.dex.immutable.bytecode.InstructionRaw0c;
import com.v7878.dex.immutable.debug.DebugItem;
import com.v7878.dex.immutable.debug.StartLocal;
import com.v7878.dex.immutable.value.EncodedAnnotation;
import com.v7878.dex.immutable.value.EncodedArray;
import com.v7878.dex.immutable.value.EncodedEnum;
import com.v7878.dex.immutable.value.EncodedField;
import com.v7878.dex.immutable.value.EncodedMethod;
import com.v7878.dex.immutable.value.EncodedMethodHandle;
import com.v7878.dex.immutable.value.EncodedMethodType;
import com.v7878.dex.immutable.value.EncodedType;
import com.v7878.dex.immutable.value.EncodedValue;
import com.v7878.dex.util.Converter;

import java.util.List;
import java.util.Objects;
import java.util.function.Function;

/**
 * Rewrites an immutable dex model through overridable hooks.
 * When multiple elements of an indexed set rewrite to the same comparison key,
 * only the first result in the source set's iteration order is kept.
 * The class list retains duplicate types.
 */
public class DexRewriter {
    private static <T> List<T> rewriteList(List<? extends T> list, Function<T, T> rewriter) {
        return Converter.transform(list, value ->
                Objects.requireNonNull(rewriter.apply(value)));
    }

    private static <T extends Comparable<? super T>> IndexedSet<T> rewriteSet(
            IndexedSet<T> set, Function<T, T> rewriter) {
        var out = new ArrayIndexedSet<T>(set.size());
        for (var value : set) {
            out.add(Objects.requireNonNull(rewriter.apply(value)));
        }
        return out.freeze();
    }

    private static <T> T rewriteNullable(T value, Function<T, T> rewriter) {
        return value == null ? null : rewriter.apply(value);
    }

    public Dex rewriteDex(Dex value) {
        return Dex.raw(rewriteList(value.getClasses(), this::rewriteClassDef));
    }

    public ClassDef rewriteClassDef(ClassDef value) {
        return ClassDef.raw(
                rewriteTypeId(value.getType()),
                value.getAccessFlags(),
                rewriteNullable(value.getSuperclass(), this::rewriteTypeId),
                rewriteList(value.getInterfaces(), this::rewriteTypeId),
                value.getSourceFile(),
                rewriteSet(value.getFields(), this::rewriteFieldDef),
                rewriteSet(value.getMethods(), this::rewriteMethodDef),
                rewriteSet(value.getAnnotations(), this::rewriteAnnotation)
        );
    }

    public TypeId rewriteTypeId(TypeId value) {
        return value; // nop
    }

    public FieldId rewriteFieldId(FieldId value) {
        return FieldId.of(
                rewriteTypeId(value.getDeclaringClass()),
                value.getName(),
                rewriteTypeId(value.getType())
        );
    }

    public ProtoId rewriteProtoId(ProtoId value) {
        return ProtoId.raw(
                rewriteTypeId(value.getReturnType()),
                rewriteList(value.getParameterTypes(), this::rewriteTypeId)
        );
    }

    public MethodId rewriteMethodId(MethodId value) {
        return MethodId.of(
                rewriteTypeId(value.getDeclaringClass()),
                value.getName(),
                rewriteProtoId(value.getProto())
        );
    }

    public MethodHandleId rewriteMethodHandleId(MethodHandleId value) {
        return MethodHandleId.of(
                value.getHandleType(),
                value.getHandleType().isMethodAccess() ?
                        rewriteMethodId((MethodId) value.getMember()) :
                        rewriteFieldId((FieldId) value.getMember())
        );
    }

    public CallSiteId rewriteCallSiteId(CallSiteId value) {
        return CallSiteId.raw(
                // This String does not refer to the dex format, but is simply for identification purposes
                value.getName(),
                rewriteMethodHandleId(value.getMethodHandle()),
                value.getMethodName(),
                rewriteProtoId(value.getMethodProto()),
                rewriteList(value.getExtraArguments(), this::rewriteEncodedValue)
        );
    }

    public Annotation rewriteAnnotation(Annotation value) {
        return Annotation.raw(
                value.getVisibility(),
                rewriteTypeId(value.getType()),
                rewriteSet(value.getElements(), this::rewriteAnnotationElement)
        );
    }

    public AnnotationElement rewriteAnnotationElement(AnnotationElement value) {
        return AnnotationElement.of(
                value.getName(),
                rewriteEncodedValue(value.getValue())
        );
    }

    public EncodedValue rewriteEncodedValue(EncodedValue value) {
        return switch (value.getValueType()) {
            case TYPE -> EncodedType.of(rewriteTypeId(((EncodedType) value).getValue()));
            case FIELD -> EncodedField.of(rewriteFieldId(((EncodedField) value).getValue()));
            case ENUM -> EncodedEnum.of(rewriteFieldId(((EncodedEnum) value).getValue()));
            case METHOD -> EncodedMethod.of(rewriteMethodId(((EncodedMethod) value).getValue()));
            case METHOD_TYPE ->
                    EncodedMethodType.of(rewriteProtoId(((EncodedMethodType) value).getValue()));
            case METHOD_HANDLE ->
                    EncodedMethodHandle.of(rewriteMethodHandleId(((EncodedMethodHandle) value).getValue()));
            case ARRAY ->
                    EncodedArray.raw(rewriteList(((EncodedArray) value).getValue(), this::rewriteEncodedValue));
            case ANNOTATION -> {
                var annotation = (EncodedAnnotation) value;
                yield EncodedAnnotation.raw(
                        rewriteTypeId(annotation.getType()),
                        rewriteSet(annotation.getElements(), this::rewriteAnnotationElement)
                );
            }
            default -> value;
        };
    }

    public FieldDef rewriteFieldDef(FieldDef value) {
        return FieldDef.raw(
                value.getName(),
                rewriteTypeId(value.getType()),
                value.getAccessFlags(),
                value.getHiddenApiFlags(),
                rewriteNullable(value.getInitialValue(), this::rewriteEncodedValue),
                rewriteSet(value.getAnnotations(), this::rewriteAnnotation)
        );
    }

    public MethodDef rewriteMethodDef(MethodDef value) {
        return MethodDef.raw(
                value.getName(),
                rewriteTypeId(value.getReturnType()),
                rewriteList(value.getParameters(), this::rewriteParameter),
                value.getAccessFlags(),
                value.getHiddenApiFlags(),
                rewriteNullable(value.getImplementation(), this::rewriteMethodImplementation),
                rewriteSet(value.getAnnotations(), this::rewriteAnnotation)
        );
    }

    public MethodImplementation rewriteMethodImplementation(MethodImplementation value) {
        return MethodImplementation.raw(
                value.getRegisterCount(),
                rewriteList(value.getInstructions(), this::rewriteInstruction),
                rewriteSet(value.getTryBlocks(), this::rewriteTryBlock),
                rewriteList(value.getDebugItems(), this::rewriteDebugItem)
        );
    }

    public TypeId rewriteClassDefReference(TypeId value) {
        return rewriteTypeId(value);
    }

    public Object rewriteReference(ReferenceType type, Object value) {
        Objects.requireNonNull(value);
        return switch (type) {
            case TYPE -> rewriteTypeId((TypeId) value);
            case FIELD -> rewriteFieldId((FieldId) value);
            case METHOD -> rewriteMethodId((MethodId) value);
            case PROTO -> rewriteProtoId((ProtoId) value);
            case CLASS_DEF -> rewriteClassDefReference((TypeId) value);
            case CALLSITE -> rewriteCallSiteId((CallSiteId) value);
            case METHOD_HANDLE -> rewriteMethodHandleId((MethodHandleId) value);
            case STRING, RAW_INDEX -> value;
        };
    }

    /**
     * Maps each explicit reference operand through {@link #rewriteReference}, preserving
     * the opcode, reference kinds and all other operands. Raw words are not decoded.
     * Overrides must preserve instruction width unless the method layout is rebuilt.
     */
    public Instruction rewriteInstruction(Instruction value) {
        if (value instanceof InstructionN0ci i) {
            var type = i.getReferenceType1();
            return InstructionN0ci.of(
                    i.getOpcode(),
                    i.getError(),
                    type,
                    rewriteReference(type, i.getReference1())
            );
        }
        if (value instanceof InstructionN1c i) {
            return InstructionN1c.of(
                    i.getOpcode(),
                    i.getRegister1(),
                    rewriteReference(i.getReferenceType1(), i.getReference1())
            );
        }
        if (value instanceof InstructionN2c i) {
            return InstructionN2c.of(
                    i.getOpcode(),
                    i.getRegister1(),
                    i.getRegister2(),
                    rewriteReference(i.getReferenceType1(), i.getReference1())
            );
        }
        if (value instanceof InstructionNv4c i) {
            return InstructionNv4c.of(
                    i.getOpcode(),
                    i.getRegisterCount(),
                    i.getRegister1(),
                    i.getRegister2(),
                    i.getRegister3(),
                    i.getRegister4(),
                    rewriteReference(i.getReferenceType1(), i.getReference1())
            );
        }
        if (value instanceof InstructionNv5c i) {
            return InstructionNv5c.of(
                    i.getOpcode(),
                    i.getRegisterCount(),
                    i.getRegister1(),
                    i.getRegister2(),
                    i.getRegister3(),
                    i.getRegister4(),
                    i.getRegister5(),
                    rewriteReference(i.getReferenceType1(), i.getReference1())
            );
        }
        if (value instanceof InstructionNrc i) {
            return InstructionNrc.of(
                    i.getOpcode(),
                    i.getRegisterCount(),
                    i.getStartRegister(),
                    rewriteReference(i.getReferenceType1(), i.getReference1())
            );
        }
        if (value instanceof InstructionNv5cc i) {
            return InstructionNv5cc.of(
                    i.getOpcode(),
                    i.getRegisterCount(),
                    i.getRegister1(),
                    i.getRegister2(),
                    i.getRegister3(),
                    i.getRegister4(),
                    i.getRegister5(),
                    rewriteReference(i.getReferenceType1(), i.getReference1()),
                    rewriteReference(i.getReferenceType2(), i.getReference2())
            );
        }
        if (value instanceof InstructionNrcc i) {
            return InstructionNrcc.of(
                    i.getOpcode(),
                    i.getRegisterCount(),
                    i.getStartRegister(),
                    rewriteReference(i.getReferenceType1(), i.getReference1()),
                    rewriteReference(i.getReferenceType2(), i.getReference2())
            );
        }
        if (value instanceof InstructionRaw0c i) {
            var type = i.getReferenceType1();
            return InstructionRaw0c.of(
                    i.getOpcode(),
                    type,
                    rewriteReference(type, i.getReference1())
            );
        }
        return value;
    }

    public TryBlock rewriteTryBlock(TryBlock value) {
        return TryBlock.raw(
                value.getStartAddress(),
                value.getUnitCount(),
                value.getCatchAllAddress(),
                rewriteList(value.getHandlers(), this::rewriteExceptionHandler)
        );
    }

    public ExceptionHandler rewriteExceptionHandler(ExceptionHandler value) {
        return ExceptionHandler.of(
                rewriteTypeId(value.getExceptionType()),
                value.getAddress()
        );
    }

    public DebugItem rewriteDebugItem(DebugItem value) {
        if (value instanceof StartLocal local) {
            return StartLocal.of(local.getRegister(), local.getName(),
                    rewriteNullable(local.getType(), this::rewriteTypeId), local.getSignature());
        }
        return value;
    }

    public Parameter rewriteParameter(Parameter value) {
        return Parameter.raw(
                rewriteTypeId(value.getType()),
                value.getName(),
                rewriteSet(value.getAnnotations(), this::rewriteAnnotation)
        );
    }
}
