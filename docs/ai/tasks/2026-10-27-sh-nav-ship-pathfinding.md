# SH-NAV 舰船自动寻路：海图、航线规划、跟线与避碰、编队过窄水道（纯规则）

> 给执行者：这张卡就是你的提示词。第 3 段的接口与边界已定，照着做；内部算法由你按第 3 段要求自行设计（这是本卡的难点，也是派给 A 档的原因）。第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：审查通过，已合入 `feat/contest-front-v2` 并接入 SH-1（游戏内运行待验）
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
- [ ] 已推送：**未推送**（按指令不推、不开 PR；主会话从 worktree 分支合并）。分支 `worktree-agent-aa7e90390bc7c4885`，基线 `feat/contest-front-v2@97bc99c9`，本卡随代码同一提交。
- [x] 编译通过：`javac --release 17 -encoding UTF-8 -proc:none ai/ship/nav/*.java ShipHelmModel.java TacV.java`（测试内执行）→ 无 error/warning；JDK 21 本机，目标 17。
- [x] 相关测试全跑：`python tools/ai/test_ship_nav.py` → `test_ship_nav: pass=28 fail=0`（a–j 每项各 1–4 条断言、变异 2 条、源码约束 5 条、PNG 1 条）。
- [x] 回归在旧代码上失败：基线无 `ai/ship/nav/`，测试第 2 步编译即 FAIL；敏感性靠 4.2 变异证明（见第 6 段）。
- [x] 无吞异常（无 try/catch）；无静态状态（全部实例：预算 1/服、海图 1/世界、跟线器 1/船；`ShipNavMap.clear()` 供卸载世界调用）。
- [x] 协议 / 存档键 / 注册 ID：未改。
- [x] 与整合线冲突：`git merge-tree --write-tree origin/integrate-20261014 HEAD` 无冲突（只新增文件）。
- [x] 技术卡不变量：索引无寻路同类；未碰 TK-006 飞控相关文件。
- 手动变异（测试内自动跑，开关 `--mutate=terrain` / `--mutate=ship`）：地形五项余量（规划余量、守卫地形余量、前视 60 m、海图点余量、吃水余量）清零 → d 暗礁场景船体压进浅水 1.3 m，FAIL；接触前视时间与舰船余量清零 → f 对遇中心距比半径和少 36.7 m，FAIL。

## 6 结果（执行者填）
做了：`src/main/java/com/yourname/radaraddon/ai/ship/nav/` 23 个顶层类（纯 Java 17，无 MC/Forge/VS import，无 lambda/匿名类/方法引用，无随机）；`tools/ai/test_ship_nav.py`（内嵌 Java 闭环台架 + 合成地形 + 独立 4 m 网格 Dijkstra 参考路线）；`docs/ai/assets/ship_nav/ship_nav_scenarios.png`（a、c、g 的地形/航线/船迹）；经验 `工作经验/lessons/ship-nav.md`（索引未登记，属共享文件，请主会话加一行）。
- 海图 `ShipNavMap`：8 m 格、16×16 块（256 次查询=半 tick 预算），每格 1 个采样，按吃水分层 `ShipNavLayer`；精确欧氏距离变换（5×5 块光环，上限 256 m）得每格"到最近不可航采样的距离"；未知/未采 = 障碍；点查询再减 10 m（格中心偏差 + 岸线落在采样之间）；5 min 重查、含 NaN 的块 10 s 重查，重查期间旧数据照用。
- 规划 `ShipNavPlanner`/`ShipNavSearch`：分步 A*（八连通、octile 启发 ×1.1、贴边 3 格内加价 ≤25%、250k 扩展与 0.75·距离+2 km 圆盒上限），周围未采样时让出本 tick；起点在余量带内→24 格内最近可航格，终点陆上/浅水→48 格内最近可航格（FOUND），不可达→离目标最近的已扩展格（PARTIAL），起点附近无水→NO_PATH。`ShipNavSmoother`：拉直 + 按 `hull.turnRadius()`（巡航速度下 25/pivot）圆角，圆角切进余量带时沿角平分线向外推角（≤12 格），实在不行再收紧；每段走廊半宽 = 段上最小点净距。
- 跟线 `ShipNavFollower`：纯追踪（前视 max(20 m, 2.5 s·v)，弧上内切约 1 m，实测横向误差 ≤ 5.7 m）；速度规划 = min(巡航, 上限, 前方曲率限速经 0.45 m/s² 刹车曲线, 终点 0 m/s)；replan 触发：航线前方 300 m 内失去净距 / 偏离走廊 80 m / 45 s 无进展。
- 守卫 `ShipNavGuard`：对候选（航向偏置或平行偏移 × 速度系数 × 停船）用 `ShipNavTrack` 按 helm 推力平滑 + 稳态偏航率预测 0.5 s 步，地形查"停船距离+60 m"，他船按匀速外推 40 s（让路）/20 s（直航船）/25 s（编队）；规则：对遇各向对方相反侧让（正前方取右），交叉右侧让路船向右从船尾过，追越/静止船向远离侧；候选阶梯 15…120°（战术）或 20…130 m（跟线）；滞回 3 s 保持 + 安全 2 s 才解除；全不安全取"最远才违规"候选；海图未采样只减速不转向。
- 编队 `ShipNavFormation`：序号定侧（奇右偶左）、定级；λ∈[0,1] 混合楔形（横 60 m·级，后 40 m·级）与纵队（后 90 m·序号），同一 λ 下各舰在各自车道单调移动，不交叉；λ 由海图现探的窗口（纵队尾 … 前方 600 m）宽度决定，速率 1/30 s；旗舰建议速 0.85 巡航，展开中 0.7，随舰落后 >150/350 m 时 0.6/0.35。
- 预算 `ShipNavBudget`：1/服，`beginTick()` 每 tick 首先调用；所有采样只在 `map.service(budget)` 内发生，按调用顺序先到先得；统计平均/最大。
- 测试通过（合成地形，xgetl 半径 20 m/吃水 8/巡航 10/pivot 0.3）：a 3959 m = 1.010×参考 3918 m，船体外最小净距 19.6 m，434 s 到达，规划 91 tick（4.6 s）；b 净距 16.9 m，240 s；c 0 个采样进湾，276 s；d 净距 16.0 m；e 未碰未知区，263 s；f 对遇最小间隙 65.5 m、203/214 s 到达，交叉 53.4 m、212/214 s；g 开阔水域随舰到站误差中位数 0.0 m，入峡前 57 s 已成纵队、峡内横向 ≤3.3 m，出峡后 87 s 恢复楔形，最小船距 21.7 m，无搁浅；h 冲岸停在浅水前 32 m，冲静止船留 38 m，安全航向偏差 0.0°；j 两次运行 591991 字节逐字节相同。
- 实测预算（i：4 船同时规划 7.8–8.0 km，群岛 7×5 km）：地形查询平均 508 / 最大 512 每 tick（卡上限 512，采样是瓶颈），扩展平均 23 / 最大 682（上限 4000），4 条全部 FOUND 用 311 tick（15.6 s），共 158k 查询、617 块、1105 次距离变换；单船 4 km 群岛航线规划 91 tick；航行中地形查询平均 0.4–2.4/tick（重查与船周围补采）。
- 游戏接法（SH-1）：`ShipNavBudget budget = new ShipNavBudget(512, 4000)`（每 tick 先 `beginTick()`）；每世界 `new ShipNavMap(depthSource, seaLevel)`，卸载时 `clear()`；每蓝图 `ShipNavHull.xgetl(radius)` 调 draft/cruise/pivotMax/reverse/margin；`ShipNavSearch s = ShipNavPlanner.plan(map, hull, sx, sz, gx, gz)`，每 tick `s.step(budget)` 到 `s.done()`，`s.route()`；每船 `new ShipNavFollower(hull)`，`setRoute(route)`，每 tick `follow(state, contacts, map, budget, speedCap)` → `thrust/pivot` 直接给 helm，`replan` 则重规划，`arrived()` 到站；随舰 `new ShipNavFormation(route, n, escortRadius, cruise)`，每 tick `update(flag.progress(), flagSpeed, escX, escZ, 0.05, map, budget)` 后随舰 `seek(state, form.slot(i), …)`，旗舰 speedCap 用 `form.suggestedSpeed`；交战 `follower.guard.filter(state, wantHeading, wantSpeed, contacts, map, budget, cmd)`；contacts 为 800 m 内其它船的 `ShipNavContact`（id 稳定唯一）。
- 没做：游戏侧接线（本卡范围外）；运行待验：真实 VS 船体与 `ShipHelmModel` 的差异（舵效符号、侧滑、与岸碰撞）、`floorY` 在已加载/生成器探针两种实现下的单次成本。

## 7 风险与未知（执行者填）
- `ShipHelmModel` 本身未见错误；但它给出的事实决定了设计：20 m/s 以下转弯半径 = 25/pivot 与航速无关（减速不缩半径），全倒车停船约 34 m。真船若有更大滞后/侧滑，跟线横向误差会超过 5.7 m，`hull.margin`（10 m）与守卫地形余量（3 m）要按实测加大；SH-1 若仍用 pivot 0.12，半径 208 m，群岛航线圆角会频繁"收紧"（第 6 段 Smoother 的兜底），建议 0.3。
- 规划延迟由地形采样决定：512 次/tick 时单船 4 km 群岛约 4.6 s，4 船 8 km 约 16 s；战役里若 `floorY` 对已加载区块很便宜，可把上限调到 2048 以上（预算字段可改），生成器探针则不宜。规划期间跟线器给 `thrust 0`（"no route"），船原地等。
- 窄水道两船对遇（宽 120 m 不够两船各带 35 m 余量并行）未测：两船会减速→停→按"不比现在更近"规则互相挪开，可能很慢；建议战役别把敌对航线塞进同一水道，或后续加"水道优先权"规则。
- 他船按匀速外推 40 s：玩家船突然转向撞来无法保证；`trapped` 兜底只是"最晚违规"候选。编队成员间余量 20 m，实测最小间隙 21.7 m，贴着限值；更大蓝图要同步加大 `spacing`/`columnSpacing`。
- 未知区策略：NaN 一律当障碍并每 10 s 重查；远处虚拟单位只靠生成器探针时若探针也 NaN，航线会绕开或 PARTIAL，游戏侧应在区块加载后重规划（`replan` 不会因此自动触发）。
- 海图内存约 3 KB/块 + 1 KB/吃水层，6×6 km 约 7 MB/世界；只在 `clear()` 时释放。多个不同吃水的蓝图会各自算一层距离变换（CPU 而非查询）。
- 5 艘随舰的全楔需要 215 m 半宽，群岛里多数时间是半展开（λ<1）或纵队；纵队长 450 m，出峡后展开要先等队尾，`形成/恢复` 用时随艘数线性增加。
- 守卫的战术模式按直线预测：战术层在贴岸处下"保持航向"会被反复改出小角度，属设计内，但贴岸作战会显得犹豫。

## 8 审查结论（主会话填）
- 10-27 Claude Opus 5.5（主会话）：**通过，可合**。
  - 逐条核第 4 段：`python tools/ai/test_ship_nav.py` 在主会话重跑 28 过 0 败（a 1.01× 最短、b 窄峡、c 死胡同、d 暗礁、e 未知区、f 对遇/交叉 65.5/53.4 m、g 楔形→纵队→楔形、h 过滤 0.0°、i 预算 avg 508 / max 512 查询、≤682 扩展、j 字节一致）；变异两项按预期 FAIL；源码约束（无 MC 导入、无 lambda/匿名/嵌套类）过；PNG 已看，a/c/g 航迹与卡文一致。
  - 读码：跟线（纯追踪 + 制动曲线 + 三种重规划）、守卫（固定顺序候选梯、避让规则、3 s/2 s 滞回）、海图（未知即阻塞、距离变换按块缓存、FIFO 预算）、编队（λ 单调混合，不交叉）与卡文描述一致；无随机、无全局可变静态。
  - 执行者把 worktree 从 `main` 重置到卡基线 `97bc99c9` 后再做，合理。经验索引行由主会话补（共享文件）。
  - 接入（主会话做）：`ai/ship/ShipNavDrive`（纯：路线模式→规划+跟线，保持模式→守卫，FORM→`seek`；旗舰带 `ShipNavFormation`，换航线时保留 λ）、`ShipNav`（全服预算每 tick 开头 `beginTick`，每世界一张海图，每 tick 一份船只快照作为 contacts，同舰队为 member）、`ShipDepthChart`（`ShipDepth.floorY-1`，未加载区块走生成器，每 tick ≤24 次）。删除占位 `ShipShoal`/`ShipSteer`/`ShipHelmControl`。`ShipLoadout.maxPivot` 0.35→0.3（与规划转弯半径一致），加 `draft`。
  - 后续注意：远处未加载区域只靠生成器探针（每 tick 24 次）填图，长航线首次规划会慢，期间按"直航+守卫"低速前进；贴岸作战犹豫属已知（第 7 段）。

