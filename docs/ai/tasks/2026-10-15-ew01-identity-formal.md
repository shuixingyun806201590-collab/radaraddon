# EW-01 构建身份行 + 正式化 Early Warning 1.0.0

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。
> 零返工一次通过 +10 分（[scoreboard](../scoreboard.md)）。报告与事实不符、删验收、没推送说推送，扣分比返工重。

- 状态：草稿（审卡：修后开工）
- 来源：[PL-001](../plans/PL-001-review-20261015.md) #1 + #13（同卡）
- 执行：Grok 4.6 / xhigh；允许替代：Grok 4.7 / xhigh
- 准入：本机 D:/5 能 `compileJava --offline` 与 `reobfJar --offline`、能推送 GitHub
- 审查：Claude Opus 5.5 / 高（不是本卡作者会话）；专责验收：无
- 基线：`integrate-20261014@b1008b4`｜分支名：`ew01-identity`
- 部署：本卡不部署（合并后由 [EW-02](2026-10-15-ew02-build-deploy.md) 部署）
- 相关技术卡：TK-001（"用 jar 里有没有某类判断版本"是无效试法；同名 jar 多次覆盖）
- 不许碰：modid `radaraddon`、所有注册名、语言**键**、存档键、网络包、`seal` 密钥逻辑（EW-03 管）

## 1 目标与玩家可见结果
每个 jar 都能说出自己是哪个提交；对外名字变成 Early Warning 1.0.0，许可证不再允许随意复制。
看得见：日志第一屏有一行 `Early Warning 1.0.0 build=<提交>`；崩溃报告里有同一行；模组列表显示 Early Warning 1.0.0；mods 目录里是 `early-warning-1.0.0.jar`。

## 2 已证事实
- `build.gradle:7` `version='1.5.5'`；`:11` `archivesName='radar-standalone'`；`:52` sealCores 写死 `radar-standalone-${project.version}.jar`；manifest（`:20–30`）无提交号。
- `mods.toml:3` `license="MIT"`；`:8` `displayName="VS2 Search Radar"`；`:10` `authors="YourName"`。
- 协议常量：主 `RadarAddonNetwork.PROTOCOL_VERSION="356"`（有 `protocol()`）；`EoNetwork.VERSION="4"`（public）；`MunitionNetwork.VERSION="6"`、`ExtNetwork.PROTOCOL="1"`、`RcwsNetwork.PROTOCOL="1"`、`DsAssetChannel="7"`、`DsFigurineChannel="5"`、`DsPolicyChannel="11"` 均 private。
- `RadarAddonNetwork.java:503` 已在注册时往 agent.jsonl 写 `protocol 356 packets=…`，但没有提交号。
- `WorldTelemetry.java:77` 已用 `CrashReportCallables.registerCrashCallable`，照此写法。
- `tools/ai/workspace.py:139,178` 写死 `radar-standalone-1.5.5.jar`；`deploy_log` 在没给 `--commit` 时填"推断"并照常记账。
- 部署日志 10-14 全部是"推断"提交（[deploy-log](../deploy-log.md)）；10-15 三包身份三种说法——这是本卡要终结的问题。

## 3 设计（定死）
**A. 构建时写入身份**（`build.gradle`）
- `version = '1.0.0'`；`archivesName = 'early-warning'`；sealCores 改用 `"build/libs/early-warning-${project.version}.jar"`。
- 新任务 `writeBuildInfo`：执行 `git rev-parse --short=12 HEAD` 与 `git status --porcelain`，生成 `build/generated/buildinfo/radaraddon/build.properties`：
  ```
  version=1.0.0
  commit=<12 位>          # git 不可用写 unknown
  dirty=true|false        # porcelain 非空即 true
  built=<ISO 时间>
  ```
  加进 `sourceSets.main.resources.srcDir`，`processResources dependsOn writeBuildInfo`。manifest 加 `'Implementation-Commit': <同一 commit>`。
**B. 运行时打印**
- 新顶层类 `com.yourname.radaraddon.BuildIdentity`（纯 Java，无 MC 依赖，可单测）：
  - `static Properties load(InputStream)`；读不到则 commit=unknown、dirty=true。
  - `static String line(Properties p, Map<String,String> protocols)` → `Early Warning 1.0.0 build=abc123def456 dirty=false protocols main=356 eo=4 munition=6 ext=1 rcws=1 dsAsset=7 dsFigurine=5 dsPolicy=11`（`protocols` 按插入顺序）。
- 上述 private 协议常量各加 `public static String protocol()`（只读 getter，不改值）。
- `RadarAddonMod` 的 `FMLCommonSetupEvent` 里：拼 `protocols`、`LOGGER.info(line)`、写一条 agent.jsonl（cat=net, err=OK, msg=line）、`CrashReportCallables.registerCrashCallable("Early Warning build", () -> line)`。双端都打。
**C. 正式化**（只改显示，不改键）
- `mods.toml`：`license="All Rights Reserved"`；`displayName="Early Warning"`；`description="Early Warning: Devastating Strike — radar, electro-optical targeting, guided munitions and naval warfare for Valkyrien Skies."`；`authors="milukuT"`（用户 2026-10-15 给定）。
- 根目录新增 `LICENSE`：All Rights Reserved（中英两段：版权所有；未经书面许可不得复制、修改、再分发、反编译用于再发布；整合包内随包分发需作者许可）。`README.md` 顶部名称与许可同步。
- `pack.mcmeta` description → `Early Warning resources`。
- 语言**值**：`zh_cn` 里 `itemGroup.radaraddon*`、`key.categories.radaraddon` 的"雷达附属"→"预警线"；`en_us` 对应值 → "Early Warning"。键名不动。
**D. 部署工具**（`tools/ai/workspace.py`）
- jar 名从 `build.gradle` 的 version/archivesName 读，不再写死。
- `deploy-log`：`--commit` 必填；从每个目标 jar 内读 `radaraddon/build.properties`，`commit` 与 `--commit` 前缀不一致、`dirty=true`、读不到，**任一即拒记并退出非 0**；协议列写 jar 内身份行的全部协议。
- 新增检查：目标 mods 目录同时存在 `radar-standalone-*.jar` 与 `early-warning-*.jar` 时报错（两个同 modid 的 jar 会让 Forge 启动失败），提示只删旧名这一个文件。
- `AGENTS_DEV_ENV.md`、`README.md` 里的产物名同步。
**明确不做**：logo/图标（等 UI 卡）；混淆与钥匙（EW-03/后续）；任何玩法改动。

## 4 验收（不许删改）
1. `tools/ai/test_build_identity.py`（新）编译真实 `BuildIdentity`：完整 properties → 期望行逐字相等；缺文件 → `build=unknown dirty=true`；协议顺序保持。**交付时演示：把 `line()` 改回不含 commit，测试失败。**
2. `tools/ai/test_workspace.py` 增用例（用临时 zip 冒充 jar）：无 `--commit` 拒；dirty 拒；提交不符拒；一致则写入一行且协议列含 `eo=4`；新旧两个 jar 同在报错。
3. `compileJava --offline`、`reobfJar --offline`（含 sealCores）成功，产物为 `build/libs/early-warning-1.0.0.jar`，包内有 `radaraddon/build.properties` 且 `dirty=false`（干净工作树构建）。
4. `python tools/ai/workspace.py check` 无新增失败。
5. 游戏内（交 EW-02 实测清单）：日志身份行与部署日志提交号一致；模组列表 Early Warning 1.0.0；旧存档照常进；按住 F3+C 10 秒触发调试崩溃，崩溃报告含 `Early Warning build` 段。

## 5 自检（交付前逐条勾）
- [ ] 已推送，提交号：
- [ ] compileJava / reobfJar 输出末几行
- [ ] 验收 1、2 通过数；验收 1 的反例失败输出
- [ ] 无吞异常；`BuildIdentity` 读失败走 unknown 而不是抛出
- [ ] 协议 / 存档键 / 注册 ID：未改（只加 getter）
- [ ] `git merge-tree --write-tree origin/integrate-20261014 HEAD` 冲突列表
- [ ] 未违反 TK-001 不变量

## 6 结果（执行者填）

## 7 风险与未知
- 旧名 jar 若留在 mods，Forge 会报重复 modid；EW-02 部署步骤必须先删旧名。

## 8 审查结论（审查者填）

**审卡 2026-10-15 Opus 5.5：修后开工**（只审卡；[审卡记录](../reviews/2026-10-15-ew-card-review.md)）。第 2 段事实属实。改卡后开工，不再复审：
1. 中：漏了第 9 个通道 `bread_mw`（`MianbaosModernwarfareMod.java:61`，协议 "1"），身份行与验收 1 加 `bread=1`。
2. 中：`writeBuildInfo` 要写 `outputs.upToDateWhen{false}`，否则留旧 commit；验收 3 加"两次提交 commit 都变"。
3. 中：`WorldTelemetry.java:289-290` 写死了 `1.5.5` 和 `268`，改成从 BuildIdentity 读。
4. 中（用户已答）：`bread/` 移植自 jhf13 的「面包军火库」。LICENSE 要把这部分单列出来：版权归 jhf13，不在 ARR 范围内；mods.toml 加 `credits`；先确认已有 jhf13 的再分发许可。
5. 低：dirty 默认值、前缀比较方向、`AGENTS_DEV_ENV.md:24`、语言值只换前缀，见审卡记录 5–9。
