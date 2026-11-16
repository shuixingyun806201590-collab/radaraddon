# CVBG-RAIL-2 斜面滑轨：台阶上铺的滑轨自动连成斜坡（1:1 到 1:8），结构沿坡面走

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：编码完成、三轮审代码通过（§8.3–8.4），待整合；游戏内验收 11–15 运行待验
- 来源：用户 11-15 看 RAIL-1 3D 演示后原话："不太行 如果这个滑轨不支持斜面的话就很生硬"。裁定（AskUserQuestion）：**铺法 = 自动成形**（地面垒成台阶、沿着铺普通滑轨，滑轨自己连成斜坡，不加新方块/物品）；**坡度 = 1:1（45°）到 1:8 都要**。策划卡 [PL-017](../plans/PL-017-cvbg-transition-carrier-group-20261112.md) P1 的延续。
- 执行：Claude Opus 5.5 / 高（CVBG 会话 session_01AcTM7N5CF8tNpLYrLo5bzp）；允许替代：无
- 准入：能推送 GitHub；能跑 javac 离线测试；能用 mapped Forge/Create/VS jar 类型检查（`scratchpad/mcenv/check.sh`）
- 审查：审卡 + 审代码均为 Claude Fable 5.2 / 最高（独立子会话）；专责验收：无
- 构建负责人：Grok 4.6（`reobfJar --offline` + sealCores，整合后）；本会话不构建、不部署
- 基线：与 `origin/integrate-20261014` 的 merge-base `7fcb9349`（含 RAIL-1 `c9114d89`；分支另并入 RAIL-1 演示提交 `0a42d9dc`）｜分支名：`feat/cvbg-p1-rail2`
- 部署：本卡不部署；合并整合线后由 Grok 4.6 部署
- 相关技术卡：[TK-016](../../../工作经验/tech/TK-016-vs-contraption-transition.md)（全部不变量适用；写回顺序、onPlace 两条见不变量 6 与无效试法）
- 不许碰：RAIL-1 的事务与写入器（`TransitionSteps`、`*PortImpl`、`ShipyardBlockWriter`、`LedgerReader`）——**唯一例外**：`ReleasePortImpl.velocity` 里的 `path.slope(st.u)`（`ReleasePortImpl.java:77`）换成结构的支撑俯仰（§3.2），只改这一个表达式；钉哈希 5 类；已有 Registry ID / NBT 键；`crane/rig/*`（只读复用）

## 1 目标与玩家可见结果
- 地面按台阶垒（每 N 格升一格，N = 1…8），沿着铺 `slide_rail` / `slide_rail_drive`，滑轨**自动**变成连续斜坡：每格是一块楔形滑轨，轨面一条直线，不再是一级一级的台阶。拆/补任意一格，附近滑轨跟着重新成形。
- 结构在坡上沿轨面走、俯仰跟坡度；坡度 1:N 即 atan(1/N)：1:1 = 45°，1:2 ≈ 26.6°，1:4 ≈ 14°，1:8 ≈ 7.1°。长结构在坡脚、坡顶按整条船身支撑，船头不扎进坡面。
- 3D 演示已按本方案更新（`docs/ai/assets/cvbg_rail1_demo.html`，滑块切换 1:1–1:8）。

## 2 已证事实（文件:行号）
- 物理已经是斜线：`RailPath` 的轨面线穿过每段（同高连续节）中点，`runU = a0 + (start+i)/2`、`runH = y+1`（`rail/RailPath.java:94-95`），`top/rawSlope/slope`（`:154/:172/:186`）在中点间线性插值、±0.5 混合俯仰。问题：①方块是整格台阶，看上去"生硬"，与物理线不符（台阶处轨面线比上层轨块顶低至多 0.5 格，闸门 1 M3 靠 `isRailBlock` 豁免本路径轨块）；②长平段也被算成半段斜坡（线穿中点：坡顶平台的前半段是斜的），视觉是平的、物理是斜的。
- 位姿只由锚点一点决定：`RailPose.onRail(k, axis, path.slope(u))` + `entityOnRail(path.point(u), q)`。调用点：`CarriageMotion.world`（`rail/CarriageMotion.java:203-206`）、`tick` 的动力学坡度与扫掠位姿（`:257`、`:265-277`）、`RailCarriageEntity` 摆位（`rail/RailCarriageEntity.java:391-392`）、安装落点（`ShipToCarriage.java:181-182`）、变回船的速度方向（`ReleasePortImpl.java:77`）。RAIL-1 的中点线自带一段平滑，长结构过坡脚不扎地；改成逐格线后若仍单点定位，长结构船头会插进坡面（审卡 B1 原型实测）。
- 速度：`CarriageDynamics.step` 返回 `s + nv·DT`（`rail/CarriageDynamics.java:65`），`CarriageMotion.tick` 直接把它当新的 `u`（水平坐标），而 `v` 是沿坡速度——坡上水平推进偏快 1/cosθ（1:1 为 1.41 倍）。`CarriageDynamics` 本身的离线断言（`test_cvbg_rail1.py` 2b/2d/2e）直接调 `step`，不经过 `CarriageMotion`。
- 方块：`SlideRailBlock` 只有 `AXIS`、`END_STOP` 两个属性，形状固定 12 px 底座 + 4 px 轨（`rail/SlideRailBlock.java:55-56,71-76`）；`rotate` 只换 `AXIS`（`:87-90`）；扳手切换 `END_STOP`（`:117-129`，同方块同轴）；模型沿用 `crane_rail`（JSON）。
- 船坞写入：`ShipyardBlockWriter` 用 `LevelChunk.setBlockState(pos, state, true)`（`transition/ShipyardBlockWriter.java:42/133/158`）；mapped forge 47.2.0 字节码确认 `LevelChunk.setBlockState` 把第 3 参数 `isMoving` 原样传给旧状态 `onRemove` 和新状态 `onPlace`，不看 flags。船坞坐标判定已有 `VsPhysics.isShipyardBlock(level, pos)`（`vs2/VsPhysics.java:211`），`RailPathScan.scan` 已用它（`rail/RailPathScan.java:27`）。
- 原版 JSON 方块模型的元素旋转只允许 ±22.5° / ±45°（单轴），任意坡度（如 1:4 = 14°）画不出来；Forge 47.2.0 自带 OBJ 加载器 `net.minecraftforge.client.model.obj.ObjLoader`（mapped forge jar 中已确认存在）。仓库已有 47 个 `"loader": "forge:obj"` 方块模型（炸弹挂架，y 旋转、脚本生成），直接照做。
- RAIL-1 离线测试中依赖"中点连线"的断言只有 3 条（审卡 M6：把原型换进 `test_cvbg_rail1.py` 实跑，只有这 3 条变）：`tools/ai/test_cvbg_rail1.py:332-333`（"1. 1:4 staircase: middle slope 0.25"）、`:334`（"1. staircase top through run midpoints"）、`:336`（"1. pitch blends linearly within 0.5 of a slope change"）。`:458-468`、`:122-130` 原样通过，不动。
- TK-016 不变量 4（只读已加载）、6（写回顺序、onPlace）适用；本卡不改事务。

## 3 设计（定死）
### 3.1 成形规则（纯类 `transition.rail.RampShape`）
输入：沿 +u 的节高度 `int[] heights`（相邻差 ≤1，`RailPath.validPrefix` 已保证）。**先在单格峰处把线切成若干节段**（`breaks`/`span`，见下），**每个节段单独成形**（审卡第 2 轮 1：物理侧切段后成形与方块侧必须一致）；节段两端外视为无邻段（同线端）。节段内按"段"（同高连续节）计算，每节输出 `flat` 或 `wedge(w, j, dir)`：
- 楔在段 R 自己的格里，轨面从格底 `y` 升到格顶 `y+1`；从低侧数第 j 块（0…w−1）轨面从 `y + j/w` 到 `y + (j+1)/w`。`dir = +1` 表示沿 +u 上升，镜像为 −1。
- **每侧需求** `d`：R 的某侧邻段比它低 1 时，这一侧要的楔数 `d = min(R.len, 该低侧邻段是内段 ? 该邻段.len : 1)`；否则 `d = 0`。
  - **内段**：一侧邻段低 1、另一侧邻段高 1、且 `R.len ≤ 8` → 整段都是楔，`w = R.len`，从低侧起。
  - **落脚段**（只有一侧低 1，另一侧不更高，或 `R.len > 8`）：低侧放 `w = d` 块楔，其余格平。即台阶每 N 格升一格时，坡顶平台的前 N 格接着上坡；孤立一级台阶 = 一格 45° 楔。
- **峰**（两侧邻段都低 1），左需求 `dl`、右需求 `dr`，**对称分配**（审卡 M5）：
  1. `dl + dr ≤ len` → 各取所需。
  2. 否则先减较大一侧：`big = max(min(dl,dr), max(dl,dr) − (dl + dr − len))`；若此时 `big + min(dl,dr) ≤ len` → 定。
  3. 否则（两侧相等仍放不下）→ 两侧各 `floor(len/2)`，奇数长时中间一格平。
  - 例：要 (3,1)、长 3 → (2,1)；要 (2,2)、长 3 → (1,1) 中间平；镜像序列结果逐格镜像。
  - `len = 1` 的峰无法成形 → 该段平，两侧交界处轨面**不连续**（见 3.2）。
- **谷**（两侧都高）：平；两侧高段各自从谷这侧起楔，连续。
- 每节轨面两端高度 `edge[i] = {left, right}`：平 = `{y+1, y+1}`；楔按上式。除 `len=1` 峰外，相邻节交界处轨面高度相等（**连续**；审卡穷举长度 2–15 全部序列已核）。
- `breaks(heights)`（纯）：返回所有不连续交界（`len=1` 峰的两侧，按整线高度判）。`span(heights, i)`（纯）：含节 i、不跨任何不连续交界的最大区间 `[lo, hi]`。整线形状 = 各 `span` 节段单独成形的拼接，故任一节段单独成形 = 整线形状在该段上的结果。
- 依赖距离：一格的形状最远取决于 23 格外（15 长的峰夹在两个 8 长内段之间；非峰为 16 格）。常量 `RampShape.REACH = 23`。
- 方块侧与物理侧用**同一个** `RampShape`，结果只由高度序列决定（不存新状态进存档）。
- 裁定之外的两种形状（写进物品说明，见 §3.6）：段长 ≥ 9 的台阶每级只成一格 45° 楔加平段；总高 1 格的缓坡做不出来（孤立一级只能 45°）。

### 3.2 物理：逐格轨面线 + 按船身支撑的位姿
- **轨面线**：`RailPath` 构造时调 `RampShape` 得 `edge[]`；`top(u)` = 所在格两端线性插值（两端外按端点平延）；`rawSlope(u)` = 所在格 `right − left`；`slope(u)` 在相邻格坡度不同的格边界 ±0.5 内线性混合（同 `BLEND`），其余为本格坡度。删除 `runU/runH` 中点线。编码（`encode/decode`）不变（形状由高度推出）。
- **支撑位姿**（审卡 B1，纯方法 `RailPath.support(u, a, b)` → `{p, h}`）：
  - `a`、`b` = 结构沿轨的前后端（`CarriageMotion.extents(cells, k, axis)` 的 `[0]`、`[1]`，已含 ±0.5；`Leads` 按 k 缓存）。结构无格（客户端尚未收到方块表）时用 `a = −0.5, b = 0.5`。
  - 俯仰 `p = (top(u+b) − top(u+a)) / (b − a)`。
  - 锚点轨面高 `h = max{ top(s) − p·(s − u) }`，s 取 `u+a`、`u+b` 与其间所有格边界 `a0 + i`（`top` 分段线性，最大值必在这些点上）——即过锚点、斜率 p 的直线在 `[u+a, u+b]` 上处处不低于轨面的最低位置。
  - 位姿：`q = RailPose.onRail(k, axis, p)`，`E = RailPose.entityOnRail(锚点 (u, h), q)`。新增 `CarriageMotion.pose(path, k, u, a, b)` 返回 `{E, q}`，**所有**位姿调用点改用它：`CarriageMotion.world`、`tick` 扫掠位姿、`RailCarriageEntity` 摆位（服务端与客户端同一函数、同一 cells）、`ShipToCarriage` 安装落点（用待装结构的 cells 和选定的 k）。`RailPose` 不改。
  - 动力学坡度也用 p：`CarriageDynamics.sinCos(p)`。`ReleasePortImpl.velocity` 的方向用同一个 p（卡头唯一例外）。
  - 单格结构（`b − a = 1`）时 p 就是现在的 ±0.5 混合；h 不低于该处轨面，最多高出 0.25（坡度变化处）。长结构在坡脚整条船身架起，锚点离轨面可达数格（审卡实测 17 格长 1:1 坡脚 4.25、8 格长 2），属正常。
  - 实体加公开方法 `RailCarriageEntity.railPitch()`（内部取 `extents()` 与 `RailPath.support`），供 `ReleasePortImpl:77` 用。
  - p、h 对 u 连续（`top` 连续，max 连续），位姿无跳变。
- **水平推进**（审卡 M4）：`CarriageMotion.tick` 中 `u1 = u + (s1 − u)·cosθ`，`s1` 为 `CarriageDynamics.step` 的返回，`θ = atan(p)`，即 `du = v·cosθ·DT`。`CarriageDynamics` 不改；`v` 仍是沿坡速度（驱动目标、下滑加速度、变回继承速度都按沿坡算，RAIL-1 验收 12a 不变）。
- **不连续（单格峰）**（审卡 M3）：
  - `RailPathScan.scan` 收集高度后调 `RampShape.span(heights, 起点)` 截到不跨断点的一段；被断点截的端记 `truncated`（STOP，不算未加载，不影响起步），结构停在端头、船头碰到峰格轨块按 HIT。
  - 读档/同步：`RailCarriageState.decode` 拿到路径后调纯方法 `RailPath.cutAt(u)`：路径内有断点则切成锚点所在段（`a0`、节下标随之平移，切端记 `truncated`），没有断点原样返回。服务端与客户端同一函数，结果一致；之后的重扫照常。
  - RAIL-1 里单格凸起（`0,1,0`）能通过，本卡变成车挡（§7）。
- `isRailBlock` 保留（支撑线不低于轨面，楔格前沿面点不会再插进上层轨块，但保留豁免无害）。
- 坡度上限 1:1（45°）：`CarriageDynamics`、`RailPose` 不改；单驱动座在 45° 上可刹住的质量 = 2.0e5 /(9.81·(sin45° − 0.012·cos45°)) ≈ 29.18 t，物品说明写"29 t"，§7 写明。安装的倾角限制（船 ≤30°）是对船的，不限制轨坡。

### 3.3 方块状态与自动成形
- `SlideRailBlock`（`SlideRailDriveBlock` 继承）新增 `IntegerProperty SLOPE`（0 = 平；1…72 = 36 种 (w, j) × 2 个方向，编码函数放 `RampShape.stateIndex(w, j, dir)` / 反解，纯类）。每块状态数 2×2×73 = 292。旧档里没有该属性的方块读作 0（平）。`rotate` / `mirror` 时 `SLOPE` 清 0（等下一次触发重新成形）。
- **窗口纯类** `rail.RampWindow`（审卡 H1）：输入窗口高度序列、触发点下标、两端各自是否"截断端"（被窗口上限或未加载截断；走到线的真实尽头——无滑轨、高差 >1、轴不同、船坞——**不算**截断端）。输出要写的格及其 `SLOPE`：离触发点 ≤ `REACH`（23）格、且离任一截断端 ≥ `REACH` 格的格，取整窗口 `RampShape` 的结果。窗口上限 ±46（= 2·REACH）格，保证离触发点 ≤23 的格在限截端那侧仍有 ≥23 格。
- **成形器** `rail.RampShaper.reshapeAround(ServerLevel, BlockPos)`（服务端）：从该格沿轴两向读 ±46 格同轴滑轨（`LoadedBlocks`，未加载即停并记截断端；走线规则同 `RailPathScan.walk`），调 `RampWindow`，把状态不同者 `setBlock(..., UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE)`（不发邻格更新，避免连锁）。离截断端的距离按"最后一个读到的格"算（该格距离 0），≥ 23 才写。
- **触发点**：滑轨 `onPlace`（本格）、`onRemove`（对沿轴两侧邻格各调一次）。`neighborChanged` 不触发（地面变化不影响形状）。客户端不算。
- **三条防护**（审卡 H2，入口按此顺序，任何一条不过就不成形）：
  1. `level` 是 `ServerLevel` 且 `VS2ReflectionHelper.isLiveMinecraftLevel(level)`（FakeLevel 先判）。
  2. `isMoving == false` 且 `!VsPhysics.isShipyardBlock(level, pos)`：船坞写入器（`setBlockState(.., true)` 传 `isMoving = true`）、Create 装配/拆解、变回船与回滚都不触发；船坞里的滑轨从不成形。
  3. `onPlace` 的旧状态 / `onRemove` 的新状态与本格**同方块且同轴** → 不触发（成形器自己改 `SLOPE`、扳手切 `END_STOP` 都不会再进成形器）。
- **旧档何时成形**（审卡 M2）：在同一条线上该格 ±23 格内放或拆一格滑轨时成形（触发点规则本身）；不读档扫描、不在区块加载时写世界。
- 驱动座在楔格里同样取楔形（共用属性与模型骨架，底座换安山机壳纹理）；读轴面不变。
- `END_STOP` 与楔共存（车挡模型按楔的高端定位，叠在楔顶）。

### 3.4 模型与碰撞
- 生成脚本 `tools/ai/gen_slide_rail_slopes.py`：为每个 (w, j) 生成 OBJ 楔模型（底座楔体 + 斜轨头，UV 用现有 `crane_rail_*` 纹理）与 `.mtl`，方块状态 JSON 用 multipart：`SLOPE=0` 走原平模型；楔按 `AXIS`/方向用 `y` 旋转（0/90/180/270）。滑轨、驱动座各一套。顶点用 0–1 方块单位；楔低端的轨头裁在本格内；脚本自检四个朝向（X±、Z±）的高端位置与轨面线一致。生成物入库，脚本可重跑、结果确定。
- 碰撞/选取形状：楔格用 4 个阶梯盒逼近轨面（每盒高度取该四分之一段轨面的最高点，盒顶不低于轨面、最多高出 1/4 格），按 SLOPE 预算缓存。最陡 1:1 每级 0.25 格 < 原版自动跨步 0.6 格：玩家在 1:1–1:8 坡上都直接走上去，不需跳跃。

### 3.5 存档 / 网络 / 线程
- 新增方块属性 `slope`（方块状态，非 NBT 键）；不新增实体 NBT、不改包、不改协议；结构实体同步不变。服务端主线程成形；客户端只渲染。
- 全局方块状态号：两种滑轨共多 576 个状态，注册在其后的方块（本模组 106 个）状态号后移（§7）。
- 已在轨上的结构（RAIL-1 测试档）读档后按新轨面线与支撑位姿重新摆位：单格结构变化 ≤0.5 格；长结构在坡脚/坡顶按支撑位姿整体抬起（可达数格，见 §3.2），只影响测试档。

### 3.6 明确不做 / 物品说明
- 不做：弯轨、道岔、按路径节点存形状、客户端成形、超过 1:1 的坡、两格以上的单级高差、段长 ≥ 9 的缓坡、单独一级的缓坡。
- 物品说明（`slide_rail` / `slide_rail_drive`）加一句："台阶每 1–8 格升一格会自动连成斜坡；单独一级或间隔 ≥ 9 格的台阶只成 45° 短坡；单驱动座在 45° 上最多刹住 29 t。"

## 4 验收（不许删改；要改先在卡上申请）
离线（`tools/ai/test_cvbg_rail2.py` 或并入 `test_cvbg_rail1.py`，javac 编译真实生产纯类）：
1. `RampShape` 均匀台阶 N = 1…8（底平段、3 个 N 格内段、长坡顶平台）→ 内段全楔、坡顶前 N 格楔、其余平；整条轨面线逐格交界**连续**（±1e-12）；坡段坡度恒为 1/N。
2. 孤立一级台阶 → 坡顶第 1 格 45° 楔；内段长 9 → 前 1 格楔其余平（落脚规则）；谷 → 平且连续；峰 len ≥ 2 → 两侧楔、连续；峰要 (3,1)、长 3 → (2,1)；要 (2,2)、长 3 → (1,1) 中间平；峰 len = 1 → `breaks` 报出两侧交界。
3. 镜像性质：长度 2–12、首值 0 的**全部**合法高度序列（相邻差 ≤1），反向序列的形状 = 原形状逐格镜像（dir 取反、j → w−1−j），轨面线镜像（±1e-12），`breaks` 镜像。
4. `RailPath.top/rawSlope/slope`：1:4 坡段中点坡度 0.25 ±1e-9；坡顶平台在楔后坡度 0；格边界 ±0.5 内线性混合。`RampShape.span` 在单格峰处切断（含起点在峰上、在峰两侧三种情况）；被切的端构成的 `RailPath`（`truncated`）`endAt` 越界为 STOP 非 RELEASE、且不阻止起步；`RailPath.cutAt(u)` 对含断点的旧路径切成锚点所在段（节下标、驱动标记、`a0` 正确），无断点原样返回。长度 ≤12、首值 0 的全部合法序列：每个 `span` 节段单独成形 = 整线成形在该段上的结果（例 `0,1,0,0,−1` 峰右两格为一格平 + 一格 45° 楔，两侧相同）。
5. `RampShape.stateIndex` 往返 36×2 种全对；0 = 平。碰撞盒：每个 SLOPE 的 4 个盒顶不低于该四分之一段轨面、最多高出 0.25，相邻盒及相邻格交界台阶 ≤ 0.25 + 1e-9（平格按轨顶 1.0 计，不按两侧道床肩 0.75）。
6. 运动（`CarriageMotion` + 新 `RailPath` + 支撑位姿），世界用**真实地面**：轨下与两侧（横向 ±3 格）按台阶剖面实心（`y ≤ 该格轨高 − 1`，线外按端点高度延伸），本路径轨块也报实心：
   - 结构：1 格；8 格长的单排、船底与锚点齐平的 3 宽；17 格长的单排、船底与锚点齐平的 5 宽、比锚点高一层的 5 宽（17 格的用 30 格平段 + 5 级台阶的布局）；坡 1:1、1:2、1:4、1:8 与孤立一级台阶。
   - 每种：驱动上坡到顶、自由下滑到底，全程无 HIT；每 tick 检查结构每格**按位姿旋转后的单位立方体本身**（不是轴对齐外包盒）与实心方块相交深度 ≤ 1e-6。
   - 以 0.1 格/tick 匀速推进时，结构任一格每 tick 位移 ≤ 0.25 格。
   - 1:1 上单驱动座 0 转刹住 25 t、不刹住 35 t。
   - 1:1 坡上 `du/dt = v·cos45°`（±1e-9，单 tick）。
   - 回归：本条在 RAIL-1 现码（`7fcb9349` 的 `RailPath` + 单点位姿）上至少一项失败（审卡实测 1:1 长船卡住；贴输出，写明哪一项）。
7. `RampWindow`（审卡 H1）：随机 1-D 线（长度 ≤ 160，含单格峰、高差 >1 的断开、一端未加载），任意顺序逐格放/拆，每步按 §3.3 触发点（放：本格；拆：两侧邻格）调窗口函数并写回，结束时每条线各格状态 = 整线 `RampShape`（未加载端 23 格内除外）；≥ 2000 次随机序列 0 错。定向用例（钉 REACH）：15 长的峰夹在两个 8 长内段之间，线先止于右内段末，峰首格 w = 8；再放右内段外（离峰首格 23 格）那一格，峰首格必须变为 w = 7。
8. 变异（每条须让上面至少一项失败）：落脚段 w 改成 R.len；内段上限 8 改成无限；峰 len=1 不报不连续；峰改回"多的一格固定给 +u 侧"；`slope` 不混合；`top` 回退成中点连线；`stateIndex` 方向位丢失；支撑位姿去掉抬升（`h = top(u)`）；支撑位姿退回切线（`p = slope(u)`）；去掉 `cosθ`；窗口 ±24 / 写入离端 9 格；`cutAt` 不切；不先切段（整线直接成形）；`REACH` 改 22。
9. 类型检查：本卡新增/修改的每个 Java 文件 `check.sh` 0 错。
10. RAIL-1 离线测试：只许改写 `test_cvbg_rail1.py:332-333`、`:334`、`:336` 三条为新几何并通过；其余 182 条原样通过；`MUTATIONS` 全抓。若支撑位姿或 `cosθ` 让其他任何一条失败，停下在本卡申请，不许自行改断言。
游戏内（交整合卡清单，运行待验）：
11. 台阶每 1/2/4/8 格升一格铺滑轨 → 自动成连续斜坡，侧看轨面无台阶；拆一格、补一格，两侧重新成形；驱动座在坡上也成楔；挡车器叠在楔顶。
12. 结构在 1:8、1:4、1:2、1:1 坡上：驱动上坡、自由下坡、刹车停住，位姿连续无跳变；8 格以上长船过坡脚、坡顶不扎进地面、不卡住；坡顶落脚平台平稳过渡。
13. 玩家在 1:1–1:8 斜坡上都能直接走上去，不需跳跃。
14. 旧档（RAIL-1 测试档）里的台阶滑轨：在同一条线上 ±23 格内放或拆一格滑轨后，这一段成形；轨上结构读档后可继续运动、变回守恒（同 RAIL-1 验收 11 判定）。
15. 船底有两级不同高滑轨（相邻）的船：装上滑轨、跑一段、变回船，变回守恒（同 RAIL-1 验收 11 判定），船上滑轨状态不变。

## 5 自检（交付前逐条勾）
- [x] 已推送，提交号：代码 `37c76bbe`（步骤 1 `c303777a`/`b2d1eac1`，步骤 2 `1d45c5c6`/`59db0a0b`/`37c76bbe`）；本卡定稿为其后一个提交
- [x] 类型检查：`bash scratchpad/mcenv/check.sh` 本卡 12 个 Java 文件（`RampShape`、`RampWindow`、`RampShaper`、`RailPath`、`RailPathScan`、`CarriageMotion`、`RailCarriageEntity`、`RailCarriageState`、`SlideRailBlock`、`SlideRailDriveBlock`、`ShipToCarriage`、`ReleasePortImpl`）→ 每个 `0`，`errors in given files: 0`（`errors elsewhere` 为环境缺 TAOV/ControlCraft/CBC 等 jar 的既有项，未变）
- [x] 离线测试全跑：`python3 tools/ai/test_cvbg_rail2.py` → `RESULT pass=146 fail=0`（265720 条序列 / 826686 切段、2000 条随机线 291683 步）；成形器桩世界 `RESULT pass=18 fail=0`（单线 300 条 34685 步、叠放 100 个布局 6671 步）；`MODELS ok`；`python3 tools/ai/test_cvbg_rail1.py` → `pass=185 fail=0`、`MUTATIONS 43/43`；`python3 tools/ai/gen_slide_rail_slopes.py --check` → 147 个文件 0 不同。无失败
- [x] 变异：`MUTATIONS 37/37 caught`（卡 §4-8 的 12 条 + 审代码各轮补的 25 条）；回归测试在旧代码上失败：验收 6 在 `7fcb9349` 上 `RESULT pass=59 fail=33`（如 `8 long row on 1:1 drives up: reached=false hit=true`、`runs down: depth=0.76`）
- [x] 无吞异常（新增代码无 catch；`RailPath.decode` 的既有 catch 返回 null 是 RAIL-1 的坏档校验）；无新增可变静态状态（`SlideRailBlock.WEDGES` 为类加载时算好的不可变形状表）
- [x] 协议 / 存档键 / 注册 ID：仅新增方块属性 `slope`（`slide_rail`、`slide_rail_drive`，0..72）；无新 NBT 键、无新包、无新注册 ID；全局方块状态号后移见 §7
- [x] 与整合线冲突文件：`git merge-tree --write-tree origin/integrate-20261014(3b8d3c21) HEAD` → 退出码 0、无冲突
- [x] 逐条对照 TK-016 不变量：1–3、5、6（事务/写入器/写回顺序）未改，船坞写入经 `isMoving` 与船坞坐标两道防护不触发成形（§3.3、桩测试）；4 只读已加载（`LoadedBlocks`，未加载即截断、不写）；7–9、15–19 不涉及（不建船、不施力、不按船号存状态）；10 位姿唯一来源仍是服务端状态，客户端用同一 `CarriageMotion.pose`；14 FakeLevel 先 `isLiveMinecraftLevel`
- [x] `ReleasePortImpl` 相对 `7fcb9349` 的 diff 只有 `:77` 一个表达式（`path.slope(st.u)` → `entity.railPitch()`）

## 6 结果（执行者填）
### 6.1 步骤 1：纯类 + 运动接线（编译通过、离线已验；游戏内运行待验）
- 新增：`rail/RampShape`（成形、`breaks`/`span`、`stateIndex`、`edges`/`edgeLine`、`boxTops`、`REACH = 23`）、`rail/RampWindow`（`HALF = 46`、`writes`）。
- 改：`RailPath`（逐格轨面线、`support`、`hasBreak`、`cutAt`；`encode/decode` 不变）；`CarriageMotion`（`along`、`pose`、`world` 改按支撑；`tick` 用支撑俯仰 + `du = v·cosθ·DT`；`Leads` 按 k 缓存沿轨范围）；`RailCarriageEntity`（摆位走 `CarriageMotion.pose`，新增 `along()`、公开 `railPitch()`；无方块表时按锚点格且不缓存）；`ShipToCarriage`（安装落点按待装结构的 cells 支撑）；`ReleasePortImpl`（仅 `:77` 一个表达式 → `entity.railPitch()`）；`RailPathScan`（`span` 切断，切端 truncated、非 unloaded）；`RailCarriageState.decode`（`cutAt(u)`）。
- 离线：`python3 tools/ai/test_cvbg_rail2.py` → `RESULT pass=139 fail=0`；覆盖 265720 条序列 / 826686 个切段（验收 1/3/4）、2000 条随机线 291683 步放拆（验收 7）；验收 6 在 `7fcb9349` 旧码上 `pass=59 fail=33`（例：`8 long row on 1:1 drives up: hit=true`、`runs down: depth=0.76`）；`MUTATIONS 14/14 caught`（卡 §4-8 全部 12 条 + "whole line shaped without cutting""REACH 22"）。
- RAIL-1：`test_cvbg_rail1.py` 只改 `:332-336` 三条（SOURCES 加 `RampShape.java`，否则编译不过）→ `pass=185 fail=0`、`MUTATIONS 43/43`。
- 类型检查：上述 9 个 Java 文件 `check.sh` → `errors in given files: 0`。
- 步骤 1 审代码（§8.3）修补：补断言与变异 6 条（截断端防护、动力学用支撑俯仰、Z 线与 k=0..3 锚点底心、`Leads.along` 按 yaw/轴、`decode` 切段、端外平延于楔端）；跨格盒顶枚举到长度 12；`RailPathScan` 改为构造整条路径后调 `cutAt`（去掉重复的切段逻辑）；更新 `RailCarriageEntity`、`RailPath` 过时注释。复跑 `test_cvbg_rail2.py` → `pass=145 fail=0`、旧码验收 6 `fail=33`、`MUTATIONS 20/20`。
- **申请（验收 3 措辞）**：§3.1 的 j "从低侧数"，镜像后 j 不变、dir 取反、两端轨面高互换（测试按此核）；验收 3 原文"j → w−1−j"是按 −u 侧数的说法，几何上是同一性质，请审代码时确认。

### 6.2 步骤 2：方块状态、自动成形、模型、碰撞、物品说明（编译通过、离线已验；游戏内运行待验）
- `SlideRailBlock`：`SLOPE`（`IntegerProperty` 0..72，默认 0）；楔格碰撞/选取 = 4 个全宽阶梯盒（`RampShape.boxTops`，按 [轴][SLOPE] 预算缓存），平格原形状不变；`rotate`（非 NONE）/ `mirror`（非 NONE）清 `SLOPE`；`onPlace`/`onRemove` 先 `super` 再调 `RampShaper.onPlaced`/`onRemoved`。驱动座继承，不另加属性。
- `RampShaper`：`onPlaced`（本格）/ `onRemoved`（沿轴两侧邻格，各按同高、上一格、下一格找同轴滑轨）；三条防护按卡 §3.3 顺序：`sameRail`（同方块同轴不触发）→ `mayShape`（`!isMoving` + `ServerLevel` + `isLiveMinecraftLevel` + 非船坞）；`reshapeAround` 用 `RailPathScan.walk`（改为包内可见，与物理同一走线规则）两向各读 `RampWindow.HALF` 格，截断端 = 走到上限或未加载，调 `RampWindow.writes`，只写 `SLOPE` 不同的格，flags = `UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE`。
- 模型：`tools/ai/gen_slide_rail_slopes.py` 生成 147 个文件——36 个 OBJ 楔（`models/block/slide_rail_slope/w{w}_j{j}.obj`，材质 `#bed/#plate/#web/#head` 由模型 JSON 填，Forge 47.2.0 `ObjModel$ModelMesh` 经 `UnbakedGeometryHelper.resolveDirtyMaterial` 解析 `#` 引用，字节码已核）+ 1 个 `.mtl`；滑轨/驱动座各 36 个 `forge:obj` 模型 JSON；36 个楔顶车挡 JSON；两份 multipart 方块状态（SLOPE=0 走原平模型；楔按 Z+ 0 / Z− 180 / X+ 270 / X− 90 转 y）。脚本自检四朝向高端与轨面线一致、几何不出格、轨头顶面在轨面线上；`--check` 重跑逐字节一致。离线渲染 1:1、1:2、1:4 三段（matplotlib，草稿区）轨面连续；每段坡起点处底座按卡裁在格内、露出下方地面。
- 物品说明（中英）：滑轨加"台阶每 1–8 格升一格会自动连成斜坡；单独一级或间隔 ≥ 9 格只成 45° 短坡"；驱动滑轨加"单驱动座在 45° 上最多刹住 29 t"。
- 离线：`test_cvbg_rail2.py` 新增桩世界测试（真实 `RampShaper` + `RailPathScan.walk`，桩 `ServerLevel` 按 `LevelChunk.setBlockState` 顺序回调 onRemove/onPlace、`isMoving` = flag 64）：300 条线（X/Z、两端各种未加载）34685 步逐格放/拆（含驱动座替换）每步后 = 整线成形；写入 flags 恒为 18；防护 8 例（放/拆/驱动座替换三个正例必成形，死世界/isMoving/船坞/挡车器切换/SLOPE 自写五个反例一格不动）；换轴离线；一次放置每格最多写一次、无重入。模型检查：生成物为最新、72 个 SLOPE × 2 轴 × 车挡与否逐一映射到 Java `RampShape` 的 (w, j, dir) 与转角、引用的模型/OBJ 都存在。结果 `pass=145+12 fail=0`、`MODELS ok`、`MUTATIONS 29/29`（新增 9 条：截断端对调、触发下标、三条防护各一、写入带邻格更新、拆除只看一侧、拆除不看上下格）。
- 类型检查：12 个 Java 文件 `check.sh` → `errors in given files: 0`；`test_cvbg_rail1.py` → `pass=185 fail=0`、`MUTATIONS 43/43`。
- 未做（运行待验）：OBJ 斜面明暗/AO、实际观感；碰撞手感（验收 13）；验收 11–15 全部游戏内项。
- 步骤 2 审代码（§8.4）修补：
  - 中 1（叠放同轴滑轨误改别的线）按完整修法：`RailPathScan.walk` 的一步只在双向成立时才算相连（下一格反向那一步回到本格；新 `step` 辅助），物理与成形器共用；`RampShaper` 放/拆都对"两侧邻列同轴、高差 ≤1"与"本列同轴、高差 ≤2"的滑轨各做一次 `reshapeAround`（`reshapeNear`，取代只看首个邻格的 `reshapeNeighbours`）。物理在叠放布局下的走线随之改变（原单向规则会从上层线落到下层线），单列一根轨时与 RAIL-1 相同。
  - 桩世界新增：100 个叠放布局（每列可两根、上下差 1–2）6671 步，每步对每根已加载滑轨核"SLOPE = 它所在整条双向线的形状"（未加载端 23 格内除外，§3.3）且"物理 `RailPathScan.scan` 在该格的形状与整线一致"；龙骨压在平线上一格、平线下塞一根两个定向场景（全部保持平）。
  - 低 1：截断端防护高低两端各一条定向用例（未加载端离峰首格 22 格，另一端外加一格，0 格被改写）；低 2：`tick` 在 Z 线、k=1、锚点偏置的船上按自身沿轨范围取支撑俯仰；低 4：生成脚本写文件固定 LF；低 5：`mayShape` 改成卡上顺序（live → isMoving → 船坞，再判同轨），两件物品说明都带 §3.6 整句。低 3（真实 `SlideRailBlock` 无离线覆盖）：执行者 `check.sh` 0 错，楔碰撞与 `rotate`/`mirror` 留游戏内验收 11、13。
  - 复跑：`test_cvbg_rail2.py` → `pass=146 fail=0`、旧码验收 6 `fail=33`、成形器桩世界 `pass=17 fail=0`、`MODELS ok`、`MUTATIONS 36/36`（新增 7 条：走线单向、本列不重成形、放置只成形自身线、低端防护、阈值 22、未加载端当真线端、tick 取 k=0 X 的范围）。

## 7 风险与未知
- OBJ 方块模型的渲染开销、斜面明暗与光照（AO）未实测（运行待验）；不行就退回"每格 4 级小台阶"的 JSON 模型（视觉仍是细台阶，物理不变）。
- 支撑位姿用结构全部格的沿轨范围（含上层建筑）；船头上层建筑伸出船底时，坡脚处会比只看船底抬得早一点（偏保守，不扎地）。
- 45° 坡上结构俯仰 45°，大船的碰撞扫描面点多，性能沿用闸门 3 的探测优化，未在大船上实测；支撑位姿每次求值 O(结构长度)，扫掠按 u 记忆。
- 物理 `RailPath` 窗口（≤256 节）截断端附近的形状与方块状态（±46 格窗口算出）可能不同：限截端离锚点 ≥ ~127 节，不影响；**未加载截断端**附近物理形状按已知部分算，与真实不同，区块加载后停在端头的结构可能跳 ≤1 格。
- 成形器不写未加载截断端 23 格内的格；该段等区块加载后、附近再放/拆滑轨时才成形（视觉，物理用自己的扫描）。
- RAIL-1 允许的单格凸起（`0,1,0`）在本卡成为车挡（截断端 STOP）；旧档里骑在单格凸起上的结构读档后被切成锚点所在段，朝凸起一侧会被峰格轨块挡住（HIT），可朝另一侧走或点击变回船。
- 全局方块状态号后移：本卡两种滑轨共多 576 个状态，注册在其后的 106 个本模组方块状态号后移。`CampaignScars` / `CampaignRoadJournal` 用原始状态号写盘；11-15 01:50 部署的 jar（integrate `21e2c3e2`）已含 RAIL-1，打开过的存档里滑轨已有编号。这是既有脆弱点，不在本卡修；交付时经整合会话知会战役负责人。
- 旧档结构在台阶处位置变化 ≤0.5 格，可能与地形轻微相交（只影响测试档）。
- 在世界里成形过的滑轨，组装成 VS 船时楔形状态跟着上船（船坞里从不成形，一直保留）；只影响船上那根轨的外观与碰撞盒，安装/变回用的位姿不读它（步骤 2 审代码提醒）。船底轨若要保持平，先在船上（船坞）放，或在世界里不要与其他同轴滑轨相邻。
- **叠放处的物理走线变了**（步骤 2 复审低 1）：两格滑轨只有互相都是对方的首选才算相连。一段上层滑轨直接压在下层线上、下层线继续往前时（如上层 100..120、下层 100..140），旧规则下结构会从上层端头"掉"到下层线继续走，新规则下上层线在 120 结束；该端若是开口端，结构走到端头就变回船。每列一根轨的正常铺法不变（复审 14146 次扫描 0 处不同）。想要旧行为：拆掉上层端头正下方那根轨。交付时告知用户。
- 成形器按卡在"离未加载截断端 < 23 格"处一律不写，即使中间隔着单格峰（形状其实已与未加载部分无关）；这段视觉要等区块加载后附近再放/拆才更新。
- 扫掠只查行进方向的前沿面（RAIL-1 既有设计）：支撑位姿在坡脚把船身抬起数格时，船身正上方的实心方块不报 HIT（审代码实测 17 格船 1:1 坡脚重叠可达 1 格），此时点击变回船会生成与方块重叠的船。是否加顶面采样由用户排期（步骤 1 审代码低 2）。
- 同线两车的"贴住"判定（`lineTick`）仍按未俯仰的沿轨范围和沿坡速度：前车已上 1:1 / 1:2 坡、后车在平地时两车格子可互相穿入（高船近 1 格、单层 0.135）；`push` 的端面与高度判定同理。本卡未改，待排期（步骤 1 审代码低 3）。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）
### 8.1 审卡第 1 轮（session_01AcTM7Mysm4vQjnHBk34yKW，Claude Fable 5.2 / max，审 `cabd39ab`）
**修后可开工**（阻断 1、高 2、中 6、低 6）；改完只需复审 §3.2、§3.3、§4。核对通过：成形规则穷举长度 2–15 全部序列除单格峰外连续、楔数 ≤8、72 个状态编号一一对应；与用户裁定一致；OBJ 可行（47 个 `forge:obj` 先例）；基线 `test_cvbg_rail1.py` 185/185、`MUTATIONS 43/43`，与 `a786b32c` 试合并无冲突。

| 编号 | 问题 | 本卡改法 |
|---|---|---|
| B1 | 真实地面上多格结构过不了坡脚（1:1 落点入地、1:2 卡坡脚、17 格船 1:4 上不去、孤立台阶下坡全卡），相对 RAIL-1 回归；原验收 6 世界只有轨块实心测不出 | §3.2 支撑位姿（俯仰 = 船身两端轨面割线，锚点抬到线不低于轨面）、动力学同坡度；§2 列全部调用点；验收 6 改真实地面 + 8/17 格船 + 旧码失败 + 变异 |
| H1 | 窗口 ±24 / 离端 9 格太小，坡顶落脚楔被写回平；真线端被当窗口端 | §3.1 `REACH = 23`；§3.3 `RampWindow` 纯类，窗口 ±46、写离触发点 ≤23 且离截断端 ≥23，真线端不算截断端；验收 7 + 变异 |
| H2 | 成形器自写、船坞写入器、`restoreStates` 都会再进成形器，变回必回滚 | §3.3 三条防护（live level；`isMoving`/船坞；同方块同轴）；§2 字节码事实；验收 15 |
| M1 | 验收 12 与 4 级阶梯盒矛盾 | §3.4 写明每级 ≤0.25；验收 13 改为 1:1–1:8 都直接走上；验收 5 加碰撞盒断言 |
| M2 | 旧档何时成形未定义 | §3.3 定为"同线 ±23 格内放/拆一格"；验收 14 |
| M3 | 单格峰截断离线测不到、读档未定义 | §3.1 `breaks`/`span` 纯函数；§3.2 扫描调 `span`、decode 调 `cutAt`；验收 4；§7 写 RAIL-1 单格凸起变车挡 |
| M4 | 坡上水平推进偏快 1/cosθ | §3.2 `du = v·cosθ·DT`；验收 6 单 tick 断言 + 变异 |
| M5 | 峰分配不镜像对称 | §3.1 对称三步规则；验收 2 例子、验收 3 全序列镜像性质 |
| M6 | 可改写的 RAIL-1 断言清单不准 | §2、验收 10 写死 `:332-333`、`:334`、`:336`，其余 182 条不许改 |
| 低 | 基线、29.18 t、裁定外两形状、全局状态号后移、未加载端跳 ≤1 格、模型细节 | 卡头基线 `7fcb9349`；§3.2/§3.6 写 29 t；§3.1/§3.6 写两形状并告知用户；§3.5/§7 状态号；§7 未加载端；§3.3/§3.4 模型细节与 `rotate`/`mirror` 清 0 |

### 8.2 审卡复审（同会话，审 `217633d0`）
**修后可开工**：改完 5 处即可开工，不需第三轮审卡，审代码时按改后口径核。第 1 轮各项逐条核对成立；核对通过：对称峰（长度 2–13 全部 79.7 万条序列，断点只在单格峰两侧、楔数 ≤8，≤12 镜像 0 失败）、REACH = 23（构造例正好 23）、窗口（3000 条随机线每步 0 错，变异 ±24/9 出错 21468 次）、支撑位姿 + cosθ（7 种结构 × 5 种坡上下全无 HIT，入地最深 2.7e-14，位移最大 0.199，三个变异都抓到）、验收 10（只 3 条变）、调用点清单、三条防护、基线。

| 编号 | 问题 | 本卡改法 |
|---|---|---|
| 1 中 | 单格峰旁物理侧（切段后成形）与方块侧（整线成形）不一致，≤12 长序列中 8% 的切段不同 | §3.1 定义为先在单格峰切段、每段单独成形；验收 4 加全序列"切段成形 = 整线在该段"；验收 8 加变异"不先切段" |
| 2 中 | 随机测试钉不住 REACH（20–22 也 0 错） | 验收 7 加定向用例（15 长峰夹两个 8 长内段，峰首格 w 8→7）；验收 8 加"REACH 改 22"；§3.3 写明距离按最后读到的格算 |
| 3 低 | 验收 6 包围盒未写明 | 写明按位姿旋转后的单位立方体本身 |
| 4 低 | 验收 5 平格高度口径 | 写明平格按轨顶 1.0 计 |
| 5 低 | §3.5"最多变化 0.5 格"对长结构不成立 | §3.5 改措辞；§3.2 写单格最多高出 0.25、长结构可架起数格 |
| 提醒 | 验收 6 结构宽度/船底高度；`extents()` 包内可见 | 验收 6 写明齐平宽船与高一层宽船；§3.2 加公开 `railPitch()` |

### 8.3 步骤 1 审代码（session_01AcTM7NvYcni6WMPDorkT9T，Claude Fable 5.2 / max，审 `c303777a`）
**修后通过**（阻断 0、高 0、中 4、低 6）；生产码未查出缺陷，中项都是卡上行为没被测试钉住，可并入步骤 2 提交，不挡步骤 2。复跑一致（rail2 139/0、旧码 59/33、14/14；rail1 185/0、43/43）；自写原型 3314 组上下行 0 HIT、入地最深 2.8e-14，663 万格心位姿误差 ≤2.3e-13。验收 9 在审查环境无 mapped jar 未能复现（执行者 `check.sh` 0 错为准）。**验收 3 措辞申请：同意**（j 从低侧数，镜像 j 不变、dir 取反，测试另核两端轨面高互换）。提醒：步骤 1 不能单独合入或部署（方块仍整格台阶，结构会陷进台阶轨块）。

| 编号 | 问题 | 改法 |
|---|---|---|
| 中1 | 窗口"离截断端 ≥23 才写"未钉住 | 定向用例（线 30 起卸载、在 5 触发，峰首格保持 w=7）+ 变异 |
| 中2 | 动力学用支撑俯仰未钉住 | 17 格船船头在 1:1 坡上、`slope(u)=0`，单 tick 速度 = 按支撑俯仰的 `step` + 变异 |
| 中3 | Z 线、k≠0 未钉住 | X/Z 两轴 × k=0..3 断言锚点底心 = 轨面点；`Leads.along` 按 yaw/轴；两条变异 |
| 中4 | `decode` 调 `cutAt` 未钉住 | rail2 编译 `RailCarriageState`，断言旧路径 decode 后切成 3 节 + 变异 |
| 低1 | 扫描里重复了 `cutAt` | `RailPathScan` 构造整条路径后调 `cutAt` |
| 低2 | 船身上方方块不报 HIT | 写进 §7，待用户排期 |
| 低3 | 同线两车坡脚互相穿入 | 写进 §7，待排期 |
| 低4 | 端外平延于楔端、跨格盒顶只枚举到 8 | 加断言 + 变异；枚举到 12 |
| 低5 | §5 自检未填 | 最终交付时补齐 |
| 低6 | 注释过时 | 已改 |

### 8.4 步骤 2 审代码（同会话，审 `b2d1eac1` + `1d45c5c6`）
**修后通过**（阻断 0、高 0、中 1、低 5）；上轮 4 条中项已补（其中两条补得不全，列为低 1、低 2）。复跑一致（rail2 145/0、旧码 59/33、成形器 12/0、`MODELS ok`、29/29；rail1 185/0、43/43；生成脚本 147 个 0 不同）；成形器每列一根轨时方块与物理 0 处不同（28324 + 37418 步）；36 个 OBJ 独立解析：不出格、绕向与法线一致、轨头在轨面线上、体积闭合。修完只复审成形器那一处。

| 编号 | 问题 | 改法 |
|---|---|---|
| 中1 | 叠放同轴滑轨（龙骨压在地面线上一格、平线下塞一根）会把别的线改成楔；`walk` 单向，随机叠放 30648 步中 8693 步方块≠物理 | 完整修法：`walk` 只认双向相连（物理与成形共用），放/拆触发扩到邻列与本列同轴轨；叠放布局方块 = 物理的随机测试 + 两个定向场景 + 3 条变异；§7 写世界成形的轨随船上船 |
| 低1 | 截断端防护只钉了高端 | 高低两端定向用例（离峰首格 22 格）+ 3 条变异 |
| 低2 | `tick` 里取沿轨范围那一行没钉住 | Z 线、k=1、锚点偏置的单 tick 断言 + 变异 |
| 低3 | 真实 `SlideRailBlock` 无离线覆盖 | `check.sh` 0 错为准；留游戏内验收 11、13 |
| 低4 | 生成脚本换行随平台 | 固定 `newline="\n"` |
| 低5 | 与卡字面两处不同（物品说明拆半、防护顺序） | 改成与卡一致 |

**复审（`59db0a0b`）：通过**（阻断 0、高 0、中 0、低 4）。复跑一致（rail2 146/0、旧码 59/33、成形器 17/0、`MODELS ok`、36/36；rail1 185/0、43/43；147 个生成物 0 不同）；400 个布局 46921 步（每列最多三根、相距 1–3）每步线互不重叠、每条物理路径节点的方块形状 = 路径形状，同一脚本在 `1d45c5c6` 上第 37 步即报错；`reshapeNear` 覆盖所有可能改变的相连关系；每列一根轨时新旧走线 0 处不同，叠放时新路径总是旧路径的一段。低项处理：①叠放物理行为写进 §7、交付告知用户；②单向相连端头类型加定向用例（1:2 线末格下垫轨、下一列低一格）+ 变异"单向端当未加载端"；③多余三处：本列"上方两格"已删（推导：上方两格的轨总比新轨优先，不受影响），`onPlaced` 先做的 `reshapeAround(pos)` 保留（孤立新轨也走一遍、无害），`walk` 中永不成立的 `back == null` 分支已简化；④§5 已勾，验收 9 以执行者 `check.sh` 为准，真实 `SlideRailBlock`、验收 11–15 运行待验。修后 `37c76bbe`：rail2 146/0、成形器 18/0、`MUTATIONS 37/37`。

