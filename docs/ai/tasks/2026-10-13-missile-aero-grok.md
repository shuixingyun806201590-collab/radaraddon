# Grok：导弹能量与 AGM 过靶回追修复

> 总交接：[AGM完整任务](2026-10-13-agm-complete-grok.md)。细则已拆：[历史段](../archive/2026-10-13-missile-aero-grok-history.md)。

- 状态：changes requested；owner：Grok / missile-aero-20261013；构建负责人：待指定；reviewer：GPT（本聊天）。Grok 不填写通过。
- 2026-10-14：用户已将剩余返修交回 GPT，当前接手范围与证据状态见 [GPT 接手登记](2026-10-13-missile-aero-gpt-review.md)。历史 owner 行保留追溯，不表示继续占用。
- 基线：开工 `dc8adca67eeff4467c8eaf22b3519a072f8062a9`。
- 用户目标：AGM/对地对海弹首次扑空高速空中目标后，几乎不能极限回转命中；空空/地空只在剩余能量与几何允许时少量成功。
- 范围：旧气动、弹种差异、过靶与回归。不迁移全弹种，不改伤害/引信/配方/外部弹。

## 本轮要点

按历史段 A→D 实施：先修 integrateAero 单位/子步/增能，再阻力与弹种，再 AGM 过靶状态；禁止只加阻力或随机降命中率。交付源码、测试、证据索引并标 review，交 GPT 独立验收。

必读：`FlightKernelWork.integrateAero`、`FlightPublisher`、`MissileFlightProfiles`、`MissileGuidanceSystem` AAM 分支、[气动审查](2026-10-12-missile-aero-review.md)。

## 当前状态

- 原实现 `fbddbbb`、返修 `7dcc2be`，经 `228f83e` 继续修。S1/S2 静态审查曾通过。
- [返修卡](2026-10-13-missile-aero-gpt-review.md)；[原交付](../evidence/2026-10-13-aero-review/grok-delivery-607773a.txt)。
- 未执行新探针、构建或游戏。AGM 总卡 A11 仍未迁移。

## 2026-10-14 可执行返修卡（本节为当前指令）

用户已要求开始并发卡。GPT 负责审查、基线测试与最终验收；Grok 按此卡返修。旧“仅静态、不运行”是上轮历史，本轮先运行隔离生产内核测试，再依据失败证据修改，不从旧报告猜参数。状态：待基线执行，不是审查通过。

**基线已执行，当前 FAIL**：2026-10-14 GPT 在下述基线运行旧气动探针，退出码 1，唯一失败 `aam and sam second contacts stay rare`：AAM 4/12（4 次均有 ≥90° 航向偏移历史），SAM 0/12，门槛各 ≤2/12。无后半球历史不能豁免这 4 次。AGM 二次接触为零及其余该探针检查通过。`test_munition_kernel.py` 退出码 0，73841 checks 通过。优先调查 4 条 AAM 轨迹及生产对应性，不先改参数。完整输出保存在本地 `build/reports/aero-review-20261014/`，日志不入库；接手方用下面命令可复现。

### 基线与边界

- 起点 `ba077fc7a3db974f3373b5d65c849ad30c44b205`；接手后记录实际 base/head 与文件差异。`D:/5` 有其他任务的未提交代码，不整体提交、重置或打包它们；实施使用独立检出。
- 可修改：`FlightKernelWork`、`FlightPublisher`、`MissileFlightProfiles`、`MissileDynamics`、`SurfacePass`、`AamRecover`、`SeekerGLimit`、相关纯内核测试。kind3 的 `MunitionProfile` 仅在 F2 数据证明需要且版本迁移方案明确时修改。
- `MissileGuidanceSystem` 只审查气动消费与过靶调用；如需修改与红外任务共享的分支，先在任务卡列出方法和冲突，不能覆盖对方修改。
- 不改 IR 捕获/发射门槛、HUD、网络包、PendingPgBind、挂架发射事务；不改伤害、近炸、外部弹药、注册 ID，不在本批迁移 A11。不默认覆盖三包或合 main。

### 按顺序执行

1. 在未改参数的基线上跑下面两条命令，保存完整标准输出、错误和退出码。失败保留原始证据，区分测试口径、生产缺陷与玩法门槛；不得删样本、降门槛或改成只打印不失败。
2. 列出旧实体与 kind3 的实际物理 owner、速度/加速度单位、推力/重力/阻力写入点。给出 `availableG`、`SeekerGLimit`、AI 0.32 的 consumer 调用链，证明有无重复衰减，不能只数符号出现次数。
3. 对齐探针与生产：弹速对 LOS 角用于 AAM 恢复，相对速度角用于远离判定；拒绝锁存、AI 例外和首攻/冷投转入分别验证。记录最近接近之后的完整航向历史，所有二次接触均计入总数，AAM/SAM 各最多 2/12 的既有门槛不变。
4. 修复证据确认的缺陷，保留 /400 换算、无最低速补能、唯一物理推进。正确性修复与平衡参数分开提交。AGM 真正过靶后不重新回追同一目标，首次合理拦截不能误触永久停追。
5. kind3 用生产 `step()` 测阶跃/持续转向：有动力及滑行、不同速度高度/燃料量、左右方向、低速冷投和步长变化。输出横向加速度、轨迹转角、剩余速度以及升力/阻力/推力/重力分项；鼻向转动不等于航迹改变。现有测试未覆盖的必须新增，不以旧实体探针替代。
6. 相关纯测试通过后执行 Forge 编译；若交付发行候选则按环境说明执行 `reobfJar --offline` 并确认 `sealCores`。只生成候选，不覆盖当前其他任务的运行包。

### 起始测试命令（在源码根目录）

```powershell
python tools/ai/probe_flight_kernel.py --jdk "C:/Program Files/BellSoft/LibericaJDK-17"
python tools/ai/test_munition_kernel.py --jdk "C:/Program Files/BellSoft/LibericaJDK-17"
.\gradlew.bat compileJava --offline
```

新增 F2 探针须交付可重复运行的命令、输入与容差。测试类直接调用生产实现，不复制公式得到自证结果。

### 必须返回的证据

- base/head、修改文件/方法、每项根因与前后行为；完整命令、退出码和输出文件。
- 旧实体与 kind3 分开报告：直飞、滑行、转向能量、冷投首攻、真正过靶、二次接触、玩家/AI差异；未执行明确 NOT_RUN。
- 编译、封存候选、游戏效果和 TPS/FPS 分栏描述，不把纯内核耗时当完整服务端性能。游戏仍需验证静止/匀速船首攻、高速目标扑空、冷投点火及虚实切换。
- 回填 [GPT审查卡](2026-10-13-missile-aero-gpt-review.md)，由 GPT 实际复核后决定代码放行。当前不要求发消息到其他会话；通过本卡和 GitHub 交接。
