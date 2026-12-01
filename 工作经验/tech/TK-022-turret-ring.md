# TK-022 炮塔座圈：让 Create 构件炮塔"像 VS 结构"（按格受击、可交互），不用 CBC 炮座、不做 VS 子船

## 2026-12-01：乘员自动组装（覆盖下文旧手动操作说明）
- 带车组座位的载具，任何职位的存活玩家/乘员 NPC 入座均自动组装该车座圈上的原胶合结构；同车车体驾驶位也算，地面炮塔只认自身胶合结构中的座位。使用真实座位实体注册表，不按附近玩家距离猜归属。
- 全空 20 tick 后请求原安全归正/拆回流程；读档空座判定先等 40 tick，重新有人即取消收起。手动请求/红石请求不覆盖占座状态；不带车组座位的原设施保留手动方式。
- 自动模式保存 `TurretCrewAutomatic`，座位被毁仍会按空座收起；失败重试最少隔 40 tick。按已有 BE 扫描和原 Create 只读结构搜索，沿用既有捕获炮膛物品/活动块流程，不直接丢弃炮塔实体。
- [实现/检查记录](../../docs/ai/tasks/2026-12-01-crew-ammo-auto-turret.md)。未占实机台架、未部署；多人换座、转动中离座和断电场景仍待实机验收。

- 状态：P1 已实现（座圈、转方位、Create 自带交互、CBC 炮弹按格受击、收起守恒）+ P1b 留位功能方块（机枪武器站接线未编译）+ P2 炮耳轴（真 CBC 炮装炮 / 俯仰 / 随炮塔转 / 开火）；容器真客户端 118 项过（含审查返修、殉爆 / 崩飞 / 接回场景）；整模组未 gradle 编译，用户整合包运行待验｜首次：2026-11-18｜最近复发：—
- 关键词：炮塔 座圈 装载器 turret_ring 强力胶 激活 收起 按方块摧毁 逐格 穿甲 onClip calculateBlockPenetration 拉杆 活板门 构件交互 CranePartEntity TurretHits TurretPen 机炮累积伤害 回落 租约 GroundTurretPort CrewGunBackend
- 牵涉模块：`turret/*`、`mixin/cbc/MixinAbstractCannonProjectileTurretBlocks`、复用 `crane/rig`（CranePartEntity / CranePartContraption / CraneSearchContraption / CraneRigServo / CraneRigFollow）
- 相关：[PL-023](../../docs/ai/plans/PL-023-turret-loader-20261118.md)、[P1 卡](../../docs/ai/tasks/2026-11-18-turret-p1-ring.md)、[TK-005](TK-005-nested-contraption.md)、[TK-010](TK-010-taov-tank-turret.md)、[TK-013 CBC](TK-013-cbc-cannons.md)、[TK-013 吊机](TK-013-crane-flat-rig.md)、[TK-016](TK-016-vs-contraption-transition.md)、[TK-018](TK-018-crew-control.md)；容器台 `tools/ai/turret/realgame/`

## 用途
用户 11-18："自己新造一个炮塔装载器……装载器上方的强力胶结构会被判定成炮塔……让这个机械动力结构的效果接近 vs 结构……能被 cbc 的炮弹按方块摧毁"；"差不多要和 vs 结构一样的互动性，但是又不能是 vs 结构"。

## 已证事实（jar 核 = Modrinth 官方 jar 反编译 / javap：Create 0.5.1.j、CBC 5.8.2、VS 2.3.0-beta.10；用户包 CBC 5.8.3edited 未核）
1. CBC 炮弹每刻 `clipAndDamage`：`Level.clip`（VS 换成含船的射线）→ 取命中格的世界 / 船坞方块状态 → `calculateBlockPenetration`；每段先调 `onClip(ctx, start, end)`，返回 true 就销毁炮弹。构件方块不在世界里，射线穿过（jar 核）。
2. `calculateBlockPenetration` 自己在命中格 `level.setBlock(AIR)`，不能拿虚拟坐标去调（jar 核）→ 构件方块要自己算。
3. 大炮弹：动量 = 质量 × 垂直入射速度 × 速度加成；韧性 − 动量 < 0.01 且可破坏 → 方块碎、弹继续（质量减去 (max(0, 硬度 − 穿深) + 1) × 韧性 / 入射速度）；否则停下、质量清零；表面命中且入射角小才可能跳弹。机炮弹：不穿，只给方块累积伤害 ceil(动量)，累计 ≥ 10 × 韧性才碎，**每 20 刻回落 3**（`PartialBlockDamageManager.tick`）（jar 核）。
4. Create 构件自带交互：拉杆、门 / 活板门 / 栅栏门（按方块标签）、座椅、挂载存储，走 `handlePlayerInteraction` → `setBlock` → `ContraptionBlockChangedPacket`；客户端 `handleBlockChange` 只认已有的格（jar 核）。任何继承 `AbstractContraptionEntity` 的实体都有，吊机部件实体直接可用（容器已验：真使用键点拉杆、木活板门）。
5. VS 建船不带走实体：先在世界里放胶再 `createNewShipWithBlocks`，胶留在原地 → 炮塔只装起 1 块（容器第 1 轮）。玩家在船上直接涂胶没有这个问题。
6. 服务端 `Level.getBlockEntity` 在别的线程一律回 null（测试驱动踩过）。

## 架构
```
turret_ring（方块 + 方块实体，唯一 tick 源，存档只追加 Turret* 键）
 └─ CranePartEntity（复用吊机部件实体；锚点 = 座圈上一格；姿态 = 绕 +Y 转 −yaw）
```
- 激活：Create 自己的搜索只用来认方块集（座圈是锚定块）→ 部件捕获 → 记胶框（座圈存）→ 才移除方块 → 丢胶实体 → 生成部件。失败时世界不动。
- 方位：`CraneRigServo` 一行（无限位、走近路），服务端权威；客户端 `CraneRigFollow` 跟包走；同步走座圈自己的更新包（转动中每 10 刻、停下一次）。
- 收起：先转回 0，到位后去掉被打掉的格（空气项）再 `disassemble`，胶框放回。座圈被拆 = 立即按搭建朝向落回。
- 受击：`onClip` 钩子反射进 `TurretHits.tryClip`：线段 世界 → 船坞 → 部件局部（当前姿态，与碰撞同源）→ `TurretRay` 逐格 → 方块碰撞形状求交 → 按距离排序逐块用 `TurretPen`（照抄 CBC 算式）+ CBC 自己的装甲表判定。碎了 = 部件里该格改成空气（Create 的方块变更包同步）并重建碰撞。
- 单写者：`TurretLease`（手 > 车组炮手 > AI，40 刻不写即释放）；`halt` 显式停转。

## 留位功能方块（P1b）
我们自己的功能方块（武器站）按"方块位置"被界面、遥控、AI、网络包寻址，搬进构件就全断。做法：标签 `radaraddon:turret_live` 的方块激活时留在原位当真方块，`TurretFrames`（两端各一张弱引用表，座圈每刻登记）给出炮塔转角，方块自己的代码在出世界坐标前过它；构件里放同状态占位格管碰撞 / 点击 / 受击。接一种方块要做四件事：进标签；位置 / 方向出口过 `TurretFrames.point / direction / directionToBuilt`；渲染器用 `renderTurn`；形状在 `TurretFrames.live` 时返回空并给方块属性加 `dynamicShape()`。 标签 `turret_live` / `turret_live_use` 里本模组自己的方块可以必填；**第三方模组的方块一律写 `{"id": …, "required": false}`**，否则玩家没装那个模组时整个标签加载失败。

## 炮耳轴（P2）
`turret_trunnion` = 我们自己的矮炮座：方块实体实现 CBC `ControlPitchContraption.Block`，炮实体（CBC 的 `PitchOrientedContraptionEntity`）按 `controllerPos` 找它，不用混入。装炮照抄 `CannonMountBlockEntity.assemble`（取上方那格的 `CannonContraptionProviderBlock`），所以附属模组的炮自动兼容。每刻两端写炮实体的 `yaw / pitch / 位置`（CBC 炮座也是这样写）：yaw = 搭建朝向 + 炮塔转角，pitch = 仰角 × CBC 的符号（朝向为 +X 或 −Y/−Z 时为 +），位置 = `TurretFrames.point(耳轴上方那格底面中心)`。事实：CBC 铸铁炮尾 `facing` 朝炮口反方向才组装；CBC 对未知控制器的俯仰限位取不到数据包值（返回默认），限位由耳轴自己管；带方块模型的留位方块要有 `carried` 状态，否则原位还画一个不转的。
耳轴返修（11-18）：拆炮前先 `saveWithoutId`（CBC 只在存实体时把活方块实体写回方块表，漏了就按装炮时的数据放回 = 刷弹）；CBC 机关炮只要炮闩射速 > 0 就每刻自己开火，耳轴必须把射速压在 0，开火 / 停火都走 `onRedstoneUpdate`（机关炮 `fire()` = 按住 10 刻）；炮塔上的炮归座圈管，耳轴 `isAssembled()` 在炮塔里为 false；握把式机关炮拒装。待办：大半径炮塔在加载边缘被 CBC 自拆（审查 L13）。
耳轴 v3 美术（P2b，11-18）：方块模型只画固定炮架（`paint` 状态分沙色 / 绿色，染料换色，激活炮塔上不让换）；摇架是额外登记的模型，由 `client/TurretTrunnionRenderer` 按仰角绕炮轴画，叠 `TurretFrames.renderTurn`，用实体的 cutout 层才有分面明暗；只装炮口朝耳轴朝向的炮（反向 / 竖直拒装）。占位格没有方块实体，不会多画一份摇架。坑：伸出本格的非整块模型放进构件，按平滑光照烘焙会发黑（船上炮塔里的固定炮架）；世界光照读数正常，模型加 `ambientocclusion: false` 解决（TURRET-L1），与 `CranePartLighter` 无关。

耳轴支撑臂（TURRET-SR，11-18）：状态 `support`（7 值，默认 none）；炮层左右一格、前后可差一格内有 `turret_scope_rest` 标签方块就伸臂托住。炮镜在斜上方收不到邻格更新，由方块实体每 10 刻查；被炮塔载着时也查，变了就连部件里的占位格一起改（`refreshStandIn`），不用收起再激活。模型由美术生成器出，方块状态是 multipart。 炮镜正下方是座位（标签 `turret_crew_space`）时 `support_side=true`，改用侧面夹持（全部在炮镜格上半部）——底托会穿过坐着的炮手（用户 11-19）。 坑：multipart 方块状态的平滑光照取自**第一段**的模型，第一段必须是 `ambientocclusion: false` 的炮架，否则伸出本格的部件全黑（L1 回归，11-19 自己搭出来才看到）。

弹药架（11-18）：`ammo_magazine` 是留位方块（+`carried` 状态）。留位方块对 side=null 暴露的 `ITEM_HANDLER` 就是炮塔的弹药：`TurretGunPort.stores / liveStores / takeAmmo` 读写它，殉爆计入并清掉，占位格被打穿按 `storeCooksOff` 引爆。不认方块种类，新的供弹方块照此接。

## 炮手接口（CREW-P3T A 段，11-18）
`TurretGunPort` 是车组后端唯一入口。一座炮塔一个租约（座圈方位 + 耳轴俯仰 / 扳机共用，`TurretLeaseRules`）；外部写者都带 who，炮塔自己的写入（收起放平炮）走 `lay`、不进租约；收起中只拒 `command / fire`，`halt / ceaseFire` 照常；对准后没有新命令也要每刻 `hold`，否则 40 刻丢租约。`groundPort` 只包大炮，读回的是 CBC 炮实体的炮膛方向；装填靠 `GroundGunLoader`，只认闭合的速射炮闩（容器已证在耳轴上成立）。`shots()` 不存档。

## 补重（TURRET-P5，11-18）
激活后炮塔方块 / 炮件离开船坞，VS 不再算它们的质量。`VsTurretLoadInducer`（一条船多键）在物理线程把这份重量按当步姿态压回去；入口只有 `VsPhysics.turretLoad`。算术在纯类 `TurretBallast`，读数 / 说 / 撤在 `TurretBallastLoad`。
- 量法：动作前后各读一次 `inertiaMassOrNaN` + `centerOfMassInShip`（VS 惯性数据同步更新，实测），差分得质量和相对枢轴的重心；不逐块称。重力 10（实测）。
- 谁说哪份：座圈说部件那份（键 = 座圈格，装炮**之前**量）；耳轴说炮那份（键 = 耳轴格，只补在激活炮塔里装上的炮，`disassembleGun` 当场撤）；卡死残骸续说部件那份（`TurretWrecks.JAMMED` 表，键仍是座圈格）。
- 不补：船上有车轮 / 履带 / 腿 / 起落架控制器（悬挂按 VS 质量自调，补了会下沉偏倾）；地面座圈；旧档里已激活的炮塔（收起再激活才开始）。
- 撤：座圈只在 `clearTable`；卡死交接时座圈先清零再由 `jam` 当场说；崩飞 / 扳手拆 / 入库落回当场撤；实体丢失 200 刻撤；2 秒过期只兜底。
- 只补重力，不补惯性质量：TAOV 池船判死不受益（TK-010）。

## 不变量
- 炮的姿态只有耳轴伺服 + 炮塔伺服两个来源，都在服务端；拆炮前必须先摆回搭建姿态（CBC 按实体当前姿态写回方块）。
- 炮件不进炮塔构件（搜索跳过 `CannonContraptionProviderBlock`）；开火只调 CBC 的 `fireShot`。
- 留位方块只收自己代码已过 `TurretFrames` 的方块；占位格与真方块同生死（占位被打掉 → 毁真方块；真方块没了 → 撤占位）；收起前剔除占位格（否则会在原位再写一个没有方块实体的同名方块）。
- 姿态只有座圈伺服一个来源；渲染、碰撞、受击、收起都用部件实体的同一姿态。客户端不自己按 20 Hz 跑。
- 炮塔方块的受击数值只从 CBC 取（装甲表、弹的弹道属性、CBC 配置），算式与 CBC 一致；改 `TurretPen` 先跑 `tools/ai/turret/test_turret_pure.sh --mutate`，再跑容器对照（同弹同速打车体与炮塔，结果必须一致）。
- 不调 CBC 的 `calculateBlockPenetration`、不 pin / discard CBC 炮弹；只改弹的质量与"上次穿透"状态（CBC 自己也这样改）。
- 织进 CBC 的混入不引本模组类型（`ctx` 以 Object 传）；失败只记一次日志，不吞。
- 状态存座圈方块实体 NBT，不挂船号；`TurretHits` 的活动表弱引用，停服清。
- 被打掉的格在部件里是空气项：收起前必须剔除，否则写回时会抹掉那一格现在的东西。
- 机炮累积伤害要照 CBC 回落，否则炮塔比车体不经打（容器第 2 轮：炮塔 4 发、车体 5 发）。

## 无效试法 / 坑
- 把构件方块的虚拟坐标喂给 CBC 自己的穿甲函数：它写世界方块（事实 2）。
- 测试里先放胶后建船（事实 5）；在客户端线程读服务端方块实体（事实 6）。
- 留位方块只覆写 `getCollisionShape` 不加 `dynamicShape()`：方块状态缓存了形状，覆写不被调用（容器第 5 轮）。
- 方案 B（炮塔做 VS 子船 + 约束）、C（沿用 TAOV 结构炮塔）：见 PL-023 §4，未做。

## 审查返修后新增的不变量（11-18）
- 按格结算只对"`calculateBlockPenetration` 声明在 CBC 大炮 / 机炮基类"的弹（`TurretHits.kindOf`）；其余弹不碰。结算后必须调弹自己的 `onImpact`（引信在那里起爆），顺序同 CBC：先定方块与质量，再 `onImpact`。
- 激活的炮塔不能被当实体快照存取：存船 / 蓝图前由座圈 `disassemble()`、放出后 `assemble()`（`BlueprintControlCraft.looksLikeHullContraption` 按类名认；`BlueprintContraptionPrep` 第 1 步之前先收）。座圈只认 `owner` 指向自己的部件。
- 被打掉的格要先清它在 Create 里挂的东西（挂载存储掉出、交互行为、座椅乘客），再置空。
- 崩服后"方块与部件两份都在"时不放回（会刷）：`bindPart` 按世界格对账。

## 殉爆 / 崩飞 / 接回（P4a、P4b，用户 11-18 定）
座圈"被火力打掉"只认正面记号：方块的 `onProjectileHit` / `onBlockExploded` 记一刻，紧接着移除才算（VS 建船、Create 搬运、玩家拆都会走 `remove()`，不能凭"被移除"判）。残骸 = 去掉主人的同一个部件实体（吊机孤儿路径只对"有主人但主人不在"的部件触发，主人为空就没人动它），标记存在实体持久数据里；飞行由 `TurretWrecks` 的服务端 tick 推进（部件实体没有自己的运动，跟踪间隔 20 刻，飞行中每刻广播传送包）。接回只认同船同格的座圈。爆炸只调破坏服务，不另写。弹药箱被打掉（用户 11-18 方案"乙"）：大炮弹必定殉爆；机炮按 `TurretCookoff.storeChance`（20% + 该箱每份 5%，封顶 80%），没爆则弹药掉出。预审返修：座圈"被火力打掉"= 同一刻内先被记命中再被移除，记命中的只有 CBC 炮弹（方块回调；机炮由 `TurretHits.markRing`）、爆炸、破坏服务（`DestructionBreaker` 的口子）；雪球、挖、搬都不算。残骸不丢：船入库前卡死残骸落回方块（`TurretWrecks.settleForCapture`），其余一律可用扳手长按拆成物品。待办：卡死接管后留位方块 / 炮要收起再激活；飞行碰到未加载区块或满 400 刻停在半空、落地只检测锚点一格；崩服刷弹药。坑：部件主人只随实体首次下发同步，客户端判断"是不是残骸"不能看自己那份主人字段，用部件实体的同步标志 `wreck()`（不存档，进世界时按持久标记补置）。

座圈点击（Q5，用户 11-18 定）：激活、收起都是扳手或空手右键。"收起只认扳手"做过一版，用户否决后撤回，不要再提。

## 待办（审查低项，不挡合线）
射线先裁到部件包围盒再走；每刻缓存世界系包围球做预筛；被挡下的弹多飞一刻才消失；过穿爆炸 / 崩落爆炸、`onProjectileHit`、命中音、弹药库扣 HP 未镜像；座圈被毁 = 立即落回（待用户定"卡死"）；实体晚于区块加载时点收起的提示文案；合成表；转动挡块探测（有炮管后必须）。仿形类装甲在炮塔上按默认值。

## P1 没做（PL-023 P2–P6）
`GroundTurretPort` / `CrewGunBackend` 实现；跳弹改向（现在跳弹 = 弹被挡下）；过穿爆炸、榴弹 / 我们自己的武器打炮塔；悬空碎块；座圈被毁的后果；非 Create 自带的交互（按钮、铁活板门、其他模组舱门）；炮塔等效配重（激活后炮塔不计入船质量，TK-010）；带方块实体的格被打掉后的存储 / 实体清理；红石激活。

## 回归保护
- `tools/ai/turret/test_turret_pure.sh --mutate`：44 项 + 16 变异（含审查的 R1–R8）。
- `tools/ai/turret/realgame/`：容器真客户端 S / G / X 三场景，末行 `TURRET_TEST done: N pass, 0 fail`。
- 日志：`[turret] activated at …`、`[turret] stowed at …`、`[turret] hit … failed`（每类一次）。

## 复发记录
—
