# TK-002 核心包混淆：怎么开、怎么关、崩了怎么查

- 状态：已实现（默认关）｜首次：2026-10-16｜最近复发：无｜耗时：1 轮
- 关键词：混淆 obfuscate obfuscateCores ewObfuscate ewObfuscateLines obfmap 映射表 堆栈看不懂 B2 sealCores reobfJar
- 牵涉模块：`build.gradle`（`obfuscateCores` 任务、`obftool` 源码集）、`tools/seal/obf/`、`tools/seal/obfuscate-keep.txt`
- 相关任务卡 / 经验：[PL-001](../../docs/ai/plans/PL-001-review-20261015.md) #15（B2）、`tools/seal/README.md`（整合线）、[EW-14 封存](../../docs/ai/tasks/2026-10-15-ew14-seal-tool.md)；代码合入 `integrate-20261014@c0f39e1`

## 给 Grok 4.6：开、关
| 要什么 | 命令 | 结果 |
|---|---|---|
| **关（默认，日常部署就用这个）** | `gradlew reobfJar --offline` | 任务图里根本没有 `obfuscateCores`，流程同以前：`reobfJar → sealCores` |
| 开（发布包） | `gradlew reobfJar --offline -PewObfuscate=true` | `reobfJar → obfuscateCores → sealCores` |
| 开 + 去行号（更难读，崩溃只剩方法名） | 再加 `-PewObfuscateLines=true` | 同上，额外删 `LineNumberTable` |

- 开关只认**命令行属性**这一处约定。不要把 `ewObfuscate=true` 写进 `gradle.properties`（`findProperty` 也会读它，会让以后每次构建都偷偷混淆）。若发现已写，删掉或改 `false`。
- 判断这次有没有混淆：构建输出有 `obfuscate [...]`、`obfuscated <jar> classes=… renamedClasses=… members=… lines=kept|stripped`、`mapping <jar>.obfmap.txt` 三行就是开了；没有就是关。**deploy-log 那一行写明 `obf=on|off`（开时再写 `lines=kept|stripped`）**。
- 用户没明确说"出发布包/要混淆"时一律用关。实测、排错、GT 类部署都用关。

## 映射表（开了才有）
- 位置：`build/libs/<jar>.obfmap.txt`（在 jar 旁边，不在 jar 里）。下次构建会覆盖。
- **每次混淆部署后立刻复制到仓库外的本机目录**（建议 `D:/5-release-maps/<提交号前 12 位>/`），deploy-log 只写位置和 SHA-256 前 8 位。映射表等于源码名字表：**不入 git、不发聊天、不贴卡**。
- 格式：`class <内部类名>` 下逐行 `旧名 -> 新名`。查崩溃：堆栈里核心包类的方法名在映射表右边列里反查即可；类名从不改，所以先按类名定位。

## 不变量（以后改代码不能破坏）
- 不带 `-PewObfuscate=true` 时，`obfuscateCores` 不得进入任务图，`sealCores` 不得依赖它（默认部署流程与混淆前逐字节同流程）。
- 开启时顺序固定：`reobfJar`（已是 SRG 名）之后、`sealCores` 之前；封存的三个 `*Work` 类先混淆后加密。
- 只改核心包（`radar`、`sensor`、`flight`(+`prediction`)、`guidance`(+`aam`)、`aam`、`ew`）里的 **private** 字段/方法；类名、public/protected/包可见成员、记录组件、枚举常量、`serialVersionUID`、合成/`lambda$`/`access$` 成员一律不动。
- 被反射按名字访问的私有成员必须进 `tools/seal/obfuscate-keep.txt`（新增 `getDeclaredField("…")`/`getDeclaredMethod("…")` 指向核心包私有成员时同步加）。
- 不新增远程依赖：ASM 取自 Gradle/ForgeGradle 自身类路径，`--offline` 可用；找不到就让 `obfuscateCores` 明确失败，不影响默认构建。
- 输出确定：同一输入 jar → 同样的改名和映射表。

## 无效试法
- ProGuard/外部混淆器：要联网下载依赖，违反 `--offline`；且会动公开名和类名，Forge 注册/Mixin/反射会坏。未采用。

## 回归保护
- `tools/ai/test_obfuscate_cores.py`：行为不变、私有名已改、公开名保留、记录/保留名单/非核心包不动、映射表只列核心成员、两次输出一致。
- 运行时：开启混淆的包进档后日志仍应有 EW-14 三行 `sealed kernel` 与 VS-01 自检行；缺任何一行或出现 `NoSuchFieldException`/`NoSuchMethodException` 指向核心包 → 先用关的包复现，复现不了就是保留名单漏了，补 `obfuscate-keep.txt`。

## 复发记录
（无）
