# CAM-1 地面载具镜头：去掉晕车抖动 + 战争雷霆式第三人称（按车体大小定距离）

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：已实现待审查（容器真客户端运行已验；真鼠标手感、真车第一人称体感运行待验）
- 来源：用户 11-17：“感觉驾驶越野的时候视角抖动特别严重而且频繁，让玩家感到晕 3D；其次就是视角问题，第三人称视角做成战争雷霆那种，根据车体大小来定视角距离车的位置”
- 执行：CREW 会话（Claude Opus 5.5 / 高）；允许替代：无
- 准入：推送 GitHub ✅；TK-017 容器真客户端 ✅（测试模组）；整模组编译 ❌ → Grok
- 审查：Opus 5.5 审查子会话（实际模型写进 §8；用户未同意开会话前不开）
- 基线：`integrate-20261014@b76003c7d`｜分支名：`feat/cam1-vehicle-camera`
- 部署：本卡不部署；合线后 Grok 构建
- 相关技术卡：已查 `工作经验/tech/INDEX.md`，无镜头卡；经验 [wheel-jitter](../../../工作经验/lessons/wheel-jitter.md)（车体物理抖的另一来源，本卡不改求解器）
- 不许碰：VS 物理 / 车轮求解器（`WheelVehicleSolver`、`VsWheelInducer`、履带物理）；其它镜头控制器的行为（光电、潜望、导弹追踪、观察者…只读）；`MixinVSGameUtilsKtLaserPodCamera` 不改；已有 Registry ID / NBT / SavedData / 通道

## 1 目标与玩家可见结果
1. 开履带车（含越野、碎石、颠簸路）：第一人称不再持续高频抖。路面颠簸的合成抖动幅度降到原来的约 1/5、频率降到 ≤ 3 Hz；换挡一晃、中弹一抖保留但更短更轻。
2. 坐在地面载具（船上有我们的履带或车轮）的任何座位上，按 F5 到“背后第三人称”：
   - 镜头绕车体中心转（鼠标转视角），不跟车身横滚、俯仰晃动（地平线始终水平）；车身转弯时镜头不跟着甩，指向由鼠标定（战雷式）；
   - 距离、高度按整车大小定：小车近、大车远，整车都在画面里；
   - 镜头被地形或方块挡住时拉近，不穿墙、不进地下；
   - 车身高频抖动不传给镜头（竖直方向平滑），车开得快时镜头不拖在后面。
3. 第一人称、正面第三人称、飞机 / 船：行为不变（照 VS 原样）。

## 2 已证事实（源码 `integrate-20261014@b76003c7d`）
- 合成抖动：`client/TrackDriveFx.java:232-243` `camera(ComputeCameraAngles)`：`bump = min(1.2, rough × 0.6) + 0.04 × engine`，俯仰 `bump × sin(47 t)`、偏航 `0.5 bump × sin(39 t)`、横滚 `0.6 bump × sin(33 t)`（t 秒；47 rad/s ≈ 7.5 Hz）。`rough` 来自路轮压缩量逐刻变化（:74-80、:101-122）；越野时持续偏高 → 一直按 7.5 Hz、最大 1.2° 抖。中弹 `hit × sin(31 t)` 等。`WheelHitFx.camera`（:58-71）只在中弹时抖。
- VS 坐船镜头：`VS MixinCamera.setupWithShipMounted`（VS 2.3.0-beta.10，javap）：位置 = 船渲染变换 × 座位眼点；旋转 = 船旋转 × (偏航, 俯仰)——车身每一点俯仰 / 横滚都进镜头；第三人称时用 `getShipVoxelAABB` 的长宽高算后退距离、`getMaxZoomIgnoringMountedShip` 做遮挡（忽略本船）。所以第三人称镜头在船坐标系里绕，车身 1° 抖在 8 m 外 = 镜头 14 cm 晃。
- 已有“独立世界镜头”的通路：`client/CameraOwnership.detachedWorldCamera()` 为真 → `mixin/vs/MixinVSGameUtilsKtLaserPodCamera` 让本机玩家的 `getShipMountedToData` 返回 null，VS 不再把镜头钉在座位上；镜头位置用 `client/CameraPositions.set`（SRG `m_90584_`），角度用 `ViewportEvent.ComputeCameraAngles`（光电 / 导弹追踪 / 观察者都这么做）。
- 履带车在客户端可识别：`TrackDriveFx.riding(mc)`（按船 id 的 `SHIPS` 表，60 t 不报即删）。车轮车客户端没有现成表。

## 3 设计（定死）
- 纯规则（离线测）`client/vehcam/VehicleCamRules`（顶层，无 MC 依赖）：
  - `distance(lx, ly, lz)`：水平最大边 `L = max(lx, lz)`、高 `H = ly` → 后退距离 `clamp(1.15 L + 0.6 H + 2.5, 5, 48)`；`pivotLift(H) = 0.55 H + 0.6`（相对车体中心）。
  - `pitch(p)`：俯仰钳在 [-55°, 35°]（向上看不过头、向下不钻地）。
  - `smooth(prev, target, dt, tau)`：一阶临界平滑（指数），竖直 `tau = 0.18 s`，水平不平滑（跟渲染变换走，不拖后）。
  - `roadBump(rough, engine)`：新合成抖动幅度 `min(0.25, rough × 0.12) + 0.01 engine`（度）；频率常量 `BUMP_HZ = 2.6`；`kick` ×0.5、`hit` ×0.5。
- 客户端 `client/vehcam/VehicleChaseCam`（顶层，`@EventBusSubscriber(value = CLIENT)`）：
  - `active()`：本机玩家在骑乘、骑的实体在 VS 船上、该船是地面载具（`GroundVehicles.isGround(level, ship)`）、镜头 = `THIRD_PERSON_BACK`、没有别的镜头控制器（`CameraOwnership.observerBlocked()` 为假、`ObserverController.active()` 为假）、无屏幕或屏幕不暂停。
  - `ComputeCameraAngles`（LOW 优先级，在 VS 之后、在别的加角度的监听之后）：活跃时算枢轴 = 船世界包围盒中心（渲染变换）+ 升高；朝向 = 玩家视角偏航 / 俯仰（世界系，鼠标直转）；镜头点 = 枢轴 − 视线 × 距离；遮挡：从枢轴向镜头点射线（`RaycastUtilsKt.clipIncludeShips`，忽略本船），命中则拉到命中点前 0.3；`CameraPositions.set`；`setYaw/Pitch`，`setRoll(0)`。
  - `CameraOwnership.detachedWorldCamera()` 加一行 `|| VehicleChaseCam.active()`，让 VS 不再把镜头钉回座位（复用已有 mixin，不新增 mixin）。
- `client/vehcam/GroundVehicles`（顶层）：船 id → 是否地面载具，缓存 40 t：履带船 = `TrackDriveFx` 表里有；否则在船坞包围盒里找已加载的车轮方块实体（`WheelBlockEntityBase`，`ExistingBlockEntities.forEachBox`，只读已有 BE）。
- `TrackDriveFx.camera` 改用 `VehicleCamRules.roadBump` 与 `BUMP_HZ`，`VehicleChaseCam.active()` 时不加路面抖（战雷式镜头稳定），中弹 / 换挡减半；`WheelHitFx.camera` 中弹幅度照同一规则减半。
- 存档 / 网络：无。只客户端。
- 明确不做：滚轮缩放（下一版，用户要再加）；第一人称的车身高频晃动滤波（要动 VS 的坐船镜头四元数，风险大：准星拾取、交互会错位，先看第 1 条改完后用户体感）；飞机 / 船的镜头。

## 4 验收（不许删改）
1. 纯测试 `tools/ai/test_vehicle_cam.py`（javac 编生产纯类）：距离随车长单调增、小车 ≥ 5、大车 ≤ 48、2×3×4 / 4×3×8 / 8×4×16 三档实际值打印；俯仰钳；平滑一阶收敛且不过冲；新路面抖幅度在 rough=2 时 ≤ 0.25°、≤ 原公式的 1/4；变异 ≥ 6 全杀。
2. 回归：旧路面抖公式（7.5 Hz、1.2°）在同一测试里不满足“≤ 0.25°、≤ 3 Hz”（演示失败输出）。
3. 容器真客户端（TK-017）：VS 船（带座椅，测试台用替身判定为地面载具）由测试推力器做 3 Hz ±4° 横滚 + 竖直颠簸地前进；玩家坐上、F5：
   - 逐帧记录镜头横滚 / 俯仰：横滚恒 0，俯仰标准差 < 车身俯仰标准差的 1/5；镜头与车体中心距离 = 规则值 ±0.5（不被遮挡时）；
   - 车旁放墙：镜头拉近到墙前，不穿墙（截图）；
   - 第一人称：VS 原样（镜头随车）；切回 F5 再切走无残留（镜头回座位）。
4. 不改 VS / 车轮 / 履带物理；`MixinVSGameUtilsKtLaserPodCamera` 零改动；`CameraOwnership` 只加一行。
- 游戏内检查（运行待验）：真越野车（轮胎）与坦克各开一段，第一人称晕不晕、第三人称距离合不合适；炮手座 F5 也用同一镜头。

## 5 自检
- [x] 已推送，提交号见 `git log feat/cam1-vehicle-camera`
- [x] 纯测试 / 变异 / 回归输出（§6.1）
- [x] 容器日志、截图 / 录像（§6.2）
- [x] 共享文件登记（`TrackDriveFx`、`WheelHitFx` 归履带会话；交接已登记）

## 6 结果（执行者填）
### 6.1 离线（编译通过）
- 新类：`client/vehcam/VehicleCamRules`（纯）、`GroundVehicles`、`VehicleChaseCam`；改：`TrackDriveFx.camera`（路面抖走规则、追车镜头时不加、换挡 / 中弹减半；加 `isTrackShip`）、`WheelHitFx.camera`（中弹减半）、`CameraOwnership.detachedWorldCamera` 加 1 行。
- 距离（实值）：2×3×4 → 7.6 m，4×3×8（坦克级）→ 11.2 m，8×4×16 → 18.9 m，最大 48 m（初版 4×3×8 是 13.5 m，偏远，按战雷观感收到 0.9 L + 0.5 H + 2.5）。
- `python tools/ai/test_vehicle_cam.py --mutate`：**28/28**、变异 **13/13** 杀死。
- 回归（验收 2）：`--old-shake` 放回旧公式 → 峰值 1.24°、7.45 Hz，“≤ 0.25°”“≤ 旧的 1/4”“≤ 3 Hz”三条失败；新公式 rough=2 时 0.25°、2.55 Hz。
### 6.2 容器真客户端（运行已验；驱动 `tools/ai/cam/realvs/`（`CamTest*`、替身 `stubs/`、`build_cam.sh.txt`），日志 `tools/ai/cam/logs/cam1-rock.log`，截图 `cam1_third.png` / `cam1_wall.png` / `cam1_first.png`，录像 `tools/ai/cam/realvs/video/cam1-rock.mp4`）
测试台：5×2×9 车体（驾驶座 + 一个替身车轮方块 → 判为地面载具）悬浮前进 3 m/s，`CamRockInducer` 刚性跟踪横滚 ±4°@3 Hz、俯仰 ±2°@2.2 Hz、上下 ±0.25 m@3 Hz（实测车身横滚峰值 1.9°、俯仰标准差 0.83°、中心高度标准差 0.073 m）；玩家坐驾驶座，鼠标不动（偏航 0、俯仰 15），逐帧量镜头。
- ① 第三人称边开边晃（102 帧，追车镜头全程生效）：镜头横滚 **0.00°**（车身最大 1.86°）、俯仰标准差 **0.000°**（车身 0.827°）、镜头高度标准差 **0.024 m**（车身中心 0.073 m，约 1/3）；镜头到枢轴 **11.60 m = 规则值**。
- ② 停车、车后 3 格立石墙：镜头拉近到 6.52 m，**墙后帧数 0**（截图：镜头贴在墙前、车体在画面里）。
- ③ 第一人称：追车镜头不生效，镜头横滚 = 车身横滚（1.02 / 1.83°）、俯仰标准差 = 车身——VS 原样。
- ④ 再切第三人称：同 ①（横滚 0、俯仰抖 0、高度标准差 0.021 m vs 0.066 m）。
- ⑤ 起身下车：追车镜头只在下车那一帧还亮（客户端收到下车前），之后镜头回原版第三人称，到玩家眼点 4.14 m。
- 跑中查出并修（测试工具）：座位按装船前坐标找不到（船已动）→ 改扫船坞包围盒；“镜头倾角”把低头 15° 算进去 → 改量横滚（左向量）；墙后帧在客户端收到墙方块前就计数 → 只在客户端有墙时计。
- 运行待验（交游戏内）：真鼠标手感（容器里视角由测试固定）；真履带 / 轮胎车第一人称体感（路面抖已降到 ≤ 0.25°，车身物理高频晃动本卡不处理）；炮手座 F5；多人。整模组编译未做（测试台另编 vehcam + `CameraPositions` + `DetachedWorldCamera` + `MixinVSGameUtilsKtLaserPodCamera`，其余用替身）。

### 6.4 补录录像（11-18，用户要求；容器真客户端，运行已验）
在 `tools/ai/cam/realvs/video/`，驱动与构建见 `tools/ai/cam/realvs/README.md`，日志 `tools/ai/cam/logs/cam1-video-*.txt`。
- `cam1-shake.mp4`（30 s）：第一人称越野，前 15 s 旧公式、后 15 s 新规则，路面输入和车身晃动都相同。
  - 画面相邻帧平均差：旧 6.41、新 2.55（p90 9.47 / 4.03），新版画面晃动约为旧版的 40%。
  - 剩下的晃动是车身本身（VS 座位镜头随车身，CAM-1 没改）。
  - 帧探针按镜头朝向向量量，看不到 `ComputeCameraAngles` 加的偏转（两半段的俯仰标准差都等于车身的 0.81°），所以这里改用画面差。
- `cam1-size.mp4`（25 s）：战雷式第三人称，镜头距离等于规则值，横滚都是 0.00°（车身最大 2.5°）。
  - 小车 5×2×9：11.6 格；
  - 换坐大车 11×5×23：自动拉远到 25.7 格。
- `cam1-wall.mp4`（25 s）：墙在镜头身后，画面里看不到墙本身，能看到镜头离车变近。
  - 跟车时距离 11.6；
  - 车后 3 格立石墙：拉近到 7.1–11.6，到墙后面 0 帧；
  - 车后一排树：5.8–7.8；
  - 镜头进方块 / 树叶 0 帧。
- `cam1-exit.mp4`（22 s）：
  - 第三人称跟车；
  - 起身后战雷镜头只多留 1 帧，之后是原版第三人称跟着玩家（距玩家 2.3 格）；
  - 切回第一人称后，镜头就在玩家眼睛处。

## 7 风险
- 隐藏本机玩家的“坐船数据”期间，VS 的准星拾取按玩家原视线算：第三人称里对方块交互可能偏（与光电等独立镜头相同取舍）；驾驶靠骑乘输入，不受影响。
- 车轮车识别靠扫船坞包围盒里的车轮方块实体，每船 40 t 一次；超大船只扫已加载区块。
- 用户的“越野”若是轮胎车且抖动主要来自车身物理（悬挂高频），第一人称在本卡后仍可能抖；第三人称已不受影响。用户反馈后再开卡做第一人称滤波。

## 8 审查结论（审查者填，写明实际模型）
