# Full ASM

<p align="center">
  <a href="README.md"><img src="https://raw.githubusercontent.com/848488489-ff/svg-assets/main/lang/english.svg" alt="English"></a>
  <a href="README_zh_cn.md"><img src="https://raw.githubusercontent.com/848488489-ff/svg-assets/main/lang/chinese.svg" alt="Chinese"></a>
</p>

<p align="center">
  <img src="https://raw.githubusercontent.com/848488489-ff/svg-assets/main/licenses/unlicense.svg" alt="license Unlicense">
  <img src="https://raw.githubusercontent.com/848488489-ff/svg-assets/main/meta/jdk-8.svg" alt="runs on JDK 8+">
  <img src="https://raw.githubusercontent.com/848488489-ff/svg-assets/main/tech/java.svg" alt="pure Java">
  <img src="https://raw.githubusercontent.com/848488489-ff/svg-assets/main/meta/cross-platform.svg" alt="cross-platform">
</p>

A dependency-free, pure-Java bytecode manipulation library. It parses and
rewrites **Java class files from JDK 1.0 (major 45.0) through JDK 28 preview
(major 72, minor 0xFFFF)** using only the JDK. The library itself is compiled
to Java 8 bytecode (`--release 8`) and runs on any JDK 8+, so it carries no
third-party license and can be used in projects under any license, the
Unlicense included.

It understands old-style bytecode (`jsr`/`ret`, pre-Java-6 class files without
`StackMapTable`), modern constant-pool additions such as
`CONSTANT_Dynamic`, `invokedynamic`, `record`/`sealed`, and nestmate access
(`NestHost`/`NestMembers`), and JDK 28 preview class-file changes
(`ACC_IDENTITY` for value classes, `ACC_STRICT_INIT` for strict field
initialization) — all version bits pass through byte-exactly.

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
  preserve semantics and bytecode correctness. Two fidelity fixes worth noting:
  `iinc` write-back is wide/narrow adaptive (a `WIDE iinc`'s 16-bit constant is
  no longer truncated to 8 bits), and `StackMapTable` append/chop frames are
  derived from the method's initial locals so they match what the JVM expects.
- **Mutable IR**: `InsnList` doubly-linked list with every node type
  (`Insn`/`IntInsn`/`VarInsn`/`TypeInsn`/`FieldInsn`/`MethodInsn`/
  `InvokeDynamicInsn`/`LdcInsn`/`IincInsn`/`MultiANewArrayInsn`/`JumpInsn`/
  `TableSwitchInsn`/`LookupSwitchInsn`/`Label`).
- **Zero dependencies**: JDK only, targeting Java 8 (`--release 8`).

## Validation

Round-trip (parse → write → re-parse → JVM load & execute) has been verified on:

- **every class-file version** major 45–72 (JDK 1.0 → JDK 28): a real class was
  patched to each major version, round-tripped, and loaded & executed
  on the JVM — all pass, version preserved exactly;
- **real classes from 7 JDKs**: JDK 8 (major 52), 11 (55), 17 (61), 21 (65),
  25 (69), 26 (70), 27 (71) — each round-trips and produces identical output;
- JDK 28 preview (major 72, minor 0xFFFF) with `ACC_IDENTITY` / `ACC_STRICT_INIT`;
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
- Output: `build/libs/full-asm-1.0.3.jar`

## License

[Unlicense](LICENSE) — released into the public domain.
