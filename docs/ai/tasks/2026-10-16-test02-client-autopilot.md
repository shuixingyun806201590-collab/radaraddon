# TEST-02 无人值守客户端测试：脚本驱动 + 游戏内截图 + 看图判定

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。
> 报告与事实不符、删验收、没推送说推送，扣分比返工重。

- 状态：可开工（2026-10-16 Fable 复看通过；第 7 段一处陈旧措辞作者顺手改，不复审）；开工前置：TEST-01 合入整合线
- 来源：用户 2026-10-16："屏幕截图看现在在干什么这个思路也挺好，我追求完全自动化"，同时"不和我抢鼠标"
- 执行：Grok 4.7 / xhigh（本机）；允许替代：无
- 准入：TEST-01 已合入；本机能用启动器导出整合包的启动命令；能推送 GitHub；做不到不许接
- 审查：审卡 Claude Fable 5.1 / 最高；代码审查 Claude Opus 5.5 / 高（不是执行会话，写卡人可审）；专责验收：无
- 基线：TEST-01 合入后的 `integrate-20261014` 头（开工时写进第 6 段）｜分支名：`test02-client-autopilot`
- 部署：本卡不部署到三包；客户端测试用复制出来的实例目录
- 相关技术卡：已查，无
- 不许碰：**系统级键鼠与焦点调用一律禁止**（审查者 grep 核对）：`java.awt.Robot`、`GLFW.glfwSetCursorPos`、`glfwFocusWindow`、JNA / `user32` 调用、`SendInput`；玩法逻辑与数值；Registry ID、NBT、SavedData、网络协议；三个整合包原目录（只复制）；用户自己的 `.minecraft` 存档和 `options.txt`

## 1 目标与玩家可见结果
玩家看不到任何变化（默认关闭）。对开发流程的效果：
- `python tools/ai/game_test.py client <客户端场景…>`：脚本先按 TEST-01 起一个测试服，再起一个**复制出来的客户端实例**，客户端自动进服，按脚本做动作（打开界面、转视角、搜创造栏、切语言、坐上座椅……），**动作全部走游戏自己的接口，不发系统鼠标键盘事件**。
- 客户端每隔几秒把**游戏画面**存成图（游戏自己读帧缓冲，窗口被挡住、不在前台、最小化以外的状态都能截），另外在每个检查点存一张带名字的图。
- 跑完后脚本生成一个检查清单：每个检查点 = 一张图 + 一句"应该看到什么"。Grok（看图）逐条判定通过/不通过，写进结果；用户也能随时打开实时截图文件夹看"现在在干什么"。
- 窗口不需要在前台，用户照常用电脑。

## 2 已证事实
- R6 的 6a（创造栏搜索隐藏）、6b（悬停新名字和提示）、6d（容器标题）、6e（挂架进镜）、6f（英文名）因为键鼠注入无效，至今"运行待验"（R6 卡第 6 段）。
- Minecraft 1.20.1 原版：`Screenshot.grab(...)` 从主帧缓冲存图（F2 用的就是它）；`options.txt` 的 `pauseOnLostFocus:false` 让窗口失焦时不暂停；启动参数 `--quickPlayMultiplayer <地址:端口>` 可以启动后直接进服。执行者在本机核对这三点并写第 6 段。
- 整合包由启动器启动，启动命令（Java 路径、类路径、Forge 参数）在启动器里可导出为脚本（执行者确认所用启动器的导出方式）。
- TEST-01 提供：`TestkitGate`（`-Dradaraddon.testkit=true` 才开）、测试服起停、多实例、结果 JSON 和汇总表。

## 3 设计（定死）

### A 客户端执行器（包 `com.yourname.radaraddon.testkit.client`，顶层类，只在客户端加载）
- 开关同 TEST-01：没有 `-Dradaraddon.testkit=true` 时什么都不注册。
- 客户端场景文件 `tools/ai/testkit/client/*.cscn`，格式同 TEST-01（`step.<序号>=<动词> …`），客户端 tick 驱动，一拍最多推进一个非等待步骤：
  - `wait <拍数>`；`wait_world <最多拍数>`：等进入世界且玩家实体就绪；`wait_until <条件> <最多拍数>`（同 TEST-01，优先用它）。
  - `gamemode <creative|survival>`：经 `server /gamemode …`。
  - `fly <on|off>`：客户端设 `abilities.flying` 并调 `onUpdateAbilities()`（创造模式下服务器接受，这正是双击空格发出的那个包），**不模拟按键**。
  - `tp <x> <y> <z> [yaw pitch]`：一律经 `server /tp @s …`（客户端自己改坐标会被服务器纠正），然后 `wait_until` 玩家位置到位。不靠"走过去/飞过去"。
  - `server <命令>`：通过聊天发一条命令给服务器（测试服里玩家是 OP），用来 `/give`、传送、生成船、调 TEST-01 的 `/ew_test run`。
  - `look <yaw> <pitch>`：直接设玩家视角。
  - `hotbar <0-8>`：选中快捷栏格。
  - `use_item` / `use_block <x> <y> <z>`：调用游戏自己的交互方法（`gameMode.useItem` / `useItemOn`），不模拟鼠标。
  - `screen creative [search <文字>]`：打开创造物品栏，可选在搜索框里填文字（通过界面对象的接口或 accessor，不发按键）。
  - `screen close`；`screen inventory`；`screen open_block <x> <y> <z>`（等价于对该方块交互，用来开容器）。
  - `hover_slot <格号>`：让界面把某个格当作"鼠标悬停"并渲染提示框。`AbstractContainerScreen.render` 每帧按鼠标坐标重算悬停格，只设字段会被下一帧覆盖，所以做法定为：测试模式下的 Mixin 改写 `render(GuiGraphics, int mouseX, int mouseY, float)` 的鼠标入参为目标格中心（`ModifyArgs`/`ModifyVariable`），不设字段、不移动系统光标。
  - `lang <zh_cn|en_us>`：切换语言并重载资源，等重载完成。
  - `shot <名字> expect "<应该看到什么>"`：等 2 帧后 `Screenshot.grab` 存为 `ew_test/shots/<场景>/<序号>-<名字>.png`，同时把"应该看到什么"写进清单。
  - `assert_screen <界面类简名>`、`assert_title <子串>`、`assert_hover_text <子串>`：能用代码读到的就直接断言（标题、提示框文字），不全靠看图。
- 实时画面：测试模式下每 5 秒存一张 `ew_test/live/latest.png`（覆盖写）和 `ew_test/live/<时间戳>.png`（保留最近 60 张，超出删最旧的），供用户和 Grok 随时看"现在在干什么"。
- 实时事件：同 TEST-01 G，客户端也往 `ew_test/events.jsonl` 追加事件（含每张 `shot` 的路径），`game_test.py watch` 一起转出。
- 结束时写 `ew_test/results/<场景>-client-<时间戳>.json`：代码断言结果 + 截图清单（文件名、期望描述、判定待填），打一行 `EW_TEST_DONE <路径>` 到客户端日志。

### B 脚本扩展（`tools/ai/game_test.py client …`）
- `prepare-client --from-pack <整合包目录> --launch-script <启动器导出的脚本>`：一次性建"基础客户端"：复制整合包目录（mods 用硬链接），写一份测试专用 `options.txt`：`pauseOnLostFocus:false`、关音乐音效、渲染距离 6、GUI 缩放固定、窗口 1280×720；把启动脚本改成：加 `-Dradaraddon.testkit=true`、`--gameDir <实例目录>`、`--quickPlayMultiplayer localhost:<测试服端口>`、离线用户名 `ewtest`。
- `client <场景…>`：起 TEST-01 测试服 → 等服务器就绪 → 给 `ewtest` OP → 起客户端（**普通窗口、不最小化、不抢焦点**。第一选项：测试模式 Mixin 在 `com.mojang.blaze3d.platform.Window` 创建窗口前设 `glfwWindowHint(GLFW_FOCUS_ON_SHOW, GLFW_FALSE)`，必要时再加 `GLFW_FOCUSED=GLFW_FALSE`，窗口显示时不夺前台；不行再试其他办法，Windows Sandbox / 另一用户 RDP 作最后手段。实际用的办法和有没有抢过焦点写第 6 段）→ 客户端进服后发场景 → 等 `EW_TEST_DONE` → 关客户端和服务器 → 汇总。
- 同一时刻默认只起 1 个客户端（显卡和内存），`--parallel` 只作用于纯服务端场景。

### C0 游戏常识清单（写进 `AGENTS_DEV_ENV.md` 的"无人值守游戏测试"一节，Grok 开测前必读）
- 创造模式默认不在飞行状态：要飞先 `fly on`（或双击空格），场景里一律用 `fly`/`tp`，不要靠移动。
- 本模组抛射物有保险：至少飞 25 拍、离出生点 12 格才武装，下落类另有引信；在目标跟前召唤的会变哑弹。测试一律用 TEST-01 的 `fire … at …`（自动 standoff）。
- VS 船要等区块加载、物理开始跑（`wait_ready`）后再打；冻船用 `freeze`，测完解冻。
- 方块韧性以运行时为准：本包用 KubeJS 改过 CBC 方块护甲表，`minecraft:iron_block` 实际 T=32（CBC 原表 9）；要 T=9 的层用 `minecraft:end_stone_bricks`（无护甲条目，回落爆炸抗性 9）。开测前先看一发的日志 `peak=/T…` 核实（出处：OP-01 卡第 6 段，Grok 4.6 2026-10-16）。
- 执行者在实测中发现的其他"想当然会错"的点，追加到这个清单（每条一行，附出处）。

### C 看图判定（Grok 的流程，写进 `AGENTS_DEV_ENV.md` 的"无人值守游戏测试"一节）
- 脚本跑完后，Grok 读结果 JSON 的截图清单，逐张看图，按"应该看到什么"判定，写回同一个 JSON 的 `verdict` 字段（PASS/FAIL + 一句理由），并把 FAIL 的图贴进对应任务卡第 6 段。
- 代码能断言的（标题、提示文字、界面类型）以代码断言为准，看图只补代码看不到的（画面有没有渲染出来、位置对不对、颜色/亮度大致对不对）。
- 用户随时可以打开 `ew_test/live/latest.png` 看当前画面。

### D 第一批客户端场景（R6 的运行待验项）
- `r6_creative_search.cscn`（6a）：`screen creative search 激光瞄准` → `shot` 期望"搜不到旧遥控站，能看到三个站和重机炮炮管"；英文同样搜 `Laser Targeting`。
- `r6_tooltip.cscn`（6b）：`server /give @s radaraddon:laser_targeting_pod` → 打开物品栏 → `hover_slot` → `assert_hover_text 已弃用` + `shot`。
- `r6_container_title.cscn`（6d）：放一个遥控站方块 → `screen open_block` → `assert_title` R6 表上的新标题 + `shot`。
- `r6_english.cscn`（6f）：`lang en_us` → 重复 6b → `assert_hover_text` 英文名。
- 6e（挂架进镜）需要飞行器和挂架，放第二批（第 7 段）。

### 明确不做
- **不发系统级鼠标键盘事件**，不调用 OS 截屏（截图只用游戏自己的 `Screenshot.grab`）。
- 不改玩法代码；发现的玩法问题写第 6 段交对应卡。
- 不提交截图、jar、实例目录到仓库（只提交脚本、场景和必要的说明）。

## 4 验收（不许删改；要改先在卡上申请）
1. **开关**：不带 `-Dradaraddon.testkit=true` 启动复制实例，客户端执行器不加载（日志无注册行，贴原文）。
2. **解析**（纯测试）：`tools/ai/test_testkit_client_scenario.py` 编译真实的客户端场景解析类（与 MC 无关的部分抽成纯类）：合法场景解析正确，未知动词/参数错报错；**演示**：删掉一项检查后对应断言失败。
3. **全自动一轮**：`game_test.py client r6_creative_search r6_tooltip r6_container_title r6_english` 从起服到关闭全程无人操作跑完；贴汇总表、每个场景的结果 JSON、全部检查点截图的文件列表。
4. **不抢鼠标**：第 3 条运行期间，执行者在记事本里持续打一段字，贴记事本内容（带时间戳）与同一时段的测试结果，证明两边都不受影响；第 6 段如实写客户端窗口有没有抢过焦点；贴 `grep` 结果证明代码里没有禁用名单中的调用。
5. **实时画面**：运行中 `ew_test/live/latest.png` 每 5 秒更新（贴两张不同时间的图），最多保留 60 张。
6. **看图判定**：Grok 按 C 的流程给第 3 条的每张检查点图写 `verdict`，R6 卡第 6 段的 6a/6b/6d/6f 用这些结果更新（通过的改"运行已验（TEST-02 自动）"，不通过的贴图）。
7. **会失败**：把 `r6_tooltip.cscn` 的期望文字改成不存在的字符串，`assert_hover_text` 失败并在 JSON 里给出实际文字。
7b. **飞行与站位**：一个场景 `gamemode creative` → `fly on` → `tp` 到 100 格高空 → `wait 40` → 断言玩家高度变化 < 1 格（没有掉下去），截图。
8. **不碰原目录**：三个整合包目录和用户 `.minecraft` 的 `options.txt`、`saves/` 修改时间不变（贴前后对比）。
9. 编译：`compileJava --offline` 与 `reobfJar --offline`（含 sealCores）末几行；`merge-tree` 对整合线无冲突；`workspace.py check` 通过。

## 5 自检（交付前逐条勾）
- [ ] 已推送，提交号：
- [ ] 编译通过（命令 + 输出末几行）
- [ ] 相关测试全跑，各自通过数；失败照实写
- [ ] 回归测试在旧代码上失败（贴输出）
- [ ] 无吞异常；客户端执行器状态在退出世界时清理
- [ ] 协议 / 存档键 / 注册 ID：未改
- [ ] 与整合线冲突文件（`git merge-tree --write-tree origin/integrate-* HEAD`）
- [ ] 没有任何系统级键鼠注入或 OS 截屏调用
- [ ] 仓库里没有截图、jar、实例目录

## 6 结果（执行者填）

## 7 风险与未知
- **窗口不抢焦点**：Windows 新开窗口默认会抢前台。按顺序试（实测后写第 6 段）：① 创建窗口前设 GLFW 提示 `GLFW_FOCUS_ON_SHOW=FALSE`（第 3 段 B 的第一选项）；② 客户端启动后立刻把窗口置为不激活（不得用禁用名单里的调用）；③ 把客户端放进另一个 Windows 桌面会话（Windows Sandbox / 另一个本机用户 RDP）——连"偶尔闪一下"都没有，但部署成本高，作最后手段。
- **最小化**：窗口最小化时 Minecraft 可能停止渲染，截图会是旧帧；所以要求"普通窗口、不在前台"而不是最小化。
- **悬停提示**：`hover_slot` 靠 accessor 设置悬停格，Forge/其他模组的界面可能不认；做不到时只做 `assert` 物品名、提示文字（读 `getTooltipLines`），截图检查标"未覆盖"。
- **看图判定的可靠性**：Grok 看图会有误判，所以能代码断言的一律代码断言；看图结论只作补充，FAIL 的图必须贴卡给人复核。
- 第二批：6e 挂架进镜、EW-04 吊舱画面、EW-05 V 键/GPS、OP-01 背面特效、UI-001/UI-002 截图对比。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）

**审卡 2026-10-16 Fable 5.1 / 最高：修后开工。** 第 2 段三条原版事实（`Screenshot.grab` 读主帧缓冲、`pauseOnLostFocus:false`、`--quickPlayMultiplayer`）按 1.20.1 属实，卡已要求执行者本机再核；R6 `:154` 的键鼠注入失效属实。设计原则对：只走游戏接口、只用 `Screenshot.grab`、代码能断言的不靠看图、同一时刻一个客户端。与 FX-02 同改 `mixins.radaraddon.json`（accessor/Mixin 条目），谁后合谁解；其余无文件交集。四处改：
1. 第 3 段 A `tp` "直接设置玩家位置" → 客户端改自己的坐标会被服务器纠正，不算传送 → `tp` 一律经 `server /tp @s x y z [yaw pitch]`（玩家是 OP），`wait_until` 玩家位置到位；`fly on` 保留客户端设 `abilities.flying` + `onUpdateAbilities()`（创造模式下服务器接受，这正是双击空格发的包），`gamemode` 也走 `server`。
2. 第 3 段 A `hover_slot` "用 accessor 设置悬停格" → `AbstractContainerScreen.render` 每帧按鼠标坐标重算 `hoveredSlot`，只设字段下一帧就被覆盖 → 改成测试模式 Mixin 改写 `render(GuiGraphics,int mouseX,int mouseY,float)` 的入参为目标格中心（`ModifyArgs`/`ModifyVariable`），不设字段、不动光标；第 7 段"做不到就只断言 `getTooltipLines`"的出口保留。
3. 第 3 段 B / 第 7 段"不抢焦点" → 候选里缺最干净的一种：测试模式 Mixin 在 `com.mojang.blaze3d.platform.Window` 创建窗口前 `glfwWindowHint(GLFW_FOCUS_ON_SHOW, GLFW_FALSE)`（并视情况 `GLFW_FOCUSED=FALSE`），窗口显示时不夺前台；把它列为第一选项，Sandbox/RDP 作最后手段。
4. 不许碰清单 → 把"不发系统键鼠事件"写成可核的禁用名单：`java.awt.Robot`、`GLFW.glfwSetCursorPos`、`glfwFocusWindow`、JNA/`user32` 调用、`SendInput`，审查者 grep 核对（自检已有一条，加到不许碰里让执行者开工就知道）。
非阻塞：验收 4"持续打字不受影响"的证据写成"执行者在记事本里打一段字，贴文件内容与测试结果同时间戳"即可；验收 6 更新 R6 卡第 6 段属文档，不碰代码；`live/` 每 5 秒写盘一张 1280×720 PNG，客户端线程压缩约几十毫秒，测试用可接受，正式包无开关不生效。

**复看 2026-10-16 Fable 5.1：通过，可开工（前置 TEST-01 合入）。** 四处都落实：`gamemode`/`tp` 经服务器命令并 `wait_until` 到位，`fly` 只设能力并同步；`hover_slot` 改为测试模式 Mixin 改写 `render` 的鼠标入参；GLFW `FOCUS_ON_SHOW=FALSE` 列为第一选项、Sandbox/RDP 作最后手段；不许碰里有可 grep 的禁用名单，验收 4 要求贴 grep 结果。一处陈旧措辞（作者顺手改，不复审）：第 7 段"悬停提示"一条仍写"靠 accessor 设置悬停格"，改成与第 3 段 A 一致的"改写 render 鼠标入参"；退路（只断言 `getTooltipLines`）保留。

