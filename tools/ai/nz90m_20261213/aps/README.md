# N90M / Z90M 固定四发 APS

两种原始蓝图各只有一个 `radaraddon:aps_type_2_green`，其原生 `Items` 已有四发；下方 `aps_basic_green` 是底座，不另配弹药。新生成资源在发射器顶层 NBT 追加 `aps_sealed=true`、`aps_sealed_remaining=4`，不改变原库存格式。

## 生产行为

- 继续使用 `GroundTankAps` 的真实本船、同世界、当前 BE/结构地址校验与短期供电租约。AI 无需 FE 或红石；原生 APS 威胁筛选、友军检查、遮挡、十 tick 冷却和声光路径保留。
- 封闭弹匣每次成功拦截都消耗一个原生库存物品，同时减少持久余弹。模型显示实际剩余数，冷却期间也不会变成虚拟满弹。四发用尽后保持开关开启，但停止扫描和拦截。
- `sealMagazine()` 只封闭现有弹药、最多四发；重复调用不补弹。`capSealedRounds(int)` 只能继续减少，供同一载具重新实体化或维修后恢复总预算。
- 手动装填、创造模式装填、`addRounds`、容器 `setItem` / `setItems` 和六面的漏斗插入全部拒绝。拒绝手动装填不扣玩家物品，并显示不可装填的真实余弹状态。
- 原生存读、Create 捕获或 VMOD 保存/重放读取已有余弹；缺失余弹字段的封闭发射器按零发读取。不会根据满管模型反造弹药。
- 每次封闭弹药扣除立即通知 `GroundGuardCombat.apsRoundSpent`，再调用 `CampaignGuardAps.reconcile`。服务时也先协调持久预算，确保同 tick 虚拟化能够看到最后一发已消耗。核心总预算与战役虚拟化实现由本任务对应模块负责，APS 专项仅验证这一调用边界。
- 普通玩家 APS 和其他 AI 的既有弹药/FE规则不变。

## 验证

```bash
python tools/ai/nz90m_20261213/aps/check.py --jdk /path/to/jdk17
python tools/ai/nz90m_20261213/aps/compile_api.py --reference-command /path/to/rpg_aps_feedback_20261213/api/evidence/command.json
```

当前结果：10 个行为场景、239 条断言通过；四个完整改动类对实际 Minecraft 1.20.1 / Forge 47.2 API 的编译通过。旧整合源码在相同第五发场景仍拦截第五枚来袭弹，按预期失败。旧源码四个 Git blob 与 `integrate-sead-dead-20261210@ed9a201e6e3e0a3ff41f6fea7c6690ade97a9681` 精确核对。此工作区的 `055729b` 仅是这些远端原始字节的本地快照，实际运行使用 `--baseline 055729b`。

行为台架执行十二个完整生产 APS 类，以及从生产发射器/底座原样提取的交互方法。引擎、NBT 容器、VS/Create 坐标绑定和战役预算是明确的替身边界；没有在测试中替换 APS 的库存、租约、扫描或开火方法。覆盖有限四发、真余弹模型、冷却、阻挡/友军、部分和耗尽存读、所有插入入口、幂等封闭、只减预算、非法 NBT、即时预算回调、租约恢复及普通 APS 回归。

`compile_api.py` 使用前一轮已验证的实际游戏/Forge classpath 与签名覆盖层；两个新 guard/campaign 回调只作签名声明，完整联合调用另由本任务集成检查负责。

这些检查不代表实机 Create/TAOV/VMOD、真实磁盘存档、视觉渲染或完整 `reobfJar` / `sealCores` 已完成。证据在 `evidence/`。
