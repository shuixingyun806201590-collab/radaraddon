# RW-1 对讲机轮盘重置：轻点快标、长按松开执行、鼠标直驱、我的标记可改（+RW-2 屏幕标记与"ta"）

> 用户 11-05 截图 + 原话："重置升级一下这个 radaraddon:firesupportcallermortar，我感觉卡卡的，手感不行，参考战争附言或者丝瓜的 T 键（我们就手持这个物品然后长按右键）快捷键打开菜单选标点或者快捷标点，之后能修改就行。"

- 状态：待审
- 来源：用户直接需求（RADIO 续）
- 执行：Claude（本会话）；审查：按 AGENTS-ROSTER 由集成会话指派
- 准入：推送 GitHub；容器内无 gradle（编译/实机待验）
- 基线：`feat/radio-r6-wingman@668baf6b7`（含 R6-6/7/8 未合的轮盘队友机项）｜分支名：`feat/radio-walkie-rose`
- 部署：本卡不部署
- 相关技术卡：已查（TK-006 TAOV 飞控无关）；沿用 `client/eo/EoMouseInput` 捕获链（PL-008 操作台摇杆同法）
- 不许碰：服务端标记规则、包字段、协议号、Registry、NBT

## 1 目标与玩家可见结果
手持对讲机：**轻点右键** = 准星处立即标一个敌军（未知类型）；**长按右键** = 0.25 s 出轮盘，光标跟手（视角不动），**松开右键**即执行光标下的标点 / 修改 / 回执，回到中心松开 = 取消；左键进子菜单。根环带北约图标：标敌（快速）、敌步兵、敌装甲、敌防空、敌空中、更多兵牌…、我的标记…、呼叫支援…、回复已收到。"我的标记…"列我的标记（新的在前）→ 改为敌/友/中立/未知、改类型…、移到准星处、删除；另有"清除我的全部标记"。

## 2 已证事实（改前）
- 卡顿来源：`RadioWheelOverlay.driveFreeze` 让视角先转、量 yaw/pitch 变化再把视角拉回（`pinLook`），光标与镜头互相拉扯；开盘要按住 6 tick、200 ms 淡入；只能左键执行；根环 5 项要多层进入才能标点。
- 旧标点走 `RadioNetActionPacket.mark`（OP_MARK）：服务端忽略客户端坐标，用 `player.pick(160)` 重新取点，只到 160 格（`RadioNetOps.mark`）。`markAt`（OP_MARK_AT）收客户端点、限 2100 格、对讲机来源直接放行（地图兵牌同路径）。
- 每人每网最多 3 个标记（`RadioNetSavedData.MAX_MARKS_PER_PLAYER`），满了服务端拒绝；修改只有 `patch`（改敌友/类型，来源保持不变 `RadioNetRules.patchedSource`）与 `unmark`。
- 鼠标捕获链：`MixinMouseHandlerEo` → `EoMouseInput.capture`，返回 true 则 `LocalPlayer.turn` 不执行（操作台摇杆、观察员、导引头已用）。

## 3 设计（已实现）
- 新纯类 `client/RadioRoseModel`（无 MC 类型）：`TAP_TICKS=5`、`isTap`、`cursor`（6 GUI 像素/°，限 0.36·min(屏宽,屏高)）、`sector`（0 在正上方顺时针，中心死区 -1）、`mine`（本网我的标记，新的在前）、`replaceCode`（满额时我最旧的代号）、`label`。
- `client/RadioWheelOverlay`：`captureMouse` 接在 `EoMouseInput.capture` 最前；`driveFreeze` 只作后备（捕获生效时转角为 0）。`onUseStop`：开着 → 光标下若是 `releaseExecutes` 项（快标、兵牌类型、立即钉、回执、改敌友、移到准星处）就执行；没开且是轻点 → `placeAt(敌, 未知)`。付费（场外支援、队友机）、发送呼叫、删除、清除、进子菜单只认左键。执行后关盘。
- `placeAt`：准星 2048 格射线落点（开盘时冻结，轻点用当前视线；跳过脚下的船）→ 若已满 3 个先 `unmark` 我最旧的 → `markAt`（对讲机来源）。改敌友/类型 → `patch`（保留原来源）；移动 → `unmark` + `markAt`（代号会换）；删除 → `unmark`。
- 物品说明（中英）改为"轻点快标 / 长按轮盘松开执行"。
- 网络/存档：无变化（全走既有 OP_MARK_AT / OP_PATCH / OP_UNMARK / OP_ACK 等，主通道包与协议号未动）。
- 明确不做：世界内标记图标（另议）；服务端上限与替换规则（满额替换只在客户端轻点/快标路径做）。

## 4 验收
- `tools/ai/test_radio_rose.py`：真实 `RadioRoseModel` 20 项（轻点/长按分界、光标增益与限幅、扇区与中心死区、我的标记只取本网本人且新在前、满额替换最旧、行文本）+ 源码契约（捕获链最前、轻点快标、松开只执行安全项、根环顺序且无"关闭"、markAt + 替换最旧、patch/unmark 修改、不再有 OP_MARK）+ 5 变异体失败。
- 回归：`test_console_stick`、`test_weapon_cam`（同一捕获链）、`test_r6_wingman`、`test_r6_sim`、`test_radio_r1` 通过。
- 游戏内检查项：①轻点右键 → 准星处出现敌军标记（2 km 内，地图可见）；②满 3 个后再轻点 → 最旧的被替换；③长按 → 0.25 s 出盘，鼠标移动光标顺滑、视角不动；④移到"敌装甲"松开 → 标出装甲；回中心松开 → 什么都不做；⑤我的标记… → 选一个 → 改为友军 / 改类型 / 移到准星处 / 删除 都生效；⑥呼叫支援… → 场外支援 / 队友机仍要左键；⑦在 VS 船上用：视角不甩。

## 5 自检
- [x] 已推送（见交付消息的提交号）
- [ ] 编译通过：容器无 gradle，javac 只缺 MC/Forge 类型、自有符号无错 —— gradle/实机待验
- [x] 相关测试全跑（见第 4 段）

## 6 结果
见交付消息；实机待验。

### RW-2 屏幕标记 + "ta"（用户 11-05 截图："像战术小队或者战争附言一样的目标点标记……标记了给一个 ta 的音效"）
- 新 `client/RadioMarkHud`（准星层 `VanillaGuiOverlay.CROSSHAIR` 之后画）：本网每个还活着的标记（`RadioNetClient.liveMarks`，3 km 内）在世界位置画北约符号，上方写距离（100 格内 "20.4m"，再远 "320m" / "1.2km"）；离准星 14 像素内的那个放大，下面写"07 敌 步兵 · 谁标的"。只画屏幕内，投影用 HMD 同一套 `HudWorldProjector.projectOnScreen`（抓本帧真实 view×proj，变焦 / 光影下对得上，身后返回 null）。开着界面（地图等）不画。只读，不发包。
- "ta"：我的新标记从服务端回来时（`createdTick` 与本地时钟差 ≤ 60 tick、第一次见到）放一声原版石按钮按下声（升调 1.35、音量 0.7，只给自己），每 tick 最多一声；进服 / 重开电台收到的旧标记、别人的标记不响。轮盘、轻点、地图、激光标出的都算；改类型不算新标记不响，"移到准星处"是新标记会响。纯规则 `client/RadioMarkHudModel`。
- 网络 / 存档 / Registry：无变化（不新增音效注册，用原版音）。
- 验证：`test_radio_rose` 扩到 29 项（新增：只画本网 3 km 内、距离文字、准星聚焦、ta 只给我自己的新标记各一次、旧标记不响、代号复用的新标记再响）+ HUD 接线契约 + 3 个新变异体（谁的都响 / 每 tick 响 / 旧标记也响）。javac 只缺 MC/Forge 类型。实机待验：标一个点 → 听到"嗒"、屏幕上该位置出现符号和距离；转身背对 → 消失；准星对准 → 显示代号与类型；同网队友标的点也显示但不响。

## 7 风险与未知
- 别的模组若也改 `MouseHandler.turnPlayer`，捕获可能不生效 → 退回旧的"转角推光标"后备，手感同改前。
- 轻点在方块上：方块自己的交互（门、电台本体）优先，不会快标，属原版顺序。
- 满额替换会删掉最旧的标记；若它正被某条呼叫引用，呼叫里那个代号会失效（与手动删除相同）。
