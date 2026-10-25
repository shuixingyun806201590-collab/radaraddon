# WR-1 扳手微调扩到 Fleet 小型发射架（含部署卡）

- 状态：待部署 / 运行待验
- 来源：用户 2026-10-25（扳手微调面包武器/挂架 → 扩到本模组较新武器，仅非大型多方块）
- 实现：Claude Opus 5.5（本会话）；部署：Grok 4.6（三包唯一写入者，见 [BOUNDARIES](../BOUNDARIES.md)）
- 基线：`origin/release/0.1.2-20261021@09e1105d` ｜ 分支 `feat/wrench-adjust-own-weapons`
- 协议 / 存档键 / Registry ID：均未改（沿用 `RackVisualShiftSyncPacket` 与 ForgeData `rvsx/rvsy/rvsz`，旧档无字段 = 0）
- 不许碰：雷达（`sensor/`、雷达相关）、爆炸/破坏服务（并行会话占用）

## 1 结果
手持 Create 扳手点 Fleet 小型发射架的某个面，模型朝该面平移 1px（±8px），与面包挂架一致；碰撞、发射点不变。

## 2 已证事实
- 判定 `aam/RackVisualShift.isTunable`：命名空间 + `LaserPodRackScan.kindOf` 挂架分类。Fleet 发射架原本已通过判定（含 VLS/S-400 等大型），但它们是 `ENTITYBLOCK_ANIMATED`，由 `fleet/client/FleetLauncherRenderer` 画，烘焙模型包装 `RackVisualShiftModel` 不生效 → 扳手显示偏移、模型不动。
- `FleetLauncherBlockEntity.saveAdditional` 调 super，ForgeData 随 `getUpdateTag` 同步，客户端 `readForge(be)` 可读。

## 3 改动
- `RackVisualShift.isTunable`：`FleetLauncherBlock` 只放行 13 单格（rgm84、mk62、kh38mt、ld10、kh58、kh31p、aim54c、aim260a、r37m、kh35u、kh32、vikhr_apu6、o25）+ Spike 1×1×3 两个；大型（3s14_vls、p800×2、p15×2、mk41×4、sm6_canister、S-400×5、Patriot×4）排除，扳手恢复原交互/可破坏，旧档残留偏移不生效。
- `FleetLauncherRenderer`：在朝向旋转前按世界轴平移 `packed/16`，与烘焙路径同一坐标系。
- 明确不做：mine_rail_*（链式）、loyal_wingman_rack、CIWS；发射点/碰撞跟随；装配到炮座/contraption 上的显示。

## 4 部署步骤（Grok 4.6）
1. 确认游戏/服务器全退。动三包前跑 `deploy-log` 目录检查，三包 jar 与最新一行 SHA 不一致就停手报用户。
2. 只用整合线/发行线构建：本分支需先合入 `release/0.1.2-20261021`（或用户指定整合线），在专用构建目录按 [环境说明](../../../AGENTS_DEV_ENV.md) 跑 `reobfJar --offline`，确认 sealCores 成功、`seal/f.dat r.dat p.dat` 在包内。
3. 覆盖三包 `mods/early-warning-0.1.2.jar`，`python tools/ai/workspace.py deploy-log --commit <SHA> --note "WR-1 wrench fleet"`。
4. 双端同 jar 全退再进；无需重新入库（无存档结构变化）。

## 5 游戏内验收（运行待验）
- 放 kh58_rack、spike_nlos_twin：扳手点上/侧面 → 模型移动，HUD「挂架 前/右/上 px」变化；退出重进位置保持；另一玩家看到同样偏移。
- 朝向东/南/西各放一个：点哪个面就朝哪个面动。
- 3s14_vls、s400_single_40n6：扳手右键不再显示偏移 HUD，按原交互工作。
- 发射、装填不受影响。

## 6 结果
- 编译通过：本会话 worktree `reobfJar --offline` BUILD SUCCESSFUL（2m48s），`sealCores` 成功，包内有 `seal/f.dat r.dat p.dat`、无 Work.class。该 jar 来自未提交工作区，**仅作编译证明，不得部署**；部署按第 4 段从整合线重建。
- 运行已验：无。运行待验：第 5 段全部。
