# ControlCraft 2.25.6：精确 jar 研究归档

- 输入：用户提供 `Control Craft Forge-1.20.1-2.25.6-all.jar`，4,711,005 字节。
- SHA-256：`5491ebf8ddaa24bf4e728f5d5539593cdf152014a66dc4e17d801926ae7543e0`。
- 元数据：`vscontrolcraft` / 2.25.6；Rew1nd；All Rights Reserved。
- 反编译：Vineflower 1.10.1 / Java 17；1,176 个 class 对应 807 个 Java 文件。
- 结论入口：[研究主卡](../../../tasks/2026-10-25-taov-controlcraft-ai-study.md)。[公开上游](https://github.com/Rew1nd-dev/Control-Craft)可帮助理解设计，但未将当前上游分支假定为这个 jar 的准确源码。

## 内容和校验

`src/` 是反编译 Java，保留包名；内部类通常并入外层类。真实类名可含前导 `$`，不能简单用第一个 `$` 截断计算源文件数。`jar-inventory.json` 列出原 jar 全部非目录条目；内嵌 jar 不递归反编译。`metadata/` 保留模组、manifest、内嵌依赖和 Mixin 声明。`provenance.json` 保存来源和工具信息。

`manifest.json` / `SHA256SUMS` 覆盖本目录除两份清单自身外的文件；`coverage.json` 是逐 class 的 Java 归属映射。研究证据和可独立运行的校验器在 [evidence](../../../reviews/taov-controlcraft-20261025/evidence/)。不纳入 radaraddon 编译，不替换运行 jar。

## 反编译异常及恢复

全量命令：

```text
java -Xmx2G -jar vineflower-1.10.1.jar --folder --skip-extra-files=true --thread-count=4 --log-level=warn <input.jar> <output/src>
```

首次整体退出码0，但 `CimulinkUIFactory.createFunctionsScreen` 出现 StackOverflowError，说明退出码本身不代表所有方法成功。仅加 `-Xss16m` 仍失败；对原 jar 用 `--only` 限定该类，再关闭泛型重建后恢复成功。本归档仅用恢复输出替换该 Java，其余保持全量输出；没有修改原字节码。

```text
java -Xmx2G -Xss16m -jar vineflower-1.10.1.jar --folder --skip-extra-files=true --thread-count=4 --log-level=warn --decompile-generics=false --only=com/verr1/controlcraft/content/gui/factory/CimulinkUIFactory <input.jar> <recovery-output>
```

初次异常摘要见 `decompilation-warnings.txt`，恢复条件见 `provenance.json`。最终全树未检测到 Vineflower 方法失败占位；没有宣称重新编译这个模组或进行 VS 游戏实测。

从仓库根执行 `python docs/ai/reviews/taov-controlcraft-20261025/evidence/verify-reference.py` 可验证档案完整性，不能用它替代飞行/武器行为测试。
