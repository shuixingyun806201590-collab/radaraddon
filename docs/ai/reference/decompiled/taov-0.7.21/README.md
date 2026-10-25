# TAOV 0.7.21：精确 jar 研究归档

- 输入：用户提供 `The Adventure of Valkyrien-Skies Forge-1.20.1-0.7.21-all.jar`，62,167,355 字节。
- SHA-256：`81911adf32859ee52ec2835fdf3922f14f250d15edeb26b370c76a954ab1b75d`。
- 元数据：`taov_core` / 0.7.21；Rew1nd、Cainiao1053；All Rights Reserved。
- 反编译：Vineflower 1.10.1 / Java 17；2,273 个 class 对应 1,844 个 Java 文件。
- 结论入口：[研究主卡](../../../tasks/2026-10-25-taov-controlcraft-ai-study.md)。源码未接入 radaraddon 构建，未修改游戏。

## 内容

`src/` 保留反编译输出。`jar-inventory.json` 列出原 jar 所有非目录条目的路径、长度和 CRC32；内嵌依赖 jar 仅列清单，不递归反编译。`metadata/` 保留 mods.toml、manifest、内嵌依赖声明和 Mixin 配置。`resources/` 保留 AI 生成配置、12 份实际 AI 蓝图 NBT 及相关方块/模型 JSON；不复制无关贴图、音频。NBT 方块清单见[蓝图证据](../../../reviews/taov-controlcraft-20261025/evidence/taov-blueprint-controllers.json)。

`bytecode/` 为选定入口的 `javap -c -p` 输出，用于交叉核对反编译语义。`decompilation-warnings.txt` 保留反编译器警告，不等同运行错误。`provenance.json` 记录工具与来源；`manifest.json` / `SHA256SUMS` 覆盖本目录除这两份清单自身外的所有文件，`coverage.json` 记录每个 class 对应的 Java 路径。

## 重现与限制

在独立输出目录运行（参数中的路径由使用者填入）：

```text
java -Xmx3G -jar vineflower-1.10.1.jar --folder --skip-extra-files=true --thread-count=4 --log-level=warn <input.jar> <output/src>
javap -c -p -classpath <input.jar> <完整类名>
```

退出码0；出现 VariableTicker 的 lambda 重复处理警告，最终源码未检测到 Vineflower 方法失败占位。逐 class 来源覆盖和关键方法字节码核对不等于重新编译整个模组，更不等于游戏运行通过。混淆的 Minecraft 方法名、泛型/类型推断、匿名类形态可能不同于作者源代码。

从仓库根运行：

```text
python docs/ai/reviews/taov-controlcraft-20261025/evidence/verify-reference.py
```

该检查验证文件哈希、清单覆盖与 class→Java 映射；不验证 AI 的实机行为。
