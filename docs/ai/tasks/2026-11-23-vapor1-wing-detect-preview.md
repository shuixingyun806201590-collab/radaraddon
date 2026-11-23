# VAPOR-1 机翼凝结云：判定 + 机翼提取 + 调试显示 + 最简小样

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收不许删改。视觉部分靠截图迭代，每轮在第 6 段记一行。

- 状态：已审（[PL-031](../plans/PL-031-vs-wing-vapor-20261123.md) 第 7 段用户 11-23 已拍板，本卡已按拍板改）
- 来源：策划卡 PL-031
- 执行：Claude Opus 5.5 / 高（新会话）；允许替代：无
- 准入：能推送 GitHub；能按 [TK-017](../../../工作经验/tech/TK-017-real-game-test-in-container.md) 在容器里跑真 VS 客户端出截图
- 审查：用户 11-23 免常规审查；Fable 只看 `WingExtract`、`VaporCondition` 两个纯算法类。不是执行会话
- 基线：`integrate-20261014@7493622f`｜分支名：`feat/vapor-1`
- 部署：本卡不部署
- 相关技术卡：TK-015、TK-017、TK-001；经验：[帧时序](../../../工作经验/lessons/vs-render-frame-timing.md)、[光影落点](../../../工作经验/lessons/shader-pack-draw-landing.md)、[公告板与混合](../../../工作经验/lessons/particle-billboard-blend.md)
- 不许碰：`client/Missile*`（只读参考）、`airc/*` 与 `MixinLevelChunkAircChange`、任何网络通道、`VsPhysics` 的施力方法、Registry / NBT / SavedData。新增 Mixin 先在卡上申请

## 1 目标与玩家可见结果
客户端自己判断“这条 VS 船是飞机、现在该出凝结云”，并知道机翼上表面、前缘、翼尖在船上的位置。
进游戏：`/radar_vapor debug on` 后，飞机翼面格被描出来、前缘一条线、翼尖两个标记，屏幕角上有空速 / 过载 / 离地高度 / 强度读数；低空拉杆时上翼面出现一层白色雾片、翼尖拖两条白线，松杆消失。成品观感留给 VAPOR-2/3。

## 2 已证事实（文件:行号，基线 7493622f）
- 客户端能拿船的运动量：`vs2/VsPhysics.java:221` `linearVelocity`、`:236` `angularVelocity`（世界系，格/秒、弧度/秒）、`:74` `allShips(level)`、`:215` `localBounds`（船坞包围盒）、`:254` `pointToWorld(ship, local, render)`。VS 查船只走 `VsPhysics`。
- 按 tick 采样用 tick 变换（`VS2ReflectionHelper.java:1734` `getTickPositionInWorld`），画的时候用渲染变换，且只能在世界渲染阶段读（帧时序经验）。
- 导弹尾烟的画法：`client/MissileFarTrail.java:66-67` 在 `RenderLevelStageEvent.Stage.AFTER_PARTICLES`，自有缓冲，受 `GpuProbe.AB_TRAILS` 对照开关管；`:109` 混合开、深度测试开、不写深度、不剔面；`:114` 读粒子档位。带子数学在 `MissileTrailMesh` / `MissileTrailCurve`。
- 光影：`client/ShaderPipelineCompat.java` `packInUse()`、`shadowPass()`；光影下世界内自绘走 `client/WorldColorBuffer`；烟的亮度走 `client/PackSmokeLight.java`。BSL 下 PositionColor 透明度被抬到 ≥50%，带贴图的 ≤0.1 被丢弃（光影落点经验）。
- 伪装方块按形状处理的先例：`airc/game/AircWatertight.java:56-76` 用 `shape.toAabbs()` 取每格的盒，`:79-81` 取不到形状时按 `blocksMotion()`；`:90-97` 是按名字认伪装家族（本卡**不**用名字）。
- 伪装方块的方块实体接口（本卡不需要，只作记录）：`observer/ReplayMaterialCapture.java:30-47`。
- 客户端命令的现成写法：`client/hmd/HudScaleCommands.java`（`RegisterClientCommandsEvent`）。
- 不变量：数据类型一律顶层类；FakeLevel 先 `VS2ReflectionHelper.isLiveMinecraftLevel(level)`（`:107`）；扫描只读已加载区块（`getChunkNow` 判空在前）、不创建方块实体；世界渲染用自有缓冲；客户端类不得被专用服路径引用。
- 无效试法（别人踩过）：发世界坐标或外推让效果跟船（TK-015）；加色混合画白色（公告板经验）；在 `RenderTickEvent` 里读渲染变换（帧时序）。
- 未证：Copycats(+) / CopyFox 各形状在客户端船坞区块里的 `getShape` 返回值（容器无 jar）。第一步核对，见 §3.1。

## 3 设计（定死）

### 3.0 包与类（全部顶层类，包 `com.yourname.radaraddon.client.vapor`）
| 类 | 职责 |
|---|---|
| `WingGrid` | 一条船的占用网格：每格是否实心、沿各轴的占用区间（从形状盒来）。纯数据 |
| `WingExtract` | 纯算法：`WingGrid` → `WingGeometry`。不引用 Minecraft 类 |
| `WingGeometry` / `WingPanel` / `WingStrip` / `WingTip` | 结果：法向轴、弦向轴、展向轴；左右主翼各一个 `WingPanel`；每个展向条带的前缘、后缘、上表面高度；翼尖点。船坞坐标减去包围盒最小角后存成 float |
| `WingScan` | 从客户端世界读方块填 `WingGrid`，分片执行，管缓存与重算 |
| `VaporCondition` | 纯算法：速度、角速度、姿态、高度输入 → 过载、雾幕强度、翼尖强度（含滞回与平滑状态 `VaporState`） |
| `VaporAltitude` | 从客户端世界取飞机离下方地面 / 水面的高度与海拔（只读已加载区块） |
| `VaporClient` | 事件入口：客户端 tick 更新候选船与状态；世界渲染阶段画小样与调试；登出 / 换世界清空 |
| `VaporPreviewMesh` | 小样网格：单层雾片 + 翼尖线 |
| `VaporDebugCommands` | `/radar_vapor debug on|off`、`/radar_vapor here`（把当前所乘船的判定数值和提取结果打到聊天栏与日志 `[VAPOR]`） |
| `VaporConfig` | `radaraddon-vapor-client.toml`：`enabled`（默认开）、`altitudeFade`（默认开）、`speedOn`、`maxAircraft`、`intensity` |

### 3.1 第一步：核对伪装方块形状（先做，结果写第 6 段）
在 TK-017 的真客户端里放 Copycats(+) 与 CopyFox（jar 向用户 / 整合会话要；拿不到就在第 6 段写“未核对”，继续做，不等）。各放薄板、斜面、楔形、半层、可变立方若干朝向到一条 VS 船上，打印客户端 `state.getShape(level, pos).toAabbs()`。
- 返回真实形状：按 §3.3 用。
- 某类返回整格或空：改试 `getCollisionShape`；仍不对则该类按整格实心处理，列在第 6 段。
- 不许为此 import 或反射这两个模组的类。

### 3.2 判定（`VaporCondition`，每条候选船每客户端 tick 一次）
输入用 tick 量。机体法向 `up` = 提取出的法向轴经船的 tick 姿态转到世界。
- 空速 `V = |v|`。
- 过载 `n = dot(cross(ω, v) + (0, g, 0), up) / g`。`g` 先核对 VS 的重力设置，核对不到用 10。不做位置差分。
- 不看天气、群系、湿度（用户拍板）。不写任何读群系 / 天气的代码。
- 在天上：`VaporAltitude` 每 10 tick 取一次飞机中心正下方的地表高度（已加载区块的高度图，含水面）；离地 < 6 格 → 强度目标为 0。正下方区块未加载 → 当作在天上。非主世界 → 0。
- 高度系数 `alt`：`altitudeFade` 开时，海平面以上 120→260 格从 1 线性降到 0；关时恒为 1。
- 速度门 `gate = smoothstep(speedOn, 1.3×speedOn, V)`，`speedOn` 默认 40（用户定）。
- 雾幕：门槛 `nSheet = 2.2`，原始强度 `smoothstep(nSheet, nSheet+2.5, n) × gate × alt`。
- 翼尖：门槛 `nTip = 1.6`，同式。
- 滞回：已出现时门槛乘 0.85。平滑：上升时间常数 0.15 s，下降 0.4 s。
- 候选船：`WingGeometry` 非空且 `V ≥ 0.5×speedOn`。离相机最近的 `maxAircraft`（默认 12）条参与，其余不算。

### 3.3 机翼提取（`WingScan` 填格 + `WingExtract` 计算）
1. 范围：`localBounds` 向外扩 1 格。任一边 > 96 格或体积 > 150 000 格 → 不是飞机，缓存“无翼”。
2. 填格：只读已加载区块；每格 `getShape(...).toAabbs()` 取占用区间；空形状 = 空气；抛异常 → `blocksMotion()` 整格。每 tick 最多 0.3 ms，跨 tick 续扫。
3. 外部空气：从扩出来的边界层 6 邻域灌入所有非实心格（半格以下占用的格算可通过）。
4. 对三个轴各做一遍：沿该轴的每根柱子找实心段；实心段厚度 ≤ 1.5 格、两端紧邻的格都是外部空气 → 该 (u,v) 是翼面格，记上表面高度。统计翼面格数，Y 轴乘 1.3，取最大者为法向轴。翼面格总数 < 12 → 无翼。
5. 弦向轴 = 整条船在另外两轴里包围盒更长的那条；展向轴 = 剩下那条。机头朝向不存，运行时取速度在弦向轴上的符号。
6. 翼面格做 8 邻域连通（相邻高度差 ≤ 1 格）；按展向中线（包围盒中点）切成左右；左右各取面积最大的块为主翼，面积 < 6 格的丢弃；只有一侧也接受（单侧出效果）。
7. 每个展向条带：弦向最大、最小的翼面格分别是两端（哪端是前缘由运行时机头符号定）；记两端坐标与上表面高度。最外侧条带的弦向中点偏后缘 1/4 处是翼尖点。
8. 缓存：键 = 船 id。包围盒变化立即重扫；候选船每 200 tick 复扫一次（比对格子哈希，没变就不重建）。船消失、登出、换世界清除。

### 3.4 小样与调试显示（`VaporClient` 在 `AFTER_PARTICLES`，自有缓冲）
- 位置一律“船坞坐标 → `pointToWorld(ship, p, true)`”，再减相机位置。阴影阶段（`ShaderPipelineCompat.shadowPass()`）不画。
- 雾片：主翼每个条带一个四边形，贴上表面上方 0.1 格，从前缘铺到后缘再向后延 `0.5×弦长×强度`；白色，透明度前缘 `0.55×强度`、尾端 0；普通半透明，不写深度，不剔面。光影开着时走 `WorldColorBuffer`，单顶点透明度低于 0.12 的直接不出这个四边形。亮度按飞机所在位置的环境光压暗。
- 翼尖线：每 tick 记翼尖世界点（tick 变换），每侧最多 48 点，存活 `lerp(0.6, 2.5, 强度)` 秒；头部点每帧用渲染变换重算；画成面向相机的细带，宽 0.12→0.5 格，透明度随龄期到 0。带子数学可以抄 `MissileTrailMesh` 的思路，但不调用、不修改它。
- 调试层（仅 `debug on`）：翼面格上表面描边、前缘线、翼尖十字、法向箭头；屏幕左上角一行 `V n 离地 雾幕 翼尖 翼面格数 扫描耗时`。
- 受 `VaporConfig.enabled` 和 `GpuProbe` 新对照位管（在现有 `AB_*` 后追加一位，先看该数组长度是否要同步改）。

### 3.5 存档 / 网络
无新包、无协议变化、无存档键。专用服不加载 `client.vapor` 任何类（注册走现有客户端入口的写法）。

### 3.6 明确不做
成品观感（分层、纹理流动、烟团、座舱视角、远近分级、多机顶点预算）；非轴向斜装机翼；平尾 / 鸭翼；负过载；激波锥；读被模仿材质；天气 / 群系 / 湿度；任何服务端代码。

## 4 验收（不许删改；要改先在卡上申请）
token 紧：自动化只做下面一个小测试文件，其余靠容器截图。
1. `tools/ai/test_vapor_extract.py`（编译真 `WingExtract`、`VaporCondition`，喂合成网格）：
   - 平直翼机（机身 3×3×20，翼厚 1、每侧展长 8、弦 4）→ 法向 = Y，左右各一块，条带数 = 8，翼尖点在最外条带。
   - 三角翼（弦长随展向递减）→ 每条带前缘位置单调后移。
   - 1/16 厚薄板翼（占用区间 0–0.0625）→ 仍识别，上表面高度 = 0.0625。
   - 空心机身顶盖（下方是封闭舱内空气）→ 不算翼面。
   - 实心方块船（40×10×12）→ 无翼。
   - 判定：V=60、离地 50 格、水平转弯使 n=4 → 雾幕强度 > 0.5；同条件 n=1 → 0；n=1.9 → 雾幕 0、翼尖 > 0；V=30 → 全 0；离地 3 格 → 全 0；海拔 +300 格且 `altitudeFade` 开 → 全 0、关 → 与低空相同；n 在门槛上下 5% 抖动时出现 / 消失不超过 1 次（滞回）。
   - 回归演示：把“两端都是外部空气”的条件去掉（变异），空心机身顶盖一例必须失败。
2. 容器真客户端（TK-017，自建一架方块飞机 + 若拿到 jar 再建一架伪装薄板 / 斜面翼的）截图各一张：`debug on` 静止时翼面描边与翼尖标记落在真机翼上；脚本给船速度与角速度使 n≈4 时雾片贴在上翼面、翼尖线从翼尖出发；n=1 时两者都没有。
3. 船以 5 格/tick 平移时，雾片与翼面无可见错位（连续两帧截图）。
4. 反例：一条 20×6×8 的方块船以同样速度转弯 → 无任何效果；`enabled=false` → 无任何效果、`[VAPOR]` 无扫描日志。
5. 扫描耗时：`/radar_vapor here` 打印一架约 2000 方块飞机的总扫描毫秒数与分了几个 tick；单 tick 不超过 0.3 ms 预算的 2 倍。
- 游戏内检查项（交整合卡）：实机真飞机（用户存档里的）翼面识别截图；BSL 开关各一张（BSL 是必保项）；贴海面与海拔 +300 格同一动作对比；多人里看别人的飞机；专用服启动无 `client.vapor` 类加载。

## 5 自检（交付前逐条勾）
- [ ] 已推送，提交号：
- [ ] 编译通过（容器无 `libs/` 时写明用的是单文件 / 测试模组编译）
- [ ] `test_vapor_extract.py` 通过数；变异失败输出已贴
- [ ] 无吞异常；静态缓存在登出 / 换世界清理
- [ ] 协议 / 存档键 / 注册 ID：未改
- [ ] 与整合线冲突文件（`git merge-tree --write-tree origin/integrate-20261014 HEAD`）
- [ ] 没有 import / 反射 Copycats、CopyFox 的类；没有按方块 ID 判机翼
- [ ] 所有新类型是顶层类；读世界前判 `isLiveMinecraftLevel` 与区块已加载

## 6 结果（执行者填）
§3.1 核对结果、截图迭代记录（每轮 1–3 处改动 + 前后图路径）、做了 / 没做、运行未验项。“编译通过”“测试通过”“容器已验”“实机待验”分开写。

## 7 风险与未知
- 伪装斜面的形状盒可能是阶梯近似：上表面高度取盒的最大值即可，雾片会略高于斜面，VAPOR-2 再细调。
- 客户端船的角速度若在某些情况下读到 0（VS 未同步）：`here` 命令会暴露；届时改用相邻两个 tick 姿态之差求角速度，写回本卡。
- 区块整段更新不经过单格改动钩子，所以本卡用定期复扫而不是事件；如果复扫开销在大机体上超预算，申请 VAPOR-3 里换钩子。
- 机身很短很宽的飞机（飞翼）弦向轴可能判反：运行时若速度在“弦向轴”上的分量长期小于在“展向轴”上的，交换两轴并重建条带。

## 8 审查结论
（Fable 只看两个纯算法类。）
