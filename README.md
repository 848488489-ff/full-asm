# Full ASM

A dependency-free, pure-Java bytecode manipulation library. It parses and
rewrites Java class files using only the JDK (Java 8 compatible bytecode), so
it carries no third-party license and can be used in projects under any
license, the Unlicense included.

It understands class files from **JDK 1.0** (major version 45.0) through
**JDK 27** (major version 71), including old-style bytecode (`jsr`/`ret`,
pre-Java-6 class files without `StackMapTable`) and modern constant-pool
additions such as `CONSTANT_Dynamic`, `invokedynamic`, `record`/`sealed`,
and nestmate access (`NestHost`/`NestMembers`).

## Features

- **Parsing** (`ClassParser`): every constant-pool tag (including `MethodHandle`,
  `MethodType`, `Dynamic`, `InvokeDynamic`, `Module`, `Package`); two-pass
  instruction decoding (jump targets / `tableswitch` / `lookupswitch` relative
  offsets, `wide` prefix, legacy `jsr`/`ret`); `Code` attributes (exception
  table, line numbers, local variables, full `StackMapTable` frame parsing);
  structured attributes (annotations, `Signature`, `SourceFile`,
  `BootstrapMethods`, `InnerClasses`, `EnclosingMethod`, `NestHost`/`NestMembers`,
  `Record`, `PermittedSubclasses`, `Module*`); unknown attributes kept as raw bytes.
- **Writing** (`ClassWriter`): constant-pool deduplication by value, instruction
  layout and offset recomputation (including switch 4-byte alignment and
  `invokeinterface` argument count), differential `StackMapTable` frame
  rewriting, annotation-tree rewriting, attribute reconstruction — round-trips
  preserve semantics and bytecode correctness.
- **Mutable IR**: `InsnList` doubly-linked list with every node type
  (`Insn`/`IntInsn`/`VarInsn`/`TypeInsn`/`FieldInsn`/`MethodInsn`/
  `InvokeDynamicInsn`/`LdcInsn`/`IincInsn`/`MultiANewArrayInsn`/`JumpInsn`/
  `TableSwitchInsn`/`LookupSwitchInsn`/`Label`).
- **Zero dependencies**: JDK only, targeting Java 8 (`--release 8`).

## Validation

Round-trip (parse → write → re-parse → JVM load & execute) has been verified on:

- **every class-file version** major 45–71 (JDK 1.0 → JDK 27): a real class was
  patched to each of the 27 major versions, round-tripped, and loaded & executed
  on the JVM — all 27/27 pass, version preserved exactly;
- **real classes from 7 JDKs**: JDK 8 (major 52), 11 (55), 17 (61), 21 (65),
  25 (69), 26 (70), 27 (71) — each round-trips and produces identical output;
- JDK 1.0 (major 45.0, with `jsr`/`ret`, no `StackMapTable`) compiled samples;
- Java 8 (lambdas/method refs, annotations, generics, `StackMapTable`);
- Java 21 (`record`/`sealed`/switch pattern matching, `PermittedSubclasses`);
- **all 1619 classes of a Minecraft mod obfuscated with the strongest
  Zelix KlassMaster settings** (string encryption, control-flow obfuscation,
  reflection obfuscation, exception obfuscation, JNI native declarations)
  round-tripped successfully.

## Build

Requires JDK 8 or newer and Gradle.

- `gradle build` (or `gradlew build`)
- Output: `build/libs/full-asm-1.0.jar`

## License

[Unlicense](LICENSE) — released into the public domain.
