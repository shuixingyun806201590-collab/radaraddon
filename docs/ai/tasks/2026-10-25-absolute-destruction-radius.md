# 全武器“绝对破坏半径”

- owner：Claude（会话 determined-merkle-30c4cf）；分支 `feat/absolute-destruction-radius-20261025`
- 基线：`origin/release/0.1.2-20261021`（`09e1105d`）。origin/main 停在 10-14（`8c28eb8b`），比发行线少 827 个提交，破坏服务也是旧版，故不以 main 为基线。
- 用户 2026-10-25：上传 GitHub 即可（不部署三包）；CBC/CBCMS 原生炮弹不管、不接、不改；我们模组自己的巨炮/舰炮弹要加。
- 文件范围：`destruction/DestructionMath.java`、`DestructionJob.java`、`DestructionCell.java`、`WeaponDestructionService.java`、`tools/ai/test_weapon_destruction.py`。不碰 `sensor/`、雷达、网络、注册。

## 需求
玩家反馈：打 AI 强，PvP 弱，对 VS 船方块破坏太少，有时连坑都没有。每发弹药/爆炸加一个“绝对破坏半径”，比现有破坏范围略小；半径内除基岩外一律直接破坏，不看硬度、抗爆、材质；原有射线/核心逻辑照旧负责外圈。世界和 VS 船都生效，船上方块在船坞坐标里按命中点定位。

## 入口梳理（源码静态）
- 所有结构破坏都走 `WeaponDestruction.highExplosive/withEntityDamage/directed/atStorage` → `WeaponDestructionService.submit` → `DestructionJob`（核心→射流→背面→射线→提交）。剩余 `level.explode` 都是 `ExplosionInteraction.NONE`（烟/EMP 等），不破坏方块。
- 单格接触 `damageCell`：CIWS、RCWS 航炮/AP、火焰、扩散场、穿甲 `BlastDestroyPass.breakSolid`（CBC 自有炮弹桥接）。殉爆 `cookoff`：弹药库。核弹 `isNuclearWarhead` 一律不进服务（既定设计：核弹无方块能量）。
- 船体坐标：`captureShips` 为半径内每艘船建 `DestructionDomain`，`origin` 是爆心在该船船坞坐标里的位置；采样/提交都在船坞坐标，提交时再换回世界坐标查保护。

## 为什么对 VS 船破坏偏少（静态推断，未实机证实）
1. 提交走 CBC 累伤：剂量要到 `10×韧性` 才破坏；整合包装甲 T12–19，船域虽乘 0.2，外圈射线每条还有 `capRay` 上限，很多格只有裂纹。
2. `holds()` 遮挡：打不穿的甲板额外吃掉射线能量，挡住后面舱室（设计如此，但也让薄弹打不出坑）。
3. 直击核心 `coreLayerDose` 要减去前方装甲，厚/硬叠层几层后就停；“不保证破坏”。
4. 船块区块未就绪时等待超时后按空气处理；爆心修正落在船外时核心只能吃到表层。
5. `ExplosionEvent.Start` 被监听者取消（自船安全、保护模组）或 `MiluStrikeOps` 禁破坏时整发不挖坑，属保护，不改。

## 公式与半径表（待用户确认）
`R_abs = clamp(0.22 × power, 1.0, 5.5)`（格，世界距离，按格中心到爆心计）。
- 依据：校准记录 power 18 在铁上坑约 r5（≈0.28p），取其 80%；上限 5.5 保证总小于直击核心半径 `1.5+0.2p`（≤6），单域最多约 700 格。
- 豁免：基岩类（`getDestroySpeed<0`：基岩、屏障、命令方块、末地门框等）、流体、空气；保护区/战区/战役部件/Forge 保护照旧拒绝。

| power | R_abs | 武器（源码取值） |
|---|---|---|
| 2 | 1.0 | PBK、集束子弹 2 |
| 3–4 | 1.0 | 火箭弹 3、Spike 3、迫击炮 4、小航弹 4、重型火箭 4、舰炮空爆 4 |
| 5 | 1.1 | PAC-3、9M96E2、Vikhr |
| 6–6.5 | 1.3–1.4 | 远程火箭 6、ESSM、LD-10、AIM-260、水雷 6.5 |
| 7–8 | 1.5–1.8 | 中航弹 7；VLS 防空 8、AIM-54、PAC-2、集束炮弹 8 |
| 9–10 | 2.0–2.2 | SM-6、48N6；滑翔炸弹 10、集束炸弹 10、MK62、R-37M、40N6、舰炮 AP 弹 10 |
| 12–15 | 2.6–3.3 | AGM1 12、S-25O 12、Kh-38MT 12、Kh-31P 13、AGM2 14、高阻弹 14、RAP 14、Kh-58 15 |
| 18 | 4.0 | 重航弹、鱼雷、Kh-35U |
| 20–22 | 4.4–4.8 | 炸弹默认 20、Harpoon、炮射导弹 20、制导炮弹 20；VLS 22、JDAM1 22、Termit 22 |
| 24–40 | 5.3–5.5 | Oniks 24、JDAM2 26、舰炮 HE 30、Kh-32 30、钻地弹 32、炮弹上限 40 |
| — | 0 | 核弹（既定无方块破坏）、单格接触（航炮/CIWS/AP 穿甲/火焰/扩散场，非爆炸）、弹药库殉爆（非武器命中） |
| — | 不接 | CBC/CBCMS 原生炮弹：`WeaponFxGate.skipForeign` 本来就不进本服务，本次不改 |

自有巨炮/舰炮弹（继承 CBC `FuzedBigCannonProjectile` 的炮射导弹、制导炮弹、RAP、舰炮 HE/AP、集束、重型火箭）走 `atStorage`/`NavalBurst`，按上表 power 同样生效。

## 实现要点（计划）
- `DestructionJob` 新增“绝对区”阶段，排在核心之前：每域按 `coreOffsets` 遍历，世界距离 ≤R 的非空气、非流体、非基岩格标 `absolute`+`bored`（射线/核心视为已打穿，核心前方装甲不再计这些格）。
- 只读已加载区块：区块未加载直接跳过，不申请租约；每发上限 2048 格；仍按服务原有每 tick 预算分步。
- 提交：`absolute` 格跳过 CBC 累伤，直接 `destroyBlock`（保留容器掉落、BE 清理、邻居更新、VS 碰撞更新、掉落上限）；保护检查、Forge Detonate 过滤、状态变化 stale 检查不变。
- 存档：只加可选键（单元 `abs` 标记、阶段游标），破坏 SavedData schema 不变；旧档缺键按无绝对区续跑。
- 殉爆/接触/拒绝破坏的任务不启用绝对区。

## 结果（2026-10-25）
- 已实现如上。文件：`DestructionMath`（`absoluteRadius`、上限常量）、`DestructionCell.absolute`、`DestructionJob`（绝对区阶段、核心前方装甲不计绝对格、存档键 `absR`/`abs`/`absIndex`/`absCells`/提交表 `absolute`）、`WeaponDestructionService`（submit 时启用、`loadedNow`、commit 直接 destroy、`absolute=` 计数、trace 行 `absR= abs=`）。
- 替身：`python tools/ai/test_weapon_destruction.py` PASS 6213（新增 absolute 场景：T1000 装甲墙地形、对照第二层以后、提交表/阶段中途读档、旧档、未加载区块跳过、船坞 2.8e7 旋转 90° 船体）；`test_destruction_drops` 6、`check_destruction_inventory` 54 入口过。
- 构建：`reobfJar --offline` + `sealCores` 成功（日志 `build/abs/build.log`），f/r/p.dat 在、三个 Work.class 不在包内。`build/libs/early-warning-0.1.2.jar` SHA256 `eceb3527…c8c1`，66,927,821 字节。
- 协议/注册/通道无变化；破坏 SavedData schema 仍 2（只加可选键）。无蓝图/入库变化。
- 部署：按用户要求只推 GitHub，未覆盖三包（BOUNDARIES 规定三包由 Grok 按部署卡写入）。
- 运行待验：实机打船（停泊/侧翻、厚装甲叠层）、保护区/战区/战役部件不破、8/32 发齐射 MSPT、存档续算。验证步骤见 [经验](../../../工作经验/lessons/absolute-destruction-radius.md)。
