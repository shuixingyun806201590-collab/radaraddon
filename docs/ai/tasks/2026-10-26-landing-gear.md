# VW-1 自研 VS 起落架（前三点式 + 尾轮）+ 车轮改为 Create 驱动

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：返修 R1 已交（用户 10-26 反馈动画穿模/没连上/瞬移），待审
- 来源：VW-0 方案卡 [第 7 段拍板](2026-10-26-vs-wheels-plan.md)（用户 2026-10-26，原话见第 1 段）
- 执行：Claude（本会话，Opus 5.5 / 高）；允许替代：无
- 准入：能推送 GitHub；本环境无仓库 `libs/` 与 Gradle 依赖，`reobfJar` 不可用 → 编译证据用临时 ForgeGradle 工程（附录 C），整包构建交 Grok
- 审查：Claude Fable 5.1 / 最高（碰 VS 物理 + 新注册 + 新 NBT，按 [ROSTER](../AGENTS-ROSTER.md) A 档）；专责验收：无
- 基线：`integrate-20261014@54c3998a`｜分支 `feat/landing-gear`（完成后快进合入 `integrate-20261014`）
- 部署：本卡不部署（用户指定）；合入整合线后由 Grok 4.6 构建部署
- 相关技术卡：TK-006（VS 物理线程 60 Hz 力控）；[VS 车轮经验](../../../工作经验/lessons/vs-wheels.md)；建模：[fleet-model-rendering](../../../工作经验/lessons/fleet-model-rendering.md)、[naval-model-integration](../../../工作经验/lessons/naval-model-integration.md)、[fixed-array-modeling](../../../工作经验/lessons/fixed-array-modeling.md)；"建模技术卡"：已在技术卡索引、经验索引、全部远端分支搜过，没有单独一张，以上三条 + art 分支 README 为准
- 不许碰：既有 Registry ID / NBT / SavedData 语义；协议与通道；船坞/回收/贸易；玩家船尺寸上限

## 1 目标与玩家可见结果
用户原话："先做起落架吧 关于模型制作 可以自己做 可以参照其他mod 但先要阅读一下我们github的建模技术卡 而且还要做配套的动画和物理效果 做完后还要给我3D演示我看 其次档位是玩家自己做我们不做 我们顶多开放加速度大小 驾驶？我们只负责通入机械动力的应力才能动"

进游戏看到：创造栏有"前起落架 / 主起落架 / 尾轮"；装在飞机机身最下面一层，红石一拉，支柱折叠缩短收进相邻一格 → 舱门关上（放下时先开门，放下后门保持开）；放下后着陆不弹、不穿地，滑跑/刹车/侧风接地稳；前轮随红石转向；轮子按地速转。车轮和起落架都只在顶面接入 Create 转速时才自己走，玩家只能调加速度。

## 2 已证事实
- VW-0 内核（`WheelVehicleSolver` 射线悬挂 + 地形条带 + 按静载标定）在 `integrate@54c3998a`，仿真 109 项过；原型含座椅 WASD 驾驶（`StandardWheelBlockEntity.resolveInput` 读 `zza/xxa`）与 `WheelDriveInputs` 程序输入。
- Create 0.5.1.j（modrinth jar，javap）：`KineticBlockEntity.calculateStressApplied()`、`lastStressApplied`（protected）、`hasNetwork()`、`getOrCreateNetwork()`、`KineticNetwork.updateStressFor(KineticBlockEntity, float)`（`members.put` 后 `updateStress()`）、`isOverStressed()`、`getSpeed()`；`SmartBlockEntity.setRemoved()` 是 **final**（内部调 `remove()`、`invalidate()`），`onChunkUnloaded()` 可覆盖。现有 Create 接法 = 直接继承 `KineticBlockEntity` + `KineticBlock implements IBE`（`rotor/HeliRotorBlock*`），本卡照此。
- GeckoLib 代码驱动骨骼的现成做法：`client/EngineTelegraphGeoRenderer.preRender` 里 `getBone(..).setRotX/markRotationAsChanged`。
- 不变量（抄自 VW-0 卡/经验）：业务只经 `VsPhysics`；控制器 `setAttachment` 不进存档；static 船不施力；物理线程不读世界；只经 `VsPhysics.wake` 唤醒。

## 3 设计（定死）
- **纯逻辑**（`vehicle/wheel/`，不引 MC/VS/Create，仿真直接编译）：
  - `WheelKind`（枚举，无常量体）：STANDARD / NOSE_GEAR / MAIN_GEAR / TAIL_WHEEL 的半径、行程、静下沉比例、压缩/回弹阻尼比、回弹封顶、转向上限、能否刹车/收放、收放秒数、每 RPM 地速。
  - `WheelCommand`（刹车、转向、放下程度、Create 目标地速、加速度）；`WheelSpec` 改为带 kind + cmd。
  - `WheelControlBus` / `WheelControls`：全船红石取最大（任一轮收到即全船生效），>2 tick 过期。
  - `GearSequencer`：开门 0.6 s → 支柱（前 2.4 s / 主 3.0 s）→ 关门 0.6 s；服务端物理与客户端动画同一份。
  - `LandingGearPose`：由 放下/舱门/压缩/转向/滚转 算骨骼角度与位移（支柱折叠、活塞、扭力臂、作动筒、舱门、转向、滚转）。
  - `WheelVehicleSolver.step(state, specs, dt, now)`：删除油门/档位；收起（<2%）不接地；收放途中按画面同一几何（折叠角 + 支柱缩短，`LandingGearPose`）接地、斜支柱只算轴向分量（R1）；刹车优先于驱动；Create 驱动力 = 质量 × 设定加速度 × 误差饱和(±1 m/s) × 本轮法向力份额；参考轴 = 不转向轮平均位置（尾轮自动反向）；驻车锚点只在刹车 ≥0.5、无驱动、低速时启用。
- **游戏侧**：
  - `WheelBlockEntityBase extends KineticBlockEntity`：每 tick 找船 → 报红石（以 FACING 为前：前=收起，后=刹车，左/右=转向）→ 读全船汇总 → `GearSequencer`（承重时收起无效 = 地面防收锁）→ Create 转速（过载 = 不驱动）→ 采地形条带 → `putWheel`；应力 SU/RPM = 质量份额 × 加速度 × 半径 / 250，每秒最多一次、变化 >5% 才 `updateStressFor`；每 ≥2 tick、有变化才 `sendData()` 下发动画量（Create 自带方块实体同步，不加网络包）；空手潜行右键循环加速度 0.5/1/2/3/4/6 m/s²；护目镜显示加速度、目标速度、收放状态、面说明。
  - `StandardWheelBlock`（ID 不变）改为 `KineticBlock implements IBE`，FACING 属性不变（旧方块状态有效），顶面接轴。`StandardWheelBlockEntity` 继承基类。
  - 新 `LandingGearBlock`（三个 ID 共用一个类）+ `LandingGearBlockEntity`（GeoBlockEntity，无关键帧控制器）+ `client/LandingGearRenderer`（GeoBlockRenderer，`entityCutoutNoCull`，骨骼由 `LandingGearPose` 驱动）+ `client/LandingGearGeoModel`。
  - `VsWheelInducer`：去掉输入；加红石总线、`weightOnWheels()`、`indexOf(key)`。
- **注册（只新增）**：方块+物品 `landing_gear_nose` / `landing_gear_main` / `landing_gear_tail`，方块实体 `landing_gear`；`standard_wheel` 三个 ID 不变。
- **存档**：只新增方块实体键 `WheelAccel`（double）、`GearPos`/`GearDoor`（起落架）；Create 动能方块自带键。旧档里的标准车轮读入为默认加速度 2、无 Create 网络。无 SavedData、无协议变化。
- **美术**：`art/landing_gear/`（见其 README）——一份 `geometry.py` 生成 GeckoLib geo、动画 JSON、Blockbench 工程、Java 物品模型、贴图、方块状态、掉落表、`validation.json`、3D 演示 `preview/index.html`；游戏资源复制到 `src/main/resources`。
- **明确不做**：驾驶座/油门/档位/AI 驾驶接口（删除 `WheelInput`、`WheelDriveInputs`、`WheelExternalDrive`）；履带；在别的 VS 船上开；起落架舱门碰撞体。

## 4 验收（不许删改）
1. 前三点式 2/20/120 t：静载压缩 22–38% 行程、前轮分载 8–20%、停机俯仰 ≤1.5°；三种机重同场景结果一致（≤2%） → `test_landing_gear_sim.py` rest_*、自动标定行。
2. 着陆下沉 1.5/3.0/4.5 m/s（40 m/s、升力 0.85 W）：不擦地、主轮接地后不离地、上抛 ≤0.5 m/s、支柱 ≤90%、峰值 ≤1.6/2.4/3.4 倍机重、前轮砸地 ≤4 倍静载 → land*。
3. 满刹：≤140 m、点头 ≤3°、前轮 ≤3.5 倍静载、主轮不离地、不跑偏 ≤0.3 m/≤1°、停住不溜 → brake。
4. 滑跑起飞：5–25 s 离地、离地后不再触地、不跑偏 → takeoff。
5. 偏航 8° + 侧风接地（两侧）：侧倾 ≤5°、不擦地、主轮不离地、8 s 后机头对准运动方向 ≤2°、侧滑 ≤0.5 m/s、侧力 ≤μ×法向、偏出 ≤15 m → xwindL/R。
6. 收起后无地面力（放下 0 与 1% 时合力为零）；收放途中触地被继续放下顶起 ≤0.8 m/s、峰值 ≤3 g；地面防收锁；离地后收到一半又触地自动放下、不弹射、擦地 ≤5 cm → stowed / midTouch / wow / resink。
7. 地面转向：Create 驱动 5 m/s 滑行、前轮满舵 8 s 转 ≥120°、侧倾 ≤4°、不离地；25 m/s 满舵前轮角 ≤8° → taxiTurn / fastTurn。
8. 后三点式：三点着陆不擦地不弹、刹车 0.5 机头下俯 ≤3°、偏航 5° 接地侧倾 ≤6° → tail_*。
9. 收放时序与红石汇总单元（收起 4.2 s、先开门、前轮放下 3.6 s、不可收恒放下、全船取最大、过期剔除） → seq / bus。
10. 标准车轮（VW-0 原物理门槛不放宽）改为 Create 驱动后 113→116 项全过；新增：不接动力自由滑行、应力随负载线性、加速度档位循环、无座椅驾驶残留 → `test_vs_wheel_sim.py`。
11. 资源/动画/接线一致性：`test_landing_gear_assets.py` 全过（确定性生成、物理尺寸一致、轮底落在物理接地点、扭力臂接得上、作动筒端点在接耳上、舱门向下开、骨骼名存在、注册/语言/掉落/状态/物品模型齐全、无嵌套类）。
12. `test_naval_gun_reset.py` 白名单点名新 ID 后仍过；全量 `tools/ai/test_*.py` 前后对比无新增失败。
13. 编译：新/改的 MC/Create/GeckoLib/VS 类在真实依赖上 javac 通过（附录 C）。
14. 3D 演示 `art/landing_gear/preview/index.html` 可打开，无控制台错误，展示模型、收放、减震、滚转、转向与 6 段物理回放。
- **游戏内检查项（交整合卡清单，本卡未运行）**：
  - G1 双端同 jar 全退再进；创造栏三种起落架图标正常、标准车轮名去掉"原型"。
  - G2 放置朝向：玩家面朝机头放；前轮向**前**收、主轮向**后**收、舱门向**下外**翻（若反了：`LandingGearPose` 折叠符号 / 舱门 `signum(pivotX)` 待修）。
  - G3 飞机落地静置不抖；20 m/s 以上着陆不弹、不穿地；刹车不拿大顶；红石左右面转向前轮、视觉转向方向正确。
  - G4 收起：放下状态在地面拉"收起"红石——起落架不动；起飞后拉——舱门开、支柱折叠、舱门关；收起后机腹贴地会由 VS 方块碰撞接住（起落架不给力）。
  - G5 Create：顶面接轴转动 → 车/飞机按转速方向走，护目镜看到目标速度与应力；过载停驱动；空手潜行右键改加速度。
  - G6 旧档：有 VW-0 标准车轮的存档读入不报错；日志搜 `[RadarWheel]` 无报错；专用服重复 G3–G5。

## 5 自检
- [x] 已推送，提交号：见第 6 段
- [x] 编译通过：附录 C（临时 ForgeGradle 工程 javac；不是 reobfJar 整包）
- [x] 相关测试全跑：`test_landing_gear_sim.py` 164/164、`test_vs_wheel_sim.py` 116/116、`test_landing_gear_assets.py` 58/58、`test_naval_gun_reset.py` 176/176；全量对比见第 6 段
- [x] 回归测试在旧代码上失败：新功能（起落架类/资源在基线不存在，测试在基线上直接失败）；`test_vs_wheel_sim.py` 新增"无座椅驾驶残留"在基线 `StandardWheelBlockEntity` 上失败
- [x] 无吞异常：`VsWheelInducer` 沿用 `logOnce` 打印；新增静态状态：无（总线挂在船的非持久 attachment 上）
- [x] 协议 / 存档键 / 注册 ID：协议未改；新增 NBT 键 `WheelAccel`/`GearPos`/`GearDoor`；新增注册 4 个 ID，旧 ID 不变
- [x] 与整合线冲突文件：本分支从整合线头开出，快进合入
- [x] 不违反 VS 车轮不变量（静态检查见 `test_vs_wheel_sim.py` wiring 行）

## 6 结果
- 提交：`feat/landing-gear`（`441003b6` 实现、`0c1dd09f` 编译证据、本条结果提交），快进合入 `integrate-20261014`。
- 编译通过：新/改 MC、Create、GeckoLib、VS 类真实依赖 javac 通过（附录 C）；`RadarAddonMod`/`ClientSetup` 注册行与整包 `reobfJar --offline`（含 sealCores）**未跑**（本环境无 `libs/`），交 Grok。
- 测试通过：`test_landing_gear_sim.py` 164/164；`test_vs_wheel_sim.py` 116/116（VW-0 物理门槛未放宽，驾驶场景改为 Create 驱动/红石刹车）；`test_landing_gear_assets.py` 58/58；`test_naval_gun_reset.py` 176/176；`art/landing_gear/build.py --check` OK（不同 PYTHONHASHSEED 一致）。
- 全量 `tools/ai/test_*.py`：基线 `54c3998a` 177 过 / 69 失败 → 本分支 181 过 / 67 失败（+2 新测试；`test_missile_tuning`、`test_observer_replay_pose` 由失败转通过，属环境因素：后者需要 Gradle 缓存里的 JOML，编译工程顺带下载了）；**无新增失败**。69 个基线失败多为 Windows JDK 路径/本机库缺失，与本卡无关。
- 3D 演示：`art/landing_gear/preview/index.html`，Playwright（SwiftShader）打开无控制台错误，模型/收放/转向/回放截图核对。
- 游戏：**运行待验**（第 4 段 G1–G6）。未部署（用户指定）。

## 7 风险与未知
- GeckoLib 运行时坐标约定（x 镜像、facing 旋转）没有游戏验证：模型左右对称、舱门方向按铰点符号取，已把风险压到"前后折叠方向"一处（G2）。
- 起落架在 VS 船上的方块实体渲染依赖 VS 对船上 BER 的支持（旋翼已在船上渲染，推断可用）。
- 应力按"船质量 / 轮子数"估质量份额，未按真实静载分配；重机多轮时偏保守。
- `sendData()` 动画同步：每只起落架移动中最多 10 次/秒方块实体更新包，大机队可能偏多（待实测）。
- 收起时舱外的相邻一格必须是不透明方块，否则折叠中/收起后能看到轮子（README 已写）。

## 8 审查结论
（审查者填）

## 9 返修 R1：动画穿模 / 零件没连上 / 瞬移（用户 10-26："动画有bug 一堆穿模和没链接和瞬移等等常识问题 需要返修"）

### 9.1 怎么查的（不靠目测）
新增 `art/landing_gear/animcheck.py`：用同一份几何与姿态公式，按游戏时序 60 帧/秒连续播放（含收到一半反向、着陆冲击、滑行满舵），
另把 6 段物理回放逐帧带入：
- 穿模：每 1 tick 一帧，所有立方体转成有向包围盒做分离轴测试，穿入 > 0.05 px 且不在"真实机构本来就套在一起"白名单
  （活塞杆进外筒、耳轴进铰座、杆进作动筒、扭力臂两节、转向套…；舱体只放行铰座/作动筒支座/舱门边框三处）→ 记一条；
- 没连上：14 组必须一直接着的关节（扭力臂上下铰点、杆与筒、作动筒两端、机轮与轴、舱门与门框…）逐帧核对接触；
- 瞬移：逐帧最大顶点位移 ≤ 最快真实动作（着陆压缩 5 m/s ≈ 1.4 px/帧；滚转另计）。
基线（返修前几何，同一检查器）：**57 对穿模、2 处脱开（作动筒杆脱出筒身 1.9 px、扭力臂下铰点无接耳 0.4 px）、11 帧瞬移（最大 1.75 px/帧）**。

### 9.2 根因与修法
| 问题 | 根因 | 修法 |
|---|---|---|
| 舱门压着支柱/轮子 | 放下后舱门关上，但支柱穿过门、机轮静载时就顶进舱底 | 放下后舱门**保持打开**（`GearSequencer`），收起后才关；开口改全长、加宽到机轮外侧 |
| 前轮转向扫到舱门/扭力臂扫门 | 下翻门挂在转向轮扫过的范围里 | 前轮舱门改**向上内翻 90° 贴侧墙**；主轮保持向下外翻 95° |
| 收起后轮子穿出机身第二格 | 支柱全长折叠，轮子伸进第二格 | 收放时支柱**缩短 6 px**（真实起落架收起缩短油气柱），只占相邻一格 |
| 作动筒杆脱出筒身 | 原接点在支柱中段，伸缩比 2.1，两节筒不可能做到 | 改为耳轴上朝收起方向的**杠杆** + 舱顶铰点（数值搜索：全程离支柱 ≥2 px、伸缩比 1.4），杆最长时仍插入 0.6 px |
| 扭力臂没接上/压缩时扫到筒底 | 下铰点悬空；上铰点在筒外；大压缩时轮轴座顶到筒底 | 上下铰点都加接耳；外筒下端按"最大显示压缩时轮轴座碰不到筒底环"逐种计算；显示压缩封顶 50% 行程（着陆峰值 46%） |
| 轮子刮外筒/刹车盘刮筒底环 | 双轮间距太窄 | 主轮外移到 x 2.6–5.0、筒底环收到 ±2.0；前轮外移到 2.6–4.4 |
| 尾轮在方块里、叉冠顶外筒 | 行程 0.8 m 时静载轮心就在方块里 | 尾轮行程 0.8 → **1.1 m**（物理同步改；后三点式测试仍全过），外筒挪到舱内上部，顶部安装环 |
| 前轮收起时带着转角 | 没有回中 | 放下最后 10% 以外前轮**回中**（真飞机的回中凸轮） |
| 离地/收放开始一帧弹回（瞬移） | 显示压缩用每 tick 走一半，离地 6 px 一下弹回；预览里收放开始压缩直接归零 | 显示减震伸长限速 1.5 m/s、压缩限速 5 m/s（Java 客户端、Python、网页同式） |
| 客户端收同步包硬跳（瞬移） | 收到服务端状态差 0.05 就直接覆盖 | 首包采用，之后每包只纠偏 30%，差 >0.25 才对齐（`GearSequencer.correctToward`） |
| 收放途中物理与画面对不上 | 物理按"沿竖直缩回"算，画面按转动折叠画 | 物理改用画面同一几何：支柱方向 = 折叠角、长度 = 行程 − 缩短量，斜支柱只按轴向分量（cos α）顶住 |

### 9.3 验证
- `animcheck.py`：时序 3 种 × 990 帧 + 6 段回放（前/主各一）**0 穿模、0 脱开、0 瞬移**；最大单帧位移 0.72 px（限 1.4）；回放最大为限值的 65%。
- `test_landing_gear_assets.py` 64/64（已把 animcheck 并入）：含 **Java `LandingGearPose` 与 Python 姿态逐值一致**（216 组、|Δ|<1e-9）、收放途中画面轮心 = 物理折叠几何、收起后轮子只占相邻一格、扭力臂/作动筒端点误差 <1e-6 px、舱门开向。
- `test_landing_gear_sim.py` 166/166（新增：放下后舱门保持开、客户端纠偏）；`test_vs_wheel_sim.py` 116/116。
- 编译：临时 ForgeGradle 工程 javac 通过（同附录 C 方法）。
- GeckoLib 4.7 字节码再核对：烘焙时骨骼铰点 x、X/Y 转角取反（dneg），与导出约定一致。
- 游戏：**运行待验**；第 4 段 G2 的"舱门方向"更新为：主轮门向下外翻、前轮门向上内翻贴侧墙；放下后门保持开。

## 10 追加 R2：半砖平收起落架 `landing_gear_flat`（用户 10-26："半砖大小……不是简单的 90 度收起 还要水平旋转 90 放平"）
- 方块下半砖（`Block.box(0,0,0,16,8,16)`），挂点 y = 0.25 格（`WheelKind.FLAT_GEAR`：轮半径 0.3、行程 0.8、不转向、可刹、收放 2.6 s）。
- 动画：向后折 90° 的同时下半支柱绕自身轴转 90°（`twist` 骨骼），收起后两轮轴竖直、机轮平躺在相邻一格的半砖厚度里；舱门同主轮向下外翻 95°。
- 物理：同一几何（折叠角，不缩短），途中触地按轴向分量顶起。仿真 `flat*`：静载 30%、3.0 / 4.5 m/s 下沉峰值 **2.73 / 3.86 倍机重**（行程只有 0.8 m，比主起落架硬；不擦地、不弹起）、中途触地继续放下。
- 检查：animcheck 0 问题；资产测试核对收起后机轮平躺于半砖内、轴竖直、只占相邻一格。游戏：**运行待验**。

## 11 追加 R3：支柱加长 0–3 格（用户 10-26："飞机起落轮……大概能撑起来 1~3 格高"）
- 前/主/半砖平收都能加长（`LandingGearPose.extendable`；R4b 用户："这个起落架也得有支柱加长的功能"——半砖平收也加）；尾轮固定。空手右键（不潜行）循环 0 → 1 → 2 → 3 格，液压 0.5 格/s（`WheelTuning.STRUT_EXT_MAX/SPEED`）；NBT 新键 `StrutExt`（目标整数）/`StrutExtNow`（当前 m），旧存档缺键 = 0。
- 物理：油气柱整体沿支柱方向外移 extension（`WheelVehicleSolver`：root = anchor + strut·extension），减震行程与自动标定不变；地面采样深度 = 行程 + extension。
- 画面：`ext` 撑杆管（16 px/格，按格数沿 Y 缩放）+ `lower` 骨骼整体下移 16 px/格；Java/Python/网页三处同式，资产测试逐值核对（4×6×4×3×3 组）并核对轮心 = 挂点 − (ext + 行程 − 压缩)，收放途中亦然。
- 收起（R3b，用户："就算加长到 3 格也最好收纳总模型不要超过两格"）：`StrutExtender` 规定放下锁定才伸长；要收起先按 `STRUT_STOW_SPEED` 1.5 格/s 缩回 0，缩完才开门折叠（`holdDown`），放下锁定后再按 0.5 格/s 伸回——收好永远只占本格 + 相邻一格。服务端、客户端动画、仿真、演示页同一规则；`animcheck.stow_check` 核对加长 0/1/3 格收起后除扭力臂膝部（朝上探 ≤1.5 px 进上方机身块）外全在两格内。
- 加粗（R3b，用户："液压和杆子……太单薄"）：撑杆 5.2 px 方管 + 四面加强筋 + 上下法兰（铰点在耳轴下 2.2 px，避开铰座）；油气外筒前 3.8 / 主 4.4 px、活塞杆 2.7 / 3.0 px，机轮外移（前 ±4.0、主 ±4.3）让位，扭力臂平面外移到 2.9 / 3.0 px。
- 代价：重心升高 → **主轮半轮距要 ≥ 重心离地高**。仿真对照：4 m 轮距 + 加长 2 格偏航 8° 侧风接地侧倾 9.4° 并抬起一侧主轮；8 m 轮距侧倾 1.5°、不抬轮。
- 仿真 `ext*`/`jack`（20 t，加长 2 格，8 m 轮距）：静载 30%、机身离地 2.8 m；3.0 / 4.5 m/s 着陆峰值 1.95 / 2.76 倍机重（同未加长）、不弹不擦；侧风航向差 0.44°；滑行满舵侧倾 0.2°。停在地上 0 → 3 格：平稳升高 2.92 m，上升 ≤0.50 m/s，收回下降 ≤0.56 m/s，轮子不离地。`extstow`：加长 3 格空中收起 5.6 s 收好、折叠时加长恒为 0，放下后 9.6 s 重新伸到 3 格。
- 游戏：**运行待验**（加长时视觉/物理一致、收起占位、窄轮距侧翻提示）。

## 12 追加 R4：机载雷达 HUD 收放起落架键（用户 10-26："收起和放下的键位单独开一个……使用我们 mod 的机载雷达 HUD 的时候可以按下键位放下收起起落架"）
- 键 `HUD_GEAR` 默认 `'`（全模组唯一）；HUD 按钮栏 ULK 左边 GR 钮（DN 放好 / UP 收好 / 收放中闪 v ^；本机没有可收放起落架或 HUD 太窄时不画，按键照样用）。吊舱/潜望镜/炮镜视角下吞键。
- 发包：复用 `SetAirborneModePacket` 新码 9 = `GEAR`（不新增包），走原有雷达控制台访问校验；服务端 `HudGearLever` 切换雷达所在船 `VsWheelInducer` 的 HUD 手柄，与红石"收起"取或，地面防收锁不变（承重时提示"离地后才收"）。主协议 368 → **369**（`test_airborne_iff` 的 `== 368` 改成 `>= 368`）。
- 手柄在 VS 附件上不存盘：重进世界回到"放下"。客户端状态来自已加载起落架（`LandingGearClientIndex`，同船 = 雷达 128 格内）。
- 改到的他卡共享文件：`KeyBindings`、`HeadTrackRenderer`（tickRadarKeys / 吞键分支各加一行）、`HudRadarScope`（GR 钮 + 点击）、`SetAirborneModePacket`、`RadarAddonNetwork`（协议号）、`test_airborne_iff.py`。
- 验证：`test_landing_gear_hud.py` 20/20（源码契约）；改动文件对整套源码 + Forge/Create/VS 类路径 javac 0 错（缺 CBC 等库的无关文件报错已排除，注入错误能被抓到）；游戏 **运行待验**（双端同 jar，协议 369）。
- R4b 半砖平收加长：`ext` 撑杆 4.2 px + 加强筋/法兰，铰点在耳轴下 1.2 px（铰座下沿），新 `lower` 骨骼（父 leg，子 twist）整体下移；同样先缩回再折叠，收好仍只占后方一格半砖。仿真 `flatextrest`（加长 2 格机身离地 2.6 m、静载 30%）、`flatextland45`（3.86 g，同未加长，不弹不擦）、`flatjack`（0 → 3 格升高 2.96 m，≤0.50 m/s）；animcheck 0 问题。

## 13 追加 R5：HUD 刹车键（用户 10-26："起落架还要加一个刹车键 但怎么实现刹车由你来想"）
- 键 `HUD_BRAKE` 默认 `` ` ``（全模组唯一）：按住 = 满刹。停机刹车：10-27 用户要求单独一个键 `HUD_PARK_BRAKE` 默认 `=`（按一下锁、再按松，或点钮），双击已取消。HUD GR 左边 BRK 钮（亮 = 刹车中，PRK = 停机刹车；点一下切停机刹车）。
- 防卡死：按住时客户端立刻发、每 10 tick 续一次，服务端 `VsWheelInducer` 刹车租约 20 tick 没续就松开；松开键发一次松开；进吊舱等镜头视角时松开。与红石刹车取大；只作用于可刹的轮子（前轮、尾轮不刹，原规则）；低速 + 刹车 ≥0.5 的驻车锚点照旧，所以停机刹车能停住。
- 复用 `SetAirborneModePacket` 码 10 = `BRAKE`（float>0.5 按住）、11 = `PARK`；主协议 369 → **370**。停机刹车不存盘（同手柄）。
- 验证：`test_landing_gear_hud.py` 28/28；改动文件 javac 0 错；刹车物理已有 `brake`/`rest_*` 仿真；游戏 **运行待验**。

## 14 追加 R6：重型起落架（用户 10-26："接下来做那种重型起落架 比如 su34 的双轮起落架和 C17 的那种一排好几个小轮子的侧边起落架"）
- 新 ID `landing_gear_tandem`、`landing_gear_pod`（方块 + 物品，同用 BE `landing_gear`；naval 白名单已列）；`WheelKind.TANDEM_GEAR` / `POD_GEAR`。
- 串列（苏-34 式）：粗支柱 + 转向架（`bogie` 骨骼），向前收，转向架反转（`bogieRotX = −legRotX`）全程水平；可加长（同样先缩回）。尺寸与短舱见 14.1（R6b 已改为 2×2、2 格短舱）。
- 侧边多轮（C-17 式）：r 0.26 / 行程 1.0，横梁 3 排 × 2 轮；收起 = 整套沿竖直导轨上升 17.5 px（`POD_LIFT_PX`，物理按同量缩短接地行程），减震压缩也是整套上升（无可见活塞）；挂点在方块下 1/4（`anchorY 0.25`）使静载轮底与前起落架同高；3 格长侧面整流罩（本格 + 前后各 1）；不加长（低矮整流罩设计）。收起时导轨立柱顶从舱顶孔探进上一格机身约 3 px（被不透明方块遮住）。
- `LandingGearPose`：`shrinkPx`（前/主 6、串列 2、侧边 17.5）、`lifts`、`bogieRotX`；Java/Python/网页同式，parity 6×6×4×3×3 组。渲染器加 `bogie` 与 `wheel_1..6`；渲染剔除框放大（加长 + 长短舱）。物品图标重型缩一半（Java 方块模型 −16..32）。
- 仿真 `su34*`（40 t）/`c17*`（120 t，4 个侧边多轮）：静载 30%、俯仰 0° / 0.3°；4.5 m/s 峰值 2.71 / 3.27 g；60 m/s 满刹 282 / 295 m（≈0.65 g，同 20 t 基准）；侧风侧倾 2.8° / 1.1°；途中触地继续放下。animcheck 0 问题；收好全在各自短舱内。
- 游戏：**运行待验**（朝向、短舱与相邻方块、刹车）。

### 14.1 返修 R6b（用户 10-27："两个新轮子都有穿模问题……重型双轮收舱是 4 格长需要缩短到 2 格……轮子的连接轴是穿模重灾区"）
- 根因：animcheck 允许"轮子 × 转向架 / 横梁"整体接触，串列纵梁从轮胎正中穿过、侧边多轮中间轮轴穿过导轨套都被放过。现在轮轴单独标 part `axle`，轮子只许碰自己的轴；六种起落架全部重查（旧四种 0 问题，尾轮叉腿外移避开轮毂盖）。
- 串列（R6c，用户 10-27："还不如上一个 重型双轮是 su34 那种 只有 2 个轮子"——一度改成的 2×2 撤回）：**两个轮子前后串列**、居中（x 0 = 物理接地线），**支柱在轮子一侧**（`strut_x` −4.5 px）；转向架 = 铰座下的横销 + 轮子内侧的侧梁 + 往外伸的短轮轴，轮毂盖只在外侧。收起时转向架与支柱平行，两个轮子躺在支柱旁边（x 错开，不压支柱），进**前一格**（短舱 2 格：本格 + 前 1）。轮子 r 0.28 / 行程 1.4（静载轮底与前起落架同高；2 格里放不下最初的 r 0.35）。先缩后折（`TANDEM_SHRINK_LEAD` 0.6：折叠前 60% 内缩完 10.8 px），转向架不向前甩出短舱；铰点 / 物理挂点前移 1.2 px（`WheelKind.anchorFwd`），后轮压缩时不顶后端墙。两侧起落架外形相同（支柱都在轮子左侧）。
- 侧边多轮：导轨套只留前后两条导轨（中间轮轴从中间升过去），三排轮距拉开到 10 px（轮间有缝），轴端收进轮毂盖。
- 仿真 `su34*` 指标基本不变（4.5 m/s 峰值 2.67 g、压缩 44.5%）；animcheck 0 问题；收好全在 2 格内（加长 0/1/3）。

---
## 附录 A 玩家操作说明
- **装法**：飞机机身最下面一层放起落架方块，放置时面朝机头；前轮在前方（建议 4–8 格），两只主轮在重心稍后左右对称；前轮前方一格、主轮后方一格放不透明机身块（收起后轮子藏在那里）。后三点式：两只主轮在重心前、尾轮在机尾。
- **HUD 收放**：坐在机载雷达 HUD 里按 `'`（键位设置可改）或点按钮栏 GR：本机全部起落架一起收/放；机轮着地时不收，离地后自动收。与红石"收起"任一为收就收。
- **HUD 刹车**：按住 `` ` `` 刹车；连按两下锁停机刹车（HUD 显示 PRK），再连按两下或点 BRK 钮解除。
- **红石**（以机头为前；全船任一起落架/车轮收到即全船生效）：前面 = 收起起落架（有信号收起，没信号放下；着地承重时无效）；后面 = 刹车（强度 1–15 = 刹车力度）；左面 / 右面 = 前轮左 / 右转（强度 = 打舵量，前起落架低速最大 60°，速度越快越小）。
- **机械动力（可选）**：顶面接竖轴。转速正 = 前进，负 = 后退；大小 = 目标地速（起落架 256 RPM ≈ 12 m/s，标准车轮 256 RPM ≈ 20 m/s）；应力 = 分到的质量 × 加速度 × 轮半径，过载就不驱动。没接或停转 = 自由滚动（飞机靠自己的推力滑跑）。
- **加速度**：空手潜行右键方块循环 0.5 → 1 → 2 → 3 → 4 → 6 m/s²（默认 2），动作栏提示；戴工程师护目镜看当前值。
- **支柱加长（前/主/半砖平收）**：空手右键循环 0 → 1 → 2 → 3 格（液压慢慢伸缩，停在地上会把飞机平稳顶起/放低）；护目镜显示目标/当前。收起时先自动缩回再折叠（多约 2 s），收好只占相邻一格；加长越多，两主轮间距要越宽（半轮距 ≥ 重心离地高度），否则侧风接地会侧翻。
- **重型串列双轮**（苏-34 式，两轮前后串列，支柱在轮子一侧）：面朝机头放；它**前方 1 格**留空（模型自带 2 格短舱）；向前收。可加长。
- **重型侧边多轮**（C-17 式，机身两侧各放 1–2 个）：前后各留 1 格空（自带 3 格长整流罩）；整套竖直升起收进去。不能加长。
- **半砖平收起落架**：装在薄翼（下半砖）下，向后折 + 转 90° 放平，收进后方一格半砖里；不转向，红石同主轮。
- **标准车轮**：同一规则（顶面接轴驱动、后面刹车、左右面转向，前 40% 轴距的轮子转向）；不再有座椅 WASD。

## 附录 B 离线仿真摘要（20 t；2 t / 120 t 相同）
| 场景 | 结果 |
|---|---|
| 静置 | 主轮压缩 30.0%、前轮 30.2%、前轮分载 14.3%、俯仰 −0.27° |
| 着陆 1.5 / 3.0 / 4.5 m/s | 峰值 1.08 / 1.96 / 2.76 倍机重；支柱 21 / 35 / 46%；上抛 0.10 / 0.26 / 0.39 m/s；主轮不离地 |
| 满刹 | 126 m（40 m/s）；点头 2.5°；前轮 1.6 倍静载 |
| 起飞 | 13.9 s、46 m/s 离地，不再触地、不跑偏 |
| 偏航 8° 侧风 | 侧倾 2.5°、8 s 后航向差 0.44°、偏出 11.4 m、侧力 = μ×法向 |
| 中途触地 / 重新触地 | 上抛 0.39 / 0.47 m/s；自动放下到锁定 |
| 滑行转向 | 5 m/s 满舵 8 s 转 240°、侧倾 0.5°；25 m/s 前轮角 1.9° |
| 后三点式 | 三点着陆峰值 1.4 g；刹车 0.5 机头下俯 1.5°；偏航 5° 侧倾 1.6° |

## 附录 C 编译证据
- 临时 ForgeGradle 6.0.54 工程（Forge 1.20.1-47.2.0、official 映射、JDK 17.0.21）：Create 0.5.1.j（+ 自带 Flywheel 0.6.11-13 / Registrate）、GeckoLib forge 4.7、VS `valkyrienskies-120-forge:2.3.0-beta.10` + core `1.1.0+cf6990a85d`，全部 `fg.deobf`。
- 编译对象：`vehicle/wheel/*.java`（全部）、`vs2/VsWheelInducer.java`、`client/LandingGearRenderer.java`、`client/LandingGearGeoModel.java` 原样复制；`RadarAddonMod`（只留两个 BE 字段）、`VsPhysics`、`VS2ReflectionHelper`、`ReflectCache` 用同签名桩。
- 结果：`gradle compileJava --offline` → BUILD SUCCESSFUL；仅 2 条 GeckoLib `getModelResource/getTextureResource` removal 警告（与现有 `EngineTelegraphGeoRenderer` 相同）。`RadarAddonMod.java`、`ClientSetup.java` 的新增注册行未在此编译（整包 `reobfJar` 交 Grok）。
- GeckoLib 4.7 `GeoBlockRenderer.rotateBlock`（javap）：NORTH 不转、SOUTH 180、WEST 90、EAST 270（绕 Y）→ 模型 −Z = FACING，与本卡约定一致。
