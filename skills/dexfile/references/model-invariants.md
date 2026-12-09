# Factories, duplicates and equality

Every model type is built through static factories; constructors are internal. It answers two
questions: is my collection copied, and is this validated?

## Three factory families

| Family | Copies | Validates | Use when |
|---|---|---|---|
| `of(...)` | yes, into unmodifiable collections | yes | the default |
| `@Internal raw(...)` | no, except `ClassDef` interfaces | scalars, flag combinations and element kinds (`void` parameters, reference-only class types); sets trusted; `FieldDef.raw` also enforces the initial-value shorty check | the collections are already sorted and duplicate-free; the sets are frozen on adoption |
| `@Internal unchecked(...)` (`MethodDef` only) | no | only `null` arguments and `void` parameters | building a lookup probe |

**A `null` collection argument means an empty collection**, uniformly: every non-`raw` factory,
builder method and `CodeBuilder` payload emitter, `Iterable`/`List` and varargs array alike
(`Dex.of((ClassDef[]) null)`, `setInterfaces(null)`, `Parameter.listOf((TypeId[]) null)`). The
exceptions are the `@Internal raw(...)` factories, `CodeBuilder.fill_array_data_raw` and the
`switch_`/`switch_payload` tables: they still throw `NullPointerException` and never inspect the
contents. A `null` *element* is not affected by this rule: the member factories still throw
`NullPointerException` for it. An empty collection is
not `EncodedNull`: an annotation element gets `EncodedArray.EMPTY` (values-annotations.md), while
`EncodedValue.ofValue(null)` still returns `EncodedNull`.

## Duplicates: `of` rejects, builders replace, `raw` trusts sets

- `of(...)` adds elements one by one, so a second element with the same `compareTo` key - a duplicate
  method or field signature, annotation type or try-block range - throws `IllegalArgumentException`.
  Nothing is dropped silently.
- `ClassBuilder`/`FieldBuilder`/`MethodBuilder` never throw for a duplicate: `set*` clears and then
  adds (the first of a colliding pair wins), `with*` removes the existing key and adds the new one
  (the last wins), `without*` removes.
- `raw(...)`/`unchecked(...)` adopt the collection as it is and freeze it: whatever the set holds
  is what the model holds, and the caller's own reference refuses later mutations. `ClassDef.raw`
  is the exception for its `interfaces` argument: that list is
  always rebuilt, de-duplicated with first-seen order kept, and made unmodifiable; only its
  `fields`, `methods` and `annotations` sets are adopted. It requires non-null `type`, `interfaces`,
  `fields`, `methods` and `annotations` (`NullPointerException`); `superclass` and `source_file` may
  be null.
- `Dex` is an exception by design: it is an ordered list, so duplicate classes are allowed and
  nothing checks uniqueness (`findClass` returns the first match; `DexIO.read(..., ids)` repeats a
  class for a repeated index).

## The equality contract: `compareTo` is the key, `equals` is the object

| Type | `compareTo` key (dex slot) | `equals`/`hashCode` (full object) |
|---|---|---|
| `FieldDef` | static-ness, name, type | flags, hiddenapi flags, name, type, initial value, annotations |
| `MethodDef` | direct-ness, name, return type, parameter types | flags, hiddenapi flags, name, return type, parameters, implementation, annotations |
| `TryBlock` | start, then longer-first length | start, length, catch-all, handlers |
| `ClassDef` | not `Comparable` | type, flags, superclass, interfaces, source file, fields, methods, annotations |
| `Parameter` | not `Comparable` | name, type, annotations |

1. Two `MethodDef`s with the same signature and direct-ness but different bodies compare equal and
   are not `equals`; the same holds for a field with another initial value and for two annotations of
   one type with different visibility or elements.
2. An `IndexedSet` is keyed by `compareTo`, so it cannot hold both: `add` of the second
   returns `false` and keeps the first. `of` rejects the pair instead, `with*` replaces.
3. `ClassDef.equals` compares the method bodies, field initial values and annotation contents, so it
   is a usable change detector, and equal objects always have equal hashes.
4. Collection fields are compared through the containers' content equality - pairwise `equals`
   over the index-aligned order, the same rule for every implementation and view - and hashed with
   the seeded 31-combination over the same order, so an order-equal pair with different content is
   neither equal nor hash-equal.

## Natural ordering only

The model's sets are `IndexedSet`s: the element type is bounded by `Comparable` and neither a
factory nor a container takes a `Comparator`, so natural ordering holds by construction and a
custom comparator cannot reach a factory; the unary searches' `ToIntFunction` must agree with that
natural order (collections.md). The lookup helpers and the writer rely on that order.

## Debug `toString`

A debug view only, not an API contract; the source marks each one for replacement by the smali
printer. Flags inside these strings come from the `AccessFlag` `formatAccessFlagsFor*` formatter.

| Type | Example |
|---|---|
| `Dex` | `Dex{classes=[Lfoo;, Lbar;]}` - types only, no recursion |
| `ClassDef` | `ClassDef{type=Lfoo; flags=[public final] superclass=Lbar; interfaces=[...] source=Foo.java fields=N methods=N annotations=N}` - optional parts omitted, no inner-class flags |
| `FieldDef` | `FieldDef{flags=[public static] name=f type=I hiddenapi=0x00000000 annotations=N}` |
| `MethodDef` | `MethodDef{flags=[public] name=m proto=()V hiddenapi=0x00000000 annotations=N}` |
| `Parameter` | `Parameter{type=I name=<unnamed> annotations=N}` - `<unnamed>` for a `null` name |
| `Annotation` | `Annotation{visibility=BUILD type=Lfoo; elements=N}` |
| `AnnotationElement` | `AnnotationElement{name=x type=EncodedInt}` |
| `TryBlock` | `TryBlock{start=0 end=4 handlers=[...] catch-all=5}` - catch-all omitted when `null` |
| `ExceptionHandler` | `ExceptionHandler{type=Lfoo; address=3}` |
| `MethodImplementation` | `MethodImplementation{registers=N instructions=N try-blocks=N debug-items=N}` |
| `CallSiteId` | `CallSiteId{name=... handle=... method=... proto=... extras=N}` |

## What throws what

| Check | Type | Exception |
|---|---|---|
| duplicate method signature | `ClassDef` | `IllegalArgumentException` |
| duplicate field signature | `ClassDef` | `IllegalArgumentException` |
| duplicate annotation type | `ClassDef`, `FieldDef`, `MethodDef`, `Parameter` | `IllegalArgumentException` |
| duplicate try-block range | `MethodImplementation` | `IllegalArgumentException` |
| bad class flags | `ClassDef` | `IllegalArgumentException` (mask only) |
| primitive or array class type, superclass or interface | `ClassDef` | `IllegalArgumentException` (the message names the offending type; `null` checked first) |
| interface with another superclass | `ClassDef` | `IllegalArgumentException` |
| `java.lang.Object` with a superclass | `ClassDef` | `IllegalArgumentException` |
| missing superclass | `ClassDef` | `IllegalArgumentException` |
| bad field flags | `FieldDef` | `IllegalArgumentException` (mask plus `final`+`volatile`) |
| initial value on an instance field | `FieldDef` | `IllegalArgumentException` |
| initial value shorty vs field shorty | `FieldDef` | `IllegalArgumentException` (primitive: own kind, reference: any reference kind, `void`: none; both `of` and `raw`) |
| bad method flags | `MethodDef` | `IllegalArgumentException` (mask plus `abstract` with `private`/`static`/`final`/`native`/`synchronized`/`strictfp`) |
| body on an `abstract`/`native` method | `MethodDef` | `IllegalArgumentException` |
| no body on a concrete method | `MethodDef` | `IllegalArgumentException` |
| too few registers for the parameters | `MethodDef` | `IllegalArgumentException` |
| bad `<init>`/`<clinit>` name or flags | `MethodDef` | `IllegalArgumentException`, one per rule (`<init>` static, `<init>` not `void`, `<clinit>` not static, `<clinit>` not `()V`, wrong name, constructor without a body, `<init>` with `final`/`synchronized`/`bridge`) |
| register count, try-block range, address and unit-count violations | `MethodImplementation`, `TryBlock`, `ExceptionHandler` | `IllegalArgumentException` (ranges in model-bodies.md) |
| malformed type descriptor | `TypeId` | `IllegalArgumentException` (type descriptor or shorty) |
| `void` array (`array(1)` on `V`, `ofName("void[]")`) | `TypeId` | `IllegalArgumentException` (a `void` array is not a valid type) |
| malformed proto descriptor | `ProtoId` | `IllegalArgumentException` (not a proto descriptor, or a bad argument or return type) |
| empty proto descriptor (`of("")`) | `ProtoId` | `IllegalArgumentException` (empty descriptor) |
| `void` parameter | `ProtoId`, `MethodDef`, `Parameter` | `IllegalArgumentException` (a `void` parameter is not allowed; `ProtoId` names the index) |
| malformed field or method descriptor | `FieldId`, `MethodId` | `IllegalArgumentException` (not a field or method descriptor) |
| primitive declaring class | `FieldId`, `MethodId` | `IllegalArgumentException` |
| member kind vs handle kind | `MethodHandleId` | `IllegalArgumentException` naming the required class (`NullPointerException` for a `null` kind or member) |
| malformed method-handle descriptor | `MethodHandleId` | `IllegalArgumentException` (not a handle descriptor, or an unknown handle type) |

## Aliasing: `raw` adopts and freezes

`of` returns unmodifiable `List`s and frozen `IndexedSet`s over immutable elements, so an object
built with `of` never changes. Unmodifiable is not the same as a snapshot: the `IndexedMap` views
`keySet`, `entrySet` and `values` are live over their parent, so a mutable parent's changes appear
in them at once (collections.md), while every collection the model factories return or adopt is
frozen or unmodifiable and never changes. `raw` adopts your set as the model's storage and freezes
it in the same call: the content reaches the model without a copy, and the reference you kept starts
throwing `UnsupportedOperationException` on mutation - the contract is enforced, not trusted.
The `ClassDef.raw` interface list is the exception - it is copied into a new
unmodifiable, de-duplicated list, so later changes to the caller's list do not reach the class.

| Rule | Why |
|---|---|
| after `of`, keep the result and drop the input | the result is immutable and self-contained; treat the input as consumed |
| after `raw`, drop your reference or treat it as frozen | the model stores the set itself, sealed; your reference refuses mutation (`ClassDef` interfaces are copied) |

`unchecked` also skips the `ACC_CONSTRUCTOR` normalisation: `MethodDef.unchecked("<init>", …)`
gives `isConstructor() == false`, `raw` adds the flag.

## Example

```java
MethodDef oldBody = MethodDef.of("m", TypeId.V, List.of(), 0x9, 0,
        MethodImplementation.of(1, List.of(InstructionN0x.of(Opcode.NOP)), List.of(),
                List.of()), List.of());
MethodDef newBody = MethodDef.of("m", TypeId.V, List.of(), 0x9, 0,
        MethodImplementation.of(1, List.of(), List.of(), List.of()), List.of());

System.out.println(oldBody.compareTo(newBody));   // 0, same dex slot
System.out.println(oldBody.equals(newBody));      // false, bodies differ
ArrayIndexedSet<MethodDef> set = new ArrayIndexedSet<>();
set.add(oldBody);
System.out.println(set.add(newBody));             // false, keeps oldBody
```

Up: [SKILL.md](../SKILL.md)
