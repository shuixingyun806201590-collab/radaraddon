# GP-1 机炮吊舱：开炮卡顿 + 换 CBC 穿甲 / 高爆弹

- 状态：待审
- 来源：紧急 bug + 用户 10-26 原话「修改一下我们mod的机炮吊舱 好像有玩家反馈说开一炮卡一下 其次炮弹效果不行需要换成CBC的穿甲高爆弹」
- 执行：Claude（云会话，GP-1）；允许替代：无
- 准入：推送 GitHub；本机无 `libs/`，**不能 compileJava / 进游戏**
- 审查：Claude Opus 5.5 / 高（不是执行会话）；专责验收：无
- 基线：`integrate-20261014@ddd81f49` ｜ 分支名：`feat/gun-pod-cbc`
- 部署：本卡不部署（用户指定）
- 相关技术卡：已查，[飞行弹坐标](../../../工作经验/lessons/projectile-shipyard.md)（CBC 弹不 pin/discard）
- 不许碰：Registry ID、存档键（只加不存盘的同步键 `Ovx/Ovy/Ovz`）、机枪逻辑弹、`RcwsShotPacket/RcwsImpactPacket` 编号

## 1 目标与玩家可见结果
吊舱（`cannonturret`）和重型 RCWS 机炮打真 CBC 机炮弹：AP / HE 交替带曳光，HE 近炸开关生效；准星圆按新弹道；开炮不再每发卡一下（以游戏内 `[RcwsPerf]` 证明）。

## 2 已证事实（基线文件:行号）
- 吊舱 `CannonTurretBlockEntity extends RcwsStationBlockEntity`，与重机炮共用 `RcwsStationBlockEntity.fireGun`（:441-515），间隔 `CANNON_INTERVAL=10`。
- 旧炮弹是逻辑弹：`RcwsRoundService.launch`（:82-114）每发 `DsShotReceipts.admitted`、炮口粒子、`sendShot`；`tickDim`（:123-153）每发每 tick：`WorldShipRayClip.clip`（世界 DDA + VS 射线船查询 + 每船体素 DDA）、`sweptShip`（`VsShipCache.queryAround` 后每船 `clipShip`）、`getEntitiesOfClass`；命中 `RcwsShellFlight.impact` → `WeaponDestructionService.damageCell(..., immediate=true)`（:80-108，同步发 Forge `ExplosionEvent.Start`+`Detonate` 并立即提交破坏/CBC 裂纹）；每发再发 `RcwsImpactPacket`。
- 玩家开火时 `DsShotReceipts.admitted` 因无 lease 且 `DsLaunchContext.aiHost()!=host` 直接返回 0；`DsLearnStore` 写盘在后台线程（`radaraddon-learn-log`）——**疑点①对玩家不成立**。
- 客户端 `SafeClientDispatch` 每包一次 `Class.forName+getMethod` 反射，微秒级，不是帧卡。
- CBC 5.8.2 `ap_autocannon.json` / `flak_autocannon.json`：gravity -0.025、drag 0.01（线性）；`AbstractCannonProjectile.tick` 位置 += v + F/2，速度 += F（javap 核对）。近炸引信 `DetonationDistance`、着发/过期都会炸。
- 可复用做法：`campaign/CampaignGepardGun.fire`（CBC 弹 + 近炸引信 + 反射 setFuze）、`ai/AiNoseGun.spawnAlong`。

## 3 设计（定死）
- 新 `rcws/GunPodBallistics`（纯 Java）：SPEED 10 格/tick、GRAVITY/DRAG 取 CBC、SPREAD 0.3、RANGE 220、LIFE 由射程算（=28）、PROX 3；弹带 `ap(belt)`；`fuze/heFuze`；`launchVelocity`=方向·初速+船速；`step`（CBC 一 tick）/`position`（闭式）；`lead`（反解所需 v0，要求 |v0-船速|=初速，二分求最早相遇）；`aim`（静止点，AI 用）。
- 新 `rcws/GunPodCbc`：`fire(level, from, dir, belt, prox, ownShip, owner)` → `FIRED/NO_ROUND/BLOCKED`。先 `isLiveMinecraftLevel`；本船包围盒内沿炮线一条 `clipShip` 体素检查，挡住则 BLOCKED（不扣弹）；CBC 注册表取 `ap_autocannon`/`flak_autocannon`（缺一用另一）；`shoot(SPEED, SPREAD)` 后叠本船炮口点速度（`VsPhysics.pointVelocity`/20）再 `addFreshEntity`；`setLifetime/setTracer/setOwner`；HE 反射 `setFuze`（近炸带 DetonationDistance=3，关近炸用着发）；盖 `radaraddon_host_ship`；仅 `DsLaunchContext.aiHost()==ownShip`（AI 炮位）时登记学习回执；炮口焰+音效沿用。
- `RcwsStationBlockEntity.fireGun`：cannon 分支改调 `GunPodCbc.fire`，成功后 `gunAmmo--; belt++`；`RcwsRoundService.canAccept` 只管 MG；`belt` 不存盘。`getUpdateTag` 附 `Ovx/Ovy/Ovz`（本船炮口速度，格/tick；不写 `saveAdditional`），客户端 `ownVel()`。
- HUD（`RcwsStationScreen.drawLead`）重炮用 `GunPodBallistics.lead(炮口, 锁点, 锁速/20, ownVel)`，圆画在 炮口+解方向·距离；距离刻度用 `GunPodBallistics.SPEC`。
- AI（`DsMountedGuns.fire`）重炮射程门 `GunPodBallistics.RANGE`，炮管方向 `GunPodBallistics.aim`（含本船速度）。
- 计时：新 `rcws/RcwsPerf`，每键 10 秒一行 `[RcwsPerf] key n= avg= max=`：`server.cannonShot` / `server.mgShot`（fireGun 全程）、`server.roundTick`（MG 逻辑弹每 tick）、`client.frame` / `client.frameAfterShot`（开炮后 0.5 s 内帧时）。
- 协议：rcws 通道 `PROTOCOL "3"` 不变——字段/编号/客户端处理都没变；服务端只是不再为机炮发 Shot/Impact（客户端 cannon 分支保留可解码）。主通道未动。
- 明确不做：机枪；后坐（原代码无后坐，不新增）；删除 `RcwsRoundService`/`RcwsShellFlight`（MG 仍用；`RcwsShellFlight.launch` 已无调用者）。

## 4 验收（不许删改）
- `tools/ai/test_gun_pod_cbc.py` 当前树全过；`--old`（ddd81f49）失败。javac 编译真实 `GunPodBallistics/RcwsBallistics/RcwsPerf/RcwsRound*`：弹带交替、prox→近炸、继承船速、闭式=CBC 逐 tick、四种场景按解方向生成的弹真命中（<0.35 格）且直瞄对照脱靶、寿命覆盖射程、`[RcwsPerf]` 限频。
- `tools/ai/test_rcws_world_aim.py` 编译真实 `RcwsStationBlockEntity`：重炮远程开火从本站船炮口沿世界方向飞（经 GunPodCbc 桩）；弹道饱和只拒 MG，满簿时重炮仍开火且不占簿。
- 全量 `tools/ai/test_*.py` 对比基线无新增失败。
- 游戏内（待验）：见第 6 段步骤。

## 5 自检
- [x] 已推送：见第 6 段提交号
- [ ] 编译通过——**编译待验**（本机无 `libs/`，Gradle 不可用）
- [x] 相关测试全跑（第 6 段）
- [x] 回归测试在旧代码上失败（`--old`：22 项失败）
- [x] 无吞异常新增（GunPodCbc 的反射 setFuze 与 CampaignGepardGun 同法：缺 setter 只丢引信）；新静态状态仅 `RcwsPerf` 窗口
- [x] 协议 / 存档键 / 注册 ID：未改（只加不存盘的同步键 Ovx/Ovy/Ovz）

## 6 结果（执行者填）
- 卡顿根因：**未在游戏内证实**。静态排查 + 替身计时：纯逻辑每发约 16 µs（旧）/ 0.35 µs（新），玩家路径学习回执直接返回、写盘在后台线程、反射分发微秒级——①④排除。剩下的每发同步重活都在旧逻辑弹路径本身：每 tick 世界+全船射线、扫船体素、实体框，命中时同步破坏提交（两次 Forge 爆炸事件 + CBC 裂纹/拆块，打船时 VS 重建碰撞、客户端重网格化）。机炮改 CBC 实体后这些全部不再走；`[RcwsPerf]` 用于实测确认。
- 测试：见交付报告；游戏待验。
- 游戏验收步骤：①双端同 jar 全退再进；②吊舱装弹，对地/对船连射 10 秒，看日志 `[RcwsPerf] server.cannonShot`（期望 max < 1 ms）和 `client.frameAfterShot` 与 `client.frame` 的 avg/max 接近；③曳光弹 AP/HE 交替，HE 打地面爆炸；④按近炸开关（op 6）后对空中目标，HE 近炸；⑤锁定移动目标，十字套 LEAD 圈连射能命中；直升机/飞机平飞中前射弹不落后；⑥炮口朝自己机身时提示「炮线被本机机体挡住」且不扣弹；⑦机枪不变。

## 7 风险与未知
- CBC 近炸引信只感知实体（VS 船不是实体），对船 HE 主要靠着发；对空 VS 飞机的近炸效果需游戏内看。
- `proximityFuzeArmingTime`（CBC 服务端配置）决定 HE 最早起爆距离；默认值未核。
- 炮管朝本机机体时直接拒射（旧逻辑弹穿过本机）；若玩家觉得受限，改为从包围盒外侧出弹。
- 客户端 `ownVel` 每 4 tick 同步一次（锁定时），剧烈机动时 LEAD 圈有少量滞后。
