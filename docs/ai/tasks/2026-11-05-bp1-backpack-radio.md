# BP-1 背负电台：可背在背上的随身战术电台（接入 GPT 美术 + 电台网适配）

> 用户 11-05："然后GPT做了一个玩家可以装备的电台 可以背在背上你接近我们游戏和做相关电台机制适配吧"；追加："其他玩家能对着该玩家的背后的电台模型右键打开背负的电台 同时背它的玩家的半径4m内能给对讲机提供信号 其次这个电台可以被放下来当方块 右键打开 左键一下就挖掘下来了"

- 状态：待审
- 来源：用户直接需求（RADIO 续）
- 执行：Claude（本会话）；审查：按 AGENTS-ROSTER 由集成会话指派
- 准入：推送 GitHub；容器内无 gradle（编译/实机待验）
- 基线：`feat/radio-walkie-rose@2c352dbf7`｜分支：`feat/radio-backpack`
- 前序卡（同分支链，均待合）：[R6 队友机](2026-11-05-r6-ai-wingman-support.md)、[RW 对讲机轮盘 / 屏幕标记 / 钟盘](2026-11-05-rw1-walkie-rose.md)
- 美术：GPT 提交 `d7531f285`（`art/backpack-radio-20261105`）的 OBJ / 贴图原样拷入 `assets/radaraddon/meshes/backpack_radio.obj`、`textures/entity/backpack_radio.png`；bbmodel、预览图、生成器留在原分支
- 部署：本卡不部署
- 相关技术卡：已查（无电台 / 穿戴类条目）；沿用 [电台经验](../../../工作经验/lessons/radio-net.md)
- 新增 ID：物品、方块、方块实体都叫 `radaraddon:backpack_radio`（全新，旧 ID 未动）；物品 NBT `RadioIff` / `RadioCallsign`（新键）；放下的方块实体 NBT 与战术电台相同（`IffCode` / `Callsign`）。SavedData、包字段、协议号不变（radionet 仍为 4）

## 1 玩家可见结果
- 创造栏"背负电台"，穿在**胸甲槽**：背上显示 GPT 的电台（面板朝后、肩带绕到胸前），蹲下跟着躯干倾斜；不加护甲、不掉耐久。
- 背着它：本人就是一台战术电台，**在哪都能用**对讲机快标 / 轮盘 / 呼叫 / 收件 / 地图 / 队友机 / 场外支援，不再报"附近 10 格需要电台"。**潜行+右键对讲机** = 打开电台界面（设 IFF / 代号、看收件箱）。IFF / 代号存在电台物品上，摘下交给别人背照样带着。别人呼叫这台时在背的人身上响、提示"■ 背负电台来报"。
- 队友在背的人 **4 米内**：对讲机有信号（接到这台背负电台）；**右键他背上的电台**（点在身体后半边、躯干高度）打开这台的界面，背的人收到"某某 在用你的背负电台"。IFF / 代号只有背的人能改。超过 4 米即断。
- **右键方块面放下** = 变成方块电台（面板朝自己），带着 IFF / 代号进网；右键方块开界面（同战术电台）；**左键一下**收回，掉回带 IFF / 代号的背负电台（创造模式不掉落，中键可取）。对着空气右键仍是穿上。

## 2 已证事实（改前）
- 电台网全部按 `BlockPos` 认站点：`RadioNetOps.nearRadio`（10 格 + 方块是电台 / 机载火控）是约 20 处入口的闸门，`findNear` 只搜 `RadioNetIndex`；呼叫收发方、客户端"本台"（`RadioNetClient.radio`）都是 BlockPos。客户端只把它当标识，画图用 `wx/wz`。
- 把站点 pos 当世界坐标用的只有 `ring`（声音 + 行动栏）和 `handoff` 找同船 FCR / CIC。
- `syncNearNet` 按"离谁最近"给玩家同步：背负站永远离人最近，会把正在用的方块电台界面顶掉，必须改。
- 胸甲层：Forge `IClientItemExtensions.getGenericArmorModel` 收到已拷好姿态的 HumanoidModel；`client/bb/BBMesh` 丢非四边形面，GPT 已全三角化（1100 个三角形），所以自写 OBJ 读取。模组没有 atlas 配置，`textures/entity` 不进方块图集，粒子贴图改用战术电台的 `block/dian_tai_`。

## 3 设计（已实现）
- **站点键** `radionet/RadioWornKey`（纯）：每个玩家一个固定虚拟键 `(x, -2040, z)`，x/z 由 UUID 定（±2^20），y 低于任何合法维度（数据包最低 -2032），不会与真方块重合；换维度、重登不变，发给他的旧呼叫照收。`onBack(身体朝向, 点中位置)` 判"点在背上"。
- **随身站** `radionet/RadioWornStation`：`worn`（胸甲槽是不是背负电台）、`own`（本人且背着）、`usable`（本人，或离背的人 ≤ `SHARE_RANGE` 4 m）；快照 `wx/wy/wz` = 人的位置、`shipId = 0`（个人站，不代收船上电台呼叫，不撑 DS 编队链路）；`tick` 每 20 tick + 换装事件：背着就刷新位置；本人最后用的电台还够得着就只续态势订阅（`RadioNetFeed.touch`），走开了 / 从没用过 / 换维度订阅作废就整份同步到背负站（客户端随之改用它）；没背就撤站。换维度从旧维度索引撤掉；下线撤站并忘掉"最后用的电台"。`setIff / setCallsign` 写物品 NBT 并重发布，只认背的人（`NOT_OWNER`），新网里代号重名清代号（同方块电台）。`openFor` 给"右键背上"用。
- **RadioNetOps**：`nearRadio` 遇虚拟键走 `usable`；`findNear` 先给本人背的那台，候选循环里本人的背负站优先、别人的背负站按 4 m 规则；`send` 记下每人最后同步的电台；`syncNearNet` 先用那台（还够得着），否则才按最近；`ring` 遇虚拟键在背的人身上响并只提示他；`handoff` 遇虚拟键按人脚下找同船 FCR / CIC；`isRadioStation` 认放下的方块；所有"附近 10 格需要电台"提示加"或背上背负电台"。
- **事件** `radionet/RadioWornEvents`：服务器 tick（每 20 tick 只处理背着或刚摘下的人）、`LivingEquipmentChangeEvent`（胸甲槽）、`PlayerInteractEvent.EntityInteractSpecific`（右键别人背上：两端都吃掉交互，服务端 `openFor`）、下线、停服清理。
- **对讲机** `FiresupportcallermortarItem.use`：潜行 → `findNear` → `openGui`，不开轮盘不快标；说明加第三行。
- **物品** `item/BackpackRadioItem`（`ArmorItem` 胸甲，材质 `BackpackRadioMaterial` 0 防御 0 耐久）：`getArmorTexture` → 背负贴图；无属性修饰；`useOn` 放下方块并 `restore` IFF / 代号，放不下返回 PASS（交给穿上）；提示显示 IFF / 代号。
- **方块** `block/BackpackRadioBlock`（瞬间破坏、METAL 音、活塞推毁、面板朝放置者、实体渲染）+ `radionet/BackpackRadioBlockEntity`（继承 `TacticalRadioBlockEntity`，新增受保护构造与 `restore`：不经 `setByPlayer` 改船 IFF，在船上按船现有 IFF 采纳，代号重名则不带）；战利品表 `copy_nbt` 把 `IffCode/Callsign` 抄回 `RadioIff/RadioCallsign`；中键取方块带 NBT。
- **客户端** `client/backpack/`：`BackpackRadioMesh`（纯 OBJ 读取：扇形切三角、v 翻转、逆时针面法线、鞭状天线排最后）、`BackpackRadioRender`（首用时从资源读，三角形补第四点出四边形顶点）、`BackpackRadioArmorModel`（`body.translateAndRotate` → `scale(-1,-1,1)` → 下移 1.5 格：GPT 的"脚底原点、Y 向上"坐标落到躯干骨骼）、`BackpackRadioItemRenderer`（物品格 / 手持 / 掉落物，不画天线，GUI 投影离线算过落在 0.07..0.93）、`BackpackRadioBlockRenderer`（地上：机箱贴地居中，绕 Y 转 −FACING）、`BackpackRadioClientExtensions`、`BackpackRadioClient`（注册方块实体渲染）。
- 明确不做：合成配方（战术电台本身也没有，只走创造栏 / 指令）；Curios 背部槽；第一人称手臂上的模型；背负站代收船上电台呼叫。

## 4 验收
- `tools/ai/test_radio_backpack.py`：编译真实 `RadioNetOps`、`RadioNetIndex/Feed/View/Rules`、`TacticalRadioBlockEntity`、`RadioWornKey/Station`、`BackpackRadioMesh` 等，60 项——键固定且互不相同（2 万个 UUID 无撞键）、BlockPos 打包往返；没背无站；背着在 7 km 外标点、设 IFF / 代号落到 NBT、标签"背负"；站点随人移动；队友 3 m 有信号能标点、不能改 IFF / 代号、右键背上打开界面并提示背的人、5 m 断开且伪造操作被拒；`onBack` 方向与高度；双向呼叫与"背负电台来报"；摘下撤站且不再响；换维度搬站；下线清理；对讲机优先背负站；首个 tick 同步、之后只续订阅、5 分钟后订阅不失效；站在方块电台旁开界面不被顶掉；走开后切到背负站；无背负的玩家仍按方块电台同步；放下方块带 IFF / 代号进网、谁都能设置、代号重名不带、在船上采纳船 IFF 不改船；OBJ 解析（扇形、v 翻转、法线、天线排最后、实际文件 1100/1076、包围盒与 README 一致、朝外绕向）。Python：贴图采样（带翻转 1100/1100 不透明，不翻转 931）、胸甲层变换（站姿误差 < 2 mm、蹲下与原版躯干方块同一点）、源码契约（注册、创造栏、事件、潜行开界面、方块瞬间破坏、战利品表 NBT 键、方块状态、语言）。21 个变异体全部失败。
- 回归：`test_radio_r1`（桩加 ItemStack / EquipmentSlot / BlockEntityType，含基线反例）、`test_r6_wingman`、`test_r6_sim`、`test_radio_rose` 通过。
- 游戏内检查项：①创造栏拿背负电台右键空气 → 穿上，第三人称看背上模型位置、蹲下跟随；②离开所有电台 500 m 轻点对讲机 → 能快标；潜行+右键对讲机 → 电台界面，设 IFF / 代号；③方块电台旁的人呼叫这台 → 背的人听到并看到"背负电台来报"；④队友站 3 m 内用对讲机能标点；右键背的人背后 → 打开界面；走到 5 m 外 → 没信号；⑤右键地面放下 → 方块面板朝自己，右键开界面；左键一下收回，物品提示仍是原 IFF / 代号；⑥物品格 / 手持 / 掉落物图标外观；⑦换维度、死亡掉落后站点消失。

## 5 自检
- [x] 已推送（见交付消息的提交号）
- [ ] 编译通过：容器无 gradle / MC jar；离线编译了服务端真实类与网格读取，物品 / 方块 / 渲染 / 事件类按 1.20.1 API 人工核对 —— gradle / 实机待验
- [x] 相关测试全跑（见第 4 段）

## 6 结果
见交付消息；实机待验。

## 7 风险与未知
- 占胸甲槽：背电台就不能穿胸甲（无 Curios 依赖）。若要叠穿需另开卡接背部槽。
- 物品格 / 手持 / 地上的比例与角度只做了离线投影，实机可能要微调（`BackpackRadioItemRenderer` / `BackpackRadioBlockRenderer` 的平移与缩放）。
- 右键背后的判定用身体朝向；客户端与服务端身体朝向略有差异时，侧面边界处可能一边认一边不认（不认就是普通交互）。
- 别的模组若替换玩家盔甲层或玩家模型，背上模型可能不显示（电台功能不受影响）。
- 背负站键由 UUID 散列，撞键概率约 2^-42 量级；撞了只会让两人共用一个收件地址，不会让别人能操作（仍要背着 / 4 m 内）。
