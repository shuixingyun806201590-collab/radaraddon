# TK-010 TAOV 坦克：结构炮塔怎么装、池船体怎么刷、为什么"几秒消失"和"蹦蹦跳跳"

- 状态：已缓解（源码 + 离线台架）；运行待验｜首次：2026-10-30｜最近复发：2026-10-31｜耗时：约 5 轮（GV-8 → GV-9）
- 关键词：T72 坦克 刷出来就没了 炮实体化几秒消失 蹦蹦跳跳 不会开 炮塔不转 cannon_companion cannon_mount super_glue ai_schematic /cai spawn AIPool repairAt ai_manager massDeadline initialMass no mass hull mass 100000 VsPhysics.mass taov$assemble 吞异常 车轮过期 STALE_NANOS 服务器卡顿 Can't keep up
- 牵涉模块：`ai/ground/body`（GroundTaovSpawn / GroundTankBuild / GroundTaovTurret / GroundTurretProbe）、`ai/ground/gun`（GroundTurretMount / GroundMountServo）、`vehicle/wheel`（WheelTuning / WheelVehicleSolver / TrackBogie / WheelGround）、`mixin/taov/MixinAIManagerCombatMass`
- 相关任务卡 / 经验：[GV-8](../../docs/ai/tasks/2026-10-30-gv8-turret-assemble.md)、[GV-9](../../docs/ai/tasks/2026-10-30-gv9-taov-tank-chain.md)、[炮塔装不上](../lessons/ground-turret-assemble.md)、[TK-006](TK-006-taov-ai-flight-control.md)（池船体 / AI_INFO）、[车轮抖](../lessons/wheel-jitter.md)；反编译在 `research/taov-controlcraft-ai-20261025` 分支 `docs/ai/reference/decompiled/taov-0.7.21`（不进主线）

## 症状
- 10-30 22:55：`/radar_gv3 spawn` 旧 jar 走 ordinance_tel 路径：`tel-missing | at telYard CannonMountBlockEntity`，车体被删（GV-8 已解释）。
- `/cai spawn default T72`（ship 20）能刷出，但不开、不转炮、炮塔没装；"一直蹦蹦跳跳"；用户另一次"把炮实体化了，过几秒消失"。
- 同一窗口服务端日志：`Can't keep up! … Running 22327ms or 446 ticks behind`（22:57:29）、17 s、20 s、6 s；战役每拍 300+ ms。

## 根因（反编译 0.7.21 读出来的行为 + 离线复现）
1. **TAOV 不替你装炮**：结构炮塔 = CBC `cannon_mount` + 左手边的 `cannon_companion`。CBC 炮座只在红石 / `taov$assemble` 时从 炮座+2 收炮（`CannonMountBlockEntity.assemble`，炮身沿炮座水平朝向，不同轴**静默不装**）；`MixinCannonMountBlockEntity.taov$assemble` **吞掉 AssemblyException**。只有 `ai_big_cannon_controller` 的 `lazyTickServer → trySetOrReset → tryAssembleAll` 会自动装。蓝图里没有控制器 → 谁也不装。
2. **companion 只跟随**：`CannonCompanionBlockEntity.tickServerController` 每 tick 看 `pos.relative(leftDirection())`（ControlCraft `OnShipBlockEntity.leftDirection`：FACING / AXIS_ALONG_FIRST / FLIPPED）那格的炮座：炮座装了它才装（`BearingContraption(false, FACING)` 锚在 炮座+FACING，带走胶住的方块），炮座拆了它也拆；炮塔只在客户端按 `-炮座 yaw` 转（服务端角度不动）。
3. **"几秒消失"= ai_manager 判没质量**：`AIManagerBlockEntity.onSpawnInternal` 在出生时记 `initialMass`；`scheduleDiscardEvaluation` 每 40 tick 比 `mass < massDeadline(0.75) × initialMass` → `kickAll`（杀船上玩家）+ `scheduleCrash` → 120 tick 后 `discard`（回池、传到 y −64 船坞）。炮和炮塔组装后成实体、离开 VS 质量：用户 63 块 T72 里炮塔 18 + 炮 8 = 41%（按块数；`taov:mass-share-data`），必过线。10-31 实机（`6d843012`，build `d81e2c5a`）证实：每辆 `spawn … with mass: 18937.5` → 组装 → 约 2 s 后 `.Mama, I just killed a ship(no mass)` → 6 s 后 `NO_MASS` 回池，7 次全一样。
3b. **GV-9 第一次重设质量反而害死它**（10-31 日志）：`[GV-9] … hull mass 100000 -> 100000 kg`——`VsPhysics.mass` → `VSCompat.getShipMass` 走 `VS2ReflectionHelper.getMass`，VS 2.3 的 `Ship` 接口没有 `getMass()`，恒回默认 100000；满血质量被设成 100 t，组装后约 11 t 当然过线。TAOV 自己读 `LoadedServerShip.getInertiaData().getMass()`（ControlCraft `OnShipBlockEntity.mass()`），而且 VS 在放 / 拆方块的同一调用里就更新它（TAOV 放完蓝图紧接着打印 18937.5）。
4. **"蹦蹦跳跳 / 不会开"= 车轮按墙钟判过期**：`WheelVehicleSolver` / `TrackBogie` 原来 `nowNanos − refreshNanos > 0.5 s` 不施力；主线程卡过 0.5 s 全船履带一起断开 → 车身掉到方块碰撞上，恢复刷新时被压缩的弹簧弹起。离线（18.9 t、每侧 7 格重型履带）：3.3 TPS + 每 10 刻卡 1 s → 上下 2.2 m、6 m/s；20/6.7/3.3 TPS 不卡则静止。物理线程跑在卡住的主线程前面时，车开出采样条带 6 m 后 `WheelGround.closest` 窗口只剩外延点 → 也会掉。
5. **不会开**还有一层：GV-1 驾驶员只认上层意图（GV-2/GV-4 = 战役），`/cai spawn` 的船没有意图 → 刹车停着（设计如此）。
6. `/cai spawn <ns> <name> <坐标>`：池船 `AIPool.spawn` → `AISchematic.repairAt`（方块 flag 34 + 延迟 `be.load` + 重建胶盒）→ 传送到坐标（质心）、单位四元数；`AIServerCommands` 默认黑板。拼错名字日志是 `SchematicKey@<hash>`（`default:t72` ≠ `default:T72`）。

## 不变量（以后改代码不能破坏）
- 结构炮塔的组装顺序固定：炮座 `taov$assemble` → 炮在（`mountGun`）→ 左手边 companion `assemble` → 量质量 → 重设 ai_manager `initialMass`，**同一次调用**里做完（`GroundTaovTurret.bringUp`），中间不能让 ai_manager tick。
- 给 TAOV 看的质量只用 `ServerShip.getInertiaData().getMass()`（`GroundTaovTurret.inertiaMass`，= ai_manager 与 MixinAIManagerCombatMass 的读法）；不用 `VsPhysics.mass` / `VSCompat.getShipMass`（VS 2.3 恒 100000）；读不到（≤ 1 / 非有限）就不重设。
- 炮座的方位 / 俯仰只按 TAOV 控制律驱动：接口速度 = clamp(−100·wrap(目标−`taov$getYaw/Pitch`)/20, ±100)，方位减船体偏航率，俯仰在初始朝向"正向 == X 轴"时取反（`GroundMountServo` = `ShipGunAccess.lay` = TAOV `CannonControllerBlockEntity.tickRotation`）。不靠读回炮管学符号。
- 车轮"过期"只按同船最新刷新比较（`WheelTuning.fresh`），整船停刷 60 s 才放手；主线程卡顿期间悬挂照撑、Create 驱动松开滑行（`WheelTuning.lagging`）。不再用墙钟单独判。
- 读 CBC 装不上的原因用 `GroundTurretProbe.dryRun`（`collectCannonBlocks` 只读 + 轴向检查），不要指望 `taov$assemble` 或 `lastException`。
- 反编译源码只在 research 分支，主线只写结论和类 / 方法名。

- 炮座俯角下限按车体 + CBC 炮座（30°）算，不按真 T-72 −6°；炮塔外壳（companion 装配体）不算遮挡（不挡炮、不挡弹）。
- `/radar_ai ground goto` 前进必须走 GV-2 寻路（`GroundNavGoto`）；直线 `toPoint` 只留给倒车调试。
- 结构炮塔是 Create 装配体，CBC 方块射线打不到：炮塔命中只走 `GroundTurretArmor`（CBC `onClip` 钩子，反射），扣 TAOV 血条用 `AiCombatMass.onPercent`（血条跨度），不另造质量账。
- TAOV 池**复用船号**：按船号存的地面状态在 `AIPool.discard` 的 RETURN 清（`GroundShipReset.pooled`）；新造好的车先删同号火控条目。回池船体仍在，`shipById` 判不出"车没了"（GV-12）。
- TAOV 存的蓝图不含组装后的炮塔（装配体不是船上方块）：造车缺炮按随包 `ground_ai/t72_turret_ref.nbt` 补（只放空格）；补 `.nbt` 要同时改 `block_data.size`、列表 `count`、`y_bound`（GV-12）。

## 无效试法
- 用 `VsPhysics.mass` 量组装前后质量再重设 initialMass（GV-9 `045aa41e`）：VS 2.3 下恒 100000，把满血质量抬到 100 t，2 s 后必判死（10-31 日志 7 次）。
- 用 ordinance_tel 当转台带 CBC 炮：用户包里改过的 CBC 对 Create 轴承搬运的散装炮块抛 `unmovableBlock`（GV-8）→ 换成 TAOV 结构炮塔。
- 读回炮管方向、三次反向翻号学轴向（GV-9 初版 `GroundMountServo`）：要先动起来才学得到，第一次命令和其对径点会卡住；TAOV 的符号是确定的 → 改用 TAOV 控制律。
- 只把重型履带悬挂调硬 / 调阻尼：离线 30/51 t 与 18.9 t 不卡时都静止，跳动只在主线程卡 > 0.5 s 时出现，与悬挂参数无关。

## 回归保护
- `tools/ai/test_track_sim.py`：`lag_rest_*`（3 TPS + 卡 1/2 s、1.7 TPS 静置 yRange ≤ 2 cm、无离地）、`lag_drive`（4 m/s 遇 2 s 卡顿不弹、卡顿中不加速、之后接着开）、`lag_unplugged`（单格断开 0.5 s 后不出力）。
- `tools/ai/test_ground_gunnery.py`：`mount_servo_{south,west,north,east}`（按 CBC 积分式，四朝向方位 / 俯仰 ≤ 0.5°、170°→−170° 走近路）+ 变异 `mount-pitch-flip-ignored / mount-flip-rule-wrong / mount-rate-sign-flipped / mount-no-wrap`。
- `tools/ai/test_ground_blueprint.py`：`taov:mass-read-like-taov`（变异 `bringup-reads-vsphysics-mass`、`rebaseline-takes-any-mass`）、`taov:bringup-order`、`taov:companion-follows-left-mount`、`taov:rebaseline-initial-mass`、`taov:companion-left-is-mount`、`taov:gun-at-mount+2-along-facing`、`taov:companion-anchor-glued`（读随包 `default-T72.nbt`）+ 源码变异。
- 日志：`[GV-9] tank ship N: mount … assembled; companion assembled at …; hull mass A -> B kg, TAOV full-health mass reset on 1 ai_manager(s)`；`[GV-9] … mount laid at yaw … bore read back differs by …`（约定不一致会是 WARN）。

## 复发记录
2026-10-30｜池船 T72 不装炮 / 回收 / 履带断开｜GV-9
2026-10-31｜重设满血质量用了恒 100000 的质量读法，炮塔组装后 2 s 判死｜GV-9

2026-10-31｜站在车边 "below depression limit"（−6° 下限）；goto 直线不寻路｜GV-9 §10
2026-11-03｜二次召唤同号船继承旧 AI（不瞄准、乱放烟）；存蓝图丢炮塔｜[GV-12](../../docs/ai/tasks/2026-11-03-gv12-reuse-graft-smoke-urban.md)
