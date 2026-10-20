# 武器破坏修复：Grok 实机测试卡

- 状态：runtime-pending
- owner：Grok（只测试/记录，不改源码；发现问题写本卡交回）；reviewer：用户 / GPT
- 基线：`0b276d9` + 本卡对应修复提交（见 git log：fix destruction DDA stall / contact flood / deleted-ship jobs）
- 目标包：**尚未构建/部署**。测试前须按 [环境说明](../../../../AGENTS_DEV_ENV.md) 执行 `reobfJar --offline`（含 sealCores），三包同 jar，双端全退再进。无蓝图/入库变化；破坏 SavedData schema 仍为 1（只新增可选键 `contact`）。
- 原卡：[全武器破坏重写](2026-10-13-weapon-destruction.md)；该卡“第一轮实测”仍有效，本卡只加本次修复的必测项。

## 本次修复（只做了源码与替身验证）
1. **DDA 崩溃**：`DestructionJob` 逐格推进改为整数格游标，不再由 `origin+dir*t` 反推格子，不再抛 `Destruction DDA failed to advance`。旧代码在船坞坐标（约±2.8e7）上 40% 的爆炸会让射线卡住→服务器 tick 异常崩溃，且任务已存档、种子固定→重启后再次崩溃。
2. **火焰刷队列**：`damageCell(...,false)`（火焰/燃料/CIWS/扩散场）同一格已有未结算任务时累加剂量，不再每 tick 新建任务和 Start 事件；接触任务 ID 不再进入 8192 条 `completed` 表（原先会挤掉核弹终端 ID）。
3. **删船后任务永挂**：殉爆脉冲、射线采样、事件过滤、提交时，若 VS 已不再列出该船，则丢弃该脉冲/按空气/记 stale；只是未加载的船仍等待。
4. **飞艇桨**：本服务爆炸跳过了 `ServerEvents`，`AirshipCombatHooks.onExplosionAffect` 丢失；现于事件过滤后对保留的非接触格调用一次。
5. `setBlock` 钩子在没有任务时不再分配字符串。
6. **坐标换算崩服**：`BlastWorldPoint.fromStorage` 改为 `worldOrNull`：先模拟变换，失败再用船→世界矩阵；都拿不到则记 WARN `has no transform; blast ... abandoned`、删除弹体、放弃本次爆炸，不再抛异常（原先在弹体 tick 内抛出→服务端/客户端崩溃）。12 处调用均已处理 null。

## 必测项（每项记录：通过/失败、`/radar_destruction status` 前后输出、latest.log 关键行）
- T1 船体爆炸不崩：VS 船（停泊）分别吃滑翔炸弹、AGM、舰炮 HE、火箭各 ≥5 发，含船体斜放/侧翻后再打。期望：无崩溃、无 `Destruction DDA` 字样，最终 `jobs=0`，船体有坑且坑形无明显单向偏置。
- T2 存档续算：船上爆炸后 1 tick 内保存退出重进（或 `/save-all` 后关服），期望能进世界、`jobs` 回到 0。若旧 1BC157C8 包的存档里已有卡住任务，用新包打开应能继续而非崩溃（如有该存档请优先测）。
- T3 火焰：点燃 ≥30 格木结构持续 2 分钟，期间每 20 秒 `status`。期望：`jobs` 不持续增长（大致≤燃烧格数），同时在旁边投 1 枚炸弹，其坑应在数秒内出现而非排队数分钟；MSPT 无明显恶化。
- T4 核弹不补爆：T3 的大火持续时投放 1 枚核弹（飞行中弹体消失/引爆路径各一次），期望只引爆一次。
- T5 删船：船内弹药库殉爆（多脉冲）过程中用船坞回收/拆解删除该船；另测 HE 射线未完成时删船。期望：`jobs` 最终归 0，日志无持续 `unknown` 增长；未加载（远离）的船则应保持等待，回来后继续结算。
- T6 飞艇：自家导弹/炸弹在旋翼附近爆炸，旋翼完整度下降；火焰/机枪接触不应额外触发旋翼爆炸伤害。
- T6b 船体变换缺失：舰炮/导弹命中正在被回收或拆解的船（命中瞬间删船），期望不崩；若日志出现 `blast ... abandoned` 记录次数，正常命中不应出现该行。
- T7 回归：原卡第一轮实测 1–4（厚铁墙六面、木/石/铁多层遮挡、保护区/容器掉落、8/32 发压力）。

## 已知未修（不要算到本次修复失败里，但测到请记录）
- 射线不按能量提前终止，地下大当量爆炸会采样到半径并请求区块租约，任务 NBT 较大。
- 船体域 Detonate 事件位置为船坞坐标，其他模组的领地保护判断可能失准（本模组提交时会再用世界坐标检查）。
- 集束母弹在禁破坏区被拒时可能残留实体（`ClusterSubOps.java:100`）。
- `MixinOwnCannonDestruction` 客户端侧是否误判 STOP 未能对照 CBC 源码确认，若看到穿甲弹客户端卡顿/回弹请记录。

## 交付与复核
- 源码检查：`python tools/ai/test_weapon_destruction.py` → PASS 3133（新增 40 次船坞坐标爆炸断言；修复前同测例抛 `Destruction DDA failed to advance`，已复现）。厚墙剂量与修复前一致（max154/total67930）。服务类仅 javac 语法解析，未完整编译（本环境无 libs/Forge）。
- 运行验收：未运行。部署：未部署。
