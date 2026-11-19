# CREW-UI1 车组指挥轮盘：对着乘员长按右键，像对讲机那样选命令

> 给执行者：这张卡就是你的提示词。第 4 段验收由审查者核对，开工后不许删改。

- 状态：已实现待代码审查（容器真客户端运行已验；真鼠标手感运行待验）
- 来源：用户 11-17：“那个 npc 的指挥界面做一下，大概是和那个支援电台的对讲机那个差不多”；“对着 npc 长按右键就能呼唤出轮盘”。
- 执行：CREW 会话（Claude Opus 5.5 / 高）｜审查：Opus 5.5 审查子会话（实际模型写进 §8）
- 基线：`feat/crew-p2-drive@bba5b7629`｜分支：`feat/crew-ui1-wheel`
- 部署：不部署；合线后 Grok 构建
- 技术卡：[TK-018](../../../工作经验/tech/TK-018-crew-control.md)（#1、#2、#3、#14、#15、#16）
- 不许碰：对讲机轮盘的行为（`RadioWheelOverlay` 只读参考；`RadioRoseModel` / `RadioWheelChrome` 只调用不改）；主通道 `RadarAddonNetwork`；已有 Registry ID / NBT / SavedData

## 1 玩家可见结果
1. 准星对着**自己的**乘员（站在地上的），长按右键约 0.25 s → 弹出轮盘（与对讲机同一套：视角冻结、鼠标推光标、松开右键执行光标下的项、回中心松开取消、左键进子菜单 / 执行需确认的项）。轻点右键只提示“长按打开车组指挥”。潜行时不拦截（名册潜行右键解散照旧）。
2. 轮盘中心显示这名乘员：名字、血量、现在在干什么（跟随 / 待命 / 前往 / 上车中 / 在车上）。
3. 第一层（对这一个人）：跟随我、原地待命、指定位置 / 上车…、下车（他在车上时）、全体…、解散（左键确认）。
4. “全体…”子层：全体跟随、全体待命、全体指定位置 / 上车…、全体下车、返回。
5. “指定位置 / 上车…”：轮盘关掉，屏幕下方提示“对准地面或车辆，右键确定 · 左键取消”；右键对着**车**（船上方块或乘员座）→ 去上那辆车（多人照 P1b/P1c 列队）；对着**地面** → 走过去并在那里待命（多人围着那一点散开站）。
6. 手持车组名册对着空中长按右键 → 同一个轮盘的“全体”层（乘员坐在车里、准星对不到人时用）；轻点仍是招募（原行为）。
7. 每条命令被执行时，乘员用动作栏回一句（“是！跟随” / “是！原地待命” / “是！前往” / “是！上车” / “是！下车”）。

## 2 已证事实（源码 `feat/crew-p2-drive@bba5b7629`）
- 对讲机轮盘 `client/RadioWheelOverlay`：使用物品（`LivingEntityUseItemEvent.Tick/Stop`）计按住刻数，`RadioRoseModel.TAP_TICKS = 5` 开盘；`captureMouse` 经 `client/eo/EoMouseInput.capture` 链最前吃掉鼠标；`ViewportEvent` 冻结视角；`RenderGuiOverlayEvent.Post`（热键栏后）画；`RadioWheelChrome.annulus / wedge / spoke / ring` 画盘。
- 乘员：`CrewMember` 只同步 `ROUTE_ACT`；主人 `owner` 只在服务端；`CrewFollowGoal` 只会跟主人，没有“待命 / 前往”；`CrewBoarding.board / allOff / leaveByRoute / callable`、`CrewSeats.standOne`、`CrewRecruit.dismiss` 已有；名册 `CrewRosterItem.use` = 招募、`useOn` 乘员座 = 全员上 / 下车、潜行右键自己的乘员 = 解散。
- 乘员坐在车里时在船坞坐标，原版准星对不到（TK-004），所以给名册空中长按开“全体”层。
- 主通道已满；车组包走新独立通道 `radaraddon:crew`（TK-018 #14）。

## 3 设计
- 同步（只加）：`CrewMember` 加同步字段 `OWNER`（`Optional<UUID>`，客户端判“是不是我的”）、`ORDER`（字节：跟随 / 待命 / 前往，中心显示用）。
- 存档（只加）：`CrewMember` 新 NBT 键 `CrewHold`（long，待命 / 前往的点；缺键 = 跟随）。
- 行为：`CrewFollowGoal` 有待命点时不跟主人，离点 > 1.5 m 就走回去（> 4 m 跑），到了站住；上车 / 下车 / 跟随命令清掉待命点。
- 网络：`crew/CrewNetwork`（通道 `radaraddon:crew`，协议 `"1"`）只有 0 = `CrewOrderPacket`（C2S：命令、目标乘员 UUID 或“全体”、可选方块坐标）。服务端 `CrewCommandOps` 校验：在线、目标是本人的乘员且活着、距离（指定点 ≤ 96 m、目标乘员 ≤ 64 m）、坐标有限且已加载、每人每秒 ≤ 5 条；不合格丢弃并记日志。
- 纯规则（离线测）：`CrewWheelModel`（各层的项、哪些项松开执行、标题与中心状态文字、按状态隐藏“下车”）、`CrewCommandRules`（命令编号、散开站位、速率、距离校验）。
- 客户端 `crew/client/CrewWheel`（顶层）：拦 `InputEvent.InteractionKeyMappingTriggered`（使用键、准星是自己的乘员、未潜行；按住期间一律拦，防止误用手上物品）；名册空中长按走使用物品事件；鼠标经 `EoMouseInput` 链（加一行）；画盘复用 `RadioWheelChrome`、光标 / 扇区复用 `RadioRoseModel`。
- 语言键只加；新包只加在新通道。

## 4 验收（开工后不许删改）
1. 纯测试：`CrewWheelModel` 各层项与顺序、坐着时有“下车”、不坐时没有、解散 / 子菜单不松开执行；`CrewCommandRules` 散开站位互不重叠且在 1.6 m 内、速率限制、距离 / 非有限值拒绝；变异 ≥ 6 全杀；原有各项全过。
2. 容器真客户端：测试客户端对着乘员按住真右键 → 轮盘打开（截图 / 录像可见），推光标到“原地待命”松开 → 服务端日志收到命令、乘员停住；再用“指定位置”对地面右键 → 乘员走到并待命；用“全体…→全体指定位置 / 上车”对车右键 → 列队上车；名册空中长按 → 全体层；轻点乘员 → 只提示。
3. 不改主通道、已有 ID / NBT；`RadioWheelOverlay` 零改动；`EoMouseInput` 只加一行。
- 游戏内检查（运行待验）：真鼠标手感、多人服务器上别人的乘员不弹轮盘。

## 5 自检
- [x] 已推送，提交号见 `git log feat/crew-ui1-wheel`
- [x] 纯测试 / 变异（§6.1）
- [x] 容器日志、截图 / 录像（§6.2）
- [x] 共享文件登记（`client/eo/EoMouseInput` 加一行、语言文件只加键；交接已登记）

## 6 结果（执行者填）
### 6.1 离线（编译通过）
- `tools/ai/test_crew_rules.py`：**206/206**、变异 **84/84**（UI1 新增 15 条断言、9 条变异：各层项与顺序、坐着才有“下车”、解散 / 子菜单不松开执行、命令编号 / 范围、96 m / 64 m / 非有限值、每秒 5 条、散开站位、待命回位的迟滞）。层契约照过。
- 游戏代码在 TK-017 测试台编译通过（测试台另编 `client/GuiShaderSafeMesh`、`RadioRoseModel`、`RadioWheelChrome`、`radionet/RadioMarkSnap`）。
### 6.2 容器真客户端（运行已验；驱动 `tools/ai/crew/realvs/ui1/`，日志 `tools/ai/crew/logs/ui1-wheel*.log`，录像 `tools/ai/crew/realvs/video/ui1-wheel.mp4`，截图 `ui1_wheel_open.jpg` / `ui1_armed.jpg`）
测试客户端模组用真键位（`keyUse.setDown`）、真左键（`MouseHandler.onPress`）、光标走 `CrewWheel.captureMouse`（与 `EoMouseInput` 同一入口）：
- 对乘员 A 轻点 2 t → 无轮盘、只提示；手里拿着石头，整场石头 16 个没被放出（拦截有效）。
- 对 A 长按 → 轮盘（中心“乘员 20/20 · 跟随”，五项：跟随我 / 原地待命 / 指定位置·上车… / 全体… / 解散（红））→ 光标到“原地待命”松开 → 服务端 `command 2`、A 停住待命。
- 对 A 长按 → “指定位置 / 上车…”松开 → 屏幕提示 → 对地面右键 → `command 3 at (地面)` → A 走到那里待命（`order=2 hold=…`）。
- 对 B 长按 → 光标“全体…”左键进子层 → “全体指定位置 / 上车…”松开 → 对坦克车身右键 → `command 3 for all at (船坞坐标)` → 3 人车前列队（汇报“列队完毕”）→ 驾驶员先、车长最后上车 → 汇报“就位”。
- 手持名册对天空长按 19 t → 全体层（4 项）→ “全体下车” → `command 4 for all` → 3 人经路线下车、车前列队、回跟随；名册轻点 2 t → `recruited`（第 4 人）。
- 跑中查出并修：本卡无产品缺陷；测试台的问题（共用测试客户端对所有 `crew.p1b` 场景隐藏 HUD；服务端改了快捷栏选中格后客户端不再发切换包，测试脚本补发；测试台语言文件是子集）均为测试工具，已修。
- 运行待验：真鼠标手感（容器无鼠标，光标由测试推送）；多人服里别人的乘员不弹轮盘（同步主人字段，单人容器测不到）。

## 7 风险
- 准星对乘员时原版也会尝试“与实体交互”：按住期间整段拦掉，松开前看别处也不会用到手里的物品。
- 坐在车里的乘员对不到准星：用名册长按的全体层。

## 8 审查结论（审查者填，写明实际模型）
