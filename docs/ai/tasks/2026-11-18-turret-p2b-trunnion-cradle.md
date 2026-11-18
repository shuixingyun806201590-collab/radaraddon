# TURRET-P2b 炮耳轴 v3 美术上游戏：固定炮架 + 随炮俯仰的摇架 + 两种涂装

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：**代码审查通过，可以合线**（11-18：`c20d9b1f` 见 8.4，L1 修复 `13601199` 见 8.5）；整模组编译与实机运行待验
- 来源：策划卡 [PL-023](../plans/PL-023-turret-loader-20261118.md) Q4；用户 11-18 对 v3 "就这样吧"；涂装"可能两个颜色都保留"→ 两种都上，默认沙色（整合会话 11-18 正式派工）
- 执行：turret-loader 执行会话（写 P1 / P2 的同一会话）；允许替代：无
- 准入：推送 GitHub；能跑容器真客户端并录像（`tools/ai/turret/realgame/`，TK-017）
- 审查：整合会话指定的 Opus 会话（先审卡，再审代码）；不是执行会话
- 基线：`feat/turret-loader@d537192d`｜分支名：`feat/turret-loader`（继续同一分支）
- 部署：本卡不部署；合并整合线后由 Grok 4.6 部署
- 相关技术卡：[TK-022](../../../工作经验/tech/TK-022-turret-ring.md)（炮塔 / 耳轴）、[TK-ART-001](../../../工作经验/tech/TK-ART-001-minecraft-pixel-materials.md)（像素材质；邻面剔除教训）、TK-017（容器真客户端）、TK-005（两层旋转不嵌套）
- 不许碰：Registry ID、存档键、网络包；`TurretTrunnionBlockEntity` 的装炮 / 开火 / 姿态逻辑（例外：`assembleGun` 的方向判定一行，见第 3 段，待整合会话批）；blueprint、rcws、crane、destruction 下的文件；`turret_trunnion_carried` 空模型；`campaign/CampaignStateNames`（JRN-1，只核对不改）；`RadarPartialModels`、`ClientSetup`（共享文件，本卡用自己的客户端类，不往里加）

## 1 目标与玩家可见结果
耳轴从"Create 外壳贴图的占位整块"换成 v3 模型：一格里是沙色的固定炮架（底板、两根轴承座立柱、高低机齿轮箱、液压站）；枪炮钢灰色的摇架夹着炮，**炮仰多少摇架就仰多少**，炮塔转动时摇架跟着炮塔走。没装炮时摇架水平停在耳轴朝向上。放下是沙色；手持绿色染料右键变绿色，黄色或棕色染料右键变回沙色，消耗一份染料（创造模式不消耗）。摇架两种涂装下都是同一个灰色模型。

## 2 已证事实（文件:行号；R = `src/main/java/com/yourname/radaraddon`，A = `src/main/resources/assets/radaraddon`）
- 现有方块：`R/turret/TurretTrunnionBlock.java:38-43`（`strength(4,12)`、`dynamicShape()`，没有 `noOcclusion`）；形状 `:71-79`：在激活炮塔上（`TurretFrames.live`）为空，否则整块。
- 方块状态 `A/blockstates/turret_trunnion.json`：`facing × carried`；`carried=true` 用空模型 `turret_trunnion_carried`（炮塔转起来时由构件里的占位格画 `turret_trunnion`）。模型朝北 = 炮口方向，其余朝向靠 `y` 旋转。
- 仰角：`TurretTrunnionBlockEntity.pitch()`（度，上为正，服务端伺服为准，客户端 `CraneRigFollow` 跟随）；伺服有带插值的 `CraneRigServo.value(0, partialTicks)`（座圈的 `yaw(float)` 就是这么取的，`R/turret/TurretRingBlockEntity.java:139-142`）。耳轴目前**没有**带插值的取值方法。
- 炮的方向：装炮只要求炮身轴线与耳轴朝向同轴（`TurretTrunnionBlockEntity.assembleGun` 的 `along.getAxis() != facing().getAxis()` 判定），**炮口可以与耳轴朝向相反**；竖直搭的炮（`along` 为 UP / DOWN）因为 `isHorizontal()` 为假，这条判定被跳过，也装得上（审卡 8.1 第 2 条查出；P2 的 `pose()` 没为竖直炮设计）。CBC 仰角符号见 `pitchSign(along)`。炮的枢轴 = 耳轴上方一格的中心（方块内坐标 0.5, 1.5, 0.5）；美术 README 的炮轴 y 24 px、z 8 px 与此一致。
- 炮塔转动时的画法：`TurretFrames.renderTurn(level, pos, partial)` 返回 `{枢轴相对本格的 x, y, z, 转角}` 或 null（`R/turret/TurretFrames.java:130-137`）；用法见 `R/client/RcwsStationRenderer.java:44-49`（平移到枢轴、绕 +Y 转 −角度、平移回来）。
- 美术：`tools/ai/gen_turret_trunnion_art.py --mod` 一次写三个模型各配一张贴图：`turret_trunnion`（沙色，沿用原名）、`turret_trunnion_green`、`turret_trunnion_cradle`；涂装名里沙色 = `tan`。方块状态、物品模型、渲染器归本卡。README 的建议做法：一个方块一个物品、加状态 `paint`、染料换色、不新增注册 ID。
- 现有状态定义：`R/turret/TurretTrunnionBlock.java:44-49`（`FACING`、`TurretRegistry.CARRIED`）。激活炮塔时构件里的占位格取的是真方块当时的状态（`R/turret/TurretAssembler.java:95-97` 只把世界里那份改成 `carried=true`），所以占位格会带着当时的涂装。
- 存档兼容（要核对的点）：原版读方块状态时，存档里没有的属性取默认值，所以已放下的耳轴读回来是默认沙色；JRN-1 的名字表（`R/campaign/CampaignStateNames.java`，[经验](../../../工作经验/lessons/campaign-state-names-1117.md)）用 `BlockStateParser` 按名字读写，旧名字里没有 `paint` 同样落到默认值；反过来旧版 jar 读到带 `paint` 的名字会解析失败、读成空气——只能往前部署，与 JRN-1 已写明的限制相同。细节与避让尺寸见 [美术 README](../assets/turret_trunnion_20261118/README.md)：固定件不高于 8 px；立柱左右各伸出 3 px；摇架前颈伸进炮管格 6 px、炮尾防护伸进炮尾格 5 px；齿弧和减重孔靠 cutout。
- 构件里的占位格不会再画一份摇架：Create 只在方块带 NBT 时才在客户端建方块实体（`Contraption.readBlocksCompound`），`TurretContraption.addStandIn` 的 NBT 为空（审卡 8.3）。
- `ModelBlockRenderer.renderModel` 不按面方向乘亮度，配区块层的 `RenderType.cutout()` 画出来顶面和侧面一样亮（审卡 8.1 第 3 条）。
- 抄来的不变量：
  - TK-ART-001：不是整块的模型必须 `noOcclusion()`，否则邻块贴着它的面被剔掉，透视世界。
  - TK-022：炮的姿态只有耳轴伺服 + 炮塔伺服两个来源；两层旋转都绕竖轴相加，不嵌套（TK-005）。本卡只读这两个值来画，不写。
  - AGENTS：事件 / 渲染类型用顶层类；世界渲染用自有 buffer 取法；FakeLevel 先判 `isLiveMinecraftLevel`。
- 本模组现有部件模型都走 Flywheel `PartialModel`，集中在共享文件 `R/client/RadarPartialModels.java`，要在模型登记事件前触达。本卡不走这条路（见第 3 段）。

## 3 设计（定死）
**新增（都是顶层类，包 `com.yourname.radaraddon.client`）**
- `TurretTrunnionClient`：`@Mod.EventBusSubscriber(modid, value = Dist.CLIENT, bus = MOD)`。
  - `ModelEvent.RegisterAdditional` → 登记 `radaraddon:block/turret_trunnion_cradle`；
  - `EntityRenderersEvent.RegisterRenderers` → `registerBlockEntityRenderer(TurretRegistry.TRUNNION_BE.get(), TurretTrunnionRenderer::new)`。
  - 不用 Flywheel `PartialModel`，不改 `RadarPartialModels` / `ClientSetup`。
- `TurretTrunnionRenderer implements BlockEntityRenderer<TurretTrunnionBlockEntity>`：
  1. `be.getLevel()` 为空或不是活世界 → 不画。
  2. 取烘焙模型：`Minecraft.getInstance().getModelManager().getModel(CRADLE)`；是缺失模型就不画（WARN 一次）。
  3. 姿态（`PoseStack`，顺序定死）：
     - `turn = TurretFrames.renderTurn(level, pos, partial)`，非空则照 `RcwsStationRenderer:44-49` 叠上炮塔转角；
     - 平移到 (0.5, 0, 0.5)，绕 +Y 转到 `facing()`（模型朝北，与方块状态的 `y` 旋转同一约定，用四个朝向的截图核对）；平移回来。装炮只接受炮口朝 `facing()` 的炮（见"修改"），所以"按炮的方向"和"按耳轴朝向"是同一回事，齿弧始终在齿轮箱一侧；
     - 平移到枢轴 (0.5, 1.5, 0.5)，绕模型的左右轴（X）转仰角 `be.pitch(partial)`，上为正对应炮口抬起；平移回来。
  4. 画：用实体格式的 `Sheets.cutoutBlockSheet()`（实体着色器按法线算分面明暗，与原版在区块外画方块模型同法），`blockRenderer.getModelRenderer().renderModel(pose.last(), buffer.getBuffer(Sheets.cutoutBlockSheet()), null, model, 1, 1, 1, light, OverlayTexture.NO_OVERLAY, ModelData.EMPTY, null)`。若截图里顶面与侧面仍一样亮，改成自己按面乘亮度（上 1.0、南北 0.8、东西 0.6、下 0.5，按转过之后的法线取），并写进第 6 段。
  5. 光照：不用传进来的本格光照。不在炮塔上：取炮那一格 `LevelRenderer.getLightColor(level, be.gunCell())`（摇架大部分在那一格，与炮实体一致）。在激活炮塔上：取 `BlockPos.containing(TurretFrames.point(level, pos, Vec3.atCenterOf(be.gunCell()), partial))` 的光照（船上这个点与炮实体同在船坞坐标）。
  - `shouldRenderOffScreen`：只在被炮塔带着时（`TurretFrames.live(level, pos)`）返回 true，其余 false（否则所有耳轴都进全局列表，每帧都画、不做遮挡剔除）；`getViewDistance` 用默认 64。

**修改**
- `TurretTrunnionBlockEntity`：
  - **`assembleGun` 的方向判定改成 `along != facing()` 就拒装**（现在只拒不同轴），提示改为"炮口要朝耳轴指向的方向"（沿用 `axis` 这条 lang 键，改文案）；一行判定同时排除反向和竖直的炮。**待整合会话批**；不批则退回"按炮的方向画"，并在第 6 段写明反向时齿弧不咬合、竖直炮不画摇架，作为已知限制交用户。
  - 加 `public double pitch(float partialTicks)`（`servo.value(0, partialTicks)`），只读；
  - 覆写 `getRenderBoundingBox()`：不在炮塔上 = 本格外扩 2 格；在激活炮塔上（`TurretFrames.live`）= `INFINITE_EXTENT_AABB`（被带着转，原格的盒子不再代表它在哪）。
  - 其余逻辑不动。
- `TurretRegistry`：加 `public static final EnumProperty<TurretPaint> PAINT`（名字 `paint`）。新顶层枚举 `turret/TurretPaint implements StringRepresentable`：`TAN("tan")`、`GREEN("green")`，附 `static TurretPaint ofDye(Item)`（绿色染料 → GREEN；黄色、棕色染料 → TAN；其余 null）。
- `TurretTrunnionBlock`：
  - 状态定义加 `PAINT`，默认状态 `paint=tan`（即旧存档读入的值）；
  - `use`：主手是 `ofDye` 认得的染料时先于扳手 / 空手逻辑处理——在激活炮塔上（`TurretFrames.ringAt != null`）拒绝并提示（占位格带着旧涂装，换了会不一致）；涂装已是目标色 → 不消耗、返回 PASS；否则服务端 `setBlock(state.setValue(PAINT, …), 3)`、非创造模式 `shrink(1)`、播放染色音效，返回成功。副手不处理。
  - 掉落、取方块（中键）不分涂装，仍是同一个物品；
  - 属性加 `noOcclusion()`；
  - 不在炮塔上时，`getShape` / `getCollisionShape` 返回方块内固定件的形状：`box(0, 0, 0, 16, 8, 16)`（底板 + 齿轮箱 + 液压站，高 8 px）；立柱和摇架不进形状。在炮塔上仍为空（现状）。
  - 加 `getShadeBrightness` 返回 1、`propagatesSkylightDown` 返回 true（非整块的常规两项）。
- 资源：跑 `python tools/ai/gen_turret_trunnion_art.py --mod`，提交它写出的三个模型和三张贴图。`blockstates/turret_trunnion.json` 重写成 `facing × carried × paint` 共 16 个变体：`carried=true` 一律空模型；`carried=false` 按 `paint` 选 `turret_trunnion` / `turret_trunnion_green`，`y` 旋转照旧。物品模型保持指向 `block/turret_trunnion`（沙色）。lang 加一条"在激活的炮塔里不能换涂装"的提示（zh / en，插在炮塔键中间，不放文件末尾）。
- 容器测试模组：`tools/ai/turret/realgame/build.sh.txt` 把两个新客户端类和新资源带进测试 jar（真源码，不写替身）；`TurretGameTest` 加第 4 段的场景。

**数据流**：全在客户端渲染线程；只读耳轴的伺服插值和 `TurretFrames`（客户端那份）。服务端零改动。
**存档 / 网络**：无新 NBT 键、无新包、无协议变化、无新注册 ID；方块多一个状态属性 `paint`（默认 `tan`）。
**明确不做**：两个分开的物品 / 方块 ID；其他颜色；摇架跟着换色；在激活炮塔上换色；摇架的碰撞；后坐动画；Flywheel 实例化；改 CBC 炮的渲染；物品栏图标重做。

## 4 验收（不许删改；要改先在卡上申请）
容器真客户端（TK-017，无光影），每条附截图或日志行：
1. **模型换上**：单独耳轴（没装炮）四个朝向各一张截图 → 沙色固定炮架 + 水平的灰色摇架，摇架朝向 = 耳轴朝向；截图里摇架顶面和侧面明暗不同；贴着耳轴四周和上下放整块方块，邻块朝耳轴的面都在（`noOcclusion` 生效，没有透视）。
2. **摇架随炮俯仰**：装 CBC 钢制炮，命令仰到 +25°、再到 −10°，各停稳后截图：摇架夹着药室、与炮管同一条线；日志里渲染用的仰角 = `pitch()`（差 < 0.1°）。
3. **反着搭 / 竖着搭的炮拒装**：炮口朝耳轴背面（同轴反向）→ 拒装并提示，炮件方块原样不动；炮竖直搭在耳轴上 → 同样拒装。炮口朝耳轴朝向 → 照常装上（正例）。这是回归点。
4. **在炮塔上**：耳轴在激活炮塔里，炮塔转到 37°、炮仰 20° → 截图里固定炮架（构件占位格画的）、摇架（渲染器画的）、CBC 炮三者对齐，摇架没有留在原格，且只有一份摇架（占位格不另画）；炮塔收起后回到原格。在倾斜的 VS 船上做（现有 P 场景）；另加：玩家走开 40 格再回来，摇架还在（截图）。
5. **形状**：不在炮塔上时，准星对着耳轴上半格（y > 8 px）点不到耳轴，对着下半格点得到；玩家能站在 8 px 高的面上（日志：`getShape` 的上界 = 0.5）。
6. **回归测试在旧代码上失败**：第 3 条在"只判同轴"的版本（即现在的代码）上失败（贴输出）；第 1 条的"没有透视"在去掉 `noOcclusion` 的版本上失败。
9. **涂装**：放下的耳轴是沙色（截图）；真使用键 + 绿色染料 → 变绿、手里少 1 个（截图 + 日志：状态 `paint=green`、数量 n−1）；再点一次绿色染料 → 不变、不消耗；棕色染料 → 变回沙色；创造模式不消耗；在激活炮塔上点染料 → 提示、不变、不消耗。换色前后 `facing`、装着的炮、仰角都不变。
10. **涂装进炮塔**：绿色耳轴所在的炮塔激活后，转起来的固定炮架仍是绿色（占位格带着涂装）；收起后原格仍是绿色。
11. **旧存档默认值**：用不带 `paint` 的状态 NBT（`{Name:"radaraddon:turret_trunnion",Properties:{facing:"east",carried:"false"}}`）经 `NbtUtils.readBlockState` 读入 → `paint=tan`、`facing=east`；用不带 `paint` 的名字经 `BlockStateParser`（JRN-1 名字表用的那条路）解析 → 同样结果；带 `paint=green` 的状态序列化再解析回来不变。日志各一行。（审卡要求"离线测试"：`BlockStateParser` 要游戏的方块注册表，纯 Java 离线跑不了，所以放在容器真客户端里调真解析器；`TurretPaint.ofDye` 之外没有可离线测的纯逻辑。）
7. **不退化**：现有容器全套（基线 = 第 23 轮 118 项）仍全过；`test_turret_pure.sh --mutate` 仍 22 / 22。
8. **录像**：一段容器真客户端录像——单独耳轴装炮后从 −10° 仰到 +60° 再放平；用染料换成绿色再换回沙色；随后在炮塔上边转边仰。入库到 `docs/ai/tasks/evidence/turret-p2b/`。
- 游戏内检查项（交整合卡清单）：开光影看摇架明暗是否与炮一致；远处（> 64 格）摇架是否还在；耳轴两侧贴着方块时立柱穿进邻块 3 px 是否可接受。

## 5 自检（交付前逐条勾）
- [x] 已推送，提交号：见本卡提交（`feat/turret-loader`）
- [x] 编译通过（容器测试模组的 javac：真源码 `turret/*`、两个新客户端类；整模组 gradle **没编**）
- [x] 相关测试全跑：容器 138 / 0；离线 50 过、变异 22 / 22
- [x] 回归测试在旧代码上失败（第 27 轮 3 项失败，见第 6 段第 6 条）
- [x] 无吞异常；新增静态状态只有"缺模型只警告一次"的标志
- [x] 协议 / 存档键 / 注册 ID：未改；方块状态属性 +1（`paint`，默认 `tan`）
- [ ] 与整合线冲突文件：本容器里没有当前整合线的远端分支可比（`origin/integrate-20261014` 是旧基线），**没跑 merge-tree**；lang 两个文件我是在炮塔键中间插入，不在文件末尾
- [x] 没有违反相关技术卡的不变量

## 6 结果（执行者填）
- **做了**（按第 3 段，无偏离之处除下列）：`TurretPaint`、`TurretRegistry.PAINT`、`TurretTrunnionBlock`（`paint` 状态、染料换色、`noOcclusion`、8 px 形状）、`TurretTrunnionBlockEntity`（`along != facing()` 拒装、`pitch(float)`、渲染包围盒）、`client/TurretTrunnionClient`、`client/TurretTrunnionRenderer`、blockstates 16 变体、`--mod` 写出的三个模型三张贴图、lang（改 `axis` 文案，加 `paint_in_turret`）。服务端除装炮判定和换色外零改动；无新 NBT 键 / 包 / 注册 ID。
- **偏离卡面的三处**：
  - 第 2 条写的是"CBC 钢制炮"，容器里用的是 T 场景那门**铸铁炮**（钢制炮要螺式炮闩，搭法没在容器里验过，没花时间试）。摇架尺寸按药室截面定，两种材质截面相同（美术 README）。
  - 第 3 / 10 条的反向炮、竖直炮、炮塔里的炮用的是 CBC **机关炮**（竖直的大炮没有炮尾块装不成，测不到我们这条判定）。
  - 第 9 条里只有"绿色染料换绿"和录像里的两次换色是真使用键；"同色不消耗 / 棕色换回 / 非涂装染料 / 创造不消耗 / 炮塔里拒绝"是服务端直接调方块的 `use`。
- **分面明暗**：`Sheets.cutoutBlockSheet()` 画出来顶面、侧面明暗不同（截图 `trunnion-3-close-tan.png`），没有用到"自己按面乘亮度"的退路。
- **容器真客户端（运行已验·容器）**：第 26 轮 `TURRET_TEST done: 138 pass, 0 fail`（[日志](evidence/turret-p2b/turret-test-run26-log.txt)；基线 118 项全在）。逐条：
  1. 模型换上：[四个朝向](evidence/turret-p2b/trunnion-1-four-facings.png)、[近景](evidence/turret-p2b/trunnion-3-close-tan.png)；[贴着砖块](evidence/turret-p2b/trunnion-2-neighbours.png)邻面都在；日志 `V shape` 第一条（`canOcclude` 为假）。
  2. 俯仰：[+25°](evidence/turret-p2b/trunnion-4-gun-up25.png)、[−10°](evidence/turret-p2b/trunnion-5-gun-down10.png)；日志 `V pitch` 客户端 25.00 = 服务端 25.00。
  3. 反向 / 竖直拒装、原方块 2 / 2 都在；正例照常装上（日志 `V refuse` 两条、`V gun`）。
  4. 在炮塔上：地面[绿色耳轴炮塔转 40°、仰 20°](evidence/turret-p2b/trunnion-7-green-in-turret.png)；倾斜 VS 船上[近景](evidence/turret-p2b/turret-2d-ship-trunnion-close.png)（转 37°、仰 20°）；构件里没有耳轴方块实体（`V one cradle`、`P one cradle` 各 0）；[走开 40 格再回来](evidence/turret-p2b/turret-2c-back-from-40.png)摇架还在。
  5. 形状：上界 0.50；上半格的射线打不到、下半格打得到（`V shape` 两条）。
  6. 旧代码上失败：把判定改回"只判同轴"并去掉 `noOcclusion` 重跑（第 27 轮，[日志](evidence/turret-p2b/turret-test-run27-old-code-log.txt)）→ 正好 3 项失败：`V shape` 第一条、`V refuse` 两条（反向炮、竖直炮都被装上了）。
  7. 不退化：容器 138 / 0（含原 118 项）；`test_turret_pure.sh --mutate` 50 过、22 / 22。
  8. 录像：[trunnion-p2b-container.mp4](evidence/turret-p2b/trunnion-p2b-container.mp4)（44 秒）：单独耳轴的炮 −10° → +60° → 放平；真使用键棕色染料换沙色、绿色染料换绿色；绿色耳轴的炮塔转到 150° 同时仰到 50°，再转回放平。
  9. 涂装：真按键绿色染料 → `paint=green`、染料 5 → 4（[截图](evidence/turret-p2b/trunnion-6-green.png)）；其余五种情况见 `V paint` 各条。
  10. 涂装进炮塔：占位格 `paint=green`，收起后世界里仍是绿色（`V paint in a turret` 两条）。
  11. 旧存档默认值：`NbtUtils.readBlockState` 和 `BlockStateParser` 读不带 `paint` 的状态都得到 `paint=tan,facing=east`；绿色状态按名字写出再读回不变（`V old data` 三条）。
- **船上固定炮架偏暗（已修，见 [TURRET-L1](2026-11-18-turret-l1-ship-carriage-light.md)）**：是本卡改成非整块模型带出来的回归，不是我最初报的"P1 起就这样"。读数排除了世界光照；对照实验确认是固定炮架模型在构件里按平滑光照烘焙造成的，模型加 `ambientocclusion: false` 后正常（[修前 / 修后](evidence/turret-p2b/l1-ship-before-after.png)）。修后全套第 30 轮 139 / 0（[日志](evidence/turret-p2b/turret-test-run30-log.txt)）。
- **没验 / 运行待验**：整模组 gradle 编译（容器里只编了炮塔相关的真源码）；光影包下摇架与炮的明暗是否一致；蓝图 / 入库自己读方块状态的那条路对缺 `paint` 的处理（只验了原版 NBT 和按名字解析两条）；> 64 格外摇架消失的观感；立柱穿进邻块 3 px 的观感；钢制炮和附属模组的炮。
- 与整合线：见第 5 段。

## 7 风险与未知
- 模型朝北时"绕 X 转正角"是抬起还是压低、以及朝向转角的正负，要靠第 2 / 3 条的截图定，不凭推算；卡里只定"上为正 = 炮口抬起"。
- 实体着色器算出的分面明暗可能与 CBC 炮（构件渲染）、固定炮架（区块网格）略有差别；光影包下的差别留给游戏内检查。
- 改方向判定后，原来能装上的反向 / 竖直炮（P2 行为）不再能装；已在世界里装着的这类炮不受影响（判定只在装炮时），但它们的摇架会按 `facing()` 画、与炮对不上——只影响容器测试世界，用户包里 P2 还没部署。
- 船上的耳轴在船坞坐标里进全局渲染列表，加上 VS 的距离判定是新组合（审卡 8.2），由第 4 条"走开 40 格再回来"覆盖。
- 在激活炮塔上用 `INFINITE_EXTENT_AABB` 意味着这类耳轴不做视锥剔除；一座炮塔通常一两个，代价可忽略，但要写明。
- 立柱和摇架伸出本格的部分不参与碰撞和选择；玩家可能觉得"看得见点不到"。
- 方块状态数从 8 变 16；构件里的占位格、蓝图 / 入库里存的状态都会带 `paint`，旧蓝图里没有它时按默认沙色读入（第 11 条只验了原版和 JRN-1 两条读法，蓝图自己的读法若不同要在执行时补查并写进第 6 段）。
- 整模组 gradle 编译与用户整合包里的实际观感：运行待验。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）
审卡：Opus 5.5 审查会话（session_01AcTM7NFEEig29PkySvNL57，整合会话指定），11-18，按 `feat/turret-loader@95a17f1b`。

**复审 `92f74dbb`（执行会话按整合会话派工改过的卡，11-18）：仍是修后可开工。**
- 必改第 1 条（两种涂装）已落实，我核对了执行会话的四个取舍：
  - 激活炮塔上不让换色：同意，这正是 8.1 要的。
  - 只有一个物品、掉落不分涂装：同意。拆下的绿色耳轴再放下是沙色，可以接受，写进了第 3 段。
  - 黄色或棕色染料换回沙色：同意。
  - 旧存档默认 `tan`：同意，第 11 条验原版和 JRN-1 两种读法。对"旧 jar 读不了新状态"一句的更正：
    - 原版读状态遇到不认识的属性会跳过，所以旧 jar 读区块时绿色耳轴会变回沙色，不会读坏。
    - JRN-1 的名字表遇到带 `paint` 的名字会解析失败、读成空气（JRN-1 的既定行为）。
    - 结论不变：只往前部署。
- **"蓝图自己读方块状态的那条路径"：现在已查清，不必留到执行阶段。**
  - 蓝图存取用的是 `NbtUtils.writeBlockState / readBlockState`（`AircraftBlueprint:165 / 236`、`BlueprintControlCraft:78 / 120`，`CopycatMaterialNbt:277` 同样），按方块名加属性存，读时缺的属性取默认值，旧蓝图读出来是 `tan`。
  - 加属性会让本方块状态数从 8 变 16，运行期的数字状态编号随之挪位。全模组用数字编号的地方都只在内存或运行时：
    - 战役记录（存盘时由 JRN-1 换成名字）；
    - `levelEvent` 粒子事件；
    - `FallingTreeEntity` 的网络包。
  - 没有按数字编号存盘的。第 7 段那条风险可以划掉。
- 仍待改：8.1 的第 2 条（反向和竖直的炮，要整合会话批）、第 3 条（摇架分面明暗）、第 4 条（光照取位），以及 8.2 里 `shouldRenderOffScreen` 只在被带着时返回 true、VS 船上走开 40 格再回来两条。改完这几处，本会话复核卡面放行。

**复核卡面 `42751994`（11-18）：可开工。**
- 8.1 第 2 到 4 条和 8.2 两条都已改进卡：
  - 摇架按 `facing()` 画；`assembleGun` 改为 `along != facing()` 就拒装，并写了不批时的退路；
  - 用 `Sheets.cutoutBlockSheet()`，第 1 条要求截图里顶面和侧面明暗不同；
  - 光照取炮那一格，被带着时取该格中心经 `TurretFrames.point` 换算后的位置；
  - `shouldRenderOffScreen` 只在被带着时返回 true；
  - 第 4 条在倾斜的 VS 船上做，加了走开 40 格再回来，并确认只有一份摇架。
- 验收第 3、6 条随方向判定改写，回归点仍成立：现在的代码（只判同轴）会让第 3 条失败。
- 开工条件只有一个：**`assembleGun` 方向判定那一行要整合会话批**；不批就按卡里写的退路做（按炮的方向画，第 6 段写明齿弧不咬合等已知限制）。其余可以直接开工。
- 第 7 段"蓝图读法若不同要在执行时补查"那条已在上面查清（蓝图按名字存），可以删掉。
- 8.1 第 1 条要的"不带 `paint` 的名字解析出来是 tan"，执行会话放进了容器真客户端（验收第 11 条，调真的 `BlockStateParser` 和 `NbtUtils.readBlockState`），没放离线测试：解析要游戏的方块注册表，纯 Java 离线跑不了。同意。

**结论：修后可开工。** 架构可行（固定炮架用方块模型，摇架用方块实体渲染器按仰角画，炮塔转动时叠上 `renderTurn`），没有阻断。下面"必改"各条先改进卡，再开工；本会话复核卡面后放行。

### 8.1 必改
1. **两种涂装都保留**（用户 11-18"可能两个颜色都保留"，整合会话列为必改项）。
   - 改卡头"来源"里的"涂装选沙色"。
   - 从"不许碰"里放开 `blockstates/turret_trunnion.json`（要加涂装维度）。
   - 设计：
     - `TurretTrunnionBlock` 加属性 `paint`（`tan` / `green`，默认 `tan`）；不新增注册 ID。
     - 方块状态 JSON 按 `facing × carried × paint` 选模型：`tan` 用 `block/turret_trunnion`，`green` 用 `block/turret_trunnion_green`；`carried=true` 两种都用空模型。
     - 物品模型仍指向 `block/turret_trunnion`（沙色）。
   - 换色：主手拿绿色染料右键换绿色，拿黄色或棕色染料右键换沙色。
     - 要求 `mayBuild`；生存模式消耗一份，创造模式不消耗；颜色已经一样就 PASS。
     - **在激活炮塔上拒绝换色并提示**：构件里的占位格还是激活时的状态，换了真方块会和画出来的对不上。
     - 放在现有扳手 / 空手切换逻辑之前，只认主手（L10）。
   - 资源：`python tools/ai/gen_turret_trunnion_art.py --mod`（现在不带 `--paint`），一次写出 `turret_trunnion`（沙色）、`turret_trunnion_green`、`turret_trunnion_cradle` 三个模型和三张贴图（`d537192d`）。
   - 旧数据读入：
     - 原版区块调色板、Create 构件和蓝图里的方块状态，缺少的属性都按默认值补；
     - JRN-1 的 `CampaignStateNames` 用 `BlockStateParser` 按名字解析，名字里没有 `paint` 时也取默认值。
     - 两处都应得到 `tan`。在离线测试里加一条：用不带 `paint` 的名字（如 `radaraddon:turret_trunnion[carried=false,facing=north]`）解析，得到 `paint=tan`。
2. **反向和竖直的炮要定一种处理，写进第 3 段。**
   - 现状：`assembleGun` 只拒"不同轴"，所以炮口反着（同轴反向）、以及竖直搭的炮（`along` 为 UP / DOWN，`isHorizontal()` 为假，判定被跳过）都能装上。
   - 问题一（反向）：卡里定"摇架按炮的方向画"，炮反着时摇架整体转 180°。固定的齿轮箱和小齿轮在耳轴朝向的左侧，齿弧却转到右侧（液压站那边），咬不上，违反建模卡"动作保持连接"。
   - 问题二（竖直）：竖直的炮 `toYRot()` 没有意义（UP 得 270），摇架也画不了竖直；P2 的 `pose()` 同样没为它设计（8.10 漏查，记低）。
   - 建议：`assembleGun` 改为要求 `along == facing()`，否则提示"炮口要朝耳轴指向的方向"。一行判定，同时排除反向和竖直；渲染就可以一律按 `facing()` 画。
   - 这要放开"不许碰装炮逻辑"里的这一行，请整合会话批。
   - 不批的话：第 3 段要写清反向时齿弧不咬合、竖直炮怎么画（或者不画摇架），并作为已知限制交用户。
   - 第 4 段第 3 条随之改成"反着搭 / 竖着搭 → 拒装并提示，原方块不动"，回归测试改成在"只判同轴"的版本上失败。
3. **摇架要有分面明暗。**
   - `ModelBlockRenderer.renderModel` 不像区块网格那样按面方向乘亮度，配 `RenderType.cutout()`（区块层类型）画出来是平的：顶面和侧面一样亮，和 CBC 炮、固定炮架都对不上。Create / CBC 在渲染器里画部件，是 `SuperByteBuffer` 自己把漫反射乘进顶点色。
   - 改法：用实体格式的 `Sheets.cutoutBlockSheet()`，由实体着色器按法线算明暗，原版在区块外画方块模型也是这样；或者自己按面乘亮度。
   - 第 4 段第 1 条加一句：截图里摇架顶面和侧面明暗不同。
4. **光照取位写清。**
   - 不在炮塔上：取炮那一格（`pos.above()`，摇架大部分在那一格）的光照，和炮实体一致，不用传进来的本格光照。
   - 在炮塔上：卡里的"枢轴点"写明是炮那一格的中心，即 `Vec3.atCenterOf(gunCell())` 经 `TurretFrames.point` 换算。在船上，这个点和炮实体同在船坞坐标，取到的光照一致，是对的。

### 8.2 对四个取舍的意见
- **tan = 沙色**：同意，生成器和 README 就是这个命名。
- **`ModelEvent.RegisterAdditional` 加原版模型渲染器，不动 `RadarPartialModels` / `ClientSetup`**：同意。
  - Forge 47 的 `ModelManager.getModel(ResourceLocation)` 能取到额外登记的模型。
  - 注意：用 `@Mod.EventBusSubscriber(value = Dist.CLIENT, bus = MOD)`，两个事件都在 MOD 总线；类放在 `client` 包、顶层类。
  - Flywheel 开着时，方块实体渲染器照常走，没有冲突。
- **按炮的方向画**：见必改第 2 条。推荐拒装反向和竖直的炮，然后统一按 `facing()` 画；那样"按炮的方向"和"按耳轴朝向"就是同一回事。
- **在激活炮塔上用无限渲染包围盒**：
  - 性能：同意，代价小。被带着转时原格的盒子不再代表实际位置。
    - 无限包围盒只是跳过视锥剔除，距离仍受 `getViewDistance`（默认 64 格）限制。
    - 每个耳轴每帧多画一个约 70 个面的模型，一座车一两个，可以忽略。
  - 两点要写进卡：
    - `shouldRenderOffScreen=true` 会让**所有**耳轴（包括不在炮塔上的）进全局列表，每帧都画、不做遮挡剔除。建议只在被炮塔带着时返回 true（`TurretFrames.live`），其余按普通方块实体处理。
    - 船上的耳轴在船坞坐标里，全局列表加上 VS 的距离判定是新组合。第 4 段第 4 条要在倾斜的 VS 船上做（现有 P 场景就是），并加一条"走开 40 格再回来摇架还在"。
  - 光照取位见必改第 4 条，取法本身正确。

### 8.3 其他（不阻开工，执行时顺手）
- 第 2 段"耳轴目前没有带插值的取值方法"属实。`pitch(float)` 用 `servo.value(0, partial)`；客户端跟随器每刻推伺服，插值取上一刻到这一刻，和座圈的 `yaw(float)` 同法。
- 构件里的占位格**不会**再画一份摇架：Create 只在方块带 NBT 时才在客户端建方块实体（`Contraption.readBlocksCompound`），而 `TurretContraption.addStandIn` 的 NBT 为空。这一点建议在第 2 段写成已证事实，并在第 4 段第 4 条截图里确认只有一份摇架。
- 碰撞 / 选择形状用 `box(0, 0, 0, 16, 8, 16)` 偏保守（实际只有底板和两个箱子），可以接受。`propagatesSkylightDown=true` 对 8 px 高的方块可以。
- 没装炮时摇架悬在空中，用户在 v3 预览里看过，接受。
- 第 4 段第 7 条的基线写成"第 23 轮 118 项、`--mutate` 22 / 22"（当前分支头），与第 5 段对得上。

### 8.4 代码审查（审查会话，11-18，`c20d9b1f`）
**结论：代码通过；合线前置是 TURRET-L1 查清船上固定炮架偏暗的根因（整合会话 11-18 定，见下面的低项更正）。** 没有阻断、高、中项；三处偏离卡面的地方都同意。

- **逐项核对**：
  - **渲染器 `TurretTrunnionRenderer`**：
    - 姿态顺序：炮塔转角（同 `RcwsStationRenderer`）→ 绕方块中心转到 `facing()` → 绕炮轴 (0.5, 1.5, 0.5) 按 `pitch(partial)` 俯仰。
    - 朝向角 `180 − toYRot()`：北 0、东 −90、南 180、西 90，用右手定则逐个验算都把朝北的模型转到对应方向。
    - 俯仰：绕 +X 正转时 −Z 抬起，所以正角 = 炮口抬起，对。
    - 光照取炮那一格；被炮塔带着时取该格中心经 `TurretFrames.point` 换算后的位置。
    - 用 `Sheets.cutoutBlockSheet()`，截图 `trunnion-3-close-tan.png` 里顶面和侧面明暗不同。
    - 先判活世界；缺模型只警告一次（静态标志只在客户端，可接受）。
  - **`TurretTrunnionClient`**：MOD 总线、只在客户端、顶层类；`RegisterAdditional` 加上渲染器注册；没有动 `RadarPartialModels` / `ClientSetup`。
  - **`TurretTrunnionBlock`**：
    - `paint` 默认 `tan`；染料逻辑排在 L10（只认主手）之后、扳手 / 空手切换之前。
    - 颜色已一样 PASS；激活炮塔上拒绝并提示；生存消耗一份、创造不消耗。
    - 同方块 `setBlock` 不会移除方块实体（`onRemove` 只在换了方块时处理）。
    - `noOcclusion`；形状和碰撞都是 8 px 的 `FIXED`；`getShadeBrightness` 返回 1，`propagatesSkylightDown` 返回 true。
  - **`TurretTrunnionBlockEntity`**：`along != facing()` 才拒装（整合会话已批）；`pitch(float)` 只读；渲染包围盒只在被带着时无限，平时外扩 2 格。
  - **资源**：三个模型和三张贴图与 `gen_turret_trunnion_art.py` 的输出逐字节一致（本会话用生成器重算对比）。方块状态 16 个变体：`carried=false` 时按涂装选模型，东 / 南 / 西分别 `y` 90 / 180 / 270；`carried=true` 一律空模型。物品模型仍指向沙色。两份语言文件的新键都在，JSON 合法。
- **证据**：
  - 本环境在 `c20d9b1f` 上：`test_turret_pure.sh --mutate` 50 过、变异 22 / 22。
  - 试合并 `integrate-20261014@4a2b16a5`（已含本分支到 `d537192d`）无冲突。
  - 第 26 轮日志 138 过、0 失败。
  - 第 27 轮旧代码对照正好 3 项失败：`V shape` 去掉 `noOcclusion` 后失败，`V refuse` 两条在只判同轴的代码上失败；回归测试有效。
- **三处偏离，裁定同意**：
  1. 第 2 条用铸铁炮代替钢制炮：摇架只依赖药室和炮管截面，CBC 两种材质的截面相同（药室整块，炮管 2..14）；钢制炮留作游戏内检查项。
  2. 反向 / 竖直 / 炮塔里用 CBC 机关炮：拒装判定和炮的种类无关，测的是同一行；竖直大炮因为没有炮尾块装不成，测不到这一行，换机关炮合理。
  3. 第 9 条有五种情况是服务端直接调 `use`：换色逻辑全在服务端那一半，客户端只在颜色相同时返回 PASS、其他染料情况先返回 SUCCESS 等服务端决定；真按键已覆盖"绿色换绿"和录像里的两次换色，可以接受。
- **低，记 TK-022 即可**：
  - 原版判断"是否画在屏幕外"是在区块段重建时算的，不是每帧算。激活 / 收起都会改 `carried`，触发区块段重建，正常会跟上。万一重建早于客户端座圈登记，这一轮仍按普通方块实体处理；包围盒是无限的，只在原格那一段整个不可见时才会丢一帧。第 4 条"走开 40 格再回来"已过。
  - ~~倾斜船上固定炮架偏暗：P1 起就有，不是本卡引入的~~ **更正（11-18）：这句没有证据，撤回。**
    - 执行会话指出：同一张截图里构件的整块橡木板是亮的；P2b 之前耳轴也是整块，改成 `noOcclusion` 的非整块之后才偏暗。所以有可能是本卡带出来的。
    - 可能的机理（未证）：
      - 方块网格里，贴着方块边界的面取相邻那格的光，整块方块的外露面都是这样，所以亮；
      - 非整块模型里不贴边的面（立柱、齿轮箱、液压站的大部分面）取方块自己那一格的光，而占位格那一格在构件或船坞里被炮塔包着，可能是暗的；
      - 摇架取的是真实世界里炮那一格的光，那一格的炮塔方块都已搬进构件，是空的，所以偏亮。
    - 根因由执行会话按 TURRET-L1 卡（`b4eeb395`）读那三个光照值来定。整合会话已把 L1 定为 P2b 合线的前置：查明是本卡带出的就修，修完本会话只复核增量；查明是 P1 就有、与本卡无关，整合会话直接合 P2b，L1 另排。
  - 船上截图里炮塔顶的紫黑格子是第 1b 阶段测试用的替身留位方块（`TestLiveBlock`，测试 jar 里没有模型），不是缺失贴图的问题。
- **第 6 段"没验"里的蓝图 / 入库读法**：审卡时已经读码查清（`NbtUtils.readBlockState`，按名字存，缺的属性取默认值）。改记为"读码已验，实机待验"。
- **运行待验**：
  - 整模组 gradle 编译；
  - 光影包下摇架和炮的明暗；
  - 钢制炮和附属模组的炮；
  - 用户整合包里的实际观感。

### 8.5 TURRET-L1 增量复核（审查会话，11-18，`13601199`）
**结论：通过，P2b 连同 L1 可以合线。** 这样就满足了整合会话"L1 查清后再合"的前置。
- 改动：只在生成器 `model()` 里给带物品显示的模型（即两个固定炮架模型）加 `"ambientocclusion": false`，然后重新生成这两个模型；没有 Java 改动，吊机光照文件没动。本会话用生成器重算对比：三个模型、三张贴图都与提交的逐字节一致，摇架模型不带这一项。
- 证据：
  - `L1 light` 读数：耳轴原格、上下四周、被带到的格子天空光都是 13 到 15，排除了世界光照。
  - 对照图 `l1-ship-before-after.png`：同场景同机位，固定炮架由发黑变成正常的沙色。
  - 第 30 轮 139 过、0 失败。
- 机理：伸出本格的立柱在平滑光照下，角点采到旁边不透光格（船上场景里是测试用的替身留位方块）的 0。对照实验支持这个推断；地面专门场景没能单独复现，卡里照实写了，可以接受。
- 副作用：固定炮架在任何地方都改成平直光照，面的方向明暗还在，观感稍硬，可以接受。已写进美术 README 和建模卡，作为"伸出本格的非整块模型"的通用经验。
- 更正 8.4：8.4 的低项第二条已在上面撤回；这里确认是 P2b 带出的回归，已修。

