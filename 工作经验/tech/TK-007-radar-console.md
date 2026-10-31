# TK-007 DIY 雷达操作台：面板 / 部件 / 接线 / 席位 / CRT（D0 架构定稿）

- 状态：**架构已定（10-29，A 档 Fable）**，D1/D2a/D3a 已合 `feat/pl008-int`，D2b 接线在 `feat/pl008-d2b-wiring`（§13）；D3b 雷达机见 §16；D6 说明书/模板/布局保存修复见 §17；A3 美术落地（A+ 3D 部件、线走背面）见 §18；D1–D6 所有任务卡以本卡为唯一事实来源，改本卡须经 A 档复核｜首次：2026-10-29｜最近复发：—｜耗时：D0 一轮
- 关键词：操作台 console 面板 格子 部件 旋钮 拨杆 手轮 CRT PPI A显 B显 接线 线缆 端口 信号 席位 坐下 余辉 琥珀 radaraddon:console ConsoleCore ConsolePanel ConsoleGraph RadarSetState
- 牵涉模块：新包 `console/`（服务端）+ `client/console/`（客户端）；改动老代码只限 `radar/AntennaBindOps.Kind`、`radar/AntennaIndex` 控制台枚举、`radar/SensorIdlePower`、`block/entity/SearchRadarBlockEntity`（抽状态）、`client/display/SearchPpiPainter`（抽调色板）
- 相关：[PL-008](../../docs/ai/plans/PL-008-diy-radar-console-20261029.md)（第 7 段用户拍板优先）、[TK-004](TK-004-campaign-seated-player-position.md)（坐席玩家坐标在船坞）、[TK-005](TK-005-nested-contraption.md)（服务端权威包、WeakHashMap 控制器）、[网络容量](../lessons/network-capacity.md)、先例 `display/SensorDisplayAssembler`、`client/display/SensorDisplayRenderer`、`client/display/SensorDisplayHitUtil`、`array/ArrayNetwork`

## 0 一句话

**面板方块拼成一台操作台，核心方块是唯一 tick 源与"雷达机"；部件插在面板格子上，只有用线缆接到核心端口（或别的部件端口）才生效；线缆是一张服务端每 tick 求值的小型有向无环图；CRT 是接了视频端口的部件，画法复用现有 PPI。**

用户拍板（PL-008 第 7 段）：方案一；CRT 内嵌；**必须接线**；坐下贴近视角；琥珀/橙余辉；不保留旧窗口入口；第一期只创造模式无配方。

## 1 面板与操作台

### 1.1 方块（全部新 Registry ID，前缀 `radaraddon:console_*`）

| 方块 | BE | 朝向 | 格子 | 职责 |
|---|---|---|---|---|
| `console_panel_wall` 竖板 | `ConsolePanelBlockEntity` | FACING 水平四向（面法线） | 4×4 | 主要部件载体 |
| `console_panel_desk` 台面 | 同上 | FACING=UP，ORIENTATION 水平四向（画面"上"） | 4×4 | 手轮/旋钮台面 |
| `console_panel_slant` 斜台 | 同上 | FACING 水平四向，面倾斜 30° | 4×4 | 照片里的斜面键区 |
| `console_frame` 角件/框架 | 无 BE | 无 | 0 | 装饰 + 连通桥（算成员，不算面板数） |
| `console_core` 核心 | `ConsoleCoreBlockEntity` | FACING 水平四向 | 四个侧面各 4×4 **端口座**（见第 4 段） | 唯一 tick 源、雷达机状态、线缆图、席位表、天线绑定（第五种控制台） |
| `console_seat` 席位椅 | 无 BE；放置生成 `ConsoleSeatEntity` | FACING 水平四向 | 0 | 坐下进席位（第 5 段） |

- 格子坐标：面板面上 `(cx, cy)`，`0..3`，原点 = 面向面板时左下角（与 `SensorDisplayLayout.axes` 的 right/up 一致，台面用 ORIENTATION 定"上"）。点击位置 → 格子：复用 `SensorDisplayHitUtil` 的"命中面 == FACING，局部坐标沿 right/up 取 0..1，再乘 4 取整"；斜台先把命中点按 30° 反投影到面板平面再算。
- 4×4 复核：每格 4 像素模型精度足够（旋钮 1 格、手轮 2×2、CRT 2×2/3×3）；一块面板 16 格、单台 32 面板 ⇒ 理论 512 格，部件硬上限 128（第 1.4 条）压住渲染。不做 8×8（小模型 2 像素一格看不清，点击也点不准）。

### 1.2 连通判定（与传感器显示器"矩形拼接"不同，这里是**任意形状**）

- 成员 = 从核心出发，经**面相邻**（六向）BFS 到达的 `console_panel_*` 与 `console_frame`；不要求同朝向，允许 L 形、转角、台面+竖板组合。席位椅不是成员，靠"相邻判定"挂到台上（第 5 段）。
- 上限：面板 ≤ 32、框架 ≤ 32、BFS 深度 ≤ 64；超出的方块不入成员（放置时服务端拒绝并提示 `console.limit.panels`）。
- 一台只有一个核心：放核心时若 BFS 碰到另一核心 → 拒绝放置（`console.limit.core`）；放面板把两台连通 → 拒绝放置（面板放置前先做"两端核心数 ≤ 1"的 BFS）。
- 重算时机：核心/面板/框架放置、破坏、读档（`onLoad` 延迟 1 tick）。核心重算后写 `Members`，并把 `CorePos` 写进每块面板 BE；面板失去核心 → `CorePos` 清空，部件保留但全部"未通电"（灰显、不响应）。

### 1.3 核心职责（唯一 tick 源）

```
ConsoleCoreBlockEntity.serverTick（每 tick）
 ├─ 成员校验（每 40 tick，参照 SensorDisplayBlockEntity.serverTick）
 ├─ ConsoleGraph.evaluate()           ← 第 3.5 段：读部件 → 求值 → 写核心输入端口 / 写输出部件
 ├─ RadarSetDriver.apply(RadarSetState) ← 第 4 段：端口值 → 开机/量程/扇扫/天线命令
 ├─ 扫描：复用 SearchRadarBlockEntity 抽出的 RadarSetScan（同一 performScan/emitScan 路径，key = 核心坐标）
 ├─ SensorIdlePower.tickIdle(…, inUse = 有观众 || 有人坐席位)
 └─ ConsoleSync.flush()               ← 只发变化（第 3.8 段）
面板 BE：无 ticker；只持有本面板部件实例与状态（NBT），渲染自己的部件。
```

- 天线：核心作为 `AntennaBindOps.Kind.CONSOLE`（第五种）加进 `kindOf`/`operatesConsole`/`AntennaIndex` 控制台枚举，用现有天线页绑定；`operatesConsole` 对 CONSOLE 认"坐在该台席位上"或"在同一船上"或"96 格内"。绑定/解绑/呼号 **不走线缆**（第 3.6 段）。
- 不提供右键打开旧搜索雷达窗口（用户拍板 5）。核心右键 = 打开"核心面板"小界面（只含天线页 + 模板按钮 + 诊断文本），不含任何雷达操作。

### 1.4 上限（服务端硬限，放置/接线时拒绝）

| 项 | 上限 | 依据 |
|---|---|---|
| 面板 / 框架 | 32 / 32 | 渲染 32 个 BE；与 PL-008 第 5 段一致 |
| 部件 / 台 | 128 | 每台一次 BER 批画 128 个小模型 ≤ 现有 8×8 屏一帧像素工作量 |
| CRT 部件 / 台 | 6 | 每个 CRT 一张 ≤384² 贴图（`DisplayTexturePool`） |
| 线缆 / 台 | 192 | 图求值 O(V+E) < 1k 次运算 / tick |
| 端口扇出 / 扇入 | 8 / 1 | 第 3.3 段 |
| 席位 / 台 | 4 | 第 5 段 |

### 1.5 拆分 / 合并时数据去留

| 操作 | 部件 | 线缆 | 雷达机状态 |
|---|---|---|---|
| 拆面板 | 掉落为部件物品（创造模式下也掉落，便于挪位） | 端点在该面板的线缆删除；第一期不掉落线缆物品。核心"最近一次完好布局"仍记着它们，说明书"修复"按快照补回面板、部件、线缆（§17） | 不变 |
| 拆核心 | 留在面板上，变"未通电" | ~~全部删除~~ → **随核心掉落物带走**（PL-008 第 7 段 D0 三问③，见第 11 段）：物品 `BlockEntityTag{Cables, Layout}`，像潜影盒；**放回原处**（同一相对位置的面板/部件还在）→ 全部线缆恢复；放到别处 → 端口对不上的线在第一次求值时丢弃（`warnOnce`），但 `Layout` 跟着核心，说明书"修复"可在新位置重建整台（§17）。拆时聊天提示 `console.warn.core_cables`（含线数） | 丢失（核心即雷达机；放回后全关起步） |
| 拆框架导致台子断成两半 | 不在核心一侧的面板变"未通电" | 跨越断口的线缆删除 | 不变 |
| 面板重新接回 | 恢复通电 | 不自动恢复（已删）；说明书"修复"按快照补线（§17） | — |
| 放第二个核心 / 把两台连起来 | 拒绝放置 | — | — |

## 2 部件（第一期清单）

部件 = 物品 `console_part_*`（对面板格子右键放置；对部件 Shift+右键拆下）。每种部件由顶层类 `ConsolePartType`（注册表 `radaraddon:console_part`，ID 字符串写进 NBT）声明：占格 `w×h`、状态键、端口表、交互动作。

| 部件 ID | 占格 | 状态（NBT 在面板 `Parts[i].State`） | 端口（方向:类型） | 交互 |
|---|---|---|---|---|
| `button` 按钮 | 1×1 | `Down`(b) | `press` out:E，`held` out:B | 右键按下（服务端 2 tick 自动弹起；按住右键持续 held） |
| `toggle2` 两位拨杆 | 1×1 | `Pos`(b 0/1) | `on` out:B | 右键翻转 |
| `toggle3` 三位拨杆 | 1×1 | `Pos`(b -1/0/1) | `val` out:N(-1/0/1) | 右键上拨、Shift 右键下拨 |
| `knob` 旋钮 | 1×1 | `Val`(f 0..1)，`Detents`(b 0=连续/2..12 档) | `val` out:N(0..1 或档位整数) | 滚轮 ±1 档 / ±0.05；右键按住拖动（横向） |
| `wheel` 手轮 | 2×2 | `Ang`(f 0..360 环绕) | `ang` out:N(deg)，`rate` out:N(deg/tick) | 右键按住拖动（SAM Sim 手感）；滚轮微调 1° |
| `lamp` 指示灯 | 1×1 | `On`(b)，`Color`(b 0 红/1 绿/2 琥珀) | `on` in:B，`dim` in:N(可选) | 无 |
| `meter` 指针表 | 1×1 | `Val`(f)，`Min/Max`(f) | `val` in:N | 无 |
| `digits` 数码表 | 2×1 | `Val`(f)，`Fmt`(b) | `val` in:N | 无 |
| `terminal` 接线端子 | 1×1 | `Type`(b 信号类型) | `in` in:T?，`out` out:同类型（扇出 8） | 用于分支 / 跨面板集线 |
| `crt_ppi` PPI 显示 | 2×2 或 3×3（放置时按手持物品变体） | `Bright`(f)，`Zoom`(b) | 见第 6 段 | 准星点击（选目标）、滚轮（本地亮度） |
| `crt_a` A 显 | 2×1 | 同上 | 见第 6 段 | 无 |
| `crt_b` B 显 | 2×2 | 同上 | 见第 6 段 | 无 |
| `label` 铭牌 | 1×1 | `Text`(s ≤ 12) | 无 | Shift 右键改文字（创造） |
| **A4 追加（§19）** `guarded_button` 罩盖按钮 | 1×1 | `Cover`(b)，`Down`(b) | `press` out:E，`held` out:B，`armed` out:B | 右键先掀盖再按；滚轮开合盖；合盖即松开 |
| `lit_button` 带灯按钮 | 1×1 | `Down`，`On`(b)，`Color`(b 4) | `press` out:E，`held` out:B，`lamp` in:B | 右键按下 |
| `selector` 多档旋转开关 | 1×1 | `Pos`(b)，`Count`(b 2..8) | `val` out:N(0..Count−1) | 右键下一档、滚轮 ±1、Shift 滚轮改档数 |
| `key_switch` 钥匙开关 | 1×1 | `Pos`(b 0/1) | `on` out:B | 右键 / 滚轮 |
| `annunciator` 告警字牌 | 2×1 | `On`，`Blink`(b)，`Color`(b 4)，`Text`(s ≤ 12) | `on` in:B，`blink` in:B | 文字取物品名；闪 2 Hz（客户端） |
| `buzzer` 蜂鸣器 | 1×1 | `On`(b)，`Tone`(b 3) | `on` in:B | 客户端音符音，24 格内 |
| `joystick` 操纵杆 | 2×2 | `X`,`Y`(f −1..1) | `x` out:N，`y` out:N | 右键按住拖动（`STICK_TO`），6 tick 无包回中 |
| `slider` 推子 | 1×2 | `Val`(f 0..1) | `val` out:N | 右键按住上下拖、滚轮 ±0.05 |
| `lamp_row` 四灯条 | 2×1 | `Bits`(b 低 4 位)，`Color`(b 3) | `on1..on4` in:B | 无 |
| `crt_e` E 显 | 2×2 | 同 CRT | 同 CRT | 同 CRT |

- 占格冲突、超出面板边界 → 拒绝放置。部件实例键 `(panelPos, cx, cy)`（左下格），面板 NBT `Parts` 列表每项 `{Cell(b = cy*4+cx), Type(s), W(b), H(b), State(compound), Label(s 可选)}`。
- 旋钮/手轮的"拖动"必须由客户端累计为**增量**（第 3.8 段 `WHEEL_DELTA`），服务端夹限；拨杆/档位旋钮发**目标档位**（有界枚举，允许绝对值）。
- 第一期**不做**：频率旋钮功能（铭牌标"FREQ 由馈源决定"）、触控屏、打印机（蜂鸣器 A4 已做，§19）。

## 3 接线模型（重点；为后期复杂雷达系统留扩展）

### 3.1 端口

`ConsolePort`（顶层 record）= `{ownerRef, id, dir, type, range, label}`：

- `ownerRef`：部件 `(panelPos, cell)` 或核心 `(corePos, face, cell)`（第 4 段端口座）。
- `id`：字符串，部件内唯一（`press`/`val`/`in`/…；核心用 `set.*` 命名空间）。
- `dir`：`IN` / `OUT`。
- `type`：第 3.2 段信号类型。
- `range`：N 类型的 `[min,max]` 与单位，供类型检查、夹限、悬停提示。
- 保留命名空间：`ext.*`（第二期外部设备端口）、`bus.*`（第三期数据总线）。

### 3.2 信号类型（第一期 5 种；枚举 `ConsoleSignal`，字节序列化，**只能追加不能重排**）

| 类型 | 值 | 语义 | 线缆颜色 | 第一期来源 → 去向 |
|---|---|---|---|---|
| `B` 开关量 | boolean | 电平，每 tick 有效 | 红 | 拨杆/按钮 held → 核心 PWR/TX/MTI/DLINK；核心状态 → 指示灯 |
| `N` 数值 | float + range | 模拟量/档位，每 tick 有效 | 蓝 | 旋钮/手轮 → 量程/增益/扇扫/标线；核心 → 仪表/数码表 |
| `E` 事件脉冲 | 1 tick 真 | 上升沿一次 | 黄 | 按钮 press → IFF 询问/标记/送火控 |
| `V` 视频/画面源 | 句柄 `{sourcePos, kind}`（不传像素） | 客户端据句柄读 `SensorFeedCache` | 绿 | 核心 VIDEO_* → CRT |
| `T` 目标指示 | 句柄 `{shipId, trackId, stampTick}` | 当前标记目标 | 橙 | 核心 TGT_SEL → （第二期）火控席 / 数据链端子 |

- 预留（不实现，枚举占位）：`D` 数据链/总线、`P` 电源功率（第三期生存线用）。
- **类型检查严格相等**；不做隐式转换。需要转换的以后出"转换端子"部件，不在类型系统里偷做。

### 3.3 连接规则

- 一条线缆 = `OUT 端口 → IN 端口`，同类型。
- **扇入 1**：一个 IN 端口最多一条线（再接 → `console.err.fanin`，可先剪）。
- **扇出 8**：一个 OUT 端口最多 8 条线（`console.err.fanout`）；要更多用接线端子分支。
- 端点必须属于**同一台**（同核心，含核心端口座）；第一期不支持跨台（`console.err.range`）。
- **无环**：接线时对图做 DFS，形成环则拒绝（`console.err.cycle`）。只有"端子 → 端子"或"核心 OUT → 部件 → 核心 IN"能成环，所以几乎不触发，但必须有。
- 同一对端口重复接 → 幂等（不报错，不重复）。
- 错误反馈：服务端 `ConsoleFeedbackPacket{code, arg}` → 客户端 action bar + 短音；码表见 3.9。

### 3.4 线缆物品与交互

- `console_cable`（一种物品，颜色由连接后信号类型决定）：右键端口 A（高亮，HUD 显示 `名称 · 方向 · 类型 · 当前值`）→ 右键端口 B → 服务端校验并建线；Shift 右键空处取消；30 s 无第二点自动取消。端口命中 = 面板格子命中（1.1）或核心端口座命中（4.1）。
- `console_cutter` 剪线钳：右键端口 → 删除该端口所有线；右键线缆中段（射线与线缆胶囊相交，半径 0.1 格）→ 删除该线（A3：背面走线与正面接线示意都算，§3.10）。
- 两次点击都是普通方块 `use`，**不需要 C2S 包**：服务端从 `BlockHitResult` 自己算格子（与 ArrayBlock.use 一样走 vanilla 交互）。
- 线缆没有"物品消耗"（创造模式）；第三期生存线再加消耗与掉落。

### 3.5 求值模型（服务端权威，确定性）

```
每 tick（核心 serverTick）：
 1. 输入帧：收集本 tick 到达的 ConsoleActPacket，按 (玩家, seq) 去重与限速，写入部件状态（夹限）
 2. 全量求值：按拓扑序（接线时缓存，图变才重算）
      部件 OUT 端口值 ← 部件状态（纯函数 ConsolePartType.read）
      线缆：IN 值 = 上游 OUT 值（E 类型只在上升沿 tick 为真）
      接线端子：out = in
      核心 IN 端口 ← 线缆；未接线的 IN 端口 = 该端口默认值（PWR 默认 false ⇒ 不接线就不开机）
      核心 OUT 端口 ← RadarSetState（上一 tick 末的雷达机状态）
      输出部件状态（灯/表/CRT 输入）← IN 端口值
 3. RadarSetDriver.apply：只对"变化了"的核心 IN 端口调雷达机 setter（setPowered 等有副作用，不能每 tick 重调）
 4. 同步：把本 tick 状态变化的部件打进 ConsoleValuePacket（≤1 包/tick/台）
```

- 为什么全量而不是"变化传播"：≤128 部件 + ≤192 线缆，每 tick 几百次运算，比维护脏标记更不容易出 bug，且没有"漏传播"类问题。**图变化（接线/拆线/拆面板）时才重算拓扑序**。
- 核心不在 tick 时（无人观看、无人坐、雷达关机）降到每 20 tick 求值一次：由 `SensorTickGate.shouldRun` 与席位/观众判定决定；此时部件操作仍会被下一次求值吃到（最大延迟 1 s，可接受：关机状态下只有"开机"这个动作有意义）。
- 线程：全部在服务端主线程 BE tick；禁止任何异步求值。
- 客户端不求值：客户端只按同步到的部件状态渲染，CRT 读 `SensorFeedCache`。

### 3.6 范围：什么能接线、什么不能

| 对象 | 第一期 | 以后 |
|---|---|---|
| 同台内部件 ↔ 部件、部件 ↔ 核心端口座 | ✅ | — |
| 核心 ↔ 天线 / 呼号 / 共享-独占 | ❌ 走现有天线页绑定（AR-ANT 统一后的 `AntennaBindOps`） | 第二期可加"天线选择"N 端口（档位 = 名录序号） |
| 跨台（指挥席读搜索席的 T/V） | ❌ | 第二期 `terminal_link` 外部端子：两端子按呼号配对，范围 ≤ 48 格（= `AntennaIndex.MAX_BIND_BLOCKS`），服务端每 tick 把 T/V/B/N 复制过去 |
| 发射架 / 火控雷达方块 / 数据链收发 | ❌（送火控仍是核心 `SEND_FCR` 端口触发现有逻辑） | 第二期 `ext.*` 端口：核心"外部设备表"（绑定 ≤ 4 个 ≤ 48 格方块），端口座第 4 面留给它 |
| 红石 | ❌ | 第三期可加"红石端子"（B ↔ 红石信号） |

### 3.7 存档（全部新键；不改任何旧 BE 的键）

核心 `ConsoleCoreBlockEntity`：

```
Members: long[]            成员方块（面板+框架）asLong
Cables: list<compound> { AX,AY,AZ,AC(b cell|face*16+cell),AP(s port id),AK(b 0=部件/1=核心), BX..BP,BK, T(b 信号类型) }
RadarSet: compound         第 4.3 段键
Seats: list<compound> { X,Y,Z(椅子方块) }
Owner: uuid(可选，第三期)   第一期不写
Layout: compound          最近一次完好布局（D1 补登记，第 11 段；D6 加可选 Seats，§17）
```

- 核心掉落物：`BlockEntityTag{Cables, Layout}`（D1/D6，不带 `RadarSet/Seats/Members`）；放回 = 原版 BlockItem `load(合并)`，线缆偏移相对核心，原处即对上。
- 布局记录物品 `console_layout_record`：物品 NBT `ConsoleLayout` = 与核心 `Layout` 同格式（D6，§17）。

面板 `ConsolePanelBlockEntity`：

```
CoreX/CoreY/CoreZ (可缺省=无核心)
Parts: list<compound> { Cell(b), Type(s), W(b), H(b), State(compound), Label(s) }
```

- 读档兼容：`Type` 未注册 → 该部件丢弃并 `warnOnce`；`Cables` 端点找不到端口 → 丢该线并 `warnOnce`；都不崩。
- 船坞：全部坐标是方块坐标（随船走），不存世界坐标。

### 3.8 同步（独立通道 `radaraddon:console`，PROTOCOL `"1"`，`ConsoleNetwork` 照 `ArrayNetwork` 写法）

| # | 包 | 方向 | 内容 | 频率 / 大小 |
|---|---|---|---|---|
| 0 | `ConsoleActPacket` | C2S | `panelPos, cell(b), action(b), value(f), seq(i)`；action：PRESS/RELEASE/TOGGLE_TO/KNOB_TO/WHEEL_DELTA/CRT_CLICK(u,v 打包进 value)/CRT_SCROLL | 每玩家 ≤ 1/tick（客户端合并增量）；≤ 24 B |
| 1 | `ConsoleTemplatePacket` | C2S | `corePos(l), op(b 0 摆放/1 只接线/2 修复/3 设为完好), templateId(utf ≤32)`（D6，§17） | 点一次一包，每人 ≤ 1 次 / 10 tick；≤ 42 B |
| 2 | `ConsolePanelSyncPacket` | S2C | 一块面板全部 `Parts`（含状态）+ CorePos | 面板部件增删、chunk 开始追踪、读档；≤ 16×~24 B ≈ 400 B |
| 3 | `ConsoleCoreSyncPacket` | S2C | `Members, Cables, Seats, RadarSet` | 图变化 / 开始追踪；≤ 2 KB |
| 4 | `ConsoleValuePacket` | S2C | `corePos, n(b), [panelIdx(b), cell(b), state 紧凑编码]…`（**整合版按面板编址**，见第 12 段） | 只在有部件状态变化的 tick 发，≤ 1/tick/台，典型 4–10/s（有人转手轮时），空闲 0；≤ 160 B |
| 5 | `ConsoleFeedbackPacket` | S2C | `code(b), arg(s)` | 出错时 |
| 6 | `ConsoleSeatPacket` | S2C | `corePos, seatPos, enter(b), facing(b), lock 参数` | 上/下席位 |

- 发送目标：`PacketDistributor.TRACKING_CHUNK`（核心所在块，船坞块同样被追踪，照 `ArrayNetwork.changed`）；核心 `getUpdatePacket()` 返回 null（船坞方块包发不出去，ArrayCoreEntity 已证）。面板同理。
- **CRT 画面不走本通道**：核心复用 `ScanDataPacket.syncToClients`（主通道已有包，key = 核心坐标），客户端 `SensorFeedCache.search(corePos)` 直接可读；观众登记走 `SensorFeedWatchRegistry.watch(corePos)`（CRT 渲染器 inView 时调用，与 `SensorDisplayRenderer.maybeWatch` 同）。主通道**不新增包、不升协议**。
- 改任何包字段 → 升 `PROTOCOL`；注册顺序只能追加。

### 3.9 服务端权威与防作弊

- `ConsoleActPacket` 只带 `(面板, 格子, 动作, 增量/档位, seq)`，**不带绝对雷达参数**（与 TK-005 炮手包同规）。服务端：发送者存活、非旁观、`VsPhysics.isLiveLevel`；面板 BE 存在且有核心；玩家眼睛（船上先 `VsPhysics.pointToWorld`，TK-004 不变量）到格子世界中心 ≤ 6 格，到核心 ≤ 96 格；动作类型与部件类型匹配；值夹限；每玩家每 tick 最多 1 包、seq 单调否则丢弃。
- 部件租约 `ConsolePartLease`（顶层类，照 `TacOsGrabLock`）：拖动类部件（旋钮拖动、手轮、CRT 点击）由首个操作者持有 900 ms 租约，操作中续期；别人操作 → `console.err.busy`（action bar，不发包风暴：客户端本地也判断租约）。开关/按钮不租约，先到先得。
- 所有权：第一期无（创造）。核心保留 `Owner` 键与 `ConsoleAccess.mayOperate(player, core)` 钩子（第一期恒 true），第三期接队伍/IFF。
- 错误码（`ConsoleFeedbackPacket.code`）：1 TYPE_MISMATCH、2 DIR_MISMATCH、3 FANIN_FULL、4 FANOUT_FULL、5 RANGE、6 NO_CORE、7 LIMIT、8 CYCLE、9 BUSY、10 NOT_OWNER、11 NO_ANTENNA、12 TEMPLATE_SPACE（arg = 被占格数）、13 NO_PORT（D2b）、14 NO_LAYOUT、15 CREATIVE_ONLY、16 NO_TEMPLATE（D6）。提示码 0/20..23（D2b）、24 BUILT、25 WIRED、26 REPAIRED、27 PASTED、28 RECORDED、29 RECORD_CLEARED、30 LAYOUT_SAVED（D6，arg = `方块,部件,线,跳过` 或 `方块,部件,线,椅子`）。语言键 `console.err.<name>` / `console.msg.<name>`。

### 3.10 线缆渲染（客户端 `ConsoleCableRenderer`，由核心 BER 一次画全台；**A3 10-29 修订：线走背面**，用户拍板"线做到背面去、正面太挡视野"）

- **实际走线**（`ConsoleCablePath.route`，纯函数，客户端渲染与服务端剪线共用）：端子 → 沿面法线插进本方块（`LIFT + 3 px`，斜台下沿等处按方块边界收短）→ 从**背面**穿出（竖板 / 斜台 = 面朝向反向；台面与核心 = 下方）离表面 `0.04 + 车道 × 0.035`（6 车道，按两端字段确定性取，双端一致）→ 直角线槽到目标方块的穿出点 → 插进目标端子。候选 = 6 种轴序 + 2 种台下走 × 两端各 {默认, 向下} 穿出；评分 = 穿过"正面棱柱"（面前 0.75 格、面内 s,t∈[0,1]）的长度 × 1000 + 主干埋在本台实心方块里的长度，取最小的第一条：**不挡正面是硬条件，其次贴方块外侧走（背后看得见、能按颜色分）**。正前方被本台方块挡住的面（核心贴框架那面等）不算正面棱柱。
- **正面只剩端子插头**（信号色 1.6 px 方柱 + 黑端面，近处才画）；部件下沿的端子座 = 部件网格的一部分（§18）。
- **接线示意**（`ConsoleCableGeometry.ghostPoints` = 旧走法：同面板贴面直线，否则抛物线垂度 0.15 L 封顶 0.6，段数 3..16）：只在任一只手拿线缆 / 剪线钳时（坐在席位上接线同样以手持为准）用 `entityTranslucent` 缓冲半透明画在正面，悬停那条加亮；平时不画。
- **命中**：剪线钳射线（服务端 `ConsoleCables.cutRay`、客户端悬停高亮同规）对每条线同时测"背面走线"与"正面示意"两条折线（胶囊半径 0.1），取最近；端口点选不变（部件格子 / 核心端口座）。
- 外观：A+ 整根信号色方管（上亮下暗），近（< 24 格）4 面且省掉贴面板背面那一面，24–48 格 1 面扁带；V 黑身 + 穿出处琥珀色环；E 脉冲闪白 100 ms。缓存按 `graph.version()` 重建（端点解析不到每 20 tick 重试）；> 48 格不画线，> 96 格整台不画；核心 BER `shouldRenderOffScreen`。
- 船上：全部用核心方块局部坐标画在核心 BER 的 PoseStack 里，不做世界坐标换算（不变量 10）；剪线命中先把折线换世界坐标（TK-004 链）。
- 不改线缆数据模型 / NBT / 网络包（console 协议仍 4）。

### 3.11 借鉴（只借思路，不抄代码；许可证按 10-29 检索，标 ⚠ 的未核实）

| 模组 | 借什么 | 许可证 |
|---|---|---|
| Create（显示链接 / 联动控制器） | 方块+索引发包、每 5 拍心跳、部件按点击位置选中 | MIT |
| Integrated Dynamics（CyclopsMC） | 强类型"值"系统、读/写端口分离、网络按变化传播 | MIT（CyclopsCore 确认；ID 本体 ⚠） |
| CC: Tweaked | 只有原点方块持数据、快照同步+带宽预算、触控事件 `monitor_touch` | CCPL（⚠ 以仓库 LICENSE 为准） |
| OpenComputers | 屏幕多方块上限、远处淡出 | MIT |
| PneumaticCraft: Repressurized | 气压网络"每 tick 全量平衡"而非事件传播；GPLv3 ⇒ **绝不抄代码** | GPLv3（API LGPLv3） |
| Immersive Engineering | 线缆悬链线渲染、线缆类型=颜色、剪线钳交互；自定义许可证 ⇒ 只看效果 | IE 自定义 |
| Control Engineering（malte0811） | 面板上部件矩形命中、旋钮按角度算值 | ⚠ 未查到，开工前看仓库 |
| SAM Simulator（Hpasp） | 拖动当手轮、开关顺序即玩法 | 闭源免费软件，只借操作流程 |

## 4 功能槽 = 由接线决定：核心端口

### 4.1 端口座

核心四个侧面各 4×4 端口座（面 0..3 = FACING 顺时针起：前/右/后/左），每个座子有铭牌贴图（A1 美术）。`(face, cell)` → 端口 ID 的映射写死在 `ConsoleCorePorts`（顶层类，唯一真相）。**未接线的 IN 端口取默认值**，默认全部"关 / 0"，所以**不接线什么都不会发生**（用户要的）。

### 4.2 第一期端口表

| 面 | 格 | ID | 方向:类型 | 范围 / 语义 | 接到现有代码 |
|---|---|---|---|---|---|
| 前 | 0 | `set.pwr` | IN:B | 电源 | `setPowered`（含预热/冷却） |
| 前 | 1 | `set.tx` | IN:B | 发射（false = 开机但不辐射：天线转、无回波） | 新：`RadarSetState.tx`，false 时 `performScan` 跳过并 `RadiatingEmitterIndex.remove` |
| 前 | 2 | `set.range` | IN:N | 档位 0..5 → `{75,500,1500,3500,5000,9000}` | `setSearchRadius` |
| 前 | 3 | `set.gain` | IN:N | 0..1，显示亮度/杂波门限（不进内核） | 同步给 CRT（RadarSet 键 `Gain`） |
| 前 | 4 | `set.mti` | IN:B | 杂波抑制显示开关（内核无玩家 MTI 开关；只影响 CRT 画 `clutter`） | RadarSet 键 `Mti` |
| 前 | 5 | `set.tws` | IN:B | true = 扇扫（TWS），false = 圆扫 | `setRadarMode` |
| 前 | 6 | `set.sector_ctr` | IN:N | 0..360 deg | `setManualScanAngle` |
| 前 | 7 | `set.sector_w` | IN:N | 10..75 deg 半角 | 现 `TWS_HALF_ANGLE` 常量 → 变量，传入 `commandSector` |
| 前 | 8 | `set.az_mark` | IN:N | 0..360 方位标线 | RadarSet 键 `AzMark`（CRT 画线；标记目标用） |
| 前 | 9 | `set.rng_mark` | IN:N | 0..1 距离标线（×量程） | RadarSet 键 `RngMark` |
| 前 | 10 | `set.iff_int` | IN:E | IFF 询问：2 s 内 PPI 显示友军标记 | RadarSet 键 `IffUntil`（gameTime） |
| 前 | 11 | `set.mark` | IN:E | 标记标线交点最近回波为当前目标 | 新：`RadarSetState.selected`（shipId） |
| 前 | 12 | `set.send_fcr` | IN:E | 把当前目标送火控 | 复用 `LockShipPacket.handle` 抽出的服务端方法 |
| 前 | 13 | `set.dlink` | IN:B | 数据链开关 | `DataLinkRegistry.register/unregister` |
| 前 | 14 | `set.bright` | IN:N | 0..1 CRT 亮度 | RadarSet 键 `Bright` |
| 前 | 15 | `set.freq` | IN:N | 装饰：第一期无效，悬停提示"频段由馈源决定" | — |
| 右 | 0 | `out.pwr_ok` | OUT:B | 开机完成 | `isPowered && !warmingUp` |
| 右 | 1 | `out.warming` | OUT:B | 预热中 | `isWarmingUp` |
| 右 | 2 | `out.tx_on` | OUT:B | 正在辐射 | tx && pwr_ok && 有碟 |
| 右 | 3 | `out.ant_ok` | OUT:B | 绑定了可用天线 | `AntennaIndex.findForConsole != null` |
| 右 | 4 | `out.ant_az` | OUT:N | 天线当前方位 deg | 天线 BE 当前朝向 |
| 右 | 5 | `out.jammed` | OUT:B | 被干扰 | `RadarJamRules.suppressed` |
| 右 | 6 | `out.contacts` | OUT:N | 当前回波数 | `scanResults.size()` |
| 右 | 7 | `out.range_m` | OUT:N | 当前量程 m | `getSearchRadius` |
| 右 | 8 | `out.dlink_ok` | OUT:B | 数据链已登记 | DataLinkRegistry |
| 右 | 9 | `out.iff_reply` | OUT:E | 询问后扫到友军时脉冲 | RadarSet 友军表变化 |
| 右 | 10 | `out.tgt_sel` | OUT:T | 当前标记目标 | `RadarSetState.selected` |
| 后 | 0 | `out.video_ppi` | OUT:V | `{corePos, PPI}` | — |
| 后 | 1 | `out.video_a` | OUT:V | `{corePos, A}` | — |
| 后 | 2 | `out.video_b` | OUT:V | `{corePos, B}` | — |
| 后 | 3 | `out.video_e`（A4） | OUT:V | `{corePos, E}`（仰角–距离） | — |
| 后 | 4..15 | FC-2（§21）：4 `ext.fc_man` B、5 `ext.fc_az_rate` N −1..1、6 `ext.fc_el_rate` N、7 `ext.fc_gate` N 0..1、8 `ext.fc_sel` N 0..7 入；9 `ext.fc_ttg` N s、10 `ext.fc_hit` B、11 `ext.fc_miss` B、12 `ext.fc_in_gate` B、13 `ext.fc_az` N、14 `ext.fc_el` N、15 `out.video_fc` V=5 出 | | 火控席 | — |
| 左 | 0..15 | `ext.fc_*`（FC-1，§20）：0 `fc_pwr` B、1 `fc_lock` E、2 `fc_unlock` E、3 `fc_tws` B、4 `fc_guid` N 0..2、5 `fc_wpn` N 0..15、6 `fc_arm` B、7 `fc_fire` E；8 `fc_on` B、9 `fc_locked` B、10 `fc_track` B、11 `fc_quality` N、12 `fc_range` N m、13 `fc_hold` B、14 `fc_ready` N、15 `fc_away` B | IN 0..7 / OUT 8..15 | 火控席 | — |

### 4.3 `RadarSetState`（雷达机状态，D3 从 `SearchRadarBlockEntity` 抽出）

- 顶层类 `RadarSetState`：`powered, warmingUp/warmUpTicks, coolingDown/coolDownTicks, tx, searchRadius, mode(SCAN/TWS), sectorCtr, sectorHalf, iffCode, callsign, boundAnt, antennaExclusive, dlink, selected, azMark, rngMark, gain, bright, mti, iffUntil`；NBT 键 `RadarSet{Pwr,Warm,WarmT,Cool,CoolT,Tx,Range,Tws,SecC,SecW,Iff,Call,AntX/Y/Z,AntEx,DLink,Sel,AzM,RngM,Gain,Bright,Mti,IffU}`。
- `SearchRadarBlockEntity` 改为**内部持有一个 `RadarSetState`，旧 NBT 键原样读写**（旧档不变，`K1 式回归`：旧搜索雷达所有行为与包字节不变，用现有 `ScanDataPacket` 字段逐一对照）。核心也持有一个，用自己的新键。
- `RadarSetDriver`（顶层类）：`apply(level, pos, state, changedPorts)` 把端口值变成 setter 调用，`driveAntenna` 与 `performScan` 由 `SearchRadarBlockEntity` 抽成静态方法 `RadarSetScan.drive/scan(level, pos, state, …)`，两边共用。
- **不碰内核**（PL-005 K1–K3 封存公式与查询入口原样）。

### 4.4 创造模式"一键按模板接好"（D6 已实现，细则与模板格式见 §17）

- 物品 `console_manual` 说明书：右键打开界面，列模板（第一期一个：`search_operator` 搜索员席），图示摆法；按钮"在此核心摆放"（`ConsoleTemplatePacket`）。
- 模板 = 数据文件 `data/radaraddon/console_templates/search_operator.json`：相对核心的面板清单、部件清单、线缆清单（按端口 ID）。服务端校验空间（`TEMPLATE_SPACE`）后放置方块、放部件、接线。只限创造模式。
- 说明书还能"只接线"：台子已搭好、部件已放，按模板补线（端口 ID 匹配即可）。

## 5 席位与贴近视角

- `console_seat` 放置时生成 `ConsoleSeatEntity`（顶层类，仿 bread `Seat2Entity`：无碰撞、不保存到世界、方块破坏即消失）；椅子必须与某台的面板面相邻（≤ 2 格、面板 FACING 朝向椅子），放置时核心登记 `Seats`，不满足 → 拒绝放置（`console.err.no_panel`）。
- 坐下（右键椅子）= 入席：服务端 `ConsoleSeatPacket{enter=true, facing, yawLimit=±45°, pitchLimit=-30..+35°}` → 客户端 `ConsoleSeatView`：视角锁向面板中心（椅子 FACING），鼠标在限幅内移动准星、不转身；按 `Z`（可改键）切换 1.0× / 1.6× 贴近（FOV 缩放，不移动相机位置，避免穿模）；Shift 下席恢复。第一期不做"镜头飞到部件特写"（PL-008 第 5 段取舍 3）。
- 多人：一椅一人（实体乘客）；同台 ≤ 4 席；不同人同时操作不同部件互不干扰；同一部件按 3.9 租约。站着不坐也能用准星操作（距离 ≤ 6 格），席位只是"锁视角 + 算在用"。
- "在用"：`SensorIdlePower.isGuiOrWatch` 扩展为 `|| ConsoleSeats.anySeated(sl, corePos)`；坐着 10 分钟不自动关机（写进 D7 验收）。
- 船上坐标（TK-004 不变量）：乘客坐标在船坞空间；所有距离判定一律 `VsPhysics.pointToWorld(ship, p.getEyePosition())` 后再算；客户端准星射线用 `WorldShipRayClip`（现有）。

## 6 CRT 显示部件

- 每个 CRT 部件 = 客户端一张 `PixelCanvas`（从 `DisplayTexturePool` 借，尺寸：2×2 → 256、3×3 → 384、2×1 → 256×128 需新增矩形画布支持或用 256 方画布裁剪）。渲染在**面板 BER** 里（CRT 属于面板），走 `SensorDisplayRenderer` 同一套门控：`distSq > 96²` 不画；背面且 >16 格不画；`PpiDetail.fromDistSq` 三档 LOD；`inView` 时 `SensorFeedWatchRegistry.watch(源)`；`feedGeneration` 变了才重画并 `upload`。
- 数据来源：V 端口句柄 `{corePos, kind}`；未接线 → 画"无视频"（暗屏 + 噪点）。接线后：
  - **PPI**：`SearchPpiPainter.paint(c, SensorFeedCache.search(corePos), key, palette)`。D4 把 `SearchPpiPainter` 的 `C_*` 常量抽成顶层 `PpiPalette`（`GREEN` = 现值，`AMBER` 新增），画法不改；余辉/拖尾仍走 `PpiTrailStore` + `PpiFx`。
  - **A 显**（幅度–距离）：新 `AScopePainter`，取 `feed.spans`（`RadarSpan`）与 `feed.clutter` 在 `az_mark` 方位 ±半波束内的回波，画成横轴距离、纵轴幅度的曲线，距离标线 `rng_mark` 画竖线。
  - **B 显**（方位–距离）：新 `BScopePainter`，横轴方位（扇扫时只画扇区）、纵轴距离，回波按 `results`/`spans` 画亮块，拖尾复用 `PpiTrailStore`（键加后缀区分）。
- CRT 的其他 IN 端口（部件自带）：`az_mark`/`rng_mark`（N，画标线；通常从核心 `out.*` 或直接从手轮接）、`bright`（N）、`mti`（B，画不画 clutter）、`iff`（B，画不画友军标记）。为少接线，CRT 部件默认把这些读核心 `RadarSet` 同步值（接了线则线优先）——**这是唯一的"不接线也有值"的例外，只影响显示，不影响雷达机**。
- 琥珀/橙参数入口：`PpiPalette.AMBER{bg, diskEdge, disk, diskCore, grid, accent, text, muted, warn, trailMs, glowAlpha, sweepAlpha}`；默认 accent `#FFB030`、余辉 `trailMs` 沿用 2500；**数值由 A2 美术卡定**，代码只留字段。亮度 = `bright × gain` 乘到 alpha。
- 性能：单台 ≤ 6 CRT；每 CRT 每帧最多一次重画（generation 不变不画）；与现有 8×8 屏比，3×3 CRT 像素量 = 384² < 一面 4×4 屏（512²）。

## 7 不变量（以后改代码不能破坏；审查逐条对照）

1. **只有核心 tick**；面板、椅子、部件没有 ticker；线缆图、席位表、雷达机状态只存在核心 BE。
2. **未接线的核心 IN 端口 = 默认关/0**；任何"默认通电"的捷径只允许出现在创造模板里，不允许出现在求值代码里（CRT 显示参数回退核心同步值是唯一例外，且只影响画面）。
3. 信号类型严格相等，`ConsoleSignal` 枚举只追加；端口 ID 字符串是存档接口，不改名。
4. 客户端包只带 `(面板, 格子, 动作, 增量/档位, seq)`，服务端夹限并按 TK-004 规则换算船上坐标后做 6 格 / 96 格判定；不信任客户端绝对雷达参数。
5. 图求值在服务端主线程、全量、确定性；接线时做环检测；拓扑序只在图变时重算。
6. `SearchRadarBlockEntity` 抽状态后旧 NBT 键、`ScanDataPacket` 字段与字节、天线命令优先级不变（回归测试对照）。
7. 主通道不加包、不升协议；操作台包全部在 `radaraddon:console`；核心/面板 `getUpdatePacket()` 返回 null。
8. CRT 画面数据只来自 `SensorFeedCache`（句柄），不通过 console 通道传像素或回波。
9. 不改 Registry ID / 旧 NBT / SavedData；新方块全部 `console_*`；读档遇未知部件或坏线缆只 `warnOnce` 丢弃。
10. VS 船上：渲染用 BE 局部坐标，判定用 `VsPhysics.pointToWorld`；不在线缆/部件代码里出现 `ship.transform` 手写矩阵。

## 8 无效试法（本卡预先排除，写卡人不得再提）

- 用现有「传感器显示器」方块当 CRT → 用户否决（风格 + 多方块规则打架）。
- "放上即默认功能 + 扳手改槽"不接线 → 用户否决（后期复杂系统难做）。
- 变化传播 + 脏标记求值 → 规模太小不值得，且易漏传播；用全量。
- 把线缆端点存在面板 BE → 拆面板时两边都要改，且两端一致性难保证；线缆只存核心。
- 隐式类型转换（B→N）→ 以后端口多了会出现"接错了也不报错"；严格相等 + 转换端子。
- 客户端求值图、服务端只校验 → 多人下两端不一致；服务端唯一权威。

## 9 回归保护（D1–D6 必须交的测试，文件名定死）

- `tools/ai/test_console_graph.py`（D2b 已交，417 项 + 9 变异）：图规则（扇入/扇出/类型/环/上限/幂等）、拓扑序 ≠ 插入序、全量求值确定性、E 脉冲只 1 tick 且扇出共享、N 夹限、输出部件写回、求值时坏线丢弃/未加载跳过、NBT 偏移往返、线上编码、线缆几何与剪线射线。
- `tools/ai/test_console_ports.py`（D2b 已交，310 项 + 6 变异）：`ConsoleCorePorts` 的 `(face,cell)`↔ID 映射无重复、与本卡 4.2 表逐格一致、四朝向点击映射、IN 默认 0。
- `tools/ai/test_radar_set_state.py`：`SearchRadarBlockEntity` 抽状态前后旧 NBT 往返一致、`ScanDataPacket` 字段序一致（在旧代码上失败）。
- `tools/ai/test_console_net.py`：通道包数、顺序、编码往返、`ConsoleActPacket` 夹限与 seq 丢弃。
- `tools/ai/test_console_seat.py`（D5 补登记）：`Seats` 表（≤4/去重/相对偏移）、椅子找面板、TK-004 入席距离（船坞点先换算、失败拒绝）、椅子局部视角限幅（船转向不漂）、FOV、在席判定、包 6 编码；`--old`/`--mutate`。
- `tools/ai/test_console_members.py`（D1 补登记）：成员 BFS、放置判定（两核心/32/64）、核心重算与读档、布局快照、掉落携带、读档核对、通道骨架（包 2/3）。
- `tools/ai/test_console_radar.py`（D3b 补登记，309 项 + 10 变异）：真核心 BE + `ConsoleRadar` + `SensorIdlePower` 跑假世界：未接线全关、4.2 表 16 IN / 14 OUT 逐个接线生效与拆线回默认、面板未加载保持、坐席/CRT 观众不闲置关机与 wake、`RadarSet` NBT、包 7、CRT 接线解析；`--old`/`--mutate`。
- `tools/ai/test_console_template.py`（D6 补登记）：模板 JSON 读取与 30+ 条校验拒收、空地摆放（北/东朝向旋转）、`TEMPLATE_SPACE`/`LIMIT` 全有或全无且不覆盖、重摆幂等、只接线（位置→铭牌→类型配对、不抢已占 IN）、炸块后按快照修复（含椅子、跳过被占格）、"设为完好"、布局记录粘贴（同向/旋转往返相等）、掉落物放回恢复线缆 / 别处修复重建、包 1 编解码与截断；`--old`/`--mutate`。
- `tools/ai/test_console_crt.py`（D4 补登记）：旧墙屏 PPI 像素逐字节不变（基线 vs 现源码 19 场景）、`PpiPalette`/余辉/成像、A/B 显、无视频、V 桩、显示参数回退表、门控与 LOD、CRT 贴图池；`--old`/`--mutate`/`--preview DIR`。
- `tools/ai/test_console_a3.py`（A3 补登记，§18）：部件网格 3D/贴图/LOD/状态角度、端子对端口槽、物品模型、背面走线不进正面棱柱（真模板 32 线 + 5 种布局全配对）、背后可见、两种命中、顶点预算与网格缓存；`--old`/`--mutate`/`--preview DIR`。
- 日志：`[console] <核心坐标> …`（每类 `warnOnce`）。

## 10 复发记录

—

## 11 D1 补登记（10-29，Claude 云会话执行 D1；**待 A 档复核**）

- 方块状态：竖板/斜台 `facing`（水平四向，朝放置者）；台面 `facing`（六向，恒 UP）+ `orientation`（水平，= 放置者视线方向，画面"上"）；核心 `facing`（水平）；框架无属性。API：`ConsolePanelBlock.normal(state)`、`up(state)`、`kind()`（整合后 `ConsolePanelShape` 并入 D2a 的 `ConsolePanelKind.WALL/DESK/SLANT`）、`frameOf(state)`——D2a `ConsoleHit` 用 `frameOf`，不自己读属性。
- BE 类型 ID：`radaraddon:console_panel`（三种面板共用）、`radaraddon:console_core`；菜单 `radaraddon:console_core`（`ConsoleCoreMenu`，开着即天线页"开着界面"）。
- 面板 API：`corePos()`、`powered()`、`rawParts()/setRawParts()`（D2a 换成类型化部件时保留 `Parts` 键）；`setCorePos/clearCoreIf` 包内私有，只由核心与读档核对调用。
- 核心 API：`members()`、`panelCount()/frameCount()`、`membersComplete()`（碰到未加载区块为 false；未加载的旧成员保留，不算拆除）、`conflicted()`、`markMembersDirty()`、钩子 `onMembersChanged(sl, removed, added)`（D2b 在此删线；`removed` 只含确定已断开的）、`captureLayoutIfIntact(sl)`（D2a/D2b/D6 改部件/线缆后调用）、`layout()`、`rawCables()/setRawCables()`、`rawRadarSet()`、`rawSeats()`、`carriedData()`、`mayOperateAntenna(player, core)`（D5 加席位判定）。
- `RadarSet` 内天线键：`AntX/AntY/AntZ`(i)、`AntEx`(b)——与 4.3 同名，D3b 的 `RadarSetState` 直接接管；D1 不写其他键，读到的其他键原样保留。
- 新键 `Layout`（核心）："最近一次完好布局"：`{V(i)=1, Facing(b 核心 facing 2D 值), Time(l), Blocks:[{DX,DY,DZ(i 相对核心), S(NbtUtils 方块状态), Parts(list 可缺)}], Cables(list 副本)}`。规则：只在当前成员**不缺快照里任何方块**时前进（被拆/被炸后停在缺块前那一版）。D6 修复/布局记录物品读它；D6 若要"确认当前为完好"，自己加入口。
- 掉落携带：核心物品 `BlockEntityTag{Cables, Layout}`（不带 `RadarSet`/`Seats`/`Members`；天线在拆除时已释放）。生存/爆炸走战利品表 + `ConsoleCoreBlock.getDrops` 写入；创造模式有数据时主动掉一个（同潜影盒）。放回 → 原版 BlockItem 写回 BE。无数据时掉普通可堆叠物品。
- **建议（待 A 档定）**：3.7 `Cables` 端点 `AX/AY/AZ` 存**相对核心的偏移**而非绝对坐标——VS 组装把方块搬进船坞后绝对坐标全变；相对偏移还能让带数据的核心"放回原处"在船上也成立。
- 天线：`AntennaBindOps.Kind.CONSOLE` 追加在末尾（天线 BE 以名字存 `ExclKind`，只能追加）；`kindOf/boundOf/exclusiveOf/setBind/menuPos`、`AntennaIndex.boundOf/isSearchConsole`（核心算搜索台，不自动拿只给火控的碟）已接；`operatesConsole` 对核心认 96 格内（`ShipBlockAccess.isPlayerNear`，船上按世界坐标）、同船、开着核心面板。
- 通道：`ConsoleNetwork` 编号常量 `ID_ACT=0…ID_SEAT=6`，D1 只注册 2/3；包 2 的「原样 NBT」已被整合版取代（第 12 段），包 3 = `pos, Members(long[] ≤256)`；后续卡改字段即升 `PROTOCOL`。区块开始追踪（`ChunkWatchEvent.Watch`）补发两包。
- 日志/静态：`ConsoleLog.warnOnce(kind, core, msg)` → `[console] <x, y, z> …`；`ConsolePanelAudit` 读档核对队列；两者 `ServerStoppedEvent` 清空（`ConsoleEvents`）。
- 两核心（指令/结构/组装绕过放置判定）：`asLong` 小者保留成员，大者成员清空并 `conflicted()`，`warnOnce("two_cores")`。

## 12 PL-008 整合登记（10-29，`feat/pl008-int` = integrate + D1 + D2a + D3a；**待 A 档复核**）

- 骨架：面板/核心/通道以 D1 为准，D2a 部件层接入；`ConsoleD1Stub` 删除，`ConsolePanelShape` 并入 `ConsolePanelKind`。面板 BE 同时持有 D1 的 `CorePos`/读档核对/`setCorePos`（包内）与 D2a 的类型化 `Parts`、租约、脏格、面坐标系；`rawParts()/setRawParts()` 保留为 NBT 视图。
- 新 API `ConsolePanelBlockEntity.partsChanged()`：部件增删后调用 = 存盘 + 包 2 + 所属核心 `captureLayoutIfIntact`。操作值变化（旋钮等）不推进快照。
- 台级 128/6 统计：面板有核心 → `ConsolePartCensus.ofMembers(core.members())`（框架桥接算同一台）；未通电面板退回面相邻 BFS。
- 外形：台面整格（去掉 D1 的 12 px；D2a `ConsoleFaceFrame` 台面在 y=1，A1 改高度须同步改 DESK 原点与 `test_console_parts` 台面段）；斜台 = D2a 4 级台阶碰撞箱 + 台阶模型。方块状态：竖板/斜台 `facing`，台面 `facing=up` + `orientation`（D1）。
- 通道 `radaraddon:console` PROTOCOL **"2"**（D2b：包 3 加 Cables、包 5 新增、CRT 状态加 `Video` 字段改了包 2/4 编码；"1" 从未部署）。只在 `ConsoleContent` 通用 setup 注册一次。

| # | 包 | 方向 | 状态 | 线上格式（整合版） |
|---|---|---|---|---|
| 0 | `ConsoleActPacket` | C2S | 已注册（D2a） | `panelPos(l), cell(b), action(b 0..7，7 = CONFIG_TO), value(f), seq(i)` = 18 B；坏格子/动作/NaN 解码即拒 |
| 1 | `ConsoleTemplatePacket` | C2S | 预留 D6 | — |
| 2 | `ConsolePanelSyncPacket` | S2C | 已注册（D1 号 + D2a 编码） | `panelPos, hasCore(bool)[, corePos], n(b ≤16), n×{cell(b), typeId(utf≤32), w(b), h(b), label(utf), state(按类型紧凑)}`；触发：`setCorePos` 变化、`partsChanged`、区块开始追踪（只在 `ConsoleEvents.onWatch`） |
| 3 | `ConsoleCoreSyncPacket` | S2C | 已注册（D1+D2b） | `corePos, Members(long[] ≤256), n(varint ≤192), n×{A 端, B 端, T(b)}`（端 = `dx,dy,dz(b), core(bool), code(b)[, port utf≤24 部件端]`；核心端的 id 由 code 还原）；192 线 ≤ 3.9 KB，典型 < 1 KB；D5/D3b 加 `Seats/RadarSet` 再升协议 |
| 4 | `ConsoleValuePacket` | S2C | 已注册（D2a） | **按面板编址**：`panelPos, n(b), n×{cell(b), typeIdx(b), state, leaseEntity(varint)}`，≤ 1 包/tick/面板。理由：不依赖客户端成员表顺序、未通电面板也能同步；若要按台合包须升协议 |
| 5 | `ConsoleFeedbackPacket` | S2C | 已注册（D2b） | `code(b), arg(utf≤48)`；错误码 1..13 按 3.9（13 NO_PORT 追加），提示码 0 CONNECTED / 20 SELECTED / 21 CANCELLED / 22 CUT / 23 EXISTS；`ConsoleActServer` 的反馈也改走它 |
| 6 | `ConsoleSeatPacket` | S2C | 预留 D5 | — |

- D3a：`SearchRadarBlockEntity` 状态在 `set`（`RadarSetState`）；源码契约测试 `test_iff_registry` 的 `this.iffCode` 已改为 `set.iffCode`。D1 改了 `AntennaIndex`，`test_airborne_ant` 替身补 `Kind.CONSOLE` 与核心桩。
- 回归：`test_console_members.py` 末段 15 项 "int:" = 两边功能同在（D1 通电/切断/快照 + D2a 类型化部件/包 2/包 4/统计/读档丢弃）；在 D1 或 D2a 单独分支上都过不了。

## 13 D2b 接线登记（10-29，Claude Fable 云会话代执行；分支 `feat/pl008-d2b-wiring`，基于 `feat/pl008-int@adb5dfc6`；**待 A 档复核**）

- 类：`ConsoleSignal`（枚举 B/N/E/V/T/D/P，ordinal = `ConsolePartPortSpec.SIG_*`，只追加）、`ConsoleCableEnd`/`ConsoleCable`/`ConsolePort`（record）、`ConsoleCorePorts`（4.2 表唯一真相）、`ConsoleGraph`（边表 + 拓扑序缓存 + 全量求值，纯 Java）、`ConsoleGraphHost`（核心 BE 实现）、`ConsoleCoreInputs`（求值输出）、`ConsolePartPorts`（部件端口纯函数）、`ConsolePortLookup`（端点/点击 ↔ 端口，读世界）、`ConsolePortGeometry`/`ConsoleCablePath`/`ConsoleCableGeometry`（端口位置、悬链线、射线剪线）、`ConsoleCables`（服务端接线/剪线入口）、`ConsoleCableItem`/`ConsoleCutterItem`、`ConsoleFeedbackPacket`(5)、`ConsoleVideoHandle`（D4 用）；客户端 `ConsoleCableRenderer`（核心 BER）、`ConsoleClientCable`（已选/悬停/HUD）。
- **线缆端点存相对核心的偏移**（§3.7 的 `AX/AY/AZ` 等键名不变，语义 = 偏移；采纳 §11 建议）：VS 组装后仍对得上；核心掉落物带 `Cables` 放回即恢复。`AC`：部件端 = 左下格 cell，核心端 = face×16+cell。
- **环的定义**：核心按"OUT = 源 / IN = 汇"拆成两个虚节点，**"核心 OUT → 部件 → 核心 IN"不算环**（§3.3 原文说可能成环，以本条为准）；只有端子链能成环，接线时 DFS 拒绝；手改存档里的环在求值时整环删除并 `warnOnce`。
- 求值细节：线按"源节点拓扑序 + 插入序"处理（图变才重算）；E 上升沿按**源端口**判一次，同源扇出共享同一脉冲；N 按汇端口范围夹限；T 句柄在端子存 `Ref`(long)，图内以 double 传递；V 值 = kind（1 PPI / 2 A / 3 B），写进 CRT 状态 `Video`（新同步字段，D4 用 `ConsoleVideoHandle.of(panel, crt)` 取 `{corePos, kind}`）。断线 / 拆部件 / 拆面板后输出部件的 IN 写回默认值。
- 求值时校验：部件端口没了 / 类型变了 → 当场删线 + `warnOnce("cable_drop:…")`；面板区块未加载 → 跳过不删。接线端子 `CONFIG_TO` 改类型、Shift 拆部件、成员断开（`onMembersChanged`）三处主动删线，不等求值。
- 核心 OUT 在 D2b 只有常量默认（`ConsoleGraphHost.coreOut` = `Spec.dflt`，V 端口 = kind）；D3b 覆盖它读 `RadarSetState`，并用 `core.inputs()`（`ConsoleCoreInputs.value/bool/pulse/changed/connected`）喂 `RadarSetDriver.apply`。"无人看时降到每 20 tick 求值"（§3.5）留给 D3b/D5（要 `SensorTickGate` + 席位）。
- 端口命中：部件多端口沿占位**下沿从左到右平分槽位**（按命中点横向位置选，HUD 显示所选端口）；核心端口座面 0..3 = FACING 起**自上看顺时针**（北向核心：前北 / 右东 / 后南 / 左西），每面当一块朝外竖板算格子。
- 颜色（A1 方案 A+）：B 黄 `#C9A227`、N 蓝 `#2F6FA8`、E 红 `#C4392C`（A1 的"PWR"色，D0 无电源线故给脉冲）、V 黑身 `#2E302D` + 琥珀环 `#E0902A`、**T 暗紫 `#4A2A6A`**（A1 未画，D2b 定）；§3.2 表颜色列以本条为准。端子座圈同色。
- 渲染：同面板两端贴面直线，其余抛物线近似悬链（垂度 0.15 L 封顶 0.6，段数 3..16 随长度，24 格外只取首中尾）；E 线脉冲闪白 100 ms（客户端按源按钮同步状态判上升沿，不求值）；折线缓存按 `graph.version()` 重建，端点解析不到每 20 tick 重试；> 48 格不画线，> 96 格不画；核心 BER `shouldRenderOffScreen`，包围盒 = 成员并集 +1。
- 交互：线缆右键端口 A → `SELECTED`（服务端存待选，30 s 超时；客户端只在收到 SELECTED 后高亮）→ 右键端口 B → 建线 / 错误码；Shift 右键取消；剪线钳右键端口删全部线，否则按"眼睛 → 命中点"射线（世界坐标，TK-004 链）与点击方块 ±2 格内各台线缆求交（半径 0.1）剪最近一条；右键空气按视线剪，候选台以脚下方块为中心（船上此分支找不到船坞方块，运行待验）。距离：眼到点击方块 ≤ 6、到核心 ≤ 96。
- 错误码追加 13 NO_PORT；提示码 0/20/21/22/23（包 5 表）。语言键 `console.port.<owner>.<id>`（owner = 部件类型 ID，三种 CRT 合 `crt`，核心 `core`）。
- 新物品 `console_cable`、`console_cutter`（创造模式不消耗）。无新方块、无新 BE。
- 回归：`test_console_graph`（417 + 9 变异 KILLED）、`test_console_ports`（310 + 6 变异 KILLED）、`test_console_members` 加 "d2b:" 段（107）、`test_console_net` 加包 5 与 `Video` 字段（366）；`--old` 在 `adb5dfc6` 上 EXPECTED-FAIL。

## 14 D4 CRT 登记（10-29，Claude 云会话执行 D4，分支 `feat/pl008-d4-crt`；**待 A 档复核**；§13 = D2b 登记；D5 登记见 §15）

- 调色板：`client/display/PpiPalette`（§6 字段表 + 抽出的全部内联色）。`GREEN` = 墙屏旧值（逐个等于抽取前字面量，`phosphor == null` 走旧画法）；`AMBER` = A2 α（#FFA826 / #0E0B07 / a 0.35 τ1 0.08 s τ2 1.6 s / 尾迹 0.55 / 峰 0.85 / 扫描线 12% / 玻璃 6% / 辉光 1 px）；`CRT_GREEN` = 绿色备选。CRT 调色板由 `PpiPalette.crt(id, CrtPhosphor)` 推出，**A2 改选只换 `AMBER` 一行数值**。`trailMs` 沿用 2500。
- 余辉与成像：`CrtPhosphor.persist/ageAt/tailAlpha/level/finish`。亮度 = `level(bright × gain) = 0.4 + 0.6·b`（不会全黑）。`finish` 只看颜色不看 alpha → CRT 画法里半透明元素必须 `blend`（`PixelCanvas.fill/line/hLine/vLine` 是写入）。
- 画法入口：`SearchPpiPainter.paint(c, f, key, PpiPaintOpts{palette, clutter, iffMarks})`（旧 3 参 = `LEGACY`）；`AScopePainter.paint(c, f, key, CrtView, nowMs)`、`BScopePainter.paint(...)`、`CrtOverlay.noVideo/ppiMarks`。**画什么由视频句柄的种类决定**（PPI 屏接 `out.video_a` 就画 A 显）。
- 角制：`az_mark`、`set.az_mark` = PPI 数学角（0 = 东、90 = 南，与 `scanAngle`、`set.sector_ctr` 同）。B 显圆扫窗口中心 = 标线，未设 = 正北（270）。
- V 句柄：`client/console/ConsoleVideoRef{corePos, ConsoleVideoKind}`；`ConsoleVideoKind.corePort` = `out.video_ppi/a/b`（§4.2）。解析口 `ConsoleVideoSource.Resolver{video, wired}`，现为桩（面板有核心 → `{corePos, 部件本色}`、显示参数一律未接线）；**D2b 用 `setResolver` 换成按线缆解析**。
- 显示参数回退（D0 ③，不变量 2 的唯一例外）：`ConsoleCrtParams.resolve` = 接线值 > 核心同步 `RadarSet{Gain,Bright,Mti,AzM,RngM,IffU}` > 中性（核心未同步：无标线、MTI 关、IFF 关、亮度 = 部件 `Bright`、增益 1）。核心 `AzM`、`RngM` 都为 0 视为未设。客户端缓存 `ConsoleCoreDisplayCache.put(core, radarSet)` 由 D2b 的包 3 调。`az_mark/rng_mark/mti/iff` 接线值不在 D2a 部件同步字段里：D2b 加字段（升 console 协议）或随包 3 下发。
- 门控：`ConsoleCrtGate.decide(distSq, front, inView, w, h)`：>96 格 / 背面 / 视锥外 >16 格不画，视锥外 ≤16 只画旧帧；LOD `PpiDetail.fromDistSq` 三档 → 贴图 ×1/×0.75/×0.5、重画 100/150/300 ms；贴图 = (格数 − 0.4) × 160 px，单边 ≤ 384：2×2 = 256²、3×3 = 384²、2×1 = 256×96。前/背面与视锥用 BER PoseStack 变换后的相机相对坐标判（船上含 VS 变换，不手写船矩阵）。
- 贴图：`PixelCanvas(w, h)` 矩形（`size` = 宽）+ `get`；`DisplayTexturePool.crtTexture`：独立 LRU 24 张（不挤墙屏 16 张）、首帧必画、只在可见时按代号/间隔重画、**每 16 ms ≤ 3 块重画**、`clearAll` 一并释放。同核心 + 种类 + 显示参数 + 尺寸共用一张。PPI/A/B 动画态键 = 核心坐标 y + 1024（不与墙屏同源抢动画态；x/z 不变保证 VS 船头查找仍在同一船坞区块）。
- 网络/存档：无新增（console 协议、主通道 251/372、NBT 均未动）。观众登记复用 `WatchSensorFeedPacket(corePos)`，每源 2 s 一次。

## 15 D5 席位登记（10-29，Claude 云会话执行 D5，分支 `feat/pl008-d5-seat`；**待 A 档复核**；合并后 console 通道注册 0/2/3/4/5/6，协议 2）

- 方块 `radaraddon:console_seat`（无 BE 无 ticker，`facing` = 坐下看的方向 = 放置者视线）；实体 `radaraddon:console_seat`（`ConsoleSeatEntity`，`noSave`，**入席时生成、离席即消失**——偏离 §5"放置时生成"，理由：不存档、无闲置实体、读档无孤儿）。
- 椅子找面板：正前 1 格同高 → 1 格高 1 → 2 格同高 → 2 格高 1；竖板/斜台法线须 = 椅子朝向反向，台面只接同高；面板须已通电。不满足 `console.err.no_panel`；满 4 席 `console.err.seat_full`；有人 `console.err.seat_taken`；`ConsoleAccess.mayOperate` 拒绝 `console.err.not_owner`。
- 核心 `Seats` = `[{DX,DY,DZ(i)}]` **相对核心**（同 §11 线缆建议，VS 组装后仍成立）；"谁坐着"不存档，`ConsoleSeats` 用实体实时查；核心成员重算末尾 `ConsoleSeats.validate` 删已不是椅子的条目（未加载的留着）。
- 坐标：入席距离 = `ConsoleActServer.playerEyeWorld` 与椅子中心 `blockPointWorld` 都过 `inWorld` 后 ≤ 6 格，任一失败拒绝；视角基准与限幅**在椅子局部**（椅子/面板/乘客同坐标系，客户端不做世界换算——船转向不漂的前提，见任务卡 R1）。
- 视角：yaw 基准 = FACING（S0/W90/N180/E270），pitch 基准 = 眼位（椅子 +1.37）到面板面中心；限幅 ±45 / −30..+35，在 `RenderTickEvent` START 夹（Forge 47.2.0：`turnPlayer` 之后、`GameRenderer.render` 之前）；Z（`key.radaraddon.console_zoom`）FOV ÷1.6；下席恢复坐前 yaw/pitch。
- 下席：Shift（原版）、死亡、旁观、断线（`PlayerLoggedOutEvent` 先 `stopRiding`，早于 `PlayerList.save`）、椅子拆/核心没了或不再登记（实体 tick，20 tick 复核）→ `EntityMountEvent` 发包 6 exit。坐着 Shift 被原版占用：坐着不能 Shift+滚轮/Shift+右键拆部件。
- 包 6 `ConsoleSeatPacket` S2C：`corePos(l), seatPos(l), enter(bool), facing(b 0..3), basePitch(f), yawLim(f), pitchUp(f), pitchDown(f)` = 34 B；console 通道 **PROTOCOL "1" → "2"**（与并行 D2b 撞号时合线取下一个号，均未部署）。
- 接口：`ConsoleSeats.anySeated(sl, corePos)`（D3b "在用"）、`ConsoleSeats.isSeatedAt(player, corePos)`（已接 `mayOperateAntenna`）、`ConsoleSeatView.active()/zoomed()/corePos()`（A3）。

## 16 D3b 雷达机登记（10-29，Claude 云会话代执行 D3b，分支 `feat/pl008-d3b-radar`，基于 `feat/pl008-int@ababc64a`；**待 A 档复核**）

- 类：`ConsoleRadarPorts`（纯：`offState` 全关起步 / `changedInputs` / `out` / `pickMark`）、`ConsoleRadarLive`（OUT 用实况快照）、`ConsoleRadar`（`RadarSetHost`，键 = 核心坐标，tick 照 `SearchRadarBlockEntity.tick`，扫描/发包走 D3a `RadarSetScan`）、`ConsoleRadarSyncPacket`（包 7）；客户端 `ConsoleCrtWires`（纯）+ `ConsoleWireResolver`（`ConsoleClientSetup` 装入，替换 D4 桩）。
- 核心 tick：成员 → 图求值（**无线缆也求**，拆最后一根线才能回默认）→ `ConsoleRadar.apply`（`changedInputs` → `RadarSetDriver.apply`）→ `ConsoleRadar.tick` → 包 7（变了才发）→ 天线名录。OUT = 上一 tick 末 `RadarSetState` + `ConsoleRadarLive`（§3.5）。客户端 ticker 只按包 7 镜像转碟（同搜索雷达 `clientMirror`，船坞方块包发不出去），不求值不扫描（不变量 1 的客户端解释）。
- **核心雷达机全关起步**：`powered/tx/dlink=false`、量程 0 档（75）；`RadarSet` 读档缺键 = 关（D1 时代只有 `Ant*` 的档读入即全关）。读档后第一次求值把 13 个 B/N IN 端口全交一遍 Driver（未接线 = 默认）。
- **"接着线但本拍没喂到"= 保持**（部件面板区块未加载，求值跳过）：不当拆线、不回默认；真拆线 / 剪线才回默认。
- `set.tx=false`：开机转天线，不进 `RadiatingEmitterIndex`、注销数据链、清回波、不调 `refreshIffFriends`（不辐射就没有 IFF 友军回波）。量程按档位存 `searchRadius`，不被碟口径永久削（显示仍 `RadarSetEmit.radius` 取小）；`out.range_m` = 档位量程。
- `set.mark`：`RadarSetHost.markTarget()`（默认 0）；核心 = 方位标线（PPI 数学角）× 距离标线（× 显示量程）交点最近回波，没有回波 = 0。`set.send_fcr` 照 D3a `LockShipPacket.handOff(…, null)`。`set.sector_w` 未接线 = 端口默认 0 → 夹到 10°（不是 75°）——模板必须接。
- OUT：`pwr_ok`=active、`warming`、`tx_on`=tx∧active∧有馈源碟、`ant_ok`=findForConsole≠null、`ant_az`=碟视线 `ScanContext.headingOf`（关机也读）、`jammed`=active∧压制、`contacts`、`range_m`、`dlink_ok`=本核心坐标的数据链条目在有效期、`iff_reply`=IFF 询问窗口内有友军回波（E 上升沿一次）、`tgt_sel`=`selected`；V 端口 = 种类常量。
- 在用 / 闲置：`SensorIdlePower.isGuiOrWatch` 末尾加 `ConsoleSeats.anySeated`（只读已有 BE），`menuPos` 认 `ConsoleCoreMenu`；`sleep` → `core.idleSleep()`（关机；拨杆仍开不会自己再开）；`wake` → 只在 `set.pwr` 接着且为开时开机。CRT 观众经 `WatchSensorFeedPacket`（加核心分支 `syncToPlayer`）登记 = 在用。
- 数据链：`RadarSetScan.publishLink`（Kind SEARCH，默认呼号 `SR-…`，键 = 核心坐标）；关机 / 不发射 / `dlink=false` / 拆核心注销。
- 通道 `radaraddon:console` **PROTOCOL "3"**：包 7 `ConsoleRadarSyncPacket` S2C = `pos(l), flags(b: 1 active/2 warm/4 cool/8 tx/16 mti/32 tws/64 dlink), range(varint), gain, bright, azMark, rngMark, sectorCtr, sectorHalf(f), iffUntil(l)` = 42..44 B，状态变化的 tick 发（≤1/tick/台）+ 区块开始追踪补发；客户端 → `ConsoleCoreDisplayCache.put`（D4 回退表的 `RadarSet` 键）+ 核心 `clientMirror`。CRT 同步字段追加 `AzMark(angle), RngMark(unit), Mti, Iff`（包 2/4 编码变）。注册 0/2/3/4/5/6/7（1 留 D6）。主通道 251 / 372 不变。
- CRT 解析：视频 = CRT 状态 `Video`（图写、拆线回 0）→ `{面板核心, PPI/A/B}`；显示参数 = 客户端线缆表（包 3）里该 CRT 端口**有入线**才用接线值，否则 null → `ConsoleCrtParams` 回退包 7 状态（D0 ③ 成立）。
- 未做：§3.5"无人时每 20 tick 求值"（按钮 2 tick 弹起会被吃掉；全量 ≤ 1k 次运算/tick 在预算内），留 MSPT 实测后再议。
- 给 D6：`core.radarSet()/radar()/radarLive()/inputs()`、`ConsoleRadarPorts.offState()`、端口 ID 表；模板注意 `set.range` 用 6 档旋钮、`sector_ctr/sector_w/az_mark` 用手轮（N 端口按汇端口范围夹限、不缩放）。


## 17 D6 说明书 / 模板 / 布局保存与修复登记（10-29，Claude 云会话执行 D6，分支 `feat/pl008-d6-template`，基于 `feat/pl008-int@b6dd3b45`；**待 A 档复核**）

- 类（`console/`）：`ConsoleBlueprint`（图纸：方块/椅子/部件/线缆相对核心 + 作图朝向；核心 `Layout` NBT ↔ 图纸；旋转）、`ConsoleTemplate`（模板 JSON → 校验 → 图纸，纯 Gson）、`ConsoleTemplates`（数据包 `console_templates/` 读入，随 `/reload`）、`ConsoleBuild`（摆放 / 只接线 / 修复 / 粘贴，经 `ConsoleBuildSite` 改方块）、`ConsoleBuildWorld`（真世界实现）、`ConsoleTemplatePacket`（包 1）、`ConsoleTemplateServer`（包 1 服务端）、`ConsoleManualItem`、`ConsoleLayoutItem`、`ConsoleTemplateContent`/`ConsoleTemplateEvents`；客户端 `ConsoleManualScreen`（琥珀 α #FFA826 / 底 #0E0B07）。
- 新物品（新 ID，无配方，第一期只创造模式）：`radaraddon:console_manual`、`radaraddon:console_layout_record`。无新方块、无新 BE。
- **说明书**：右键核心（或本台面板）开界面；四个入口 = 包 1 `op`：0 摆放模板、1 只接线、2 修复、3 设为完好布局。服务端门槛：创造模式（`instabuild`）、核心存在、`ConsoleAccess.mayOperate`、眼睛到核心 ≤ 8 格（两点先换世界坐标，TK-004）、每人每 10 tick 一次。
- **摆放（TEMPLATE）**：全有或全无——任何一格（方块或椅子）被占 / 未加载 → `TEMPLATE_SPACE`（arg = 格数）；加上后超 32 面板 / 32 框架 / 128 部件 / 6 CRT / 192 线 → `LIMIT`；都不放。已是同种同朝向的方块（`SAME`）沿用；已有的同格同类部件保留；已接的线幂等。所以对完好的台子再摆一次 = 什么都不变，对缺块的台子 = 只补缺口。
- **修复（REPAIR，核心快照）/ 粘贴（PASTE，布局记录）**：只在能放处放（空气 / 可替换且无实体挡），其余跳过计数；面板/框架过 `ConsoleMembers.judge`，椅子过 `ConsoleSeats.placeCode`，部件过 `ConsolePanelParts.canPlace` + `ConsolePartCensus.allows`，线过 `ConsoleGraph.connect`（扇入 1 / 扇出 8 / 无环 / 192）——**从不覆盖方块、从不顶掉部件、从不抢已接的 IN 口**。部件按快照状态（档位、亮度、拨杆位置…）补回。顺序：方块（从核心 BFS 向外）→ 立即重算成员 → 部件 → 线 → 椅子；摆放期间 `holdLayout` 暂停快照，结束推进一次。
- **只接线（WIRE）**：图纸部件 → 实际部件：同位置同格同类型 → 同铭牌（`Label`）同类型 → 同类型按成员序第一个没用过的；按端口 ID 接，不动已有线。玩家自搭的台子给部件起名（铁砧改名 = `Label`）即可精确配对。
- **快照规则（D6 修订 §11）**：`Layout` 加可选 `Seats[{DX,DY,DZ,F(b 2D)}]`；"完好"= 快照里的方块**和椅子**都在。故意拆小了台子（快照会冻在旧版）→ 说明书"设为完好"（`saveLayoutNow`，成员全加载时）把当前台子定为新快照。部件增删、接线剪线在完好时照常推进快照；操作值（拧旋钮）不推进。
- **布局记录物品**：空记录右键核心 / Shift 右键核心 = 存当前整台（`buildLayout`，不管完好与否；物品 NBT `ConsoleLayout`，同 `Layout` 格式）；有记录右键另一个核心 = 粘贴；右键普通方块 = 在点击面放一个朝向放置者的新核心再粘贴；Shift 右键空气 = 清空。只认 `radaraddon:console_*` 方块，离核心 > 64 的条目丢弃（手改 NBT 防护）。
- **旋转**：图纸记作图时核心朝向；摆到朝向不同的核心时顺时针转 `quarterTurns` 个 90°：偏移 (x,z)→(−z,x)、竖板/斜台 FACING、台面 ORIENTATION、椅子 FACING 一起转；部件格子是面内坐标、核心端口码是相对 FACING 的面序号，都不变。
- **掉落物**：D1 已有 `BlockEntityTag{Cables, Layout}`；D6 验证放回原处 32 线全恢复、放到别处线丢弃但带着的 `Layout` 可修复重建（`test_console_template` I 段）。
- 网络：console 通道 **PROTOCOL "3" → "4"**（注册包 1；反馈码追加 14..16 / 24..30），0..7 全部注册；主通道 251 / 372 不变；未部署过。
- 语言：zh_cn/en_us 补齐全部 `console.*` 键（新 34 键 + 改 `console.err.template_space`（带格数）与 `console.err.limit`（通用上限文案））；`console.template.<id>` 与 `.l1..l4` 是说明书里的模板名与摆法说明。

### 17.1 模板 JSON 格式 1（第一期搜索员席；第二期火控席复用同一格式）

文件 `data/<ns>/console_templates/<id>.json`，`<id>` = `[a-z0-9_]{1,32}`（= 说明书里的模板 ID，`ConsoleTemplates.BUILTIN` 列出），坏模板记一行 `[console] template <id> rejected: <原因>` 后跳过。

```json
{ "format": 1, "core_facing": "north",
  "blocks": [ {"id": "d1", "kind": "desk|wall|slant|frame", "at": [dx, dy, dz], "facing": "south"} ],
  "seats":  [ {"at": [dx, dy, dz], "facing": "south"} ],
  "parts":  [ {"id": "pwr", "on": "d1", "type": "toggle2", "cell": [cx, cy], "size": [w, h], "label": "PWR", "state": {"Pos": 1}} ],
  "cables": [ {"from": "pwr.on", "to": "core.set.pwr"} ] }
```

- 坐标相对核心，按 `core_facing` 作图（摆放时随核心朝向旋转）。`facing`：竖板/斜台 = 面法线（朝操作员）；台面 = 画面"上"（操作员看出去的方向）；椅子 = 坐下看的方向；框架不写。未知顶层键（如 `_comment`）忽略。
- `parts`：`on` 必须是面板的 `id`；`type` = §2 部件 ID；`size` 缺省取类型默认（3×3 PPI 写 `[3,3]`）；`label` ≤ 12 字符（铭牌部件即显示文字；也是"只接线"的配对键）；`state` 只能写该类型的同步字段（§2 状态列），按字段类型夹限（旋钮 `Detents` 只能 0 或 2..12，端子 `Type` 为信号码 0..4）。创造模板可以让拨杆起始为开（不变量 2 唯一允许的"默认通电"）。
- `cables`：`from` 必须是 OUT、`to` 必须是 IN；端点 `部件id.端口id` 或 `core.<§4.2 端口 ID>`；按真接线规则逐条接（类型严格相等、扇入 1、扇出 8、无环、≤ 192）。
- 校验：全部方块经面相邻（框架桥接）连到核心、面板/框架 ≤ 32、深度 ≤ 64、部件 ≤ 128 / CRT ≤ 6、格子不越界不重叠、id 不重复、椅子 ≤ 4 且正对模板里某块面板（§5 找面板规则）。
- 第二期火控席：只需新文件（E 显、跟踪手轮、`ext.*` 端口出现后照样用 `core.<id>` 引用）；若要跨台端子、外部设备绑定，再加可选键并升 `format`。

### 17.2 `search_operator`（第一期唯一模板）

核心北向作图：核心左侧 4 列 —— 下排框架 `(−1..−4,0,0)`、前排台面 `(−1..−4,0,−1)`（画面"上"朝南）、上排竖板 `(−1..−4,1,0)`（朝北）；椅子 `(−2,0,−2)`、`(−3,0,−2)` 朝南。核心前/右/后三面端口座露在外面（左面 `ext.*` 贴着框架）。40 部件 / 3 CRT / 32 线：前面 16 个 IN 全接（`set.range` ← 6 档旋钮，`set.sector_ctr/sector_w/az_mark` ← 手轮，`set.sector_w` 起始 45°；PWR/TX 拨杆起始为开），右面 11 个 OUT + 后面 3 个视频全接（`out.iff_reply` → E 型端子、`out.tgt_sel` → T 型端子，给第二期接走）。附近有带馈源的搜索天线（自动就近或天线页绑定）即坐下见回波。

## 18 A3 美术落地登记（10-29，Claude 云会话执行 A3，分支 `art/pl008-a3-aplus-3d`，基于 `integrate-20261014@792bf38c`；**待 A 档复核**）

- 用户拍板（10-29）："a➕ 但是这个线能不能做到背面去 在正面太挡视野了 而且重申一下这些部件都是3D的而不是2d贴图"。CRT 余辉沿用 α。卡：[A3](../../docs/ai/tasks/2026-10-29-pl008-a3-aplus-3d.md)。
- **部件网格**：纯类 `client/console/ConsoleMesh`（仿射姿态栈 + 方体 / 多边形柱 / 圆环 / 方管 / 四边形，全部带 UV 与法线，贴面底面不出）+ `ConsolePartMesh`（13 种部件，尺寸按 A1 §3.2，px = 1/4 格）。状态全用几何：旋钮 `135 − 270·Val`°、手轮 `−Ang`、拨杆 ±30° 绕 X（负 = 上 / 开）、按钮帽下沉 0.75 px + 按下贴图、表针 `50 − 100·f`°、灯亮 = 发光顶点（满亮度光照）、数码 = 七段发光片。LOD：2（< 24 格）全细节 + 端子座、1（< 48）8 边、表头 / 数码并成一块、0 只留主体与状态件；圆柱 12/8/6 边。
- **输出**：`ConsoleMeshSink` → `ConsoleMeshVertices`（方块图集 `entityCutoutNoCull`，与旧占位同一缓冲，**不加 draw call**；图集 sprite 懒刷新）。`ConsolePartMeshCache`：键 = 类型 + 尺寸 + LOD + 通电 + 同步状态（内容相等），LRU 256，命中只回放顶点。
- **贴图**：`textures/block/console/` 下 30 张（A+ 草稿 `panel_face/desk_face/panel_side/core_front` + `frame/seat_leather` + 24 张 `part_*`），生成脚本 `art/radar_console/a3/make_textures.py`；贴图名表 `ConsolePartSprite`（只追加）。方块模型：核心正面 `core_front`、台面 `desk_face`、框架 `frame`、椅面 `seat_leather`。
- **CRT**：外框凸出 1.5 px，屏玻璃在 0.5 px，画面 `ConsoleCrtRenderer.SCREEN_Z = ConsolePartMesh.CRT_SCREEN_Z`；PPI 方画布四角压在圆屏遮罩下（A/B 显不遮）。屏边距 `SCREEN_INSET = 0.2` 与 `ConsoleCrtGate` 一致（测试核对）。
- **物品**：14 个 `console_part_*` 物品模型改 `builtin/entity`（带方块式 display），`ConsolePartItem.initializeClient` → `ConsolePartItemExtension` → `ConsolePartItemRenderer`（BEWLR：同一份 `ConsolePartMesh`，默认状态，平放在 1 px A+ 小底板上）。选 BEWLR 不选 JSON：JSON 元素只允许 22.5° 档、做不出圆柱 / 圆环，且会有两份几何。
- **线缆**：§3.10（A3 修订）。新纯函数 `ConsoleCablePath.route/blocked/buried/inPrism/exit/frontNeighbour/lane`，`ConsoleCableGeometry.end/fronts/solids/ghostPoints`；网格 `client/console/ConsoleCableMesh`（`route/plug/ghost/marker`）。
- **预算**（`test_console_a3` G 段，模板 ×4 = 128 部件 / 192 线，对比 `792bf38c` 旧占位真代码计数）：近 LOD 35.3k / 27.1k 顶点 = **1.30×**（上限 1.4×），中 11.4k / 12.5k、远部件 5.2k / 6.6k（≤ 旧）。近处多出的顶点由网格缓存抵消建网开销；帧时间实测见卡第 6 段方法（运行待验）。
- 网络 / 存档 / Registry：均未改（console 协议 4，主通道不动）。
- **r2–r4（用户 10-29 反馈）**：r2 提亮（旋钮灰胶木 + 铝帽、外壳灰绿漆 `part_housing`、铭牌铝底黑字）、按钮 / 拨杆缩小；r3 不用圆：多边形八角 / 远档四方、平面朝轴向，PPI 切角八边形；r4 贴图不拉伸：材质贴图（`ConsolePartSprite.material`）按局部坐标世界投影、恒定 8 texel/格，贴花按宽高比裁 UV（铭牌 2:1）。近档顶点 1.23×。

## 19 A4 补齐部件登记（10-29，同分支；**待 A 档复核**）

- 来源：用户"对比 SAM 防空模拟器和原有搜索 / 火控雷达还缺什么部件，一起做了"。对照 PL-008 调研的 SAM Sim 火控舱面板与 `SearchRadarScreen`/`TrackingRadarScreen` 全部控件后追加 10 种（§2 表 A4 行）：罩盖按钮（发射 / 自毁）、带灯按钮（模式键带回显）、多档旋转开关（制导 PN/APN/PUR、发射架选择）、钥匙开关（总保险）、告警字牌（LOCK / JAM / HOLD FIRE / MSL AWAY）、蜂鸣器、操纵杆（9K33 式跟踪杆）、推子（增益 / 风补偿）、四灯条（发射架 1–4 就绪）、E 显。
- 只追加：`ConsolePartTypes` 序号 13..22、`ConsoleAct.STICK_TO = 8`（`COUNT 9`）、核心后面 3 号 `out.video_e`（`VIDEO_E = 4`）、`ConsoleVideoKind.E` + `client/display/EScopePainter`（横距离、纵仰角 0..30°、方位标线 ±15° 窗口）、贴图 `part_guard/lens/annunciator`。console **PROTOCOL "4" → "5"**（部件表、动作码、视频种类都进包 0/2/4）。NBT 新键只在新部件上；旧部件 / 旧键不变。
- 测试：`tools/ai/test_console_a4.py`（87 项 + 5 变异；行为 / 线上编码 / 核心端口）；`test_console_a3` 加 C2（新部件几何动画）、C3（材质 UV 密度恒定 = 不拉伸）；`test_console_parts/ports/members/net/seat/radar/template` 计数与协议按追加更新（模板测试把 `out.video_e` 排除在"第一期模板接满全部 OUT"之外）。
- **还缺的是"火控后端"不是部件**：核心现在只是搜索雷达机。现有火控窗口的锁定 / 解锁 / STT-TWS / 制导方式 / 选架发射 / 数据链频道 / TTG 与命中 / 弹药就绪，以及 SAM Sim 的手动跟踪（手轮 / 杆驱动方位仰角距离门）在核心上没有端口，新部件暂只能接已有端口或互接。需第二期"火控席"卡（PL-008 §7 第二期）：核心 `ext.*` 面绑定火控雷达 / 发射架，加 `fc.*` 端口。
- **梯形台（用户 10-30 定 30°）**：斜台 `console_panel_slant` 换成平滑楔形烘焙模型 `client/console/ConsoleSlantModel`（几何纯类 `ConsoleSlantGeometry`：斜面 = `ConsoleFaceFrame` SLANT 平面，侧面梯形，顶深 1 − tan30；`ModelEvent.ModifyBakingResult` 包四个朝向 + 物品）；碰撞箱仍是台阶。`search_operator` 上排 w1–w4 由竖板改斜台（部件格子 / 线缆不变，模板测试相应改）。
- **r5–r6 体素统一（用户 10-30："小部件和台的体素大小不一样"、"焊点不该在台上"、"贴图脏，改成 16x16"）**：部件几何改到 1/32 方块网格（`ConsolePartMesh.TEXEL`，1×1 件中心 = 格中心）；**所有**贴图按局部坐标 1:1 取像素，密度 16 texel/方块（`ConsoleMesh.TEXELS_PER_UNIT = 4`/格），与面板及原版方块一致；材质改纯色，贴花按实际像素画（按钮 / 灯 / 旋钮顶 2×2、表盘 3×3），面板 / 台面 / 框架 / 核心重画为干净 16×16（倒角 + 铆钉，核心四个端口面 = 4×4 端口座）；铭牌 / 字牌 / 数码管用 3×5 像素字体 `ConsolePixelFont` 显示真字。**正面不再有端子座 / 插头**：端口点移到部件中线（`ConsolePortGeometry.slotFace`），线缆背面 / 台下穿出处画信号色接线座 `ConsoleCableMesh.backPlug`。近档顶点 1.16×。
- **r7（用户 10-30："旋钮高了点、上下开关长了点、体素可以小一点精细一点，风格不变"）**：细节台阶允许半 texel（1/64 方块）；旋钮总高 4.5 → 2.5 texel（薄裙座 + 帽 + 收顶），拨杆细杆 1 texel、长 3.5、无球头（r8 用户去掉顶头；旧 2×2 粗、长 6），螺母改六角、按钮胶圈加一级台阶；贴图仍 16 texel/方块纯色。

## 20 FC-1 火控席登记（10-30，Claude 云会话，分支 `feat/pl008-fc1-fire-control`，基于 `art/pl008-a3-aplus-3d@0e86475d`；**待 A 档复核**）

- 卡：[FC-1](../../docs/ai/tasks/2026-10-30-pl008-fc1-fire-control.md)。用户 10-30"可以开火控席"。
- **核心左面 = `ext.fc_*`**（§4.2 左行；原"预留 ext.*"）。`ConsoleRadarPorts.changedInputs` 跳过左面（雷达机不收）。
- **绑定**：`ConsoleFireControl` 每 40 tick（未绑时）在核心 ±3 区块的**已加载区块已有 BE** 里找 `TrackingRadarBlockEntity`，`ConsoleFireControlPorts.choose`：同船（`ScanContext.ownShipId` 相等，地面都为 0）、≤ 48 格、最近、同距按 `asLong` 小者。不存档；BE 没了即解绑重找。
- **输入只认接着线的**（`ConsoleCoreInputs.connected`）——不变量 2 的例外：火控有自己的窗口，未接线的操作台不能因为"默认关"把附近火控关掉 / 改模式。B/N 变化才下发，E 脉冲当拍下发。锁定目标 = 本台雷达机 `selected`（`set.mark` 选中）；已锁别的先解锁再锁。
- **发射**：门槛 `fireVerdict` 次序：有火控 → 总保险 → **有人坐在本台席位** → 火控开机 → 选中序号有武器 → 锁定目标非友军（`IffRegistry.isFriend`，火控界面原先只显示 HOLD FIRE、服务端不拦）；不过给操作员 `console.fc.<码>` action bar。过了以该操作员调 `FcrWeaponActionPacket.fire(sl, op, fcr, fcrPos, rackPos, console=true)`——由原 action 1 lambda 原样抽出，`console` 只免"开着本火控界面"一门，其余（射击计算机占用、`denyReason`、Kh-38MT、IR 自主捕获、锁定要求、SAM 意图、打击追踪 / TOI 包发给该操作员）不变。武器清单 `FcrWeaponActionPacket.buildList`（原 `syncList` 内部）每 10 tick 刷新。
- **火控 BE 只加只读**：`getTrackQuality / getLockSettleTicks / isLockSettled / lockedTargetPos(ServerLevel)`。
- **OUT**：`ConsoleFcLive` 每 tick 末快照；`fc_away` 成功发射后亮 60 tick（B，字牌用；E 不能接灯）。
- **模板** `fire_control`（`ConsoleTemplates.BUILTIN` 第二个）：核心右侧 3 列梯形台（框架 / 台面 / 30° 斜台），核心左面露出接 ext；靠核心一列指示雷达（PWR/TX/6 档量程/MARK/方位手轮/距离旋钮/PPI 3×3），中列火控（FC PWR、TWS、制导 3 档、LOCK 带灯、UNLOCK、武器 8 档、钥匙 ARM、罩盖 FIRE、斜距 / 就绪数码），外列（E 显、TRACK / LOCK / HOLD FIRE / MSL AWAY 字牌、质量表、FC ON 灯、警笛）；1 席；27 部件 26 线。
- 网络 / 存档：console 协议仍 **5**（包格式不变，端口码表在包 3 里本就是数字）；无新 NBT 键；主通道不动。
- 未做（FC-2 候选）：手动跟踪（火控后端只能按 id 锁）、火控画面作视频端口、TTG / 命中结果 OUT 端口（现只发给操作员客户端）、绑定多台 / 手动指定火控。
- 测试：`tools/ai/test_console_fc.py`（61 项 + 5 变异）；`test_console_template` 加载 `fire_control`；`test_console_a3` 两个模板都跑走线检查；`test_console_ports/graph/members` 按左面启用更新。

## 21 FC-2 火控席第二期登记（10-30，Claude 云会话，分支 `feat/pl008-fc2-manual-track`，基于 `feat/pl008-fc1-fire-control@232bc2dc`；**待 A 档复核**）

- 卡：[FC-2](../../docs/ai/tasks/2026-10-30-pl008-fc2-manual-track.md)。用户 10-30"第二期"。端口在核心背面 4..15（§4.2 后行）。
- **手动跟踪**：`ext.fc_man` 接着且为开、火控开机、未锁定 → 手动。方位 / 仰角 = 速率（−1..1）积分（满杆 2° / 1° 每 tick，仰角 −5..85），初值 = 碟当前方位。**碟只有一个转轴**（Create 轴承），所以只指方位：每 tick `commandStare(PRI_TRACK_STARE, headingFromWorldAzimuth(az))`（凝视 8 tick 不续即失效），并 `TrackingRadarBlockEntity.markManual` 让 `isLockedUsingDish` 认为在用碟（搜索台让路）；**仰角是逻辑波门**。距离门 = `ext.fc_gate` × 锁定距离（未接线 0.5）。波门 ±4°、距离 ±max(6 % 锁定距离, 40 m)；候选 = `VsShipCache.queryAround` + `GhostAircraftRegistry.inRange`（不含本船），误差最小者。手动时 LOCK 脉冲 = 捕获波门目标（入队 + `lock`，锁上即退出手动）；非手动时 LOCK 仍 = 本台标记目标（FC-1）。
- 角制：全部 PPI 数学角（0 东 = +X、90 南 = +Z），与碟、`set.az_mark` 一致（`ConsoleFireControlPorts.aimOf`）。
- **打击结果**：`FcrStrikeTracker` 加只读 `latest(sl, fcrPos)`（每台火控最近一发：在飞 ttg / 命中 / 未命中 + gameTime；在原进度同步与结算处顺手记，不改结算逻辑）。`ext.fc_ttg` = 记录值减去流逝时间（2 s 不更新视为 0），`ext.fc_hit/miss` 结算后亮 60 tick。
- **选火控**：`ext.fc_sel` 序号，按 §20 绑定规则排第 n 台（`chooseNth`），序号变即重绑。
- **火控画面** `out.video_fc`（`ConsoleVideoKind.FC`，CRT `Video` = 5）：客户端 `client/display/FcScopePainter`——方位 ±30°（以当前指向为中心）× 仰角 −5..45°，波门框（手动跟着杆、锁定套在目标上、波门有目标时闪），队列目标点 + 锁定目标亮块；数据 = 火控跟踪包（CRT 以观众身份 `WatchSensorFeedPacket(fcrPos)`）+ 包 7 火控席段（客户端 `ConsoleFcDisplayCache`）。
- **包 7 追加火控席段**：`fcFlags(b: 1 已绑 / 2 手动 / 4 波门有目标), fcr(l), fcAz, fcEl, fcGate(f)`，方位 / 仰角 0.1° 量化、门 1 m 量化（拖杆时 ≤ 1 包 / tick / 台，静止不发），总 ≤ 65 B。console **PROTOCOL "5" → "6"**。
- 共享文件改动（只加）：`TrackingRadarBlockEntity`（`manualUntil` + `markManual`，`isLockedUsingDish` 认手动）、`FcrStrikeTracker`（`Latest` / `latest` / `note`）。
- 模板 `fire_control` 加第 4 列（框架 / 台面 / 斜台）：操纵杆（方位 / 仰角速率）、距离门推子、手动拨杆、火控序号旋转开关（2 档）、波门有目标灯、TTG 数码、火控画面（B 显框）、HIT / MISS 字牌；共 8 面板 4 框架 1 席、37 部件 36 线。
- 测试：`test_console_fc.py` 85 项 + 9 变异（F 段）；`test_console_template` 校验第 4 列与 FC-2 端口全接；`ports/radar/a4/members/net/seat` 按协议 6、背面端口更新。
- 未做：碟的物理俯仰（Create 轴承单轴，需新天线方块）；火控画面里的回波幅度 / 杂波（跟踪包里没有）；多台火控同时绑定。

## 22 FC-3 敌我识别器 / 波形模拟 / 视线随动（10-30，Claude 云会话，分支 `feat/pl008-fc3-iff-wave`，基于 `feat/pl008-fc2-manual-track@e7e53f1f`；**待 A 档复核**）

- 卡：[FC-3](../../docs/ai/tasks/2026-10-30-pl008-fc3-iff-wave.md)。用户 10-30"不用做双轴，数据就行；做波的模拟；加 IFF 小部件；做 CBC 炮座 / TAOV 视线火控联动"。
- **部件 `iff_panel`**（2×1，类型序号 23，只追加）：NBT `Code`(f 0..9999)/`Down`/`Friend`/`Unknown`；口 OUT `code`(N)、`interrogate`(E)，IN `friend`/`unknown`(B)；动作 KNOB_TO（发新码）/ PRESS / RELEASE（同按钮，自动松开）。客户端：点拨轮那一位 +1、滚轮 ±1；按钮 = 询问。网格同 A3（4 拨轮像素字 + 黑按钮 + 绿 / 琥珀两灯）。
- **核心右面 11..15**（四面至此全满，再加口要改面数或复用）：IN `ext.fc_iff`(E)、`ext.fc_iff_code`(N 0..9999)、`ext.fc_slave`(B)；OUT `ext.fc_iff_friend`/`ext.fc_iff_unknown`(B，询问后 60 tick)。console **PROTOCOL "6" → "7"**（端口表变；包体不变）。
- IFF 规则：拨轮码接着且变 → 非 0 才 `fcr.setIffCode(code, 0)`（**0 在 `IffRegistry` 是删码**，拨轮未拨不能清本船码）；询问脉冲接着 → 对象 = 锁定 > 手动波门目标 > 本台标记，`IffRegistry.isFriend(本船, 对象)`，没有对象不改灯。
- **波形模拟（纯客户端，不改包）**：`client/display/FcSignalModel` 纯函数——波束主瓣 cos²(πu/4)（u = 偏轴/半宽，u=1 −3 dB、u=2 零点）+ 旁瓣 0.05·sin²(πu/2)/(u−1) 到 8 倍；幅度只来自内核 `RadarSpan.snr`（snr/(snr+4)，与 A 显同曲线）；地杂波 = 核心搜索馈送 `ClutterSample` 按方位格取最强、只在 0° 仰角按波束衰减；噪声底 平静 0.05 / 雨 +0.05 / 雷暴 +0.08 / 干扰 0.30（烧穿减半）。**两块屏**（用户 10-30 要求拆开）：同一路 `out.video_fc` 接 B 显 / PPI 框 → `FcScopePainter.paint` 全屏方位–仰角接收机视频（逐像素叠加、LOW 隔点）；接 A 显框（2×1）→ `paintRange` 沿当前指向（锁定 = 目标方向）的距离扫迹 + 每 km 刻度 + 距离门缺口（`ConsoleCrtRenderer` 按部件类型分、贴图键加 `R`，不加端口）；干扰时目标方位竖向噪声频闪。回波源 = 本台核心搜索馈送 spans（无 span 的扫描结果按 SNR 4）+ 火控队列 / 锁定（SNR 6），同船去重；搜索雷达与火控视差（≤48 格）忽略。碟 −3 dB 半宽 = `RadarAperture.halfDeg` 的一半，画面夹 1.5..6°。不产生新目标、不改探测结论。
- **视线随动**：原视线火控是拉模型——TAOV `PlayerCannonControllerBlockEntity.scheduleAim` 的 Mixin 依次问 CIC / 炮队镜 / `FcrAaSlewBridge`，后者 `TurretRadarBind.trackFor` 找同船（或 96 格内）**已锁**火控并带提前量拧控制器与已链 TEL。所以火控席 LOCK 后本来就联动（没改）。FC-3 补"手动跟踪时跟视线"：`ext.fc_slave` 接着且开、正在手动 → 每 tick `firecontrol/FcrDirector.set(火控, 本船, 视线点)`，视线点 = 火控世界坐标沿（手动方位, 仰角）走 max(门, 200 m)；`FcrAaSlewBridgeInner` 在 `trackFor` 两次都空时才读 `FcrDirector.nearest(炮位)`（选点规则同 `FireControlTarget`，4 tick 不续作废，只存内存不进 NBT）。**锁定永远优先**；CIC 关随动（`cicSlew=false`）、控制器没开、炮镜接管时同原规则不动。合格炮位不变：防空 / 弹道发射架、TEL；**普通 CBC 炮弹炮不在原 FCR 随动名单里**（原样保留）。
- 模板 `fire_control` 加：第 4 列斜台 IFF（码 1234，4 线全接）、距离屏 FC RNG（A 显框，`out.video_fc` 扇出第 2 路）、中列台面 SLAVE 拨杆；共 40 部件 42 线。
- 测试：`test_console_fcwave.py`（新，30 项 + 9 变异，`--preview` 出 `art/radar_console/a3/fc3_scope_*.png`、`fc3_range_*.png`）；`test_console_fc` 112 项 + 17 变异（IFF 码 / 询问 / 灯，随动接线 / 同船 / 过期 / 清除）；`a4` IFF 部件 + 变异；`parts/ports/template/a3/members/net/seat` 计数与协议 7。
- 未做：碟物理俯仰（用户确认只要数据）；随动状态回读灯（核心口已满）；普通 CBC 炮弹炮随动。
- **CRT 近看档**（用户 10-30"贴脸看分辨率再高一点"）：`ConsoleCrtGate` 在视锥内且 ≤ 5 格 → `zoom` 2，每格 320 px、单边 ≤ 640（**§1.4 的 384 上限只对常规档**；池上限 `CRT_MAX_SIDE` 随之 640）；`PpiText.setZoom` 让像素字 / `drawTiny` ×2，字实际大小不变、线条噪声回波细一倍；`ConsoleCrtRenderer` 画前设、画后 finally 复位，贴图键加 `Z`。zoom 1 时旧画面逐像素不变（`test_console_crt` legacy 19 场景）。最坏显存：24 张 × 640² × 4 B ≈ 39 MB（实际只有 5 格内几块屏）。
- 动画：`art/radar_console/a3/fc_search_to_lock.html`（three.js 示意，时间轴按本节逻辑）与离线导出 `fc_search_to_lock.mp4/.gif`；不是游戏录屏。

## 23 FC-4 火控天线选择器 / A射B导（10-30，Claude 云会话，分支 `feat/pl008-fc3-iff-wave`；**待 A 档复核**）

- 卡：[FC-4](../../docs/ai/tasks/2026-10-30-pl008-fc4-ant.md)。用户 10-30 问"ANT 和 A射B导呢"，定做实体部件。
- 现状对照：搜索一侧的 ANT 早有（核心 = 第五种控制台，右键核心面板就是原天线页；TO FC = `set.send_fcr` → `LockShipPacket.handOff`）。缺的是**火控一侧**：火控席绑的那台火控自己绑哪面碟、要不要远程绑 B 船分享的碟。核心 64 口已满，所以做成部件、不占核心口。
- **部件 `ant_panel`**（2×1，类型序号 24，只追加）：NBT `Pos`/`Count`/`Btn`/`Msg`(b)、`Name`/`Bound`(text)、`Remote`(bool)；口 OUT `bound`、`remote`(B)；动作 KNOB_TO（选择钮，档数 = 服务端写的 `Count`，≤ 8）、PRESS（value 1 SHR / 2 EXC / 3 CLR，按下期间不能再按，`BUTTON_HOLD_TICKS` 后自动弹起）、RELEASE。常量在无依赖的 `ConsoleAntMsg`（部件层测试不拖世界类）。
- **服务端 `ConsoleAntPanel`**：`ConsoleActServer` 动作 OK 后交给它（同端子改类型的挂法）。候选 = 火控 10 km 内、已加载、`AntennaBindOps.iffAllows`（同船 / 地面近距 / 双方同非零码）、没被别的控制台独占的碟；本船在前再按距离，截 8。按钮须**坐在本台席位**；SHR / EXC → `applyByCallsign`（本船、远程都按呼号走原逻辑：范围、IFF、独占、tryShare），CLR → `apply(UNBIND)`。原 `operatesConsole` 对地面火控只认开着界面，所以加了 `AntennaBindOps.withConsoleGrant(fcrPos, op)`：ThreadLocal，只在这一次调用里对这台火控放行（席位已核过）。结果码进名牌窗（OK / IFF / RANGE / BUSY / LOST / NONE / NO FCR / SEAT），转钮清。火控席 tick 每 20 tick `refreshAll`：显示跟着火控自己的绑定（火控界面里改的也会同步），只在变化时标脏。
- 绑定仍存在火控雷达上（NBT、协议都没改）；部件只显示 + 发命令。
- **A射B导在操作台上的走法**：B 船（搜索台或原搜索雷达）绑自己的碟并 SHR，两船 IFF 同码 → B TO FC → A 火控席 ANT 选 BRAVO 按 SHR（BOUND + REMOTE 亮）→ A LOCK（经 B 的碟照射）→ A ARM + FIRE（弹从 A 架出）→ B 持续照射、FTT。后段全是原火控逻辑，操作台没改。
- 模板 `fire_control` 第 4 列台面加 ANT（d4 [2,2]），41 部件 / 42 线。
- 测试：`test_console_ant.py`（新，21 项 + 9 变异：候选排序 / IFF / 独占 / 距离、席位、授权、EXC≠SHR、REMOTE、结果码清除、只在变化时标脏、源码挂点）；`a4` ant 部件 + 2 变异；`fc` 20 tick 刷新 + 变异；`parts/a3/template` 计数。动画加「A射B导」模式（`fc_search_to_lock.html` 切换，导出 `fc_a_fire_b_guide.mp4/.gif`）。
- 未做 / 运行待验：真机两船联调（远程绑、照射、FTT 全链）；名牌窗只显示 6 字符（长呼号截断）；候选按呼号绑，同名呼号由原 `callsignTaken` 保证唯一。

## 24 游戏内说明书（10-30，Claude 云会话，分支 `feat/pl008-fc3-iff-wave`；**待 A 档复核**）

- 用户 10-30"把手册做成游戏里的说明书物品，而且动画呢"。`console_manual` 物品界面（`client/console/ConsoleManualScreen`）由一页扩成五页：**摆放**（原 D6 四个入口，不变）/ **搜索席** / **火控席**（真实部件网格的离线渲染图 + 编号 + 可滚动部件表：类型、第几列哪块板、接到核心哪个端口、怎么操作；悬停编号 / 行互相高亮，点编号滚到行，点行切到能看见它的视角）/ **流程**（摆台、搜索、火控单舰、A射B导、常见提示）/ **动画**（10-30 用户纠正：要的是「操作台被操作」的动画）：搜索席 15 步、火控席 17 步、ANT 远程绑碟 6 步，真实部件模型逐步渲染（拨杆 / 旋钮 / 手轮 / 按钮 / 灯 / 数码 / 屏随操作变化，黄圈标当前操作的部件），4 帧/s，上一步 / 下一步 + 每步说明。
- 数据：`assets/radaraddon/console_manual/data.json` 只有结构（行、编号位置、帧数、阶段），由 `art/radar_console/manual/build_manual.py --game [帧目录]` 从模板导出；文字全走语言键 `console.manual.*`（中英各 119 条），部件 / 端口名复用 `item.*` 与 `console.port.*`（CRT 共用 `crt` 前缀，同 `ConsolePartPorts`）。贴图 `textures/gui/console_manual/`：6 张渲染图（640 宽）+ 操作动画帧（512 宽，128 色）；动画由 `art/radar_console/manual/op_anim.py` 生成（步骤表 → 各部件状态变体 → A3 测试夹具 `A3_ANIM_SCRIPT` 导出真实网格 → 逐帧渲染；同时出带中文字幕的 `op_*.mp4`，并写步骤语言键）；界面关闭时 `TextureManager.release` 释放。
- 界面数据类型全部顶层（`ConsoleManualData/Template/Shot/Row/Wire/Scenario/Line/RowBox`）。数据读不到时只剩摆放页。
- 测试：`tools/ai/test_console_manual.py`（静态 1471 项：行 = 模板（模板改了没重导出即失败）、贴图 / 帧尺寸、编号在图内且只在自己那面、每个部件至少一处有编号、界面用到的语言键中英齐全、无嵌套 record）。界面本身运行待验；布局示意见 `art/radar_console/manual/mock_*.png`（按代码同几何离线画，非游戏截图）。
- **操作反馈（10-30 用户实测"按 MARK / FCR 没反应"）**：两钮本来生效但台上无回显。包 7 末尾加 MARK 选中目标（`selected`，console **PROTOCOL 7 → 8**，包 ≤ 73 B），客户端 `ConsoleCoreDisplay.selected` → PPI 上闪框（`CrtOverlay.ppiSelected`）；`RadarSetHost.tell` 默认空，操作台实现为给坐在席位上的人发动作栏：MARK 选中 / 无回波，TO FC 已交 / 未标记 / 失败（`handOff` 静默路径的返回值）。火控席没绑到火控时，动了 `ext.fc_*` 开关提示 `console.fc.no_fcr`（2 s 一次）；ANT 名牌窗无火控时常显 NO FCR。
- **"火控雷达"的名字**（10-30 用户放了"火控雷达"仍 NO FCR）：火控席认的是 `TrackingRadarBlockEntity`，中文名「跟踪雷达」（`tracking_radar`）；模组里叫"火控雷达"的只有「机载火控雷达」（`airborne_fcr`，`AirborneFcrBlockEntity`），火控席不认。提示 / 手册改写成「跟踪雷达」；48 格内只有机载火控雷达时提示 `console.fc.no_fcr_airborne`。

## 25 FC-5 火控席核心即火控雷达（10-30，Claude 云会话，分支 `feat/pl008-fc3-iff-wave`；**待 A 档复核**）

- 卡：[FC-5](../../docs/ai/tasks/2026-10-30-pl008-fc5-core-fcr.md)。用户 10-30：火控台 + 天线就该能用；选「核心直接当火控雷达」（对称搜索席：核心 = 搜索雷达机）。
- **`ConsoleFcrRadar`**（console 包，`extends TrackingRadarBlockEntity`）：复用跟踪雷达全部服务端逻辑（干扰 / 诱饵脱锁 / RWR / 回波投影 / 半主动照射 / 登记 `RadarRegistry`、`ACTIVE_TRACKING`、`NavalFcSlewBridge.noteFcr`）。不放进区块、不存档；`setLevel` 后由 `ConsoleFireControl.tick` 每拍调原静态 `tick`；`setChanged` 空实现（不给核心邻居发比较器更新）；`dispose` = 脱锁 + `setRemoved`。坐标 = 核心坐标，所以 `AntennaIndex.findForConsole(核心)` 就是核心绑的碟，`LaserPodRackScan` / `FcrStrikeTracker` 也以核心为准。
- **绑定**：只在接了任一 `ext.fc_*` 输入（`ConsoleFireControlPorts.anyWiredInput`）时算火控席；候选表第 0 项 = 核心自己（距离 0、同船），其后才是 48 格内跟踪雷达方块，`chooseNth(ext.fc_sel)` 照旧 → FCR 0 = 本台，1+ = 外部。不是火控席 / 换选 / 核心 `setRemoved`（拆除或卸载）→ `forget` → `dispose`。开机开关接着且为关时新建即关；`SensorIdlePower.wake` → 核心 `wake` → 开关没接或为开时开机。
- **按坐标找火控**：`TrackingRadarBlockEntity.of(be)`（返回 `BlockEntity`，调用处 `of(be) instanceof TrackingRadarBlockEntity t`，Java 17 不收无条件模式）对核心返回 `fireControl().hosted()`。改了 13 处：三种制导弹体、`WeaponAssignment`、`FireControlTarget`×2、`TurretRadarBind`×2、`LockShipPacket`×3（TO FC 交接）、`SensorHandoffPacket`、`SendManualToTrackingPacket`、`PeriscopeMarkPacket`、`AntiRadiationHelper`×2、`EmitterWatch`、`ChaffDipole`、`CarrierStrikeTarget`。GUI 包（火控界面、电源、模式）不改：核心没有跟踪雷达界面。
- **客户端碟**：包 7 `fcFlags` 加 `FC_OWN_LOCK = 8`（自带火控锁定中，`FC_ALL` 15，console **PROTOCOL 8 → 9**，长度不变）；客户端核心记 fcAz 40 tick，`ConsoleFcStare.drive` 让碟以 `PRI_TRACK_STARE` 盯过去，否则照旧 `clientDrive`。
- **提示**：LOCK 无 MARK → `console.fc.lock_nomark`；手动波门空 → `lock_nogate`；锁不上 → `no_antenna` / `lock_off` / `lock_fail`；`no_fcr*` 改为「所选序号不存在」。ANT 部件在火控 = 核心时显示核心的天线。手册（语言键、`build_manual.py`、`op_anim.py` 字幕）同步改写。
- 取舍：搜索与火控共用核心那一面碟，锁定期间 PPI 停扫（同原共享碟让路 `isLockedUsingDish`）；辐射源表里核心同坐标后写者为准，火控开着时显示为跟踪雷达；读档后锁定丢失（同 FC-1 绑定不存档）。
- 测试：`test_console_fc.py` 新 B5 段 + 13 处查找静态检查，变异 27/27；`test_console_ant.py` F 段 + 1 变异；net/seat/members 协议 9。运行待验见卡。
- **补（10-30 用户实测"扭钥匙按发射没反应"）**：火控席发射要求坐在本台椅子上，没坐时原来只提示"坐着的人"——没人坐就谁也不提示，完全静默。`ConsoleFireControl.tell`：没人坐时发给核心 8 格内（`ShipBlockAccess.isPlayerNear`）的玩家；发射拒绝、锁定失败、找不到火控都走它。`console.fc.no_operator` 改为"要坐到本台火控席的椅子上再按"。`test_console_fc` +1 场景 +1 变异（28/28）。
- **不要求坐着（10-30 用户：坐着看不清，站着好操作）**：新 `ConsoleOperator.at/first`（坐在本台席位上的在前，其次核心 8 格内站着的人，`ShipBlockAccess.isPlayerNear`）。火控席发射的操作员身份、`fireVerdict` 的"有操作员"、所有动作栏提示（火控与搜索 `ConsoleRadar.tell`）都按它找人；ANT 三钮去掉席位检查（`ConsoleActServer` 已核过够得着面板；`NOT_SEATED` 码保留不再发出）。手册 / 语言键里"须坐着"全部改掉（trouble.4 改为"动作栏没有提示"）。测试：fc 站着按 FIRE 过席位关 + 2 变异（29/29），ant 站着 SHR 生效，radar 站着收到 MARK / TO FC 提示。

## 26 操作台帧数（10-31，Claude 云会话，分支 `feat/pl008-fc3-iff-wave`；**待 A 档复核**）

- 用户 10-31"优化这一部分的帧数性能"。替身量过：部件模型近处每台约 9k 顶点、已缓存回放，不是瓶颈；大头是 CRT 重画——每次 = 画面 + `CrtPhosphor.finish` 成像（HIGH 档含泛光盒式模糊）+ 上传，640 档约 7.6 ms、384 档约 3 ms（类原生内存 NativeImage 替身），且原预算"16 ms 内最多 3 块"按块数不按耗时，贴近一台多屏台子时渲染线程每帧可被吃掉十几 ms。
- **画布堆内化**：`PixelCanvas` 所有画法读写堆内 `int[]`（ABGR），`upload()` 时整幅写一次 NativeImage（原来每次点 / 混合都是带检查的原生内存读写）；新增 `raw()` / `markDirty()`。上传字节不变：旧版对照 19 场景逐字节一致（测试的 dump 先 `upload()`，读的就是 GPU 拿到的字节）。
- **成像提速且逐位不变**：竖向模糊改成逐行推进列和（同列加减顺序不变）；玻璃柔光按画布尺寸缓存逐像素表（原来光斑区每像素一次开方）；没信号、没泛光、不在光斑的像素直接写本行底色。与改前比 12 种画面 × 3 档 × 4 尺寸哈希相同；单次重画快约 35%（640：7.6 → 5.1 ms，384：3.6 → 2.3 ms）。
- **按耗时的预算**：`DisplayTexturePool.CRT_BUDGET_NS` = 每 16 ms 时间片 2 ms（与原 3 块上限同时生效），超了留到下一片——屏多时只是刷新变慢，帧数不掉；新贴图首帧不受限但计入。
- **近看档只给正对着看的屏**：`ConsoleCrtGate.decide(..., gazed, ...)`，视线离屏中心 ≤ ~16°（`GAZE_DOT` 0.96）且 ≤ 5 格才升 640 档，旁边几块保持常规分辨率但照常动画。
- 测试：`test_console_crt` 298 项（+ 视线 / 时间预算 / 泛光邻点），变异 18/18（+ 4）；全部 `test_console*.py` 过。运行待验：游戏内贴近整台火控席时的帧数（F3 / 帧时间）。
- **摇杆改鼠标操控（10-31 用户：按住拖难控）**：新 `client/console/ConsoleStickCapture`：右键摇杆进入，`EoMouseInput.capture` 最先问它——占用时鼠标转向（度，已含灵敏度）记成偏转（`FULL_DEG` 25° 推满，右 / 上为正，夹 ±1，鼠标停杆停），视角不动；每 tick 一包 `STICK_TO`；右键（`InputEvent.InteractionKeyMappingTriggered` 用键，取消）退出并回中，占用中左键被吃掉；开界面 / 离面板 > 8 格 / 断电 / 部件没了自动退出。删掉原 holdKind 4 拖动。协议、服务端不变。测试 `test_console_stick.py`（16 项 + 接线静态检查，变异 6/6）；手感运行待验。

## 27 FC-6 ANT CTL：火控是否完全控制天线（10-31，Claude 云会话，分支 `feat/pl008-fc3-iff-wave`；**待 A 档复核**）

- 用户 10-31：给火控台加开关，完全控制雷达天线（原跟踪雷达锁定时会强行把碟拧向目标）。
- 现状：跟踪雷达的锁定维持只看内部虚拟指向（`slewAntennaTo`）与通视 / 射频，**不依赖物理碟指向**；物理碟由 `driveAntenna` 每 tick 以 `PRI_TRACK_STARE` 拧向目标，`isLockedUsingDish` 让搜索让路。
- **开关**：核心 64 口已满，所以做在 ANT 部件上——`ant_panel` 追加 IN 口 `ctl`(B) 与状态 `Ctl`（新部件默认 true；旧存档无此键 = true，`ConsoleAntPanel.dishControl(tag)`）。部件 IN 口原来一律默认 0，新增 `ConsolePartPorts.dflt`：只有 `ant_panel.ctl` 默认 1，断线回到"控制"。模板 `fire_control` 加拨杆 **ANT CTL**（d4 [1,2]，初始上）`antctl.on → ant.ctl`（第一条部件到部件的模板线），42 部件 / 43 线。
- **效果**（只管核心自带跟踪雷达；外部跟踪雷达方块的客户端碟自己按锁定盯视，放开会与服务端不一致，不接）：本台任一 ANT CTL 拨下 → `ConsoleFcrRadar.setDishControl(false)`：`driveAntenna` 不发盯视（刚放开那拍收回自己的盯视），`controlsDish()` = false 使 `isLockedUsingDish` 不再让搜索让路 → 碟继续按搜索转，锁定 / 跟踪 / 照射 / 发射照旧；手动跟踪（要拧碟）不可用；包 7 不置 `FC_OWN_LOCK`（客户端碟不盯）。拨上恢复原行为。协议不变（部件状态多一个键，走原面板同步）。
- 手册：部件表支持部件到部件的接线（data.json `"@铭牌|类型|端口"`，`ConsoleManualScreen.wireEnd`；网页版原本就支持）；重渲 fc 三张图（ANT CTL 已编号）。
- 测试：`test_console_ant` +7（默认 / 旧存档 / IN 口 / 断线默认 1 / 任一拨下即放开），变异 12/12；`test_console_fc` +4（放开保锁、不盯、不能手动、拨回恢复），变异 32/32；修了两条过期变异锚点（fc 包 7 自带锁定位、radar `set.mark`）；template 计数；manual 1821。运行待验：拨下后锁定时碟继续转、PPI 不停、导弹照样制导。
- 附：此前几次"全部测试通过"的循环里退出码取值有误（`$?` 被命令替换覆盖），已在干净工作区复核推送的 HEAD（`2a68450d`）16 个测试全绿。
- **碟小幅来回抽搐（10-31 用户实测，火控接管后）**：两处客户端与服务端抢碟。① `ConsoleFcStare` 在客户端按"核心 → 目标"方位自己发盯视，服务端按"碟 → 目标"，差几度，天线同步包一来就拉回；改为不发命令，方位以服务端同步为准。② 同碟的搜索（搜索台 / 本台 / 旧搜索雷达方块）在客户端问 `isLockedUsingDish`，而自带火控只在服务端登记 → 本地收回盯视转圈；改为客户端按包 7 `FC_OWN_LOCK` 另记被占的碟（`ConsoleFcStare.hold/holds`，包一到就记），`isLockedUsingDish` 客户端分支先问它。另：标志改为按状态保持（原 40 tick 过期，目标静止没新包时会放手）；手动跟踪也置该标志。用户日志（build 38f00d96，含 FC-6）无本模组异常；4586 条 the_vmod FakeLevel 报错来自 VMod 原理图预览加载 Copycats，非本模组。运行待验。
- **FC 屏锁着目标却一片黑（10-31 用户实测）**：单位错。内核 `RadarSpan.snr` 是归一化 0.05..1（`snrLin/(4·thresh)`），`peakPower` 才是线性 SNR（夹 0..64）；FC 方位–仰角 / 距离屏（`FcScopePainter.echoes`）和搜索 A 显都拿 `snr` 当线性算 `snr/(snr+4)`，幅度只剩 0.01..0.2。FC 屏又先放 spans、"同船只取一次"，锁定船在搜索里时把火控那条强回波（SNR 6）丢了。改：锁定目标先放、SNR = max(6, 16 × 跟踪质量)；spans 用 `AScopePainter.spanSnr`（peakPower，缺则 snr × 16）。`test_console_fcwave` 场景原本也按错的约定造数，已改 + 锁定船在 spans 里的回归。运行待验。

