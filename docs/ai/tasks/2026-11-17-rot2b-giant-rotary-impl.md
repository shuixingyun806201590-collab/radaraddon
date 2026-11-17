# ROT-2b 巨型转管机炮游戏实现（单独搭接轴 / CBC 火炮底座 / TAOV 结构炮塔）

- 状态：P1 已推（容器真游戏 12 + 3 项过；未 Gradle 编译）；P2 未开始
- 来源：用户 11-17 看完第 9 轮两种用法后说“开始实现”。设计与规则见 [ROT 卡](2026-11-17-rot1-rotary-cannon.md) §第九轮、`docs/ai/assets/cbc_rotary_cannon_20261117/giant/README_CN.md`、`kit_rules.json`。
- 执行：Claude Opus 5.5（本会话）
  - 准入：能推 GitHub；容器有 TK-017 真游戏（Forge 47.2.0 + Create 0.5.1.j + CBC 5.8.2 + VS 2.3）；
  - 没有 Gradle 依赖（无 `libs/`），也没有 1.20.1 版 CBCMS：容器测试用替身方块和替身炮弹，只证明我们自己的代码路径。
- 审查：整合会话 `session_01SwoeVDMmcxhb1tnsJRg9fP` 指定；新增 Registry ID、P2 混入 CBC 炮座，按 B 档最高或 A 档。
- 基线：`feat/rotary-cannon`（自 `integrate-20261014@0ef60b5f`）｜分支：`feat/rotary-cannon`
- 部署：不部署（交整合会话合线、编译）。
- 相关技术卡：[TK-013 CBC 大炮](../../../工作经验/tech/TK-013-cbc-cannons.md)、[TK-010 TAOV 结构炮塔](../../../工作经验/tech/TK-010-taov-tank-turret.md)、[TK-017 容器真游戏](../../../工作经验/tech/TK-017-real-game-test-in-container.md)
- 不许碰：
  - 主通道 `RadarAddonNetwork`（不加包，同步走方块实体数据和 `blockEvent`）；
  - 已有 Registry / NBT / SavedData；
  - CBC / CBCMS / TAOV 弹体；
  - 光矛。

## 1 分期
- **P1 单独搭**（本期）：
  - 方块和成型：方块注册；按 `kit_rules.json` 的规则扫描结构并给中文提示；成型 / 拆散（CBCMS 炮管换成占位方块，拆散时原样放回）。
  - 驱动和弹药：动力输入是 Create 应力消耗者，4:1，转子 45 rpm 封顶；弹药库每块 4 发，CBCMS 标准炮弹；供弹器到击发位按列装填、击发；红石当扳机。
  - 客户端：成型渲染（我们的 OBJ + CBCMS 方块自己的模型）；特效只用 CBC 粒子和自画贴片。
- **P2 火炮底座 + TAOV**：
  - 炮座接触：混入 `CannonMountBlockEntity.getContraption`（照 `MixinCannonMountRackAssembly`）认炮座接口，返回自己的装配体；
  - 装配体里：画成型炮，开火走底座信号 / TAOV `ICannonAccess`；
  - TAOV：补弹钩子照 `MixinCannonMountRackControl`（不硬引本模组类）。
- **P3**：配方、语言、音效、掉落细节。

## 2 新 ID（P1，只追加）
- 方块 + 物品：
  - `rotary_giant_casing`、`rotary_giant_drive`（动力输入）；
  - `rotary_giant_spine`、`rotary_giant_clamp_spine`；
  - `rotary_giant_feeder`、`rotary_giant_mount_adapter`；
  - `rotary_ammo_box`（弹药库，ROT-1 普通版也用这个 ID）。
- 只有方块：`rotary_giant_barrel_slot`（成型后 CBCMS 炮管的占位，存原方块状态）。
- 方块实体：`rotary_giant_casing`、`rotary_giant_drive`、`rotary_giant_barrel_slot`、`rotary_ammo_box`。

## 3 验收（P1；容器替身跑过算“运行已验（容器）”，CBCMS 真炮弹仍是运行待验）
1. 放满 36 格外壳 + 主轴 + 炮管 + 供弹器 + 后面接轴的动力输入 → 成型；少东西 → 提示和 `kit_rules.json` 同一句话。
2. 拆任何一块 → 拆散，炮管原样放回，不复制、不丢。
3. 创造马达 180 rpm → 转子 45 rpm；256 rpm 也不更快。两个动力输入转速不同 → 不转，并提示。
4. 有红石、弹药库有弹 → 每列转到击发位打一发，弹药库逐发减少；没红石只空转；没弹不打。
5. 存档重进：成型状态、弹药库里的弹、已装进炮膛的弹都在。
6. 画面：成型后炮管在圆上、四角斜 45°，转子转，闭锁机前后走（截图逐张看）。
7. Java 规则和美术脚本的 Python 规则对同一批示例给出同样的提示（离线对照）。

## 4 进度
### P1（11-17）
代码在 `cannon/giant/`（规则、扫描、成型、方块 / 方块实体、转子、渲染、特效），CBCMS 相关只在 `compat/cbcms/CbcMsGiantShell`。共享文件只追加：
- `RadarAddonMod` 一行注册；
- `zh_cn` / `en_us` 8 个方块名；
- `mineable/pickaxe` 标签 8 个 ID；
- 7 个掉落表。

资源由 `art/cbc_rotary_cannon_20261117/build_giant_kit.py` 的 `export_game` 生成（`models/block/rotary_giant/`、`textures/block/rotary_giant/`、方块状态）；炮口焰贴图在 `textures/fx/rotary_giant/`。

| 验收 | 结果 |
|---|---|
| 7 规则对照 | `tools/ai/rotary/giant_rules_check.py`：600 组（53 组能成型），Java 与 Python 提示 0 处不同 |
| 1–4、6 | 容器真游戏（`tools/ai/rotary/realgame/giantimpl/`，CBCMS 用替身）12/12 PASS：<br>• 少一块不成型（提示“还缺 1 块”），补上成型；<br>• 180 / 256 rpm → 45；<br>• 打 29 发 = 造 29 发，引信交到 9 发上，弹药库 44 → 11（打出 29 + 装弹机里 4）；<br>• 关红石不再打；转速不一致停转、恢复后再转；<br>• 打破炮管 → 23 节恢复、掉 1 个炮管和 4 发弹，放回重新成型。<br>截图和录像看过：<br>• 成型后炮管上圆、四角斜 45°；<br>• 转子、闭锁机、托弹槽里的弹可见；<br>• 炮口焰、冲击环、CBC 烟和碎屑烟正常（`giant/ingame_p1_test.png`、`ingame_p1_test.mp4`） |
| 5 存档重进 | 重进世界 3/3 PASS：仍成型、8 管；装弹机里 4 发、弹药库 8 发都还在；转子仍 45 rpm；炮管占位仍记着 CBCMS 炮管 |

录像里发现并修了一个渲染 bug：缓冲拿旧了，画面里出现大块黑色多边形，见 [经验](../../../工作经验/lessons/ber-stale-vertex-consumer.md)。改后复跑录像无黑块。

仍是运行待验：
- 真 CBCMS 0.3.7：炮管 / 标准炮弹的 ID、`getProjectile(Level, ItemStack)` 是否存在（没有就走实体类型，引信会丢）、初速、弹体模型朝向；
- 整合包编译（容器只编了本包，没跑 Gradle）；
- 多人同步、光影。

P1 已知未做：
- 供弹器里等待的那发不画；
- 弹药库没有 GUI（右键装、潜行取、漏斗 / 漏斗口可用）；
- 没有配方。
