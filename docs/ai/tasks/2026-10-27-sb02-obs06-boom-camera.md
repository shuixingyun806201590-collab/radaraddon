# SB-02 音爆按游戏尺度触发 · OBS-06 观战追高速机体不抽搐

- 状态：待审（编译通过；回归通过；游戏待验）
- 来源：用户 2026-10-27："为什么我们的新版音爆都没音效了 完全听不见一次"；"观战视角VS机体如果速度太快的话 视角看飞机就会来回抽搐卡顿"；拍板"方案A 但是你只要有那个音爆云效果你就响 因为MC和现实本来就要缩比例 大概是100m/s"。
- 执行：Claude Opus（本会话）；审查：GPT 或 Fable（不是本会话）。
- 基线：`integrate-20261014@e81a0c9e`｜分支：`fix/boom-observer-cam`，合入 `integrate-20261014`。
- 部署：本卡不部署；由 Grok 4.6 从整合线部署。协议、存档、注册 ID 都不变，只改客户端行为。
- 前卡：[SB-01 音爆重置](2026-10-23-sonic-boom.md)、[OBS-05](2026-10-27-obs05-replay-feed.md)。经验：[音爆尺度](../../../工作经验/lessons/sonic-boom-game-scale.md)、[VS 帧时序](../../../工作经验/lessons/vs-render-frame-timing.md)。

## 1 目标
- 音爆：机体一出现凝结云（音爆云）就响。音速按游戏尺度 100 m/s 计。超音速导弹、火箭掠过时有一声。
- 观战：跟随高速机体时，画面里的飞机稳定，不再来回抽。

## 2 已证事实
- **音爆从不触发**：
  - `SonicBoomClient.DEFAULT_SOUND_MPS = 340`，规则是"超过音速且马赫锥扫过听者"（SB-01）。
  - AI 巡航速度：`GaPilot.CRUISE=55`、`TacPicture.cruise=48`，冲刺加 25/45。TAOV `ai_flight` 理想速度 48（[TAOV 控制报告](../reports/2026-10-25-taov-ai-control.md)）。玩家机极速未实测，但投弹继承机速上限 160 m/s。
  - 服务端"加力即响"在 SB-01 删除，`/sonicboom` 在 FIN-1（10-25）删除。
- **弹体采样**：`SonicBoomTrack.boom` 要求局部极小两侧共 7 个样本全部超音速。客户端高速实体丢一次位置更新就会出现低速样本，整段作废。时钟用 `System.nanoTime`，而船的位置是按帧插值的渲染变换，两者不同步，速度会抖。
- **其他问题**：`onClientTick` 里 `catch (Throwable ignored)` 吞掉所有异常。声音放在 `SoundSource.WEATHER`，关雨声会连音爆一起关。
- **观战抽搐**：VS `MixinGameRenderer.preRender`（`@Inject(method="render", at=HEAD)` → `shipWorld.updateRenderTransforms(tickDelta)`）在 `GameRenderer.render` 开头才更新本帧渲染变换。Forge 的 `RenderTickEvent` START 在它之前，`ObserverController.frame` 却在 START 用 `pointToWorld(..., true)` 求镜头，取到的是上一帧的姿态。

## 3 设计（已实现）
- **`SonicBoomClient`**：
  - 音速 100 m/s，同时决定凝结云马赫数（93–105 m/s 出云）、扬尘（75 m/s 起）和锥扫音爆。
  - 每 tick 用 `vapour()` 的强度判断起云：`SonicBoomTrack.barrier()` 检测上升沿，同一机体 6 s 一次，然后调 `barrier(...)`：
    - 旁观者在 距离/c 后听到（最多 3 s），响度按 1.2 马赫算；
    - 驾驶员立即听到，响度 0.35，轻微震屏；
    - 两声 N 波双响都排进 `SonicBoomFx` 队列，播放时从当时镜头位置朝声源方向偏移几格放出；
    - 同一机体随后 3 s 内到达的锥扫音爆静音（`quietUntil`）。
  - 测速用 tick 时钟（`tick/20`）和船的 tick 变换（新增 `VS2ReflectionHelper.getTickPositionInWorld`，不取渲染变换）。
  - 只有 `ChaseableMunitions` 会响（导弹、火箭、制导炮弹、炸弹，不含子弹）；全局每秒最多 6 次新音爆。
  - 声音改到 `SoundSource.BLOCKS`；异常每会话记一次 WARN。
- **`SonicBoomTrack`**（纯数学）：
  - 判断超音速改用窗口两端的路程速度（`pathSpeed`）；
  - `speed()` 取最近 5 步速度的中位数；
  - 新增 `barrier`、`barrierDelay`、`quietUntil` 和几个常量。
- **`ObserverController`**：载具镜头求解从 `frame(RenderTickEvent)` 移到 `vehicleFrame()`，由 `camera(ComputeCameraAngles)` 先调用再应用，此时 VS 已更新本帧变换。武器视角仍在 START。
- **明确不做**：
  - 不改 TAOV 飞机速度；
  - 不改吊舱、潜望镜、追弹镜头（同类风险已写进经验，未实测）；
  - 不恢复服务端音爆；不加命令或配置项（`setSoundMps` 保留，无入口）。

## 4 验收
- 4.1 `test_sonic_boom.py` 全部通过：
  - 原有用例：1.5 马赫过顶 1 声且在锥上、亚音速 0 声、往返 3 声、背向加速 0 声、导弹 1 声、响度、凝结云。
  - 新增：
    - 1.3 马赫每 4 次丢 1 次更新仍响 1 声；
    - 中位速度 130±15；
    - 起云 2 次（冷却 6 s）；
    - 延迟 150 格 1.5 s、900 格封顶 3 s；
    - 静音窗口内锥扫 0 声；
  - 接线检查：100 m/s、起云就响含驾驶员、`ChaseableMunitions`、tick 时钟和 tick 变换、不吞异常、限速、BLOCKS。
- 4.2 `test_observer_camera_order.py`：载具求解在 `ComputeCameraAngles` 里、在 `setYaw` 之前；START 不再读船姿态；武器视角仍在 START；数值模型显示旧时序下飞机帧间跳 1.6 格，新时序为 0。**这只是调用点守卫，不是行为测试。**
- 4.3 旧代码反例：
  - 恢复"7 样本全超音速" → 抖动用例 `JITTER_N 0` 失败；
  - 旧 `ObserverController` 上守卫失败（找不到 vehicleFrame）。
- 游戏内检查：
  1. AI 战机冲刺到约 95–100 m/s 时出现凝结云，旁观者随即听到双响，远处的晚到但不超过 3 s；
  2. 自己驾驶时出云能听到较闷的一声；
  3. 导弹掠过有一声，机炮、子弹不响；
  4. 火箭齐射不会连响刷屏；
  5. 观战 1–8 号机位跟随 100 m/s 以上的飞机，画面不抽搐；
  6. 天气音量调为 0 时仍能听到音爆。

## 5 自检
- [x] 推送：`fix/boom-observer-cam`，合入 `integrate-20261014`
- [x] 编译：Forge 类路径 javac，改动的 5 个文件 0 错误
- [x] 测试：`test_sonic_boom` ALL PASS；`test_observer_camera_order` ALL PASS；相关 31 个测试中的失败全部在 10-26 基线失败清单内（见第 6 段）
- [x] 旧代码反例失败（4.3）
- [x] 不再吞异常：每会话记一次 WARN；静态状态在登出时清空
- [x] 协议、存档、注册 ID 未改

## 6 结果
- 编译通过、替身测试通过；**游戏未验**。
- 相关测试（引用 VS2ReflectionHelper、SonicBoom、ObserverController 的 31 个）：10 个失败，都在 10-26 基线失败清单里。`test_munition_terrain` 在两次批量运行中各失败一次，单独连跑 10 次全部通过，按同样顺序批量重跑也通过。它在本分支改动之前的整合线上就失败过一次，判定为既有的间歇问题，与本卡无关（第 7 段）。

## 7 风险与未知
- 玩家机实际极速未测；如果常态飞行就在 93–105 m/s，凝结云和音爆会比较频繁（同一机体 6 s 冷却，全局每秒 6 次封顶）。
- 镜头修复依赖 VS 的注入点（render HEAD）；VS 版本变化时要复查。
- `test_munition_terrain` 只在批量运行时偶发失败，原因未查明，留待后续。
