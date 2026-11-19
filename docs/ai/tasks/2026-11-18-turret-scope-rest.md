# TURRET-SR 耳轴给旁边的炮镜伸出支撑臂

- 状态：完成，待合线（整合会话 11-18：最小验证、推送后直接合，不送审）
- 来源：用户 11-18（CREW 会话转达原话）："这个炮耳轴做一下对这个炮镜的模型适配，自动检测在左边还是右边的相邻位置，就伸出支撑结构托住炮镜，而不让他悬空。"参考结构 paota.nbt。
- 执行：turret-loader 执行会话；审查：整合会话指定（建议原审查会话 session_01AcTM7NFEEig29PkySvNL57）；不是执行会话
- 基线：`feat/turret-p5-ballast@321f7262e`｜分支：`feat/turret-scope-rest`
- 部署：本卡不部署
- 相关技术卡：[TK-022](../../../工作经验/tech/TK-022-turret-ring.md)
- 动的共享文件：无（只动 `turret/*`、耳轴的模型 / 贴图 / 方块状态、一个新方块标签、耳轴美术生成器）

## 做法
- **检测范围（定死）**：炮所在那一层（耳轴正上方那格的同层），炮的左侧或右侧一格，前后可差一格，共 6 格。"右"= 耳轴朝向（炮口方向）顺时针一侧，"前"= 炮口方向。参考结构里耳轴朝西、炮镜在 [6,3,0]，是"右后"。两侧都有时取右；同侧取平齐、再后、再前。T0 挂件不是方块，不在此列。
- **认什么方块**：新方块标签 `radaraddon:turret_scope_rest`，现只有 `radaraddon:cannonscope_2`（现代炮镜）。以后别的镜子要托，加进标签即可（第三方方块写 `required: false`）。
- **方块状态**：耳轴新增 `support`（`none / right / right_back / right_front / left / left_back / left_front`，默认 none，只追加；旧档读作 none）。卡上给的是 none/left/right 三值，实际按"前后差一格"要 7 值，否则支撑臂伸不到斜后那格。
- **何时更新**：炮镜在耳轴的斜上方，不是直接邻格，收不到邻格更新，所以由耳轴方块实体每 10 刻看一次那 6 格（只读已加载格），不同才改状态；放置时也算一次。**被激活炮塔载着时不看**——那时画的是部件里的占位格，它带着激活那一刻的 `support`，随炮塔方位转。
- **模型**：支撑臂是固定炮架的一部分（不随摇架俯仰）：轴承座立柱上的卡箍、两根横梁、一块托盘（垫在炮镜模型底下那 3 px 空隙里，炮镜贴哪面墙都托得到）、一根斜撑。沙色 / 绿色各 6 个模型，由 `tools/ai/gen_turret_trunnion_art.py --mod` 生成；方块状态文件改为 multipart（原 16 个变体逐一等价 + 支撑臂）。固定炮架和摇架的模型、贴图重新生成后与原文件相同（git 无差异）。

## 验证
- 容器真客户端（运行已验·容器，`TURRET_P5=support`，[日志](evidence/turret-scope-rest/support-run1-log.txt)）：6 过 0 败。
  - 6 个位置各放一块标签方块 → 状态正好是对应的 6 个值；
  - 侧面隔两格、耳轴同层旁边、炮层再上一层 → none；
  - 两侧都有 → right；
  - 炮塔里的耳轴：激活前是 right；激活后部件里的占位格带 `support=right, carried=false`，船体上的真方块隐藏、状态不变；
  - 拿走方块 → 全部回到 none。
- 截图（自己看过）：[六种支撑臂](evidence/turret-scope-rest/support-arms.png)、[激活后转到 60°](evidence/turret-scope-rest/support-turret-yaw60.png)。客户端日志里没有耳轴模型 / 贴图 / 方块状态的加载告警。
- 原有容器全套（第 41 轮，含下面弹药架的改动）：162 过 0 败（[日志](evidence/turret-scope-rest/turret-test-run41-main-suite-log.txt)）。
- **没验 / 运行待验**：
  - 容器测试模组里没有现代炮镜方块，用铁栏杆 + 测试标签代替；**真炮镜放上去的贴合观感没看过**（托盘高度是按炮镜模型底面离格底 3 px 算的）。
  - 激活后炮镜"留在原位"靠 CREW 那边把 `cannonscope_2` 加进 `turret_live`；没加之前，激活时炮镜会被收进部件一起转，支撑臂同样跟着转，画面也对得上。
  - 炮塔激活期间拆掉 / 放上炮镜，支撑臂要到收起后才更新。
  - 整模组编译没做。

## 追加：弹药架适配炮塔（用户 11-18，整合会话派单；CREW-L1 自动装弹机依赖）
- **做法**：`radaraddon:ammo_magazine` 进 `turret_live` 标签，炮塔激活时**留在原位当真方块**（库存、界面、分区、它自己的逻辑都不动），构件里放占位格。为此弹药架方块加了 `carried` 状态（true 时不画原位模型，方块状态文件 24 → 48 个变体，原有的逐一对应）、`dynamicShape()`，被炮塔载着时形状为空（TK-022 留位四步）。
- **供弹口（CREW 已确认）**：
  - `TurretGunPort.stores(ring)`：构件里的 Create 挂载存储 + 留位方块自己的存储，活句柄。
  - `TurretGunPort.liveStores(ring)`：只留位方块那部分，按句柄去重。
  - `ammoUnits / ammoStacks / takeAmmo` 都把留位方块的存储算进去（先构件存储，后留位方块；后者走 `extractItem`）。
  - 通用：任何留位方块对 side=null 暴露 `ITEM_HANDLER` 就算，不认方块种类（CREW 的转盘同理）。
- **殉爆**：当量表不变（`TurretAmmo.units`）。座圈被打掉时把留位方块存储的弹药也计入当量，殉爆后清掉；留位方块的占位格被打穿，按 `storeCooksOff` 决定是否引爆整座炮塔，引爆后那个真方块被毁。弹药架自己那套殉爆（热量、分区）在炮塔激活期间碰不到它（原位形状为空），没有接。
- **动的共享文件（请整合会话登记）**：`block/MagazineBlock.java`（+carried、形状）、`blockstates/ammo_magazine.json`、新模型 `ammo_magazine_carried.json`、标签 `turret_live.json`（末尾追加一项，CREW 分支也在追加，合线注意）。
- **验证（运行已验·容器，[日志](evidence/turret-scope-rest/support-rack-run3-log.txt)，10 过 0 败，其中弹药架 4 条）**：测试模组里没有弹药架，用带物品存储的测试留位方块代替——
  - 5 发实心弹 + 3 铁锭：计 5 当量、1 个弹药栈；取 2 发后方块自己的库存剩 3；
  - 只有留位方块里有弹药、座圈被打掉 → 崩飞（不是卡死），弹药清空、铁锭还在；
  - `stores(ring)` 含该句柄；占位格被大口径打穿 → 当次调用真方块和弹药还在，下一刻炮塔殉爆、座圈收起、那个方块被毁。
- **没验 / 运行待验（真弹药架只能在游戏里验）**：
  - `MagazineBlock` 的改动只读过代码，**没有编译过**（容器测试模组不含弹药架，整模组也编不了）；
  - 真弹药架在炮塔上：激活后原位不画、占位格画得对不对；点占位格能否打开界面（界面按真方块位置判距离，大炮塔转到远处可能够不着）；多格弹药架只有一部分在炮塔胶合范围内时的表现；
  - 占位格被打掉（未引爆）时真方块被 `destroyBlock`，库存按弹药架自己的移除逻辑处理，没看过是否掉落。

## 合并整合线之后（11-18）
- 分支已合入 `origin/integrate-20261014`（`turret_live` 标签两边条目都保留，末尾追加 `ammo_magazine`）。
- 整合线的 `CranePartRenderer` 新引用了 `limb/art/LimbHingeRender`，炮塔容器测试台因此编不过；在 `tools/ai/turret/realgame/build.sh.txt` 里加了空替身（只动测试台）。
- 合并后复跑（运行已验·容器）：支撑臂 + 弹药架 10 过 0 败（[日志](evidence/turret-scope-rest/support-rack-run4-merged-log.txt)）；原有全套 162 过 0 败（[日志](evidence/turret-scope-rest/turret-test-run42-main-suite-merged-log.txt)）；纯测试 94 过 0 败。

## 返修：支撑臂穿过炮手（用户 11-19 截图，CREW 转达；分支 `fix/turret-scope-rest-seat`，基于整合线 `f2e5ab3ad`）
- **问题**：炮镜正下方是炮手座时，底托的托盘和横梁（炮镜格底面附近）正好穿过坐着的炮手的上半身。
- **改法**：耳轴新增方块状态 `support_side`（布尔，默认 false，只追加）。炮镜正下方那格是方块标签 `radaraddon:turret_crew_space`（三种乘员座、`crew_seat_loader`、`#create:seats`，都写可选）时置 true，支撑臂换成**侧面夹持**：沿炮镜格靠炮一侧的一根横轨（栓在轴承座上）+ 跨炮镜格前后两面的两只夹爪，全部在 y 25..27（炮镜格内 0.56–0.69 高）。没有座位时仍是底托。检测和底托共用同一个每 10 刻的检查。
- **乘员空间**：座位那一格 + 炮镜格下半格（y < 24）这一列。生成器里有 `grip_clear` 检查：夹持模型任何部件落进这一列就中止生成。
- **验证（运行已验·容器，[日志](evidence/turret-scope-rest/support-run6-seat-grip-log.txt)，13 过 0 败）**：标签方块（橡木楼梯代替座位）放在炮镜下 → `support=right_back, support_side=true`；拿走 → `support_side=false`；其余六个位置无座位时都是底托。[截图](evidence/turret-scope-rest/support-seat-grip.png)：夹持臂在"座位"上方的炮镜格上半部，座位那一列里没有部件。原有容器全套第 43 轮 162 过 0 败（[日志](evidence/turret-scope-rest/turret-test-run43-main-suite-seat-fix-log.txt)）。
- **没验 / 运行待验**：
  - 容器测试模组里没有乘员座和现代炮镜，**"坐上炮手座、第三人称和侧面截图确认不穿人"做不了**，要在游戏里用 paota 原布局看。
  - 轴承座本体（原有固定炮架）在炮正右 / 正左那一格里伸进 3 px（x 17..19，y 19..29）。炮镜和座位在炮的**正侧面**（不是斜后）时，这 3 px 仍在座位那一列里——这是耳轴本体，不是支撑臂，本次没动。paota 布局是斜后，不受影响。
  - **已激活的炮塔要收起再激活一次**才换成夹持臂（激活期间画的是占位格，带着激活那一刻的状态）。

## 自己按用户布局搭出来看（用户 11-19："你自己组装看看呢"）
- **怎么搭的**：测试模组里加了两个只管外观的替身方块，用**真的** ID、方块状态文件、模型和贴图：`radaraddon:cannonscope_2`、`radaraddon:crew_seat_gunner`。按 paota 的相对位置摆：耳轴朝西，炮镜在炮格的右后（朝东），炮手座在炮镜正下方（朝西）。坐着的人用僵尸猪灵（人形、身高与乘员相同、颜色与沙色涂装区分得开）骑一个隐形标记，摆到模组实际画人的高度：
  - 乘员：座位实体 +0.35、骑乘偏移 +0.15、渲染下移 0.85 → 脚在座位格底面下 0.35；
  - 玩家：骑乘偏移 −0.35、不下移 → 脚在座位格底面上 0.15。
- **看到并改掉的两个问题**：
  1. **支撑臂侧面发黑**。原因：上一版把耳轴方块状态文件改成 multipart，第一段是空的 `carried` 模型；multipart 的平滑光照取自第一段，于是平滑光照被重新打开，伸出本格的部件全部发黑——TURRET-L1 修过的毛病回来了，**而且已经随上一版进了整合线**。改：multipart 第一段改成炮架（`ambientocclusion: false`），`turret_trunnion_carried.json` 也加上 `ambientocclusion: false`。
  2. **夹持臂的形状**。第一版是"横轨 + 前后两只夹爪"，乘员高度没问题，但坐着的玩家头在炮镜格上方，夹爪像项圈一样围着脖子。改成只留**靠炮口那一面的一只夹爪**（炮手的镜子目镜朝座位，镜体就在这一面），高度抬到 y 27.5..30.5（轴承座顶上）。头的侧面和后面都没有部件。
- **结果**（[总览](evidence/turret-scope-rest/paota-seated-overview.png)，上排乘员高度：侧面 / 侧后 / 俯视；下排玩家高度：侧面 / 侧后；单张 `paota-*.png` 同目录）：两种高度下都没有部件穿过坐着的人，也没有部件围住头颈。
- **改完后复跑（运行已验·容器）**：支撑臂检查 13 过 0 败（[日志](evidence/turret-scope-rest/support-run7-final-log.txt)）；原有全套 162 过 0 败（[日志](evidence/turret-scope-rest/turret-test-run44-main-suite-final-log.txt)）；纯测试 94 过。
- **仍然不是真的**：人形是替身，不是真的乘员实体和真的座位实体；炮和炮塔没有搭（只搭了耳轴、炮镜、座位三格）。真布局请 CREW 的测试台或游戏里再看一眼。

## 已激活的炮塔自动换臂（11-19，分支 `fix/turret-support-refresh`，基于整合线 `2c05311b5`）
- **起因**：用户 11-19 又发截图"怎么还是这个吊样"，随后自己说明"没事了，我没更新状态"——炮塔是更新前激活的，要收起再激活才换臂。CREW 建议顺手让旧方块自己刷新。
- **改法**：耳轴每 10 刻的支撑臂检查不再跳过"被炮塔载着"的情况。炮镜和座位都是留位方块，激活后仍在搭建位，所以读的还是同样的格子；状态变了就同时改船体上的真方块（保持 `carried`）和部件里的占位格（`TurretRingBlockEntity.refreshStandIn`，走 Create 的方块变更包通知客户端）。读档后第一个检查周期（≤ 10 刻）也会刷新。
- **验证（运行已验·容器，[日志](evidence/turret-scope-rest/support-run8-active-refresh-log.txt)，14 过 0 败）**：炮塔激活后才在炮镜下放"座位" → 不收起，船体真方块和部件占位格都变成 `support_side=true`；[截图](evidence/turret-scope-rest/support-active-turret-refreshed.png)里激活并转到 60° 的炮塔画的是侧夹。原有容器全套第 45 轮 162 过 0 败（[日志](evidence/turret-scope-rest/turret-test-run45-main-suite-refresh-log.txt)）。
- CREW 第一条消息里的"放宽判定范围""客户端按包围盒兜底"两项，用户更正后已撤回，没有做。
- 顺带：整合线的 `CranePartRenderer` 又多引用了 `limb/art/LimbPartRender`，炮塔测试台补了第三个空替身。

## 审查结论（审查者填）
