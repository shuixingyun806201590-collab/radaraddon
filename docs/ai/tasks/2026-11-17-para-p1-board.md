# PA-1 伞兵兵种 + 运兵座 + 自己上飞机：机身外真走、机身内载体走（过门 / 上梯 / 到座位），指令刷人与登机

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：草稿（待 Fable 审卡；基线等 P1、PC-7 合入整合线后写死）
- 来源：策划卡 [PL-021](../plans/PL-021-paratrooper-npc-20261117.md)（7.0–7.4 已拍板：D-A2 另做兵种、D-A5 全用指令、D-A6 外观自己画、D-A7 无玩家上限、D-A11 走不进不上机只提示、D-A12 机舱内载体 + 走路动画）；小样 [PA-0](2026-11-17-para-p0-spike.md)、技术卡 [TK-019](../../../工作经验/tech/TK-019-npc-walk-on-vs-hull.md)
- 执行：CREW 会话（Claude Opus 5.5 / 高）；允许替代：无
- 准入：推送 GitHub ✅；TK-017 容器真 Forge 47.2.0 + VS 2.3.0-beta.10 + Create 0.5.1.j ✅（测试模组）；整模组编译 ❌ → Grok
- 审查：Fable 子会话（审卡 + 审代码，B 档：新实体 / 新方块 / 船坞坐标 / 每刻逻辑）
- 基线：`integrate-20261014` 上 P1（`feat/crew-p1-npc@a36f28682`）与 PC-7（`feat/pc7-npc-parachute@a9f981ad9`）都合入后的提交（**开工前写死**）｜分支名：`feat/para-p1-board`
- 部署：本卡不部署；合线后由 Grok 构建部署
- 相关技术卡：TK-019（主，不变量 1–7）、TK-018（乘员不变量 0–17）、TK-004（船坞 / 世界坐标）、TK-017（容器）
- 不许碰：`parachute/*`（PC-7 归 CR-1，只调用其公开接口）；`crew/*` 已合入的类不改语义（唯一允许：`CrewContent:66` 追加 `TROOP_SEAT`，见 3.1）；VS 物理线程类；已有 Registry ID / NBT / SavedData；主通道 `RadarAddonNetwork`；`vehicle/ladder/*`（登机梯只读其几何纯类）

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
- 登机梯：`vehicle/ladder/BoardingLadderEntity`（世界里的实体）、几何纯类 `BoardingLadderGeometry`（`MIN_H = 1, MAX_H = 3`（:16）；每级升高 `RISE0 + (h-1)/8` ≤ 0.3125（:20、:39））；部件经 `MixinLevelLadderParts` 进 `getEntities`。容器测试模组不带登机梯（PA-0 S5 未测）。

## 3 设计（定死）
### 3.1 新增（全部顶层类，包 `com.yourname.radaraddon.para`；客户端在 `para.client`）
- `ParaRules`（纯）：常量与小判定（单次刷人上限 16、全服存活上限 64、登机时限、载体速度 0.15 格/刻、爬梯 0.1 格/刻、入口外站点距离）。
- `ShipCells`（纯）：机身格快照（`#` 实心、`D` 门、`L` 梯、`.` 不碰撞、缺省 = 空气），由 MC 侧从**已加载**的船坞方块填入。
- `ShipRoute`（纯）：在 `ShipCells` 上 A*：可站格（自己与上一格不实心、下一格实心或本格是梯）；水平 4 邻、上下一格台阶；梯格可竖直走；门格可走（经过时要开）。输出格序列 + 每段的动作（走 / 台阶 / 爬梯 / 过门）。
- `ShipEntries`（纯，由 `ShipExitFinder` 原型转正并改名为“入口”）：入口 = 机舱内可站格，其水平邻格在机身外，且（地面）邻格下方 1 格内有地面或登机梯平台；返回入口格与外侧站点（船本地）。PA-2 用同一类的“出口”判法。
- `ParatrooperEntity extends PathfinderMob`（`radaraddon:paratrooper`，新 ID）：保存 `ParaOwner`（下指令的玩家 UUID）、`ParaState`（IDLE / FOLLOW / BOARDING / SEATED，可选键）；出生时胸甲栏放 T-5（`parachute` 物品，**不掉落**，R16）；目标：跟随主人、登机 / 下机目标；坐着时环境伤害免疫与 P1 相同（`CrewRules.immuneWhileSeated`）。
- `ParaCarrierEntity`（`radaraddon:para_carrier`，新 ID）：不可见、无碰撞、不存档（`shouldBeSaved=false`），只在船坞坐标存在；每刻由 `ParaCarrierTicker`（服务端刻 END）沿路线 `setPos`；乘客 = 一名伞兵；把“当前动作”（走 / 爬梯 / 站）写进实体同步数据给客户端。读档 / 区块卸载丢载体时：乘客按 3.2-5 回落。
- `ParaBoarding`（MC 胶水）：选飞机、分座（`CrewSeatAssign`，运兵座角色 `ROLE_OTHER`）、两段登机（世界真走 → 载体）、开门、下机、失败提示。
- `ParaCommands`：`/radar_para spawn <n>`、`board`、`unboard`、`status`、`clear`（权限 2）。
- `ParaContent`：注册 `paratrooper`、`para_carrier`、方块 `troop_seat`（= `new CrewSeatBlock(ROLE_OTHER)` 的新实例 + 新长椅模型；方块实体沿用 `crew_seat` 类型：P1 的 `SEAT_BE = BlockEntityType.Builder.of(CrewSeatBlockEntity::new, SEAT_DRIVER, SEAT_GUNNER, SEAT_COMMANDER)`（`CrewContent:66`）有效方块表是写死的，不在表里的方块放不下方块实体 → 在这一行**追加** `TROOP_SEAT` 实参（ID 不变；`TROOP_SEAT` 须在建 BE 之前注册，即同一 `BLOCKS` 注册回调里先建好；这是对 `crew/*` 唯一允许的改动）。
- `para.client.ParatrooperModel`（人形骨架 + 钢盔 / 网罩 / 口袋 / 绑腿，128x64 自画贴图，脚本 `tools/ai/para/gen_paratrooper_texture.py`）、`ParatrooperRenderer`（村民头层沿用 `CrewVillagerHeadLayer` 的做法、`T5PackHumanoidLayer`、骑 `ParaCarrierEntity` 时按载体动作播放走路 / 爬梯，不用骑乘坐姿）、`ParaCarrierRenderer`（不画）。
### 3.2 数据流（服务端主线程）
1. `board`：在玩家周围 64 格找有空运兵座的船（`VsPhysics.shipAt` + 船坞框内的 `CrewSeatBlockEntity`，只读已加载）；按 `CrewSeatAssign` 分座；每名伞兵一张登机单（内存，不存档）。
2. 世界段：按 `ShipEntries` 找该座位最近的入口外站点（船本地 → 世界，**刻 END 用当前变换**）；原版寻路走过去（精度 0，`createPath(格, 0)`，P1 经验）；到站点 ≤ 1.0 格。机身在途中移动（> 1 m/s）→ 等待。登机梯：外站点在梯脚，世界段走到梯脚后**沿梯中线逐点真走**（世界坐标，踏板每级 ≤ 0.32）到平台，再进入入口格。
3. 机身段：在入口格（船坞坐标）生成载体，伞兵 `startRiding(载体)`；载体按 `ShipRoute` 逐格移动；到门格前 1 格开门（船坞坐标 `setOpen`），过后不关（PA-1 先不关门）；到梯格按爬梯速度竖直移动；到座位格：伞兵下载体，`CrewSeats.sit`，载体丢弃。
4. 失败（D-A11）：找不到有空座的船 / 没有入口 / 路线无解 / 世界段 30 s 未到 → 不上机，聊天提示原因（“没有可走的门”“第 N 段走不通”），伞兵回待命。
5. `unboard`：起身 → 原地生成载体 → 路线到最近入口 → 入口格下载体，`teleportTo` 外站点（世界）→ 待命。飞行中（船速 > 1 m/s）拒绝 `unboard`（跳伞归 PA-2）。
6. 载体或乘客异常（载体被删、乘客死亡、区块卸载）：载体丢弃；活着的乘客若在机舱内 → 就近坐回空运兵座，没有就站到入口外；在世界里 → 原地待命。
### 3.3 存档 / 网络
- 新 Registry ID（只追加）：实体 `paratrooper`、`para_carrier`；方块 / 物品 `troop_seat`（必要时方块实体 `troop_seat`）。
- 新 NBT 键（只追加、可选）：伞兵 `ParaOwner`、`ParaState`。载体不存档。无 SavedData。
- 网络：不加包；载体动作走原版实体同步数据（`SynchedEntityData` 一个 byte）。
### 3.4 实现顺序（先小样）
1. 纯类 `ShipCells` / `ShipRoute` / `ShipEntries` / `ParaRules` + 离线测试 + 变异。
2. 容器小样：载体在地面机身里带一名伞兵走“入口 → 过门 → 上梯 → 座位”，客户端探针（PA-0 G2 口径）看是否始终画在机舱里、动作对不对；不过就停手改卡。
3. 实体、方块、指令、渲染、模型；容器全流程场景；截图。
### 3.5 明确不做
跳伞（PA-2）、空投区、跳伞灯、挂钩、落地集合（PA-3）；伞兵作战；关门；铁门 / 需红石的门（当墙，提示）；别的模组的门（当墙）；登机梯自动摆放；多人共用一架飞机的抢座以外的协调；招募与名册（D-A7）。

## 4 验收（不许删改）
1. 纯类离线测试 `tools/ai/para/test_para_route.py`（javac 编生产纯类）：`ShipRoute` 在 PA-0 真机身快照 `hull-ground.txt` 上从机尾门、侧门、梯底到各指定格都有路，过门 / 台阶 / 爬梯动作标对；墙、窗、机腹洞、舱顶不可走；`ShipEntries` 找到机尾门与侧门、窗不是入口。全过并贴通过数。
2. 变异：至少 6 个关键变异各被测试抓住（例：门当墙、梯不能竖走、台阶高 2 也能上、舱顶可走、入口不要求外侧地面、A* 允许穿墙对角）。
3. 回归：至少 1 条测试在去掉对应判断的旧版本上失败（演示输出）。
4. 容器编译（真 Forge/VS/Create 类路径）贴命令与末几行；`src/main` 整模组编译由 Grok 在合线前做（整合卡记录）。
5. 容器场景（脚本驱动、逐秒日志 + 截图）：停在地面的飞机（机舱带 6 个运兵座、一个转角、一扇原版门、一段梯子到上层）→ `spawn 6` → `board` → 6 人都坐下（各自用时、走过的段落）；客户端探针：机身段每帧伞兵画在机舱内（画到机舱外的帧数 = 0）。
6. 同场景：入口被方块堵死 → 不上机、聊天提示；`unboard` → 6 人都站到机外。
7. 坐在运兵座上的伞兵：座位方块设空气 → 该伞兵死；装成船 / 删船 → 不死（P1 机制，抽 1 例）。
8. 飞机慢速滑行（≤ 3 m/s）中 `board`：世界段等待，机身段载体照常；伞兵不掉出机舱。
9. 存档退出再进：坐着的仍坐着；登机途中的（载体上的）按 3.2-6 回落，不悬空、不进船坞坐标。
10. 不改已有 Registry ID / NBT / SavedData / 通道；`parachute/*` 零改动（`git diff` 证明）。
- 游戏内检查项（交整合卡，用户整合包运行待验）：登机梯实体上机（容器无登机梯）；别的模组的门；TAOV 飞机机身；多人各自刷的伞兵互不抢座。

## 5 自检（交付前逐条勾）
- [ ] 已推送，提交号：
- [ ] 纯类测试 + 变异通过数；回归在旧代码上失败（贴输出）
- [ ] 容器编译与场景日志、截图路径
- [ ] 无吞异常；新增静态状态（登机单、载体表）停服 / 换档清理
- [ ] 新增 ID / 键清单；协议未改；`parachute/*` 未改
- [ ] `git merge-tree --write-tree origin/integrate-* HEAD` 冲突列表
- [ ] TK-019 不变量 1–7、TK-018 相关不变量逐条对照

## 6 结果（执行者填）

## 7 风险与未知
- 载体乘客的走路动作要在渲染器里由载体同步数据驱动；原版骑乘会把腿摆成坐姿，需在 `setupAnim` 前覆盖 `riding`（不影响 PC-7 的悬挂姿势：挂伞时不骑载体）。
- `troop_seat` 复用 P1 方块实体类型需改 `CrewContent:66` 一行（已定，见 3.1）；若合线后 P1 改了注册结构，按基线重定位。
- 登机梯段在容器里测不了，靠几何纯类与游戏内检查；如用户包里梯台与机门之间有空隙，世界段的“进入入口格”可能卡住。
- 飞行中的载体移动已由 PA-0 证（c 车道 16 格）；本卡只在地面 / 慢速用，飞行段在 PA-2 复用。

## 8 审查结论（审查者填）
