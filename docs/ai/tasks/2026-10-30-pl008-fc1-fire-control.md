# PL-008 FC-1 操作台火控席：核心驱动现有火控雷达（锁定 / 制导 / 选武器 / 发射）

- 状态：待审
- 来源：[PL-008](../plans/PL-008-diy-radar-console-20261029.md) 第二期"火控席"；用户 10-30 原话"可以开火控席"（同条消息定梯形台 30°，见 [A3 卡](2026-10-29-pl008-a3-aplus-3d.md)）
- 执行：Claude 云会话；审查：主会话 Claude
- 基线：`art/pl008-a3-aplus-3d@0e86475d`（含 A3 / A4 部件与梯形台）｜分支：`feat/pl008-fc1-fire-control`（推送即交付，不合线、不开 PR、不部署）
- 相关技术卡：[TK-007](../../../工作经验/tech/TK-007-radar-console.md) §20（本卡登记）、§4.2 端口表左面
- 不许碰：火控雷达的锁定 / 跟踪 / 发射规则本身（只加只读 getter、把发射流程抽成可调用方法）；主通道包与协议；Registry ID；console 协议（仍 5：只加核心端口与模板，包格式不变）

## 1 目标与玩家可见结果
说明书摆"火控席"模板，坐下：拨开指示雷达 → 手轮 / 距离旋钮对准回波按 MARK → 火控开机 → 按 LOCK（灯亮、LOCK 字牌亮、稳定后 TRACK 亮、斜距数码有数）→ 选制导、选武器（就绪数码 > 0）→ 拧钥匙 → 掀罩盖按 FIRE → MSL AWAY 亮 3 s。锁到友军 HOLD FIRE 亮 + 警笛，发射被拒。

## 2 已证事实（调查见本会话子代理报告，摘要）
- 火控雷达 `TrackingRadarBlockEntity`：开机 / 锁定 / 解锁 / 入队 / STT-TWS / 制导都是无玩家可调的公有方法；跟踪质量、稳定期、锁定目标位置原为私有。
- 发射只在 `FcrWeaponActionPacket.handle` 的 lambda 里，要 `ServerPlayer`（开着本火控界面才放行；SAM 意图、打击追踪、TOI 包都挂在玩家身上）；武器清单 `syncList` 私有。
- 旧 `set.send_fcr` 找火控按 `LockShipPacket.findTracking`，地面上可能挑到任意火控 → 火控席要自己确定性绑定。
- 火控对友军锁定只在界面显示 HOLD FIRE，服务端不拦。

## 3 设计（已实现）
见 TK-007 §20。要点：核心左面 16 个 `ext.fc_*` 端口（8 入 8 出）；`ConsoleFireControl` 绑定同船 48 格内最近火控（已加载区块的已有 BE，不存档）；**只认接着线的输入**；发射门槛 = 总保险 + **席位上有人** + 火控开机 + 选中武器存在 + 非友军，过了以该操作员身份调 `FcrWeaponActionPacket.fire(..., console=true)`（原流程全保留，仅免"开着界面"一门）；`buildList` 抽出；火控 BE 加 4 个只读 getter；`fire_control.json` 模板（3 列梯形台，27 部件 26 线）。

## 4 验收（不许删改）
- `tools/ai/test_console_fc.py`：端口表、雷达机不收 ext、绑定（同船 / 半径 / 最近 / asLong / 消失重绑）、只认接线输入、锁定 = 标记目标且可换锁、发射门槛 6 项与次序、发射走火控原流程（console=true + 操作员）、MSL AWAY 60 tick、OUT 快照（开机 / 锁定 / 稳定 / 质量 / 斜距 / 友军 / 就绪数）；`--old` 失败；`--mutate` 全杀。
- `test_console_template.py`：`fire_control` 经真模板校验载入、6 面板 3 框架 1 席、27 部件 26 线、16 个 `ext.fc_*` 全接、说明书列出。
- `test_console_a3.py`：火控席模板 26 条线背面走线全部不进正面棱柱（独立采样复核）。
- 全部 `test_console*.py` 过；`workspace.py check` 0；javac 真 Forge 类路径基线 = 本分支、改动文件 0 错。
- **游戏内（运行待验）**：
  1. 摆 `fire_control`，旁边同船放火控雷达（带馈源天线），按第 1 段流程能锁、能发射、MSL AWAY 亮；火控界面同时可见锁定。
  2. 没人坐席位 / 钥匙未拧 / 锁友军 / 选到空序号：发射被拒并有 action bar 提示（`console.fc.*`）。
  3. 没接线的搜索员席放在火控旁边：火控不受影响（不被关机 / 改模式）。
  4. 船上（VS）同上；地面两台火控时绑最近的那台。
  5. 重型防空（舰载 SAM）经火控席发射：发射程序启动、打击追踪 TOI 发给坐席操作员。

## 5 自检
- [x] 已推送（提交号见第 6 段）
- [x] 编译（替代法）：基线 = 本分支，改动 / 新增文件 0 错（向 `FcrWeaponActionPacket` 注入错误能报出）
- [x] `test_console_fc` 61 项 + 5/5 变异，`--old` EXPECTED-FAIL；其余 11 个 console 测试全过
- [x] `workspace.py check` 0

## 6 结果
- 提交：`e8c0647f`（`feat/pl008-fc1-fire-control`，基于 `0e86475d`）。
- 编译通过（替代法）、替身通过；运行待验（第 4 段 1–5）。
- 效果图：`art/radar_console/a3/fire_control_front.png`、`fire_control_desk.png`、`fire_control_back.png`（离线光栅化真网格 + 真走线）。
- 已知限制：手动跟踪（操纵杆 / 手轮直接驱动火控方位、仰角、距离门）火控后端不支持（只能按 id 锁），留 FC-2；E 显画的是本台搜索雷达回波（火控自己的画面未接成视频端口）；打击 TTG / 命中结果只发给坐席操作员的客户端（火控原机制），没有做成 OUT 端口。
