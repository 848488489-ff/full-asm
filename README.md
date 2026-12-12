# Full ASM

> **Under active development** — version `0.1.0`.

A dependency-free, pure-Java bytecode manipulation library. It parses and
rewrites Java class files using only the JDK (Java 8 compatible bytecode), so
it carries no third-party license and can be used in projects under any
license, the Unlicense included. It understands class files from **JDK 1.0**
(major version 45.0) through **JDK 27** (major version 71), including old-style
bytecode (`jsr`/`ret`, pre-Java-6 class files without `StackMapTable`) and
modern constant-pool additions such as `CONSTANT_Dynamic` and `invokedynamic`.

## Features (in progress)

- Class file parser and writer (constant pool, attributes, instructions)
- Mutable instruction IR (`InsnList`) with structural editing
- Coverage of the full JVM opcode set, JDK 1.0 through JDK 27

## Build

Requires JDK 8 or newer and Gradle.

- `gradle build` (or `gradlew build`)
- Output: `build/libs/full-asm-0.1.0.jar`

## License

[Unlicense](LICENSE) — released into the public domain.
