# CS-01 战役静态壳实测（进游戏验收）

> 给执行者：这张卡就是你的提示词。代码已写完（d24da992），本卡只做进游戏验证和数据采集；发现问题记录现象和日志，不要改架构。第 4 段验收不许删改。

- 状态：草稿
- 来源：用户 10-22（"超视距就刷 vs 实体 只不过是弱的 … 3500m 以下 1500m 以上，1500 以下脱离静态"）
- 执行：Grok 4.7 / xhigh；允许替代：无
- 准入：执行者必须能本机 `reobfJar --offline` 并进游戏（隔离/复制实例，不碰三个整合包）
- 审查：Claude Opus 5.5 / 高；专责验收：无
- 基线：`feat/arm-seeker@d24da992`（含 1825caab 传送维度修复）｜分支名：`feat/arm-seeker`
- 部署：本卡不部署 ｜ 合并整合线后由 Grok 4.6 部署
- 相关技术卡：已查，无；经验 [vsphys 常开路径](../../../工作经验/lessons/vsphys-static-ownership.md)、[战役身份](../../../工作经验/lessons/campaign-identity.md)
- 不许碰：Registry ID、存档键（新增的 `shell` 除外）、协议号

## 1 目标与玩家可见结果
开 `/campaign config shell 1` 后：1500–3500 格内的战役飞机是静态 VS 船，按战役航线逐 tick 传送；进 1500 格交还物理和 TAOV，玩家看到的是从远处飞来的正常 AI。服务端区块数、PhysTPS 比关时更好或持平。

## 2 已证事实
- VS 2.3 同维传送只写位姿和速度、物理线程只换 `setPoseVel` 的来源，不重建刚体（反编译 `ShipObjectServer.teleportShip`、`Aq`）。
- 原先我们的传送传 `"minecraft:overworld"`，VS 走跨维分支后抛异常，bind 二次传送成固定朝向（1825caab 已修）。
- VS 不按距离卸载船（`postTick` 对所有质量>0 的船建物理对象）；船坞区块只在玩家观察距离内 forced（`ChunkManagement`）。
- 现状每架实体 AI 机挂 `AiFarKeep` 半径 3 跟飞票 + 战役 REPRESENTATION 半径 3 租约；每个新加载区块 VS 都做一次地形→体素转换（`MixinServerLevel.postTick` → `vs$loadChunk`）。
- 超视距开火走战役逻辑弹（`CampaignShell.fire` → `CampaignCombat.adopt`），不依赖壳上的 TAOV 方块是否 tick。

## 3 设计（已实现，见 d24da992 提交说明）
`campaign/CampaignShell`、`vs2/KinematicShipVelocity`、`VS2ShipOps.teleportKinematic`。配置：`shell` `shell_far` `shell_near` `shell_limit` `shell_period`。

## 4 验收（不许删改）
1. 开关关（默认）：战役行为与 d24da992 之前相同；`/campaign debug` 无 `[壳]`。
2. 开关开，玩家乘飞机进战区：`/campaign debug` 的实体化列表出现 `FIGHTER[壳]` 等，距离 1500–3500；日志无 `teleportKinematic`/`Campaign bind failed` 异常。
3. 壳飞到 1500 格内：`[壳]` 消失、变正常实体，速度连续（不急停、不倒飞）；转交前后 10 秒内不掉高度坠毁。截图或录像。
4. 机头朝向：同一蓝图第二次进壳/转交时，近距离目视机头沿航向（偏差学习生效）。首次如偏，记录偏多少度。
5. 区块：同样 2 架敌机来袭，开/关各测 10 分钟，记录服务器已加载区块数（spark chunks 视图或 `/forge tps`）和 spark 里 `vs$loadChunk`/`toDenseVoxelUpdate` 占比。开时应明显少。
6. 物理：同场景开/关 `/vsphys hud` 的 PhysTPS 平均值与最低值。
7. 开火（用户 10-22 定：逻辑导弹，不依赖 TAOV）：壳状态的 FOX3 战斗机先让玩家 RWR/HUD 出现锁定（LCK）≥3 秒，再发 R-37M 逻辑弹；每架只有两枚、同时只飞一枚、间隔 10 秒，打完两枚不再亮锁定。导弹从敌机位置出发、初速含载机速度（不在发射点"掉一下"），中段跟载机航迹，1200 格内自导。记录命中/脱靶各几次。FOX2 型在壳状态不开火（正确）。
8. 重启：壳存在时正常关服再开，壳仍是 `[壳]` 并继续飞，不悬停不坠落。
9. 回归：`python tools/ai/test_campaign_shell.py`、`test_campaign_arrival.py`、`test_vs_teleport_dimension.py`、`test_campaign_threat_hud.py` 全过。

## 5 自检
- [ ] 已推送（若有日志/截图提交），提交号：
- [ ] 编译通过（命令 + 输出末几行）
- [ ] 第 4 段逐条结果（通过/失败/现象），附日志行或截图
- [ ] 第 5、6 条的开/关数字对照表

## 7 风险与猜测
- TAOV 可能对不动的 AI 或远处 AI 另有回收逻辑（看日志 `TAOV pooled hull`）。
- 静态船被撞是无限质量；壳只在离所有玩家 1500 外存在，其他 AI 船撞上概率低，出现就记录。
