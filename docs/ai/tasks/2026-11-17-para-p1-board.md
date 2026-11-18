# PA-1 伞兵兵种 + 运兵座 + 自己上飞机：机身外真走、机身内载体走（过门 / 上梯 / 到座位），指令刷人与登机

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：已实现待代码审查——容器验收 5–9、11–14 已验（§6.3）；T-5 外观 / 死亡不掉落、登机梯、别的模组的门等运行待验
- 来源：策划卡 [PL-021](../plans/PL-021-paratrooper-npc-20261117.md)（7.0–7.4 已拍板：D-A2 另做兵种、D-A5 全用指令、D-A6 外观自己画、D-A7 无玩家上限、D-A11 走不进不上机只提示、D-A12 机舱内载体 + 走路动画）；小样 [PA-0](2026-11-17-para-p0-spike.md)、技术卡 [TK-019](../../../工作经验/tech/TK-019-npc-walk-on-vs-hull.md)
- 执行：CREW 会话（Claude Opus 5.5 / 高）；允许替代：无
- 准入：推送 GitHub ✅；TK-017 容器真 Forge 47.2.0 + VS 2.3.0-beta.10 + Create 0.5.1.j ✅（测试模组）；整模组编译 ❌ → Grok
- 审查：审卡 Fable（已过，§8）；审代码按现行规则改为 Opus 5.5 审查子会话（整合会话 11-17 通知；B 档：新实体 / 新方块 / 船坞坐标 / 每刻逻辑；实际模型写进 §8）
- 基线：`integrate-20261014@937f30bc2`（含 P1 `a36f28682`、PC-7 `a9f981ad9`，整合会话 11-17 确认）｜分支名：`feat/para-p1-board`
- 部署：本卡不部署；合线后由 Grok 构建部署
- 相关技术卡：TK-019（主，不变量 1–7）、TK-018（乘员不变量 0–17）、TK-004（船坞 / 世界坐标）、TK-017（容器）
- 不许碰：`parachute/*`（PC-7 归 CR-1，只调用其公开接口）；`crew/*` 已合入的类不改语义（唯一允许：`CrewContent:66` 追加 `TROOP_SEAT` 实参，见 3.1；不动 `CrewContent` 的方块回调，K13）；VS 物理线程类；已有 Registry ID / NBT / SavedData；主通道 `RadarAddonNetwork`；`vehicle/ladder/*`（登机梯只读其几何纯类）

## 1 目标与玩家可见结果
1. `/radar_para spawn <人数>`（管理员）在玩家身旁刷出伞兵：自己的外观（村民脸 + 二战空降兵风格钢盔、跳伞服、绑腿靴，胸甲栏穿 PC-6 的 T-5 伞包），站着待命、跟着下指令的玩家走。
2. 飞机（VS 船）上放“运兵座”（新方块，长椅式，一格一人）。`/radar_para board`：附近待命的伞兵各自分到座位 → 在世界里走到飞机入口外（登机梯脚 / 门外地面） → 进入机身后由隐形载体带着沿机舱路线走（播放走路动作；过门时我们开门；上梯时播放爬梯动作）→ 坐到自己的座位上。走不进去的不上机，提示玩家哪一段不通（D-A11）。
3. `/radar_para unboard`：坐着的伞兵起身，载体带到最近的入口，下机后在机旁待命。`/radar_para status` / `clear`（清掉自己刷的全部伞兵）。
4. 坐在运兵座上的伞兵：座位方块被打掉 → 死；装船 / 拆船 / 删船 → 不死（沿用 P1 座位机制）。

## 2 已证事实（文件:行号；合线后按基线核对行号）
- P1 座位：`crew/CrewSeatBlock(int role)`（:45），角色常量 `CrewSeatAssign.ROLE_DRIVER/GUNNER/COMMANDER/OTHER = 0/1/2/3`（:20）；乘员实体注册见 `crew/CrewContent`（:51、:75–76）；`CrewSeats.sit(level, pos, LivingEntity)` 对任何生物有效；座位判死 / 搬迁 / 删船机制对任何骑手成立（P1 卡 3.3、3.3b）。
- PC-7（`feat/pc7-npc-parachute@a9f981ad9`）：`parachute/NpcParachutes.hook/unhook/hooked/armed/pull/greenLight`（:62–134）、`ParachuteLandEvent`、`client/T5PackHumanoidLayer`；`hook` 要求胸甲栏穿 T-5、不在骑乘、与钢索同一 level、活着。（本卡只用“胸甲栏穿 T-5”和背包层；挂钩在 PA-2。）
- TK-019（PA-0 实测）：
  - 原版寻路在停放的机身上不可用（`aiOnShips` 开：路径不可达、不落在机身；关：直穿机身卡死）；机翼下穿行可以。
  - 船坞坐标里的隐形载体（盔甲架小样）带乘客：VS 把乘客摆在变换后的世界位置，客户端平均落后约 0.4、最大 ≤ 0.65 格，从不画到机舱外（各速度）；载体要用 `setPos` 移动（`teleportTo` 会把乘客拉进船坞坐标）。
  - 船上原版门：按**船坞坐标** `DoorBlock.setOpen` 能开；原版开门目标对船上的门无效。船上梯子：VS `feature.ladders` 对生物有效（小样里真走能爬）。
  - 换算用哪个变换看代码在一刻里的位置（TK-019 不变量 2）：载体本身在船坞坐标移动，不涉及换算；世界里真走段只用世界坐标。
  - 出口识别原型 `tools/ai/para/ShipExitFinder.java`（14 条测试）：机舱内可站格、门楣、门外无地板无顶 = 出口。
- 审卡核出的基线事实（`937f30bc2`，审卡 8.1）：坐 `CrewSeatEntity` 的非玩家已免疫环境伤害（`CrewEvents.onAttack` :29–34），骑别的实体不免疫；`CrewBoarding.vehicleSeats` :37 收船上全部座位 BE，`role()` :70 把非三职座当 `ROLE_OTHER`；座位预约存在座位 BE（`CrewSeatBlockEntity.reserve` :43，`RESERVATION_TICKS = 600`）；`CrewSeatBlock` 碰撞箱 `box(2,0,2,14,8,14)` :41（半格高）；P1 座椅实体存档，且重写 `getDismountLocationForPassenger` :151 让下座一律落世界点；`CrewRules.APPROACH_MARGIN = 2.0`（:40）、`FOLLOW_TELEPORT = 32`（:45）、`CrewApproach.candidates(min, max)` :35。
- PA-0 地面证据的边界：`para-ground-on.txt` 原版寻路在机身旁全部 `reach=false`；`para-ground-steer.txt` 里进门的人是直接摆在门外站点再用自己的转向——**“原版寻路走到贴机身的站点”没有证据**；P1 只证过包围盒外 2 m 的接近点。容器演示（11-17 录屏）另证：原版寻路的直线会穿过停放的船体，生物顶在船体上不动。
- 登机梯：`vehicle/ladder/BoardingLadderEntity`（世界里的实体）、几何纯类 `BoardingLadderGeometry`（`MIN_H = 1, MAX_H = 3`（:16）；每级升高 `RISE0 + (h-1)/8` ≤ 0.3125（:20、:39））；部件经 `MixinLevelLadderParts` 进 `getEntities`。容器测试模组不带登机梯（PA-0 S5 未测）。

## 3 设计（定死）
### 3.1 新增（全部顶层类，包 `com.yourname.radaraddon.para`；客户端在 `para.client`）
- 包位置更正（11-17，用户要求乘员上下车也要绕车体 / 开门关门寻路）：纯类 `ShipCells` / `ShipRoute` / `ShipRouteStep` / `ShipEntries` / `ShipEntry` 与绕行 `HullDetour`（原名 `ParaDetour`）放共享包 `com.yourname.radaraddon.hullwalk`，伞兵与乘员共用；语义不变。
- `ParaRules`（纯）：常量与小判定（单次刷人上限 16、全服存活上限 64、登机时限、载体速度 0.15 格/刻、爬梯 0.1 格/刻、入口外站点距离）。
- `ShipCells`（纯）：机身格快照（`#` 整格实心、`D` 木门、`T` 木活板门、`L` 梯、`S` 座位（半格碰撞，只能作终点，从相邻可站格进入）、`H` 非整格碰撞（半砖 / 楼梯 / 其它，**不可走也不可站**）、`.` 不碰撞、缺省 = 空气），由 MC 侧从**已加载**的船坞方块填入；铁门 / 铁活板门 / 别的模组的门记 `#`（K5）。
- `ShipRoute`（纯）：在 `ShipCells` 上 A*：可站格（自己与上一格不碰撞、下一格是 `#` 或本格是梯）；水平 4 邻（无对角）、上下一格台阶；梯格可竖直走；`D` / `T` 可走（经过前开）；终点可以是 `S`。起点 / 终点可以是机身外的站点格（船本地，K8）。输出格序列 + 每段动作（走 / 台阶 / 爬梯 / 过门）。搜索有节点上限（`ParaRules.ROUTE_NODES`），超限 = 无解。
- `ShipEntries`（纯，由 `ShipExitFinder` 原型转正并改名为“入口”）：入口 = 机舱内可站格，其水平邻格在机身外，且（地面）邻格下方 1 格内有地面或登机梯平台；返回入口格与外侧站点（船本地）。PA-2 用同一类的“出口”判法。
- `ParatrooperEntity extends PathfinderMob`（`radaraddon:paratrooper`，新 ID）：保存 `ParaOwner`（下指令的玩家 UUID）、`ParaState`（IDLE / FOLLOW / BOARDING / SEATED，可选键）；出生时胸甲栏放 T-5（`parachute` 物品，**不掉落**，R16）；目标：跟随主人、登机 / 下机目标；坐运兵座时的环境伤害免疫已由 P1 覆盖（`CrewEvents.onAttack`）；骑载体时由 `ParaEvents` 的 `LivingAttackEvent` 用同一张表 `CrewRules.immuneWhileSeated`（K11）。
- `ParaCarrierEntity`（`radaraddon:para_carrier`，新 ID）：不可见、无碰撞、**存档**（K1：原版只写根载具，乘客嵌在根里；载体不存 = 伞兵消失），存可选键 `ParaLastWorld`（最后已知世界点）；读入后找不到它的登机单 → 第一刻按 3.2-6 回落再丢弃（船不在 → 落 `ParaLastWorld`）。在船坞坐标移动，也可以在机身格之外的船坞坐标（外站点）；每刻由 `ParaCarrierTicker`（服务端刻 END）沿路线 `setPos`，每进下一格前重读该格与门（K6）；乘客 = 一名伞兵；重写 `getDismountLocationForPassenger` 返回世界点（外站点或 `ParaLastWorld`，过 `CrewRules.inWorld`），照 `CrewSeatEntity:151`（K4）；把“当前动作”（走 / 爬梯 / 站）写进实体同步数据给客户端。
- `ParaBoarding`（MC 胶水）：选飞机、分座（只认 `getBlock() == TROOP_SEAT`，不按角色认；分到后调现有 `CrewSeatBlockEntity.reserve` 预约，登机期间续期，所有结束路径释放，K3）、两段登机（世界真走 → 载体）、开门、下机、失败提示。登机单、载体表、路线快照按船号存，删船 / 回池 / 拆回方块 / 停服 / 换档同时清（K4、K6）。
- `ParaEvents`：骑载体免疫（K11）；照 P1（`CrewContent:38–39`）在 `FMLCommonSetupEvent` 注册 `VsPhysics.onShipDeleting` / `onShipPooled`，回池回调排队到刻 END 处理，不改 `GroundShipReset`（K4、N3）；停服清表。
- `ParaCommands`：`/radar_para spawn <n>`、`board`、`unboard`、`status`、`clear`（权限 2）。
- `ParaContent`：注册 `paratrooper`、`para_carrier`、方块 `troop_seat`（= `new CrewSeatBlock(ROLE_OTHER)` 的新实例 + 新长椅模型），在**自己的**方块注册回调里注册（Forge 先发完所有方块注册再发方块实体注册，K13）；方块实体沿用 `crew_seat` 类型：P1 的 `SEAT_BE = BlockEntityType.Builder.of(CrewSeatBlockEntity::new, SEAT_DRIVER, SEAT_GUNNER, SEAT_COMMANDER)`（`CrewContent:66`）有效方块表写死，不在表里的方块放不下方块实体 → 这一行**追加** `ParaContent.TROOP_SEAT` 实参（ID 不变；这是对 `crew/*` 唯一允许的改动）。
- `para.client.ParatrooperModel`（人形骨架 + 钢盔 / 网罩 / 口袋 / 绑腿，128x64 自画贴图，脚本 `tools/ai/para/gen_paratrooper_texture.py`）、`ParatrooperRenderer`（村民头层沿用 `CrewVillagerHeadLayer` 的做法、`T5PackHumanoidLayer`、骑 `ParaCarrierEntity` 时按载体动作播放走路 / 爬梯，不用骑乘坐姿）、`ParaCarrierRenderer`（不画）。
### 3.2 数据流（服务端主线程）
0. 坐标：玩家与伞兵位置一律经 `CrewSeats.worldPos` 换世界点并过 `inWorld`（主人坐在船上座椅时坐标在船坞，K10）；BOARDING / SEATED / 骑载体期间屏蔽跟随与远距瞬移（`FOLLOW_TELEPORT`，R17）；主人下线 / 换维度 → 释放该主人全部登机单（伞兵按 3.2-6 回落）。
1. `board`：在玩家世界点周围 64 格找有空运兵座的船（`VsPhysics.shipAt` + 船坞框内 `getBlock() == TROOP_SEAT` 的座位 BE，只读已加载）；一次 `board` 每条船拍**一份**快照，全班共用；路线搜索分刻做（每刻 ≤ `ParaRules.ROUTES_PER_TICK` 条，K6）。分座 = 本机未被预约的空运兵座，**最里面的座位先发车**（按路线长度降序，K7）；分到即 `reserve`，登机期间每 200 t 续期。
2. 世界段（K2，三步，全在刻 END、用当前变换）：
   a. 原版寻路（`createPath(格, 0)`）只走到船包围盒外 ≥ `APPROACH_MARGIN` 的绕行点：加宽包围盒的**四个角**，由 para 自己的纯函数 `ParaDetour` 给出“当前所在边 → 沿最近方向经过的角序列 → 对准入口的边”（不用 `CrewApproach.candidates`：它返回四条边的中点，相邻中点连线斜切船体，N2）；有纯测试与一条变异；
   b. 到对准入口的绕行点后，用自己的直线转向（PA-0 steer 做法，方向刻 END 算）走到外站点；
   c. 同一入口的等待点沿外法线错开（第 k 人在外站点外 1.5·k 格），前一人上载体后下一人再进站点（K7）。
   到外站点 ≤ 1.0 格算到。机身 > 1 m/s → 等待，等待**不计入**世界段 30 s 时限（K9）。登机梯：外站点在梯脚，b 步沿梯中线逐点真走到平台（踏板每级 ≤ 0.32）。
3. 机身段：在**外站点**（船本地 → 船坞坐标）生成载体，伞兵 `startRiding(载体)`（K8）；载体按 `ShipRoute` 逐格移动，跨门槛也走；前后两载体间隔 ≥ 1.5 格（后车等）；进下一格前重读该格：门 / 活板门关着 → 开（船坞坐标 `setOpen`），过后不关；格子变成不通 → 3.2-4 提示 + 3.2-6 回落（K6）。到梯格按爬梯速度竖直移动。到座位：伞兵 `CrewSeats.sit`；`sit` 失败（被占 / 座位没了）→ 改派本机另一空运兵座（重算路线），没有就按 3.2-6 下机并提示（K3）；成功后丢载体、释放预约。
4. 失败（D-A11）：找不到有空座的船 / 没有入口 / 路线无解或超节点上限 / 世界段 30 s 未到 / 途中格子堵死 → 不上机，聊天提示原因（“没有可走的门”“第 N 段走不通”），释放预约，伞兵回待命。
5. `unboard`：起身 → 在座位旁可站格生成载体 → 路线到最近入口的**外站点** → 在外站点下载体（落点由 3.1 的 `getDismountLocationForPassenger` 给世界点，不 `teleportTo`）→ 待命。飞行中（船速 > 1 m/s）拒绝 `unboard`（跳伞归 PA-2）。
6. 回落（任何异常都走这里）：载体被删 / 读档读到孤儿载体 / 乘客死亡 / **船被删除、回池、拆回方块** / 主人离线 → 载体丢弃、释放预约；**区块卸载**只丢登机单、释放预约，不碰实体（载体连乘客一起存盘，重新加载后按孤儿载体处理；否则同一伞兵可能存两份，N1）；孤儿载体判“船不在”前留 VS 加载宽限 `CrewRules.SHIP_GONE_GRACE_TICKS`（40 t）；活着的伞兵若船还在 → 就近坐回本机空运兵座，没有就落该船最近入口的外站点（世界点）；船不在 → 落 `ParaLastWorld`。任何路径下伞兵坐标 |x|、|z| < 2.7e7（K4）。
### 3.3 存档 / 网络
- 新 Registry ID（只追加）：实体 `paratrooper`、`para_carrier`；方块 / 物品 `troop_seat`。方块实体沿用 `crew_seat`（不新增）。
- 新 NBT 键（只追加、可选）：伞兵 `ParaOwner`、`ParaState`；载体 `ParaLastWorld`。座位预约复用现有 `CrewResv` / `CrewResvUntil`（不加键）。登机单、路线不存档。无 SavedData。
- 网络：不加包；载体动作走原版实体同步数据（`SynchedEntityData` 一个 byte）。
### 3.4 实现顺序（先小样）
1. 纯类 `ShipCells` / `ShipRoute` / `ShipEntries` / `ParaRules` + 离线测试 + 变异。
2. 容器小样（不过就停手改卡）：先证 K1——载体带人时存档退出再进，伞兵还在（不在就改方案 b 并改卡）；再证 K4——载体下客落点是世界点；然后载体在地面机身里带一名伞兵走“外站点 → 过门 → 上梯 → 座位”，客户端探针（PA-0 G2 口径）看是否始终画在机舱里、动作对不对。
3. 实体、方块、指令、渲染、模型；容器全流程场景；截图。
### 3.5 明确不做
跳伞（PA-2）、空投区、跳伞灯、挂钩、落地集合（PA-3）；同速清 / 不清拖拽对照（PA-2）；伞兵作战；关门；铁门 / 铁活板门 / 需红石的门（当墙，提示）；别的模组的门（当墙）；非整格地板（半砖、楼梯，当不可走并提示）；登机梯自动摆放；招募与名册（D-A7）。
- 已知行为（用户 11-17 已定：**不限制**，乘员座满时乘员可以坐运兵座当乘客；整合会话转达）：P1 乘员“全员上车”会把运兵座当 `ROLE_OTHER` 座分给坦克乘员（`CrewBoarding.vehicleSeats` :37 / `role()` :70）。（只限制友方步兵只坐运兵座，归 SOLDIER-4E。）

## 4 验收（不许删改；修订 1 按审卡 K1/K2/K9/K14 改 5、8、9 并追加 11–14）
1. 纯类离线测试 `tools/ai/para/test_para_route.py`（javac 编生产纯类）：`ShipRoute` 在 PA-0 真机身快照 `hull-ground.txt` 上从机尾门、侧门、梯底到各指定格都有路，过门 / 台阶 / 爬梯动作标对；墙、窗、机腹洞、舱顶不可走；`ShipEntries` 找到机尾门与侧门、窗不是入口。全过并贴通过数。
2. 变异：至少 6 个关键变异各被测试抓住（例：门当墙、梯不能竖走、台阶高 2 也能上、舱顶可走、入口不要求外侧地面、A* 允许穿墙对角）。
3. 回归：至少 1 条测试在去掉对应判断的旧版本上失败（演示输出）。
4. 容器编译（真 Forge/VS/Create 类路径）贴命令与末几行；`src/main` 整模组编译由 Grok 在合线前做（整合卡记录）。
5. 容器场景（脚本驱动、逐秒日志 + 截图）：停在地面的飞机（机舱带 6 个运兵座、一个转角、一扇原版门、一段梯子到上层）→ 6 人刷在**入口的另一侧**（`spawn 6`）→ `board` → 6 人都坐下（各自用时、走过的段落）；客户端探针：机身段每帧伞兵画在机舱内（画到机舱外的帧数 = 0）；日志给出机身段任意两人间距最小值。
6. 同场景：入口被方块堵死 → 不上机、聊天提示；`unboard` → 6 人都站到机外。
7. 坐在运兵座上的伞兵：座位方块设空气 → 该伞兵死；装成船 / 删船 → 不死（P1 机制，抽 1 例）。
8. （审卡 K9 拆分）8a 伞兵已在机身段后飞机开始滑行（≤ 3 m/s）→ 全部坐下，画到机舱外帧数 0，不掉出机舱；8b 滑行中下 `board` → 世界段等待，停车后继续并坐下（等待不计时）。
9. 存档退出再进：坐着的仍坐着；登机途中的（载体上的）按 3.2-6 回落，不悬空、不进船坞坐标；重进后伞兵人数与退出前相同；另一例：登机途中玩家走远让飞机区块卸载再走回 → 伞兵只有一份、按 3.2-6 回落（N1）。
10. 不改已有 Registry ID / NBT / SavedData / 通道；`parachute/*` 零改动（`git diff` 证明）。
11. 指令边界：`spawn 17` 被拒；全服存活 64 的计数口径 = 已加载的伞兵实体（未加载不计，写进 `status`）；非管理员被拒；伞兵死亡不掉 T-5；`clear` 只清自己的；停服后登机单 / 载体表为空（日志）。
12. 抢座：A 的伞兵在路上时 B 再 `board` 到同一架飞机 → 不重复分座；手动把某伞兵的座位先占掉 → 它改派或下机提示，不留在载体上。
13. 登机途中删船 → 全部伞兵落世界点、活着；容器日志逐刻断言伞兵 |x|、|z| < 2.7e7。
14. 机舱地板含半砖 / 楼梯的格子 → 路线绕开或提示不可走；木活板门在路线上 → 被打开并通过。
- 游戏内检查项（交整合卡，用户整合包运行待验）：登机梯实体上机（容器无登机梯）；别的模组的门；TAOV 飞机机身；多人各自刷的伞兵互不抢座；12° 俯仰停放的机身上登机（TK-019 留给 PA-1 的补测，容器能做就并入验收 5 的变体）。

## 5 自检（交付前逐条勾）
- [x] 已推送，提交号：见 `git log feat/para-p1-board`（第 3 步 `ad180dfc2`、补跑 `41e2c08c1`、合 integrate `aaf2c3c3a`）
- [x] 纯类测试 + 变异通过数；回归在旧代码上失败（§6.1：`test_para_route` 135/135（合 integrate 后复跑）、变异 15/15、mid-ladder 回归）
- [x] 容器编译与场景日志、截图路径（§6.2 / §6.3）
- [x] 无吞异常（`para/*` 无 catch）；登机单 `ParaBoarding` / 载体表 `ParaCarrierTicker` 停服清空（limits：`AFTER STOP orders 0 carriers 0`）
- [x] 新增 ID / 键清单（§6.3）；协议未改；`parachute/*` 未改（对 merge-base 的 diff 为空）
- [x] `git merge-tree --write-tree origin/integrate-* HEAD` 冲突列表：语言文件两处（两边都在文件尾加键）→ 已合入 integrate@a614559e3 解决（两边键都保留、JSON 校验、无重复键），合后无冲突
- [x] TK-019 不变量：1 自己的路线 + 载体 ✓；2 载体在刻 END 用当前变换、世界段在同一帧求方向 ✓；3 起身在 PA-2，本卡只管滑行 ≤ 1 m/s 才上机 ✓；4 船坞坐标开木门、铁门当墙 ✓；5 `para/*` 不调 `clearShipDrag` ✓；6 生产代码不施力 ✓；7 归 PA-2。TK-018 #1（实体为准）、#3（预约）、#10（船坞坐标）照 P1 机制 ✓
- [x] 交接登记共享文件范围：语言文件、方块状态 / 模型、`CrewContent` SEAT_BE 1 实参（K15）

## 6 结果（执行者填）
### 6.1 第 1 步：纯类 + 离线测试（编译通过、离线已验；未进游戏）
- 类：`hullwalk/ShipCells`（`# D T L S H .`；`climbable` = 梯或梯上的木活板门）、`ShipRoute`（A*，走入格须机舱内且脚下有地板，梯中段只能爬入；台阶 1 格且当前格头顶有空；门 / 活板门进入前标 `opens`；节点上限）、`ShipRouteStep`、`ShipEntries` / `ShipEntry`（含排队点）、`HullDetour`（加宽包围盒四角绕行，取短边，N2）；`para/ParaRules`。
- `python tools/ai/para/test_para_route.py`：**90/90**（真机身快照 `hull-ground.txt` + 合成的验收 5 机舱：6 座两层、转角、橡木尾门、敞开侧门、梯 + 活板门舱口、半砖、窗；绕行 5 例；指令边界）。日志 `tools/ai/para/logs/pa1-route-tests.txt`。
- `--mutate`：**15/15** 杀死（门当墙、梯不能竖走、台阶 2 格、舱顶 / 机外可走、梯中段可走入、入口不看顶、对角、绕行用边中点、绕远路、半砖可走、座位可穿、无节点上限、活板门不开、刷人上限差一、台阶不看头顶）。日志 `pa1-route-mutations.txt`。
- 回归（验收 3）：首版允许从侧面台阶“走进”梯子中段（悬空站在 (4,2,3)），`--only=mid-ladder` 恢复该写法 → “climbs the ladder to the upper deck”失败，见 `logs/pa1-regression-mid-ladder.txt`。另修一处：A* 队列把 63 位格键存成 double 丢精度（NPE），改存 long。
### 6.2 第 2 步：容器小样（容器真游戏已验；伞兵实体未做，骑手用原版村民 NoAI 替身）
- 生产类：`para/ParaCarrierEntity`（存档、`ParaLastWorld`、下客落世界点、同步动作字节）、`ParaCarrierTicker`（服务端刻 END；40 t 无人驱动 = 孤儿 → 放人到世界点并删载体；空载体 20 t 删；区块卸载只摘表）、`ParaSnapshot`（只读已加载船坞方块 → `ShipCells`，铁门 / 铁活板门当墙，非整格 `H`）、`ParaDoors`（船坞坐标开木门 / 木活板门；1.20.1 `TrapDoorBlock` 无公开 `getType()`，改用 `BlockTags.WOODEN_TRAPDOORS`）、`ParaContent`（只注册 `para_carrier`）、`para/client/ParaClient`（载体不画）。
- 驱动 `tools/ai/para/realvs/ParaP1Spike.java.txt`（验收 5 的机舱，玻璃墙；`-Dpara.p1=walk` / `reload`），录屏工具 `run_rec.sh.txt`（`KEEP=1` 保留存档）、`mkvideo.py.txt`。
- walk（`logs/pa1-spike-walk.txt`）：快照 505 格，`y=1,z=3` 一行 `#__#L___H__#_D_` 与搭建一致；A 尾门外站点 → 开橡木尾门 → 绕隔墙 → 下层座位 4.6 s 坐下；B 再爬梯、开活板门舱口、上层座位 8.0 s 坐下；路线搜索 5.7 / 6.8 ms。客户端探针：骑载体期间画到机舱外 A 0/51、B 0/135、C 0/47 帧（首次录制 C 有 1/80，重录为 0，归入第 3 步复测）。
- reload（`logs/pa1-spike-reload.txt`，同一存档）：**K1 过**——读档后村民 3、载体 1，C 仍骑在载体上；**K4 / N1 过**——无人驱动，40 刻后 `[PARA] ... released ... orphan`，C 落在世界坐标 (11.5, -59.0, 4.5)（机舱地板），`inWorld=true`；A、B 仍坐着。
- 结论：3.4-2 小样通过，按方案 (a) 继续第 3 步。
- 11-17 共享胶水（CREW-P1b R4）：快照与开门改用共享 `hullwalk/mc/HullSnapshot`、`HullDoorOps`（只认原版木门 / 木活板门，别的模组的门当墙），本分支删掉 `para/ParaSnapshot`、`ParaDoors`；共享提交从 `feat/crew-p1b-board-route@58d4a6830` cherry-pick。

### 6.3 第 3 步：实体 / 运兵座 / 指令 / 渲染 + 容器场景（容器真游戏已验 5–9、11–14；整模组编译 → Grok）
- 新类（全顶层）：`para/ParatrooperEntity`（`PathfinderMob`，NBT 新键 `ParaOwner` / `ParaState`；胸甲栏按 ID `radaraddon:parachute` 取 T-5，不编译期引用 `parachute/*`；掉落率 0）、`ParaFollowGoal`（世界点跟随 6 / 3 / 32 m，骑乘或登机中不跟）、`ParaBoardGoal`（世界段：包围盒加宽绕行角点 + 近机身 12 m 内直线转向，远处原版寻路）、`ParaBoarding`（登 / 下机单、分刻规划、载体驱动、回落）、`ParaOrder`、`ParaEvents`（刻 END 驱动；骑载体期间环境伤害免疫同座位规则；死亡丢单；停服清表）、`ParaCommands`（`/radar_para spawn|board|unboard|status|clear`，权限 2）；客户端 `ParatrooperModel` / `ParatrooperRenderer` / `ParaVillagerHeadLayer`，贴图生成 `tools/ai/para/gen_paratrooper_texture.py`（钢盔 + 帽檐 + 下颏带、跳伞服斜口袋、网带弹袋、侧袋裤、系带伞兵靴；T-5 走 PC-7 `T5PackHumanoidLayer`）。
- 新 ID / 资源（只加）：方块 + 物品 `radaraddon:troop_seat`（`CrewSeatBlock(ROLE_OTHER)`，长椅式模型、帆布贴图、掉落表），实体 `radaraddon:paratrooper`；语言键 19 条（`para.radaraddon.*`、方块 / 实体名）。`CrewContent` 只在 `SEAT_BE` 有效方块里追加 `TROOP_SEAT`（K15）。协议 / 通道未改；`parachute/*` 零改动。
- 设计内的实现取舍（照卡 3.2，写明以便审查）：
  - 下机路线 = 登机路线倒走（动作取反）：容器首跑上层两人“机舱里走不到”——正向搜索从上层地板走不进梯顶活板门格；登机方向已证可走，倒走必可走。
  - K7 间隔：在**目标格**量与前车距离（不是量自己）；已在迈步的载体占住它要进的格（两条路线汇合不同时起步）；同距时“正在离开我目标格的那辆”算前车，否则先上载体者先走；外站点 / 起身座位 1.5 格内有载体就等；等前车上限 `ParaRules.GAP_WAIT_MAX` = 200 t（只防迎面互等，触发时记日志）。
  - K4：载体生成即记世界点（容器：删船时载体才 1 刻、`ParaLastWorld` 还空，伞兵留在船坞坐标）；登机单另记最后世界点，`end()` 收尾时仍在船坞坐标的一律落到该点。
  - 客户端：上载体时世界点 → 船坞点跳几千万格，载体 `positionRider` 同步旧坐标、伞兵 `lerpTo` 远跳直接到位；另有约 1/600 帧客户端位置既不是世界点也不是船坞点（x≈1.7e6，根因未查明），渲染器在“离载体船坞点与世界点都 > 16 格”时不画该帧，探针单独计数（未知根因，不写成定论）。
- 容器场景（驱动 `tools/ai/para/realvs/ParaP1Board.java.txt`，`-Dpara.board=main|delete|steal`；日志 `tools/ai/para/logs/pa1-board-*.txt`（驱动）/ `*-server.txt`（`[PARA]` 行；审查 R4 前误存为 `.log` 被 `.gitignore` 吞掉，已改）；截图 `tools/ai/para/realvs/pa1_trooper_front.png` / `_side.png` / `pa1_seated.png`；录像 `tools/ai/para/realvs/video/pa1-board-{main,delete,steal}.mp4`）：
  - 验收 5（main）：机舱 6 运兵座（下 4 上 2）、转角、橡木尾门、敞开侧门、梯 + 木活板门、地板半砖；`spawn 6` 刷在离尾门最远一侧 → `board` 6 人全出发 → **6/6 坐下 13.3 s**（各人 5.6–13.3 s，上层两人经爬梯开舱口）；机身段任意两人最小间距 **1.60**（登机段）；同时在载体上最多 4 人；客户端探针：载体上 500–660 帧，画到机舱外 **0** 帧（不一致帧见上）；逐刻 |x|、|z| < 2.7e7 无越界。
  - 验收 6：`unboard` → 5/5（第 6 人已在验收 7 死）**全部站到机外，8.6 s**，上层两人倒走爬梯下来；下机段最小间距 1.41（在座位上等着起身的人旁边斜着走过，不是前后车）；之后两处门口内侧砌石头再 `board` → 5 人全部“机舱里走不到座位，不上机”，登机单 0、载体 0。
  - 验收 7：坐着时把 (9,1,1) 运兵座设空气 → 该伞兵死（P1 机制：座椅实体 20 t 查一次、连续 2 次不在判死）；其余仍坐着。
  - 验收 12（steal，5 人 6 座）：第一批在路上再 `board` → 派出 0（不重复分座）；一个村民先坐上被预约的 (6,1,1) → 那名伞兵在座位前 `sit` 失败 → **改派**到 (9,1,1) 坐下（`seat taken: re-routed`）；6 人 6 座版（上一跑）无空座 → 下机提示“座位被占、没有别的空运兵座”。都不留在载体上。
  - 验收 13（delete）：机身段 2 个载体时删船 → 6 人全活、全在世界点、登机单 0、载体 0，逐刻断言无越界（修前首跑有一人留在船坞坐标，见上 K4）。
  - 验收 14：路线全部绕开地板半砖 (8,1,3)；木活板门舱口在路线上被打开并通过。
  - 离线：`test_para_route.py` **135/135**、`test_crew_rules.py` 206/206（含层契约、TAOV 桩 7/7）。
- 补跑（同驱动，`-Dpara.board=limits|save|reload|unload|taxi`；日志 `tools/ai/para/logs/pa1-board-{limits,save,reload,reloadfull,unload,taxi,taxiout}.txt`，录像 `video/pa1-board-taxi.mp4`）：
  - 验收 11（limits）：`spawn 17` → 0（被拒，存活 6 不变）；非管理员（权限 0 的指令源）`/radar_para spawn 1` → 指令不存在，存活不变；刷满 64 后 `spawn 16` / `spawn 1` 都被拒（计数口径 = 已加载伞兵，`status` 写明）；三名伞兵主人改成别人后 `clear` → 清 61、剩 3（全是别人的）；登机途中停服（登机单 6、载体 2）→ 停服后 `AFTER STOP orders 0 carriers 0`。伞兵死亡不掉 T-5：代码 `setDropChance(CHEST, 0)`，测试台没有 T-5 物品，未实测（运行待验）。
  - 验收 9（save → reload，`run_rec.sh` `KEEP=1` 同一存档）：存档前 6 人（坐 2、载体上 3、地上 1）→ 读档后 6 人、UUID 无重复；坐着的 2 人仍坐着；载体上的 3 人 40 刻宽限后 `orphan` 回落到机舱地板的世界点；没人留在船坞坐标。
  - 验收 9 另一例（unload）：登机途中（载体上 2、地上 4）玩家瞬移 2000 格 → 飞机（VS 船）随区块卸载，登机单按“船不在”结束（预约释放），地上的 5 人回跟随、按跟随规则（> 32 m）瞬移到玩家身边；载体上那人随区块存盘，回来后作为孤儿载体回落到世界点；再到远处看，6 人都在、各一份、UUID 无重复（N1 成立）。已知行为：卸载等同“船不在”，走在地上的伞兵会跟去找主人（同乘员 / 宠物）。
  - 验收 8b（taxi）：飞机 2.5 m/s 滑行时下 `board` → 6 张单全在世界段等，10 s 里没人上载体（等待不计时）；停车后开始上机。
  - 验收 8a：已有 2 人在载体上时飞机又以 2.5 m/s 滑行 → 这 2 人 6 s 内坐下，客户端探针 333 帧画到机舱外 **0** 帧、无越界；还在地上的 4 人按 8b 规则等，飞机约 60 s 后自己停下（撞到东西）随即全部上机（6/6）。
  - 跑中查出并修：滑行时车体被托离地 0.15 → 车外站点离地 1.15 > 1.1，判“没有可走的门”；放宽为 `ParaRules.STATION_DROP` = 1.6（起落架上的机舱地板常高出地面 1 格多，载体把人托上去），到站判定竖直容差随之 2.0；main 复跑结果不变，`test_para_route` 135/135。测试台问题：`run.sh` 每次复制新世界（读档测试改用 `run_rec.sh KEEP=1`）。
- 运行待验 / 游戏内：T-5 背包外观与死亡不掉落（整模组）；游戏内检查项照第 4 段。

### 6.4 审查 8.7 修复（交复核 R1–R4；编译通过 + 容器运行已验）
- R1 预约释放：新 `ParaBoarding.release(level, seat, who)`——只在预约人是这名伞兵时清；6 处结束路径（死亡 / 卸载、下机起身、坐下、改派、`end()`、`forget()`）全改用它，`reserve()` 不再有 `ORDERS` 守卫。容器：堵门后再 `board`（5 张单都走 `end()`）→ `BLOCKED … live reservations 0`（修前这 5 座要占满 600 t）；steal 结束 `live reservations 0`；下机滑行后 0。
- R2 下机最后一步查船速：到外站点时船速 > `MAX_BOARD_SPEED` → 留在载体上等（`at the station but the plane moves: waiting on the carrier`），停了再下。新场景 `taxiout`：全员坐好 → `unboard` → 第一人一起身飞机就以 2.5 m/s 滑行 15 s → 滑行中下到地上的“人·刻”**0**、6 人都在载体上等；停车后 4.6 s 内 6/6 下机，预约 0、无越界（`logs/pa1-board-taxiout.txt`，录像 `video/pa1-board-taxiout.mp4`）。
- R3 孤儿载体按 3.2-6：新 `ParaBoarding.orphan`——船还在：就近坐回本机空运兵座（`seatBack`，`sit` 被拒再骑回去），否则落到该船最近入口的外站点世界点（`toStation`，过 `CrewSeats.stand`），否则载体世界点；`ParaCarrierTicker.release / setDown`：一个世界点也没有时**不删载体**、人继续骑着，孤儿检查下一刻重试（日志 200 t 限一次）；`end()` 船没了时直接落 `o.lastWorld`，日志改成实际发生的事。容器：save → reload，3 名载体上的伞兵 40 t 后 `sat back in troop seat` ×3（`pa1-board-reload.txt`）；save → reloadfull（读档后 4 个空运兵座被替身占满）→ `set down at the nearest entry's station` ×3，落在机外地面（`pa1-board-reloadfull.txt`）；unload 回来后孤儿 3 人坐回座位、6 人各一份（`pa1-board-unload.txt`）。
- R4 证据入库：全部容器日志改 `.txt` 入库（`tools/ai/para/logs/pa1-board-{main,steal,delete,taxi,taxiout,save,reload,reloadfull,unload,limits}*.txt`）；验收 4 容器编译命令与末几行在 `logs/pa1-container-compile.txt`（无 error 行 = 编译通过，jar 648576 B）。修后复跑：main 6/6 13.3 s、最小间距 1.60、画到机舱外 0 帧；steal 5/5 改派；delete 6/6 世界点；limits 全过、停服 0/0。
- L1：车外站点判定提成纯函数 `ParaRules.stationGround(feetY, groundY)`（`STATION_DROP` 1.6、`STATION_RISE` 0.6），离线 6 条用例；变异加 3 条（1.1 / 5.0 / 去掉上坎限制）全杀——`test_para_route.py` **141/141**、变异 **39/39**。下机落点过 `CrewSeats.stand`（不落进方块、不悬空）。
- L2：世界段转向在 `ParaBoardGoal.tick`（实体刻）里算，只用世界坐标与当前包围盒、船速 ≤ 1 m/s 时才走，偏差 ≤ 0.05 格/刻；取舍记此（TK-019 不变量 2 的“同一帧求方向”）。
- L3：不一致帧根因仍未知，保留为未决项（渲染器隐藏 + 探针单独计数），不据此关闭。

## 7 风险与未知
- 载体乘客的走路动作要在渲染器里由载体同步数据驱动；原版骑乘会把腿摆成坐姿，需在 `setupAnim` 前覆盖 `riding`（不影响 PC-7 的悬挂姿势：挂伞时不骑载体）。
- `troop_seat` 复用 P1 方块实体类型需改 `CrewContent:66` 一行（已定，见 3.1）；若合线后 P1 改了注册结构，按基线重定位。
- 登机梯段在容器里测不了，靠几何纯类与游戏内检查；梯台与机门之间有空隙时，外站点上下载体（3.2-3）能跨过一格内的空隙，更大的空隙提示走不通。
- K1 载体存档后的乘客恢复依赖原版“根载具带乘客”的存读档行为，3.4-2 小样第一项先证。
- 飞行中的载体移动已由 PA-0 证（c 车道 16 格）；本卡只在地面 / 慢速用，飞行段在 PA-2 复用。

## 8 审查结论（审查者填）
（Fable 审卡，2026-11-17；开工前审卡，无代码。审的版本 `485c3dd2d`。）

**结论：修后可开工。** 无整卡驳回项；载体 + 船上路线的架构可行，PL-021 的 R5 / R16 / R19、D-A11 / D-A12 已落实。但 K1–K4 四条【高】照现在的写法会丢人 / 走不到 / 抢座 / 把人留在船坞，须先改卡。谁修：写卡的 CREW 会话；改完交我只复核 K1–K4（不必整卡复审），K5–K15 在代码审查时逐条核。

### 8.1 第 2 段事实核对（`origin/integrate-20261014@937f30bc2`，逐条读过）
- **基线现在就能写死**：P1（`a36f28682`）与 PC-7（`a9f981ad9`）都已是 `937f30bc2` 的祖先（`git merge-base --is-ancestor` 两条都过）；`crew/*`、`parachute/*`、`T5PackHumanoidLayer` 与两分支头零差异。卡头“等合入后写死”可直接改成 `integrate-20261014@937f30bc2`（K12）。
- 属实（行号在 `937f30bc2` 上一致）：`CrewSeatBlock(int role)` :45；`ROLE_* = 0/1/2/3` `CrewSeatAssign:20`；`CrewContent` :66（`SEAT_BE` 有效方块表写死三种）、:74–76；`CrewSeats.sit(ServerLevel, BlockPos, LivingEntity)` :125 不限骑手类型；`killRiders` :243 对任何非玩家生物致死、`eject` 不死；`NpcParachutes.hook/unhook/hooked/armed/pull/greenLight` :62/81/92/97/106/134，`hook` 拒绝 `isPassenger()` 与未穿包；`T5PackHumanoidLayer<T extends LivingEntity, M extends HumanoidModel<T>>`（伞兵模型须是 `HumanoidModel`）；`BoardingLadderGeometry` `MIN_H/MAX_H` :16、`RISE0` :20、`stageTop` :39。
- 卡里没写、但对设计有影响的源码事实：
  1. 坐下后的环境伤害免疫**已经对任何骑 `CrewSeatEntity` 的非玩家生效**（`CrewEvents.onAttack` :29–34），伞兵不用另写；但它只认 `CrewSeatEntity`，骑载体时不免疫（K11）。
  2. `CrewBoarding.vehicleSeats` :37 收船上**全部** `CrewSeatBlockEntity`，`role()` :70 把非三职座当 `ROLE_OTHER` → `troop_seat` 复用同一 BE 类型后，P1 乘员“全员上车”会把运兵座当“其他”座分给乘员（K3）。
  3. 座位预约存在座位 BE（`CrewSeatBlockEntity.reserve` :43，键 `CrewResv` / `CrewResvUntil`，`RESERVATION_TICKS = 600`）；`CrewSeatAssign.assign` 靠它跳过别人订的座。
  4. `CrewSeatBlock` 碰撞箱 `box(2,0,2,14,8,14)` :41（半格高、非整格）。
  5. P1 座椅实体**是存档的**（乘客随它写进船坞区块），并重写了 `getDismountLocationForPassenger` :151（“任何下座都落在世界点，绝不落在船坞”）。
  6. PA-0 地面日志 `para-ground-on.txt`：原版寻路在机身旁全部 `reach=false`；`para-ground-steer.txt` 里走进门的人是**直接摆在门外站点**上再用自己的转向，没有“原版寻路走到贴机身的站点”这一段的证据。P1 只证过包围盒外 2 m（`CrewRules.APPROACH_MARGIN`）。
- 未核（本环境没有）：原版 1.20.1 反编译源码、容器实跑。K1、K4 里的原版行为按我对原版代码的掌握写，标了“待小样证”。

### 8.2 问题（场景 → 错误结果 → 建议修法）
**高（改卡后才开工）**
- K1 载体不存档 = 骑着它的伞兵也不存档。原版只把**根载具**写盘、乘客嵌在根里（乘客自身 `shouldBeSaved()` 为 false，`save()` 对乘客返回 false）；根不存（`shouldBeSaved=false` 或 `noSave`）→ 乘客哪儿都没写。场景：6 人在机身段时存档退出，或玩家走远、载体所在区块卸载。→ 载体上的伞兵**直接消失**，不是“按 3.2-6 回落”；验收 9 只要求“不悬空、不进船坞坐标”，人没了也算过（空过）。修（二选一写死）：(a) 推荐：载体照 P1 座椅实体存档（存路线不必，存“最后已知世界点”），读入后没有登机单 → 第一刻按 3.2-6 回落再丢弃，船不在则落最后已知世界点；(b) 载体不存，但在 `ServerStoppingEvent` 与载体离开世界之前先把人放到世界点——区块卸载这条时序难保证，不推荐。验收 9 补一句“重进后伞兵人数与退出前相同”。属推断，放进 3.4-2 小样第一项证。
- K2 世界段走不到。3.2-2 写“原版寻路走到入口外站点（精度 0），≤ 1.0 格”。场景一：伞兵刷在机身另一侧（TK-019 已证 2 / 未证项：“绕机走到另一侧无解，PA-1 需按包围盒绕行”）。场景二：站点贴着机身或在机翼下，VS 的寻路注入把机身格当障碍（8.1-6：贴机身的终点全部 `reach=false`）。→ 30 s 后提示“走不通”，而容器场景把人刷在门前就能过，实机才翻。修：世界段写成三步——原版寻路只走到包围盒外 ≥ 2 m 的绕行点（P1 已证；角点序列照 `CrewApproach.candidates`）→ 对准入口后用自己的直线转向（PA-0 steer 做法，刻 END 算方向）走到外站点 → 上载体。验收 5 写明 6 人刷在**入口的另一侧**。
- K3 座位会被抢、到座失败没有分支。3.2-1 的登机单只在内存，没写 BE 预约。场景：A 的伞兵在路上；B 下 `board`（或 P1 乘员上车、玩家右键）→ `assign` 看不到预约，把同一座再分出去；后到的 `CrewSeats.sit` 返回 false（:129），3.2-6 没有这条 → 伞兵留在载体上或下在船坞。另：世界段 30 s + 机身段 > 预约 30 s。修：分座后调现有 `reserve`（不加新 NBT），登机期间续期，所有结束路径（坐下、失败、死亡、clear、停服）释放（TK-018 #1、#3）；`sit` 失败 → 改派本机空运兵座，没有则按 3.2-6 下机并提示；伞兵只认 `getBlock() == TROOP_SEAT`，不按角色认。8.1-2（P1 乘员会坐运兵座）在不改 `crew/*` 语义的前提下避不开：写进卡的“已知行为”并请用户知悉，或另开小卡。
- K4 载体下客会落在船坞坐标；船没了没人管。生物下载具时落点由载具给，载体在船坞 → 默认落点在船坞（约 2.8e7）。`CrewSeats.sit` 是先 `stopRiding()` 再 `startRiding(seat)`，中间那一下和任何失败都把人留在船坞（P1 实测：留在船坞的玩家掉光血，`CrewSeats.lastKnown` 注释）。3.2-6 也没列“登机途中船被删 / 回池 / 拆船”。修：`ParaCarrierEntity` 照 `CrewSeatEntity:151` 重写 `getDismountLocationForPassenger` 返回世界点（入口外站点或最后已知世界点，过 `inWorld`）；3.2-6 加船删除 / 回池 / 拆回方块三条（挂 P1 已有的删船监听与 `GroundShipReset.pooled`），按船号的载体表、登机单、路线快照同时清（TK-018 #1、#12）。自检加一条“任何路径下伞兵坐标 |x|、|z| < 2.7e7”，容器日志逐刻断言。

**中（实现时落实，代码审查逐条核）**
- K5 `ShipCells` 四种符号不够。座位方块是半格碰撞（8.1-4）：算实心 → 座位格不可站、终点不可达；算不碰撞 → 载体穿过别人的座位。半砖 / 楼梯 / 地毯 / 活板门做的地板（玩家飞机常见）会让人浮空半格或判无路。D-A4 定的“活板门自动开”在 3.5 里没出现，属未声明的偏离。修：加 `S`（座位，只能作终点，从相邻可站格进入）；每格带碰撞顶面高度，或写死“非整格地板不可走并提示”；活板门要么做要么写进 3.5 并告知用户；纯类测试加一份含座位 + 转角 + 上层的快照（现有 `hull-ground.txt` 只有 `#` 167 / `D` 2 / `L` 4，不含验收 5 的机舱）。
- K6 快照与搜索没有预算、缓存、失效（PL-021 R7 未落实）；载体无碰撞。场景：16 人各拍一份快照各跑一次 A*（玩家船无尺寸上限）→ 一刻卡顿；途中玩家关门或在过道放方块 → 载体带人穿墙。修：一次 `board` 每条船一份快照、全班共用，搜索分刻；载体每进下一格前重读该格与门的开合，不通 → 3.2-4 提示 + 3.2-6 回落；快照只读已加载（已写）。
- K7 排队（R8、PA-0 G5）。载体互不碰撞，6 人同刻进门会叠成一个；外站点上 6 个生物互推，够不到 ≤ 1.0 格。修：按“最里面的座位先走”发车，前后载体间隔 ≥ 1.5 格；同一入口的等待点错开；验收 5 的日志加“机身段任意两人间距最小值”。
- K8 上下载体是瞬移。3.2-3 在入口格生成载体、3.2-5 `teleportTo` 外站点：地板比地面高 1 格时是约 1.5 格的跳变，与 D-A8 / D-A12“不接受直接移到”相悖，也正是第 7 段“梯台与机门有空隙会卡”的来源。修：路线首 / 末节点取外站点（换成船本地；载体可以在机身格之外的船坞坐标），在站点上 / 下载体，跨门槛那一步也有走路动作。
- K9 验收 8 与 3.2-2 对不上、不可核。3.2-2：机身 > 1 m/s 世界段等待；验收 8：≤ 3 m/s 滑行中 `board`“机身段照常”——人到不了机身段；等待算不算进 30 s 时限没写。修：拆成 8a（人已在机身段后开始滑行 → 全部坐下，画到机舱外帧数 0）与 8b（滑行中下 `board` → 等待，停车后继续；等待不计时或超时提示，二选一写死）。
- K10 坐标（TK-018 #10、TK-004）。主人坐在船上座椅时自身坐标可能在船坞。场景：坐在驾驶座上下 `board` / 伞兵跟随。→ 64 格搜索、跟随目标拿船坞坐标与世界坐标比。修：玩家与伞兵位置一律走 `CrewSeats.worldPos` + `inWorld`；BOARDING / SEATED / 骑载体期间屏蔽跟随与远距瞬移（R17，`FOLLOW_TELEPORT = 32`）；主人下线 / 换维度时登机单的去留写明（P1：释放）。
- K11 骑载体时的环境伤害（R9）。8.1-1：现有免疫只认 `CrewSeatEntity`。修：`para` 自己的 `LivingAttackEvent` 对骑 `ParaCarrierEntity` 的伞兵用同一张表（`CrewRules.immuneWhileSeated`）；3.1 里“坐着时免疫”那句改成“已由 P1 覆盖”。

**低**
- K12 卡头：基线与状态按 8.1 写死；TK-019“留给 PA-1 补测”里的 **12° 俯仰停放**不在验收也不在游戏内检查项——加进其一；“同速清 / 不清拖拽对照”写明归 PA-2。
- K13 3.1 注册顺序有歧义：Forge 先对所有监听发完方块注册再发方块实体注册，`ParaContent` 在自己的方块回调里注册 `TROOP_SEAT` 即可，`CrewContent:66` 只追加实参；不要动 `CrewContent` 的方块回调。
- K14 验收缺可核项（建议写卡人开工前**追加**，已有 10 条不动）：`spawn 17` 被拒、存活 64 的计数口径（未加载的算不算）、非管理员被拒、伞兵死亡不掉 T-5、`clear` 只清自己的、停服后登机单 / 载体表为空。
- K15 共享文件：语言文件、方块状态 / 模型、若要给 `VsPhysics` 加只读访问器 → 开工前在交接登记文件范围。

### 8.3 不变量对照（卡第 2 / 3 段）
TK-019：1 ✓（机身内只走自己的路线）；2 ✓（刻 END，载体不换算；K2 的直线转向也须在刻 END）；3 ✓（> 1 m/s 不上不下）；4 ✓；5 ✓（不调 `clearShipDrag`）；6 不涉及（不施力）；7 归 PA-2。TK-018：#2 ✓；#12 ✓；#15 ✓（全顶层）；#14 不涉及（不加包）；#1 / #3 **缺**（K3、K4）；#10 **缺**（K10）；#4c / #4e 沿用 P1 ✓。

### 8.4 试合并
`git merge-tree --write-tree origin/integrate-20261014 HEAD`：仅 `工作经验/tech/INDEX.md` 一处文字冲突（两边各加了索引行），与本卡无关，合线时两行都留。

### 8.5 修订 1（写卡人 CREW，对照审卡逐条落点）
- K1 → 3.1 `ParaCarrierEntity` 改为存档 + `ParaLastWorld` + 孤儿回落；3.3 新键；3.4-2 小样第一项；验收 9 补人数相等；第 7 段风险。
- K2 → 3.2-2 世界段三步（包围盒外绕行点 → 自己的直线转向 → 外站点，刻 END）；第 2 段补证据边界；验收 5 刷在入口另一侧。
- K3 → 3.1 `ParaBoarding` 只认 `TROOP_SEAT` + `reserve` 续期 / 释放；3.2-3 `sit` 失败改派或下机；验收 12；P1 乘员会坐运兵座写进 3.5“已知行为”，待用户定，另开 P1 跟进小卡。
- K4 → 3.1 `getDismountLocationForPassenger` 返回世界点、`ParaEvents` 挂删船 / 回池；3.2-5 / 3.2-6；验收 13 逐刻断言 < 2.7e7。
- K5 → `ShipCells` 加 `S` / `H` / `T`，铁门当墙；验收 14；3.5 写非整格地板不做。K6 → 3.2-1 每船一份快照、分刻搜索、节点上限；3.2-3 每格重读。K7 → 最里面先走、等待点错开、载体间隔 1.5；验收 5 间距。K8 → 外站点上 / 下载体，`ShipRoute` 起终点可在机身外。K9 → 验收 8a / 8b，等待不计时。K10 → 3.2-0。K11 → `ParaEvents`。K12 → 卡头基线 / 状态；12° 俯仰进游戏内检查项；拖拽对照归 PA-2。K13 → 3.1 `ParaContent`、卡头不许碰。K14 → 验收 11。K15 → 自检最后一条。

### 8.6 复核 K1–K4（Fable，2026-11-17；审的版本 `2af7cb898`，只看这四条）
**结论：可开工。** K1–K4 的落点都在设计段和验收里，方向与 8.2 一致；有三处文字要更正（N1–N3），写卡人直接改卡即可，**不必再交复核**，代码审查时与 K5–K15 一起核。修订 1 引的新事实已在 `937f30bc2` 核对：`APPROACH_MARGIN` :40、`FOLLOW_TELEPORT` :45、`CrewApproach.candidates` :35、`CrewSeatBlockEntity.reserve` :43（public）、`CrewSeats.worldPos` :48（public）均属实。验收 5 / 8 / 9 的改动与追加的 11–14 是按审卡意见在开工前加严，认可；此后不许再改。

- K1 ✓ 载体存档 + `ParaLastWorld` + 孤儿回落；验收 9 补了人数相等；3.4-2 第一项先证。
  - N1【中】3.2-6 把“区块卸载”也列进“载体丢弃 → 伞兵就近坐回座位”。载体存档之后这条反而危险。场景：载体所在区块卸载，载体连同伞兵已写盘；代码发现“载体没了”又对那个正在卸载的伞兵对象执行 `CrewSeats.sit`。→ 同一个伞兵既嵌在载体存档里，又可能随仍加载的座椅实体再存一份（卸载的移除原因允许存档），重进后同 UUID 两份或座位显示被占。修：移除原因是“卸载”时只丢登机单、释放预约，**不碰实体**；回落只对仍在世界里的活实体执行，卸载的那批等读入后走“孤儿载体”分支。孤儿分支判“船不在”前给 VS 加载留宽限（照 `CrewRules.SHIP_GONE_GRACE_TICKS = 40` :63），否则读档第一刻船还没就绪会被误判。验收 9 的场景加一例“玩家走远让区块卸载再回来”，人数相同、无重复 UUID。
- K2 ✓ 世界段三步、刻 END、验收 5 刷在入口另一侧；第 2 段补了证据边界。
  - N2【中】3.2-2a 写“角点序列照 `CrewApproach.candidates`”——该函数返回的是加宽包围盒**四条边的中点**（:34 注释、:35），不是角点。场景：伞兵在 +x 侧，入口在 +z 侧，从一个边中点直走到相邻边中点。→ 这条线斜切过包围盒一角（半长、半宽都 > 2 格时必然穿过），正是第 2 段新记的“直线穿船体、顶住不动”。修：绕行点用加宽包围盒的**四个角**（`para` 里自己的纯函数，不改 `CrewApproach`），沿边绕到入口所在的那一侧；纯类测试加“任意相邻两绕行点的连线不进入原包围盒”，并列为一条变异（角点换成边中点 → 测试失败）。
- K3 ✓ 只认 `TROOP_SEAT`、`reserve` 预约 + 200 t 续期（预约 600 t，够）、`sit` 失败改派或下机、验收 12；“P1 乘员会坐运兵座”写进 3.5 已知行为待用户定——认可，不在本卡改。
- K4 ✓ 载体重写下客落点为世界点、3.2-6 加删船 / 回池 / 拆回方块、验收 13 逐刻断言。
  - N3【低】3.1 `ParaEvents` 写“挂 `GroundShipReset.pooled`”——那是地面 AI 的共享类，不该为此去改。P1 的做法是注册监听：`VsPhysics.onShipDeleting(...)` 与 `VsPhysics.onShipPooled(...)`（`CrewContent:38–39`），`para` 照此注册，不动任何共享文件。回池回调不一定在服务端主线程（P1 用 `POOLED_LATER` 队列转到刻 END 再处理，`CrewSeats:315–329`），`para` 同样排队。
- 提醒（不算问题）：`CrewSeats.sit` 会先让伞兵下载体（落到 K4 给的世界点）再上座，`unboard` 起身同理；这一两刻的切换也要落在验收 5 / 6 的客户端探针窗口内，别只统计“机身段中段”。

### 8.7 代码审查（Opus 5.5 审查子会话，2026-11-17；审的版本 `39d9bade2`，对 `integrate-20261014@a614559e3`）
**结论：修后合。** 无阻断。中 4 条（R1–R4）须执行者（CREW 会话）修，修完交本审查复核 R1–R4 即可；低 3 条可随修或留卡。状态：编译——容器测试模组编译（执行者报告，命令未贴），`src/main` 整模组编译未做（→ Grok）；离线已验——本审查复跑；容器已验——执行者报告 + 录像，本环境无 TK-017 容器未复跑；待验——见 4 段游戏内检查项与 T-5 不掉落。

**8.7.1 交付物 / 范围（本审查实跑）**
- 分支已推送，头 `39d9bade2`；`937f30bc2` 是祖先；与 `origin/integrate-20261014` 的 merge-base = `a614559e3`（已合入 integrate）；`git merge-tree --write-tree origin/integrate-20261014 HEAD` 无冲突。
- 对 merge-base 的 diff 只有 `para/*`、`tools/ai/para/*`、资源、本卡与 `crew/CrewContent.java`（+3/−1：`SEAT_BE` 有效方块表追加 `ParaContent.TROOP_SEAT`，ID `crew_seat` 不变）。`crew/*` 其余、`hullwalk/*`、`parachute/*`、`vs2/*`（含钉死的物理线程类）、`network/*` 零改动。语言文件 JSON 有效、无重复键（en 2787 / zh 2849）。
- `para/*` 无 `org.valkyrienskies` / JOML 直引，VS 全经 `VsPhysics`；无 `catch`；扫描只走 `ExistingBlockEntities` / `HullSnapshot` / `LoadedBlocks`（`CrewSeats.stand`）。
- 验收 4 段与 8.6 复核时（`2af7cb898`）比，只按 N1 在 9 追加“区块卸载”一例（加严，审卡要求），未删改。

**8.7.2 测试复跑与变异**
- `test_para_route.py` **135/135**；`--mutate` **36/36** 杀死；`--only=mid-ladder`（旧写法）134/135，失败“climbs the ladder to the upper deck”（验收 3 回归成立）；`test_para_exits.py` 14/14；`test_crew_rules.py` **206/206**（含层契约；TAOV 桩对照 SKIP：研究分支未取）。P1b / P2 的 hullwalk 路线用例（tank commander / gunner / shared hatch）在 `test_para_route` 内全过。CREW 容器场景（P1/P1b/P2 真 VS）本环境无 Forge/VS jar，未复跑——`crew/*` 仅 1 实参改动，风险低。
- 审查自加变异（`ParaRules`，同一测试台）：去掉存活上限、存活上限差一、`inWorld` 恒真、间隔不看 `CARRIER_GAP`、世界段永不超时、爬梯用走路速度 → **6/6 杀死**；`STATION_DROP` 改回 1.1 / 改成 5.0 → **2/2 存活**（该常量只在 MC 胶水里用，无离线覆盖，见 L1）。

**8.7.3 验收逐条**
| # | 判定 | 证据 |
|---|---|---|
| 1 | 完成（离线已验） | 本审查复跑 135/135 |
| 2 | 完成 | 36/36（卡写 15，已增）+ 审查 6/8 |
| 3 | 完成 | mid-ladder 旧写法 134/135 |
| 4 | 部分 | 容器测试模组编译只在卡里写“已验”，命令与末几行未贴（R4）；整模组 → Grok |
| 5 | 完成（容器已验，报告） | 6.3 main、`video/pa1-board-main.mp4`；驱动日志未入库（R4） |
| 6 | 完成（容器已验，报告） | 6.3；同上 |
| 7 | 完成（容器已验，报告） | 6.3 |
| 8a/8b | 完成（容器已验，报告） | `video/pa1-board-taxi.mp4` |
| 9 | 部分 | 人数守恒、无重复 UUID、坐着的仍坐着已报告；孤儿载体回落落在“载体当时的世界点”（机舱地板），不是 3.2-6 的“坐回空运兵座 / 最近入口外站点”（R3）；save / reload / unload 日志未入库（R4） |
| 10 | 完成 | 8.7.1 的 diff |
| 11 | 部分 | 代码核对：根节点 `requires(hasPermission(2))`（`ParaCommands:35`）、`spawnCode` <1 / >16 / 存活+n>64 拒（`ParaRules:38–43`，变异杀死）、计数 = 各维已加载伞兵（`ParaCommands:45–50`，`status` 写明）、`clear` 只比 `owner()`（:122）、停服清 `ORDERS`/`GONE`/`CARRIERS`（`ParaEvents:299`、`ParaCarrierTicker:249`）；T-5 不掉落仅 `setDropChance(CHEST,0)`（`ParatrooperEntity:174`）未实测（运行待验）；limits 日志未入库（R4） |
| 12 | 完成（容器已验，报告） | `video/pa1-board-steal.mp4`；释放预约有漏洞（R1），不影响本项判定 |
| 13 | 完成（容器已验，报告） | `video/pa1-board-delete.mp4` |
| 14 | 完成 | 离线用例 + 6.3 |
| 游戏内检查项 | 待验 | 登机梯、别的模组的门、TAOV 机身、多人抢座、12° 俯仰 |

**8.7.4 问题（场景 → 错误结果 → 修法）**
- **R1【中】结束路径不释放座位预约（K3 / TK-018 #3）。** `reserve(level, seat, null, 0)` 在 `ParaBoarding:107` 有守卫“预约人不在 `ORDERS` 里就不动”，而 `end()`（:566 先 `ORDERS.remove` 再 :567 释放）与 `forget()`（:610–611，死亡 / `clear`）都是先删单再释放 → 守卫命中、预约**留着**。场景：登机途中格子堵死、世界段超时、主人下线、伞兵死亡或被 `clear` → 该运兵座被一个已不存在的登机单占到 600 t 后才过期；这 30 s 内别人的 `board`（`seatFree`）和 P1 乘员上车（`CrewSeatAssign` 认预约）都分不到它。修：守卫改成“只释放预约人 == 本伞兵的”（`reserve` 传入 trooper UUID 比对），或所有路径先释放再删单；加一条容器断言：失败 / 死亡 / clear 后该座 `reservedBy == null`。
- **R2【中】下机最后一步不查船速（TK-019 不变量 3）。** `unboard` 只在开始时拒绝 > 1 m/s（:214）；`carry()` 下机到站（:425–431）直接 `stopRiding`。场景：`unboard` 后飞行员起飞 / 滑行加速，载体走到车外站点时飞机已在空中 → 伞兵在空中下载体、PA-1 无伞挂钩 → 摔死或掉在跑道外。修：到站时 `linearVelocity > MAX_BOARD_SPEED` 就站在载体上等（`ACT_STAND`，同世界段等待），或倒回座位；加一条容器场景（下机途中滑行 / 起飞）。
- **R3【中】孤儿载体回落与 3.2-6 不符（验收 9“按 3.2-6 回落”只部分满足）。** `ParaCarrierTicker:233 → release()`（:238–246）把乘客放在载体**当前**世界点（机舱内）即结束；3.2-6 写的是“船还在 → 就近坐回本机空运兵座，没有就落该船最近入口的外站点”。场景：读档 / 区块重载后伞兵站在机舱过道里，状态 FOLLOW、跟随目标在机外 → 原版寻路在机身上不可用（TK-019 已证 2），人卡在舱里；若此时飞机在飞（滑行起飞后存档），按 TK-019 1b 未写拖拽信息的站立者会被往机尾推、可能掉出。另 `ParaBoarding:594` 日志说“留给孤儿检查”，但 `release()` 已把载体删了，若 `land == null` 人就留在船坞坐标、再无检查（极少触发，`lastWorld` 一般已有）。修：孤儿分支船还在时走与 `end()` 相同的落点（复用 `stations()` / 外站点 + `CrewSeats.stand`，能坐回空运兵座更好）；`land == null` 时不要删载体（保留到下次 / 船出现），并改日志。
- **R4【中】证据未入库。** `.gitignore:55 **/*.log` 吞掉了 `tools/ai/para/logs/pa1-board-{main,delete,steal,limits,save,reload,unload,taxi}*.log`，仓库里只有 4 段录像；验收 9、11 无任何入库证据，验收 4 未贴编译命令与末几行。修：日志改 `.txt` 或 `git add -f` 入库（可截 `[PARA]` 行与断言行），6.3 补容器编译命令与末几行。
- **L1【低】`STATION_DROP` 1.1 → 1.6 的语义（审查重点 5）。** 判定在 `ParaBoarding:120`：`w.y − g.y ≤ 1.6 且 g.y − w.y ≤ 0.6`，`g` 来自 `CrewSeats.stand`（只读已加载，先查脚下 0 / −1 再 +1 / −2…）。整格对齐时与 1.1 相同：1 格深坑原本就收、2 格深仍拒；新收的只有落差 (1.1, 1.6] 的情形（机身被托起 0.1–0.6、或带小数的站点高度）。后果：上机时载体把人瞬间抬起 ≤ 1.6（K8 式跳变，6.3 已披露）；下机时从 ≤ 1.6 落下，无摔伤（需 > 3），下机是先下载体再受重力，**不会卡在半空**；坑最深 1.6 格，伞兵可跳出，**不会困在坑里**。可接受。建议：判定提成 `ParaRules` 纯函数并加离线用例（现 1.1 / 5.0 两个变异都存活）；下机落点像 `end()` 一样过 `CrewSeats.stand`，避免已有的“站点脚在方块上部 ≤ 0.6”时下到方块里。
- **L2【低】世界段转向在 `Goal.tick`（实体刻）里算，不在刻 END（卡 3.2-2b / TK-019 不变量 2）。** 只在船速 ≤ 1 m/s 时生效、只用世界坐标 + 当前包围盒，偏差 ≤ 0.05 格/刻，实际无害；把这一取舍写进 6.3。
- **L3【低】客户端“既不是世界点也不是船坞点”的帧被渲染器隐藏（`ParatrooperRenderer.inconsistent`）。** 已披露、未知根因、探针单独计数，符合“不写成定论”；根因留在本卡未决项，不得据此关闭。

**8.7.5 审查重点核对**
1. 人数守恒：载体存档（未覆盖 `shouldBeSaved`）、乘客随根写盘；卸载只摘表（`ParaBoarding:246–250`、`ParaCarrierTicker:219–223`），不碰实体（N1 ✓）；孤儿 40 t 宽限 ✓；落点见 R3。NBT：`troop_seat` 复用 `crew_seat` BE（`CrewResv`/`CrewResvUntil` 不变）；新键只有 `ParaOwner`、`ParaState`、`ParaLastWorld` ✓。
2. 路线：只读已加载 ✓；载体移动在服务端刻 END（`ParaEvents` HIGH 驱动、`ParaCarrierTicker` 随后记世界点）✓；`setPos` 不 `teleportTo` ✓；VS 只经 `VsPhysics` ✓；物理线程类未动 ✓。
3. 共享文件：`CrewContent` 只加 1 实参 ✓（注册顺序 K13 ✓）；`crew/*`、`hullwalk/*` 零改动，测试全过 ✓。
4. 指令权限 ✓（见 11）。
5. `STATION_DROP` 见 L1：不落坑、不悬空。

### 8.8 复核 R1–R4（Opus 5.5 审查子会话，2026-11-17；审的版本 `2821d2b97` + 日志裁剪 `db38a9217`（只改 `tools/ai/para/logs/`，引用行均在），对 8.7 的 `73b5cfb59`）
**结论：可合。** R1–R4 已修，L1 已补测试，L2 / L3 已写进 §6.4。验收第 4 段与 8.7 都没被改动（逐字 diff 为空）；`crew/*`、`hullwalk/*`、`parachute/*`、`vs2/*`、`network/*`、`.gitignore` 零改动；`git merge-tree --write-tree origin/integrate-20261014 HEAD` 无冲突。状态：编译——容器测试模组编译通过（`logs/pa1-container-compile.txt`），整模组编译 → Grok；离线已验——本审查复跑；容器已验——执行者日志（已入库）+ 录像，本环境未复跑；待验——游戏内检查项与 T-5 不掉落不变。
- 复跑：`test_para_route` **141/141**、`--mutate` **39/39**、`test_crew_rules` 206/206；8.7 的审查自加变异现在 **8/8** 杀死（`STATION_DROP` 1.1 / 5.0 两个原本存活的已被 `stationGround` 用例抓住）。
- R1 ✓ 新 `release(level, seat, who)` 只在 `reservedBy == who` 时清（`ParaBoarding:114–116`）；`end` / `forget` / 卸载 / 坐下 / 改派 / 下机起身 6 处全改用它，`reserve(…, null, …)` 已无调用（grep）。证据：`pa1-board-main.txt` `BLOCKED … live reservations 0`、`taxiout` 结束 `live reservations 0`。
- R2 ✓ 下机到外站点时船速 > `MAX_BOARD_SPEED` → 留在载体上 `ACT_STAND` 等（`ParaBoarding:432–440`）。证据：`pa1-board-taxiout.txt` `on foot while moving 0`，停车后 6/6 在 4.6 s 内下完；`video/pa1-board-taxiout.mp4`。
- R3 ✓ `ParaBoarding.orphan`：船还在 → 坐回最近的空运兵座（`seatFree` 认自己）→ 否则落最近入口外站点（世界点 + `stand`）→ 否则落载体世界点；没有世界点 → 不删载体，人继续骑着、下刻重试，日志限频（`ParaCarrierTicker:246–273`）。`end()` 船没了直接落 `o.lastWorld`，日志写的就是实际行为。证据：`pa1-board-reload-server.txt` 3 人 `sat back`；`pa1-board-reloadfull-server.txt` 3 人 `nearest entry's station`；`pa1-board-unload.txt` `BACK … troopers 6 … duplicate UUIDs 0`（后面“FAR AGAIN troopers 0”是再次走远、全员随飞机卸载，计 0 属正常；该行 CAP 文字写成“回来 8 秒后”是标签写错，不影响结论）。验收 9 改判**完成（容器已验）**。
- R4 ✓ 日志全部改成 `.txt` 入库（main / delete / steal / limits / save / reload / reloadfull / unload / taxi / taxiout，驱动日志 + 服务端日志）；编译命令与末几行在 `pa1-container-compile.txt`。验收 4 改判**完成**（整模组编译仍归 Grok），验收 11 除 T-5 不掉落（运行待验）外完成。
- L1 ✓ `ParaRules.stationGround` 纯函数 + 6 条用例 + 3 条变异；下机落点过 `CrewSeats.stand`（|Δy| ≤ 2.1）。
- 新发现（低，不阻合，可留 PA-2）：
  - L4 R2 等待期间，伞兵停在**机身外**的外站点上（船坞坐标），飞机若真起飞，他会挂在门外随机飞行（不掉、骑载体期间环境伤害免疫）。观感问题，PA-2 处理飞行中下机 / 跳伞时一并定：要么退回最近的舱内格，要么坐回原座。
  - L5 `orphan → toStation` 不查船速：读档后船在飞、空运兵座又已满时，会把人放到空中的外站点。触发条件很窄（飞行中存档 + 读档后座位被占满），同样留 PA-2。
