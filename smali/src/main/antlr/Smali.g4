grammar Smali;

@header {
    package com.v7878.dex.smali.parser;

    import static com.v7878.dex.Format.*;
    import static com.v7878.dex.ReferenceType.*;
    import static com.v7878.dex.MethodHandleType.*;
    import static com.v7878.dex.DexConstants.*;

    import com.v7878.dex.immutable.value.*;
    import com.v7878.dex.immutable.debug.*;
    import com.v7878.dex.immutable.*;
    import com.v7878.dex.builder.*;
    import com.v7878.dex.*;
    import com.v7878.collections.*;

    import java.util.*;
}

options {
    superClass=SmaliParserBase;
}

// Whitespace and comments
WS
    : [ \t\r\n]+ -> skip
    ;

LINE_COMMENT
    : '#' ~[\r\n]* -> skip
    ;

// Directives
CLASS_DIRECTIVE: '.class';
SUPER_DIRECTIVE: '.super';
IMPLEMENTS_DIRECTIVE: '.implements';
SOURCE_DIRECTIVE: '.source';
FIELD_DIRECTIVE: '.field';
END_FIELD_DIRECTIVE: '.end field';
SUBANNOTATION_DIRECTIVE: '.subannotation';
END_SUBANNOTATION_DIRECTIVE: '.end subannotation';
ANNOTATION_DIRECTIVE: '.annotation';
END_ANNOTATION_DIRECTIVE: '.end annotation';
ENUM_DIRECTIVE: '.enum';
METHOD_DIRECTIVE: '.method';
END_METHOD_DIRECTIVE: '.end method';
REGISTERS_DIRECTIVE: '.registers';
LOCALS_DIRECTIVE: '.locals';
ARRAY_DATA_DIRECTIVE: '.array-data';
END_ARRAY_DATA_DIRECTIVE: '.end array-data';
PACKED_SWITCH_DIRECTIVE: '.packed-switch';
END_PACKED_SWITCH_DIRECTIVE: '.end packed-switch';
SPARSE_SWITCH_DIRECTIVE: '.sparse-switch';
END_SPARSE_SWITCH_DIRECTIVE: '.end sparse-switch';
CATCH_DIRECTIVE: '.catch';
CATCHALL_DIRECTIVE: '.catchall';
LINE_DIRECTIVE: '.line';
PARAMETER_DIRECTIVE: '.param';
END_PARAMETER_DIRECTIVE: '.end param';
LOCAL_DIRECTIVE: '.local';
END_LOCAL_DIRECTIVE: '.end local';
RESTART_LOCAL_DIRECTIVE: '.restart local';
PROLOGUE_DIRECTIVE: '.prologue';
EPILOGUE_DIRECTIVE: '.epilogue';

// Separators
LPAREN: '(';
RPAREN: ')';

LBRACE: '{';
RBRACE: '}';

ASSIGN: '=';
COLON: ':';
COMMA: ',';
ARROW: '->';
DOTDOT: '..';
AT: '@';

// Fragments
fragment HexDigit: [0-9a-fA-F];

fragment EscapeSequence
    : '\\' [btnfr"'\\]
    | '\\u'+ HexDigit HexDigit HexDigit HexDigit
    ;

fragment Char
    : (~["'\\\r\n] | EscapeSequence)
    ;

CHAR_LITERAL
    : '\'' ('"' | Char) '\''
    ;

STRING_LITERAL
    : '"' ('\'' | Char)* '"'
    ;

// This can only be a float and not an identifier, due to the decimal point
fragment DecExponent
    : [eE] '-'? [0-9]+
    ;

fragment Float1
    : '-'? [0-9]+ '.' [0-9]* DecExponent?
    ;

fragment Float2
    : '-'? '.' [0-9]+ DecExponent?
    ;

fragment BinExponent
    : [pP] '-'? [0-9]+
    ;

fragment Float3
    : '-'? '0' [xX] HexDigit+ '.' HexDigit* BinExponent
    ;

fragment Float4
    : '-'? '0' [xX] '.' HexDigit+ BinExponent
    ;

fragment Float
    : Float1
    | Float2
    | Float3
    | Float4
    ;

FLOAT_LITERAL
    : Float [fF]
    ;

DOUBLE_LITERAL
    : Float [dD]?
    ;

INLINE_INDEX
    : 'inline' AT '0' [xX] HexDigit+
    ;

VTABLE_INDEX
    : 'vtable' AT '0' [xX] HexDigit+
    ;

FIELD_OFFSET
    : 'field' AT '0' [xX] HexDigit+
    ;

// https://source.android.com/docs/core/runtime/dex-format#simplename
fragment SimpleChar
    : [A-Z]
    | [a-z]
    | [0-9]
    // | ' ' // since DEX version 040
    | '$'
    | '-'
    | '_'
    | '\u{a0}' // since DEX version 040
    | [\u{a1}-\u{1fff}]
    | [\u{2000}-\u{200a}] // since DEX version 040
    | [\u{2010}-\u{2027}]
    | '\u{202f}' // since DEX version 040
    | [\u{2030}-\u{d7ff}]
    | [\u{e000}-\u{ffef}]
    | [\u{10000}-\u{10ffff}]
    ;

fragment RawSimpleName
    : SimpleChar+
    ;

fragment QuotedSimpleName
    : '`' (' ' | SimpleChar)+ '`'
    ;

fragment SimpleName
    : RawSimpleName
    | QuotedSimpleName
    ;

RAW_SIMPLE_NAME: RawSimpleName;

QUOTED_SIMPLE_NAME: QuotedSimpleName;

INIT_NAME
    : '<init>'
    | '<clinit>'
    ;

INSTRUCTION_NAME
    : RawSimpleName '/' RawSimpleName
    ;

CLASS_NAME
    : 'L' (SimpleName '/')* SimpleName ';'
    ;

fragment PrimitiveChar: [ZBSCIFJD];

fragment PrimitiveCharOrVoid
    : 'V'
    | PrimitiveChar
    ;

ARRAY_DESCRIPTOR
    : '['+ (PrimitiveChar | CLASS_NAME)
    ;

// Note: multiple primitive types can be parsed as
// a single token. A full analysis will occur later
UNCHECKED_METHOD_PROTO
    : LPAREN (PrimitiveChar | CLASS_NAME | ARRAY_DESCRIPTOR)* RPAREN
    (PrimitiveCharOrVoid | CLASS_NAME | ARRAY_DESCRIPTOR)
    ;

// For some reason, antlr thinks the first parser rule is the entry point,
// and that this rule can't have a returns block. This is ugly
eof: EOF;

full_dex_file
    : dex_file eof
    ;

full_class_def
    : class_def eof
    ;

full_annotation
    : annotation eof
    ;

full_field
    : field eof
    ;

full_method
    : method eof
    ;

simple_name returns[String value]
    : val=RAW_SIMPLE_NAME { $value = $val.text; }
    | val=QUOTED_SIMPLE_NAME { $value = LiteralUtils.unquote($val.text); }
    ;

member_name returns[String value]
    : simple_name { $value = $simple_name.value; }
    | val=INIT_NAME { $value = $val.text; }
    ;

class_descriptor returns[TypeId value]
    : {($value = getClassId()) != null}? CLASS_NAME
    ;

type_descriptor returns[TypeId value]
    : {($value = getTypeId()) != null}?
    (RAW_SIMPLE_NAME | CLASS_NAME | ARRAY_DESCRIPTOR)
    ;

reference_type_descriptor returns[TypeId value]
    : {($value = getRefTypeId()) != null}?
    (CLASS_NAME | ARRAY_DESCRIPTOR)
    ;

nonvoid_type_descriptor returns[TypeId value]
    : {($value = getNonVoidTypeId()) != null}?
    (RAW_SIMPLE_NAME | CLASS_NAME | ARRAY_DESCRIPTOR)
    ;

literal returns[EncodedValue value]
    : int_literal { $value = EncodedInt.of($int_literal.value); }
    | long_literal { $value = EncodedLong.of($long_literal.value); }
    | short_literal { $value = EncodedShort.of($short_literal.value); }
    | byte_literal { $value = EncodedByte.of($byte_literal.value); }
    | float_literal { $value = EncodedFloat.of($float_literal.value); }
    | double_literal { $value = EncodedDouble.of($double_literal.value); }
    | char_literal { $value = EncodedChar.of($char_literal.value); }
    | string_literal { $value = EncodedString.of($string_literal.value); }
    | bool_literal { $value = EncodedBoolean.of($bool_literal.value); }
    | null_literal { $value = EncodedNull.INSTANCE; }
    | array_literal { $value = EncodedArray.raw($array_literal.value); }
    | subannotation { $value = $subannotation.value; }
    | type_descriptor { $value = EncodedType.of($type_descriptor.value); }
    | field_reference { $value = EncodedField.of($field_reference.value); }
    | enum_literal { $value = EncodedEnum.of($enum_literal.value); }
    | method_reference { $value = EncodedMethod.of($method_reference.value); }
    | method_handle_reference { $value = EncodedMethodHandle.of($method_handle_reference.value); }
    | method_prototype { $value = EncodedMethodType.of($method_prototype.value); }
    ;

integral_literal returns[int value]
    : int_literal { $value = $int_literal.value; }
    | long_literal { $value = Math.toIntExact($long_literal.value); }
    | short_literal { $value = $short_literal.value; }
    | byte_literal { $value = $byte_literal.value; }
    | char_literal { $value = $char_literal.value; }
    ;

fixed_32bit_literal returns[int value]
    : integral_literal { $value = $integral_literal.value; }
    | float_literal { $value = Float.floatToRawIntBits($float_literal.value); }
    | bool_literal { $value = $bool_literal.value ? 1 : 0; }
    ;

fixed_64bit_literal returns[long value]
    : long_literal { $value = $long_literal.value; }
    | double_literal { $value = Double.doubleToRawLongBits($double_literal.value); }
    // long_literal case was above
    | fixed_32bit_literal { $value = $fixed_32bit_literal.value; }
    ;

char_literal returns[char value]
    : val=CHAR_LITERAL
    { $value = LiteralUtils.parseChar($val.text); }
    ;

string_literal returns[String value]
    : val=STRING_LITERAL
    { $value = LiteralUtils.parseString($val.text); }
    ;

int_literal returns[int value]
    : {isInteger()}? val=RAW_SIMPLE_NAME
    { $value = LiteralUtils.parseInt($val.text); }
    ;

long_literal returns[long value]
    : {isLong()}? val=RAW_SIMPLE_NAME
    { $value = LiteralUtils.parseLong($val.text); }
    ;

short_literal returns[short value]
    : {isShort()}? val=RAW_SIMPLE_NAME
    { $value = LiteralUtils.parseShort($val.text); }
    ;

byte_literal returns[byte value]
    : {isByte()}? val=RAW_SIMPLE_NAME
    { $value = LiteralUtils.parseByte($val.text); }
    ;

float_literal returns[float value]
    : ({isFloat()}? val=RAW_SIMPLE_NAME
    | /* checked */ val=FLOAT_LITERAL)
    { $value = LiteralUtils.parseFloat($val.text); }
    ;

double_literal returns[double value]
    : ({isDouble()}? val=RAW_SIMPLE_NAME
    | /* checked */ val=DOUBLE_LITERAL)
    { $value = LiteralUtils.parseDouble($val.text); }
    ;

null_literal
    : {isNull()}? RAW_SIMPLE_NAME
    ;

bool_literal returns[boolean value]
    : {isBool()}? val=RAW_SIMPLE_NAME
    { $value = LiteralUtils.parseBool($val.text); }
    ;

array_literal returns[List<EncodedValue> value]
    @init { $value = new ArrayList<>(); }
    @after { $value = Collections.unmodifiableList($value); }
    : LBRACE (literal { $value.add($literal.value); }
    (COMMA literal { $value.add($literal.value); })* | )
    RBRACE
    ;

annotation_data
    returns [TypeId type, IndexedSet<AnnotationElement> elements]
    @init { $elements = new ArrayIndexedSet<>(); }
    : class_descriptor { $type = $class_descriptor.value; }
    (annotation_element { add($elements, $annotation_element.value); })*
    ;

annotation returns[Annotation value]
    : ANNOTATION_DIRECTIVE annotation_visibility annotation_data
    { $value = Annotation.raw($annotation_visibility.value,
    $annotation_data.type, $annotation_data.elements); }
    END_ANNOTATION_DIRECTIVE
    ;

subannotation returns[EncodedAnnotation value]
    : SUBANNOTATION_DIRECTIVE annotation_data
    { $value = EncodedAnnotation.raw($annotation_data.type, $annotation_data.elements); }
    END_SUBANNOTATION_DIRECTIVE
    ;

annotation_element returns[AnnotationElement value]
    : simple_name ASSIGN literal
    { $value = AnnotationElement.of($simple_name.value, $literal.value); }
    ;

annotation_visibility returns[AnnotationVisibility value]
    : {isAnnotationVisibility()}? val=RAW_SIMPLE_NAME
    { $value = AnnotationVisibility.of($val.text); }
    ;

method_prototype returns[ProtoId value]
    : whole=UNCHECKED_METHOD_PROTO
    { $value = parseProto($whole.text); }
    ;

method_reference returns[MethodId value]
    @init { TypeId declaring_class = null; }
    : (
        (ref=reference_type_descriptor ARROW) { declaring_class = $ref.value; }
        | {
            if(getInvokingContext(RULE_class_def) == null) {
                throw new IllegalArgumentException(
                    "short-form member reference requires an enclosing class");
            }
            declaring_class = $class_def::type;
        }
    )
    name=member_name proto=method_prototype
    { $value = MethodId.of(declaring_class, $name.value, $proto.value); }
    ;

field_reference returns[FieldId value]
    @init { TypeId declaring_class = null; }
    : (
        (ref=reference_type_descriptor ARROW) { declaring_class = $ref.value; }
        | {
            if(getInvokingContext(RULE_class_def) == null) {
                throw new IllegalArgumentException(
                    "short-form member reference requires an enclosing class");
            }
            declaring_class = $class_def::type;
        }
    )
    name=member_name COLON type=nonvoid_type_descriptor
    { $value = FieldId.of(declaring_class, $name.value, $type.value); }
    ;

enum_literal returns[FieldId value]
    : ENUM_DIRECTIVE field_reference
    { $value = $field_reference.value; }
    ;

method_handle_type_field returns[MethodHandleType value]
    : {isMethodHandleTypeField()}? val=RAW_SIMPLE_NAME
    { $value = MethodHandleType.of($val.text); }
    ;

method_handle_type_method returns[MethodHandleType value]
    : {isMethodHandleTypeMethod()}? val=RAW_SIMPLE_NAME
    { $value = MethodHandleType.of($val.text); }
    ;

method_handle_reference returns[MethodHandleId value]
    : ftype=method_handle_type_field AT fid=field_reference
    { $value = MethodHandleId.of($ftype.value, $fid.value); }
    | mtype=method_handle_type_method AT mid=method_reference
    { $value = MethodHandleId.of($mtype.value, $mid.value); }
    ;

call_site_reference returns[CallSiteId value]
    @init{
        String name;
        MethodHandleId method_handle;
        String method_name;
        ProtoId method_proto;
        var arguments = new ArrayList<EncodedValue>();
    }
    @after{
        $value = CallSiteId.raw(
            name, method_handle, method_name, method_proto,
            Collections.unmodifiableList(arguments)
        );
    }
    : simple_name { name = $simple_name.value; }
    LPAREN string_literal { method_name = $string_literal.value; }
    COMMA method_prototype  { method_proto = $method_prototype.value; }
    (COMMA literal { arguments.add($literal.value); })*
    RPAREN AT method_reference {
        method_handle = MethodHandleId.of(INVOKE_STATIC, $method_reference.value);
    }
    ;

class_def_reference returns[TypeId value]
    : AT class_descriptor { $value = $class_descriptor.value; }
    ;

class_spec returns[TypeId type, int access_flags]
    : CLASS_DIRECTIVE
    access_list { $access_flags = $access_list.access_flags; }
    class_descriptor { $type = $class_descriptor.value; }
    ;

super_spec returns[TypeId value]
    : SUPER_DIRECTIVE class_descriptor
    { $value = $class_descriptor.value; }
    ;

implements_spec returns[TypeId value]
    : IMPLEMENTS_DIRECTIVE class_descriptor
    { $value = $class_descriptor.value; }
    ;

source_spec returns[String value]
    : SOURCE_DIRECTIVE string_literal
    { $value = $string_literal.value; }
    ;

access_spec returns[int value]
    : {isAccessFlag()}? val=RAW_SIMPLE_NAME
    { $value = AccessFlag.of($val.text).value(); }
    ;

access_list returns[int access_flags]
    : (access_spec { $access_flags |= $access_spec.value; })*
    ;

restriction_spec returns[int value]
    : {isRestrictionFlag()}? flag=RAW_SIMPLE_NAME
    { $value = HiddenApiFlags.valueOfName($flag.text); }
    ;

access_or_restriction_list returns[int access_flags, int restrictions]
    @init{ boolean hasList = false; }
    : (access_spec { $access_flags |= $access_spec.value; }
    | restriction_spec {
        int flag = $restriction_spec.value;
        if (flag <= HIDDENAPI_LIST_MASK) {
            if (hasList) {
                throw new IllegalArgumentException("Multiple hidden API lists");
            }
            hasList = true;
        }
        $restrictions |= flag;
    }
    )*
    ;

field returns[FieldDef value]
    @init{
        String name;
        TypeId type;
        int access_flags;
        int restrictions;
        EncodedValue initial_value = null;
        var annotations = new ArrayIndexedSet<Annotation>();
    }
    @after {
        $value = FieldDef.raw(
            name, type, access_flags,
            restrictions, initial_value,
            annotations.freeze()
        );
    }
    : FIELD_DIRECTIVE
    flags=access_or_restriction_list {
        access_flags = $flags.access_flags;
        restrictions = $flags.restrictions;
    }
    member_name { name = $member_name.value; }
    COLON type=nonvoid_type_descriptor { type = $type.value; }
    (ASSIGN literal { initial_value = $literal.value; })?
    // Annotations before .end field belong to the field;
    // otherwise they are class annotations
    ((annotation { add(annotations, $annotation.value); })*
    END_FIELD_DIRECTIVE)?
    ;

method returns[MethodDef value]
    @init{
        String name;
        ProtoId proto;
        int args;
        int access_flags;
        int restrictions;
        MethodImplementation impl;
        List<Parameter> parameters;
        var annotations = new ArrayIndexedSet<Annotation>();
    }
    @after{
        $value = MethodDef.raw(
            name, proto.getReturnType(), parameters,
            access_flags, restrictions, impl,
            annotations.freeze()
        );
    }
    : METHOD_DIRECTIVE
    flags=access_or_restriction_list {
        access_flags = $flags.access_flags;
        restrictions = $flags.restrictions;
    }
    member_name { name = $member_name.value; }
    method_prototype {
        proto = $method_prototype.value;
        args = proto.countInputRegisters();
        // Add 'this' reg
        args += (access_flags & ACC_STATIC) == 0 ? 1 : 0;
    }
    method_body[proto, args, (access_flags & (ACC_ABSTRACT | ACC_NATIVE)) != 0, annotations] {
        impl = $method_body.value;
        parameters = $method_body.parameters;
    }
    END_METHOD_DIRECTIVE
    ;

method_body[ProtoId proto, int args, boolean bodiless, IndexedSet<Annotation> method_annotations]
    returns[
        MethodImplementation value,
        List<Parameter> parameters
    ]
    locals[IContext context]
    @init{
        var parameter_names = new IntMap<String>();
        var parameter_annotations = new IntMap<IndexedSet<Annotation>>();
    }
    @after{
        if ($context != null) {
            $context.actions().forEach(Runnable::run);
            $value = $context.ib().finish();
        }
        int total = $context == null ? $args : $context.ib().registers();
        $parameters = mergeParameters(total, $proto,
            parameter_names.freeze(), parameter_annotations.freeze());
    }
    : (
    ({$context == null}? regs=registers_directive[$args] {
        var ib = CodeBuilder.newInstance($regs.value, $args);
        $context = new IContext(ib, new ArrayList<>());
    })
    | ({$context != null}?
        ( instruction[$context]
        | label_directive[$context.ib()]
        | debug_directive[$context.ib()]
        | catch_directive[$context.ib()]
        | catchall_directive[$context.ib()]
        )
    )
    | {$bodiless || $context != null}?
        parameter_directive[$context == null ? null : $context.ib(), parameter_names, parameter_annotations]
    | annotation { add($method_annotations, $annotation.value); }
    )*
    ;

registers_directive[int args] returns[int value]
    : ( REGISTERS_DIRECTIVE count=integral_literal
    { $value = $count.value; }
    | LOCALS_DIRECTIVE count=integral_literal
    { $value = $count.value + $args; }
    )
    ;

register[CodeBuilder ib] returns[int value]
    : {isRegister()}? val=RAW_SIMPLE_NAME
    { $value = CodeUtils.parseRegister($ib, $val.text); }
    ;

parameter_directive[
        CodeBuilder ib, IntMap<String> parameter_names,
        IntMap<IndexedSet<Annotation>> parameter_annotations
    ]
    @init{ int p; IndexedSet<Annotation> annotations; }
    : PARAMETER_DIRECTIVE {isRegister()}? reg=RAW_SIMPLE_NAME {
        String text = $reg.text;
        if ($ib != null) {
            p = CodeUtils.parseRegister($ib, text);
        } else {
            if (text.charAt(0) != 'p') {
                throw new IllegalArgumentException("Expected a parameter register: " + text);
            }
            p = Integer.parseUnsignedInt(text, 1, text.length(), 10);
        }
        annotations = $parameter_annotations.computeIfAbsent(p, key -> new ArrayIndexedSet<>());
    }
    (COMMA name=string_literal {
        String previous = $parameter_names.putIfAbsent(p, $name.value);
        if (previous != null && !previous.equals($name.value)) {
            throw new IllegalArgumentException("Conflicting parameter names at register " + p);
        }
    })?
    // Annotations before .end param belong to the parameter;
    // otherwise they are method annotations
    ((annotation { add(annotations, $annotation.value); })* END_PARAMETER_DIRECTIVE)?
    ;
label returns[String value]
    : COLON simple_name { $value = $simple_name.value; }
    ;

label_directive[CodeBuilder ib]
    : label { $ib.label($label.value); }
    ;

// A primitive, array or non-throwable reference type is legal here:
// ART verifies such a handler unless it executes move-exception.
catch_directive[CodeBuilder ib]
    : CATCH_DIRECTIVE ex=nonvoid_type_descriptor
    LBRACE from=label DOTDOT to=label RBRACE handler=label
    { $ib.try_catch($from.value, $to.value, $ex.value, $handler.value); }
    ;

catchall_directive[CodeBuilder ib]
    : CATCHALL_DIRECTIVE
    LBRACE from=label DOTDOT to=label RBRACE handler=label
    { $ib.try_catch_all($from.value, $to.value, $handler.value); }
    ;

debug_directive[CodeBuilder ib]
    : line_directive[$ib]
    | local_directive[$ib]
    | end_local_directive[$ib]
    | restart_local_directive[$ib]
    | prologue_directive[$ib]
    | epilogue_directive[$ib]
    | source_directive[$ib]
    ;

line_directive[CodeBuilder ib]
    : LINE_DIRECTIVE line=integral_literal
    { $ib.line($line.value); }
    ;

// The type is required; V denotes a null type
local_directive[CodeBuilder ib]
    @init{
        int reg; String name = null;
        TypeId type = null; String signature = null;
    }
    : LOCAL_DIRECTIVE register[$ib] { reg = $register.value; }
    (COMMA (null_literal | (name=string_literal { name=$name.value; }))
    COLON (t=type_descriptor { type = $t.value.isVoid() ? null : $t.value; })
    (COMMA s=string_literal { signature = $s.value; })?)?
    { $ib.local(reg, name, type, signature); }
    ;

end_local_directive[CodeBuilder ib]
    : END_LOCAL_DIRECTIVE register[$ib]
    { $ib.end_local($register.value); }
    ;

restart_local_directive[CodeBuilder ib]
    : RESTART_LOCAL_DIRECTIVE register[$ib]
    { $ib.restart_local($register.value); }
    ;

prologue_directive[CodeBuilder ib]
    : PROLOGUE_DIRECTIVE
    { $ib.prologue(); }
    ;

epilogue_directive[CodeBuilder ib]
    : EPILOGUE_DIRECTIVE
    { $ib.epilogue(); }
    ;

source_directive[CodeBuilder ib]
    @init{ String name = null; }
    : SOURCE_DIRECTIVE (name=string_literal { name = $name.value; })?
    { $ib.source(name); }
    ;
class_def
    returns[ClassDef value]
    locals[TypeId type, TypeId superclass, String source]
    @init {
        int access_flags;
        // keep the declaration order, drop repeated .implements directives
        var interfaces = new LinkedHashSet<TypeId>();
        var fields = new ArrayIndexedSet<FieldDef>();
        var methods = new ArrayIndexedSet<MethodDef>();
        var annotations = new ArrayIndexedSet<Annotation>();
    }
    @after {
        $value = ClassDef.raw(
            $type, access_flags, $superclass,
            List.copyOf(interfaces),
            $source,
            fields.freeze(),
            methods.freeze(),
            annotations.freeze()
        );
    }
    : class_spec {
        $type = $class_spec.type;
        access_flags = $class_spec.access_flags;
    }
    (
    { $superclass == null }? super_spec {
        $superclass = $super_spec.value;
    }
    | { $source == null }? source_spec {
          $source = $source_spec.value;
      }
    | implements_spec { interfaces.add($implements_spec.value); }
    | annotation { add(annotations, $annotation.value); }
    | method { add(methods, $method.value); }
    | field { add(fields, $field.value); }
    )*
    ;

dex_file returns[Dex value]
    @init { var classes = new ArrayList<ClassDef>(); }
    @after { $value = Dex.raw(Collections.unmodifiableList(classes)); }
    : (class_def { classes.add($class_def.value); })+
    ;

instruction_name
    : RAW_SIMPLE_NAME
    | INSTRUCTION_NAME
    ;

instruction[IContext context] locals[Opcode op]
    : opname=instruction_name { $op = opcode($opname.text); }
    ( {$op.format() == Format10t}? args_format10t[$context, $op]
    | {$op.format() == Format10x}? args_format10x[$context, $op]
    | {$op.format() == Format11n}? args_format11n[$context, $op]
    | {$op.format() == Format11p}? args_format11p[$context, $op]
    | {$op.format() == Format11x}? args_format11x[$context, $op]
    | {$op.format() == Format12x}? args_format12x[$context, $op]
    | {$op.format() == Format20bc}? args_format20bc[$context, $op]
    | {$op.format() == Format20t}? args_format20t[$context, $op]
    | {$op.format() == Format20t_24}? args_format20t_24[$context, $op]
    | {$op.format() == Format21c}? args_format21c[$context, $op]
    | {$op.format() == Format21ih}? args_format21ih[$context, $op]
    | {$op.format() == Format21lh}? args_format21lh[$context, $op]
    | {$op.format() == Format21s}? args_format21s[$context, $op]
    | {$op.format() == Format21t}? args_format21t[$context, $op]
    | {$op.format() == Format22b}? args_format22b[$context, $op]
    | {$op.format() == Format22c}? args_format22c[$context, $op]
    | {$op.format() == Format22s}? args_format22s[$context, $op]
    | {$op.format() == Format22t}? args_format22t[$context, $op]
    | {$op.format() == Format22x}? args_format22x[$context, $op]
    | {$op.format() == Format23x}? args_format23x[$context, $op]
    | {$op.format() == Format25x}? args_format25x[$context, $op]
    | {$op.format() == Format30t}? args_format30t[$context, $op]
    | {$op.format() == Format31c}? args_format31c[$context, $op]
    | {$op.format() == Format31i}? args_format31i[$context, $op]
    | {$op.format() == Format31t}? args_format31t[$context, $op]
    | {$op.format() == Format32x}? args_format32x[$context, $op]
    | {$op.format() == Format34c}? args_format34c[$context, $op]
    | {$op.format() == Format35c}? args_format35c[$context, $op]
    | {$op.format() == Format3rc}? args_format3rc[$context, $op]
    | {$op.format() == Format40sc}? args_format40sc[$context, $op]
    | {$op.format() == Format41c}? args_format41c[$context, $op]
    | {$op.format() == Format45cc}? args_format45cc[$context, $op]
    | {$op.format() == Format4rcc}? args_format4rcc[$context, $op]
    | {$op.format() == Format51l}? args_format51l[$context, $op]
    | {$op.format() == Format52c}? args_format52c[$context, $op]
    | {$op.format() == Format5rc}? args_format5rc[$context, $op]
    | {$op.format() == FormatRaw10x}? args_format_raw_0x[$context, $op]
    | {$op.format() == FormatRaw10c}? args_format_raw_0c[$context, $op]
    | {$op.format() == FormatRaw20c}? args_format_raw_0c[$context, $op]
    | {$op.format() == FormatRaw10tt}? args_format_raw_0tt[$context, $op]
    | {$op.format() == FormatRaw20tt}? args_format_raw_0tt[$context, $op]
    | {$op.format() == FormatWrapper20x}? args_format_raw_0x[$context, $op]
    | {$op.format() == FormatWrapper40ci}? args_format_raw_0c[$context, $op]
    | {$op.format() == FormatWrapper50tt}? args_format_raw_0tt[$context, $op]
    )
    | insn_array_data[$context.ib()]
    | insn_packed_switch[$context.ib()]
    | insn_sparse_switch[$context.ib()]
    ;

// raw indexes
inline_index returns[int value]
    : i=INLINE_INDEX { $value = LiteralUtils.parseInlineIndex($i.text); }
    ;

vtable_index returns[int value]
    : i=VTABLE_INDEX { $value = LiteralUtils.parseVTableIndex($i.text); }
    ;

field_offset returns[int value]
    : i=FIELD_OFFSET { $value = LiteralUtils.parseFieldOffset($i.text); }
    ;

reference[Opcode op, int index] returns[Object value] locals[ReferenceType type]
    @init{ $type = $op.referenceType($index); }
    : {$type == STRING}? s=string_literal { $value = $s.value; }
    | {$type == TYPE}? t=type_descriptor { $value = $t.value; }
    | {$type == FIELD}? f=field_reference { $value = $f.value; }
    | {$type == METHOD}? m=method_reference { $value = $m.value; }
    | {$type == PROTO}? mp=method_prototype { $value = $mp.value; }
    | {$type == CLASS_DEF}? cd=class_def_reference { $value = $cd.value; }
    | {$type == CALLSITE}? cs=call_site_reference { $value = $cs.value; }
    | {$type == METHOD_HANDLE}? mh=method_handle_reference { $value = $mh.value; }
    | {$type == RAW_INDEX}?
    ( ii=inline_index { $value = $ii.value; }
    | vi=vtable_index { $value = $vi.value; }
    | fo=field_offset { $value = $fo.value; }
    )
    ;

verification_error returns[VerificationError value]
    : {isVerificationError()}? val=RAW_SIMPLE_NAME
    { $value = VerificationError.of($val.text); }
    ;

verification_error_reference returns[ReferenceType type, Object value]
    : f=field_reference { $type = FIELD; $value = $f.value; }
    | m=method_reference { $type = METHOD; $value = $m.value; }
    | t=type_descriptor { $type = TYPE; $value = $t.value; }
    ;

raw_reference returns[ReferenceType type, Object value]
    : s=string_literal { $type = STRING; $value = $s.value; }
    | f=field_reference { $type = FIELD; $value = $f.value; }
    | m=method_reference { $type = METHOD; $value = $m.value; }
    | mp=method_prototype { $type = PROTO; $value = $mp.value; }
    | cs=call_site_reference { $type = CALLSITE; $value = $cs.value; }
    | mh=method_handle_reference { $type = METHOD_HANDLE; $value = $mh.value; }
    | cd=class_def_reference { $type = CLASS_DEF; $value = $cd.value; }
    | t=type_descriptor { $type = TYPE; $value = $t.value; }
    | ii=inline_index { $type = RAW_INDEX; $value = $ii.value; }
    | vi=vtable_index { $type = RAW_INDEX; $value = $vi.value; }
    | fo=field_offset { $type = RAW_INDEX; $value = $fo.value; }
    ;

register_list[CodeBuilder ib] returns[int[] value]
    : (regs+=register[$ib] (COMMA regs+=register[$ib])*)?
    { $value = $regs.stream().mapToInt(r -> r.value).toArray(); }
    ;

register_range[CodeBuilder ib] returns[int start, int count]
    : (register[$ib] { $start = $register.value; }
         ((DOTDOT register[$ib] { $count = $register.value - $start + 1; })
         | { $count = 1; }
         )
    )
    | { $start = $count = 0; }
    ;

args_format10t[IContext context, Opcode op] returns[String target]
    : label { $target = $label.value; }
    {
        if(!CodeUtils.instruction($context, $op, $ctx))
            $context.ib().f10t($op, $target);
    }
    ;

args_format10x[IContext context, Opcode op]
    : // nothing
    {
        if(!CodeUtils.instruction($context, $op, $ctx))
            $context.ib().f10x($op);
    }
    ;

args_format11n[IContext context, Opcode op] returns[int reg, int lit]
    : register[$context.ib()] { $reg = $register.value; }
    COMMA integral_literal { $lit = $integral_literal.value; }
    {
        if(!CodeUtils.instruction($context, $op, $ctx))
            $context.ib().f11n($op, $reg, $lit);
    }
    ;

args_format11p[IContext context, Opcode op] returns[int reg, int index]
    // Note: index must be in range [0, 15]
    : register[$context.ib()] { $reg = $register.value; }
    LBRACE int_literal { $index = $int_literal.value; } RBRACE
    {
        if(!CodeUtils.instruction($context, $op, $ctx))
            $context.ib().f11p($op, $reg, $index);
    }
    ;

args_format11x[IContext context, Opcode op] returns[int reg]
    : register[$context.ib()] { $reg = $register.value; }
    {
        if(!CodeUtils.instruction($context, $op, $ctx))
            $context.ib().f11x($op, $reg);
    }
    ;

args_format12x[IContext context, Opcode op] returns[int reg1, int reg2]
    : r1=register[$context.ib()] { $reg1 = $r1.value; }
    COMMA r2=register[$context.ib()] { $reg2 = $r2.value; }
    {
        if(!CodeUtils.instruction($context, $op, $ctx))
            $context.ib().f12x($op, $reg1, $reg2);
    }
    ;

args_format20bc[IContext context, Opcode op]
    returns[VerificationError error, ReferenceType type, Object ref]
    : err=verification_error { $error = $err.value; }
    COMMA vref=verification_error_reference
    {
        $type = $vref.type;
        $ref = $vref.value;
    }
    {
        if(!CodeUtils.instruction($context, $op, $ctx))
            $context.ib().f20bc($op, $error, $type, $ref);
    }
    ;

args_format20t[IContext context, Opcode op] returns[String target]
    : label { $target = $label.value; }
    {
        if(!CodeUtils.instruction($context, $op, $ctx))
            $context.ib().f20t($op, $target);
    }
    ;

args_format20t_24[IContext context, Opcode op] returns[String target]
    : label { $target = $label.value; }
    {
        if(!CodeUtils.instruction($context, $op, $ctx))
            $context.ib().f20t_24($op, $target);
    }
    ;

args_format21c[IContext context, Opcode op] returns[int reg, Object ref]
    : register[$context.ib()] { $reg = $register.value; }
    COMMA reference[$op, 0] { $ref = $reference.value; }
    {
        if(!CodeUtils.instruction($context, $op, $ctx))
            $context.ib().f21c($op, $reg, $ref);
    }
    ;

args_format21ih[IContext context, Opcode op] returns[int reg, int lit]
    : register[$context.ib()] { $reg = $register.value; }
    COMMA l32=fixed_32bit_literal { $lit = $l32.value; }
    {
        if(!CodeUtils.instruction($context, $op, $ctx))
            $context.ib().f21ih($op, $reg, $lit);
    }
    ;

args_format21lh[IContext context, Opcode op] returns[int reg, long lit]
    : register[$context.ib()] { $reg = $register.value; }
    COMMA l64=fixed_64bit_literal { $lit = $l64.value; }
    {
        if(!CodeUtils.instruction($context, $op, $ctx))
            $context.ib().f21lh($op, $reg, $lit);
    }
    ;

args_format21s[IContext context, Opcode op] returns[int reg, int lit]
    : register[$context.ib()] { $reg = $register.value; }
    COMMA integral_literal { $lit = $integral_literal.value; }
    {
        if(!CodeUtils.instruction($context, $op, $ctx))
            $context.ib().f21s($op, $reg, $lit);
    }
    ;

args_format21t[IContext context, Opcode op] returns[int reg, String target]
    : register[$context.ib()] { $reg = $register.value; }
    COMMA label { $target = $label.value; }
    {
        if(!CodeUtils.instruction($context, $op, $ctx))
            $context.ib().f21t($op, $reg, $target);
    }
    ;

args_format22b[IContext context, Opcode op] returns[int reg1, int reg2, int lit]
    : r1=register[$context.ib()] { $reg1 = $r1.value; }
    COMMA r2=register[$context.ib()] { $reg2 = $r2.value; }
    COMMA integral_literal { $lit = $integral_literal.value; }
    {
        if(!CodeUtils.instruction($context, $op, $ctx))
            $context.ib().f22b($op, $reg1, $reg2, $lit);
    }
    ;

args_format22c[IContext context, Opcode op] returns[int reg1, int reg2, Object ref]
    : r1=register[$context.ib()] { $reg1 = $r1.value; }
    COMMA r2=register[$context.ib()] { $reg2 = $r2.value; }
    COMMA reference[$op, 0] { $ref = $reference.value; }
    {
        if(!CodeUtils.instruction($context, $op, $ctx))
            $context.ib().f22c($op, $reg1, $reg2, $ref);
    }
    ;

args_format22s[IContext context, Opcode op] returns[int reg1, int reg2, int lit]
    : r1=register[$context.ib()] { $reg1 = $r1.value; }
    COMMA r2=register[$context.ib()] { $reg2 = $r2.value; }
    COMMA integral_literal { $lit = $integral_literal.value; }
    {
        if(!CodeUtils.instruction($context, $op, $ctx))
            $context.ib().f22s($op, $reg1, $reg2, $lit);
    }
    ;

args_format22t[IContext context, Opcode op] returns[int reg1, int reg2, String target]
    : r1=register[$context.ib()] { $reg1 = $r1.value; }
    COMMA r2=register[$context.ib()] { $reg2 = $r2.value; }
    COMMA label { $target = $label.value; }
    {
        if(!CodeUtils.instruction($context, $op, $ctx))
            $context.ib().f22t($op, $reg1, $reg2, $target);
    }
    ;

args_format22x[IContext context, Opcode op] returns[int reg1, int reg2]
    : r1=register[$context.ib()] { $reg1 = $r1.value; }
    COMMA r2=register[$context.ib()] { $reg2 = $r2.value; }
    {
        if(!CodeUtils.instruction($context, $op, $ctx))
            $context.ib().f22x($op, $reg1, $reg2);
    }
    ;

args_format23x[IContext context, Opcode op] returns[int reg1, int reg2, int reg3]
    : r1=register[$context.ib()] { $reg1 = $r1.value; }
    COMMA r2=register[$context.ib()] { $reg2 = $r2.value; }
    COMMA r3=register[$context.ib()] { $reg3 = $r3.value; }
    {
        if(!CodeUtils.instruction($context, $op, $ctx))
            $context.ib().f23x($op, $reg1, $reg2, $reg3);
    }
    ;

// <G|B|op F|E|D|C> op vC, {vD, vE, vF, vG} (B: count)
args_format25x[IContext context, Opcode op] returns[int closure, int[] args]
    : register[$context.ib()] { $closure = $register.value; }
    COMMA LBRACE register_list[$context.ib()] { $args = $register_list.value; }
    RBRACE
    {
        if(!CodeUtils.instruction($context, $op, $ctx))
            $context.ib().f25x($op, $closure, $args);
    }
    ;

args_format30t[IContext context, Opcode op] returns[String target]
    : label { $target = $label.value; }
    {
        if(!CodeUtils.instruction($context, $op, $ctx))
            $context.ib().f30t($op, $target);
    }
    ;

args_format31c[IContext context, Opcode op] returns[int reg, Object ref]
    : register[$context.ib()] { $reg = $register.value; }
    COMMA reference[$op, 0] { $ref = $reference.value; }
    {
        if(!CodeUtils.instruction($context, $op, $ctx))
            $context.ib().f31c($op, $reg, $ref);
    }
    ;

args_format31i[IContext context, Opcode op] returns[int reg, int lit]
    : register[$context.ib()] { $reg = $register.value; }
    COMMA l32=fixed_32bit_literal { $lit = $l32.value; }
    {
        if(!CodeUtils.instruction($context, $op, $ctx))
            $context.ib().f31i($op, $reg, $lit);
    }
    ;

args_format31t[IContext context, Opcode op] returns[int reg, String target]
    : register[$context.ib()] { $reg = $register.value; }
    COMMA label { $target = $label.value; }
    {
        if(!CodeUtils.instruction($context, $op, $ctx))
            $context.ib().f31t($op, $reg, $target);
    }
    ;

args_format32x[IContext context, Opcode op] returns[int reg1, int reg2]
    : r1=register[$context.ib()] { $reg1 = $r1.value; }
    COMMA r2=register[$context.ib()] { $reg2 = $r2.value; }
    {
        if(!CodeUtils.instruction($context, $op, $ctx))
            $context.ib().f32x($op, $reg1, $reg2);
    }
    ;

args_format34c[IContext context, Opcode op] returns[int[] args, Object ref]
    : LBRACE register_list[$context.ib()] { $args = $register_list.value; }
    RBRACE COMMA reference[$op, 0] { $ref = $reference.value; }
    {
        if(!CodeUtils.instruction($context, $op, $ctx))
            $context.ib().f34c($op, $ref, $args);
    }
    ;

args_format35c[IContext context, Opcode op] returns[int[] args, Object ref]
    : LBRACE register_list[$context.ib()] { $args = $register_list.value; }
    RBRACE COMMA reference[$op, 0] { $ref = $reference.value; }
    {
        if(!CodeUtils.instruction($context, $op, $ctx))
            $context.ib().f35c($op, $ref, $args);
    }
    ;

args_format3rc[IContext context, Opcode op] returns[int start, int count, Object ref]
    : LBRACE rr=register_range[$context.ib()] { $start = $rr.start; $count = $rr.count; }
    RBRACE COMMA reference[$op, 0] { $ref = $reference.value; }
    {
        if(!CodeUtils.instruction($context, $op, $ctx))
            $context.ib().f3rc($op, $ref, $count, $start);
    }
    ;

args_format40sc[IContext context, Opcode op]
    returns[VerificationError error, ReferenceType type, Object ref]
    : err=verification_error { $error = $err.value; }
    COMMA vref=verification_error_reference
    {
        $type = $vref.type;
        $ref = $vref.value;
    }
    {
        if(!CodeUtils.instruction($context, $op, $ctx))
            $context.ib().f40sc($op, $error, $type, $ref);
    }
    ;

args_format41c[IContext context, Opcode op] returns[int reg, Object ref]
    : register[$context.ib()] { $reg = $register.value; }
    COMMA reference[$op, 0] { $ref = $reference.value; }
    {
        if(!CodeUtils.instruction($context, $op, $ctx))
            $context.ib().f41c($op, $reg, $ref);
    }
    ;

args_format45cc[IContext context, Opcode op] returns[int[] args, Object ref1, Object ref2]
    : LBRACE register_list[$context.ib()] { $args = $register_list.value; }
    RBRACE COMMA r1=reference[$op, 0] { $ref1 = $r1.value; }
    COMMA r2=reference[$op, 1] { $ref2 = $r2.value; }
    {
        if(!CodeUtils.instruction($context, $op, $ctx))
            $context.ib().f45cc($op, $ref1, $ref2, $args);
    }
    ;

args_format4rcc[IContext context, Opcode op] returns[int start, int count, Object ref1, Object ref2]
    : LBRACE rr=register_range[$context.ib()] { $start = $rr.start; $count = $rr.count; }
    RBRACE COMMA r1=reference[$op, 0] { $ref1 = $r1.value; }
    COMMA r2=reference[$op, 1] { $ref2 = $r2.value; }
    {
        if(!CodeUtils.instruction($context, $op, $ctx))
            $context.ib().f4rcc($op, $ref1, $ref2, $count, $start);
    }
    ;

args_format51l[IContext context, Opcode op] returns[int reg, long lit]
    : register[$context.ib()] { $reg = $register.value; }
    COMMA l64=fixed_64bit_literal { $lit = $l64.value; }
    {
        if(!CodeUtils.instruction($context, $op, $ctx))
            $context.ib().f51l($op, $reg, $lit);
    }
    ;

args_format52c[IContext context, Opcode op] returns[int reg1, int reg2, Object ref]
    : r1=register[$context.ib()] { $reg1 = $r1.value; }
    COMMA r2=register[$context.ib()] { $reg2 = $r2.value; }
    COMMA reference[$op, 0] { $ref = $reference.value; }
    {
        if(!CodeUtils.instruction($context, $op, $ctx))
            $context.ib().f52c($op, $reg1, $reg2, $ref);
    }
    ;

args_format5rc[IContext context, Opcode op] returns[int start, int count, Object ref]
    : LBRACE rr=register_range[$context.ib()] { $start = $rr.start; $count = $rr.count; }
    RBRACE COMMA reference[$op, 0] { $ref = $reference.value; }
    {
        if(!CodeUtils.instruction($context, $op, $ctx))
            $context.ib().f5rc($op, $ref, $count, $start);
    }
    ;

args_format_raw_0x[IContext context, Opcode op] returns[short value]
    : lit=integral_literal { $value = (short) CodeUtils.checkBits(16, $lit.value); }
    {
        if(!CodeUtils.instruction($context, $op, $ctx))
            $context.ib().RAW.f_raw($op, $value);
    }
    ;

args_format_raw_0c[IContext context, Opcode op]
    returns[ReferenceType type, Object ref]
    : rref=raw_reference
    {
        $type = $rref.type;
        $ref = $rref.value;
    }
    {
        if(!CodeUtils.instruction($context, $op, $ctx))
            $context.ib().RAW.f_raw_ref($op, $type, $ref);
    }
    ;

args_format_raw_0tt[IContext context, Opcode op]
    returns[String dst, String src]
    :  d=label { $dst = $d.value; } COMMA s=label { $src = $s.value; }
    {
        if(!CodeUtils.instruction($context, $op, $ctx))
            $context.ib().RAW.f_raw_tt($op, $dst, $src);
    }
    ;

// payloads
args_array_data returns[int width, List<Number> table]
    : int_literal v+=fixed_64bit_literal*
    {
        $width = $int_literal.value;
        var data = $v.stream().mapToLong(v -> v.value).toArray();
        $table = CodeUtils.parseArrayData($width, data);
    }
    ;

args_packed_switch returns[IntMap<Object> table]
    : key=fixed_32bit_literal l+=label*
    {
        var first_key = $key.value;
        var labels = $l.stream().map(v -> v.value).toArray();
        $table = CodeUtils.parsePackedSwitch(first_key, labels);
    }
    ;

args_sparse_switch returns[IntMap<Object> table]
    : (v+=fixed_32bit_literal ARROW l+=label)*
    {
        var keys = $v.stream().mapToInt(v -> v.value).toArray();
        var labels = $l.stream().map(v -> v.value).toArray();
        $table = CodeUtils.parseSparseSwitch(keys, labels);
    }
    ;

insn_array_data[CodeBuilder ib]
    : ARRAY_DATA_DIRECTIVE
    payload=args_array_data
    { $ib.put_metadata($payload.ctx); }
    END_ARRAY_DATA_DIRECTIVE
    ;

insn_packed_switch[CodeBuilder ib]
    : PACKED_SWITCH_DIRECTIVE
    payload=args_packed_switch
    { $ib.put_metadata($payload.ctx); }
    END_PACKED_SWITCH_DIRECTIVE
    ;

insn_sparse_switch[CodeBuilder ib]
    : SPARSE_SWITCH_DIRECTIVE
    payload=args_sparse_switch
    { $ib.put_metadata($payload.ctx); }
    END_SPARSE_SWITCH_DIRECTIVE
    ;
