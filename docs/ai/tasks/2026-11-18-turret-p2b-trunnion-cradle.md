# TURRET-P2b 炮耳轴 v3 美术上游戏：固定炮架 + 随炮俯仰的摇架 + 两种涂装

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：草稿（待审卡；11-18 按整合会话正式派工的范围改过一次：加两种涂装）
- 来源：策划卡 [PL-023](../plans/PL-023-turret-loader-20261118.md) Q4；用户 11-18 对 v3 "就这样吧"；涂装"可能两个颜色都保留"→ 两种都上，默认沙色（整合会话 11-18 正式派工）
- 执行：turret-loader 执行会话（写 P1 / P2 的同一会话）；允许替代：无
- 准入：推送 GitHub；能跑容器真客户端并录像（`tools/ai/turret/realgame/`，TK-017）
- 审查：整合会话指定的 Opus 会话（先审卡，再审代码）；不是执行会话
- 基线：`feat/turret-loader@d537192d`｜分支名：`feat/turret-loader`（继续同一分支）
- 部署：本卡不部署；合并整合线后由 Grok 4.6 部署
- 相关技术卡：[TK-022](../../../工作经验/tech/TK-022-turret-ring.md)（炮塔 / 耳轴）、[TK-ART-001](../../../工作经验/tech/TK-ART-001-minecraft-pixel-materials.md)（像素材质；邻面剔除教训）、TK-017（容器真客户端）、TK-005（两层旋转不嵌套）
- 不许碰：Registry ID、存档键、网络包；`TurretTrunnionBlockEntity` 的装炮 / 开火 / 姿态逻辑；blueprint、rcws、crane、destruction 下的文件；`turret_trunnion_carried` 空模型；`campaign/CampaignStateNames`（JRN-1，只核对不改）；`RadarPartialModels`、`ClientSetup`（共享文件，本卡用自己的客户端类，不往里加）

## 1 目标与玩家可见结果
耳轴从"Create 外壳贴图的占位整块"换成 v3 模型：一格里是沙色的固定炮架（底板、两根轴承座立柱、高低机齿轮箱、液压站）；枪炮钢灰色的摇架夹着炮，**炮仰多少摇架就仰多少**，炮塔转动时摇架跟着炮塔走。没装炮时摇架水平停在耳轴朝向上。放下是沙色；手持绿色染料右键变绿色，黄色或棕色染料右键变回沙色，消耗一份染料（创造模式不消耗）。摇架两种涂装下都是同一个灰色模型。

## 2 已证事实（文件:行号；R = `src/main/java/com/yourname/radaraddon`，A = `src/main/resources/assets/radaraddon`）
- 现有方块：`R/turret/TurretTrunnionBlock.java:38-43`（`strength(4,12)`、`dynamicShape()`，没有 `noOcclusion`）；形状 `:71-79`：在激活炮塔上（`TurretFrames.live`）为空，否则整块。
- 方块状态 `A/blockstates/turret_trunnion.json`：`facing × carried`；`carried=true` 用空模型 `turret_trunnion_carried`（炮塔转起来时由构件里的占位格画 `turret_trunnion`）。模型朝北 = 炮口方向，其余朝向靠 `y` 旋转。
- 仰角：`TurretTrunnionBlockEntity.pitch()`（度，上为正，服务端伺服为准，客户端 `CraneRigFollow` 跟随）；伺服有带插值的 `CraneRigServo.value(0, partialTicks)`（座圈的 `yaw(float)` 就是这么取的，`R/turret/TurretRingBlockEntity.java:139-142`）。耳轴目前**没有**带插值的取值方法。
- 炮的方向：装炮只要求炮身轴线与耳轴朝向同轴（`TurretTrunnionBlockEntity.assembleGun` 的 `along.getAxis() != facing().getAxis()` 判定），**炮口可以与耳轴朝向相反**。CBC 仰角符号见 `pitchSign(along)`。炮的枢轴 = 耳轴上方一格的中心（方块内坐标 0.5, 1.5, 0.5）；美术 README 的炮轴 y 24 px、z 8 px 与此一致。
- 炮塔转动时的画法：`TurretFrames.renderTurn(level, pos, partial)` 返回 `{枢轴相对本格的 x, y, z, 转角}` 或 null（`R/turret/TurretFrames.java:130-137`）；用法见 `R/client/RcwsStationRenderer.java:44-49`（平移到枢轴、绕 +Y 转 −角度、平移回来）。
- 美术：`tools/ai/gen_turret_trunnion_art.py --mod` 一次写三个模型各配一张贴图：`turret_trunnion`（沙色，沿用原名）、`turret_trunnion_green`、`turret_trunnion_cradle`；涂装名里沙色 = `tan`。方块状态、物品模型、渲染器归本卡。README 的建议做法：一个方块一个物品、加状态 `paint`、染料换色、不新增注册 ID。
- 现有状态定义：`R/turret/TurretTrunnionBlock.java:44-49`（`FACING`、`TurretRegistry.CARRIED`）。激活炮塔时构件里的占位格取的是真方块当时的状态（`R/turret/TurretAssembler.java:95-97` 只把世界里那份改成 `carried=true`），所以占位格会带着当时的涂装。
- 存档兼容（要核对的点）：原版读方块状态时，存档里没有的属性取默认值，所以已放下的耳轴读回来是默认沙色；JRN-1 的名字表（`R/campaign/CampaignStateNames.java`，[经验](../../../工作经验/lessons/campaign-state-names-1117.md)）用 `BlockStateParser` 按名字读写，旧名字里没有 `paint` 同样落到默认值；反过来旧版 jar 读到带 `paint` 的名字会解析失败、读成空气——只能往前部署，与 JRN-1 已写明的限制相同。细节与避让尺寸见 [美术 README](../assets/turret_trunnion_20261118/README.md)：固定件不高于 8 px；立柱左右各伸出 3 px；摇架前颈伸进炮管格 6 px、炮尾防护伸进炮尾格 5 px；齿弧和减重孔靠 cutout。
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
     - 平移到 (0.5, 0, 0.5)，绕 +Y 转到炮的方向：装了炮用 `gun().getInitialOrientation()`，没装炮用 `facing()`（模型朝北，转角 = 180 − `toYRot()`，与方块状态的 `y` 旋转同一约定，实现时用四个朝向的截图核对）；平移回来；
     - 平移到枢轴 (0.5, 1.5, 0.5)，绕模型的左右轴（X）转仰角 `be.pitch(partial)`，上为正对应炮口抬起；平移回来。
  4. 画：`blockRenderer.getModelRenderer().renderModel(pose.last(), buffer.getBuffer(RenderType.cutout()), null, model, 1, 1, 1, light, OverlayTexture.NO_OVERLAY, ModelData.EMPTY, RenderType.cutout())`。
  5. 光照：不在炮塔上用传入的 `light`；在激活炮塔上改取被带到的位置的光照——`LevelRenderer.getLightColor(level, BlockPos.containing(TurretFrames.point(level, pos, 枢轴点, partial)))`（原格可能已被车体挡住）。
  - `shouldRenderOffScreen` 返回 true；`getViewDistance` 用默认。

**修改**
- `TurretTrunnionBlockEntity`：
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
1. **模型换上**：单独耳轴（没装炮）四个朝向各一张截图 → 沙色固定炮架 + 水平的灰色摇架，摇架朝向 = 耳轴朝向；贴着耳轴四周和上下放整块方块，邻块朝耳轴的面都在（`noOcclusion` 生效，没有透视）。
2. **摇架随炮俯仰**：装 CBC 钢制炮，命令仰到 +25°、再到 −10°，各停稳后截图：摇架夹着药室、与炮管同一条线；日志里渲染用的仰角 = `pitch()`（差 < 0.1°）。
3. **炮口与耳轴朝向相反**：把炮反着搭（同轴、炮口朝耳轴背面）→ 摇架朝炮口方向，仰起时与炮同向抬起（截图）。这是回归点：只按 `facing()` 画会前后颠倒。
4. **在炮塔上**：耳轴在激活炮塔里，炮塔转到 37°、炮仰 20° → 截图里固定炮架（构件占位格画的）、摇架（渲染器画的）、CBC 炮三者对齐，摇架没有留在原格；炮塔收起后回到原格。
5. **形状**：不在炮塔上时，准星对着耳轴上半格（y > 8 px）点不到耳轴，对着下半格点得到；玩家能站在 8 px 高的面上（日志：`getShape` 的上界 = 0.5）。
6. **回归测试在旧代码上失败**：第 3 条在"朝向只取 `facing()`"的改错版本上失败（贴输出）；第 1 条的"没有透视"在去掉 `noOcclusion` 的版本上失败。
9. **涂装**：放下的耳轴是沙色（截图）；真使用键 + 绿色染料 → 变绿、手里少 1 个（截图 + 日志：状态 `paint=green`、数量 n−1）；再点一次绿色染料 → 不变、不消耗；棕色染料 → 变回沙色；创造模式不消耗；在激活炮塔上点染料 → 提示、不变、不消耗。换色前后 `facing`、装着的炮、仰角都不变。
10. **涂装进炮塔**：绿色耳轴所在的炮塔激活后，转起来的固定炮架仍是绿色（占位格带着涂装）；收起后原格仍是绿色。
11. **旧存档默认值**：用不带 `paint` 的状态 NBT（`{Name:"radaraddon:turret_trunnion",Properties:{facing:"east",carried:"false"}}`）经 `NbtUtils.readBlockState` 读入 → `paint=tan`、`facing=east`；用不带 `paint` 的名字经 `BlockStateParser`（JRN-1 名字表用的那条路）解析 → 同样结果；带 `paint=green` 的状态序列化再解析回来不变。日志各一行。
7. **不退化**：现有容器全套（基线 118 项）仍全过；`test_turret_pure.sh --mutate` 仍 22 / 22。
8. **录像**：一段容器真客户端录像——单独耳轴装炮后从 −10° 仰到 +60° 再放平；用染料换成绿色再换回沙色；随后在炮塔上边转边仰。入库到 `docs/ai/tasks/evidence/turret-p2b/`。
- 游戏内检查项（交整合卡清单）：开光影看摇架明暗是否与炮一致；远处（> 64 格）摇架是否还在；耳轴两侧贴着方块时立柱穿进邻块 3 px 是否可接受。

## 5 自检（交付前逐条勾）
- [ ] 已推送，提交号：
- [ ] 编译通过（容器测试模组的 javac；整模组 gradle 编不了，照实写）
- [ ] 相关测试全跑，各自通过数；失败照实写
- [ ] 回归测试在旧代码上失败（贴输出）
- [ ] 无吞异常；新增静态状态在停服 / 换存档时清理（预计无新增静态状态，"缺模型只警告一次"的标志除外）
- [ ] 协议 / 存档键 / 注册 ID：未改；方块状态属性 +1（`paint`，默认 `tan`）
- [ ] 与整合线冲突文件（`git merge-tree --write-tree origin/integrate-* HEAD`）
- [ ] 没有违反相关技术卡的不变量

## 6 结果（执行者填）

## 7 风险与未知
- 模型朝北时"绕 X 转正角"是抬起还是压低、以及朝向转角的正负，要靠第 2 / 3 条的截图定，不凭推算；卡里只定"上为正 = 炮口抬起"。
- `renderModel` 画出的面按模型自带的分面明暗，可能与 CBC 炮（构件渲染）的明暗略有差别；软件渲染的容器里看不出光影差别，留给游戏内检查。
- 在激活炮塔上用 `INFINITE_EXTENT_AABB` 意味着这类耳轴不做视锥剔除；一座炮塔通常一两个，代价可忽略，但要写明。
- 立柱和摇架伸出本格的部分不参与碰撞和选择；玩家可能觉得"看得见点不到"。
- 方块状态数从 8 变 16；构件里的占位格、蓝图 / 入库里存的状态都会带 `paint`，旧蓝图里没有它时按默认沙色读入（第 11 条只验了原版和 JRN-1 两条读法，蓝图自己的读法若不同要在执行时补查并写进第 6 段）。
- 整模组 gradle 编译与用户整合包里的实际观感：运行待验。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）
