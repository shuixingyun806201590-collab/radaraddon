# BOOM-3 起升钢索 + 吊钩：铅垂吊钩级、升降、抓货

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：C1、C2 已推，待审（Fable）
- 来源：策划卡 [PL-011](../plans/PL-011-telescopic-boom-20261103.md)"追加：起升钢索与吊钩"；用户 11-03："加起升钢索和吊钩"，选"升降+抓货，分阶段"
- 执行：Claude Opus 5.5 / 高（会话 session_01AcTM7PBK7ujiyuffYrC6zX）；允许替代：无
- 准入：推送 GitHub；容器无游戏库，编译由 Grok 4.6 打包时补
- 审查：Claude Fable 5.1 / 最高（树内新级别种类 + 改级数上限 + 扩展协议 + 抓放方块走领地检查）；不是执行会话
- 基线：`integrate-20261014@c0c1f344`｜分支名：`feat/crane-hook`（只推分支：不合整合线、不开 PR、不部署、不跑 reobfJar）
- 部署：本卡不部署｜合并整合线后由 Grok 4.6 部署（双端同 jar 全退再进：扩展协议升 13）
- 相关技术卡：[TK-005](../../../工作经验/tech/TK-005-nested-contraption.md)（全部不变量；完成后追加"起升吊钩级"段）
- 不许碰：旧 Registry ID / 旧 NBT 键 / SavedData；转台、伸缩臂、变幅已有行为；玩家船尺寸上限；主通道

## 1 目标与玩家可见结果
吊臂头（`crane_boom_head`）正下方放一个**吊钩**（`crane_hook`，新方块）→ 组装后吊钩成为下一级，用钢索挂在吊臂头的导向滑轮下：
- 吊臂怎么变幅、伸缩、回转，吊钩始终**铅垂**（不跟着吊臂歪），在吊臂头正下方；
- 炮手座按住 R 起升、L 下放（默认键，可改），GUI / 红石不做（C1）；落到地面或方块上自动停；
- 钢索从吊臂头导向滑轮竖直垂到吊钩，随长度伸缩；
- C2：坐在座椅上按 M（或右键吊钩方块）→ 吊钩把正下方粘连的一团方块（Create 粘合规则，≤1024 块）抓起挂在吊钩下，保持世界朝向；再按一次 → 在当前位置放下（转到最近的 90°），落点被占 / 领地保护 / VS 船上 → 拒绝并提示。
- 拆装：吊钩按钢索长度 0 停回吊臂头正下方（同伸缩臂"按偏移 0 停放"）。

## 2 已证事实（基线 c0c1f344）
- 子级 local→world 只有一个定义：父∘子（`OrdinanceTelNestOps.nestApplyRotation`）；子级绕自己的座位中心转（`nestSeat` 返回座位中心）；`nestRotationState`、渲染 mixin、`place` 都按实体 `getRotationAxis()`/`getAngle()` 计算。
- 伸缩臂级：实体 `angle` 当伸出量；变幅级：实体轴 = `luffAxis(face)`，`nestSeat`/`place` 加销轴公转（TK-005"伸缩臂平移级"段）。
- CBC 炮座"保持世界方位"：每 tick 写 `poce.yaw = 初始 − 上面各级方位`（`tick` 里 `yawAbove`）——树内已有"按祖先姿态反算自身角度"的先例。
- 实体 tick 先于方块实体 tick（`prevAngle = angle` 在实体 tick 开头），各级角度都在一级 BE tick 里写，同一 tick 内父先子后（`tree` 广度优先），所以父级插值与子级插值线性一致。
- 级数：根转台 → 变幅 → 伸缩臂 → 臂头（臂端挂载级）→ 吊钩 → 货物 = 6 级，超过 `MAX_LEVELS = 5`（`OrdinanceTelNestOps.java:85`）。
- 10-21 撤回过一版抓货（`4c942898`，`OrdinanceTelCargoOps`）：抓取前逐块发 `BreakEvent`、放下逐格发 `EntityPlaceEvent`、VS 船盒内拒绝、货物级 Y 轴钉住 −yaw。撤回是用户决定，不是 bug；本卡 C2 以它为底稿。
- TK-005 不变量全部适用：组装位姿守卫、子级认领、`TEL/CBC/SEAT` 弱引用、`bakeFacing` 转 `stabilizedSubContraptions`、`stashServo`、只经 `controlFor` 建控制器（构造点 = 4）、失败 `warnOnce`。

## 3 设计（定死）
### C1 吊钩级（升降、铅垂、钢索）
- 新方块（顶层，`crane` 包）：`CraneHookBlock`（水平朝向，无方块实体，新 ID `crane_hook` 方块/物品）。纯类 `CraneHoistMath`：钢索长默认/上限、导向滑轮位置、`plumbAngle`、悬挂点公式。
- 树接入：`KIND_HOIST = 6`。`kindOf(臂头) = KIND_HOIST`、`cutFace = DOWN`，**只在臂头正下方是吊钩时**成为挂点（`peelHost`、`discoverHubs` 两处过滤；客户端晚绑定 `hoistHub` 同样认"座位正上方是臂头"）。`structural` 包含它（照转台 spawn/peel）。
- 吊钩级实体：`ControlledContraptionEntity`，旋转轴 = 臂头朝向顺时针的水平轴（横过吊臂 = 变幅轴）；**实体角 = 铅垂角**，每 tick（两端）由 `CraneHoistMath.plumbAngle` 按宿主姿态算：`u = host.reverseRotation(世界上)`，投到垂直于轴的平面，取使本级局部上方转到 `u` 的角；`VecHelper.rotate` 自检反号。**控制器角 = 钢索长**（格），伺服/限位/同步/存档都在控制器里。父∘子定义不变（渲染、碰撞、反转、拆装照旧按实体轴角算）。
- 位置：`nestSeat` 对吊钩级：`宿主帧 = 臂头中心 + 导向滑轮偏移(0,−4/16,0) + (12/16 + 长度)·宿主帧世界下方`。组装姿态（长度 0、变幅 0）恰好 = 臂头下一格中心，`atAssemblyPose` 成立。
- 控制器：`OrdinanceTelNestControl.makeHoist()`；`linear()` = 臂或吊钩（格单位、步进 `TelescopicBoomMath.step`、0.25 格重同步、限位 [0, 32]，默认 [0,16]、速度默认 2 格/秒）；吊钩伺服**不写实体角**；存档新增键 `TelHoistLen`（只在吊钩级子实体 NBT）。
- 服务端：下放时探测吊钩级及其下各级的底面（世界下方，复用臂的 3×3 前沿采样，抽成 `blockedAlong`），碰到方块 / 未加载 / 树外结构就停（目标 = 当前值）。只读世界。
- 排除：`aimNodes`、`bakeRestPose`、`childYawAxis`、`driveBooms`、`driveLuffs` 都不碰吊钩级。
- `MAX_LEVELS` 5 → 7（吊钩 + 货物在伸缩臂之下）。
- 控制：炮手座 `TEL_HOIST_UP/DOWN`（默认 R / L）→ `TelGunnerActionPacket` action 9/10/11（起升/下放/停），预留 12 = 抓/放（C2 实现）；**扩展通道协议 12→13**；按住每 8 tick 续发，服务端 15 tick 超时停（同臂键）。
- 渲染：`CraneCableRenderer` 画起升钢索：上端 = 宿主 `toGlobalVector(导向滑轮中心)` + 世界下方 × 滑轮半径，下端 = 吊钩级 `toGlobalVector(吊钩顶)`；钢索竖直。
- 美术：臂头模型加导向滑轮（滚筒后下方，x6–10，不与滚筒/横梁重叠）；吊钩方块模型（滑轮组外壳 + 黄黑条纹 + 钩），生成脚本 `gen_telescopic_boom_art.py`；演示页同步。
### C2 抓货
- 底稿 `4c942898` 的 `OrdinanceTelCargoOps`：吊钩级的吊钩方块抓正下方粘连团块为下一级（货物级，Y 轴，角度钉住保持世界朝向），放下在当前位置取整 90°。逐块 `BreakEvent` / 逐格 `EntityPlaceEvent`；VS 船盒内拒放；不抓转台自身方块；货物级不再剥离下级。
- 入口：炮手座 action 12（M）、右键结构上的吊钩方块。
- 明确不做：钢索摆动 / 惯性；货物与世界的碰撞推开；装上 VS 船；起升时的上方阻挡；红石 / GUI 控制钢索（GUI 只显示）。

## 4 验收（不许删改）
- 铅垂：根 Y 回转 × 变幅 −10..80° × 伸缩 0..N，吊钩级世界上方 = (0,1,0)（误差 < 1e-6）；吊钩中心在导向滑轮正下方 0.75+L → `test_crane_hook` 代数段（javac 跑真实 `CraneHoistMath` + 按 TK-005 约定合成父∘子）。
- 回归：不做铅垂（角 0）时吊钩随臂歪 → 断言失败；悬挂点用宿主帧下方 (0,−1,0) 代替世界下方 → 失败；变异（铅垂角反号、去自检、偏移常数改、长度不夹限）全部被捕获。
- 组装姿态：长度 0、变幅 0 → 座位 = 臂头下一格中心（`atAssemblyPose` 成立）。
- 下放阻挡：地面 / 方块 → 停在上面一格；自身方块不算障碍 → 源码约定 + 代数。
- 不破坏：`test_tel_nest`、`test_tel_levels`（级数上限改 7 后通过）、`test_tel_gunner`、`test_tel_nest_review`、`test_telescopic_boom`、`test_boom_luff`、`test_crane_cable` 全过；构造点 = 4。
- 协议钉：`test_rack_launch_seat`、`test_rcws_world_aim` 接受 13 后通过。
- C2：抓取前每块 BreakEvent、放下每格 PlaceEvent、拒绝时一个方块都不动 → `test_crane_hook` 源码约定 + 纯函数测试。
- 游戏内检查项（交整合卡清单）：
  1. 转台 + 变幅铰座 + 伸缩臂 + 臂头，臂头下放吊钩 → 组装：吊钩挂在臂头下，钢索可见。
  2. 炮手座按住 L 下放、R 起升、松开停；落地自动停。
  3. 变幅上扬 / 下俯、伸缩、回转时吊钩始终铅垂，无抖动、无错位；站在吊钩上被带着走。
  4. 存档退出重进：钢索长度、限位保留；客户端吊钩位置一致。
  5. 拆装：吊钩回到臂头正下方落地。
  6. C2：吊钩下粘一团方块 → M 抓起 → 回转 → M 放下；领地内 / 落点被占 → 拒绝提示，方块不丢不复制。

## 5 自检
- [x] 已推送，提交号：C1 305a0cff、C2 见分支头
- [ ] 编译通过：未跑（容器无游戏库）
- [x] 相关测试全跑：test_crane_hook 93、crane_cable 65、boom_luff 54、telescopic_boom 185、tel_nest 28 / levels 27 / gunner 25 / nest_review 24、rack_launch_seat PASS、workspace check PASS
- [x] 回归测试在旧代码上失败：harness 内不做铅垂 / 用宿主帧下方两种旧行为断言失败；9 个变异全捕获
- [x] 无吞异常（hoist tick / release cargo 走 warnOnce）；新静态表 HOIST_KEY 弱引用，LAST_HOOK 按玩家 UUID
- [x] 协议 / 存档键 / 注册 ID：扩展通道 12→13；新 ID `crane_hook`；新键 `TelHoistLen`、`TelCargo`；吊臂头新增方块状态属性 `hook`（默认 false，旧档兼容）
- [ ] 与整合线冲突文件
- [x] 未违反 TK-005 不变量（父∘子未改；构造点 4；级数上限按卡改为 7）

## 6 结果
- C2（`feat/crane-hook`）：`OrdinanceTelCargoOps` 以 `4c942898` 为底稿移植：吊钩级上的吊钩抓正下方粘连团块为货物级（Y 轴，角度钉在 `CraneHoistMath.cargoAngle` 抵消吊钩朝向），放下按当前位置取整 90°；抓前逐块 `BreakEvent`、放前逐格 `EntityPlaceEvent` + 越界/占用/VS 船盒检查，任一拒绝都不动方块。控制器经 `OrdinanceTelNestControl.cargo` 工厂建（OPS 构造点仍 4），存档键 `TelCargo`。入口：座椅 M（action 12，同一玩家 10 tick 内只认一次）、右键结构上的吊钩（`CraneHookInteraction`）。演示页可抓放木箱，预览 `telescopic-boom-cargo.png`。编译未跑；离线测试通过；游戏待验。
- C1（`feat/crane-hook`）：第 3 段 C1 全部。导向滑轮实际放在头帧下 6.5px（不是草稿的 4px）：4px 时变幅 >50° 铅垂钢索会穿过臂头后面的臂身底面，6.5px 到 80° 都不碰内节（`test_crane_hook` 余量检查）。GUI 不能打开吊钩级（臂头未注册结构交互），只用座椅键。编译未跑；离线测试通过；游戏待验。

## 7 风险与未知
- 铅垂只能抵消绕吊臂横轴的倾斜；树里还有别的轴（例如转台装在俯仰炮塔上）时吊钩会斜，抓放按 5° 拒绝。
- 吊钩级跟随变幅时 Create 实体插值与父级插值是否完全同步（同 tick 写入，理论一致），实机待验。
- 起升时货物撞上方方块不探测。
- 绳很短且变幅很高（>70°）时吊钩会贴到 / 插进臂身（真吊机同样会碰臂），树内结构之间没有碰撞，只是外观。
- 带货拆装整台转台：吊钩按绳长 0 停回臂头下、货物在吊钩下，落点可能压到地形或臂身（Create 会把挡路方块打掉）；建议拆装前先放下货物。
- 放下货物就在当前悬挂位置取整，不会自己落到地面（悬空也能放，和 Create 结构拆装一致）。
- CC 外设若按级别枚举子级，会把吊钩级当一个普通伺服（值是格）。
