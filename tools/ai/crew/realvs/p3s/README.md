# CREW-P3S 炮镜：容器真客户端测试台（TK-017）

卡：`docs/ai/tasks/2026-11-18-crew-p3s-scope.md` §4.2。在 P3 测试台（`../p3/`）上加真炮镜类和真 CBC 炮座。

## 组成
- `build_p3s.sh.txt`：P3 测试台的源码清单，另加：
  - 真炮镜源码：`cannon/CannonScope{Attachments,Aim,AimSample,Settings,Interact,Occupancy,Ballistics}`、`cannon/ScopeTaovBridge`、`cannon/ModernCannonScopeBind`、`firecontrol/FireControl*`、`firecontrol/MunitionLoadout`、`client/CannonScopeOptics`、`client/CannonScopeEnterClient`、`item/CannonScopeItem`、炮镜的 7 个包和 `network/SafeClientDispatch`；
  - 本分支的 `crew/backend/CrewScopeRead`（不带 TAOV、不带地面 AI，测试台和 `GroundGunBackend` 共用）；
  - 编译类路径加 CBC 5.8.2 jar；资源加 `textures/gui/cannon_scope/`（缺了镜框贴图会画成紫黑格）。
  - `OLD=1 P3SRC=<旧代码检出>`：旧代码只编 S1 驱动，用 P3 的记录用后端。
- 测试台替身（`stub-*.java.txt`，都只替真类够不着的部分）：
  - `RadarAddonMod`：多注册 `cannon_scope` 物品（真 `CannonScopeItem`，方块用普通方块；旧的放置炮镜方块不在台上）。
  - `network/RadarAddonNetwork`：主通道只注册 7 个炮镜包，编解码用真类。客户端 → 服务端用真处理器（先计数）；服务端 → 客户端只计数、打日志，挂件同步照真钩子调 `clientApply`。S1 的“没发进镜包”就靠这里的计数。
  - `cannon/ScopeTaovBridgeInner`：无 TAOV 时的答案（台上 `ScopeTaovBridge.isPresent()` 为假，真类也不会调它）。所以伪造开火包在台上会停在 `isPresent`；真 TAOV 路径的闸是 `CannonScopeOccupancy.isOccupiedBy`，驱动直接查它为假。
  - `firecontrol/MunitionProbe`：返回 null。车组光学照样 try/catch，用默认弹道；密位表数值不在台上验。
  - `vs2/VS2ReflectionHelper`、`VSCompat`、`VsShipCache`：用 VS 自己的 API 回答炮镜类要的三四个调用（客户端用渲染变换，和真类一样）。
  - `client/CannonScopeClientController`：永远不在用（S1 后没有单独进镜）。`item/ModernCannonScopeItem` 只给 `instanceof` 用。
- 驱动：
  - `CrewP3SScope` / `CrewP3SScopeClient`（`-Dcrew.p3s=s1|gun`，新旧代码都能编）：
    - 建 P1c 仿真坦克，炮塔顶放真 CBC 炮座和铸铁炮（炮座 +2 格，炮块按玩家摆放那样互连），在船坞里组装出真 `PitchOrientedContraptionEntity`；
    - 挂、扳手翻面、Shift 空手取下、再挂，都走服务端真右键路径 `ServerPlayerGameMode.useItemOn`；
    - S1：玩家站在炮塔顶，客户端对准炮镜模型，按真使用键（真 `CannonScopeEnterClient` 射线发请求）。
  - `CrewP3SGun` / `CrewP3SGunClient`（`-Dcrew.p3s=gun`，只有新代码）：
    - 驾驶员、炮手入座，玩家坐车长座，按真键位。
    - 视角：静止时比较镜头和眼点；炮座以 30°/秒转 40 刻再转回，比较镜头和同刻服务端眼点；用真 `MouseScrollingEvent` 滚轮。
    - S2：先在视线上 100 / 400 格处放墙；再按 V 切手动，墙换到 400 / 100 格；按住 W 20 刻；最后 V 切回鼠标。
    - 占用：`tryOccupy` 代替现代炮镜进镜，台上只有一个在线玩家，就用他。
    - 伪造开火包、归零包。
    - 车体静止前倾 12°（`teleportShip`），手动按住 S 100 刻。
    - `/radar_crew leave` 后查出口清理。
  - `BenchGunBackend`：P3 记录用后端加真炮镜读取（`CrewScopeRead`：光学、目镜眼点、炮镜有人占着 → HAND）。没有炮座时和 P3 一样。
- 运行：`JVM_EXTRA="-Dcrew.p3s=gun" bash run.sh testmods/p3s.jar dl/cbc/createbigcannons-5.8.2-mc.1.20.1-forge.jar`，一轮约 70 s。
- **归零增量**（用户 11-18“两种都要”，卡 §3.4，`-Dcrew.p3s=gun` 后段 r 540–725）：
  - 构建清单另加 `network/CannonScopeSettingsPacket`、`client/screen/CannonScopeConfigScreen`（真界面）；替身主通道多注册 `CannonScopeSettingsPacket`（真处理器，界面的倍率 / 分划仍走它）。
  - 真 X 键：`run_xkey.sh.txt` 在同一个 xvfb 里起 `xkey.py.txt`，用 XTest 按下 / 松开 X，游戏里 `InputConstants.isKeyDown` 读到的就是真按键；客户端驱动写 `game/xkey.cmd` 触发。运行：`JVM_EXTRA="-Dcrew.p3s=gun" bash run_xkey.sh testmods/p3s.jar dl/cbc/...`。
  - Z1：X + 真滚轮一格、不按 X 滚轮、伪造 9999、关视角后发、离座后发。Z2：真界面点 + 7 次、挂上炮座、打开界面后服务端把手里换成泥土、空副手、一刻 50 包。
  - 审查 L2：S1 后 3 刻内再拒 5 次（不记日志），≥ 100 刻后再拒 1 次（一行，带“5 more”）。
  - `BenchGunBackend` 的 `zero` / `zeroHand` 同 `GroundGunBackend`，直接调真 `CrewScopeRead.setZero` / `setHandZero`，并计数。
  - 截图 `p3s-zero-300.jpg`：HUD 归零行 300（X+滚轮）、动作栏“炮镜归零 300 格”。
  - P3 回归：同一个 jar 用 `-Dcrew.p3=gun`。
  - 旧代码：`OLD=1 ... build_p3s.sh` 后用 `-Dcrew.p3s=s1`。
- 共用测试模组的两处改动：
  - `CrewVsTest` 的跳过列表加 `crew.p3s`。它会另建船，还把玩家拉上座位。
  - `vs2/VsPhysics` 替身加 `shipLevel`，船坞和船同一个维度。
- 日志节选：`p3sexcerpt.py.txt <latest.log> <out.txt>`，结果在 `tools/ai/crew/logs/p3s-*.txt`。截图 4 张：
  - `p3s-s1-refused.jpg`：拒绝提示；
  - `p3s-sight-mouse.jpg`：鼠标模式，刻线变暗；
  - `p3s-sight-manual.jpg`：手动模式；
  - `p3s-tilt-manual.jpg`：车体前倾，炮管标记。
