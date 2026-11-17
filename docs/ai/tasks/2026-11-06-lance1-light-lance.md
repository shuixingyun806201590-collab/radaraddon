# LANCE-1 CBC 方镜筒光矛接入游戏（底座组装 / FE / 前摇 / 四色阶段 / 过载自爆 / 远距光柱）

- 状态：待审（编译待验、游戏内待验）
- 来源：用户 11-05/06 口述机制（整合会话派单）；美术 `origin/art/cbc-light-lance-20261106`（`docs/ai/assets/cbc_light_lance_20261106/README_CN.md` 在美术分支）
- 执行：LANCE-1 子会话（Claude）；准入：能推 GitHub；容器无 Gradle/MC，编译与游戏内只能待验
- 审查：整合会话 `session_01SwoeVDMmcxhb1tnsJRg9fP` 指定（不是本执行会话）
- 基线：`integrate-20261014@34db07f1` ｜ 分支：`feat/light-lance`
- 部署：本卡不部署；合并整合线后按 G5 流程
- 相关技术卡：[TK-013 CBC 大炮](../../../工作经验/tech/TK-013-cbc-cannons.md)、[TK-009 破坏队列](../../../工作经验/tech/TK-009-destruction-wedge.md)、TK-012 本舰保护（本舰透明）
- 不许碰：主通道 `RadarAddonNetwork`、已有 Registry/NBT/SavedData、CBC/TAOV 弹体、破坏调度内部

## 1 目标与玩家可见结果
CBC 炮座上方 2 格放「光矛机匣」，往前接 ≥1 节「散热节」、任意节「直管」、最后「炮口」，像 CBC 炮一样组装（CBC 渲染底座和炮体）。炮座六面相邻放可放电的供电方块（创造电池、电池、蓄电器等）后，开火面红石保持 = 按住扳机：3.5 s 充能 → 红光束，持续照射依次升黄、白、淡蓝；淡蓝即过载，不能停，5 s 后炮体自爆。散热片随热量变温/红热（美术 heat_warm/hot 贴图），开火积白烟、停火两股上冲白烟（面包 whitetrailsmoke_1 原帧）。光柱方截面、发光、远处可见。

## 2 已证事实
- CBC 5.8.2 反编译（Modrinth 官方 jar，与包内 5.8.3edited 差异未核）：
  - `MountedBigCannonContraption.collectCannonBlocks`：从炮座上方 2 格起沿 `getFacing` 轴两向收 `BigCannonBlock`，同材质且双向 `isConnectedTo` 才连；两端 `getOpeningType` 必须一开一闭（同则 `invalidCannon`）；`initialOrientation` 指向开口端，`startPos` = 闭口端前一格（本地坐标）。
  - `fireShot`：空炮第一格 `count==0 && air` 直接 return → 光矛不取消 CBC 方法，fireShot 只当“按住 10 tick”。
  - `CannonMountBlockEntity.onRedstoneUpdate` 每次红石变化把当前 `firePower` 交给 contraption；炮座方块态 `FIRE_POWERED`。
  - `PartialBlockDamageManager.damageBlock`：累计点数 ×(1/韧性) ≥ 10 碎块 → `damageCell` 的剂量即 CBC 损伤点。
- Create 0.5.1.j：`AbstractContraptionEntity.setBlock(localPos, info)` 公开，散热节换热度态用它（Create 自己同步、重建网格）。
- 项目先例：巨炮 `cannon/naval/NavalCannonTubeBlock`（钢材质 CBC 管件 + 自有 BE + `BigCannonBlock.onPlace` 自连）；`MixinMountedBigCannonFire` 反射 `NavalCbcBridge`（CNF 规则）。
- 破坏：`WeaponDestructionService.damageCell(level, 存储格, 剂量, false)` 走 pendingContacts 合并 + 队列（TK-009 不变量：每种等待有上限、卡死不静默），只认已加载区块。
- 美术：四模块共用 512² 图集 `light_lance.png`，heat_warm/hot 是同 UV 的整图换色；OBJ 为 Blockbench 底左 UV（`1-v`）。总长 = 3.25 + R + G。
- 技术卡不变量（抄）：TK-013 组装失败多静默、炮轴与 facing 同轴、区块重载后 `getContraption()` 先空；TK-009 新增等待点要有上限——本卡**不新增**破坏等待点，只调 `damageCell`。
- 无效试法：无（新功能）。feat/beam-pd 远端尚不存在（`git ls-remote` 11-05 无），光束渲染/天气系数各自实现，见第 7 段统一点。

## 3 设计（已实现）
- 方块（新 ID，只追加）：`light_lance_receiver`（闭口，只向 FACING 连）、`light_lance_radiator`（HEAT 0/1/2）、`light_lance_guide`、`light_lance_muzzle`（只向后连）；BE `light_lance`（`canLoadBlock=false`）。`cannon/lance/LanceModuleBlock` 继承 `BigCannonTubeBlock`（钢），放下即 `BigCannonBlock.onPlace` 自连；新放的件跟随所点光矛件朝向。
- 链路：`mixin/cbc/MixinMountedBigCannonLance`（tick RETURN / onRedstoneUpdate HEAD / fireShot HEAD，**均不取消**）→ 反射 `LanceCbcBridge` → `LanceServer`（服务端主线程）。
- 状态机 `LanceCore`（纯 Java）：IDLE → CHARGING → FIRING(红/黄/白) → OVERLOAD(淡蓝) → DESTROYED；FIRING 松扳机/断电 → COOLING → IDLE。
- 电：用户 11-06 否决把炮座变成 FE 容器（别的模组会认不出炮座是功能方块），炮座不再挂任何能力。`LanceEnergyAttach` 在服务端为每个炮座记一个不存档的 500 000 FE 缓存（WeakHashMap），光矛工作时低于半满从六面邻块可放电的 IEnergyStorage 拉电。只往外推电、不许抽电的电缆不能直接接炮座，中间放一个电池。旧档炮座里的 `radaraddon:light_lance_energy` 键 Forge 读档忽略。
- 扳机：炮座 `FIRE_POWERED` 每 tick 读（读档后也对）；非炮座控制器靠 onRedstoneUpdate；`tryFiringShot` = 按住 10 tick。
- 光束：炮口 = 机匣中心沿炮轴 `R+G+1+0.55` 格；`poce.toGlobalVector(…,0)`，船上 `VsPhysics.pointToWorld`；先 `LanceRayMath.loadedLength`（`getChunkNow` 截到第一个未加载区块）再 `WorldShipRayClip.clip`（跳过本舰）。
- 伤害：落点格每 5 tick `damageCell`；白=十字四邻×0.4，淡蓝=3×3 八邻×0.6（船上按船坞局部轴）；实体按 16 格分段取，半宽 0.4 判线段相交，每 10 tick `generic()` 伤害，白/淡蓝点燃。全部 × 天气系数（`beam/BeamWeather`：`isRainingAt` 露天顶格 + `isThundering`）。
- 自爆：`WeaponDestruction.withEntityDamage(机匣世界点, 威力)` 后 `poce.discard()`；过载中被拆/打掉（实体销毁，非区块卸载）由 `LanceOverloadWatch` 在最后位置照炸。
- 网络：**新独立通道 `radaraddon:light_lance` v1**，包 0 `LanceBeamPacket`（S→C）：id/phase/stage/heat/flags/R/G/charge + 起终点 6×double，解码有限值检查。主通道不动。服务端按“玩家到光束线段水平距离 ≤ 512”选人（`PacketDistributor.PLAYER`），充能/开火每 2 tick、冷却每 10 tick、换阶段即发。
- 客户端：`cannon/lance/client/LanceClientBeams`（收包、2 tick 插值、`AFTER_TRANSLUCENT_BLOCKS` 画）；`client/beam/BeamColumnRenderer`（自有 `ImmediateMeshGuard`、加色、三层方柱：芯 0.22/壳 0.6（淡蓝峰 0.66）/晕 1.24 宽，远处晕宽 ≥ 距离×0.0022）。白烟每门同时 ≤40、全局 ≤96，粒子“最少”不出。
- 模型：`tools/ai/install_light_lance_assets.py` 从美术分支原样拷 PNG/OBJ（只改 `mtllib` 为资源路径），Forge OBJ `flip_v:true`，MTL `map_Kd #lance`，散热节三态换图集。
- 明确不做：美术 aim/charge/fire/cool 骨骼动画（CBC 渲染静态方块模型）；emissive 发光贴图；炮口内镜调焦；碰撞/多方块占地仍为每节 1 格。

### 3.1 数值表（第一版，改 `LanceTuning`）
| 项 | 值 | 说明 |
|---|---|---|
| 前摇 | 3.5 s（70 tick），共 35 000 FE（500 FE/t，与出束同速） | 松扳机即放弃；电不够不推进，断电 >1 s 放弃 |
| 阶段（1 节散热） | 红 0–4 s / 黄 4–8 s / 白 8–12 s / 12 s 起淡蓝 | 每多 1 节散热拉长系数 k = 1 + 0.5 (R−1)（≤16 节）：2 节 0–6/6–12/12–18 s，4 节到过载 30 s，8 节 54 s |
| 过载 | 5 s 后自爆，不能停、不看电 | 不随散热节拉长 |
| 实体伤害 HP/s | 红 30 / 黄 60 / 白 120 / 淡蓝 240（用户 11-06 嫌低，全部 ×5；原 6/12/24/48） | 白/淡蓝点燃 3/6 s |
| 方块剂量 /s（CBC 损伤点） | 红 350 / 黄 817 / 白 1867 / 淡蓝 4667（原 15/35/80/200 ×5×7/1.5：用户实测 ×5 包红光 7 s 才烧穿一层 locometal，要求 1.5 s） | 满 10×韧性碎块；白+十字四邻 40%，淡蓝+3×3 八邻 60% |
| 开火耗电 | **用户拍板 11-06：约 10 000 FE/s = 500 FE/t，各阶段同速** | 出束中断电 → 正常停火进冷却；过载照耗、断电不停照样 5 s 自爆。炮座缓存 500 000 FE（一次前摇 + 约 46 s 出束），单 tick 收 ≤50 000 |
| 冷却 | max(2 s, 已开火时长 × 系数)，系数 红 0.5 / 黄 0.75 / 白 1.0 | 冷却中扳机无效；热度线性褪 |
| 天气 | 晴 100% / 雨 75% / 雷暴 50% | 该列露天顶格不下雨（沙漠、雪）按晴 |
| 射程 | 384 格（再截到已加载区块、世界高度） | |
| 广播/可见 | 离光束线段 512 格内的玩家 | 渲染不看实体追踪、不看目标区块；远平面 = 视距×4 |
| 自爆威力 | 10 + 0.5×散热节，≤16 | 项目爆炸路径（CBC 榴弹 8 为参照） |

### 3.2 音效（用户拍板 11-06：直接用美术成品音）
`sounds.json` 事件 `light_lance_charge`(3.5 s) / `_fire_start`(4.29 s，只播一次，停火即截断) / `_fire_loop`(3.573 s 交叉淡化循环，起音后 86 tick 接上，挂炮口) / `_stop`(1.66 s) / `_impact`(3.23 s，循环挂命中点) / `_overload`(过载每秒一声)。
前五个由 `tools/ai/install_light_lance_sounds.py` 从美术分支 `laser_charge_ready/fire_start/fire_loop/stop_ready/impact_ready.wav` 转单声道 OGG（立体声下混，MC 才做距离衰减），不变速。**音源来自第三方游戏 Forts，仅限本服内部使用，用户已知情（模组不发布）**；原占位方案作废。过载警报美术无源，仍为合成（`gen_light_lance_placeholder_sounds.py` 只产 overload）。

## 4 验收（不许删改）
- `python tools/ai/test_light_lance.py`：真实 `LanceTuning/LanceCore/LanceLayout/LanceRayMath/BeamWeatherMath` 经 javac 跑：阶段与颜色、散热拉长同比例、冷却公式、过载不可停 5 s 自爆（松扳机+无电）、天气 100/75/50 与无雨按晴、FE 门（无电不充能 1 s 放弃/开火断电停/充能耗电）、模块拼接与长度/炮口位置、射线截到未加载区块、广播按线段距离；15 个变异必须被抓；源码/资源检查（mixin 不硬引不取消、只走 damageCell、不碰弹体、VsPhysics、isLiveMinecraftLevel、独立通道、新 ID、主通道未改、音效为美术成品转单声道、时长 3.5/3.573 s、美术原样）。
- 回归：CBC / 破坏 / 近防相关既有测试照跑，不新增失败。
- 游戏内（交整合卡）：
  1. 创造：炮座 + 机匣/1 散热/1 直管/炮口组装成功，CBC 底座和炮体正常显示，四件模型朝向一致、接缝连续；
  2. 无电按住开火：失败声、不充能；接创造电池（被动或主动）后：3.5 s 充能声与炮口辉光 → 红光束；
  3. 持续：4/8/12 s 变黄/白/淡蓝，散热片温→红热，白烟积累；淡蓝时松开红石仍不停，5 s 后爆炸、炮体消失；
  4. 白阶段松开：停火声 + 两股白烟，冷却期间再拉红石无反应，冷却到点可再开；
  5. 2/4 节散热：到淡蓝时间 18/30 s；
  6. 雨天/雷暴：同一方块碎得慢（约 0.75/0.5 倍）；
  7. 300 格外（目标区块未加载、实体不追踪）仍能看到光柱；命中声在命中点；
  8. VS 船上组装：光束从炮口沿炮管出、随船转动，不打本舰；
  9. 打石头/船体：方块经破坏队列碎、`/radar_destruction status` 无卡死；
  10. 专用服：客户端/服务端无 CNF、无 `Tesselator` 冲突。

## 5 自检
- [ ] 已推送，提交号：见第 6 段
- [ ] 编译通过：**待验**（容器无 Gradle/MC）
- [x] 相关测试全跑（第 6 段）
- [x] 回归测试在旧代码上失败：基线无 `cannon/lance` 源码，测试直接失败；15 变异全部被抓
- [x] 无吞异常（mixin 反射失败按项目惯例忽略并 5 s 重试）；静态表 `ServerStoppedEvent` / 客户端登出清理
- [x] 协议：新独立通道 `radaraddon:light_lance` v1；存档：仅新 ForgeCaps 键；注册：仅追加（见第 3 段）
- [ ] 与整合线冲突：合并时核
- [x] 未违反 TK-013/TK-009 不变量

## 6 结果
见提交说明与整合会话简报。编译待验、游戏内待验。

## 7 风险与未知
- 包内 CBC 5.8.3edited 与 5.8.2 差异未核：mixin `require=0`，方法签名变了则光矛不响应（不会崩）。
- 统一点：feat/beam-pd 合入后，`beam/BeamWeatherMath`+`BeamWeather`、`client/beam/BeamColumnRenderer` 与对方实现合成一份（谁先合用谁的，另一方改调用）。
- 热度/冷却为运行态（按炮体弱引用），重启或区块卸载后归零；过载中卸载区块不自爆（只在实体被销毁时补炸）。
- 炮座不挂 FE 能力（11-06 撤掉）；缓存不存档，重启后要重新从邻块拉电（一次前摇 35 000 FE，首 tick 即可拉满）。
- 散热节换热度会让 Create 重建该炮体网格（只在 3 档切换时，各 ≤2 次/循环）。
- 远处可见受客户端远平面（视距×4）限制；更远需另做天空层绘制。

## 9 修复：高速 VS 船上光束跟不上 + 远处打不到（用户 11-06，规则见 [TK-015](../../../工作经验/tech/TK-015-ship-anchored-effects.md)）
- 症状 1：光矛装在快速 VS 飞机上，光束跟不上飞机，高速时看不见。
  - 根因：服务端每 2 tick 发一次世界坐标的炮口；客户端发现两包之间跳了 8 格以上，就不插值、直接把起点跳过去。这个点比按 VS 渲染变换画出的船体晚约 2 tick 加网络延迟，飞机每 tick 飞 10 格时落后 20 格以上。
  - 修法（规则 1）：炮口点、“炮口 + 1 格炮轴”点改按通用船锚点 `vs2/ShipAnchorPoint`（shipId + 船坞坐标 + 世界兜底点）发，编码用 `ShipAnchorCodec`；客户端用 `ShipAnchor.renderTransform` 取该船本帧的渲染变换，经 `LanceShipBeam` 每帧算起点和方向。命中时远端保持服务端的世界命中点，空射时 = 起点 + 方向 × 射程。充能辉光、声源、排烟口、命中特效跟船走。船在本机不认识时用世界兜底点。
- 症状 2：光矛只在已加载区块里有伤害；射程 384 格，模拟距离常常只有 6–10 个区块。
  - 修法（规则 2）：
    - 船：整条射线上已加载的船都测（新增 `WorldShipRayClip.clipShips`，不看中间的世界区块）。
    - 地形：仍只读已加载区块，到第一个未加载区块就停住，不当通透（`LanceReach`）。
    - 远处地形：开火和充能期间沿射线申请 `AmmoChunkLeases` 异步票，每门 ≤24 列，停火 3 s 后释放，每次开火记一条租约数日志。
    - 任何情况下都不同步加载区块。
- 协议：`light_lance` 升到 **v3，双端必须用同一个 jar**（v2 是本分支中间版，没发布过）。
- 测试：`tools/ai/test_light_lance_ship.py`，31 项：
  - 船每 tick 平移 10 格并偏航 3°，画出的炮口误差 0；旧路径落后 ≥10 格，用来复现 bug；
  - 300 格外、隔着未加载区块的船能打到；未加载地形不当通透；租约上限 24；
  - 8 个变异，加上编解码顺序和源码契约检查。
- 编译待验，游戏内待验。

## 8 审查结论
（审查者填）

- 11-06 移动目标（用户：VS 移动时几乎打不动）：原因是光束每 5 tick 落到不同方块，单块剂量攒不到击穿、CBC 损伤又回复。`LanceBurn`：命中落在上一格旁边（同一船/地形网格、≤2 格、12 tick 内、且是横向滑动而非沿光束往里）时，带上上一格已攒的剂量，封顶 5 次命中；同一格不变（静止 1.5 s 校准不变）；往深一层从零开始（不会一路串穿船体）。离线检查与 3 个变异在 test_light_lance。运行待验。
- 11-06 第二轮（用户：移动目标比之前好得多但仍不行）：方块伤害改为每 tick 结一次（BLOCK_PERIOD 5→1，每秒剂量不变），快船上烧蚀点一格格跟着走，不再一跳 2–4 格断档；滑动范围 2→3 格；带剂量上限改为 1.5 s 的量（30 次命中），即滑动烧穿速度≈静止。运行待验。

## 10 实测记录（11-17，容器真游戏，按 TK-017）
脚本、替身与说明：[tools/ai/lance/realgame/](../../../tools/ai/lance/realgame/README.md)；本轮日志与截图拼图在其 `results/`。
环境：Forge 1.20.1-47.2.0 + Create 0.5.1.j + **CBC 5.8.2（Modrinth 公开版，整合包是 5.8.3edited）** + VS 2.3.0-beta.10，软件 GL；光矛真源码 + CBC 监听 Mixin，破坏队列/VsPhysics 为替身。1 散热节，晴天。

**运行已验（容器）**，server 17/17、client 2/2：
- CBC 炮座组装光矛（地面三门；船上一门在船坞里逐块建）；开火面红石保持=按住。
- 供电：电池空时蓄能反复“无电中止”、充能 tick 不前进；5 s 来电后 **8.50 s 出束（正好 3.5 s）**；一次 9.5 s 射击耗 **130000 FE = 35k 蓄能 + 500/t × 190**（电池 + 炮座缓存合计）。
- 各级光束：红 0 s → 黄 4.05 s → 白 8.05 s → 过载淡蓝 12.05 s（G2 241 tick）；客户端看到 156–203 种连续边色（渐变生效）。
- 白光松手 → 冷却 9.5 s（190 tick × 1.0）；冷却中再给红石无效；之后回到就绪。
- 过载：撤红石仍继续出束；**5 s（99 tick）后自爆**、炮体实体消失。
- 打击：石墙 6/198 块被烧掉（替身伤害直调 CBC `damageBlock`）；G3 开蓄能时已加载地形只到 173 m，射线止于此（UNKNOWN_STOP），蓄能 3.5 s 内租 14 列（≤24）、出束时达满射程 384；9 s 把靶船移到 z=-170 后 **SHIP@166 命中**，靶船 45→42 块。
- 光束跟船：船 60 m/s 绕圈并偏航，414 帧里绘制起点与“本帧渲染炮口”偏差 **max 0.000**；旧“服务器世界点插值”同帧偏差 max 12.7 / 平均 1.9 格（v3 修复的量化证据）。
- 日志无本模组异常，GL 错误 0。

**发现（未改代码，待实机）**：把**已建好**的 CBC 炮连炮座用 VS `createNewShipWithBlocks` 复制成船后，炮无法组装（“Cannon must have exactly one opening and exactly one closed end”）。证据：复制后各件 `Connections` 只剩 `south`、机匣为空。根因在 CBC：`BigCannonBlock.onRemoveCannon` 不看 `isMoving`，移除时把邻件的连接面清掉；VS 逐块“删原块→放新块→读原 BE 标签”，于是每件都丢一侧连接。这对所有 CBC 巨炮件都成立，不是光矛独有，光矛的 `onPlace` 也会被随后读入的标签覆盖。先在船上放好炮座再逐块建炮可以正常组装。整合包里（5.8.3edited 加用户实际用的造船方式）是否也这样，需要用户实机确认；确认之后再决定要不要在光矛侧补连接（不改 CBC）。

**待用户实机**：真 VS 物理飞行（这里是 static + 每 tick 传送）；5.8.3edited 与整合包其他模组共存；真破坏队列/船体伤害数值；声音、光影/Oculus、帧率；雨天/雷暴系数（这里只跑了晴天）；上面的“整船复制后组装”问题。
