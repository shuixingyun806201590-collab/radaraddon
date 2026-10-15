# EW-01 构建身份行 + 正式化 Early Warning 1.0.0

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。
> 零返工一次通过 +10 分（[scoreboard](../scoreboard.md)）。报告与事实不符、删验收、没推送说推送，扣分比返工重。

- 状态：**已合整合线** `integrate-20261014@d79d78d`（代码审查通过，见 [审查](../reviews/2026-10-15-ew01-review.md)）；游戏内验收 5 交 EW-02
- 来源：[PL-001](../plans/PL-001-review-20261015.md) #1 + #13（同卡）
- 执行：Grok 4.6 / xhigh；允许替代：Grok 4.7 / xhigh
- 准入：本机 D:/5 能 `compileJava --offline` 与 `reobfJar --offline`、能推送 GitHub
- 审查：Claude Opus 5.5 / 高（不是执行会话，写卡人可审）；专责验收：无
- 基线：`integrate-20261014@b1008b4`｜分支名：`ew01-identity`
- 部署：本卡不部署（合并后由 [EW-02](2026-10-15-ew02-build-deploy.md) 部署）
- 相关技术卡：TK-001（"用 jar 里有没有某类判断版本"是无效试法；同名 jar 多次覆盖）
- 不许碰：modid `radaraddon`、所有注册名、语言**键**、存档键、网络包、`seal` 密钥逻辑（EW-14 管）

## 1 目标与玩家可见结果
每个 jar 都能说出自己是哪个提交；对外名字变成 Early Warning 1.0.0，许可证不再允许随意复制。
看得见：日志第一屏有一行 `Early Warning 1.0.0 build=<提交>`；崩溃报告里有同一行；模组列表显示 Early Warning 1.0.0；mods 目录里是 `early-warning-1.0.0.jar`。

## 2 已证事实
- `build.gradle:7` `version='1.5.5'`；`:11` `archivesName='radar-standalone'`；`:52` sealCores 写死 `radar-standalone-${project.version}.jar`；manifest（`:20–30`）无提交号。
- `mods.toml:3` `license="MIT"`；`:8` `displayName="VS2 Search Radar"`；`:10` `authors="YourName"`。
- 协议常量：主 `RadarAddonNetwork.PROTOCOL_VERSION="356"`（有 `protocol()`）；`EoNetwork.VERSION="4"`（public）；`MunitionNetwork.VERSION="6"`、`ExtNetwork.PROTOCOL="1"`、`RcwsNetwork.PROTOCOL="1"`、`DsAssetChannel="7"`、`DsFigurineChannel="5"`、`DsPolicyChannel="11"` 均 private。第 9 个通道 `radaraddon:bread_mw`：`bread/MianbaosModernwarfareMod.java:61` `PROTOCOL_VERSION="1"`（private）。
- `RadarAddonNetwork.java:503` 已在注册时往 agent.jsonl 写 `protocol 356 packets=…`，但没有提交号。
- `WorldTelemetry.java:77` 已用 `CrashReportCallables.registerCrashCallable`，照此写法；同文件 `:289-290` 遥测头写死 `"mod","1.5.5"`、`"proto","268"`（旧身份）。
- `settings.gradle:10` `rootProject.name='radar-standalone'`，manifest `Implementation-Title: project.name` 随它。
- `bread/` 是 jhf13 的模组「面包军火库」移植（`bread/BREAD_PORT_README.txt:1`）。用户 2026-10-15：jhf13 在聊天中同意随意使用并提供了源码；聊天记录由用户离线保存，不入库。
- `.gitignore` 是白名单：`libs/`、`tools/seal/` 不入库，不影响 `git status --porcelain`。
- 语言值带后缀：`en_us.json:996-1000,1322`（如 `Radar Addon: Hull`），`zh_cn.json:1050-1054,1388`（如 `雷达附属 · 舰体`）。
- `tools/ai/workspace.py:139,178` 写死 `radar-standalone-1.5.5.jar`；`deploy_log` 在没给 `--commit` 时填"推断"并照常记账；`AGENTS_DEV_ENV.md:20,24` 写着旧产物名和"推断提交须写明「推断」"。
- 部署日志 10-14 全部是"推断"提交（[deploy-log](../deploy-log.md)）；10-15 三包身份三种说法——这是本卡要终结的问题。

## 3 设计（定死）
**A. 构建时写入身份**（`build.gradle`）
- `version = '1.0.0'`；`archivesName = 'early-warning'`；sealCores 改用 `"build/libs/early-warning-${project.version}.jar"`。
- 新任务 `writeBuildInfo`：执行 `git rev-parse --short=12 HEAD` 与 `git status --porcelain`，生成 `build/generated/buildinfo/radaraddon/build.properties`：
  ```
  version=1.0.0
  commit=<12 位>          # git 不可用或命令失败写 unknown，同时 dirty=true
  dirty=true|false        # porcelain 非空即 true
  built=<ISO 时间>
  ```
  加进 `sourceSets.main.resources.srcDir`，`processResources dependsOn writeBuildInfo`。**必须写 `outputs.upToDateWhen { false }`**：只有 outputs 没有 inputs 的任务，Gradle 在输出没变时会跳过，新提交的 jar 会留着旧 commit。
- manifest 加 `'Implementation-Commit': <同一 commit>`，`'Implementation-Title'` 写死 `'Early Warning'`。`settings.gradle` 的 `rootProject.name` 不改（避免 IDE 和 Gradle 缓存路径跟着变）。
**B. 运行时打印**
- 新顶层类 `com.yourname.radaraddon.BuildIdentity`（纯 Java，无 MC 依赖，可单测）：
  - `static Properties load(InputStream)`；读不到则 commit=unknown、dirty=true。
  - `static String line(Properties p, Map<String,String> protocols)` → `Early Warning 1.0.0 build=abc123def456 dirty=false protocols main=356 eo=4 munition=6 ext=1 rcws=1 dsAsset=7 dsFigurine=5 dsPolicy=11 bread=1`（`protocols` 按插入顺序）。
- 上述 private 协议常量（含 `MianbaosModernwarfareMod.PROTOCOL_VERSION`）各加 `public static String protocol()`（只读 getter，不改值）。
- `RadarAddonMod` 的 `FMLCommonSetupEvent` 里：拼 `protocols`、`LOGGER.info(line)`、写一条 agent.jsonl（cat=net, err=OK, msg=line）、`CrashReportCallables.registerCrashCallable("Early Warning build", () -> line)`。双端都打。
- `WorldTelemetry.headerLine`：`mod` 改成 `BuildIdentity` 的 version，新增 `commit` 字段，`proto` 改成 `RadarAddonNetwork.protocol()`。`BuildIdentity` 在 `RadarAddonMod` 里只 load 一次，存成静态只读值供各处引用。
**C. 正式化**（只改显示，不改键）
- `mods.toml`：`license="All Rights Reserved"`；`displayName="Early Warning"`；`description="Early Warning: Devastating Strike — radar, electro-optical targeting, guided munitions and naval warfare for Valkyrien Skies."`；`authors="milukuT"`（用户 2026-10-15 给定）。
- `mods.toml` 加 `credits="Bread munitions ported from 面包军火库 by jhf13, used with permission."`。
- 根目录新增 `LICENSE`：All Rights Reserved（中英两段：版权所有；未经书面许可不得复制、修改、再分发、反编译用于再发布；整合包内随包分发需作者许可）。末尾单列第三方段：`src/main/java/com/yourname/radaraddon/bread/` 及对应资源移植自 jhf13 的「面包军火库」，经 jhf13 许可使用，版权归 jhf13。`README.md` 顶部名称、许可、jhf13 署名同步。
- `pack.mcmeta` description → `Early Warning resources`。
- 语言**值**：`zh_cn` 里 `itemGroup.radaraddon*`、`key.categories.radaraddon` 的值**只把前缀**"雷达附属"换成"预警线"（`雷达附属 · 舰体` → `预警线 · 舰体`）；`en_us` 对应值只把前缀 `Radar Addon` 换成 `Early Warning`（`Radar Addon: Hull` → `Early Warning: Hull`）。键名不动。
**D. 部署工具**（`tools/ai/workspace.py`）
- jar 名从 `build.gradle` 的 version/archivesName 读，不再写死。
- `deploy-log`：`--commit` 必填且至少 7 位十六进制；从每个目标 jar 内读 `radaraddon/build.properties`。提交一致的判定：`arg.startswith(jar12)` 或 `jar12.startswith(arg)`。提交不一致、`commit=unknown`、`dirty=true`、读不到，**任一即拒记并退出非 0**。协议列写 jar 内身份行的全部协议。
- 新增检查：目标 mods 目录同时存在 `radar-standalone-*.jar` 与 `early-warning-*.jar` 时报错（两个同 modid 的 jar 会让 Forge 启动失败），提示只删旧名这一个文件。
- `AGENTS_DEV_ENV.md`、`README.md` 里的产物名同步；`AGENTS_DEV_ENV.md:24` 的"推断提交须写明「推断」"改为"`--commit` 必填，工具核对 jar 内提交，不再接受推断"。
**明确不做**：logo/图标（等 UI 卡）；钥匙（EW-14）与混淆（PL-001 #15）；任何玩法改动。

## 4 验收（不许删改）
1. `tools/ai/test_build_identity.py`（新）编译真实 `BuildIdentity`：完整 properties → 期望行逐字相等（含 `bread=1`）；缺文件 → `build=unknown dirty=true`；`commit=unknown` 的 properties → 行里 `dirty=true`；协议顺序保持。**交付时演示：把 `line()` 改回不含 commit，测试失败。**
2. `tools/ai/test_workspace.py` 增用例（用临时 zip 冒充 jar）：无 `--commit` 拒；dirty 拒；提交不符拒；一致则写入一行且协议列含 `eo=4`；新旧两个 jar 同在报错。
3. `compileJava --offline`、`reobfJar --offline`（含 sealCores）成功，产物为 `build/libs/early-warning-1.0.0.jar`，包内有 `radaraddon/build.properties` 且 `dirty=false`（干净工作树构建）；manifest 有 `Implementation-Commit`。再提交一次（可以是空白文档改动的本地提交，不推送）后重新 `reobfJar`，包内 commit 跟着变成新提交（贴两次 `unzip -p` 输出）。
4. `python tools/ai/workspace.py check` 无新增失败。
5. 游戏内（交 EW-02 实测清单）：日志身份行与部署日志提交号一致；模组列表 Early Warning 1.0.0；旧存档照常进；按住 F3+C 10 秒触发调试崩溃，崩溃报告含 `Early Warning build` 段；`agent.jsonl` 有同一身份行；遥测文件头 `mod=1.0.0`、`commit` 与身份行一致、`proto=356`；创造栏和按键分类显示"预警线 · …" / "Early Warning: …"。

## 5 自检（交付前逐条勾）
- [x] 已推送，提交号：填写后推送 `ew01-identity`（见第 6 段提交列表）
- [x] compileJava / reobfJar 输出末几行
- [x] 验收 1、2 通过数；验收 1 的反例失败输出
- [x] 无吞异常；`BuildIdentity` 读失败走 unknown 而不是抛出
- [x] 协议 / 存档键 / 注册 ID：未改（只加 getter）
- [x] `git merge-tree --write-tree origin/integrate-20261014 HEAD` 冲突列表
- [x] 未违反 TK-001 不变量
- [x] LICENSE 第三方段、`credits`、README 署名 jhf13 三处都有

## 6 结果（执行者填）

工作树 `D:/5-ew01-identity`，分支 `ew01-identity`。**未部署、未覆盖三包。** 验收 5 运行待验，交 EW-02。

**验收 1** `python tools/ai/test_build_identity.py`：`PASS 6 build identity`。完整行逐字：
`Early Warning 1.0.0 build=abc123def456 dirty=false protocols main=356 eo=4 munition=6 ext=1 rcws=1 dsAsset=7 dsFigurine=5 dsPolicy=11 bread=1`

反例：临时去掉 `line()` 里的 `build=<commit>` 后失败：
```
Exception in thread "main" java.lang.AssertionError: want=Early Warning 1.0.0 build=abc123def456 dirty=false protocols main=356 eo=4 munition=6 ext=1 rcws=1 dsAsset=7 dsFigurine=5 dsPolicy=11 bread=1 got=Early Warning 1.0.0 dirty=false protocols main=356 eo=4 munition=6 ext=1 rcws=1 dsAsset=7 dsFigurine=5 dsPolicy=11 bread=1
	at BuildIdentityHarness.main(BuildIdentityHarness.java:35)
```
已改回含 commit；再跑 `PASS 6`。

**验收 2** `python -m unittest test_workspace`（`tools/ai`）：Ran 10 tests OK。新增 5 条：无 `--commit` 拒；dirty 拒；提交不符拒；一致写入且含 `eo=4`；`radar-standalone-*.jar` 与 `early-warning-*.jar` 同目录拒。CLI 无 `--commit` 退出码 2。

**验收 3**
- `compileJava --offline`：`BUILD SUCCESSFUL in 40s`
- `reobfJar --offline`：`BUILD SUCCESSFUL in 1m 43s`；`:sealCores` `sealed ...\early-warning-1.0.0.jar`
- 产物 `build/libs/early-warning-1.0.0.jar`

第一次（提交 `fc7fa00a99ca`，干净树）：
```
version=1.0.0
commit=fc7fa00a99ca
dirty=false
built=2026-10-15T08:48:38.733334500Z
Implementation-Title: Early Warning
Implementation-Version: 1.0.0
Implementation-Commit: fc7fa00a99ca
```

第二次（提交 `d73fcc9d3eba`，干净树，`BUILD SUCCESSFUL in 1m 3s`，writeBuildInfo 未 UP-TO-DATE）：
```
version=1.0.0
commit=d73fcc9d3eba
dirty=false
built=2026-10-15T08:51:28.878269800Z
Implementation-Title: Early Warning
Implementation-Version: 1.0.0
Implementation-Commit: d73fcc9d3eba
```
包内 commit 已从 `fc7fa00a99ca` 变成 `d73fcc9d3eba`。

基线 `RackSeekerTile` 误 import `client.screen.HeadTrackRenderer`（类在 `client` 包）。只改 import 使 integrate 能编；未改 HUD。

**验收 4** `python tools/ai/workspace.py check`：与基线相同，仅既有 `docs/ai/tasks/2026-10-14-missile-authority-ir-rework.md` >8 KiB。本卡未新增失败。

**merge-tree** `git merge-tree --write-tree origin/integrate-20261014 HEAD` → 树 `a77c04d091530430895d600464d1c268d7d8566a`，无冲突文件。

协议常量未改值，只加 `protocol()`。modid/注册名/语言键/存档键/网络包字段编号未动。`settings.gradle` `rootProject.name` 仍为 `radar-standalone`。

## 7 风险与未知
- 旧名 jar 若留在 mods，Forge 会报重复 modid；EW-02 部署步骤必须先删旧名。
- `dirty=false` 只覆盖 git 跟踪的文件；`libs/`、`tools/seal/` 不入库，封存工具本身的版本不在身份里（EW-14 处理）。
- 已经按 MIT 发出去的旧版本没法追溯收回；ARR 只对 1.0.0 起的版本生效。
- `deploy-log` 遇到 `dirty=true` 就拒记，意味着以后**只能在干净工作树上出可部署的包**；共享 `D:/5` 常有别人未提交的改动，部署要用 EW-02 的专用目录 `D:/5-deploy`。
- 验收 3 的两次构建用 `ew01-identity` 分支上的两个真实提交（如 LICENSE、README 各一个），不在共享 `D:/5` 做临时提交（Fable 复审备注 1）。

## 8 审查结论（审查者填）

**审卡 2026-10-15 Opus 5.5：修后开工**（只审卡；[审卡记录](../reviews/2026-10-15-ew-card-review.md)）。第 2 段事实属实。改卡后开工，不再复审：
1. 中：漏了第 9 个通道 `bread_mw`（`MianbaosModernwarfareMod.java:61`，协议 "1"），身份行与验收 1 加 `bread=1`。
2. 中：`writeBuildInfo` 要写 `outputs.upToDateWhen{false}`，否则留旧 commit；验收 3 加"两次提交 commit 都变"。
3. 中：`WorldTelemetry.java:289-290` 写死了 `1.5.5` 和 `268`，改成从 BuildIdentity 读。
4. 中（用户已答）：`bread/` 移植自 jhf13 的「面包军火库」。已有许可（聊天中同意，并给了源码）。LICENSE 单列：经 jhf13 许可使用，版权归 jhf13；mods.toml 加 `credits`。
5. 低：dirty 默认值、前缀比较方向、`AGENTS_DEV_ENV.md:24`、语言值只换前缀，见审卡记录 5–9。

**改卡 2026-10-15**：用户指示由审卡会话（Opus 5.5）按上面 1–5 改卡，已全部落进第 2、3、4、5、7 段。不改目标与范围，按原结论不再复审，可以开工。

**复审 2026-10-15 Fable 5.1：通过，可发 Grok 4.6**（[复审记录](../reviews/2026-10-15-ew-card-rereview-fable.md)）。第 2 段事实逐条核过（9 个通道、遥测旧身份、语言值后缀、工具写死名）；refmap 名固定，改 jar 名不影响 Mixin。两条执行备注不改验收：① 验收 3 的两次构建用 `ew01-identity` 分支上两个真实提交，不在共享 `D:/5` 做临时提交；② `dirty=true` 拒记意味着只能在干净工作树出包，第 7 段加这句，EW-02 必须给专用目录方案。
