# Full ASM

> **正在开发中** — 版本 `0.1.0`。

一个零依赖、纯 Java 的字节码操作库。仅用 JDK（Java 8 兼容字节码）解析与重写
class 文件，因此不携带任何第三方许可证，可用于任何许可证的项目（含 Unlicense）。支持 **JDK 1.0**（major 45.0）至 **JDK 27**
（major 71）的 class 文件，包括旧式字节码（`jsr`/`ret`、Java 6 之前的
无 `StackMapTable` class 文件）以及现代常量池特性（`CONSTANT_Dynamic`、
`invokedynamic`）。

## 功能（开发中）

- class 文件解析与写出（常量池、属性、指令）
- 可变指令 IR（`InsnList`）与结构化编辑
- 覆盖完整 JVM 指令集，JDK 1.0 至 JDK 27

## 构建

需要 JDK 8 或更高版本以及 Gradle。

- `gradle build`（或 `gradlew build`）
- 产物：`build/libs/full-asm-0.1.0.jar`

## 许可证

[Unlicense](LICENSE) —— 已贡献至公有领域。
