# Smali parsing and printing

`SmaliIO` turns smali text into the ordinary immutable model, and its `print*` methods turn a dex,
a class or a single method back into smali text governed by `SmaliOptions`. The parser is generated
from a grammar and runs with ANTLR's bail strategy: the first syntax error aborts the parse instead
of being collected. Every error, lexical or syntactic, is a `SmaliSyntaxException`; nothing is
written to the standard error stream.

## Directive reference

| Directive | In | Closing | Produces |
|---|---|---|---|
| `.class` | class | none | descriptor and access flags |
| `.super` | class, once | — | superclass |
| `.implements` | class, repeatable | — | one interface per type, first-occurrence order |
| `.source` | class, once; body, repeatable | — | source file, or a `SetFile` item |
| `.field` | class | `.end field`, optional | `FieldDef` |
| `.end field` | after `.field` | — | closes the block |
| `.method` | class | `.end method`, mandatory | `MethodDef` |
| `.end method` | closes a method | — | closes the block |
| `.annotation` | class, field, body or param | `.end annotation`, mandatory | `Annotation` |
| `.end annotation` | closes an annotation | — | closes it |
| `.subannotation` | annotation value | `.end subannotation`, mandatory | `EncodedAnnotation` |
| `.end subannotation` | closes a nested annotation | — | closes it |
| `.enum` | annotation value | — | `EncodedEnum` from a field reference |
| `.registers` | first body element | — | total register count |
| `.locals` | first body element | — | locals; total is the value plus the inputs |
| `.param` | body, after the register directive | `.end param`, optional | `Parameter` name and annotations |
| `.end param` | after `.param` | — | closes the block |
| `.catch` | body | — | typed handler for a label range |
| `.catchall` | body | — | catch-all handler for a label range |
| `.line` | body | — | `LineNumber` |
| `.local` | body | — | `StartLocal` |
| `.end local` | body | — | `EndLocal` |
| `.restart local` | body | — | `RestartLocal` |
| `.prologue` | body | — | `SetPrologueEnd` |
| `.epilogue` | body | — | `SetEpilogueBegin` |
| `.array-data` | body | `.end array-data`, mandatory | `ArrayPayload` |
| `.packed-switch` | body | `.end packed-switch`, mandatory | `SwitchPayload` |
| `.sparse-switch` | body | `.end sparse-switch`, mandatory | `SwitchPayload` |

Only `.end field`/`.end param` are optional, and they attach annotations to the field or parameter:
an annotation after an unclosed declaration parses outside it, as a class annotation for a field and
a method annotation for a parameter. A class block has no closing directive: it ends at the end of the
input or at the next `.class` (`parse`). Only `Ljava/lang/Object;` may be directive-less, because
every other class needs a superclass (`IllegalArgumentException` from `ClassDef`). The superclass
and source file appear at most once.

Whitespace, newlines included, is skipped between tokens, so a whole class fits on one line;
comments start with `#`. The register directive must precede the first instruction, label, debug
directive, `.catch`, `.catchall` or `.param`, and only one is allowed; `.locals N` counts the input
registers too, so `.locals 2` in an instance method with one int parameter means four registers. A
body without a register directive has no implementation (the abstract and native form).

A `.param` register must be the first register of a parameter. The `.local` type is mandatory
(`.local vN, "name"` is rejected); `:V` writes a `null` type. A `.catch` type is kept as written - a
primitive, an array and a non-throwable reference are accepted, because ART verifies the handler only
on `move-exception`. `.catch`/`.catchall` name a range by two labels in either order plus a handler
label and may precede the labels; ranges sharing a boundary stay separate try blocks unless their
handler composition is fully identical, and each payload sits at the end of the list, behind an
alignment `nop` at an odd address.

## Literals

| Written as | Value | Notes |
|---|---|---|
| `0x2a`, `42`, `0755`, `-1` | `EncodedInt` | decimal, octal, hex; `-2^31 … 0xffffffff` |
| `0x100000000L` | `EncodedLong` | suffix `L` |
| `0x1234s` | `EncodedShort` | suffix `s`; `-32768 … 0xffff` |
| `0x7ft` | `EncodedByte` | suffix `t`; `-128 … 0xff` |
| `1.5f`, `0x1.8p1f`, `1f`, `NaNf`, `-Infinityf` | `EncodedFloat` | suffix `f` |
| `2.5`, `2.5d`, `0x1.8p1`, `NaN`, `-Infinity` | `EncodedDouble` | suffix `d` optional |
| `'a'`, `'\n'`, `'\u0041'` | `EncodedChar` | one character or one escape |
| `"text"`, `"a\tb"` | `EncodedString` | escapes `\b \t \n \f \r \" \' \\ \uXXXX` |
| `true`, `false` | `EncodedBoolean` | |
| `null` | `EncodedNull.INSTANCE` | |
| `{1, 2}` | `EncodedArray` | any literals, nested arrays included |
| `.subannotation T … .end subannotation` | `EncodedAnnotation` | |
| `Ltype;`, `[I`, `[[Ljava/lang/String;` | `EncodedType` | |
| `Ltype;->name:Type`, `name:Type` | `EncodedField` | short form needs a class |
| `.enum Ltype;->NAME:Type` | `EncodedEnum` | field reference |
| `Ltype;->m()V`, `m()V` | `EncodedMethod` | short form needs a class |
| `kind@field-or-method` | `EncodedMethodHandle` | `static-get`, `invoke-static`, … |
| `(IJ)V` | `EncodedMethodType` | |

The value class follows the literal, not the declared type: `= 3` on a `J` field is `EncodedInt`
unless written `3L`. A value outside its literal's range throws `NumberFormatException`; a
malformed token (`+1`, `1234e`, `'ab'`) is a syntax error.

## Link resolution

A reference is long (`Ldemo/Box;->size:I`, `Ldemo/Box;->grow(I)V`) or short (`size:I`, `grow(I)V`).
The short form takes its declaring class from the class block being parsed. That is the whole rule:
`parse` and `parseClass` always have a class and accept both forms, while `parseMethod`,
`parseField` and `parseAnnotation` have none and throw
`IllegalArgumentException` (a short-form member reference needs an enclosing class). It covers
every place a member reference appears: annotation values, method-handle literals, field and invoke
instructions, call-site bootstrap methods. Type references, strings, prototypes and `.param`
registers are unaffected.

## Error model

All five methods throw `SmaliSyntaxException` (a subclass of `IllegalArgumentException`) for
anything that is not grammatical; the rest comes from the model. The position is 1-based
(`getLine()`/`getColumn()`, `0` when unknown) and the message is `line L:C: detail`. The lexer runs
to the end before the parser, so an invalid escape (`'\uu0041'`, `'\q'`) is fatal. A dot outside a
known directive spelling - an unknown directive, a dotted member name, a lone `.`, `.end  field` with
two spaces - is a fatal lexer error at that dot, with the generic `token recognition error` detail
whose quoted fragment is not part of the contract; a directive spelled too long (`.classx`) lexes as
the known directive plus a simple name and fails later at the stray suffix. Numerics (`.5`) and `..`
are unaffected, nothing is truncated silently, and nothing goes to stderr.

| Thrown | Typical trigger |
|---|---|
| `SmaliSyntaxException` | not grammatical or lexer-rejected: empty input, missing `.end method`, a second register directive, trailing text, invalid escape, unknown directive |
| `IllegalArgumentException` | grammatical but invalid: short form without a class, bad `.param` register, initial value on an instance field, duplicate member or annotation, a second `.catchall`, a lambda register outside `v0..v15` or a list longer than four registers |
| `IllegalStateException` | the code cannot be assembled: unknown mnemonic, undefined label, zero branch offset |
| `IndexOutOfBoundsException` | the register file is inconsistent: a register past the file, a count above 65535 or below the inputs |
| `NumberFormatException` | a literal does not fit its type: `4294967296` as an int, `256t` as a byte |

The exception keeps the ANTLR `RecognitionException` cause. Model-side failures worth recognising: a
concrete body without a register directive or a bodiless method with one, a duplicate sparse-switch
key, a label with no packed-switch payload.

## What the parser does not keep

- Comments, blank lines, indentation and line breaks: the result is a model.
- Backticks: a quoted name is stored unquoted (spaces kept, quotes lost), a quoted descriptor segment
  too.
- Labels and parameter registers: branches carry code-unit offsets, registers are absolute.
- A short reference becomes the full `FieldId`/`MethodId` of the class.
- Member text order: fields and methods land in sorted sets, annotation elements in name order;
  interfaces, parameters, instructions and debug items keep text order (a repeated `.implements`
  keeps its first occurrence).
- A field or parameter annotation exists only after `.end field`/`.end param`.

## Printing

`print`, `printClass` and `printMethod` return a whole dex, one class block or one method block, each
with an optional `SmaliOptions`; `print` separates class blocks with a blank line, and `printMethod`
always writes long member references. A body separates instruction groups with a blank line and
prints `.param pN, "name"    # type`. A name that is not a bare simple name prints backtick-quoted;
that form admits only simple characters and a space, so any other non-simple character does not
re-parse.

| Option | Default | Effect when on |
|---|---|---|
| `parameterRegisters` | `true` | registers of the incoming zone print as `pN`; off prints plain `vN` |
| `useLocals` | `false` | bodies open with `.locals` (locals only) instead of `.registers` (total) |
| `sequentialLabels` | `false` | labels are numbered per prefix in address order, not named after the address |
| `debugInfo` | `true` | prints `.line`, `.local`, `.param` names, `.prologue`, `.epilogue`, in-method `.source`; off drops them |
| `codeOffsets` | `false` | a `#@0xN` comment with the code-unit address precedes every instruction |
| `relativeOffsets` | `false` | branch, raw-branch, payload and switch-element targets print as `+0xN`/`-0xN` relative to the referring instruction, try ranges relative to the code start; any code prints live, but the grammar has no relative target form, so the result does not re-parse |
| `implicitReferences` | `false` | references to the printed class take the short `name:Type` form |
| `analysisInfo` | `false` | the `#@` analysis block of every body; one `#@0xN` header, shared with `codeOffsets` |
| `analysisVerification` | `false` | value-type checks of the analysis; needs `analysisInfo` or `resolutionInfo` |
| `resolutionInfo` | `false` | a `#@resolve`/`#@dispatch` comment per field, method or handle operand; runs the analysis |
| `classPath` | `null` | class source for resolution and analysis; clears `typeResolver` |
| `typeResolver` | `null` | analysis-only resolver, resolution answers `#@unknown`; clears `classPath` |

### Information comments

The information options print `#@` comments only, so the text still re-parses. `resolutionInfo`
needs the analysis too, for receiver types. `classPath`/`typeResolver` is one slot
(`withClassPath`/`withTypeResolver` clear the other, `null` clears it); with neither, the printed
model is the class path - `print(Dex)` against its classes, `printClass` against the printed
class, `printMethod` against nothing (`Lunknown;`, no checks, no dispatch). `verify()` rejects
`analysisVerification` without an information option, and a class path with a type resolver.

`#@entry` is `AnalyzedMethod.firstLine()`; debug items and labels print before the `#@0xN` header and
analysis block. A group gets one `#@0xN` header, `#@before` only at a branch target, `#@after`
never for `throw`/`return*`, `#@result` (its descriptor), `#@exception`,
`#@reads`/`#@writes`, `#@predecessors`/`#@successors` when non-empty, and always `#@flags`
`runtime-reachable|structurally-reachable|unreachable[, always-throws][, strict-nop|lossy-nop]`.
A state line whose `RegisterLine.isThisInitialized()` is false carries ` this-uninitialized`; that is
only a constructor before `this` is initialized. A failed analysis prints
`#@analysis-failed` and `#@ <frame>` stack lines; the code still prints.

A resolution comment trails its instruction after four spaces:

```text
#@resolve <field|method> [direct|super] [inexact]
#@dispatch <method> [super] [throws <Error>] [inexact]
#@dispatch default-conflict <method>, <method>… throws IncompatibleClassChangeError
#@error <ExceptionClass>[: message]
#@unknown
```

A field always prints `resolveField`. A virtual or interface call dispatches only with an exact
receiver - the exact register type, a final declarer, an array reference class - else the static
answer stands. Method handles resolve only, except the non-private `invoke-direct` handle, which takes
the super path (`#@dispatch … super`). A call site with extra arguments prints one handle per line
with its comment. `invoke-polymorphic` and `throw-verification-error` get no comment.

Round trip: the text re-parses to an **equal** model when the bodies are in the canonical layout
this library emits - payloads at the end behind an alignment `nop` (dropped, regenerated on parse),
debug items and try ranges on instruction boundaries. Debug items print in model order; a try block
prints one `.catch`/`.catchall` line per handler over the same range, after the last covered
instruction. Content the label grammar cannot express prints commented out with a `nop`, so the
output still re-parses: targets off an instruction boundary,
try ranges that cannot be placed (their `.catch` line prints commented), orphan or non-reassemblable
payloads (packed keys not `first, first+1, …` or a key range overflowing an `int`), the `.param`
block of a bodiless method. A shared payload (copied for the second switch) and degenerate switch tables
(empty, single key `0`, sparse with consecutive keys) print valid text that re-parses to a different,
canonicalized model. The legacy switch pair `m-packed-switch`/`m-sparse-switch` prints live and
re-parses, its payload under the ordinary `.packed-switch`/`.sparse-switch` directives. Raw
instructions print live and re-parse: the twelve mnemonics
`raw`, `raw-aligned`, `raw-ref`, `raw-ref/jumbo`, `raw-branch/16`, `raw-branch/32`, `wrapper-raw`,
`wrapper-raw-aligned`, `wrapper-raw-ref`, `wrapper-raw-ref/jumbo`, `wrapper-raw-branch/16`,
`wrapper-raw-branch/32`; the `0x` forms take one 16-bit literal in any integral
spelling, range-checked (`IllegalArgumentException` on overflow), the `0c` forms take one
reference of any kind, including a class def `@Ltest/T;` and the `inline@0xN`/`vtable@0xN`/`field@0xN` forms, and the
`0tt` forms take two labels - a target no label can express prints commented out with a `nop`;
a raw-ref
renders its index as `field@0xN`.

The odex verification-failure instructions print live and re-parse as `throw-verification-error
<error>, <reference>` and `/jumbo` - the error is a `VerificationError` name (`generic-error` …
`instantiation-error`), the reference a type, field or method in long or short form; `no-error` is not
a name and fails as a syntax error. Odex raw-index references print as `inline@0x2a`, `vtable@0xf9` or
`field@0x8` - hex, the prefix chosen by opcode family (`execute-inline*`, quick invokes, quick fields);
every raw-index opcode accepts all three spellings.

The lambda instructions print live and re-parse: `invoke-lambda vC, {vD, vE, vF, vG}` (a list of
0..4 registers, `{}` for none), `capture-variable vA, "Z"`, `create-lambda vA,
Lowner;->name(args)ret` (long or same-class short form), `liberate-variable vA, vB, "Z"`,
`box-lambda vA, vB`, `unbox-lambda vA, vB, Ltype;`. The closure register and every list register
must be `v0..v15` and the list at most four registers long, else `IllegalArgumentException`; a
missing brace list is a syntax error. The capture/liberate string is a type descriptor whose
first character fixes the value width (code-emitters.md). The spellings parse without options;
writing the model to dex needs api 24-25 with `withLambdaInstructions(true)` and
`withDexVersion(DEX037)` - `withTargetApi(24)` alone keeps the default `DEX038` and fails
`validate()`. Under `analysisInfo` a lambda method prints `#@analysis-failed`, because the
analysis rejects these opcodes. Labels are named by prefix and lowercase hex
address (`:cond_9`, `:pswitch_data_12`): `goto_`, `cond_`, `pswitch_data_`, `sswitch_data_`,
`pswitch_`, `sswitch_`, `array_`, `try_start_`, `try_end_`, `catch_`, `catchall_`;
`sequentialLabels` uses the per-prefix counter instead.

## com.v7878.dex.smali.SmaliIO

`public class SmaliIO`

Invariant: stateless; every `parse*` consumes the whole string (trailing text that cannot continue
the element is an error) and every `print*` returns the complete text, so calls are independent and
the same text may be parsed concurrently. `parse` keeps the text order of classes and checks no
duplicates, so two blocks with one descriptor both appear; members inside a class land in the model's
sorted sets. Repeated `.implements` of one type produce one interface: first occurrence wins, order
of first occurrences kept.

**Constructors**

| Signature |
|---|
| `public SmaliIO()` |

**Methods**

| Signature | Note |
|---|---|
| `public static Dex parse(String smali)` | one or more class blocks, text order |
| `public static ClassDef parseClass(String smali)` | exactly one class block |
| `public static MethodDef parseMethod(String smali)` | exactly one method block |
| `public static FieldDef parseField(String smali)` | exactly one field declaration |
| `public static Annotation parseAnnotation(String smali)` | exactly one annotation block |
| `public static String print(Dex dex)` | default options, model order |
| `public static String print(Dex dex, SmaliOptions options)` | class blocks separated by a blank line |
| `public static String printClass(ClassDef cls)` | default options; one class block |
| `public static String printClass(ClassDef cls, SmaliOptions options)` | the round-trip contract of `Printing` |
| `public static String printMethod(MethodDef method)` | default options; one method block, long references only |
| `public static String printMethod(MethodDef method, SmaliOptions options)` | `implicitReferences` ignored |

## com.v7878.dex.smali.SmaliOptions

`public final class SmaliOptions`

Invariant: immutable; the two constructors are private, so instances come from `defaultOptions()`
and `withXxx` copies. The seven formatting switches are independent; `verify()` rejects
`analysisVerification` without an information option and a class path together with a resolver.

**Methods**

| Signature | Note |
|---|---|
| `public static SmaliOptions defaultOptions()` | the defaults of the `Printing` table |
| `public boolean hasParameterRegisters()` | |
| `public SmaliOptions withParameterRegisters(boolean parameterRegisters)` | |
| `public boolean hasUseLocals()` | |
| `public SmaliOptions withUseLocals(boolean useLocals)` | |
| `public boolean hasSequentialLabels()` | |
| `public SmaliOptions withSequentialLabels(boolean sequentialLabels)` | |
| `public boolean hasDebugInfo()` | |
| `public SmaliOptions withDebugInfo(boolean debugInfo)` | |
| `public boolean hasCodeOffsets()` | |
| `public SmaliOptions withCodeOffsets(boolean codeOffsets)` | |
| `public boolean hasRelativeOffsets()` | |
| `public SmaliOptions withRelativeOffsets(boolean relativeOffsets)` | |
| `public boolean hasImplicitReferences()` | |
| `public SmaliOptions withImplicitReferences(boolean implicitReferences)` | |
| `public boolean hasAnalysisInfo()` | |
| `public SmaliOptions withAnalysisInfo(boolean analysisInfo)` | |
| `public boolean hasAnalysisVerification()` | |
| `public SmaliOptions withAnalysisVerification(boolean analysisVerification)` | |
| `public boolean hasResolutionInfo()` | |
| `public SmaliOptions withResolutionInfo(boolean resolutionInfo)` | |
| `public ClassPath getClassPath()` | the class path, or `null` |
| `public SmaliOptions withClassPath(ClassPath classPath)` | clears `typeResolver` |
| `public TypeResolver getTypeResolver()` | the resolver, or `null` |
| `public SmaliOptions withTypeResolver(TypeResolver typeResolver)` | clears `classPath` |
| `public void verify()` | contract above; called once per `print*` |

## com.v7878.dex.smali.SmaliSyntaxException

`public class SmaliSyntaxException extends IllegalArgumentException`

Line and column are 1-based; `0` means the position is unknown. The message is `line L:C: detail`,
or `detail` alone when the position is unknown.

**Constructors**

| Signature | Note |
|---|---|
| `public SmaliSyntaxException(String detail)` | no position; both getters return `0` |
| `public SmaliSyntaxException(int line, int column, String detail)` | 1-based position |
| `public SmaliSyntaxException(int line, int column, String detail, Throwable cause)` | keeps the ANTLR cause |

**Methods**

| Signature | Note |
|---|---|
| `public int getLine()` | 1-based line, `0` when unknown |
| `public int getColumn()` | 1-based column, `0` when unknown |

## Example

```java
ClassDef ping = SmaliIO.parseClass("""
        .class public final Ldemo/Ping;
        .super Ljava/lang/Object;
        .field public static final TAG:Ljava/lang/String; = "ping"
        .method public static tag()Ljava/lang/String;
            .registers 1
            sget-object v0, TAG:Ljava/lang/String;
            return-object v0
        .end method
        """);
ping.findStaticField("TAG", TypeId.of("Ljava/lang/String;")).getInitialValue(); // EncodedString
SmaliIO.parseClass(SmaliIO.printClass(ping)).equals(ping); // true
```

Up: [SKILL.md](../SKILL.md)
