# Full ASM

<p align="center">
  <a href="README.md"><img src="https://raw.githubusercontent.com/848488489-ff/svg-assets/main/lang/english.svg" alt="English"></a>
  <a href="README_zh_cn.md"><img src="https://raw.githubusercontent.com/848488489-ff/svg-assets/main/lang/chinese.svg" alt="Chinese"></a>
</p>

<p align="center">
  <img src="https://raw.githubusercontent.com/848488489-ff/svg-assets/main/licenses/unlicense.svg" alt="license Unlicense">
  <img src="https://raw.githubusercontent.com/848488489-ff/svg-assets/main/meta/jdk-8.svg" alt="运行于 JDK 8+">
  <img src="https://raw.githubusercontent.com/848488489-ff/svg-assets/main/tech/java.svg" alt="纯 Java">
  <img src="https://raw.githubusercontent.com/848488489-ff/svg-assets/main/meta/cross-platform.svg" alt="跨平台">
</p>

一个零依赖、纯 Java 的字节码操作库。它仅用 JDK 解析与重写 **JDK 1.0（major 45.0）
至 JDK 28 预览（major 72，minor 0xFFFF）** 的 Java class 文件。库本身以 Java 8
字节码（`--release 8`）编译，可在任何 JDK 8+ 上运行，因此不携带任何第三方许可证，
可用于任何许可证的项目（含 Unlicense）。

支持旧式字节码（`jsr`/`ret`、Java 6 之前的无 `StackMapTable` class 文件）、现代
常量池特性（`CONSTANT_Dynamic`、`invokedynamic`、`record`/`sealed`/嵌套访问
`NestHost`/`NestMembers`），以及 JDK 28 预览的类文件改动（Value Class 的
`ACC_IDENTITY`、严格字段初始化的 `ACC_STRICT_INIT`）——所有版本位均按字节精确透传。

## 功能

- **解析**（`ClassParser`）：常量池全部 tag（含 `MethodHandle`/`MethodType`/`Dynamic`/
  `InvokeDynamic`/`Module`/`Package`）、两遍指令解码（跳转目标/`tableswitch`/`lookupswitch`
  相对偏移、`wide` 前缀、旧式 `jsr`/`ret`）、Code 属性（异常表、行号表、局部变量表、
  `StackMapTable` 帧完整解析）、结构化属性（注解、`Signature`、`SourceFile`、
  `BootstrapMethods`、`InnerClasses`、`EnclosingMethod`、`NestHost`/`NestMembers`、
  `Record`、`PermittedSubclasses`、`Module*`），未知属性保留原始字节。
- **写出**（`ClassWriter`）：常量池按值去重构、指令布局与重算偏移（含 switch 4 字节
  对齐、`invokeinterface` 参数计数）、`StackMapTable` 差分帧重写、注解树重写、
  属性重建，round-trip 保持语义与字节码正确性。两个值得注意的保真修复：
  `iinc` 写回宽窄自适应（`WIDE iinc` 的 16 位常量不再被截断为 8 位），
  且 `StackMapTable` 的 append/chop 帧以方法初始局部变量为基准，与 JVM 期望一致。
- **可变 IR**：`InsnList` 双向链表、全部节点类型（`Insn`/`IntInsn`/`VarInsn`/
  `TypeInsn`/`FieldInsn`/`MethodInsn`/`InvokeDynamicInsn`/`LdcInsn`/`IincInsn`/
  `MultiANewArrayInsn`/`JumpInsn`/`TableSwitchInsn`/`LookupSwitchInsn`/`Label`）。
- **零依赖**：仅使用 JDK，编译目标 Java 8（`--release 8`）。

## 验证

round-trip（解析 → 写出 → 重解析 → JVM 加载执行）已通过：

- **每一个 class 文件版本** major 45–72（JDK 1.0 → JDK 28）：把真实类补丁成
  每个 major 版本逐一 round-trip，并在 JVM 上加载执行 —— 全部通过，版本号精确保留；
- **7 个真实 JDK 编译的类**：JDK 8（major 52）、11（55）、17（61）、21（65）、
  25（69）、26（70）、27（71）—— 逐一 round-trip 且运行输出一致；
- JDK 28 预览（major 72，minor 0xFFFF），含 `ACC_IDENTITY` / `ACC_STRICT_INIT`；
- JDK 1.0（major 45.0，含 `jsr`/`ret`、无 `StackMapTable`）编译样本；
- Java 8（lambda/方法引用、注解、泛型、`StackMapTable`）；
- Java 21（`record`/`sealed`/switch 模式匹配、`PermittedSubclasses`）；
- **Zelix KlassMaster 最强混淆的 Minecraft 模组（1619 个类）全部 round-trip 成功**，
  含字符串加密、控制流混淆、反射混淆、异常混淆、JNI native 声明。

## 构建

需要 JDK 8 或更高版本以及 Gradle。

- `gradle build`（或 `gradlew build`）
- 产物：`build/libs/full-asm-1.0.3.jar`

## 许可证

[Unlicense](LICENSE) —— 已贡献至公有领域。
