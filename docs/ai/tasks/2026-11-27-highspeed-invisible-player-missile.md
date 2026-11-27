# HSE-VIS — 高速时坐垫上的玩家不画、导弹发射后整枚消失（无模型/尾烟/爆炸）
状态：Claude 定位（2026-11-27），**读码推断 + 一条实机帧迹证据，未实机验证修复**；仅文档。执行者待用户指定（建议 GPT 写、Claude 审并上台架）。
用户报告（实机 b9e701f43，无光影，VS 载具，航速 200→1000 m/s，y≈146）：① 高速时不渲染玩家模型（坐在坐垫上）；② 发射导弹，激活那一刻起模型不显示，没有尾烟、没有爆炸。

## 1. 机制（都指向同一个根：高速时玩家身边没有“可用的区块”）
### 1a. 玩家模型——客户端，原版的一条渲染门
- 原版 1.20.1 `LevelRenderer.renderLevel` 画实体前要求：`level.isOutsideBuildHeight(y) || isChunkCompiled(entity.blockPosition())`。实体所在的 16³ 渲染分区**没编译完就整只不画**（Embeddium 下 = 该分区已建好）。
- 1000 m/s ≈ 62 区块/秒，玩家在一个区块里只停留约 16 ms（一帧）。分区编译是异步的，永远赶不上 → 每一帧玩家所在分区都“未编译”→ 玩家、载具上的其他实体、身边的导弹都被跳过。
- 实机证据（T1 帧迹“Local seated third-person render observations”）：第三人称后视 250 个窗口、前视 67 个窗口，**`noPre` = 全部**（`RenderPlayerEvent.Pre` 一次都没触发），而同时“玩家所在区块已加载 250/0”。即：区块在、实体在，只是渲染被这道门挡了。
- 本项目早就踩过这道门并有现成解法：`client/ParachuteSkippedDraw`、`para/client/ParatrooperShipDraw`（实体通道之后，把“仅因分区未编译而被原版跳过”的实体用自有 buffer 按原版变换补画，不会重复画）。只是没覆盖到本地玩家/乘员/弹药。

### 1b. 导弹——服务端 + 客户端两层
- 服务端：VSPEED-2（`world/ChunkDemand` + `MixinPlayerTicketTrackerNoNewWhileFast`，配置 `noNewChunksWhileFast`，阈值 `noNewChunksSpeed` 默认 100 m/s，玩家从其 4/5 起算）规定：玩家过快时，视野区块**只有“已存盘完整”的才给票**，未探索地带一个都不加载。导弹实体生成在玩家所在区块：
  - 该区块未加载/不是 ENTITY_TICKING → 实体不 tick（不飞、不出尾烟、不触发爆炸）；
  - 原版 `ChunkMap.TrackedEntity.updatePlayer` 还要求 `isChunkTracked(player, 实体区块)`，区块没发给玩家 → **实体根本不下发客户端**；
  - 爆炸/特效若走 `TRACKING_CHUNK`/`TRACKING_ENTITY` 分发，同样无人接收。
- `munition/terrain/AmmoChunkLeases`（短租约，`MAX_ADDS_PER_TICK=8`，“never synchronously load or generate”）与 `MunitionRuntime`（逻辑记录与“可选表现”分离）说明逻辑弹道可能仍在算，但**表现层依赖真实实体被跟踪**，高速下这个前提不成立。此条为读码推断，哪一层先断尚未用计数器证实。
- 即使实体下发了，客户端仍会再撞 1a 的那道门（导弹刚离架时与玩家同分区）。

## 2. 先用现成手段各证一次（不写代码）
1. 同一航线降到 **<80 m/s** 再发射/看第三人称：玩家与导弹应恢复 → 证实与速度门相关。
2. 高速飞**已探索过**的地带发射：若导弹有模型/尾烟但玩家仍不画 → 1b 是“未探索无区块”，1a 是独立的渲染门。
3. 飞到 **y ≥ 320**（建筑高度以上）看第三人称：原版此时跳过编译检查，玩家应出现 → 直接证实 1a。
4. `/radar_vsahead` 与 `/radar_hse status`（需 `-Dradar.hse.lifecycleAudit=true`）在发射前后各取一次：看导弹实体是否 join、被拒的 FULL 读次数。
不改 `/radar_cruise opt` 做对照也可，但那会把 13–17 s 的服务端停顿带回来，不作为方案。

## 3. 修复方向
- **A（客户端，小，先做）**：把 `ParachuteSkippedDraw` 的做法推广成通用的“被未编译分区跳过的实体补画”：本地玩家（第三人称）及其载具链上的乘员、以及带 `chunkload_weapons` 标签/本模组弹药类型的实体。判据沿用现成的 `skippedForSection(inView, outsideBuildHeight, sectionCompiled)`，自有 buffer，原版变换。不动世界状态、不发包。验收：1000 m/s 第三人称 `noPre` 归零（帧迹已有这项计数），低速不重复画（`extraDraws` 低速为 0）。
- **B（弹药表现层，需设计，先证实 §2-4 再定）**：让“高速载机发射的弹药”的表现不依赖区块跟踪——`MunitionRuntime` 的逻辑记录经自有通道把位置/姿态/事件（点火、尾烟、爆炸）同步给发射者及附近玩家，客户端用自有渲染器画模型与粒子；真实实体在有区块处照旧。须守：不为弹道强制加载/生成区块（VSPEED-2 的前提）、协议字段登记、`AmmoChunkLeases` 上限不放宽、CBC/TAOV 弹药不 pin/discard。
- **不做**：关掉 `noNewChunksWhileFast`、提高阈值让它“看起来好了”、为玩家强制加载身边区块（会把未探索地带的生成洪峰带回来）。

## 4. 证据强弱
- 强：原版渲染门（源码）；帧迹 `noPre` 全中且区块已加载；VSPEED-2 的给票规则（源码与配置注释）。
- 中：1000 m/s 下分区永远来不及编译（按速度推算，未在台架量过编译延迟）。
- 弱/未证：导弹在服务端究竟卡在“未 tick”还是“未跟踪”；爆炸包的分发方式；已探索地带是否正常。
