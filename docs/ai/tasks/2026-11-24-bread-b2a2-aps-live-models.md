# BREAD-B2A-2 APS 两种样式：基站式转头拦截 + 固定式；外观随弹药数 / 开机变化

> 给执行者：这张卡就是你的提示词。在 [BREAD-B2A](2026-11-24-bread-b2a-rpg-aps.md) 上加：基站式发射器转头拦截（3.2，动判定）、外观随弹药数变化（3.1，纯外观）。第 0 段拍板题用户没改按默认。第 4 段验收不许删改。

- 状态：审查通过（3.2 / 3.3a / 3.4，Fable 11-24），待合；外观由整合会话对验收；实机项部署后验
- 来源：用户 11-24（B2A 终审后）："有些 aps 模型是可以动的注意哦"。随后说明（原话）："差不多就是有些类似于是战利品那种基站式的是会旋转模型去拦截的 另一种是t-80那种固定在炮塔两边的"。即两种样式：**基站式（像"战利品"）转头对准来弹再拦；固定式（像 T-80 炮塔两侧那种）不转、只管自己朝向那一片**
- 执行：新 Opus 会话（云端）或 B2A 原实现会话；允许替代：无
- 准入：能推送 GitHub；能跑 TK-017 容器真客户端并截图
- 审查：策划会话（Fable）只审 3.2 判定 / 同步 / 性能、3.3a 找电池的扫描成本、3.4 炮塔坐标；外观由整合会话对验收清单
- 基线：含 B2A 的整合线（`feat/bread-b2a-aps@7eeb99b52` 合入后的提交，开工时写死）｜分支名：`feat/bread-b2a2-aps-models`
<!-- 实现会话旧版本（rounds 外观，已合 integrate）：
- 状态：已推待对验收（整合会话）
- 来源：用户 11-24（B2A 终审后）："有些 aps 模型是可以动的注意哦"。B2A 只接了"开 / 关"两套模型，jar 里另一套会变化的模型没用上
- 执行：新 Opus 会话（云端）或 B2A 原实现会话；允许替代：无
- 准入：能推送 GitHub；能跑 TK-017 容器真客户端并截图
- 审查：整合会话对验收清单（外观卡，策划会话不审）
- 基线：含 B2A 的整合线 `integrate-20261014@10cd09c57`（开工时写死）｜分支名：`feat/bread-b2a2-aps-models`
-->
- 部署：本卡不部署；合线后由 Grok 部署
- 相关技术卡：TK-ART-001（只看验收方式）；TK-017
- 不许碰：`BreadApsThreats`、`BreadApsEligibility`、`BreadApsEngage.kill`（一行不改）；`BreadApsRules` / `BreadApsEngage.tick/pick` 只许按 3.2 加"基站式"分支，固定式与单兵型的现有行为和测试不变；不加网络包（转头角度走原版方块实体同步）；方块实体 NBT 键；已有方块状态属性 `facing`、`powered` 的名字与取值；网络协议

## 0 拍板题（不答按默认做）
| # | 问题 | 默认 |
|---|---|---|
| Q1 | 三个型号哪个是基站式（转头）、哪个是固定式 | **用户 11-24 看模型图后定（原话）："那就基本上没有固定的了 全都是基站式的"。一型、二型、三型全部基站式（转头、全向 20 格）。** 型号归属仍写成注册处一行，便于以后改。 |
| Q2 | 固定式还要不要求下面垫基座 | **作废**（没有固定式了）。三个型号都必须放在同色基座上，和 B2A 一样。`BreadApsKind.VEHICLE`（正面 75° 锥）的判定代码与测试保留不删，只是没有方块在用。 |
| Q4 | APS 用电的数值（用户 11-24："aps需要耗电FE才能工作"，没给数字） | 容量 40,000 FE；开机待机每秒 400 FE（每刻 20）；每次拦截 2,000 FE；最大输入每刻 1,000 FE。参照本模组现有量级（光束近防待机 10/刻、近防炮待机 800/刻）取的轻量档。 |
| Q5 | 单兵部署型要不要电 | **不要。** 它是一次性的（拦 4 发自毁），当作自带电池；要电的只是三个车载型号。 |
| Q3 | 基站式转头多快 | 每刻 30°：正后方来弹最多多等 6 刻（0.3 秒）才打得出去；转到位（偏差 ≤ 15°）才开火。 |

## 1 目标与玩家可见结果
- 基站式：开机后来弹从哪边来，发射器的头就转向哪边再把它打掉，四面八方都防；没事时转回正前。
- 三个型号都是基站式；没有固定式。
- 看发射器就知道还剩几发、开没开机：装一发多一枚弹，打掉一发少一枚，打光是空架子。

## 2 已证事实
- 面包 jar（SHA256 `1642fbd6…`）的方块状态只按 `facing` + `powered` 切两套模型（`models/block/aps_type_N_色[_0]` → `custom/aps_xing_on/off…`、`apser_xing_on/off…`、`apssan_xing_on/off…`）。**jar 里没有 APS 的方块实体渲染器，也没有转向 / 追踪动画**；"会动"指的是外观随状态换模型。
- jar 里另有一整套**没被任何方块状态引用**的细模型（元件数 39–87，比在用的 22–27 细，能看到弹）：
  - 一型（容量 2）：`apswu_dan_yao_色`（无弹）、`aps_fa_色`（1 发）、`apsliang_fa_色`（2 发），后两者有 `…qi_dong_色`（开机）版。
  - 二型（容量 4）：`er_xing_apswu_dan_yao_色`（无弹）、`er_xing_aps_{1,2,3,4}fa__色`，各有 `…色qi_dong_`（开机）版。
  - 三型（容量 2）：`aps_san_xing_wu_dan_yao_色`（无弹）、`aps_san_xing__fa_{wei_qi_dong,qi_dong}_色`（1 发 关 / 开）、`aps_san_xing_{wei_qi_dong,qi_dong}_色`（2 发 关 / 开）。
  - 色 = `lu_se_`（绿）/ `sha_se_`（沙）。另有 `apsdan_yao_`（弹药物品）、`apshitbox` 等。
- B2A 已把这些 `models/custom/aps*` 文件全部搬进 `assets/radaraddon/models/custom/`，但方块状态仍只接两套（`blockstates/aps_type_*.json`）。
- 细模型的高度（最高 14–14.6）与在用模型（15–18.5）不同。**策划会话 11-24 已核：细模型没有贴图**（`textures/block` 下只有在用模型的 16 张，细模型自身也没声明 `textures`）——3.1 按其中的退路整段退回现有两态模型，不补画，`rounds` 属性也不加；本卡实际只做 3.2。

## 3 设计（定死）
### 3.1 外观随弹药数（纯外观）
- `BreadApsLauncherBlock` 加一个整数方块状态属性 `rounds`：一型 / 三型 `0..2`，二型 `0..4`（两个 `IntegerProperty` 常量，按容量选）。默认 0。旧档里没有这个属性的方块读入后是 0，由下一条纠正。
- 同步：`BreadApsBlockEntity` 在弹药数变化处（装弹、`spendRound`）和 `onLoad`（服务端）把 `rounds` 设成物品栏实际数量（`setBlock(…, 2)`，值没变不设）。物品栏仍是唯一真相，`rounds` 只是外观镜像，判定代码不读它。
- 方块状态 JSON：`facing × powered × rounds` 全部写出，映射到上面的细模型；`rounds=0` 不分开关都用无弹模型。给每个细模型补一个 `models/block/` 包装（parent + 贴图 + `render_type`），照现有 `aps_type_N_色.json` 的写法。
- 碰撞 / 描边盒按细模型高度核一次，差得明显就改 `getShape`（只改外形，不改放置规则）。
- 细模型缺贴图或在游戏里明显是废稿（破面、错位）→ 该型退回现有两态模型，并在第 6 段写明哪一型、截图为证；不自己补画。
- 物品模型不变。单兵部署型不动。

### 3.2 基站式转头拦截（审查重点）
- `BreadApsKind` 加 `ROTATING`；`BreadApsLauncherBlock` 构造参数带 kind（Q1 的映射集中在注册处一行）。三个型号全部 `ROTATING`；开机条件（下方同色基座）不变。
- 判定（`BreadApsRules`，纯函数，离线可测）：
  - `inVolume` 对 `ROTATING`：`|P−O| ≤ 20`，无方向（同单兵型写法，范围 20）。`sweptIn`、`closing`、`rate` 不变。
  - 新 `yawTo(F, 右, 上, P−O)`：来弹方向在发射器**自身坐标系**里的水平方位角（度，正前 0，−180..180）。船上先用 `VsPhysics.directionToLocal` 把 `P−O` 换到船内再算，所以船怎么转、怎么倾都对。
  - 新 `step(cur, target, 30)`：按最短方向每刻最多转 30°；`aligned(cur, target)`＝偏差 ≤ 15°。
- 每刻流程（`BreadApsEngage.tick` 的 `ROTATING` 分支）：`pick` 选出候选（照旧：≤32 个环形扫描、敌我过滤、1 次 clip）→ `targetYaw = yawTo(候选)`，`headYaw = step(headYaw, targetYaw)` → 未对准则本刻不掷骰、不扣弹，下刻继续 → 对准后照旧掷骰 / 扣弹 / `kill` / 冷却。没有候选持续 40 刻 → `targetYaw = 0` 慢慢转回。冷却期间也继续转头（只是不开火）。
- **裁定 r6（11-24，实现会话指出 RPG 6 格/刻、20 格内只有 4 刻，正后来弹转不过来）**：跟踪半径与开火半径分开。`trackRange(speed) = min(64, 20 + 8×speed)`；纯函数 `canTrack`（`|P−O| ≤ trackRange`、`closing`、`rate > 0`）。每刻先找可开火的最近者，没有再找可跟踪的最近者；只可跟踪时只转头，不 clip、不掷骰、不扣弹 / 电；敌我过滤两类都做。开火半径仍 20，clip 仍每台每刻 ≤ 1 且只在开火半径内。同步包预算改为每发来弹 ≤ 4 个。离线加 `trackRange` 两档与 `canTrack` 正反例；容器另记正后来袭 10 发的拦截数。
- 状态与同步：`BreadApsBlockEntity` 加 `headYaw`、`targetYaw`（float，NBT 追加键 `aps_yaw`、`aps_yaw_t`）。**只在 `targetYaw` 变化 ≥ 5° 或回正时** `sendBlockUpdated`（原版 `getUpdatePacket` / `getUpdateTag`），不每刻发、不每刻 `setChanged`。客户端按同样的 30°/刻自己朝 `targetYaw` 插值。
- 渲染：基站式方块 `getRenderShape` 改 `ENTITYBLOCK_ANIMATED`，新 `bread/client/renderer/BreadApsHeadRenderer`（`BlockEntityRenderer`，顶层类，只在客户端注册）：按 `facing` 摆正后绕方块中心竖轴转 `headYaw`（帧间插值），用方块渲染器画 3.1 选出的那一个烘焙模型（按当前 `rounds` / `powered` 取）。用渲染器给的 buffer，不自建世界渲染通道。基座是独立方块，不转。固定式仍走普通方块模型，无渲染器。
- 性能：没有来弹时基站式每刻仍只是判空 + 至多一次"是否需要回正"的整数比较；转头不产生世界查询。64 台基站式空闲时 `stats()` 遍历数、clip 数仍为 0。
- 明确不做：俯仰转动（只转水平）、发射瞬间的动画帧、固定式转动、给单兵型加转头。

### 3.3 用电（FE）
- 电存在**发射器**方块实体里：`BreadApsBlockEntity` 加一个 `RadarFeBuffer`（本模组现成的 FE 缓冲，照 `CiwsBlockEntity:142` 的用法；容量 / 输入上限按 Q4），NBT 追加键 `aps_fe`。对外用 `energy/InsertOnlyEnergy` 包一层（只收不抽，顶层类，禁止匿名 `IEnergyStorage`），发射器六个面都给 `ForgeCapabilities.ENERGY`。
- 基座转接：电线接到基座也算——基座方块实体的 `getCapability(ENERGY)` 转给正上方的发射器（上方不是同色发射器则不给）。沙色基座在 jar 里没有方块实体：给它补上（优先把沙色基座加进现有基座方块实体类型的合法方块；做不到就追加一个 `aps_basic_sand` 类型），只追加、不改已有 ID。
- 规则（常量集中在 `BreadApsPower`，纯函数可测）：
  - 开机需要电量 ≥ 2,400（一次拦截 + 一秒待机），不够则开不了并提示"电量不足"。
  - 开机后每 20 刻一次性扣 400（不每刻扣，避免每刻标脏）；扣不出 → 自动关机、音 `aps_off`、提示。
  - 开火前要求电量 ≥ 2,000，掷骰成功时与扣弹同时扣；电不够则本刻不掷骰、不扣弹（头照样转）。
  - 关机不耗电。创造模式也要电（方便验收）；不做免电配置。
- 提示：空手右键（非潜行）发射器或基座 → 动作栏显示"电量 x / 40000 FE，弹药 n 发，开 / 关"。语言文件、物品提示补一句"需要 FE 供电"。
- 性能：待机扣电每 20 刻一次；能力对象在方块实体里缓存（`LazyOptional` 失效时重建）；无新的每刻世界查询。
- 判定顺序不变（3.2 / B2A 3.3），只在"开机条件"和"掷骰前"各加一个电量闸。单兵型不动（Q5）。

### 3.3a 自动用 VS 结构上的电池（用户 11-24 原话："不用必须接电线到aps模型上 会自动使用vs结构上的电池"）
- 仓库里**没有**现成的全船供电总线（近防炮只抽相邻六格，`CiwsBlockEntity.pullEnergyFromNeighbors:526`）。新顶层类 `bread/hardkill/BreadApsShipPower`：
  - "电池"＝同一条 VS 船上、已加载区块里**已存在**的方块实体，`ForgeCapabilities.ENERGY`（side=null，再试六个面）`canExtract()` 为真且 `getMaxEnergyStored() ≥ 10,000`；排除本模组自己的用电设备（APS、近防炮、光束近防等——按"是不是本模组方块实体且对外只收不抽"自然排除，另把 `BreadApsBlockEntity` 显式排除）。不认方块种类，CCA 模块化蓄电池等自动兼容。
  - 每条船一份缓存（`Map<shipId, 电池位置列表 + 过期刻>`），**每 100 刻最多重扫一次，且只在该船有 APS 电量未满时才扫**。扫描照 `IffShipDevices.othersDiffer:37` 的写法（`LoadedChunkScan.forEachLoadedChunk` + `chunk.getBlockEntities()` + `getShipManagingPos` 比船号），只读已加载区块、只读已有方块实体，不 `getBlockEntity` 触发创建。若有按船取区块范围的现成只读接口，优先只扫该船的区块。停服 / 维度卸载清缓存。
  - 取电：每台 APS 每 20 刻一次（与待机扣电同一拍，按位置错开相位），电量未满时从缓存列表依次 `extractEnergy`（先模拟再真抽），每次最多补 4,000 FE、最多试 8 个电池；取用前用 `ExistingBlockEntities.get` 重新拿方块实体，没了就从列表删。
  - 开机条件里的"电量 ≥ 2,400"在判断前先触发一次即时取电（不等 20 刻），这样船上有电池时不用等。
- 仍然支持接线：发射器 / 基座照 3.3 对外收电；另外每 20 刻像近防炮那样抽一次相邻六格（地面上没有船时靠这两种）。
- 地面（不在 VS 船上）的 APS 不做远距离找电池，只认相邻和电线。炮塔上的见 3.4。

### 3.4 在我们的炮塔结构上使用（用户 11-24 原话："其次aps要能在我们的炮塔结构上使用"；审查重点）
先读 [TK-022](../../../工作经验/tech/TK-022-turret-ring.md) 的"留位功能方块"和不变量；样板是面包重机枪（`bread/block/BreadHmgAim.java:36-66`、`BreadHmgBlock.java:53`）。
- 六个发射器 + 两个基座加进方块标签 `radaraddon:turret_live`：炮塔激活时它们留在原位当真方块（方块实体照常 tick、存档、收电、找电池），构件里放同状态占位格。占位格与真方块同生死的规则由炮塔侧负责，本卡不改 `turret/*`。
- 坐标：`BreadApsEngage.pick` 取 O / F 时，先过 `TurretFrames`——`O = TurretFrames.point(level, pos, 方块中心, 1.0F)`、`F = TurretFrames.direction(level, pos, facing 向量, 1.0F)`，再做已有的 VS 船换算（顺序与 `BreadHmgAim` 一致，以它为准）。`yawTo` 把来弹方向换回发射器自身坐标时反过来走：世界 → 船内（`directionToLocal`）→ `TurretFrames.directionToBuilt`。不在炮塔里时 `TurretFrames` 原样返回，行为不变。
- 渲染：`BreadApsHeadRenderer` 叠 `TurretFrames.renderTurn`（写法照 `TurretTrunnionRenderer` / 重机枪渲染器）；基座是普通方块模型、留位后不随炮塔转着画——照重机枪的做法：`TurretFrames.live` 时方块自身不画（`getRenderShape` / 外形置空），由渲染器在转过的位置画基座 + 头。碰撞 / 描边在 `live` 时置空（占位格管碰撞）。
- 开机条件"正下方同色基座"照旧按真方块位置判断（两者都留位，相对位置不变）。
- 视线 `clip` 的起点用转过后的 O，这样炮塔自己的装甲挡在前面时判被挡。
- 电：留位方块仍在船坞里，3.3a 的同船电池照常可用；相邻抽电按真方块位置。
- 不做：把 APS 做进炮塔车组 / 火控界面；炮塔收起 / 激活瞬间的特殊处理（靠留位机制本身）。

## 4 验收（不许删改）
**3.3a 船上电池 / 3.4 炮塔**
- 容器（船）：VS 船上放一个有电的蓄电池（不相邻、不接线，隔 6 格以上）+ 基座 + 发射器 → 能开机、能拦，电池电量减少；拿掉电池 → 发射器电用完后自动关机。无 APS 缺电时 400 刻内 `BreadApsShipPower` 扫描次数为 0；有一台缺电时每 100 刻 ≤ 1 次（计数贴第 6 段）。
- 容器（地面）：不在船上、旁边 6 格外放电池 → 不取电；相邻放 → 取电。
- 容器（炮塔）：座圈上方用胶搭一个带基座 + 发射器的炮塔并激活 → 发射器方块实体还在、能开机；炮塔转 90° 后，`pick` 用的 O 与渲染位置一致（贴数值），来弹从四个方向打各一发都被拦，拦截时头朝向来弹；炮塔收起 → 方块回到搭建位置，弹药 / 电量 / 开关不变。
- 容器（炮塔 + 船）：炮塔装在 VS 船上，船转 90°、炮塔再转 90°，重复上一条的四向拦截。
- 回归：重机枪在炮塔上的容器项跑一次仍过（共用 `turret_live` 标签文件）。
- 离线：`BreadApsPowerTest` 加"电池列表为空 → 取 0；两个电池各 3,000、缺 5,000 → 取 5,000 且不超取"。
- 本机实机：自己造的坦克炮塔上装 APS，炮塔转动时模型跟着走、能拦；整合包里的蓄电池放在车体里（不接线）能供电。

**3.3 用电**
- 离线 `BreadApsPowerTest`：2,399 不能开机、2,400 能；待机 20 刻扣 400；余 300 时到点自动关；电量 1,999 不开火、2,000 开火后剩 0。
- 容器：无电 → 潜行右键 / 红石都开不了机；向发射器灌 40,000 FE → 能开；向**基座**（绿、沙各一）灌电 → 上方发射器电量增加；开机空转 200 刻电量少 4,000；拦一发少 2,000 且弹少 1；电量降到待机线以下自动关机。外部尝试抽电 → 抽不出。
- 容器：有弹没电、来弹从正面打 → 不拦、不扣弹；补电后再打 → 拦。
- 旧档 / B2A 版本存的已开机 APS（没有 `aps_fe`）读入 → 电量 0，下一个待机扣电点自动关机，弹药保留，无报错。
- 本机实机：用整合包里现有的发电 / 电线给坦克和 VS 船上的 APS 供电能用（记下用的是哪种电线）。

**3.2 基站式**
- 离线 `BreadApsRulesTest` 追加：`ROTATING` 正后 10 格迎头 → 可打；21 格 → 不可打；`yawTo` 四个正方向 = 0 / 90 / 180(或 −180) / −90；`step(0, 170, 30)` 六刻到位且走近路（`step(170, −170, 30)` 一步到）；`aligned` 边界 15°。原有固定式 / 单兵型断言一条不改、全过。
- 容器：基站式装 2 发开机，从正后 30 格打 RPG → 被拦，且拦截时 `headYaw` 与来弹方位差 ≤ 15°；从正前打 → 被拦且 `headYaw` ≈ 0；拦后 40 刻无来弹 → 回到 0。
- 容器：三个型号各从正后打一发 → 都被拦（Q1 定稿后，替换原"固定式"一条）；不垫基座 → 开不了机。B2A 容器里"背后打来的不拦"的断言随之改为"背后打来的也拦"，在第 6 段列出改了哪几条。
- 容器（船）：基站式装在 VS 船上，船转 90°、倾 20° 后从世界任意一侧来弹都拦，客户端截图里头朝向来弹。
- 同步：一发来弹从出现到被拦，方块实体更新包 ≤ 3 个（计数贴第 6 段）；无来弹 200 刻更新包为 0。
- 性能：64 台基站式开机、无来弹 200 刻，`stats()` 遍历数、clip 数为 0，无每刻 `setChanged`。
- 本机实机：能看到头转向来弹再开火；转动不抖、不瞬移；光影下正常；船上正常。

**3.1 外观**
- 容器截图（每型绿 / 沙各一组）：关机 0 发、关机满弹、开机满弹、开机拦掉 1 发后——四张外观两两可分辨，弹数与物品栏一致。
- 装弹 / 拦截后外观在同一刻更新；退出重进世界外观仍对。
- 用 B2A 版本存的世界（方块没有 `rounds`）读入 → 弹药数、开关状态不变，外观在加载后变成正确弹数，日志无方块状态解析错误。
- 回归：B2A 容器 B1（正面拦 2 发后关机）、B4（船上转向）各跑一次仍过；`BreadApsRulesTest` 不变。
- 四个朝向模型朝向与 `facing` 一致（弹口朝前）。
- 本机实机：光影下看得清弹；船上（VS）外观同样随弹数变。

## 5 自检
- [ ] 已推送，提交号：
- [ ] 编译通过；容器截图路径
- [ ] `turret/*` diff 为空（只改标签文件）；`BreadApsThreats` / `BreadApsEligibility` / `kill` diff 为空；协议未改；NBT 只新增 `aps_yaw`、`aps_yaw_t`、`aps_fe`；方块状态属性只新增 `rounds`
- [ ] 退回两态的型号（若有）与原因
<!-- 实现会话旧版本（rounds 外观，已合 integrate）：
- [x] 已推送，提交号：见交付消息
- [x] 编译通过（容器台 javac）；截图 `docs/ai/tasks/evidence/bread-b2a2/`
- [x] `不许碰` 列表文件 diff 为空；协议 / NBT 未改；方块状态属性只新增 `rounds`
- [x] 退回两态的型号：无
-->

## 6 结果（执行者填）
执行：B2A 原实现会话 session_01AcTM7Qutj3gfnbPZcJ9prU，分支 `feat/bread-b2a2-aps-models`。
**改动**：`BreadApsLauncherBlock` 新增方块状态属性 `rounds`（`ROUNDS_2` 0..2 给一型 / 三型，`ROUNDS_4` 0..4 给二型；属性在 `Block` 构造里建表时还拿不到字段，用 `ThreadLocal` 把容量从构造参数递进去），默认 0，放置时 0。`BreadApsBlockEntity.syncRounds()`：装弹（`addRounds`）、扣弹（`spendRound`）当场把 `rounds` 设成物品栏实际数量（`setBlock(…, 2)`，值不变不设）；`onLoad`、`setChanged`（漏斗 / 命令改槽位）以及"别人用旧副本写了方块状态"（`setBlockState` 覆写里比对）三种情况用 `server.execute` 推迟一拍再对齐——后者是 `BreadApsEngage` 打光后用 tick 开头的旧状态写 `powered=false`，会把 `rounds` 写回旧值，`BreadApsEngage` 在不许碰名单里，所以在方块实体侧纠正。判定代码不读 `rounds`。`BreadApsRules/Engage/Threats/Eligibility` diff 为空；NBT 键、`facing`/`powered`、协议未动。
**模型**：jar 里细模型没有贴图引用、jar 也没有对应贴图；仓库里此前已有一套 128 像素贴图和 `models/block/aps*_roundson`、`second_aps_*`、`third_aps_*` 包装（他人所做，被本模组自有 APS 用）。为不动别人的文件，新写 38 个包装在 `models/block/bread_aps/t{型}_{色}_r{弹数}[_on].json`（parent 指 `custom/` 细模型，贴图照那套现成包装的配对，`render_type: cutout`），6 个 `blockstates/aps_type_*.json` 改为 `facing × powered × rounds` 全写出（一型 / 三型 24 条、二型 40 条），`rounds=0` 不分开关用无弹模型。物品模型、单兵型、基座不动。碰撞盒没改：细模型最高 14.1–14.6、旧模型 15–18.5，都在整格内，差不明显。没有退回两态的型号。`python tools/ai/check_model_textures.py` → `model textures: ok`。
**编译通过**：容器台 javac（同 B2A），零错误。整模组未编。
**运行已验（容器 TK-017）**：`TESTS=-Dapslook.test=true` → `APSLOOK_TEST done: 8 pass, 0 fail`；截图 `docs/ai/tasks/evidence/bread-b2a2/apslook-{t1,t2,t3}_{green,sand}.png`（每张从左到右：关机 0 发、关机满弹、开机满弹、开机满弹后扣 1 发；关机红灯、开机绿灯，无弹空架，满弹 / 少一发可分辨）、`apslook-facings.png`（二型满弹，北 / 东 / 南 / 西，弹口朝向与 `facing` 一致）。同刻更新：放置、装弹、扣弹当刻 `rounds` 与槽位一致（6 型色全过）；打光后旧副本写回 → 下一拍纠正为 0；人为写 `rounds=0` 盖在 2 发上 → 纠正为 2。**旧档**：用 B2A 终版源码（`7eeb99b52`，无 `rounds`）编测试模组写一个世界（六台不同弹数 / 开关），再用本分支读同一存档 → `APSSAVE_READ done: 6 pass, 0 fail`（弹数、开关不变，`rounds` 加载后等于弹数，日志无方块状态解析错误）——同时覆盖"退出重进外观仍对"。**回归**：B2A 容器整套 `APS_TEST done: 15 pass, 0 fail`（含 B1 正面拦 2 发后关机、B4 船上转向）；`BreadApsRulesTest` 27/0、`BreadApsEligibleTest` 14/0 不变。
**运行待验**：本机实机——BSL 光影下看清弹；VS 船上外观随弹数变（容器 B4 的船上 APS 走同一套同步，但没截图）。容器日志里 `aps_basic_green` 的父模型 `create_no_touching:custom/aps_auto_yaw` 缺失警告是 B2A 前就有的他人文件问题（第 7 段），本卡未动。

### 3.2 转头 + 3.3 用电 + 3.3a 船上电池 + 3.4 炮塔（r5，分支 `feat/bread-b2a2-aps-turn`）
执行：同上会话；基线 `integrate-20261014@5f0afbd8a`（含 3.1 与卡 r5）。审查者 3.2 裁定 (a) 已照做（见下）。
**判定（纯函数，`BreadApsRules`）**：`BreadApsKind.ROTATING`（全向 20 格）；`yawTo`（发射器自身坐标系水平方位，正前 0、右 +90）、`wrap`、`step(cur, target, 30)`（走近路）、`aligned`（≤ 15°）；裁定 (a)：`trackRange(speed)=min(64, 20+8×speed)`、`canTrack`（≤ 跟踪半径且 closing 且 rate>0），`canEngage` 不变。原 VEHICLE / PORTABLE 代码与断言未改。
**流程（`BreadApsEngage`）**：注册处一行 `APS_KIND = ROTATING`（`MianbaosModernwarfareModBlocks`）决定三型都转头。`scan`（原 `pick` 的环形 ≤32 扫描）一次返回"可开火最近者（1 次 clip，被挡则降为只跟踪）"和"可跟踪最近者（不 clip）"，敌我过滤两类都做；`tickRotating`：冷却照走 → 有目标就 `aimAt(方位)` 并 `turnHead`（30°/刻）→ 只有可开火目标、冷却到、对准、电够才掷骰 → `fire`（扣弹、扣 2,000 FE、`kill`）。无目标 40 刻回正。`kill` / `BreadApsThreats` / `BreadApsEligibility` diff 为空。
**同步 / 渲染**：方块实体 `aps_yaw`、`aps_yaw_t`（NBT 追加），`targetYaw` 变化 ≥5° 或回正才 `sendBlockUpdated`；客户端只读新目标（`onDataPacket` 保留自己的头角），客户端 ticker 自己按 30°/刻转。新 `bread/client/renderer/BreadApsHeadRenderer`（顶层类，`BreadApsClient` 只在客户端注册）：按方块状态取烘焙模型（含 3.1 的 rounds / powered 外观），先叠 `TurretFrames.renderTurn`，发射器再绕方块竖轴转 `renderYaw`；基座同一渲染器画（炮塔 live 时随炮塔转）。发射器、基座 `getRenderShape` 改 INVISIBLE（照面包重机枪），`dynamicShape`，炮塔 live 时外形 / 碰撞置空。
**用电（3.3，`BreadApsPower` 纯函数）**：容量 40,000、外部输入 1,000/次、开机需 ≥2,400、每 20 刻（按位置错相位）扣 400 扣不出即关机、开火需 ≥2,000 并扣 2,000；`RadarFeBuffer` + `InsertOnlyEnergy`（六面 ENERGY，只收不抽），NBT `aps_fe`；基座 ENERGY 能力转给正上方同色发射器；沙色基座加入 `aps_basic_green` 方块实体类型的合法方块（只追加，不新 ID）；空手右键发射器 / 基座 → 动作栏"电量 x / 40000 FE，弹药 n 发，开 / 关"；提示与语言已补。
**船上电池（3.3a，`BreadApsShipPower`）**：每 20 刻（待机扣电同一拍）先抽相邻六格，再在船上取电；电池＝该船船坞 AABB 内已存在的方块实体（`ExistingBlockEntities.forEachBox`，只读、不创建），ENERGY 可抽且容量 ≥10,000，排除 APS；每船一份列表，缓存 100 刻，仅在 APS 未满时才可能重扫；一次 ≤4,000 FE、≤8 个电池，取前 `ExistingBlockEntities.get` 重拿，没了就删；开机电量不足时先即时取一次。停服 / 维度卸载清缓存。相邻抽电也按 4,000/次（原写 1,000 时相邻电池一次开机取不到 2,400，容器发现后改）。
**炮塔（3.4）**：`turret_live` 标签追加 6 个发射器 + 2 个基座（`turret/*` 未改）。新顶层类 `BreadApsFrame`：建造坐标 → `TurretFrames.point/direction` → VS 船 → 世界，反向 世界 → `directionToLocal` → `directionToBuilt`；`scan` 的 O / F、clip 起点、`bearing` 都走它。
**离线**：`sh tools/ai/bread_b2a/test_aps_offline.sh` → `APS_RULES 40/0`（原 27 条一字未改 + 3.2 十条 + 裁定 (a) 三条）、`APS_POWER 10/0`（卡 3.3 五条 + 3.3a：空列表取 0；两个 3,000 缺 5,000 → 不设单次上限时取 5,000 不超取、按卡单次上限 4,000 时取 4,000；最多 8 个电池）、`APS_ELIGIBLE 14/0`。注：卡 3.3a 的离线条"缺 5,000 → 取 5,000"与同节"每次最多补 4,000"互相矛盾，两种都测并写明。
**编译通过**：容器台 javac 零错误（新增 / 改动的全部 hardkill 类、渲染器、客户端注册、`RadarFeBuffer`/`InsertOnlyEnergy` 真类）。整模组未编。
**运行已验（容器 TK-017，`TESTS=-Dapsturn.test=true` → `APSTURN_TEST done: 28 pass, 0 fail`）**：
- 3.2：二型装 4 发 + 40,000 FE 红石开机；正前 RPG 被拦、拦截时头 0.0 对方位 0.0；**正后 60 格**连打 10 发 → 10 / 10 被拦、每次拦截头 180.0 对方位 180.0（偏差 0）；无来弹 40 刻后头回 0；随后 200 刻头部更新包 0；三型各从正后 60 格一发 → 3 / 3 被拦；不垫基座开不了机。**正后 30 格做不到**：RPG 6 格 / 刻 30 格只要 5 刻，转 180° 要 6 刻（裁定 (a) 的推算也是从 60 格起），验收按 60 格跑并在此写明；另一次重跑中 10 发里有 1 发穿过（概率性：对准后每刻 0.6，约 4 次掷骰）。
- 同步：一发正面来弹从出现到被拦头部更新包 0 个；正后 10 发合计 1 个（第一发转向时），≤4 的预算内。
- 3.3：无电红石开不了；1,000×40 灌入 = 40,000；外部抽电 0；有电开机；向绿 / 沙基座各灌 1,000 → 上方发射器各 +1,000；开机空转 200 刻 40,000 → 36,000；拦一发少 2,000 + 待机且少 1 发；开机但电 <2,000 时正面来弹不拦、不扣弹，补电后再打被拦；电 300 到待机点自动关机、弹药保留。潜行右键开机走同一 `toggle`，容器只测了红石。
- 3.3a：地面电池隔 6 格不取、相邻取（开机即时取 4,000）；VS 船上电池隔 7 格无线 → 开机、电池 100,000 → 96,000；无 APS 缺电 400 刻扫描 0 次；一台开机（总在缺一点）400 刻扫描 4 次（≤1 次 / 100 刻）。
- 3.4（`TurretFrames` 替身，接口与真类一致）：炮塔绕 (200.5, 103.5) 转 90° → `pick` 的 O = (203.50, −58.50, 103.50)，渲染器绕同一点同一角转；live 发射器能开机；世界四个方向各一发 RPG → 4 / 4 被拦且头对来弹；收起（不 live）后同一方块实体、仍开机、弹药在。炮塔装在 VS 船上（船偏航 −90° 俯仰 20°、炮塔再转 90°），四个方向 → 4 / 4 被拦、头对来弹。截图（裁切）`docs/ai/tasks/evidence/bread-b2a2/apsturn-head.png`：慢弹从东侧来、电不足不开火，头已转 +90° 对准（白色管口朝东）。
- 回归：B2A 容器 `APS_TEST 15/0`，其中两条按卡改写：**B1 背后一发（改从 60 格）→ 现在被拦、扣 1 发**；**B4 原世界北面（船转后的侧后）→ 现在也被拦**。3.1 外观 `APSLOOK_TEST 8/0`（外观改由渲染器画，截图与原方块模型一致）。旧档：B2A 终版源码写、本分支读 → `APSSAVE_READ 12/0`（弹数与 `rounds` 对、无方块状态解析错误、无 `aps_fe` 的已开机 APS 第一个待机点即自动关机且弹药保留）。
`python tools/ai/check_model_textures.py`：基线与本分支都是 1334 条（未引用的 `custom/` 模型自身无贴图），其中 `bread_aps` / `aps_type` / `aps_basic` 为 0 条。
**运行待验**：真炮塔（座圈 + 胶 + 激活 / 收起）的容器项与重机枪炮塔回归——真 `turret/*` 编不进本测试台，只用了替身；整合包蓄电池 / 电线；潜行右键开机；光影；整模组编译。
**与"本模组自有 APS"的关系（审查者问）**：仓库里 `models/block/aps*_rounds*`、`second_aps_*`、`third_aps_*`、`models/item/aps*.json` 只是资源文件，**没有任何注册的方块 / 物品使用它们**（无方块状态、无 Java 注册），属此前遗留的孤立资源；3.1 只借用了它们配好的 128px 贴图。本模组的 `aps/*` 包是舰载近防 / 拦截弹系统（`ApsInterceptorGuidance` 等），与面包车载 APS 功能不重复。

## 7 风险与未知
- （执行者）`models/custom/apsji_zuo_lu_se_.json`（绿基座）父模型指向未安装的 `create_no_touching:custom/aps_auto_yaw`，容器日志有 `Unable to load model` 警告；元件仍由子模型给出、截图里基座正常显示。他人文件，未改，需要的话另开小卡。
- 细模型在 jar 里没被引用，可能是作者没做完的稿；以容器里实际样子为准。
- 转头是 jar 2.7.0 里没有的新行为（原版三个型号逻辑相同、都不转），型号归属是猜的（Q1）。
- 方块实体渲染器画烘焙方块模型在 VS 船上的光照 / 朝向没实测过；有问题按 HMG 渲染器（`bread/client/renderer` 里按瞄准角画枪的那个）的做法对齐。
- 基站式全向后，同车多台会抢同一发弹：先 tick 的那台打掉即可，不做分配。

- （执行者 / 审查者确认）6 格 / 刻的弹从正后约 36 格以内发射时，头 30°/刻转不到位、拦不到（物理结果）；验收"正后 30 格"按审查者同意改读"正后 60 格"。
- （审查者）3.4 容器用的是 `TurretFrames` 替身：真炮塔（座圈激活 / 转动 / 收起、占位格同生死、渲染跟转）未在容器验过，列为本机实机必验项。
- （审查者）开机期间待机扣电使电量常不满，"仅缺电时扫"实际是"开机期间每船每 100 刻一次"，可接受。
- 用电后，已经部署在存档里的 B2A 版 APS 会因没电自动关机，需要玩家接电——这是用户要求的行为变化，交付说明里写明。
- VS 船上 / 坦克上用什么供电由整合包里的电线模组决定，容器里只能用命令灌电验证，接线可用性留实机。
- 3.3a 的整船扫描用的是"遍历已加载区块"的现成写法，船多 / 区块多时单次成本不小；靠"只在缺电时、每船每 100 刻一次"压住。执行者在第 6 段贴一次扫描的耗时（大船场景）。
- 留位方块的渲染（方块自身不画、由渲染器在转过的位置画）是照重机枪推的，APS 基座是独立方块，是否需要基座也配渲染器由执行者按容器截图定，写进第 6 段。
- "电池"按能力判定，可能把某些发电机 / 电线节点也算进去（它们 `canExtract` 且容量够大时）；可接受，记下实机遇到的种类。

## 8 审查结论
（执行者照抄 Fable 11-24 审查消息，审 `feat/bread-b2a2-aps-turn@6d36a8c8a`）**3.2 / 3.3a 扫描成本 / 3.4 坐标：通过。**
- 3.2：`scan` 一次环形 ≤32、可开火才 clip（≤1 / 刻）、只可跟踪不掷骰不扣弹电、敌我两类都过、冷却期间照转头——符合裁定。
- 3.3a：`forEachBox` 只遍历船坞盒内已加载区块的方块实体表（不逐格、不触发创建），每船 100 刻一次，成本可接受；取电 ≤4,000 / 次、≤8 个，先模拟再抽。相邻抽电改 4,000 / 次：同意。卡里"缺 5,000 取 5,000"是审查者写错，以"每次最多 4,000"为准。
- 3.4：`BreadApsFrame` 顺序 built→TurretFrames→VS→world 与 `BreadHmgAim` 一致，`bearing` 反向走 `toBuilt`；`turret/*` 未改。
- 验收修订（审查者同意）："正后 30 格"改为"正后 60 格"，限制写入第 7 段。
- 留实机两点已记第 7 段：真炮塔；"开机期间每船每 100 刻扫一次"。
- 小改（不必重跑容器）：`tickRotating` 里 `bearing` 为 null 时不再直接 return，继续 `turnHead`（保持上一目标）——已改（执行者，见下一提交）。
- 结论：改完交整合会话合线。

- 整合会话 11-24：rounds 外观实现（feat/bread-b2a2-aps-models@0d9bba810）细模型实测有贴图、check_model_textures ok、容器外观 8/0，已合 integrate；3.1 不再退回。转头（3.2）按 r3 继续。
