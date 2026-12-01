# TK-018 车组控制（陆战）：玩家坐任一座位，经 NPC 乘员操作驾驶 / 炮手 / 车长

## 2026-12-02：本车在途目录（协议23）
- U → 在途弹药：原 live index 与真实来源/代次核验，六项分页、总量不限；准确 UUID 进入原跟随，逻辑表示切换继续解析。观察不授予线控，原个人 MITL 保留。
- 请求/位姿/停止关联世界、船号、请求号与 UUID；回收/删船持久退休代次，防同号继承旧弹。真实席位、离座/换世界/死亡/掉线和旧包隔离见[来源与视角经验](../lessons/2026-12-02-crew-roster.md)。crew新增24 C2S、25..27 S2C，原主通道不变。
- 源码、图形调用和离线边界检查已做；构建、真实 codec/NBT 与最终证据见[平台卡](../../docs/ai/tasks/2026-12-01-vehicle-combat-platform.md)。仅 GitHub，未部署，实机与独立审查待验，整个平台仍 active。

## 2026-12-01：选中导弹飞行模式（协议 15）
- `U → 武器操作 → 飞行模式` 提供 AUTO/LOW/HIGH/SAM/ALBM，读服务器确认值，换武器/离车关闭。16=C2S/17=S2C，能力 bit32；不增主通道。真实座位/职位、本车/本维度、武器 epoch、操作者和每刻频率复核，已接受发射期间拒绝改模式，组仅首件。
- 模式是当前制导段的可选 `CrewFlightProfile`，缺键/非法值默认 AUTO；回到 AUTO 删除键。与 GPS 共用 world 或 block/actor 快照保存，禁止局部 BE 写世界。显式 LOW/HIGH/ALBM 缺 GPS 不发；SAM 仅雷达模块且须本车新鲜锁定，不能用旧 GPS 顶替。
- 复用原 `stampPlan` 和实体飞行，保留导引硬件/激光频道；激光捕获后仍由原机制接管。ALBM 沿用原离机后点火，用于空投。离线源码事务/包/权限通过不代表实机 UI、VS、联机和飞行已验；构建与证据以[平台卡](../../docs/ai/tasks/2026-12-01-vehicle-combat-platform.md)为准。

## 2026-12-01：原尺寸拼接导弹（历史协议 14）
- 车体、炮塔/高低机、原 CBC/TEL 发射车按实际发动机位置列独立弹体，保留真实燃料/战斗部/导引。纯导弹架不走 CBC 炮弹装填；所选弹体失效不换成第一枚。生成接受后才清选中布局，局部 ZERO 也是正常弹段。
- 移动结构 GPS 改制导段 persistent data + block/actor 快照，服务端确认；世界原点用显式标记。车组原雷达新鲜锁定可交原 SAM 剖面；该阶段界面仅 AUTO/GPS、SAM，模式页面在协议15补齐。
- CBC/TEL 仍用原伺服，按选中弹轴修正静置基准偏差；原玩家/TAOV 优先、持有期间旧红石/FCR 让出。原因16=燃料未满，crew14，包 id 0..15 不变。详见[平台卡](../../docs/ai/tasks/2026-12-01-vehicle-combat-platform.md)及[地址/库存经验](../lessons/quad-moving-inventory.md)。源码专项通过，实机和独立审查未运行，仅 GitHub。

## 2026-12-01：四联装与逐武器 GPS（历史协议 13）
- 四联装原在 `188fd19e5` 功能分支，提取功能差异进入平台；不回退当前整合线或合旧 HSE 祖先。四条实际槽位独立发现，空发动机框保留地址；GPS、燃料、装药和弹头归真实段件，无影子弹库。
- 固定车体和炮塔/高低机共享原组装发射事务；后者复用座圈租约与伺服，出生点读实际源姿态。生成失败不扣件。BE 局部坐标、block/actor NBT 与客户端库存更新见[四联装经验](../lessons/quad-moving-inventory.md)。
- `U → 武器操作 → GPS` 写当前实际弹位，组仅首件；完整 GPS 段才支持，世界原点是合法显式目标。14=C2S/15=S2C，GPS 能力 bit16，原因14/15表示缺目标/拼接不完整。校验存活、实体与物理座位职位、本车/本维度、当前武器编号、占用者、战役和每刻频率。屏幕显示服务端确认值。
- `quad` 独立协议1仅 S2C 构件库存；主通道不追加。仅 GitHub，游戏、多人、存档/蓝图镜像与绕轴旋转、实际弹翼动画仍待验，完整平台 active。最终候选与验证见[平台卡](../../docs/ai/tasks/2026-12-01-vehicle-combat-platform.md)。
- 源码 `256ea6632`，候选 `C07F9BC2`；clean reobf/seal、9388生产数据、1308构件/26后端/31服务边界及7反例、原回归通过。[证据](../../docs/ai/evidence/crew-quad-20261201/validation.json)，执行者自查；NOT DEPLOYED，实机与独立审查 NOT RUN。

## 2026-12-01：车组实体雷达（历史协议 12）
- `CrewRadar` 用已装炮塔的真实天线、馈源、碟面，经 `ScanContext.forEcs` / `SensorScanOps.vehicleFrame` 走原 RF/遮挡/杂波/干扰查询；选目标不能直接读任意船号位置。多天线逐个选用，已绑定控制台的天线不抢占；目标分页不限制总量。
- 世界回波点先过天线 `headingToward` 再给 `commandStare`：后者吃炮塔/船坞局部角，直接 atan2 世界方向会在车体/炮塔转向后偏离。查询始终用 `viewVectorWorld` 的实际波束；转向命令不能把查询波束瞬移到目标。
- 搜索选中、STT 建立、稳定锁定、回波失联分开；锁需连续 20 游戏刻有效回波，发射鲜度 4 刻，显示保留 120 刻。`crew` 12/13 包只提交意图及回传有界目标页，校验真实座位方块/职位、本车/本维度、天线代数和共享修订；旧请求不能改新传感器。
- Fleet 目录雷达防空/空空弹的原开盖序列保存随机会话身份、天线代数、锁代数、确切目标；出弹前重验，失锁取消且不扣弹。只比可重用的计数器不足以拒绝重启旧序列。IR/EO/ARM/激光/GPS 仍归原合同。射频源同时登记原 ARM/HOJ 索引，受干扰不能变成隐身发射机，关机/离车/换天线及时移除自己的条目。
- 11495 项真实生产记忆/许可/NBT/包/波束数学、服务/RF 桥显式世界边界台及原开盖台已覆盖；替身不证明实际 RF 内核、VS、机械伺服、实体或画面。构建、证据和未验项以[平台卡](../../docs/ai/tasks/2026-12-01-vehicle-combat-platform.md)为准，完整目标仍 active。
- 源码 `d3c0f6f5f`、封存候选 `E0B0A85B`，reobf/seal、43 服务边界及 3 反例、5766 开盖边界及 3 反例、原生产回归通过；[证据](../../docs/ai/evidence/crew-radar-20261201/validation.json)。仅 GitHub，未部署，实机和独立审查 NOT RUN。

## 2026-12-01：延迟发射回执与目录架（协议仍 11，无包变更）
- 发射架 `request()` 返回接受请求，可能尚在开盖；车组不能用它当实际出弹。`FleetLaunchTicket` 只在原 `spawn` 成功且弹位提交后确认，一次性消费；拒绝、取消、旧 BE 卸载不生成成功回执。普通单轨发射后会把自己换成空架，成功回执必须先于“原 BE 已移除”判定。
- 武器组在延迟请求期间不改轮射位置，也不尝试下一件；接受请求即消耗当前扳机，等待期间的新按键不隐藏排队。只有该次实弹确认才推进，失败留原序位；换绑定清回执引用，不给新武器补发。
- 普通 Create 构件与 CBC 挂架的 tick 不相同：目录架开盖需 movement actor，空挂架也要注册才能在组装中换装目录弹。保持 `renderAsNormalBlockEntity=true`，同一 BE/原生序列每刻仅推进一次，避免 CBC tick + actor 加倍。升级已有构件需重新组装 actor 清单。
- 本轮真实编译类 + 原方法/actor 边界台通过；世界/实体生成/变换边界是替身，实机仍待。详细范围和证据在[平台卡](../../docs/ai/tasks/2026-12-01-vehicle-combat-platform.md)。旧 Procedure 架、统一传感锁定和完整平台验收未完成。
- 源码 `56bbd6fc4`、封存候选 `C5D774DD`；2268 分组/回执、5709 原方法/actor 边界及 3 反例通过，[交付证据](../../docs/ai/evidence/crew-fleet-20261201/validation.json)。reobf/seal 过，仅 GitHub，NOT DEPLOYED。

## 2026-12-01：RCWS 与武器操作（历史协议 11）
- 轻/重 RCWS 与机炮吊舱走原 `fireGun`，重站导弹另列走 `fireHeat`；成功以实际扣弹为准，不能把 void 发射调用视为出弹。武器本体仍保存弹药/冷却，车组不生成备用弹。
- 炮和导弹共用物理轴，伺服每个 BE 每刻只走一次；转换遵循站自身世界/船/炮塔坐标。原站界面按真实 BE/菜单有效性优先；地面 AI、ECS 与 ACM 的写入口都要检查车组持有，不能只挡一个自动写入者。
- `U → 武器操作` 复用站自己的锁定/激光/稳定/近炸；组内仅操作首件。C2S 11 带武器 epoch，S2C 10 页带能力/状态；本车/职位/权限/同维度/旧编号/单动作位都须校验，不能通过操作包开火。模拟世界的真适配器和序列化验证不等于实机。
- 源码 `d69b481d2`、封存候选 `7BB4D223`，reobf/seal 和生产类回归通过；[交付证据](../../docs/ai/evidence/crew-rcws-20261201/validation.json)。仅 GitHub，未部署、实机待验；完整战车平台仍在推进。固定架的 void Procedure 包装返回 true 不构成真实出弹凭据，后续必须按武器族核实。

## 2026-12-01：持久武器配置（历史协议 10）
- 配置写入现有车组座位 `CrewArmament` schema 1；用座位朝向下的相对武器位置，不能保存船号/操作者/扳机队列来冒充车辆配置。每个已加载本车座位重定位一份；取最高 Revision，晚加载更新副本可接回，未知未来 schema 不覆盖。只读已存在 BE。
- 保存成员与可用成员必须分开：暂未加载/未组装不能删保存记录，空活动组不能回退开别的炮。同地址武器消失再出现，要更新实际绑定对象，不能只比较 id 列表。
- 多命名组/齐射/轮射沿用各武器真实发射入口；轮射只有实际成功一发后才推进。模式/成员/组名更新走组 id + Revision 校验，避免另一乘员的旧页面修改新组。界面输入期间必须停止瞄准/开火输入；关闭后重新扣扳机。
- Create 变换在加载旧 NBT、放置新 blockstate 后回调 BE；用保存的旧 Forward 和变换后的朝向换算引用。真实 Create 各轴旋转/镜像及 NbtIo 离线测试已过，仍不能替代 VS 蓝图复制、旋转/回池、保存重进及双人实机检查。完整记录见[平台卡](../../docs/ai/tasks/2026-12-01-vehicle-combat-platform.md)。
- 源码 `6106911dd`、候选 `4175C6EA`，reobf/seal 与生产类检查通过；[本阶段证据](../../docs/ai/evidence/crew-profile-20261201/validation.json)。仅 GitHub，未部署；原有协议 9 候选不可与本轮协议 10 混用。

## 2026-12-01：多武器入口（历史协议 9）
- `CrewWeaponInventory` 按真实武器地址绑定后端；不要让同车两门炮共享一个“最近炮塔”后端。分页仅限制每包 8 项，不能当作车辆武器上限。切换保留各炮实体的实弹/装填锁和独立缓存；重新组装更换炮实体时重建缓存。
- `CrewGunPacket/Status/AmmoSelect` 都携带 `weaponEpoch`。仅清除 pending trigger 不能挡住迟到的旧枪指令；切换同时释放旧轴/扳机、清旧意图与测距/指示，并拒绝旧编号。控制权、连发、弹药 HUD 是三个能力，不能共用旧 `C_RACK` 位判定。
- 同座圈多门炮的装弹机要匹配具体炮实体；座圈模式只服务原主炮。组内选弹只作用于首件成员，不能把首炮的库存/锁定结果套给其他炮。原有推弹锁仍从首次实际推弹持续到真实发射。
- HMG 及高低支架使用原弹链、满弹箱、射界/射速和 `BreadHmgFire`；车组持有时红石不再并行开火，手动操作员仍优先。闲置持有给装弹机/红石用 `crewOwnsMount`，炮镜争用仍用原 `crewHolds`。
- [战车平台卡](../../docs/ai/tasks/2026-12-01-vehicle-combat-platform.md)、[生产类/包检查证据](../../docs/ai/evidence/crew-weapons-20261201/validation.json)：源码 `995e2a5de`，封存候选 `1D918744`；编译/离线检查通过，游戏与独立审查未进行。分组目前仅会话内，RCWS/其余发射架/持久配置/完整雷达锁定尚未完成，整个平台不能记为完成。

## 2026-12-01：车组选弹入口（历史协议 7）
- `crew` 通道协议 **7**：新增 C2S 7 显式弹种，状态包增加可选弹能力与推弹锁定 bit 128。炮手/车长默认热栏键 1/2 选择现有 CBC AP/HE；客户端 START 消耗热栏点击，界面使用同步座位 `seatCell()`，不读取仅服务端绑定的 `seatPos()`。
- 服务端校验当前座位角色、实际船号、炮的持有权、真实库存；旧 R 同走此门。选弹不排队，开始实际推弹后拒绝到实弹发射；锁存在装弹机 BE NBT，不能由离座、完成周期或装配切换清除。取消推弹前周期仅退回托架，不提取/退还任何库存。
- CBC 炮膛 `READY→EMPTY` 也可能是手工取弹，不能作为解锁证据；沿用实际 projectile-shot 桥及车组开火确认。开放装弹机有明确车组选择后按指定类别找弹位，不再就近任取。
- 自动组装见 TK-022；[实现/检查记录](../../docs/ai/tasks/2026-12-01-crew-ammo-auto-turret.md)。编译与离线回归不等于游戏验收，当前未部署。

- 状态：P1（乘员 NPC）已实现，代码复查通过可合（`feat/crew-p1-npc`，[P1 卡](../../docs/ai/tasks/2026-11-17-crew-p1-npc.md)）；P2 驾驶已实现待审（[P2 卡](../../docs/ai/tasks/2026-11-17-crew-p2-drive.md)，接全部履带 / 轮胎 / 标准车轮）；指挥轮盘 [UI1](../../docs/ai/tasks/2026-11-17-crew-ui1-wheel.md)（`radaraddon:crew` 协议 1）；P3–P4 未开工｜首次：2026-11-17｜最近复发：—｜耗时：—
- 关键词：车组 乘员 crew 座位 选座 补位 驾驶员 炮手 车长 指示目标 炮手视角 WASD Shift 下车 NPC 乘员死亡 离座 GHPC 式 GroundDriveOverride GroundTurretPort 单写者
- 牵涉模块：`vehicle/wheel`（GroundDriveOverride、VsWheelInducer、WheelCommand、WheelVehicleSolver）、`ai/ground`（GroundPilots、GroundTurretMount、GroundMountServo、GroundTaovTurret、GroundShipReset、tac/GV-21 规则）、`ordnance/OrdinanceTelGunner`、`cannon/ScopeTaovBridge`、`compat/taov/TaovPilotAuthority`、`console/ConsoleSeat*`、`campaign/soldier`、`client/KeyBindings`、`rcws/`、`client/LaserPodClientController`、`client/MissileChaseCamController`
- 相关：[PL-020](../../docs/ai/plans/PL-020-crew-control-20261117.md)；[TK-010](TK-010-taov-tank-turret.md)、[TK-016](TK-016-vs-contraption-transition.md)、[TK-004](TK-004-campaign-seated-player-position.md)、[TK-007](TK-007-radar-console.md)（席位先例）、[TK-017](TK-017-real-game-test-in-container.md)；经验 [地面AI](../lessons/ground-ai.md)、[驾驶](../lessons/ground-ai-drive.md)、[履带](../lessons/tracks.md)、[巨履](../lessons/track-giant.md)、[车轮](../lessons/vs-wheels.md)、[GV-12 船号复用](../lessons/ground-reuse.md)、[GV-15 IFV](../lessons/ground-ifv.md)、[GV-21](../lessons/ground-wot-duel.md)/[并列](../lessons/ground-coax-suppress.md)/[排](../lessons/ground-team-play.md)、[网络](../lessons/network-capacity.md)、[运行边界](../lessons/runtime-boundaries.md)、[AIRC 真 VS](../lessons/airc-real-vs-run.md)

## 症状
新系统，暂无症状。本卡把“接到哪里、哪些坑已经踩过”一次写清，PL-020 每张任务卡第 2 段从这里抄不变量。

## 现状（源码事实，integrate-20261014@6894f4f5，CREW 会话 11-17 读）
1. **玩家没有键盘驾驶入口。** `vs2/VsWheelInducer.java:52` 注释“我们不做驾驶：没有座椅/油门输入”。玩家车轮/履带只吃 Create 转速（`WheelBlockEntityBase.driveRpm` ≈:420）+ 红石（`postControls` ≈:440 → `WheelControlBus` → `WheelControls(retract, brake, steer)`）；HUD 只有刹车/驻车/起落（主通道 `SetAirborneMode` 9/10/11）。`track` 通道（`TrackNetwork` 协议 7）只有修履带、视觉包，没有驾驶输入包。
2. **唯一的“程序驾驶”口是 `GroundDriveOverride`**（record：left/right 履带目标地速 m/s、brake、forward、comShip、tick、parking、steer；`steer` 为 NaN 表示履带）。由 `VsWheelInducer.setGroundDrive` 每拍写；`FRESH_TICKS = 2`（`GroundDriveOverride.java:30`），过期逐字段回落 Create/红石。AI 写入链：`GroundPilots.post(shipId, GroundDriveIntent)` → `GroundPilots.coreTick`（`ground_ai_core` 方块实体 tick）→ `GroundDriver.step` → `setGroundDrive`。`TrackGearbox` 自动档在物理线程，无外部输入。
3. **`WheelCommand.AI_DRIVE = 64`**：`GroundDriveOverride` 给 AI 覆盖命令带上，`WheelVehicleSolver` 见到就不走 RB-1 反转刹车（用户 11-14 定“AI 车不走 RB-1，玩家照旧”）。
4. **炮塔口**：`ai/ground/gun/GroundTurretMount implements GroundTurretPort`：`command(yawLocal, pitchLocal, slewDps, urgent)`、`fire()`（要求 `bore()==BORE_READY`）、`insert(cartridge, he)`。CBC 炮座走 `GroundMountServo`（TAOV 控制律 `clamp(-100·err/20, ±100)`，见 TK-010 不变量）；`ordinance_tel` 走 `taov$setYaw/Pitch`。舰炮同类 `ai/ship/ShipGunAccess.lay/fire`。
5. **炮塔没有 AI/玩家租约。** 现有只有：`compat/taov/TaovPilotAuthority`（飞行/舵的“一船一持杆者”，键 `world|shipId`，`LEASE_TICKS = 100`，不管炮塔）、`cannon/ScopeTaovBridge`（玩家用炮镜认领 TAOV 炮座，`shouldSkipScheduleAim` 让 TAOV 控制器停瞄）、`console/ConsolePartLease`。GV-15 武器站仲裁只有“玩家开了界面 AI 就让”。
6. **座位**：`OrdinanceTelGunner.gunner` 只认 `ServerPlayer` 乘客（:119/:125），NPC 坐上去不算炮手；`bread/entity/Seat2Entity extends PathfinderMob`（存档）；`console/ConsoleSeatEntity`（`Entity`、无敌、不存档、有人坐才存在，D5 先例：Shift 下席、视角限幅）。全仓没有“座位职能”概念；`ai/ground/GroundTacCrew` 是抽象车组（血量 = TAOV 质量线余量、挨打、抢修、放烟），不是实体。
7. **NPC 步兵** `campaign/soldier/SiegeSoldier extends PathfinderMob`（`radaraddon:siege_soldier`，20 血，`shouldBeSaved=false`，`tick` 里 `!SiegeInfantry.wanted` 就 discard，打同类无效），没覆盖骑乘方法。**不能直接当乘员**：攻城结束即消失、不存档；可复用的是模型/渲染与 `SoldierKind` 之外的美术。
8. **视角接管**有两种已用做法：Forge `ViewportEvent.ComputeCameraAngles`（RCWS 画面 `RcwsFeedCapture:185`）；本地相机实体 + `mc.setCameraEntity`（光电吊舱 `LaserPodClientController` ≈:725、武器视角 `MissileChaseCamController` ≈:728）。
9. **网络**：主通道 `RadarAddonNetwork` 协议 377、约 251 次 `registerMessage`（逼近 256 低 8 位上限，见网络经验）；全仓 28 个 SimpleChannel。按键 `client/KeyBindings` 40 个 + 各模块自有键类（`RcwsKeys` WASD/F 锁定/N 热像、`ConsoleSeatClient` Z）。
10. **船上坐标**：VS 把座椅乘客放在船坞坐标（TK-004）；玩家世界位置只能经 `CampaignIntel.playerPos` / `VsPhysics.pointToWorld` 换算并过 `inWorld`。找玩家所在船：`CampaignPlayerShip.resolve`。

11. **TAOV 自带乘员 NPC**（反编译 0.7.21，研究分支）：`taov_core:crew` = `BaseCrewNpc`（存档、有职业/等级/饱食，会受伤死亡）；招募站扣绿宝石招；`NPCToolItem` 选中 UUID 存物品 NBT `SelectedNPCs`，右键 Create `SeatBlock` 瞬移坐上；TAOV 设施只认 `instanceof BaseCrewNpc` + 职业。用户 11-17 选「自己的乘员 + 兼容 TAOV」。

## 不变量（违反 = 审查阻断）
**状态归属**
0. （用户 11-17 定）乘员是真实实体，只用于判死亡与沉浸感；驾驶/瞄准/开火是虚拟计算，**不得**让实体的 AI、寻路、手部动作、视线参与；实体死 = 该职能乘员死，存活只认实体，不另记一份血量。
1. 车上的车组配置（座位表、座位预约、开火权限）存在**车上方块实体的 NBT**（座位 BE 或以后的车组核心 BE，新增可选键）；玩家自己的乘员名册（跟人走、不跟车）可存新 SavedData；两者都不挂在 VS 船号上；凡运行期按船号缓存的东西必须在 `GroundShipReset.pooled`（TAOV 回池 RETURN）与删船时清掉，新车先删同号旧条目（GV-12、TK-016 #8）。
2. 不改已有 Registry ID / NBT / SavedData；新方块、新实体、新键只追加；旧档读入缺键 = 默认空车组。
3. 跨 tick 的锁/租约（座位占用、职能租约）有超时或持久化的释放路径：停服、换档、卸区块、船被删、船回池、玩家掉线/死亡都要能放（TK-016 #8f）。
4. 乘员实体存档；读档/区块加载后名册与实体按 UUID 对账：名册有、实体确认已死或不存在 → 该座空；不得凭名册“复活”出第二个实体。
4b. 职能层只发通用意图（纵向量、转向量、刹车、瞄准角、开火）；履带后端负责翻成 `GroundDriveOverride`。职能层不 import 履带类，给步行机/飞行载具留后端口（用户 11-17）。
4c. （用户 D5）座位方块没了 → 坐在上面的乘员死；**不做**按距离转伤。判“没了”不得用 `onRemove`/`isMoving`（VS 建船清原格不带 64 标志，见[多格方块](../lessons/multiblock-cube-moves.md)）：座位有持久 id 随 BE 搬走，座椅实体按 id 找新位置（世界距离 ≤ 3 m），三态（在 / 不在 / 未加载）判定，连续失联才判死；Create 搬运（`isMoving=true`）下座不死。船被删（VS deleteShip 钩子或兜底轮询）→ 乘员下车不死，放回世界的同 id 座位就跟过去（用户 11-17 定：下车不死）。
4e. 坐着的乘员免疫环境伤害（窒息、挤压、摔落），否则装甲下坐着会窒息而死。

4d. TAOV 桥接只在 `ModList.isLoaded("taov_core")` 时安装，且只有一个类 import TAOV；不写 TAOV Mixin、不写 TAOV 实体 NBT / `workPos`；`isWorking` 只有一个例外：把 TAOV 乘员调上我们的座位时，照 TAOV 工具（`NPCToolItem:128`、:140-142）置 `isWorking=false`、调 `getUp`；TAOV NPC 工具对 Create 座椅、床、地面的原有用法不得受影响。

**单写者**
5. 每条船的动力命令只有一个写者：车组驾驶员、`GroundPilots`（AI 核心）、Create/红石三者按明确优先级仲裁，同一 tick 不得两方都 `setGroundDrive`（GV-12 反例：两个 AI 开一辆车）。
6. 每门炮的方位/俯仰/开火只有一个写者：车组炮手、`GroundTurretMount` AI、`ScopeTaovBridge` 玩家炮镜、TAOV 控制器之间仲裁；玩家亲手操作永远优先于 NPC 自动交战。（CREW-P3，用户 11-18：玩家坐炮手座可从**玩家放的 AI 核心车**的 AI 手里接管炮，AI 经 `GroundGunHold` 租约停写；战役单位一律不接管；TAOV 炮控器不接管；驾驶位仍让位 AI 核心。）
7. 动力命令每拍写（`FRESH_TICKS=2`）；输入中断（掉包、玩家离座、驾驶员死）时**显式驻车/松油门**，不能靠过期回落到 Create/红石让车继续跑。
8. 玩家经驾驶员 NPC 开车的命令**不带** `AI_DRIVE`（吃 RB-1，同玩家自己的车；P2 按 PL-020 Q4b 建议定，`GroundDriveOverride.manual()`；GV 台架 `crewManualRb1` + 2 条变异守住）。

**物理 / 坐标**
9. 施力、查船只走 `VsPhysics`；车组不直接施力，只写 `GroundDriveOverride`（再由 `WheelVehicleSolver` 出力）。
10. 座位、玩家、炮口、指示目标点参与距离/射线前一律换成世界坐标并过 `inWorld`（TK-004）；不拿船坞坐标与世界坐标比距离（R0 / TK-001 同类）。
11. 炮座驱动只按 TAOV 控制律（TK-010 不变量）；俯仰限位按车体 + 炮座实际算，判断“打不打得着”必须含俯仰限位（GV-21）。
12. 扫描本车座位/炮塔/弹药只读已加载区块与已有方块实体（`LoadedBlocks`、`ExistingBlockEntities`），不用 `getBlockEntity` 探测、不同步加载。
13. CBC/TAOV 自己的炮弹不 pin/discard “修坐标”；开火只走 CBC/TAOV 原入口（`fireShot` / `taov$fire`），以扣弹为发出凭据（GV-15）。

**客户端 / 网络**
14. 车组包走新独立通道（暂名 `radaraddon:crew`，协议从 1 起）；主通道不加包、不升协议。客户端包只带意图（键位状态、视角角度、目标点/目标 id、seq），服务端校验：在座、在本车、所有权、有限值、距离。
15. 事件、Screen、tick、渲染、网络字段用到的类型全部顶层类；客户端类不进专用服路径；FakeLevel 先 `isLiveMinecraftLevel()`；世界渲染用自有 buffer。
16. 新按键走 `KeyMapping` 可改键；与原版潜行/下车（Shift）的冲突必须有明确方案（澄清 Q6），不得悄悄吞掉原版下车导致玩家下不了车（要有兜底：死亡、离车、命令）。
17. AI 感知公平（BOUNDARIES PL-004）：NPC 炮手自动交战的“发现目标”不得读服务端全知表；只用车长指示或与 GV-14 同款视线/发现时间规则；武器弹药以车上实物为准，不凭空生成。
18. 炮塔上的乘员座走 TURRET 的 `radaraddon:turret_live`（TK-022）：激活时座位留在原格当真方块；座位实体与乘员每刻两端过 `TurretFrames.point / direction` 跟转；`blockWorld` 也过它；方块激活时无形状、`carried` 态不画（替身画）。不得把座位放进构件（会触发“被构件带走 → 下车”）（用户 11-18）。
19. 放下乘员的点必须在车体世界框外（加半个身宽）且可站；按命令下车找不到这样的点就留在座上，不用“座位处起身”兜底（VS 会把与车体重叠的身体顶出，可能顶进地里）。下车着地后 40 刻内查身体是否在实心方块里，在就抬到上方可站处并记 `was in the ground after '<路径>'`（用户 11-18 掉地根因未复现，见日志定位）。
20. 路线的一格上台阶若离脚下实际高差 > 1.0 m（车体悬在地面上方），改走搬运爬（CLIMB 关键帧），上限 2.5 m、水平 ≤ 1.6 m；更高仍是跳，失败就重规划，不穿墙（用户 11-18）。
21. 炮塔上的炮（用户 11-18）：车组视点自动取“炮管伸出炮塔处”——沿炮膛从炮闩走向炮口，取最后一个炮塔格之后、抬 0.75 前 0.3 且周围 0.3 无炮塔格的点（`crew/backend/TurretEyeRules` 纯类 + `TurretEye`，服务端 `sightLocal` 与客户端相机同一走法）；炮塔上现代炮镜的 CamSide / CamFwd 不再生效；T0 挂件目镜不碰炮塔格时保留。CBC 炮座不变。

## 无效试法 / 已知坑（不得重复）
- 用 `VsPhysics.mass` / `VSCompat.getShipMass` 读质量（VS 2.3 恒 100000，TK-010）——车组若要碰 TAOV 血条/质量线，只用 `inertiaMass`。
- 只把状态挂在 TAOV 船号上：船号回池复用，新车继承旧状态（GV-12：出生 6 ms 放烟、两个 AI 开一辆车）。
- 用墙钟判车轮过期（TK-010 #4）；卡顿时整车断开弹跳。车组输入超时用游戏刻。
- NPC 坐 Create 座椅指望 `OrdinanceTelGunner` 认它当炮手：它只认 `ServerPlayer`。
- 直接拿 `SiegeSoldier` 当乘员：攻城结束 discard、不存档。
- 在 `onRemove` 里判 `isMoving` 区分 VS 搬运和被拆：VS 不置该标志（CREW-P1 r2 审卡阻断，经验库早有记录）。
- 指望原版寻路在 VS 车体上走到座位：VS 的 `WalkNodeEvaluatorMixin` 会读船格类型（`aiOnShips`），但 PA-0 实测在**停放的机身**上路径不可达、不落在机身上（开）或直穿机身卡死（关）；直线机舱飞行中反而能走（[TK-019](TK-019-npc-walk-on-vs-hull.md) 已证 2）。登车两段式（世界里走到车旁 → 脚本入座）仍成立；机舱里走用自己的船上路线。
- 武器站（RCWS）瞄准 `aimWorld` 瞬间到位，AI 要自己限速（GV-15）；炮塔朝向同步要发给附近玩家，不只开界面的人（GV-19）。
- 判“目标消失=击毁”时没排除“自己挡住视线”（GV-21）；炮线 2 m 采样跨过路缘（改 0.5 m、起点用真实炮口）。
- 只用假船验证：与 VS 混入、同步时序、物理有关的问题只有真 VS 才出现（AIRC 真 VS）；座位/乘客/视角这一类须进 TK-017 容器真客户端跑。

- （CREW-P1 容器真 VS 11-17）VS `deleteShip` 后船坞区块一两刻内卸载，船坞里的座椅实体连乘员随区块存盘离开世界：靠实体自己 tick、靠服务器 tick 每 20 t 或每刻轮询“船还在不在”都抓不住（同代码 0/4–4/4 不定）。删船必须在删除当下同步处理（PL-020 P1 卡 3.3b）。
- （同上）`deleteShip` 不清船坞方块：只看“脚下方块还在”会让乘员永远留在已删船的船坞里。
- （同上）座椅实体不注册客户端渲染器 → 客户端第一帧 NPE 崩溃。

- （同上）Forge `onRemovedFromWorld` 在区块停止追踪时也会调，实体并未移除：按它做反登记会在最需要检查时丢掉实体。登记表只在 `isRemoved()` 时清。
- （同上）删船只能在删除当下同步处理（`MixinVsServerDeleteShip` → `VsPhysics.shipDeleting`），轮询仅作兜底并打 WARN。

- （CREW-P2 11-17）玩家输入不用新包：原版客户端坐在载具上每刻发乘客输入包，服务端 `xxa / zza` 公开、`jumping` 私有（SRG `f_20899_`，官方→SRG 表核对）。测试台用 `KeyMapping.setDown` 按真键位可复现全链。

- （CREW-P2 GV 台架 11-17）给履带两侧都高于实际车速的目标 = 两侧都满力、车不转；无油门目标 0 履带不会自己减速。车组映射已按实际车速限领先、松油门轻刹（`CrewDriveRules.TURN_LEAD / COAST_BRAKE`）；以后改映射先跑 `test_ground_ai.py` 的 `crew_tank / crew_car`。

- 炮塔上的现代炮镜只给车组用（坐车组座位轻按 Shift）；单人进镜只操 CBC 炮座，绑在炮塔耳轴上的会被拒绝并提示（用户 11-18，已知限制）。

## 回归保护
- 统一HUD只显示原生事实，bit64待发不算出弹；主件弹药/膛内锁与组就绪分开，缓存绑定世界/epoch/心跳。[HUD状态与布局](../lessons/2026-12-02-crew-hud.md)，crew22，离线图形调用/真实codec，实机待验。
- 在途镜头与挂架会话分别回收，普通输入让出，服务端只认可同世界新鲜跟飞会话；票清理限定原世界。[在途视角与世界归属](../lessons/2026-12-02-crew-flight.md)，crew21，离线已验/实机待验。
- 武器组独立 IR/ARM 必须绑定实际接管 backend；首件HUD与逐件页分开，native预算按真实观测年龄调度。[组内成员与公平观测](../lessons/2026-12-02-crew-members.md)，crew20，4件有界分页但总数不限，实机待验。
- 反辐射只观测已加载辐射源，静默冻结已测点；pending 保存确切 UUID/来源，两个 Join 门防邻近偷锁。[第十四阶段反辐射交接](../lessons/2026-12-02-crew-arm.md)，crew19/VarInt，离线已验、实机待验。
- 红外操作复用原捕获，每发/每世界会话隔离；原生 Join 限本次确切实体，下一弹位重新预热；I 让出光电视角。[第十三阶段红外交接](../lessons/2026-12-02-crew-ir.md)，crew18，离线已验/实机待验。
- 光电使用服务端选中的确切挂架/构件会话，普通扳机让出但保持车组心跳；原生恢复实体以 UUID/合同/准入核对，延迟通知等库存提交。[第十二阶段光电入口与回执](../lessons/2026-12-02-crew-optical.md)，crew17/eo9，离线已验/实机待验。
- 雷达同步发射按实际 AamKind/所有权和准确来源交接，Join 前写 cue、准入后分配，拒绝清理，不能凭 isRadar() 抢 IR-R2；原中远距初始化只写本次对象。[第十一阶段雷达交接](../lessons/2026-12-01-crew-rack-radar.md)，离线已验/实机待验。
- 逐挂架 GPS 按真实能力、原 BE/构件快照/无 BE 座位副本保存，延迟请求序列化前冻结，待发服务端禁改；共享 kind 不能代替实际重型弹工厂。[第十阶段 GPS/型号交接](../lessons/2026-12-01-crew-rack-gps.md)，crew16，离线已验/实机待验。
- 固定旧挂架必须以原 admission + 原库存提交确认轮射，不能相信 void Procedure 外层 true；混合复合架数全部轨道，无 BE 架只扫已加载 palette。原生 world/构件发射链不可互相替代。[第九阶段回执与扣弹](../lessons/2026-12-01-crew-fixed-rack-receipts.md)，离线已验、实机待验。
`python tools/ai/test_crew_rules.py`（纯规则 + `--mutate`）；容器真 VS 小样 `tools/ai/crew/realvs/`（A 装船 / 8d 窒息对照 / B 拆船 / C 拆座 / D 删船）。

## 复发记录
—
