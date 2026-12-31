package com.v7878.dex.ir.convert;

import static com.v7878.dex.util.Checks.shouldNotReachHere;

import com.v7878.dex.Opcode;
import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.TypeKind;
import com.v7878.dex.ir.code.ArrayGet;
import com.v7878.dex.ir.code.ArrayLength;
import com.v7878.dex.ir.code.ArrayPut;
import com.v7878.dex.ir.code.BinaryOperator;
import com.v7878.dex.ir.code.BranchIf;
import com.v7878.dex.ir.code.CheckCast;
import com.v7878.dex.ir.code.Cmp;
import com.v7878.dex.ir.code.Convert;
import com.v7878.dex.ir.code.FillArrayData;
import com.v7878.dex.ir.code.FilledNewArray;
import com.v7878.dex.ir.code.IRInstruction;
import com.v7878.dex.ir.code.InstanceGet;
import com.v7878.dex.ir.code.InstanceOf;
import com.v7878.dex.ir.code.InstancePut;
import com.v7878.dex.ir.code.Invoke;
import com.v7878.dex.ir.code.InvokeCustom;
import com.v7878.dex.ir.code.InvokePolymorphic;
import com.v7878.dex.ir.code.Monitor;
import com.v7878.dex.ir.code.NewArray;
import com.v7878.dex.ir.code.NewInstance;
import com.v7878.dex.ir.code.Nop;
import com.v7878.dex.ir.code.ReturnValue;
import com.v7878.dex.ir.code.ReturnVoid;
import com.v7878.dex.ir.code.StaticGet;
import com.v7878.dex.ir.code.StaticPut;
import com.v7878.dex.ir.code.Switch;
import com.v7878.dex.ir.code.Throw;
import com.v7878.dex.ir.code.ThrowingIdentity;
import com.v7878.dex.ir.code.UnaryOperator;
import com.v7878.dex.ir.code.enums.BinOp;
import com.v7878.dex.ir.code.enums.Cnv;
import com.v7878.dex.ir.code.enums.Condition;
import com.v7878.dex.ir.code.enums.InvokeKind;
import com.v7878.dex.ir.code.enums.MonitorOp;
import com.v7878.dex.ir.code.enums.UnOp;

final class DexOperations {
    private DexOperations() {
    }

    static IRInstruction createNode(IRMethod ir, Opcode op) {
        return switch (op) {
            case NOP, MOVE, MOVE_FROM16, MOVE_16, MOVE_WIDE, MOVE_WIDE_FROM16, MOVE_WIDE_16,
                 MOVE_OBJECT, MOVE_OBJECT_FROM16, MOVE_OBJECT_16, MOVE_RESULT,
                 MOVE_RESULT_WIDE, MOVE_RESULT_OBJECT, MOVE_EXCEPTION, CONST_4, CONST_16, CONST,
                 CONST_HIGH16, CONST_WIDE_16, CONST_WIDE_32, CONST_WIDE, CONST_WIDE_HIGH16,
                 GOTO, GOTO_16, GOTO_32 -> Nop.of(ir);

            // The const-<ref> instructions can throw. We do not model that in constants,
            // so they need to be "grounded" with any throwing instruction.
            case CONST_STRING, CONST_STRING_JUMBO, CONST_CLASS,
                 CONST_METHOD_HANDLE, CONST_METHOD_TYPE -> ThrowingIdentity.of(ir);

            case RETURN_VOID -> ReturnVoid.of(ir);
            case RETURN, RETURN_WIDE, RETURN_OBJECT -> ReturnValue.of(ir);

            case MONITOR_ENTER, MONITOR_EXIT -> Monitor.of(ir);

            case CHECK_CAST -> CheckCast.of(ir);
            case INSTANCE_OF -> InstanceOf.of(ir);
            case ARRAY_LENGTH -> ArrayLength.of(ir);
            case NEW_INSTANCE -> NewInstance.of(ir);
            case NEW_ARRAY -> NewArray.of(ir);
            case FILLED_NEW_ARRAY, FILLED_NEW_ARRAY_RANGE -> FilledNewArray.of(ir);
            case FILL_ARRAY_DATA -> FillArrayData.of(ir);
            case THROW -> Throw.of(ir);

            case PACKED_SWITCH, SPARSE_SWITCH -> Switch.of(ir);

            case CMPL_FLOAT, CMPG_FLOAT, CMPL_DOUBLE, CMPG_DOUBLE,
                 CMP_LONG -> Cmp.of(ir);

            case IF_EQ, IF_NE, IF_LT, IF_GE, IF_GT, IF_LE,
                 IF_EQZ, IF_NEZ, IF_LTZ, IF_GEZ, IF_GTZ, IF_LEZ -> BranchIf.of(ir);

            case AGET, AGET_WIDE, AGET_OBJECT, AGET_BOOLEAN,
                 AGET_BYTE, AGET_CHAR, AGET_SHORT -> ArrayGet.of(ir);
            case APUT, APUT_WIDE, APUT_OBJECT, APUT_BOOLEAN,
                 APUT_BYTE, APUT_CHAR, APUT_SHORT -> ArrayPut.of(ir);
            case IGET, IGET_WIDE, IGET_OBJECT, IGET_BOOLEAN,
                 IGET_BYTE, IGET_CHAR, IGET_SHORT -> InstanceGet.of(ir);
            case IPUT, IPUT_WIDE, IPUT_OBJECT, IPUT_BOOLEAN,
                 IPUT_BYTE, IPUT_CHAR, IPUT_SHORT -> InstancePut.of(ir);
            case SGET, SGET_WIDE, SGET_OBJECT, SGET_BOOLEAN,
                 SGET_BYTE, SGET_CHAR, SGET_SHORT -> StaticGet.of(ir);
            case SPUT, SPUT_WIDE, SPUT_OBJECT, SPUT_BOOLEAN,
                 SPUT_BYTE, SPUT_CHAR, SPUT_SHORT -> StaticPut.of(ir);

            case INVOKE_VIRTUAL, INVOKE_SUPER, INVOKE_DIRECT,
                 INVOKE_STATIC, INVOKE_INTERFACE -> Invoke.of(ir);
            case INVOKE_VIRTUAL_RANGE, INVOKE_SUPER_RANGE, INVOKE_DIRECT_RANGE,
                 INVOKE_STATIC_RANGE, INVOKE_INTERFACE_RANGE -> Invoke.of(ir);
            case INVOKE_POLYMORPHIC, INVOKE_POLYMORPHIC_RANGE -> InvokePolymorphic.of(ir);
            case INVOKE_CUSTOM, INVOKE_CUSTOM_RANGE -> InvokeCustom.of(ir);

            case NEG_INT, NOT_INT, NEG_LONG, NOT_LONG,
                 NEG_FLOAT, NEG_DOUBLE -> UnaryOperator.of(ir);

            case INT_TO_LONG,
                 INT_TO_FLOAT,
                 INT_TO_DOUBLE,
                 LONG_TO_INT,
                 LONG_TO_FLOAT,
                 LONG_TO_DOUBLE,
                 FLOAT_TO_INT,
                 FLOAT_TO_LONG,
                 FLOAT_TO_DOUBLE,
                 DOUBLE_TO_INT,
                 DOUBLE_TO_LONG,
                 DOUBLE_TO_FLOAT,
                 INT_TO_BYTE,
                 INT_TO_CHAR,
                 INT_TO_SHORT -> Convert.of(ir);

            case ADD_INT,
                 SUB_INT,
                 MUL_INT,
                 DIV_INT,
                 REM_INT,
                 AND_INT,
                 OR_INT,
                 XOR_INT,
                 SHL_INT,
                 SHR_INT,
                 USHR_INT -> BinaryOperator.of(ir);

            case ADD_LONG,
                 SUB_LONG,
                 MUL_LONG,
                 DIV_LONG,
                 REM_LONG,
                 AND_LONG,
                 OR_LONG,
                 XOR_LONG,
                 SHL_LONG,
                 SHR_LONG,
                 USHR_LONG -> BinaryOperator.of(ir);

            case ADD_FLOAT,
                 SUB_FLOAT,
                 MUL_FLOAT,
                 DIV_FLOAT,
                 REM_FLOAT -> BinaryOperator.of(ir);

            case ADD_DOUBLE,
                 SUB_DOUBLE,
                 MUL_DOUBLE,
                 DIV_DOUBLE,
                 REM_DOUBLE -> BinaryOperator.of(ir);

            case ADD_INT_2ADDR,
                 SUB_INT_2ADDR,
                 MUL_INT_2ADDR,
                 DIV_INT_2ADDR,
                 REM_INT_2ADDR,
                 AND_INT_2ADDR,
                 OR_INT_2ADDR,
                 XOR_INT_2ADDR,
                 SHL_INT_2ADDR,
                 SHR_INT_2ADDR,
                 USHR_INT_2ADDR -> BinaryOperator.of(ir);

            case ADD_LONG_2ADDR,
                 SUB_LONG_2ADDR,
                 MUL_LONG_2ADDR,
                 DIV_LONG_2ADDR,
                 REM_LONG_2ADDR,
                 AND_LONG_2ADDR,
                 OR_LONG_2ADDR,
                 XOR_LONG_2ADDR,
                 SHL_LONG_2ADDR,
                 SHR_LONG_2ADDR,
                 USHR_LONG_2ADDR -> BinaryOperator.of(ir);

            case ADD_FLOAT_2ADDR,
                 SUB_FLOAT_2ADDR,
                 MUL_FLOAT_2ADDR,
                 DIV_FLOAT_2ADDR,
                 REM_FLOAT_2ADDR -> BinaryOperator.of(ir);

            case ADD_DOUBLE_2ADDR,
                 SUB_DOUBLE_2ADDR,
                 MUL_DOUBLE_2ADDR,
                 DIV_DOUBLE_2ADDR,
                 REM_DOUBLE_2ADDR -> BinaryOperator.of(ir);

            case ADD_INT_LIT16,
                 RSUB_INT,
                 MUL_INT_LIT16,
                 DIV_INT_LIT16,
                 REM_INT_LIT16,
                 AND_INT_LIT16,
                 OR_INT_LIT16,
                 XOR_INT_LIT16,
                 ADD_INT_LIT8,
                 RSUB_INT_LIT8,
                 MUL_INT_LIT8,
                 DIV_INT_LIT8,
                 REM_INT_LIT8,
                 AND_INT_LIT8,
                 OR_INT_LIT8,
                 XOR_INT_LIT8,
                 SHL_INT_LIT8,
                 SHR_INT_LIT8,
                 USHR_INT_LIT8 -> BinaryOperator.of(ir);
            default -> throw shouldNotReachHere();
        };
    }

    static InvokeKind invokeKind(Opcode opcode) {
        return switch (opcode) {
            case INVOKE_VIRTUAL, INVOKE_VIRTUAL_RANGE -> InvokeKind.VIRTUAL;
            case INVOKE_SUPER, INVOKE_SUPER_RANGE -> InvokeKind.SUPER;
            case INVOKE_DIRECT, INVOKE_DIRECT_RANGE -> InvokeKind.DIRECT;
            case INVOKE_STATIC, INVOKE_STATIC_RANGE -> InvokeKind.STATIC;
            case INVOKE_INTERFACE, INVOKE_INTERFACE_RANGE -> InvokeKind.INTERFACE;
            default -> throw shouldNotReachHere();
        };
    }

    static Condition intCondition(Opcode opcode) {
        return switch (opcode) {
            case IF_LT, IF_LTZ -> Condition.LT_INT;
            case IF_GE, IF_GEZ -> Condition.GE_INT;
            case IF_GT, IF_GTZ -> Condition.GT_INT;
            case IF_LE, IF_LEZ -> Condition.LE_INT;
            default -> throw shouldNotReachHere();
        };
    }

    static MonitorOp monitorOperation(Opcode opcode) {
        return switch (opcode) {
            case MONITOR_ENTER -> MonitorOp.ENTER;
            case MONITOR_EXIT -> MonitorOp.EXIT;
            default -> throw shouldNotReachHere();
        };
    }

    static Cnv conversion(Opcode opcode) {
        return switch (opcode) {
            case INT_TO_LONG -> Cnv.INT_TO_LONG;
            case INT_TO_FLOAT -> Cnv.INT_TO_FLOAT;
            case INT_TO_DOUBLE -> Cnv.INT_TO_DOUBLE;
            case LONG_TO_INT -> Cnv.LONG_TO_INT;
            case LONG_TO_FLOAT -> Cnv.LONG_TO_FLOAT;
            case LONG_TO_DOUBLE -> Cnv.LONG_TO_DOUBLE;
            case FLOAT_TO_INT -> Cnv.FLOAT_TO_INT;
            case FLOAT_TO_LONG -> Cnv.FLOAT_TO_LONG;
            case FLOAT_TO_DOUBLE -> Cnv.FLOAT_TO_DOUBLE;
            case DOUBLE_TO_INT -> Cnv.DOUBLE_TO_INT;
            case DOUBLE_TO_LONG -> Cnv.DOUBLE_TO_LONG;
            case DOUBLE_TO_FLOAT -> Cnv.DOUBLE_TO_FLOAT;
            case INT_TO_BYTE -> Cnv.INT_TO_BYTE;
            case INT_TO_CHAR -> Cnv.INT_TO_CHAR;
            case INT_TO_SHORT -> Cnv.INT_TO_SHORT;
            default -> throw shouldNotReachHere();
        };
    }

    static UnOp unop(Opcode opcode) {
        return switch (opcode) {
            case NEG_INT, NEG_LONG, NEG_FLOAT, NEG_DOUBLE -> UnOp.NEG;
            case NOT_INT, NOT_LONG -> UnOp.NOT;
            default -> throw shouldNotReachHere();
        };
    }

    static TypeKind unopType(Opcode opcode) {
        return switch (opcode) {
            case NEG_INT, NOT_INT -> TypeKind.I;
            case NEG_LONG, NOT_LONG -> TypeKind.J;
            case NEG_FLOAT -> TypeKind.F;
            case NEG_DOUBLE -> TypeKind.D;
            default -> throw shouldNotReachHere();
        };
    }

    static TypeKind binopType(Opcode opcode) {
        return switch (opcode) {
            case ADD_INT, SUB_INT, MUL_INT, DIV_INT, REM_INT,
                 AND_INT, OR_INT, XOR_INT, SHL_INT, SHR_INT, USHR_INT,
                 ADD_INT_2ADDR, SUB_INT_2ADDR, MUL_INT_2ADDR, DIV_INT_2ADDR,
                 REM_INT_2ADDR, AND_INT_2ADDR, OR_INT_2ADDR, XOR_INT_2ADDR,
                 SHL_INT_2ADDR, SHR_INT_2ADDR, USHR_INT_2ADDR,
                 ADD_INT_LIT16, RSUB_INT, MUL_INT_LIT16, DIV_INT_LIT16,
                 REM_INT_LIT16, AND_INT_LIT16, OR_INT_LIT16, XOR_INT_LIT16,
                 ADD_INT_LIT8, RSUB_INT_LIT8, MUL_INT_LIT8, DIV_INT_LIT8,
                 REM_INT_LIT8, AND_INT_LIT8, OR_INT_LIT8, XOR_INT_LIT8,
                 SHL_INT_LIT8, SHR_INT_LIT8, USHR_INT_LIT8 -> TypeKind.I;
            case ADD_LONG, SUB_LONG, MUL_LONG, DIV_LONG, REM_LONG,
                 AND_LONG, OR_LONG, XOR_LONG, SHL_LONG, SHR_LONG, USHR_LONG,
                 ADD_LONG_2ADDR, SUB_LONG_2ADDR, MUL_LONG_2ADDR,
                 DIV_LONG_2ADDR, REM_LONG_2ADDR, AND_LONG_2ADDR,
                 OR_LONG_2ADDR, XOR_LONG_2ADDR, SHL_LONG_2ADDR,
                 SHR_LONG_2ADDR, USHR_LONG_2ADDR -> TypeKind.J;
            case ADD_FLOAT, SUB_FLOAT, MUL_FLOAT, DIV_FLOAT, REM_FLOAT,
                 ADD_FLOAT_2ADDR, SUB_FLOAT_2ADDR, MUL_FLOAT_2ADDR,
                 DIV_FLOAT_2ADDR, REM_FLOAT_2ADDR -> TypeKind.F;
            case ADD_DOUBLE, SUB_DOUBLE, MUL_DOUBLE, DIV_DOUBLE, REM_DOUBLE,
                 ADD_DOUBLE_2ADDR, SUB_DOUBLE_2ADDR, MUL_DOUBLE_2ADDR,
                 DIV_DOUBLE_2ADDR, REM_DOUBLE_2ADDR -> TypeKind.D;
            default -> throw shouldNotReachHere();
        };
    }

    static TypeKind binopRightType(BinOp op, TypeKind type) {
        if (type == TypeKind.J) {
            return switch (op) {
                case SHL, SHR, USHR -> TypeKind.I;
                default -> TypeKind.J;
            };
        }
        return type;
    }

    static BinOp binop(Opcode op) {
        return switch (op) {
            case ADD_INT, ADD_INT_2ADDR, ADD_INT_LIT16, ADD_INT_LIT8,
                 ADD_LONG, ADD_LONG_2ADDR, ADD_FLOAT, ADD_FLOAT_2ADDR,
                 ADD_DOUBLE, ADD_DOUBLE_2ADDR -> BinOp.ADD;
            case RSUB_INT, RSUB_INT_LIT8, SUB_LONG, SUB_LONG_2ADDR,
                 SUB_FLOAT, SUB_FLOAT_2ADDR, SUB_DOUBLE, SUB_DOUBLE_2ADDR,
                 SUB_INT, SUB_INT_2ADDR -> BinOp.SUB;
            case MUL_INT, MUL_INT_2ADDR, MUL_INT_LIT16, MUL_INT_LIT8,
                 MUL_LONG, MUL_LONG_2ADDR, MUL_FLOAT, MUL_FLOAT_2ADDR,
                 MUL_DOUBLE, MUL_DOUBLE_2ADDR -> BinOp.MUL;
            case DIV_INT, DIV_INT_2ADDR, DIV_INT_LIT16, DIV_INT_LIT8,
                 DIV_LONG, DIV_LONG_2ADDR, DIV_FLOAT, DIV_FLOAT_2ADDR,
                 DIV_DOUBLE, DIV_DOUBLE_2ADDR -> BinOp.DIV;
            case REM_INT, REM_INT_2ADDR, REM_INT_LIT16, REM_INT_LIT8,
                 REM_LONG, REM_LONG_2ADDR, REM_FLOAT, REM_FLOAT_2ADDR,
                 REM_DOUBLE, REM_DOUBLE_2ADDR -> BinOp.REM;
            case AND_INT, AND_INT_2ADDR, AND_INT_LIT16, AND_INT_LIT8,
                 AND_LONG, AND_LONG_2ADDR -> BinOp.AND;
            case OR_INT, OR_INT_2ADDR, OR_INT_LIT16, OR_INT_LIT8,
                 OR_LONG, OR_LONG_2ADDR -> BinOp.OR;
            case XOR_INT, XOR_INT_2ADDR, XOR_INT_LIT16, XOR_INT_LIT8,
                 XOR_LONG, XOR_LONG_2ADDR -> BinOp.XOR;
            case SHL_INT, SHL_INT_2ADDR, SHL_INT_LIT8,
                 SHL_LONG, SHL_LONG_2ADDR -> BinOp.SHL;
            case SHR_INT, SHR_INT_2ADDR, SHR_INT_LIT8,
                 SHR_LONG, SHR_LONG_2ADDR -> BinOp.SHR;
            case USHR_INT, USHR_INT_2ADDR, USHR_INT_LIT8,
                 USHR_LONG, USHR_LONG_2ADDR -> BinOp.USHR;
            default -> throw shouldNotReachHere();
        };
    }

    static Condition conditionOf(boolean obj, boolean eq) {
        if (obj) {
            return eq ? Condition.EQ_OBJ : Condition.NE_OBJ;
        } else {
            return eq ? Condition.EQ_INT : Condition.NE_INT;
        }
    }
}
