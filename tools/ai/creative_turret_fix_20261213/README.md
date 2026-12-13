# N90M 炮管转动、炮塔外壳不转 — 资源修复

> 后续修订：用户随后指出车尾四块也被带走。下面保留首次连接修复的说明及历史 JSON 证据（当时为 65 块）；当前 `check.py` 已增加车尾排除规则，正确集合为 61 块。收窄原胶盒的原因、新旧反例和当前验证结果见 [车尾四块误粘修复](../guard_turret_rear_20261213/README.md)。本目录的历史 JSON 未覆写。

本轮用户要求按已正常工作的 T72 装配链修复 N90M。只补 N90M 的两段胶水连接；不换炮塔造型，不移动任何方块，不修改运行时控制器。

## 已确认原因

TAOV 的单炮座 companion 先把装配位置移至相邻炮座，再交给 Create `BearingContraption`。Create 从该位置沿 `facing` 再走一格开始抓取。因此朝上的单炮座炮塔抓取起点为**炮座上方一格**。

现有 `GroundTaovTurret.bringUp()` 已按正确顺序装配 CBC 炮、companion 外壳、重设 TAOV 实际质量基线。本轮不改这条 T72 已使用的路径。

| 生产蓝图 | 炮座 | 外壳抓取起点 | CBC 炮块 | 可达外壳块 |
| --- | --- | --- | --- | --- |
| 工作正常的 `default-T72.nbt` | `(-1,0,3)` | `(-1,1,3)` | 8 | 18 |
| 修复前 `radaraddon-n90m.nbt` | `(2,-1,0)` | `(2,0,0)` | 11 | 1 |
| 修复后 `radaraddon-n90m.nbt` | `(2,-1,0)` | `(2,0,0)` | 11 | 65 |

表中使用各自 TAOV 蓝图坐标。N90M 对应原始 VMod 坐标的炮座为 `(2,-2,0)`，抓取起点 `(2,-1,0)`。原八个胶水区域没有把该起点连到炮塔，因此炮被 CBC 正常装配，companion 只拿走一块内部装甲，整片上层外壳仍留在船体。

## 修改

`tools/ai/guards_blueprint.py` 在完整保留原八个胶区之后加入两个半开 AABB，以下均为原始 VMod 坐标：

- `[2,-1,0 → 3,0,2)`：从炮座上方的装甲块连到一侧地板块。
- `[2,-1,1 → 3,1,2)`：从该地板块连到原炮塔侧壁。

两段分开，避免包含 CBC 炮块 `(2,0,0)`；不包含炮座、companion、驾驶核心、`ai_schematic` 或 `ai_manager`。连接之后，原始模型的全部 59 个上层非炮块都能到达，包括 HMG、green 武器站和两类 APS；外壳图共 65 块，额外 6 块是锚点/支撑及原胶区已包含的下层块。

生成器同时更新 `ground_blueprints/n90m.nbt` 和 `ai_schematics/radaraddon-n90m.nbt`。`resource-delta.json` 记录解码后逐结构核对：两资源的**全部非胶 NBT 一致、原有胶区一致**。四发封闭 APS、所有设备 NBT、222 个方块布局、车内管理块均保持原数据。原始 `.vschem`、T72、Z90M 资源没有变化。Z90M 使用独立 heavy RCWS，没有 CBC 炮座，本次不为它新造结构炮塔。

## 依据与来源

- 本库基线：`integrate-sead-dead-20261210@9ee8e095d48d2686871438862ca7cf81002f5832`。以下远端 blob 与本地修复前快照核对一致：生成器 `297937711ae035bf5109f4471744d5a50e956807`，布局测试 `1b539f6241e98caabbafd8a1b0e1606a1bcb8814`，N90M TAOV 资源 `cfbd67090910adef8beb70d896280f0c9788bf75`，N90M ground 资源 `08116c82fa1bff852114b46e05a678a70aef6cdc`，T72 资源 `10d86d722f423c4b8d4727523c67c9e2e00025f9`。
- [TAOV 0.7.21 用户依赖反编译归档](https://github.com/shuixingyun806201590-collab/radaraddon/blob/36b8bfeab652ae9c6427ce4d2d2d989962125d71/docs/ai/reference/decompiled/taov-0.7.21/src/com/verr1/taov/blocks/cannon_companion/CannonCompanionBlockEntity.java)：`assemble()`，单炮的 `assemblePosition` 先移到 `leftDirection()`。该文件 blob `eb842effdeb8906c2f596d392b159738c095361b` 经远端核对。它是已有用户依赖归档，不是本轮获取的实际运行 jar。
- [Create 0.5.1.j 的 BearingContraption](https://github.com/Creators-of-Create/Create/blob/d39f89983a6c36dcacda6635c2094c826703ed49/src/main/java/com/simibubi/create/content/contraptions/bearing/BearingContraption.java)：`assemble()` 从 `pos.relative(facing)` 开始；blob `37d35bd2673f8e5d1dd5356d26fe8ae05a0e22fe`。
- [同版 SuperGlueEntity](https://github.com/Creators-of-Create/Create/blob/d39f89983a6c36dcacda6635c2094c826703ed49/src/main/java/com/simibubi/create/content/contraptions/glue/SuperGlueEntity.java)：相邻两块的中心必须位于同一胶区才构成连接；blob `d3662387e920ad47815073490c802389f2be5fef`。官方提交的 `gradle.properties` 标明 `0.5.1.j`，与本库 `build.gradle` 依赖一致。

## 验证

```bash
python tools/ai/guards_blueprint.py --check
python tools/ai/test_guards_blueprint.py
python tools/ai/creative_turret_fix_20261213/check.py
python tools/ai/creative_turret_fix_20261213/check.py --baseline-ref 9ee8e095d48d2686871438862ca7cf81002f5832
```

前三项通过，最后一项应失败。新检查读取真实生产 NBT，用 companion 的 `facing`/`axis_along_first`/`flipped` 推导原生 `leftDirection()` 并核对真实炮座，同时核对保存的 `mount_pos`；先移除独立 CBC 炮块，再按 Create 的胶水规则检查外壳可达性。预期外壳集合来自未修改 VMod 原件，未导入生成器常量。另检查移动外壳不得包含履带、车轮、轮胎、起落架或车内管理核心。

- `current.json`：T72 18 块外壳、N90M 两种生成资源均 65 块，通过全部上层覆盖、管理块留在车体、武器与封闭四发 APS 等检查。
- `baseline-negative.json`：本机以局部快照 `36e57b06481c8797e9c3ffd767ddb1c2b9bea0ed` 替换旧资源，该资源已逐 blob 对齐远端 `9ee8e095…`；进程 exit 1，行为失败于“只捕获 1 块、59 个上层块断连”。不是编译失败或人为删改检查。
- `resource-delta.json`：生产资源仅新增胶盒，非胶 NBT 和原胶盒均未改变。

这是生产资源/装配图回归，**不是 Minecraft、Create、TAOV、VS 实机测试**，也不能代替完整构建或实机转动、同步与武器测试。本轮无新运行时代码。

已生成的旧 N90M 不会自动获得新胶水实体，需要更新包后重新生成测试。实际游戏应确认整片炮塔连同 HMG/RCWS/APS 随主炮方位转动、主炮单独俯仰、车内两个管理块及驾驶核心留在车体，并复验装配后的副武器开火与四发 APS 消耗。T72 和 Z90M 作为未变更对照。
