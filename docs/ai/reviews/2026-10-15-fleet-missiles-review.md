# 代码审查：舰载导弹与发射器接入（PR #4，`feat/missile-model-integration@94f7217`）

- 审查：Claude Opus 5.5 / 高（独立审查，未参与该卡）｜执行：GPT｜结论：**代码审查通过，已合整合线 `integrate-20261014@1680ee3`**，随后修测试脚本于 `b5f3702`；游戏验收卡 1–8 全部待测
- 复跑（合并后的整合线，本机 JDK）：`test_fleet_models.py` FleetMagazine 179915 断言 + 16 套源模型/纹理/方块数 + 8 发射器资源与掉落规则 PASS；`test_eo_weapons.py` 72+4 PASS；`probe_flight_kernel.py` ALL PASSED；`test_insurance_claim.py` 25/25 + 演示 25/25（确认没被 EW-06 合并打坏）；`workspace.py check` PASS
- 未做：合并后的 `compileJava`（本机无游戏依赖）。执行者在 `84ca872` 上编译/封存通过；之后基线只多了 EW-06，文件不重叠。Grok 4.6 打包即是编译验证。

## 逐项
- 对现有代码的改动都是薄接入：`LaserPodRackScan` 分类/开火、`RackLoadMap` 装填、`ContraptionRackAccess` 忙时拒装与开火、`MountedRackContraption.tick` 推进开盖、`MissileBurnout.envelope`、`MissileFlightProfiles`、`BombexplodeProcedure` 威力、`FlightPublisher` 新弹不抬速度上限。
- 两个 trail 过程把常量 `CRUISE_FLY`/`AGM_FLY` 换成 `envelope(e)`：已核对旧实体 `cruisemissiletanshe`→8000、`tvguidedtanshe`→2000，与旧值相同；`isVlsMunitionName`/`arm` 分支不会误命中。
- 发射链：`request` 先把实体存成 NBT、记 `pendingCell`，开盖结束才在 `advance` 里生成，生成成功后才 `commit` 扣库存；生成失败、坐标非有限、库存位已空都 `cancel` 不扣。`busy` 时拒装填、拒二次触发；同格冷却 `openTicks*2+55`。卸载/重启后 `remaining` 从 NBT 恢复。符合卡上"不复制、不吞弹"的设计。
- 约束：`FakeLevel` 走 `isLiveMinecraftLevel`；船上坐标走 `VsPhysics.shipAt/pointToWorld`，CBC 上走 `ace.toGlobalVector`；客户端类只在 `initializeClient` 和 `Dist.CLIENT` 订阅里引用；新类全是顶层类；新开独立通道 `radaraddon:fleet_assets` v1，主通道数量未变。
- 注册 ID 全是新增，不覆盖旧 ID。

## 非阻塞
1. `test_fleet_models.py` 只能在 Windows 跑：清单路径用反斜杠，源哈希按 CRLF 算。已在 `b5f3702` 修成两种都认（16 份源文件 CRLF 下哈希全对，内容未变）。
2. 挂在 CBC 炮座上开盖期间，`changed()` 每 tick 调 `ace.setBlock`（带整份 BE NBT），每次发射约 12–36 tick 的方块同步包。多座齐射时请在验收 8 里看一下 MSPT 和网络。
3. `getUpdateTag` 把待发实体整份 NBT 也同步给客户端，量不大，以后可裁掉。
4. `docs/ai/assets/fleet_source/` 带进约 17 MB 的 bbmodel 源文件（每份 0.5–1.2 MB，含 metre_scale 重复版）。仓库会明显变大；以后源模型建议放仓库外或 LFS。
5. 合并后的提交身份行不含 `fleet_assets` 版本号；双端必须同包这一点只靠 Forge 握手拒连来提示。

## 游戏验收（照卡第"游戏验收卡"1–8，由用户/Grok 4.6 部署后执行）
重点：第 2、4、6 项（库存与生成一一对应）、第 7 项（继承船速、避开本舰）、第 8 项（帧时间）。
