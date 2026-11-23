# LIMB-PHYS：触手抓船改为 VS 原生双刚体约束（路径 A 小样）

- 状态：小样已跑，路径 A 当前实现无物理效果（见 §5），待查约束坐标系/单位或转路径 B（整合会话 11-23：卡与小样各报一次，Fable 审物理高风险部分后再往下）
- 来源：用户 11-23「修 要做」；[评审](../reviews/2026-11-23-limb-ik2-review-and-vs-grab-next-steps.md) §4
- 执行：Claude（session_01AcTM7SGcCL7iRyVM2SJnE9）｜审查：Fable（物理线程、力与守恒、生命周期）
- 基线：`integrate-20261014`@32a5f746 ｜分支：`feat/limb-phys`（小样）
- 部署：本卡不部署
- 不许碰：limb_drive 协议 7、NBT、Registry；腿/步行机的 `VsFootInducer` 脚掌力；旧 HANG 路径（保留为默认，可回退）
- VS 物理只走 `VsPhysics`；只读已加载区块

## 1 目标与玩家可见结果
触手抓住另一条船后，被抓船紧跟爪子走（抓取点不再落后、不再“橡皮筋”），抓的一方受到等大反作用（轻船被拽、重船拽动抓取者）。实验开关，默认关；关时与现在完全一样。

## 2 已证事实
- 现状（评审 §4，已核对 `limb/LimbTentacle#publishShipHold`、`vs2/VsFootInducer#stepAnchors`、`limb/LimbTentacleAnchor#force`）：主线程把爪子世界点当作锚点发布（HANG，单向拉、0.2 格松弛），目标船物理线程按弹簧阻尼追它；阻尼只用目标船抓取点速度，抓取者不受显式反作用。
- VS 2.3.0-beta.10（`valkyrienskies-120-2.3.0-beta.10.jar` javap）：`ServerShipWorldCore.createNewConstraint(VSConstraint): Integer`、`updateConstraint(int, VSConstraint): boolean`、`removeConstraint(int): boolean`；`VSAttachmentConstraint(long shipId0, long shipId1, double compliance, Vector3dc localPos0, Vector3dc localPos1, double maxForce, double fixedDistance)`，另有 `VSPosDampingConstraint`、`VSRotDampingConstraint`、`VSFixedOrientationConstraint`、`VSRopeConstraint` 等。本仓库目前未用任何 VS 约束。
- 待实验（不当事实）：`updateConstraint` 每 tick 改 `localPos0` 是否被物理线程平滑接受（还是重建、跳变）；约束对静止地面（非船）一端的 id；`maxForce` 的单位与断裂行为；大质量比下的稳定性。

## 3 设计（小样，路径 A）
- `vs2/VsPhysics`：新增 `grabJoin(level, shipA, shipB, localA, localB, compliance, maxForce, slack)`→id、`grabMove(level, id, localA, localB)`、`grabDrop(level, id)`；内部 `createNewConstraint(new VSAttachmentConstraint(...))`/`updateConstraint`/`removeConstraint`，服务端线程调用；失败返回 -1 / false 并记一次日志。`VsPhysics` 外不出现 VS 约束类型。
- `limb/LimbTentacleJoin`（顶层类，服务端）：一条触手对一条被抓船的约束：建立（TASK_SHIPHOLD 起）、每 tick 更新爪端锚点（抓取者船体 shipyard 坐标里的爪子握点）、释放 / 任务换 / 任一船消失 / 区块卸载 / 世界关闭时删除；id 不存盘（重进世界后由抓取逻辑重建或松开）。
- 接线：`LimbTentacle.publishShipHold` 在开关 `-Dradaraddon.limbPhys=join`（小样阶段只用 JVM 参数；定型后再进 `radaraddon-limb.toml`）时改走 `LimbTentacleJoin`，不发 HANG；`maxForce` 取现 HANG 的上限换算、`slack` 用现 0.2 格；多触手抓同一船各自一个约束。
- 线程：只在服务端主线程建/改/删约束；物理线程由 VS 自己解。主线程不读物理线程状态。

## 4 验收（小样阶段）
1. 容器真 VS（测试台场景 V 变体）：抓轻船举起、抓重船、拖动中急停 / 反向；每 tick 记爪端世界点与被抓点世界点距离（P50/P95/max）、两船速度；旧 HANG 与 join 同场景对照。
2. 释放后约束数归零（日志计数）；松开、拆触手、删船各一次。
3. 无 NaN / 船体飞走 / 穿模；物理线程无异常日志。
4. 记 TPS 与集成服 tick；P 场景帧数不回退。
不做：多人、低 TPS、8 触手压力（PHYS-3）。

## 5 结果（容器真 VS，场景 V，ik2，单人；运行已验·容器）
- 代码：`VsPhysics#grabJoin/grabMove/grabDrop`（反射，与 VsPhysics 其他 VS 调用同风格）、`limb/LimbTentacleJoin`（每 tick 续期，超 2 tick 未续自动删除；停服全删）、`LimbTentacle#publishShipHold` 开关分支（在抬船分支之前，开时不发 HANG）；`-Dradaraddon.limbGapTrace=true` 逐 tick 记爪端与被抓点距离。
- 约束创建一次、之后每 tick `updateConstraint` 都返回 true，无异常日志；释放后删除（计数 made 4 / removed 3 / alive 1 → 场景结束清零）。
- **但没有物理效果**：抬轻船时爪子升到 -49、被抓点留在 -57.6（距离 9 格）；重船拖拽时步行机位移 0.02（旧 HANG 4.22）。V 场景 join 24/29（5 项抬船/拖拽失败），旧 HANG 29/29。
- 距离统计（含砸、刺等阶段）：HANG P50 1.26 / P95 14.05 / max 30.3 格；join P50 0.08 / P95 12.85 / max 14.9——P50 小只是因为两点都没动，不能当改进。
- 已排除：创建失败、更新被拒、生命周期泄漏。未排除（下一步）：`localPos` 应取的坐标系（shipyard 绝对坐标 / 相对质心 / 相对 positionInShip）、`maxForce` 单位、约束是否需要两船都非静态或额外激活；用两条空船做最小实验（不挂触手）先把约束本身跑通，不通则转路径 B。

## 6 风险（交 Fable 审）
- 每 tick `updateConstraint` 改锚点：物理线程可能在两次更新之间把锚点当静止 → 仍有 1 tick 级滞后；若 API 不支持平滑移动锚点，转路径 B（评审 §4）。
- 硬约束 + 大质量比：抓重船时抓取者被猛拽、可能翻覆；需 `compliance`/`maxForce` 限幅和断裂（超力自动松开）。
- 约束与旧 HANG 同时生效会双重受力：开关互斥，切换时先删后建。
- 生命周期泄漏：任何未删的约束会永久连两船；须在所有退出路径删除并计数。

## 8 审查结论（Fable，2026-11-23，@28e6bc9a；只审物理高风险，读卡 + 对 `valkyrienskies-120-2.3.0-beta.10.jar` 做 javap，没跑测试）
**结论：修后开工。** 路径 A 的接口确实存在，方向可行；下面"必改"写进第 3 / 4 段后再接线，小样本身可以继续做。

**已核实（javap，是事实）**
- `VSAttachmentConstraint(long, long, double compliance, Vector3dc, Vector3dc, double maxForce, double fixedDistance)`、`createNewConstraint → Integer`、`updateConstraint(int, …) → boolean`、`removeConstraint(int) → boolean` 与卡一致。
- `createNewConstraint` 先查两条船 `isShipLoaded`，任一不在就**返回 null**（不是抛异常）；`updateConstraint` 同样查两条船，不在就返回 false。
- `ShipObjectServerWorld` 把建 / 改 / 删分别记进 `constraintsCreatedThisTick / UpdatedThisTick / DeletedThisTick`，随游戏帧交给物理线程。也就是说这三个调用只是登记，**下一个游戏帧才生效**，调用方必须在服务端主线程。
- `deleteShip(ServerShip)` 的字节码里**没有任何约束处理**。船被删时它身上的约束不会自动清。
- 地面刚体 id 取 `getDimensionToGroundBodyIdImmutable()`（卡第 2 段的"待实验"之一，可直接用）。

**必改**
1. 线程：`grabJoin / grabMove / grabDrop` 入口断言在服务端主线程（`level.getServer().isSameThread()`），不在就 WARN 一次并返回失败。不许从 `VsFootInducer` 之类的物理线程回调里调。
2. 空值：`grabJoin` 处理 `Integer` 为 null（→ -1）。`grabMove` 返回 false 时 `LimbTentacleJoin` 当作约束已失效：`grabDrop` 后清本地 id，下一 tick 按抓取逻辑重建或松开。不能拿着旧 id 继续每 tick 更新。
3. 删船 / 卸载：因为 `deleteShip` 不清约束，`LimbTentacleJoin` 每 tick 先确认两条船都还是已加载的 `ServerShip`，任一不是就**先 `grabDrop` 再清 id**；触手所在方块被拆、炮塔 / 机体被回收（recycle / 封存 / 船坞收船）这几条本模组自己的删船路径，要在删船**之前**调 `grabDrop`。验收 2 加"抓着的时候用本模组的回收删掉被抓船 / 抓取船各一次，约束数归零、无物理线程异常"。
4. 泄漏兜底：`VsPhysics` 内部留一张 `id → (shipA, shipB, 建立 tick)` 表，只在主线程读写；`ServerStoppingEvent` 和维度卸载时全部 `removeConstraint` 并清表；`LimbTentacleJoin` 超过 40 tick 没有 `grabMove` 的 id 由表自动删（照 P5 配重"2 秒不续就失效"的做法）。验收 2 的"约束数归零"读这张表。
5. 重启：id 不存盘是对的，但要**实测 VS 自己存不存约束**——抓着的时候保存退出再进，两船是否还连着。连着就必须在进世界时清掉（否则是永久连体）；不连就写进第 5 段作为事实。这条没验完不许把开关放进配置文件。
6. 限幅与断开（防爆飞）：
   - `compliance` 不许为 0（刚性约束 + 大质量比最容易炸）。起步用 1e-6 量级，小样里扫 1e-7 / 1e-6 / 1e-5 记录间距和抖动后定。
   - `maxForce` 不照搬 HANG 上限，按**较轻那条船**算：`min(HANG 上限, 轻船质量 × 30 m/s²)`，质量从 `VsPhysics` 读。单位和超限后是"限力"还是"断开"属于待实验，小样必须给出结论。
   - 自己做断开，不依赖 VS：爪端世界点与被抓点世界点的距离连续 10 tick 超过 `slack + 1.5` 格，或任一船线速度 > 60 m/s、角速度 > 6 rad/s，就 `grabDrop` 并让触手进入松开状态，日志一行。
   - 建立约束那一刻 `fixedDistance` 取**当时的实际距离**（再在 10 tick 内收紧到 `slack`），不许一上来就设 0.2——两点相距几格时硬收会瞬间给出巨大冲量。
7. 每 tick 改锚点：允许，但加两条——位移小于 0.01 格不发更新；单 tick 锚点位移限 0.5 格（爪子瞬移 / 任务切换时分多 tick 走到位）。锚点是抓取船船体坐标，船自己的运动由物理线程带着走，所以滞后只来自"手臂相对船体的运动"，1 个游戏帧，可接受；验收 1 的 P95 就量这个。
8. 与 HANG / 支撑力并存：开关互斥要落到代码结构上——同一对（触手，被抓船）在一个 tick 里只能有 HANG 锚点**或**约束之一；切换顺序"先停发 HANG、等它 2 秒失效或显式清除、再建约束"，反向同理。步行机脚掌力 `VsFootInducer` 不动，但**被抓船如果自己带脚 / 轮控制器**，小样阶段直接拒绝用约束、退回 HANG（两套都在往同一刚体上加力，谁也没验过）。
9. 自抓：`shipA == shipB`（触手抓到自己船）必须拒绝建约束。抓地面方块不在本卡范围，保持旧路径。

**不要求改、记录在案**
- 约束只管一个点的距离，被抓船仍会绕抓取点自由转。若观感上需要"握住不转"，是另一个约束（`VSFixedOrientationConstraint` / 旋转阻尼），另开题，不在小样里顺手加。
- 多触手抓同一船：各一个约束可以，但等效刚度叠加，第 6 条的 `maxForce` 要按触手数平分。
- 开销：每 tick 每条触手一次 `updateConstraint` 是 O(1) 的登记，量级不构成问题；压力留给 PHYS-3。

## 9 最小约束实验（容器真 VS，测试台场景 C：两条 3×2×3 铁船各 141 t，地面上相距 9 格，约束连两船顶面中心；运行已验·容器，单人）
| 试验 | 结果 |
|---|---|
| 两端用船坞绝对坐标，compliance 1e-6，maxForce 1e9，长度 1 | 4 s 内距离 9.000 不变（无效） |
| 两端相对 positionInShip | 坐标系错（初始距离按 0 处理） |
| 绝对坐标，compliance 1e-10，maxForce 1e12 | 拉到 1.000，但船被甩飞（一对升到 y 448） |
| compliance × maxForce 网格（1e-10…1e-7 × 1e6…1e8） | 1e-9：各力上限都能拉到约 1.0，峰速约 20 m/s（9 格硬收）；1e-8 及更软：2.5 s 内基本不动；1e-10 + 高力：甩飞 |
| 建好后每 tick `updateConstraint` 同值 | 照常拉到 0.99（同值更新无害） |
| 先建松（长度 9），每 tick update 成长度 1 | **无效**，距离一直 9.000 |
| 先建松，每 tick update 把一端锚点抬 8 格 | **无效** |
| 每 tick `removeConstraint` + `createNewConstraint` 移锚点 | **有效**（两船随新锚点动） |

结论（事实）：
1. 坐标系 = 船坞绝对坐标（与 `pointToLocal` / `shipLocal` 一致）。
2. **`updateConstraint` 返回 true，但物理端不采用新的端点与长度**（VS 2.3.0-beta.10）。小样之前“抬船不跟”的原因就在这里：约束停在第一次建立的位置。
3. compliance 对 1e5 kg 量级的船应在 1e-9 左右；§8 第 6 条“起步 1e-6”太软，等于没有约束。合适值应随质量变（初估 compliance × 质量 ≈ 1e-4，待更多质量点）。
4. 移动锚点只能“删旧建新”。小样已改为爪端移动 ≥ 0.01 格才重建：场景 V 抬轻船升 19.65（旧 HANG 10.65，疑似过冲），但其后各项连锁失败（13 项）——正是 §8 第 6 条的限幅、长度从实际距离渐收、断开条件还没做。

待定（交 Fable / 整合会话）：每 tick 删建约束（物理端失去暖启动、频繁 native add/remove）能否接受；不能就转路径 B。§8 第 6、7 条按上面事实需要改写。

## 10 审查者定方向（Fable，2026-11-23，@bc8a01bc；读 §9 + javap，没跑测试）
**结论：路径 A 的"每 tick 删旧建新"不接受作为抓船的实现。转路径 B（自算力，经 `VsPhysics`，在物理线程里对两条船加等大反向的力）。** 小样已有的 `grabJoin / grabMove / grabDrop` 留在分支里不接线，§9 的事实写进技术卡"无效试法"。

**为什么不接受删建**
1. 它靠的是这个 VS 版本里 `updateConstraint` 不生效这一行为；每秒 20 次建删是在绕它，不是在用接口。VS 一升级行为就可能变。
2. 很硬的约束 + 锚点每个游戏帧跳一下 = 每秒 20 次冲量。§9 里"抬轻船升 19.65 格（旧做法 10.65）"的过冲就是这个；限幅只能削掉峰值，削不掉 20 Hz 的台阶。
3. 可用的 compliance 窗口太窄：1e-8 基本拉不动、1e-9 能拉、1e-10 加大力就甩到 y 448，上下各只有一个数量级，而且随质量变。实战里两船质量差几十倍时没有一个值两头都稳。
4. 泄漏面放大：`deleteShip` 不清约束（§8 已核实），现在每条触手每秒 20 次建约束，任何一次漏删都是永久连体。
5. 物理端每次都是新约束，没有上一步的解可用；native 层频繁增删的开销和有没有内存残留都没人验过。

**路径 B 的做法（写进第 3 段，替换原路径 A）**
- 可行性已核实：`ShipForcesInducer.applyForcesAndLookupPhysShips(PhysShip, 查船函数)` 在 2.3.0-beta.10 里存在，物理线程里能拿到另一条船；本模组已有六个同类 inducer。
- 主线程每 tick 只发布不可变数据（照现有 HANG 锚点的做法，2 秒不续自动失效）：抓取船 id、爪子握点（抓取船的船坞坐标）及其相对船体的速度、被抓船 id、被抓点（被抓船的船坞坐标）、松弛长度、力上限。
- 物理线程每个子步：用两条船**当前子步**的位姿把两个点换到世界系（所以抓取船自己的运动是 60 Hz 平滑的；手臂相对船体的运动用发布的速度在帧内外推），算弹簧阻尼力，对两条船各加一份、方向相反、作用在各自的点上。只拉不推（距离 ≤ 松弛长度时力为 0）。
- 刚度随质量自动定，不再手调：`m* = mA·mB / (mA + mB)`（一端是地面或静止船时取另一端质量），`k = 0.1 · m* / dt²`，`c = 2 · √(k · m*)`，`dt` 取物理子步长。阻尼用**两点的相对速度**（原 HANG 只用被抓船速度，是评审指出的毛病）。
- 限幅与断开（替换 §8 第 6 条）：
  - 力上限 `min(现 HANG 上限, 较轻船质量 × 30 m/s²)`，超出按比例截断，两条船同一个截断系数（保证等大反向）。
  - 刚抓住时目标长度取当时实际距离，10 tick 内线性收到松弛长度（主线程发布目标长度，物理线程照用）。
  - 距离连续 10 tick 超过松弛长度 + 1.5 格，或任一船线速度 > 60 m/s、角速度 > 6 rad/s：主线程停止发布并让触手进入松开状态，日志一行。
  - 多触手抓同一条船：力上限按触手数平分。
- 锚点更新（替换 §8 第 7 条）：不存在"更新约束"了。主线程每 tick 发布一次即可；握点单 tick 位移仍限 0.5 格。
- §8 其余各条的处置：第 1 条改为"物理线程里不碰 `Level`、不读可变状态，只读已发布的不可变对象"；第 2、4、5 条随约束一起作废（没有 id、没有存盘问题），生命周期靠 2 秒失效；第 3 条简化为"任一船查不到就这一子步不加力"；第 8、9 条照旧（与 HANG 互斥、被抓船带脚 / 轮控制器时退回 HANG、禁止自抓）。
- 守恒自检（验收加一条）：场景里两条船都不受其它外力时，抓取期间两船总动量的变化 < 1%。

**路径 A 留着的唯一用途**：爪子相对船体静止的"握住不动"阶段，可以建**一次**约束不再动它。这是以后的优化题，不在本卡做。

**验收改动**：验收 1 的对照改成"旧 HANG vs 路径 B"；验收 2 改成"停止发布 2 秒后两船不再受力"；验收 3、4 不变。

## 11 路径 B 第一版（按 §10 实现；容器真 VS，场景 V，ik2，单人；运行已验·容器）
- 代码：`vs2/VsGrabSpec`（主线程每 tick 发布的不可变数据，2 s 不续失效）、`vs2/VsGrabInducer`（挂在抓取船上；`applyForcesAndLookupPhysShips` 同一子步查到被抓船，两点按当前子步位姿换世界系，m*、k = 0.1·m*/dt²、c = 2√(k·m*)，阻尼用两点相对速度，只拉不推，截断后对两船等大反向各施一份）、`VsPhysics#grabController`、`limb/LimbTentacleJoin` 改为路径 B（长度从抓住时实际距离 10 tick 收到 0.2；爪端单 tick ≤ 0.5 格；力上限 = 较轻船 × 30 m/s² ÷ 同船触手数；超长 1.5 格连续 10 tick 或速度 > 60 m/s / 角速度 > 6 rad/s 松开并提示）。约束 API 代码留在分支不接线。开关仍是 `-Dradaraddon.limbPhys=join`，默认关。
- 结果（与旧 HANG 同场景对照）：
  - 抓点与爪的距离：路径 B P50 0.00 / P95 4.85 / P99 8.48 / max 10.3 格；旧 HANG P50 1.26 / P95 14.05 / max 30.3。
  - 抓重船：步行机被拽动 2.92（> 0.3，过），重船升 0.31（< 0.5，过）。
  - 抬轻船（46.8 t）：升 8.64，但抬升途中**断开规则触发**（距离 4.2 > 0.2 + 1.5，连续 10 tick）而松手，“仍抓着”一项判失败；另一次断开 3.4。物理线程无异常。
  - 撑地时抬重船：重船升 1.32（过），抓取船位移 1.02（要求 < 1.0，差 0.02）。
  - 场景 V 开头“两个村民坐进箱子”偶发失败（旧 HANG 也出现过），会连带后面几项不跑；与本改动无关。
- 待审查者定：断开规则在快速抬升时太紧（30 m/s² 上限下轻船必然落后数格）。可选：放宽到“超长 3 格连续 20 tick”，或提高上限，或抬升阶段只看速度/角速度。守恒自检（两船总动量变化）未做。

## 12 审查者答 §11（Fable，2026-11-23，@ce31d964；读结果，没跑测试）
抬轻船落后 3–4 格不是断开规则太严，是**爪子跑得比负载能跟的快**：力上限 30 m/s² 减去重力后净加速度只有约 20 m/s²，手臂抬得更急就一定被甩开。三处一起改，按这个顺序：
1. **手臂让着负载**（主因）：抓着船时，主线程按伸长量限制爪子目标点的速度——伸长 ≤ 0.5 格不限；0.5 → 2.0 格线性降到 0；> 2.0 格爪子目标点停住等负载。只在 `TASK_SHIPHOLD` 且路径 B 开着时生效，不改步行 / 其它任务的手臂运动。
2. **上限补上重力**：力上限改为 `min(现 HANG 上限, 较轻船质量 × 40 m/s²)`（原 30 + 托住自重的 10）。若实际卡住的是 HANG 上限那一项，在 §11 写出两项的数值，不要自行再抬。
3. **断开放宽**：伸长 > 3.0 格连续 20 tick **且这 20 tick 里伸长没有在缩小**才松手；刚抓住的前 20 tick 不判距离。线速度 > 60 m/s、角速度 > 6 rad/s 的断开不变、不设宽限。
验收补充：抬轻船全程不松手，伸长 P95 ≤ 2.0 格；抓重船拽动步行机那项仍过。**守恒自检（两船不受其它外力时总动量变化 < 1%）必须补上，没有它不算小样完成。**

## 13 按 §12 改（Claude，11-23）
- ①手臂让负载：`LimbTentacle` TASK_SHIPHOLD 且路径 B 开时，爪子目标点每 tick 最多 `JOIN_STEP` 0.5 格 × `LimbTentacleJoin#pace`（伸长 ≤0.5 为 1，0.5→2.0 线性到 0，>2.0 停住）。其它任务不变。
- ②上限：`min(HANG 上限, 较轻船 × 40 m/s²)`，HANG 上限 = 被抓船较轻时 `LIFT_LIGHTER`(1.5)×mt×g、较重时 `PAIR_HEAVIER`(0.4)×mt×g；每次抓取日志一次两项数值与谁卡住。容器实测**都是 HANG 卡**：26.2 t 目标 385 533 N 对 1 048 000 N；1411 t 重船 5 537 549 N 对 27 446 400 N。按 §12 未自行再抬——轻船时 HANG 项只给 1.5 g，扣重力净约 4.9 m/s²，请审查者定是否放开。
- ③断开：伸长 >3.0 连续 20 tick 且期间没在缩小（任一 tick 缩小 >0.01 即清零），抓住前 20 tick 不判；超速/超角速度不变。
- **守恒自检（运行已验·容器，场景 M）**：两船空中自由落体（铁 141 120 kg / 木 10 800 kg，9 格，绳长 6，上限按较轻×40），旁边同样两船不抓作对照（扣除重力）。20 tick 内抓取给 A 的动量 32 366 kg·m/s，两船总动量除落体外变化 0.00（0.000%，< 1%）；途中两船相撞，碰撞也守恒。日志 `M momentum`。
- **场景 V 验收未拿到**：本轮容器从 12:45 起不稳定——V 开场目标船/乘员箱在客户端不出现（服务端有，质量已打印）、村民入座 0，hang 与 join 两种模式都出现，另 2 次客户端断线（Server sent an invalid packet）；08:02 同一台子同一场景正常。代码差异只在抓船路径（开关只在持船分支生效），不会影响开场造船，判为环境问题，未查根因。唯一一次跑到持船：重船拽动步行机仍过；“支撑着抬重船”一项在伸长 3.57 格、速度≈0 时按③松手（HANG 卡 0.4 g 抬不动 1411 t，属预期）。
- 待验：抬轻船全程不松手、伸长 P95 ≤ 2.0（需容器恢复或换新会话重跑 `LIMB_SCENES=V`，`-Dradaraddon.limbPhys=join`）。
