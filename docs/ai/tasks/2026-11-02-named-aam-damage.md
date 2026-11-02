# NAAM-1 命名空空弹（R-37M 等）命中/近炸必须出伤害，并让每个拒爆分支留日志

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：待审
- 来源：紧急 bug。用户 11-02："玩家还是反馈说还是有导弹没伤害，好像是 R37"。服务器 0.1.5.4 build=a9742c93（已含 c31d8894 发射舰只认一次）。
- 执行：Claude（本会话，云端；只能离线测试，不能 compileJava、不能进游戏）
- 准入：推送 GitHub ✔；compileJava ✘（容器里没有 Gradle/Forge 缓存）；进游戏 ✘
- 审查：整合会话 session_01SwoeVDMmcxhb1tnsJRg9fP（不是执行会话）
- 基线：`integrate-20261014@024cb3e4` ｜ 分支名：`fix/named-aam-damage`
- 部署：本卡不部署，不跑 reobfJar；合整合线后由 Grok 4.6 部署
- 相关技术卡：已查 tech/INDEX，没有保险/引信专卡；经验见 [vs-weapon-damage 11-01](../../../工作经验/lessons/vs-weapon-damage.md)
- 不许碰：制导律、Registry ID、NBT 键名、协议、isOwnShipBlast / 发射舰豁免

## 1 目标与玩家可见结果
R-37M / AIM-54C / AIM-260A（以及同一路径的 ESSM、SM-6、S-400、PAC）在近距命中或近炸时要真的炸、出伤害。不出伤害时，日志里要能直接看出是哪道关拦的。

## 2 已证事实（文件:行号，基线 024cb3e4）
- `BreadMissileVsSafety.armingTicks`（约 :317）：没写引信的弹一律 `ARMING_TICKS=25`。只有 AI 发射器会给自家空空弹写 8/12（`FighterAirPilot:1586`、`TacWeapons:72`），玩家的命名空空弹拿到的是 25。
- R-37M 的参数是 `FleetRound.R37M`（速度 10，推力 0.155556，boost 70）。以 4 格/tick 出架算，22 tick 飞 120 格，12 tick 飞 60 格，都还没到 25 tick。
- 保险没到时的后果：
  - MGS 不近炸：`guideMissile` 里 `canDetonate = armed && !ownHull`。
  - 接触：`FleetCruisemissileEntity.burst → NavalWarhead.explode`，第一行 `!isArmed → return`，不打日志。随后 `stopDud` 碎弹，只打一行 `dud_stop`。
  - 结论：整发没伤害。
- `WeaponDestruction.beginTerminal`：以下几种情况都直接 `return false`，不打日志——skipForeign、center==null、`radaraddon_destruction_terminal` 已置位、非 ServerLevel、worldCenter==null、allowStart 缓存为 false。
- `NavalWarhead.explode` 成功时也不打日志。`DestructionTrace.line` 遇到没碰到船、也没有剂量的空爆返回 null，不出 `[weapon-destruction] blast` 行。所以"之后没有 blast 行"不能证明这一发被拦了。离线 E1 用真实类验证过这一点。
- 21:31:38 那条 `unloaded_target_fallback`：它只在 `canDetonate`（含 `isArmed`）为真时才会触发，而 NavalWarhead 在同一 tick 再查一次同一个谓词。所以那一发不是被 isArmed 拦的（离线 E2）。
- 同一份日志里 `[fleet-burst]` 一行都没有，`dud_stop` 也就没出现过。说明那 15 小时里没有"接触后未武装碎弹"的情况。近距导致的哑弹应该是"MGS 不近炸、擦身而过、不接触"这一种，它本来就没有日志。

## 3 设计（定死）
- 新顶层纯类 `com.yourname.radaraddon.MunitionArmingRule`：`DEFAULT_TICKS=25`、`AIR_DEFENSE_TICKS=8`，`ticks(override,max,podDefault,airDefense)`。优先级：写在弹上的引信 > 火箭巢默认值 > 防空/空空弹 8 > 其他 25。
- `BreadMissileVsSafety.armingTicks` 改为调用它，用 `FleetRound.of(e).airDefense()` 判断是不是防空/空空弹。`ARMING_TICKS=25`、`MIN_ARM_DISTANCE=12`、`occupyingLaunchShip`、`isOwnShipBlast`、`shouldIgnoreImpact` 都不动。
- 诊断：
  - 新顶层 `destruction.DiagThrottle`：按原因限流，每秒一行，带被压掉的条数。
  - `beginTerminal` 的每个拒绝分支改为 `refused(source,reason,at)`，行为不变。
  - `FleetBurstDiag.navalRefused` 用于 NavalWarhead 的 unarmed / terminal_refused / entity_damage_refused，带 armTicks、dropProx、dud、bombFuse、inLaunchShip、late、spawnDist、launchShip、target。
  - `FleetBurstDiag.navalDetonated` 在真正起爆时打一行，带 target、loaded、campaign。
- 存档/网络：没有新 NBT 键，协议、注册 ID 都不变。
- 明确不做：不给未加载目标补伤害通道（证据不足，见第 7 段）；不改制导律、近炸半径；不放开发射舰豁免。

## 4 验收（不许删改）
- 回归 `python tools/ai/test_named_aam_damage.py`：当前树 0 失败；`--rev 024cb3e4` 必须失败（实测 16 项）；`--mutants` 9/9 全被抓到。
- 正例：通用弹仍是 25 tick；挂架/AI 写的引信仍优先，并按 FUSE_MAX 截断；火箭巢默认值不变；地面发射 12 格、发射舰体素、isOwnShipBlast 守卫都在。
- 反例：R-37M 在 60 / 120 格命中时已武装（旧码未武装）。
- 引用 NavalWarhead / FleetCruisemissileEntity / isArmed / MissileGuidanceSystem 的现有 24 个测试不退化（见第 6 段）。
- 游戏内检查：
  - 近距（<150 格）R-37M / AIM-260A 打 AI 机，掉血或拆块。
  - 本舰甲板上发射不炸自己。
  - 日志里出现 `NAVAL-DETONATE` 行；被拒时出现 `naval-refused=` 或 `terminal refused reason=`。

## 5 自检
- [x] 已推送，提交号见第 6 段
- [ ] 编译通过——**编译未跑**（没有 Gradle/Forge 缓存）
- [x] 相关测试全跑（第 6 段）
- [x] 回归测试在旧代码上失败（16 项）
- [x] 没有吞异常。新增的静态状态只有 DiagThrottle 的原因→时间表，键是固定的一小组原因，按墙钟计，不随存档变化
- [x] 协议 / 存档键 / 注册 ID：未改
- [ ] 与整合线冲突：本分支基于 integrate-20261014 最新提交 024cb3e4，暂无冲突
- [x] 没有违反不变量（发射舰豁免、isOwnShipBlast 保留）

## 6 结果（执行者填）
- 改动文件：
  - `MunitionArmingRule.java`（新）
  - `BreadMissileVsSafety.java`（armingTicks）
  - `destruction/DiagThrottle.java`（新）
  - `destruction/WeaponDestruction.java`（beginTerminal 日志）
  - `fleet/FleetBurstDiag.java`
  - `fleet/NavalWarhead.java`
  - 测试 `tools/ai/test_named_aam_damage.py`
  - 经验 `工作经验/lessons/aam-arm.md` 和索引
- 测试通过（离线）：新测试 28/28 通过；旧码 16 项失败；变异 9/9 被抓到。
- 基线（024cb3e4 干净 worktree）跑了 24 个相关测试：15 个通过；以下 9 个本来就失败——test_acm_a1a2、test_campaign_aa_damage、test_far_lock_fixes、test_fleet_catalog、test_fleet_guidance、test_fleet_stages、test_munition_final_runtime、test_naval_gun_reset、test_torpedo_airdrop。改后这 9 个的失败项与基线逐行一致（路径归一化后比对），另外 15 个仍通过。
- 编译未跑；游戏未验。
- 提交：`fix/named-aam-damage@821ac93b`（代码+测试+经验）。

## 7 风险与未知
- **21:31:38 那一发的确切根因还没证实。** 已排除 isArmed（E2），也已证明"没有 blast 行"不能当证据（E1）。剩下两种可能，下次看 `NAVAL-DETONATE` 行就能分开：
  - 目标船没加载（远距 BVR，超出 VS 的船加载距离）：兜底空爆打不到船体，AiCombatMass 只遍历有包围盒的已加载船。看 `loaded=false`。
  - 战役单位：用的是情报位置，与真实位置偏差超过 `max(2,power*2)` 时 CampaignCollision 不计伤害。看 `campaign=true`。
  - 确认后再决定要不要给未加载目标补一条按目标 id 计伤害的通道。
- 8 tick 保险加上 VLS 垂发（ESSM/SM-6）：发射舰体素和 5 s 自爆窗口仍然兜底，但游戏里要验甲板发射。
- MunitionAirburst 也读 armingTicks，命名防空弹的空爆保险因此同步缩短。这是预期内的变化。

## 8 审查结论（审查者填）
