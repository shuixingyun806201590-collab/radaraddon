# 红外弹“锁定后发不出去”：发射链排查

- 状态：runtime-pending｜owner：Claude（本卡代码）｜实测：用户或 Grok｜基线：`grok/missile-authority-ir` `3eaa1df`
- 范围：只查锁定→发射这条链。**不改**气动、制导律、导引头参数、判定阈值；不改协议（仍 356），用回执里原本空着的 `message`。
- 相关：[返修卡](2026-10-14-missile-authority-ir-rework.md)

## 发射链（按顺序，每一环都可能拒绝）
1. 客户端 `AamWarmupClient.tickAndDraw`：每 tick 选候选 `cand`（小圈内 / 雷达锁），发 `SetHudCuesPacket(irObserve=true, request=cand, cue=雷达锁, seq, session)`。
2. 服务端 `SetHudCuesPacket.observeIr`：座位/挂架距离 → 同船 → 挂架种类 13/16。**原来这几步失败直接 return，不回包**，客户端只看到“CUE”。
3. `IrLaunchCueService.observe` → `measure`（挂架朝向视场、距离、热度、遮挡、敌我）→ `IrCaptureSession.touch/judge`，连续 2 拍几何通过才 `CAPTURED`。
4. 回 `HandoffAckPacket`，客户端 `AamFireGate.ackAcceptable`（会话/挂架/序号窗口）→ `irCaptured`（码=CAPTURED、同目标、8 tick 内）→ 显示 LOCK。
5. 空格 → `HudRadarScope.fireSelected` → `AirborneRackFirePacket` → 服务端 `IrLaunchCueService.evaluate` 再判一次 → 生成导弹。

截图状态（小圈套住目标、上方“CUE”、下方“GATE”）说明卡在 2–4：客户端已选中目标，但没有一次被接受的 CAPTURED。代码静态对过，2–4 没有找到必然失败的逻辑错误；具体是哪一项拒绝取决于游戏里的测量值，所以先让它说出来。

## 本次改动
- 观测每拍的拒绝原因写进回执 `message`，HUD 圈下方用琥珀色显示（替代固定的“GATE”）。
- 第 2 步的门槛失败也回包：`DENY seat-far / rack-far / rack-not-same-ship / rack-empty / rack-kind-N`。
- 客户端区分：`NO ACK`（8 tick 内没收到回执）、`ACK REJ`（收到了但被会话/序号规则丢弃）。
- 服务端日志：同一玩家+挂架的判定码变化时写一行 `[ir-capture] rack=… target=… <原因>`。
- 新增 `IrCaptureDetail`（纯函数）、`IrObserveResult`；`test_aam_fire_gate.py` 加 11 项。

## 实测：看圈下方的字，对照下一步
| 显示 | 含义 | 下一步 |
|---|---|---|
| `COLD H0<15000` | 服务端读到目标热度 0 | **首要嫌疑**：TAOV AI 机（如 swallow）的 `ai_helm` 被认作推进块但反射读不到推力 → 热度 0。客户端选目标不看热度，所以会“锁上”冷目标。修 `IrHeatIndex` 对 TAOV 舵机的读数 |
| `FOV a>b` | 挂架朝向与目标夹角超视场 | 挂架 `facing` 与机头不一致；客户端按机头选，服务端按挂架判 |
| `FOV R…>…` | 超导引头距离 | 正常拒绝 |
| `OCCL …` | 地形遮挡判定 | 查 `IrLos` 低分辨率地形是否误挡 |
| `WARM` 长期不变 | 观测包断拍，连续两拍凑不齐 | 查服务端每 tick 是否都收到观测 |
| `LOST` / `STALE` | 服务端船缓存里没有这艘 | 查 `VsShipCache` 是否收录远处 AI 机 |
| `DENY …` | 第 2 步门槛 | 按后缀查距离/同船/挂架种类 |
| `NO ACK` | 服务端没回 | 包没送到或处理抛异常，查服务端日志 |
| `ACK REJ` | 回执被客户端丢弃 | 查 `ackAcceptable` 会话/序号（GPT 新改的部分） |

请把圈下方的字和服务端日志里的 `[ir-capture]` 行发回来，再做对应那一处的修复。

## 验证
- `test_aam_fire_gate.py` 全过（原有 + 新增 11 项）；改动的 Java 文件做了语法解析。
- **未编译、未构建、未部署**（本机无 Forge）。G1：`compileJava --offline` + `reobfJar --offline`，三包同 jar，双端全退再进。

## 实测结果与修复（2026-10-14）
- 用户实测 HUD 显示 `COLD H0<15000`：锁 TAOV AI 机（swallow）时服务端热度 0。根因：`IrHeatIndex` 只认可读推力的推进块，TAOV AI 靠舵机自身出力、没有我们能读的推进块。
- 修复：推力读数为 0 时按船体**水平**速度推算发动机热度（`IrMotionHeat`：<5 格/秒为冷；60 格/秒≈1 台参考喷口；封顶 2 台，低于热焰 2.5 台，热焰仍能诱骗）。停着的铁板船、只在下坠的残骸仍为 0。`test_aam_fire_gate.py` 加 7 项。
- 待验：同场景重锁应出现 `WARM`→LOCK；发射后用 `/radardiag irtrace` 看是否 `register`→`guide steer`。
