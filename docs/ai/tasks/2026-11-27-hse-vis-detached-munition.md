# HSE-VIS-1 高速发射的弹药与座上玩家：显示不依赖区块，击杀流程不变

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。
> 报告与事实不符、删验收、没推送说推送，扣分比返工重。

- 状态：已审（写卡人已读现有代码，见 §2；设计定死）
- 来源：紧急 bug。用户实机 b9e701f43：航速 200–1000 m/s 时 ① 坐垫上的玩家模型不画；② 导弹发射那一刻起没有模型、尾烟、爆炸。定位见 [HSE-VIS 定位卡](2026-11-27-highspeed-invisible-player-missile.md)（其 §1b 的“哪一层先断”由本卡 §2 订正）。
- 执行：GPT（用户指定）；允许替代：无
- 准入：能推送 GitHub；能本机跑纯 Java 测试。整模组编译与整机台架由审查方代跑，执行者不得自称“已编译/已实机”。
- 审查：Claude（AIRC 会话，B 档最高强度；涉网络协议）；专责验收：无（不改制导律/气动/导引头）
- 基线：`integrate-20261014@b9e701f43` ｜ 分支名：`feat/hse-vis-detached-munition`
- 部署：本卡不部署；合并整合线后由既定部署者从 `integrate-*` 部署
- 相关技术卡：TK-001（船坞坐标爆心）、TK-015（船上效果跟船、远射不同步加载）、TK-017（容器真游戏回归）；已查，无直接冲突
- 不许碰：制导律与弹道数值、爆炸毁伤算式、`world/ChunkDemand` 与 VSPEED-2/3 各 mixin 的规则、`AmmoChunkLeases` 的上限常量、Registry ID、既有 SavedData 键的含义、主通道编号、CBC/TAOV 外部弹（不 pin/discard）、DH 设置

## 1 目标与玩家可见结果
载机 1000 m/s、脚下区块未加载/未探索时：
- 第三人称能看到坐垫上的自己（及同机乘员）。
- 发射目录内弹药：离架即有模型和尾烟，全程可见；命中或触地有爆炸画面和爆炸声。
- 对 VS 船、对已加载区域的实体/方块：击杀与毁伤和低速时一致。
- 对未加载地带：**只要求爆炸画面和音效**，不要求方块毁伤（用户 11-27 明确：“打未加载没事，因为没人在那里”）。
- 不因此新增区块加载/生成；帧率与服务端 tick 不变差。

## 2 已证事实（基线文件:行）
现有“逻辑弹药”运行时（10 月，Codex/Claude 所写）质量可用，网络与显示层本来就不依赖区块；断在入口和末端：
1. **接管只发生在实体自己的第一次 tick**：`munition/runtime/MunitionRuntime.java:71-88` `entityTick`，条件 `e.tickCount>1` 即放弃（:84）；调用点是各弹 `tick()` 开头（如 `bread/entity/Closemissile1tansheEntity.java:109`、`ordnance/OrdinanceMissileEntity.java:308`）。实体生成在非 ENTITY_TICKING 的区块里永不 tick → 永不接管 → 没有记录、没有快照。VSPEED-2（`world/ChunkDemand`，`noNewChunksSpeed` 默认 100 m/s）恰好让高速载机脚下不加载。**这是导弹整枚消失的第一断点。**
2. **默认关闭**：`MunitionSavedData.enabled`（:14/:20，缺省 false），只能 `/radar_munition prototype_on` 逐维度开（`MunitionEvents.java:44-47`）。关着时目录内弹药也走旧实体路径。
3. **目录只有 6 种**：`MunitionTypes.java:32-69` —— kind0 普通炸弹、1 火箭、2 中弹、3 近距红外 `Closemissile1`、4 滑翔弹、模块弹 `OrdinanceMissileEntity`。`bread/entity` 下其余约 40 种（AGM1–4、Farmissile1/2、巡航、防空等）仍是旧路径，**本卡不迁移**。
4. 同步不依赖区块：`net/MunitionNetwork.java:57` `sync` 按距离选受众（`MunitionSyncPolicy.interval`：发射者 8192 格、他人 2048 格，发射者每 tick），`PacketDistributor.PLAYER` 直发，协议版本 `"8"`。
5. 客户端已能画“无实体”的弹：`client/MunitionDisplay.java:249` `onRender` 对 `virtual && actual==null` 的轨迹用 proxy + 自有 `BUFFERS` 在 AFTER_ENTITIES 绘制，区块缺失用全亮；`:214` `effectActive` 在 `!world.hasChunkAt` 时仍出尾烟/声音。
6. 表示切换：`MunitionRuntime.java:337-341` 距最近玩家 >384 格或位置非 ENTITY_TICKING → `virtual=true`（`RepresentationAdapter.change`，虚拟表示不进世界）。
7. 末端：`MunitionRuntime.java:375-435` `commitImpact` 申请 EVENT 租约、最多等 `EVENT_WAIT_LIMIT_TICKS=40`，再调旧爆炸过程 `definition.impact().commit(level, representation, pos, target)`。画面与声音走原版范围分发（爆炸包约 64 格内），**远离的高速发射者收不到**；未加载处租约没到时也可能什么都不出。
8. 玩家模型：原版 `LevelRenderer.renderLevel` 要求实体所在渲染分区已编译（`isChunkCompiled`）；实机帧迹 317 个第三人称窗口 `RenderPlayerEvent.Pre` 0 次而区块已加载。现成解法 `client/ParachuteSkippedDraw.java`（判据 `skippedForSection`，自有 buffer 补画）。
9. 小毛病（顺手修，见 §3-E）：`MunitionRuntime.tick` 在无记录时仍每 tick 调 `sync`（:124），`sync` 为每个玩家新建 `HashSet/ArrayList×2` —— 空转分配。
- 不变量（抄自技术卡/AGENTS）：EventBus/tick/render/网络数据类型用顶层类；FakeLevel 先 `isLiveMinecraftLevel()`；世界渲染用自有 buffer；VS 只走 `VsPhysics`；远射不同步加载区块（TK-015）；爆心不得用船坞坐标（TK-001）。

## 3 设计（定死）
### A 接管不再依赖实体 tick（服务端）
- 新顶层类 `munition/runtime/MunitionSpawnAdmission`（Forge 总线，服务端）：
  - `EntityJoinLevelEvent`（LOWEST，未取消）：`level` 为真实 ServerLevel、`MunitionTypes.CATALOG.byEntity(e)!=null`、运行时开启、`e.tickCount==0` → 记入本 tick 的待查表（弱引用，上限 256，超限计数并放弃，不抛错）。
  - `LevelTickEvent` END（在 `MunitionEvents.tick` 调 `runtime.tick()` **之前**）：对待查表里“仍存活、仍未被接管（`records` 无其 UUID）、且 `!level.isPositionEntityTicking(pos)`”的实体调 `runtime.adopt(e)`，随即 `RepresentationAdapter.change(level, r, true)` 转虚拟。位置在 ENTITY_TICKING 区块的**不动**，仍由原来的首 tick 路径接管（正常场景零行为变化）。
- `MunitionRuntime.adopt` 改为包可见并保持原逻辑；`entityTick` 的 `tickCount>1` 条件不改。
- 新计数 `metrics.spawnAdmissions / spawnAdmissionOverflow`，进 `/radar_munition` 报告。
- 不为接管加载或生成任何区块。

### B 默认开启（用户常设决定：功能默认开）
- 配置 `radaraddon-munition`（或并入现有服务端配置）新增 `logicalMunitionsDefault = true`。
- `MunitionSavedData` **新增**键 `operatorOff`（boolean，缺省 false）；旧键 `enabled` 含义不变、照常读写。生效值 = `enabled || (logicalMunitionsDefault && !operatorOff)`。`prototype_off` 置 `operatorOff=true, enabled=false`；`prototype_on` 置 `enabled=true, operatorOff=false`。旧档无新键 → 默认生效；回退 = 一条命令或配置改 false。
- `MunitionRuntime.enabled()` 改为返回生效值；其余调用点不变。

### C 末端事件走弹药通道（爆炸画面 + 声音）
- 新顶层类 `munition/runtime/net/MunitionEventPacket`（弹药通道 id 3）：`dimension, serverTick, id(UUID), kind(int), eventType(byte: 1=DETONATE 2=WATER 3=DUD), x,y,z, radius(float)`；校验有限值与维度。**弹药通道版本 8 → 9**（双端同换，写进通道协议文档）。主通道不动。
- 发送点：`MunitionRuntime.commitImpact` 置 `terminated` 之后、调用旧爆炸过程之前发一次（每条记录至多一次，带 `generation` 防重）；受众 = `MunitionSyncPolicy.interval(dist, owner) != 0` 的玩家（即发射者 8192 格、他人 2048 格）。
- **未加载地带**：若 `eventAreaReady` 为假且命中的是地形（`impactEntity==null`、非船体接触），**立即**发事件包，不等租约；世界侧的毁伤提交流程原样保留（等租约、超时照旧），不改算式。即“画面声音即时，毁伤有就有、没有不强求”。
- 客户端新顶层类 `client/MunitionEventFx`：收到包后，若“相机距爆点 ≤ 64 格且该处区块已加载”则**不播**（原版路径已播，防重复）；否则按 `MunitionDefinition.visualStyle`/`radius` 播放分离爆炸：闪光 + 烟团粒子（复用现有客户端爆炸特效入口，粒子数受 `MissileSmokeBudget` 同一预算约束）+ 按距离衰减并按声速延迟的爆炸声（`SimpleSoundInstance`，上限同屏 8 个）。区块缺失时不读方块/流体。
- 客户端 `MunitionDisplay` 收到 `MunitionRemoval` 时的行为不变。

### D 被未编译分区跳过的实体补画（客户端）
- 新顶层类 `client/SkippedSectionEntityDraw`（Forge 总线，AFTER_ENTITIES，自有 `BufferSource`）：对“本地玩家（仅相机分离时）、与本地玩家同一载具链的乘员、本模组弹药实体（`MunitionTypes.CATALOG.byEntity!=null` 且未被 `MunitionDisplay.drawsDetached`）”，当 `ParachuteSkippedDraw.skippedForSection(inView, outsideBuildHeight, sectionCompiled)` 为真时，用原版变换调其渲染器补画一次。
- 不改 `ParachuteSkippedDraw`/`ParatrooperShipDraw` 的覆盖范围，三者对象集合互斥（按类型判）。计数 `extraDraws()` 供帧迹读取。
- 不 mixin 原版渲染门，不改 Embeddium。

### E 顺手修
- `MunitionNetwork.sync`：`records` 为空且该世界所有玩家的 `known` 为空时直接返回，不分配。

### 明确不做
- 不迁移目录外弹种（另卡分批）；不改制导/弹道/毁伤数值；不为显示或接管加载、生成区块；不放宽租约上限；不动 VSPEED 规则；不改 Registry ID；不改主通道。

## 4 验收（不许删改；要改先在卡上申请）
纯 Java 测试调用真实生产类（策略/编解码/判据），grep 源码不算。
1. **回归（旧代码必须失败）**：台架或带替身的运行时测试——载机 ≥200 m/s 于未加载区块发射 kind3 与模块弹各一枚 → 发射后 2 tick 内 `records` 含其 UUID 且 `virtual==true`，发射者收到 ≥1 个快照。基线上断言失败（无记录）。
2. 正例：静止、区块 ENTITY_TICKING 时发射 → 仍由首 tick 路径接管，`spawnAdmissions` 不增；轨迹与基线逐 tick 一致（位置差 ≤1e-9）。
3. 默认开启：全新世界与“旧档无新键”均生效；`prototype_off` 后重进仍关；`prototype_on` 恢复。旧键 `enabled=true` 的档行为不变。
4. `MunitionEventPacket` 编解码往返、非有限值拒收、跨维度拒收、同一记录只发一次（含表示代数变化时）。协议版本两端为 9，8 对 9 握手被拒。
5. 客户端防重：相机距爆点 ≤64 且区块已加载 → 分离特效 0 次；>64 或区块未加载 → 恰 1 次；同屏声音不超过 8。
6. 击杀流程三类，各与低速基线对照：a) 命中 VS 船：毁伤/击沉判定一致；b) 命中已加载地面与实体：爆炸毁伤一致；c) 命中未加载地面：发射者看到爆炸并听到声音，**不要求**方块毁伤，记录按原超时终结、租约释放、无残留票（`/radar_munition` 报告租约归零）。
7. 不新增加载：c) 场景前后 `AmmoChunkLeases` 的申请/拒绝计数与基线同场景相同；`ChunkDemand` 放行数不变；服务端已加载区块数不因本卡增加。
8. 玩家模型：整机台架 1000 m/s 第三人称，帧迹 `noPre` 窗口数降为 0 或 `SkippedSectionEntityDraw.extraDraws()` 与缺口数相等；静止/低速 `extraDraws()` 为 0（不重复画）；第一人称不画自己。
9. 性能：32 枚在飞时 `MunitionRuntime.tick` 增量 ≤0.3 ms/tick（`metrics` 自报）；无弹药时 `sync` 0 分配（测试用分配计数）；客户端补画与分离特效合计 ≤0.3 ms/帧（帧迹）。
10. 整模组 `compileJava` 0 错误（审查方代跑）；`python tools/ai/workspace.py check` 通过；`tools/ai` 下既有弹药测试全过，失败照实写。
- 游戏内检查项（交用户）：1000 m/s 第三人称看得到自己；发射后导弹模型+尾烟可见；打船有爆炸且能击毁；打未探索地面有爆炸画面和声音；降到 <80 m/s 一切与之前相同；无重复爆炸、无残影。

## 5 自检（交付前逐条勾）
- [ ] 已推送，提交号：
- [ ] 纯 Java 测试命令 + 通过数；失败照实写
- [ ] 回归测试在基线上失败（贴输出）
- [ ] 未声称编译/实机；注明哪些待审查方代跑
- [ ] 通道协议文档已更新（弹药通道 9）；SavedData 新键已登记
- [ ] 未碰“不许碰”清单

## 6 用户已答（11-27）
- “可能都要有”“方案必须涵盖所有及其未来可能有的武器”。目录外弹种与将来新增武器由通用层 [HSE-VIS-2](2026-11-27-hse-vis2-universal-weapon-echo.md) 兜底；本卡的 §3-C、§3-D 是它的前置，**先做本卡**。

## 7 推断与风险（非事实）
- 个别发射代码可能在 `addFreshEntity` 之后才设速度/朝向；A 段放在 LevelTick END 处理正是为避开它，但若有弹种跨 tick 才补设，接管到的初速会错——实现时逐个核对 6 个目录弹种的发射点并写进交付说明。
- 64 格防重阈值与原版/旧特效的强制粒子范围不完全重合，64–96 格可能出现一次重复或缺失；台架按 32/64/96/128 格各拍一次再定是否微调（改阈值须在卡上申请）。
- 光影包下 AFTER_ENTITIES 自有 buffer 补画的外观未验。
