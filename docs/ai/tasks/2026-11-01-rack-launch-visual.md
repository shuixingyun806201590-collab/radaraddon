# RLV-1 挂架发射出架动画（只改客户端画面）

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。
> 零返工一次通过 +10 分（[scoreboard](../scoreboard.md)）。报告与事实不符、删验收、没推送说推送，扣分比返工重。

- 状态：**被 RLV-2 取代**（[2026-11-02-rack-launch-seat](2026-11-02-rack-launch-seat.md)，用户选真实物理：出生点移到挂架座，不做客户端画面偏移；本卡不开工）
- 来源：用户 11-01："冷发射感觉割裂——挂架上的雾气消失，武器突然在前方下面出现"；用户定：只做客户端动画，性能和核心功能影响最小
- 执行：GPT（用户指定）；允许替代：Grok 4.7 / xhigh
- 准入：执行者必须能推送 GitHub；本机能 `compileJava` 更好，不能就在第 6 段写"编译未跑"，由 Grok 4.6 补编译
- 审查：Claude Opus 5.5 / 高（不是执行会话）
- 基线：`integrate-20261014@8bd56c86` ｜ 分支名：`feat/rack-launch-visual`
- 部署：本卡不部署 ｜ 合并整合线后由 Grok 4.6 部署
- 相关技术卡：已查，无
- 不许碰：服务端弹道/生成点/初速/碰撞/命中/近炸/AI 发射距离（`RackVsLaunch.resolve` 的返回值、`shoot(...)`、`AamDropSafe` 的冷发射物理、`BreadMissileVsSafety`）；主通道 `RadarAddonNetwork`（374）；Registry ID、存档键；挂架方块状态切换

## 1 目标与玩家可见结果
挂架发射的弹，客户端画面上从挂架座位**原位**脱离：先随载机略微下沉、前移（冷发射），再平滑并到服务端真实位置；点火瞬间有尾焰闪光。不再出现"挂架上的弹消失，前下方 2–3 格凭空冒出一枚已经在飞的弹"。服务端行为一字不改。

## 2 已证事实（文件:行号，基线 8bd56c86）
- 生成点统一来自 `bread/procedures/RackVsLaunch.java:141` `resolve(world,x,y,z,alongFacing,dropY,pitchBias)`：生成点 = 挂架中心 + facing×alongFacing，Y = y + dropY；船上再经 `shipyardPosToWorld` 转世界坐标（:163-176）。约 20 个调用点：空空弹 `CloseMissile1rackgoProcedure:39`、`Missile2rackgoProcedure:46`、`FarMissile1rackgoProcedure:39`，对地/反辐射/电视制导 `AgmMissilerackgo/ArmMissilerackgo/TvGuidedMissilerackgo/Missilerackgo/Mixedracklasermissilefire/Agmmissilemixedrackgo`，`RocketpodOps:170`、`FarRocketOps:429/526`、`LaserPodRackFire:130`、`HeavyBombDrop:28`、`TorpedoOps:310`，以及照明/烟雾/喷火/干扰发射器。导弹类常用 `alongFacing=2.6, dropY=-1.0`，即生成在挂架前 2.6 格、下 1 格。
- 生成后立刻有初速：`CloseMissile1rackgoProcedure.java:69` `setPos(launch)`，`:71` `shoot(dx,dy,dz, 2, 0)`（2 格/tick）；`AamDropSafe.markFromRack`（`AamDropSafe.java:136` 起）再叠载机惯性 `BreadMissileVsSafety.applyLaunchInertiaNow`（`BreadMissileVsSafety.java:427`），并给发射期免碰撞（`markLaunchNoclip` :318）。
- 点火延迟：`AamDropSafe.freefallTicks(e)`，即 NBT `radaraddon_aam_ignite`。默认 `AamRackSettings.IGNITE_DEFAULT=10`，上限 `IGNITE_MAX=40`（`aam/AamRackSettings.java:27,29`）。PersistentData 不同步客户端；现有 `AamLaunchDirPacket` 只同步朝向（`AamDropSafe.flushLaunchDirSync`）。
- 发射后同一过程把挂架方块换成空挂架（`CloseMissile1rackgoProcedure.java:107-134`）。挂架座的世界坐标可用 `RackVsLaunch.rackWorldCenter(level, rackPos)`（`:400`），它已兼容 VS 船和组装体挂架（`ContraptionRackAccess.spawnWorldFor`）。
- 副通道 `network/ExtNetwork.java:16` 协议 "8"，`registerMessage(id++, …)` 顺序追加；主通道 374 不许动。
- 已有客户端实体渲染 mixin 先例：`mixin/client/MixinEntityRenderDispatcherSeekerHide.java`（`EntityRenderDispatcher.m_114397_` shouldRender）。
- 冷发射"雾气"粒子从哪里生成（挂架过程、弹实体 tick，还是客户端渲染器），**执行者先查清并写进第 6 段**，再按 3.4 改。

## 3 设计（定死）
### 3.1 服务端：只"记账 + 发包"，不改任何返回值
- 新顶层类 `bread/procedures/RackLaunchVisualBook`（服务端，静态）：
  - `resolve()` 在 `return spawn` 前调用 `RackLaunchVisualBook.note(level, rackPos, spawnWorld)`，只记录，不改 spawn。记录内容：`(维度, gameTime, spawn 世界坐标, 挂架座世界坐标 = rackWorldCenter, 载机速度)`。载机速度用已有的 VS 船速度读法（参照 `BreadMissileVsSafety.applyLaunchInertia` 的取法），没有就记 0。
  - 记录只保留当前 tick，跨 tick 清空。上限 256 条，超出丢最旧。
- 新顶层类 `bread/procedures/RackLaunchVisualSync`（`@Mod.EventBusSubscriber`，FORGE 总线）：
  - `EntityJoinLevelEvent`（服务端，`!loadedFromDisk()`，`entity instanceof Projectile`，`tickCount<=1`）：在本 tick 的记录里找 spawn 与实体位置距离 < 0.25 格的一条。命中且 `|座位 − spawn| ≥ 0.5` 格，就**延到同 tick 的 ServerTick END 再发包**，保证与实体生成包同批到达且 `addFreshEntity` 已完成。延迟队列元素是顶层 record。被 `discard()` 的实体不发。
  - 发 `RackLaunchVisualPacket` 给 `TRACKING_ENTITY`。
- 停服、换存档时清空静态表（`ServerStoppedEvent`）。

### 3.2 网络：副通道新增一个包，ExtNetwork 协议 8 → 9
- 新顶层类 `network/RackLaunchVisualPacket`：`int entityId; float seatDx,seatDy,seatDz`（座位 − spawn，世界系）`; float carrierVx,carrierVy,carrierVz`（格/tick）`; byte igniteTicks`（取 `AamDropSafe.freefallTicks`，非冷发射弹按 0）。
- 解码要校验：有限值；|seat| ≤ 8 格，否则丢弃；igniteTicks 夹到 0..40。
- 在 `ExtNetwork` 末尾追加注册，`PROTOCOL` 改 "9"，注释写明 9 是 RLV-1。

### 3.3 客户端：一个通用渲染偏移，不改任何武器渲染器
- 新顶层类 `client/RackLaunchVisualClient`：`Map<Integer, RackLaunchVisualState>`（顶层 record：seat 偏移、载机速度、ignite、开始的客户端 tick、时长 T）。实体移除、换世界、断线时清理。
- 纯函数顶层类 `client/RackLaunchVisualCurve`（**无 MC 依赖**，便于 javac 测）：输入 `(t = age + partialTick, T, seat偏移, 载机速度, 实体相对生成点的真实位移)`，输出画面偏移 `Δ`（加在渲染坐标上）：
  - 出架轨迹 `eject(t) = seat + carrier·t + down·(e·t + ½·g·t²)`，e、g 取配置（默认 e=0.15 格/tick，g=0.04 格/tick²）；
  - 画面位置 `visual(t) = lerp(eject(t), actual(t), s(t/T))`，s 为 smoothstep（两端导数 0）；`Δ = visual − actual`；
  - `t ≥ T` 时 `Δ = 0`；T 默认 `min(max(ignite, 6), 14)` tick，配置可改；
  - 输入非有限值一律返回 0。
- 渲染钩子：新 mixin `mixin/client/MixinEntityRenderDispatcherRackLaunch`，作用于 `EntityRenderDispatcher.render(Entity,double,double,double,float,float,PoseStack,MultiBufferSource,int)`（SRG 名执行者自己核对，按项目惯例 `remap=false, require=0`）。在 HEAD 用 `@ModifyVariable` 或 `@ModifyArgs` 给 x/y/z 加 Δ。只对 `RackLaunchVisualClient` 里有记录的实体生效，其余直接返回。
  - 同时让 shouldRender（`m_114397_`）对这类实体在 T 内返回 true，避免"真实位置不在视野、座位在视野"时被剔除。
  - mixin 内不硬引本模组实现：只调 `RackLaunchVisualClient` 的一个静态方法，必须用 try/catch 包住，异常时偏移按 0。

### 3.4 粒子与点火
- 收到包时，在挂架座位置放一团冷发射烟（复用现有粒子），之后 T 内每 tick 在**画面上的弹尾**补少量烟，而不是只留在挂架。原来留在挂架上的那团雾：若由服务端在挂架处生成，保留但减量；若由客户端生成，改到 3.4 的新逻辑。查到的来源写进第 6 段。
- `t = ignite` 那一 tick，在画面弹尾放一次点火闪光（复用已有尾焰或火焰粒子），可加点火音，音量不超过发射音。
- 客户端配置 `radaraddon-client.toml`（或现有客户端配置）新增 `rackLaunchVisual.enabled`（默认 true）、`durationTicks`、`ejectSpeed`、`dropGravity`，改完即时生效。

### 3.5 明确不做
服务端生成点、初速、碰撞、命中、点火时刻不变；不做垂发（`resolveVls`）、不做 CBC 炮弹；不改挂架方块模型；不加主通道包。

## 4 验收（不许删改；要改先在卡上申请）
- A1 曲线（`tools/ai/test_rack_launch_visual.py`，javac 编 `RackLaunchVisualCurve`，调真实类）：
  - t=0 时 `actual+Δ = 座位`；t≥T 时 Δ=0；
  - t 从 0 到 T 的画面位置逐 tick 连续：相邻帧跳变 ≤ max(|真实速度|, |载机速度|+e+g·T)+0.05；
  - 非有限输入时 Δ=0。
- A2 匹配：抽出纯函数（spawn 与实体位置配对、同 tick、<0.25 格、座位偏移 ≥0.5 才发）。测试覆盖正例，以及反例：跨 tick、距离 ≥0.25、读档实体、偏移 <0.5。
- A3 回归测试在旧代码上失败：在 8bd56c86 上跑 A1/A2 必须失败（类不存在或断言失败），并在第 5 段贴输出。
- A4 服务端零改动证明：`git diff 8bd56c86 -- 'src/main/java/**/RackVsLaunch.java'` 只多一行 `RackLaunchVisualBook.note(...)`；所有 `*rackgoProcedure.java`、`AamDropSafe.java`、`BreadMissileVsSafety.java` 无改动。
- A5 协议：`ExtNetwork` PROTOCOL="9"；`RadarAddonNetwork` 仍为 "374"；新包编解码往返测试，包括越界/NaN 被丢弃。
- A6 顶层类：新 record、状态类、包都是顶层类（`grep -n "^\s*\(static \)\?\(record\|class\) " ` 只命中文件主类）。
- A7 现有测试不退化：引用 `ExtNetwork` 的 `test_arm_pilot_lock`、`test_ir_seeker_r2`、`test_kh38_network`、`test_naval_gun_reset`、`test_rcws_world_aim`、`test_ship_ai_player`、`test_tel_gunner`，加上 `test_naval_gun_1031`、`test_emals_assets`、`test_rotor_sync`、`python tools/ai/workspace.py check`，全部通过。钉了 ext 协议号的改成"≥9"或新号，逐个写明。
- 游戏内检查项（交给整合卡清单）：
  1. 地面挂架发射近距空空弹：弹从挂架座位滑出、下沉，约 0.5 秒内并到飞行轨迹，没有瞬移；点火有闪光。
  2. VS 船或飞机以 30+ 格/秒航行时发射：弹先随载机前移，不被甩在后面，也不闪到前面。
  3. 火箭巢、远程火箭、炸弹各发一次，没有异常偏移。
  4. 关掉 `rackLaunchVisual.enabled` 后与旧版表现完全一致。
  5. 连续齐射 8 发，客户端帧率无明显下降。

## 5 自检（交付前逐条勾）
- [ ] 已推送，提交号：
- [ ] 编译通过（命令 + 输出末几行）｜或写"编译未跑"
- [ ] 相关测试全跑，各自通过数；失败照实写
- [ ] 回归测试在旧代码上失败（贴输出）
- [ ] 无吞异常（mixin 里的 try/catch 例外，须注释原因）；新增静态状态在停服、换世界时清理
- [ ] 协议：ext 8→9；主通道未改；存档键、注册 ID 未改
- [ ] 与整合线冲突文件（`git merge-tree --write-tree origin/integrate-20261014 HEAD`）
- [ ] 渲染 mixin 的 SRG 名已对照 1.20.1 映射核实（写出来源）

## 6 结果（执行者填）

## 7 风险与未知
- 画面与判定位置在 T 内不一致：冷发射期不点火，近炸保险 2 秒（`AamDropSafe.PROX_SAFE_TICKS=40`），影响可忽略；若有"跟弹相机"（V 键），确认相机跟的是实体真实位置，T 内不跟画面偏移，或二者一致，写明结果。
- 实体生成包与新包到达顺序：设计里已延到 tick END 发；若仍出现第一帧闪现，在客户端对"刚生成、尚无记录"的挂架弹做 1 tick 的隐藏缓冲（可选，写明）。
- 组装体挂架（CBC 炮座挂架）的座位坐标走 `rackWorldCenter`，需游戏内确认。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）
