# SH-NAV 舰船自动寻路：海图、航线规划、跟线与避碰、编队过窄水道（纯规则）

> 给执行者：这张卡就是你的提示词。第 3 段的接口与边界已定，照着做；内部算法由你按第 3 段要求自行设计（这是本卡的难点，也是派给 A 档的原因）。第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：待执行
- 来源：用户 10-27 "关于船的ai 目前taov的船ai很愚蠢基本什么都不会 需要你来做新的ai船控制系统"；拍板："只做只接管战役里面的船 后续会给蓝图"、"全部虚空弹"、战术选"选目标+保持距离侧舷对敌 / 舰队编队 / 避陆地浅水+受损撤退"，并追加："还有自动寻路系统 从A点到B点 怎么规避地形规划航线 避免搁浅和撞船 而且还是要保持编队状态 所以比较难 你可以新开个高级点或者思考强度更高的agent去做"
- 执行：Claude Fable 5.1 / 最高（A 档：新系统架构、难题；用户点名"高级点、思考强度更高"）；允许替代：无
- 准入：能读本仓库与 `origin/research/taov-controlcraft-ai-20261025`（TAOV 0.7.21 反编译）；JDK 17、python3 可用
- 审查：Claude Opus 5.5 / 高（主会话，SH-1 执行者，负责把本卡接进游戏）；专责验收：无
- 基线：`feat/contest-front-v2`（含 `ai/ship/ShipHelmModel.java` 的提交）｜分支：你自己的 worktree 分支，交付后由主会话合并
- 部署：本卡不部署；不碰游戏侧接线
- 相关技术卡：已查技术卡索引无寻路同类；TAOV 舰船脑现状见研究分支 `docs/ai/reviews/taov-controlcraft-20261025/01b-taov-naval-decision.md`（局部 12 方位候选点、8 方向窄水检查、12 条前视射线，没有全局航线）
- 不许碰：`ai/ship/nav/` 与本卡、`tools/ai/test_ship_nav.py`、你新写的经验文件之外的任何文件（`ShipHelmModel.java` 只读；发现它有错写进第 7 段，不要改）

## 1 目标
战役里的 AI 舰船（先是 `default:xgetl`，以后用户给更多蓝图）要能：
1. 从 A 点开到 B 点：绕开陆地、岛屿、浅滩，不搁浅；在海图未知（未加载、无生成器数据）处保守；
2. 跟着航线开：转弯半径有限（舵效随航速），提前减速转弯；
3. 不撞船：与其它舰船（友舰、敌舰、玩家船，静止或移动）保持间距，对遇/交叉时有确定的让路规则；
4. 保持编队：一支舰队（1 艘旗舰 + 最多 5 艘随舰）一起走航线；开阔水域保持横队/楔形，进窄水道自动收成纵队（一路跟随），出来再展开；随舰不搁浅、不互撞；
5. 战术层（主会话 SH-1）在交战中直接给"想要的航向+航速"（比如侧舷对敌），需要你的安全过滤：前方会搁浅/会撞船时改出安全的航向航速。

## 2 已证事实（主会话核过）
- 舰船运动：TAOV `ai_helm` 只有两个输入 thrust（目标前进速度 m/s）与 pivot（目标偏航角速度 rad/s，随航速耦合）。纯模型已移植为 `src/main/java/com/yourname/radaraddon/ai/ship/ShipHelmModel.java`（逐式对照 `AIHelmForceInducer` / `HelmControlContext`），**你的所有闭环仿真都用它**。xgetl：`ShipHelmModel.xgetl()`；TAOV 存档值：巡航速度 10 m/s、pivot 上限 0.12（SH-1 会用到 0.3）；10 m/s、pivot 0.12 时偏航 0.048 rad/s（转弯半径约 210 m）；从静止到 10 m/s 约 25 s。航速越低舵效越差（< 20 m/s 时偏航按 v/20 缩小）。
- 地形：海平面 `seaLevel`（主世界 62/63）。游戏侧只能用已加载区块高度图（`Heightmap.OCEAN_FLOOR`），或对未加载区块用世界生成器探针（`CampaignTerrain.genHeight(l,x,z,OCEAN_FLOOR_WG)`，约等于自然地形，不含玩家建筑），两者都按次计成本。主会话会按第 3 段接口提供实现。舰船需要水深：`seaLevel - floorY >= draft`（xgetl 取 draft 8，`CampaignTerrain.SHIP_DEPTH` = 12 是出生点要求）。
- 战役舰船在玩家附近是真实 VS 船（`CampaignBodies`），远处是虚拟单位（`CampaignRuntime.move`，每 tick 走一步）；两种状态都要能用同一套航线（虚拟状态只用生成器探针）。
- 规模：一个据点通常 1–3 艘船、全服最多约十几艘；航线距离 200 m – 6 km。服务器 tick 20 Hz，预算要按 tick 分摊。
- 项目约束（AGENTS.md）：tick 路径上的数据类型用顶层类；不用 lambda / 匿名类 / 方法引用（tick 路径）；纯规则不引 Minecraft 类型；确定性（不用随机，或用固定种子）。

## 3 接口与要求（定死；内部算法你设计）
包 `com.yourname.radaraddon.ai.ship.nav`，全部顶层类，纯 Java 17（可用 `ai.tac.TacV`、`ai.ship.ShipHelmModel`），不引 Minecraft / Forge / VS。

1. **地形源**（主会话实现）：
   ```java
   public interface ShipDepthSource {
       /** World Y of the top solid block at block column (x, z): sea floor under water, the ground on land; NaN = unknown (not loaded, no probe). */
       double floorY(int x, int z);
   }
   ```
   你的代码只通过它取地形，并且要**自己限制调用次数**（见 5）。
2. **海图** `ShipNavMap`：按世界（维度）共享的粗网格缓存（格距你定，建议 8–16 m），记录每格可航性/水深/离岸距离（或等价信息），懒加载、按预算逐步填、可设过期重查（玩家会造建筑）；未知格的处理策略你定，但必须保守（不能把未知当深水开过去）。
3. **航线** `ShipNavPlanner`：异步/分步规划（`ShipNavSearch` 之类的对象，每 tick `step(budget)`），输入：起点、终点、`seaLevel`、`draft`、`clearance`（单船半宽 + 余量；编队传编队半宽或由你决定按纵队宽度规划）；输出 `ShipRoute`：航点序列（已平滑、考虑转弯半径）、每段可用通道半宽、状态（SEARCHING / FOUND / PARTIAL（目标不可达时到最近可达点）/ NO_PATH）。终点在陆上/浅水时自动找最近的可达水域点。
4. **跟线** `ShipNavFollower`：输入本船状态（位置、航向、航速、`ShipHelmModel` 参数或等价的转向能力）、航线、他船列表（位置、速度、半径、是否友舰/编队成员）、地形源/海图；输出 `ShipNavCommand { double thrust; double pivot; String why; boolean replan; }`（直接是 helm 的两个输入）。要求：提前减速转弯；前视地形（按当前速度与转弯半径）防搁浅；与他船避碰（规则确定，避免两船互相让路僵住或对冲）；航线被挡（新障碍、长时间无进展）时 `replan=true`。
5. **安全过滤** `ShipNavGuard`：输入战术层想要的航向（rad，`atan2(x,z)` 约定）与航速 + 本船状态 + 他船 + 地形；输出安全的 `ShipNavCommand`（能照办就照办，否则偏到最近的安全航向/减速，必要时倒车或停）。战术层在交战时每 tick 调它。
6. **编队** `ShipNavFormation`：输入旗舰的航线与沿线进度、随舰数（≤5）、每艘半径、期望间距；每 tick 给每艘随舰一个目标点（以及可选目标航向/航速），按前方通道宽度在横队/楔形 ↔ 纵队之间平滑切换，切换中不交叉不互撞；随舰用 `ShipNavFollower`/`Guard` 去跟目标点。旗舰需要时可降速等随舰（给出建议旗舰航速）。
7. **预算**：对外给一个可调的每 tick 上限（地形查询次数、A* 扩展数等），全服所有船共用；超预算就分到下一 tick，不能卡服。在 4 艘船同时规划 6 km 航线时，每 tick 地形查询 ≤ 512、搜索扩展 ≤ 4000（数值可在 7 段说明后调整），给出实测的平均/最大每 tick 用量。
8. 文档：每个类开头用英文 Javadoc 写清职责、算法与关键常量的来源/理由；本卡第 5、6、7 段用中文填。

## 4 验收（不许删改）
1. `python tools/ai/test_ship_nav.py` 全过（javac 编译 `ai/ship/nav/**` + `ShipHelmModel` + `TacV`，用合成地形跑闭环，船用 `ShipHelmModel.xgetl()` 运动，20 Hz、每 tick 3 个物理步）：
   - a 群岛：A→B 绕岛，全程每一刻船体半径内水深 ≥ draft（不搁浅），航程 ≤ 最短可航路线 × 1.3；
   - b 窄水道（宽 120 m、长 800 m 的海峡，两侧陆地）：单船通过不擦岸；
   - c 死胡同海湾（U 形湾，直线朝向目标会进湾）：规划绕出，不进湾卡死；
   - d 暗礁（海面看不出、水深 < draft 的浅滩斑块）：绕开；
   - e 未知区（一块 NaN）：不穿越未知区，或按你定的保守策略处理且不搁浅；
   - f 两船对遇（相向同一航线）与交叉相遇：都不相撞（中心距 ≥ 两半径和 + 20 m），都到达终点，无僵持（各自 300 s 内到达）；
   - g 编队 4 艘（旗舰 + 3）开阔水域 3 km：保持队形（随舰到目标点误差中位数 ≤ 60 m），然后穿 b 的海峡：自动收成纵队通过，出峡后 120 s 内恢复横队/楔形；全程无搁浅无互撞；
   - h 安全过滤：战术层给一个直冲岸边/直冲他船的航向，过滤后不搁浅不相撞；给安全航向时与原指令偏差 ≤ 5°；
   - i 预算：多船同时规划时每 tick 地形查询与扩展不超过第 3 段第 7 条上限，并输出实测平均/最大；
   - j 确定性：同输入两次运行结果完全相同。
2. 变异：把任一安全余量改为 0（如清空余量/前视距离），对应场景 FAIL（测试里写出变异演示的开关或在第 5 段记录手动变异结果）。
3. 源码约束检查：`ai/ship/nav/` 无 Minecraft/Forge/VS import、无 lambda/匿名类/方法引用、全部顶层类。
4. 交付物：本卡第 5、6、7 段已填；一张 PNG（存到 `docs/ai/assets/ship_nav/`）画出 a、c、g 的地形、航线与船迹。

## 5 自检（执行者填）

## 6 结果（执行者填）

## 7 风险与未知（执行者填）

## 8 审查结论（主会话填）
