# AIRC-VIS-1 开光影时干舱里不再看到海面；原版路径的遮罩与状态复核

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：已过审（Fable 11-23，A/B/A2/B2），待整合合并；默认 off，实机清单见 6.8
- 来源：[AIRC-VIS 审查与路线](../reviews/2026-11-23-airc-visual-review-and-roadmap.md)（GPT，静态审查，在 `feat/airc-p1@a87773377`）第 2 段 VIS-1；后续阶段（VIS-2…5）**本卡不做、暂不拆卡**
- 执行：Claude Opus 5.5（新会话）；允许替代：无
- 准入：能推送 GitHub；能按 TK-017 在容器里跑真游戏（Forge 47.2.0 + VS + Create，软件渲染）出截图
- 审查：Claude Fable（AIRC owner）——只审光影 / GL 状态 / 渲染阶段这部分；其余自检
- 基线：`integrate-20261014@32a5f746b`｜分支名：`feat/airc-vis-1`
- 部署：本卡不部署；合并整合线后由 Grok 4.6 部署
- 相关技术卡：[TK-017](../../../工作经验/tech/TK-017-real-game-test-in-container.md)（容器真游戏、`/radar_airc`）；`client/ShaderPipelineCompat` 类头注释（光影管线硬约束）
- 不许碰：`AircFlow` / `AircCarry` / `VsFloodInducer` / 浮力与水量；`radaraddon:airc` 协议；Registry ID / NBT / SavedData；`vs2/` 下 5 个锁哈希的类；`ShaderPipelineCompat` 已有方法的行为（可加方法）

## 1 目标与玩家可见结果
开着 Oculus + BSL 光影，站在水线以下的干舱里：看不到一张海面横在舱里；透过舷窗仍能看到舱外的海；舱里真有积水时照常看到积水。不开光影时现状不变坏。

## 2 已证事实（`integrate-20261014@32a5f746b`，Fable 11-23 核对）
- `airc/client/AircWaterRender.java:174`：`mask()` 遇 `ShaderPipelineCompat.packInUse()` 或 `shadowPass()` 直接返回——**开光影时没有任何遮海面的手段**。这是本卡要补的缺口。
- 同文件 `:228-237`：原版路径是“只写深度、不写颜色”的一遍（Position 着色器，`depthMask(true)`、`colorMask(false…)`、`disableCull`），`finally` 里恢复 colorMask 与 cull；**没有恢复 depthTest / depthMask 到进入时的值**。
- `airc/client/AircClientEvents.java:72-84`：`AFTER_TRANSLUCENT_BLOCKS` 画船外水；`AFTER_BLOCK_ENTITIES` 先 `water()` 再 `mask()`（顺序有注释说明原因：反过来舱里的水会被遮罩挡掉，用户实机见过）。
- `AircWaterRender.java:271`：`water()` 只挡 shadow pass，开光影时照画；`:329-332` 画水时关深度写入。
- `AircClientEvents`：600 帧均值 >1 ms 才打日志，只计 CPU。
- 审查文档里“多项历史问题已修”的说法成立（见 `2026-11-16-airc3a-dry-cabins.md`）；它列的现象**不得当作现存 bug 逐条重开**，以本卡实测复现为准。文档中的 BSL 版本号、“每船 ≤0.3 ms”未核对，不作依据。
- 光影管线硬约束（`ShaderPipelineCompat` 类头）：主画不在 FBO 0；不绑 0 号、不 resize 主 RT、GUI 开着不 `renderLevel`；动了 FBO 要写回。

## 3 设计（定死）
分两步交，各自一个提交，第一步出结论后**先报审查者再做第二步的光影部分**。

**步骤 A：试验（spike），只加开关，不改默认行为**
- 加配置 `airc.maskWithShaders`（默认 `off`，取值 `off | depth`），客户端命令 `/radar_airc mask <值>` 可临时切换。
- `depth`：开光影时也走现有“只写深度”一遍（去掉 `packInUse()` 这道门，仍挡 shadow pass），阶段不变（`AFTER_BLOCK_ENTITIES`）。
- 在 TK-017 台架装上 Oculus + BSL 拍图（软件渲染跑不动光影就如实写“容器不可验”，把步骤 A 的包交用户实机拍）。要回答的三问，写进卡第 6 段：
  1. 海面在干舱里消失了吗？舷窗外的海还在吗？
  2. 遮罩平面处有没有副作用：一条水雾/变色带、阴影或环境光遮蔽印子、景深/反射错位、黑块。（原因预期：这遍深度进了光影的“不含半透明的深度图”，后处理按它算雾。）
  3. 有没有 GL 错误、黑屏、退出界面后整屏黑。
- **不许**为了第 2 问去写第二套遮罩（模板缓冲、改光影包着色器、往半透明阶段前塞 Mixin）；这些是下一张卡的候选，本卡只把现象和截图交上来由审查者定。

**步骤 B：原版路径复核（不依赖 A 的结论，可先做）**
- `mask()` 与 `water()` / `outside()`：进入时读 depthTest、depthMask、blend、cull、colorMask，退出时原样还原（现只还原了一部分）。用 `GlStateManager` 的现值读取，不假设默认值。
- 顺序“先 `water()` 后 `mask()`”不许改。
- 不加新渲染阶段，不改 `OFFSET`、`LEVEL_WITH_SEA` 等数值，除非第 4 段某条验收不过且能指到具体行。

**明确不做**：水面材质、波纹、漏水形态、晃荡、性能重构（VIS-2…5）；任何物理与网络改动；全量透明排序。

## 4 验收（不许删改；要改先在卡上申请）
1. 不开光影，干舱沉到水线下、舱内有一扇舷窗 → 舱里无海面，窗外有海，舱内积水可见；与基线同机位截图逐张对比无变坏。证明：TK-017 截图前/后各 3 张（舱内平视、俯视舱口、窗外）。
2. 步骤 B 的状态还原：加一条离线或台架断言——`mask()`、`water()`、`outside()` 各自前后五项 GL 状态相同；在旧代码上该断言失败（贴输出）。
3. `maskWithShaders=off`（默认）开光影 → 行为与基线逐字节相同路径（`mask()` 仍早退）。证明：代码路径 + 一张截图。
4. `maskWithShaders=depth` 开 BSL → 第 3 段三问逐条有答案，各附截图；容器跑不了光影则写明，并列出给用户实机的拍图清单（机位、开关、要看什么），状态标“运行待验”。
5. 光影下进出雷达/GPS 等本模组 GUI 各一次后回到世界不黑屏（`depth` 开着时）。容器不可验同上处理。
6. shadow pass 里不画遮罩、不画舱水（日志计数或断点证明一次）。

## 5 自检（交付前逐条勾）
- [x] 已推送，提交号：B `af6887f0`，A `acb08ff5`，台架与截图见 6.6
- [x] 编译通过：仅 TK-017 容器（airc 包真源码 + 替身，javac 官方名 + ART 改 SRG，无 error）；整模组 Gradle 未跑（容器无 libs）
- [x] 验收 2 的断言在旧代码上失败（6.2）
- [x] 报告分清（6.5）
- [x] 默认行为未变（`maskWithShaders=off`，6.3）

## 6 结果（执行者填）
台架：TK-017 容器，Forge 47.2.0 + VS 2.3.0-beta.10 + Create 0.5.1.j，llvmpipe；光影轮另加 Oculus 1.8.0 + Embeddium 0.3.31 + BSL v8.4.02.2（Modrinth，sha512 已核）。场景：两舱木船浮在海上，后舱干（两侧舷窗、顶部通风口），之后凿穿前舱底使其进水。机位 A 后舱平视，B 从上方俯视通风口，C 后舱看舷窗，D 进水的前舱。

### 6.1 不开光影（验收 1）
`shots/1-noshader-base-vs-new.jpg`（上排基线，下排新代码，A1/B1/C1/D1/A2）：干舱里没有海面，窗外看得到海，前舱积水可见；与基线相比没有变坏。两轮船的姿态并不逐帧相同（物理不确定），所以只能逐张看，做不到像素对比。

### 6.2 GL 状态断言（验收 2）
探针（`vis1/AircVisProbe.java.txt`）：先用 RenderSystem 设三组非默认状态，然后调 `water()`、`mask()`、`outside()`，前后各用 glGet 读一次五项状态比较。
- 基线代码 `2e9d6733`：`state checks that drew 36, failed 30`。例：`STATE mask pattern 0 drew=true same=false | before depthTest=true depthMask=false blend=true cull=false colour=1110 | after depthTest=true depthMask=true blend=true cull=true colour=1111`；`STATE water pattern 0 … after depthTest=false depthMask=true blend=false …`
- 新代码：无光影 54/54 相同，`failed 0`；BSL 下 15/15 相同，`failed 0`。

### 6.3 `maskWithShaders=off`（验收 3）
代码路径：`off` 时仍走 `packInUse()` 早退，与基线相同。只多了一处：shadow pass 判断提前，并在那里 +1 计数（早退结果不变）。截图见 `2-…jpg` 第一行（S0A/S0B/S0C）：BSL 下海面横穿整个干舱，问题照旧复现。

### 6.4 `depth` + BSL 三问（验收 4、5、6）
`2-…jpg` 第二行是 `depth`（S1A/S1B/S1C）；第三行依次是 GUI 后的 S1Agui、进水的 S1D、关光影后的 O1A。`3-…jpg` 是同一机位 A 的三张：off、depth、GUI 后的 depth。
1. **海面消失了吗**：大部分消失，舱中间地板干净；舷窗外的海仍在（S1C）。**但没有全消**：两侧墙根还剩几块半透明海面（深蓝，带反光，看着是海面本身，不像雾）。GUI 后那张剩得更多，门洞到右墙有一条（S1Agui）。不开光影时同一遮罩是干净的。
2. **副作用**：没看到水雾带、变色带、黑块，也没看到遮罩平面上的阴影或 AO 印子；景深 / 反射错位看不出（BSL 默认没开景深）。主要问题就是上面那几块残留。
3. **GL 错误 / 黑屏**：日志里没有 GL 错误（注意没开 GL debug 输出，这条证据弱）。不黑屏；开关 GUI（原版聊天界面）后回到世界也不黑（S1Agui）。本模组的雷达 / GPS GUI 不在台架里，**运行待验**。
- 验收 6：BSL 下 15812 次阶段事件里有 896 次处在 shadow pass，`AircWaterRender.shadowSkips` = 230（遮罩和舱水在 shadow pass 里都早退）。
- Oculus 装着但没开光影（中途用 API 关掉）：`packInUse=false`，走的是原版路径。但那时船已经倾覆（横倾 90°），O1 这组截图不能当对照，没重拍（token 紧）。

### 6.5 分级
- 编译通过：容器（airc 包 + 替身）。整模组 Gradle：待 Grok 整合编译。
- 运行已验（容器，软件渲染）：验收 1、2、3、6；验收 4 的现象（llvmpipe 上的 BSL）。
- 运行待验（实机、真显卡、BSL）：验收 4 的残留在真显卡上是否一样；验收 5 用本模组 GUI；默认 `off` 在用户整合包里不变。
- 实机拍图清单（给用户）：整合包开 BSL，船沉到水线下、舱里有舷窗。① `/radar_airc mask` 看当前值；② 在 `off` 和 `/radar_airc mask depth` 下各拍舱内平视、俯视舱口、窗外三张；③ `depth` 下进出雷达和 GPS GUI 各一次，再拍一张。重点看：海面是否全消、墙根是否有残留块、有没有雾带或黑块。

### 6.6 台架与产物
`tools/ai/airc/realvs/vis1/`：驱动、探针、构建和运行脚本（`.txt`）、`Pub.java`（只把 `BlockEntityType$BlockEntitySupplier` 改成 public，代替 AT），截图在 `shots/`。
- 台架发现的真 bug（已修）：`defineInList(..., List.of(...))` 在配置缺这个键时，Forge 用 `contains(null)` 检查会抛 NPE，**游戏启动即崩**。已改用 `Arrays.asList`。
- 客户端命令 `/radar_airc mask …`：客户端自己处理（`handled true`）；`/radar_airc here` 不在客户端树里，Forge 转交服务端（`handled false`）。

### 6.7 审查者补项（Fable 11-23）
**A2，验证波浪猜测**：加了客户端临时量 `/radar_airc mask offset <格>`，只在开光影且 `depth` 时起作用，不写进配置文件。BSL 下同一机位 A 各拍一张，见 `shots/4-…jpg`（从上到下依次是 0.004 / 0.05 / 0.15 / 0.3）：
- 0.004：残留一大片海面；0.05、0.15：干净；0.3：**出现新的伪影**，地板像泡在水里、有折射，仰看图（`5-…jpg` 右）水线处还有一条暗带和一片白雾。
- 结论：残留随偏移变大而消失，**支持“光影水面波浪位移”这个根因**。但每档只拍了一帧，波浪又在动，证据偏弱；0.3 的伪影说明偏移不能随便加大。
- 按审查者规则（能消净的最小档 × 1.5）：常量 `SHADER_OFFSET = 0.075`，只在开光影且 `depth` 时用；不开光影仍是 `OFFSET = 0.004`，`LEVEL_WITH_SEA` 不变。复拍见 `6-…jpg`：0.075 下 A 两帧都干净；舱内仰看水线以上的玻璃（E），能看到天，没多挡东西；舷窗外的海还在（C）。
- 真显卡上的波浪幅度可能不同（BSL 波浪设置也能调），**运行待验**。

**B2，服务端命令**：先让玩家拿到 OP（`PlayerList.op`，权限 2）。`/radar_airc` 回船舱摘要，`/radar_airc here` 回 feet/eyes，`/radar_airc drain` 回 `0 ships emptied…`。这三条客户端都返回 `handled false`，转给了服务端，服务端都答了；`/radar_airc mask` 在客户端自己处理（`handled true`）。
- 注意：玩家权限为 0 时，服务端对这三条都回 `Unknown or incomplete command`，原因是服务端的 `hasPermission(2)` 门，与客户端注册的根无关（同一轮里从服务端自身命令源执行，正常返回）。

### 6.8 给用户的实机清单（真显卡 + 整合包里的 BSL；Fable 11-23 过审后定）
船沉到水线以下、舱里有舷窗，输入 `/radar_airc mask depth`（偏移默认 0.075），然后看：
1. 干舱里的海面是否消失；
2. 墙根有没有残留的海面（有的话依次试 `/radar_airc mask offset 0.1`、`0.15`，报出能消净的那个数）；
3. 水线处有没有雾带或暗带；
4. 进出雷达、GPS 界面后回到世界，是否黑屏；
5. 舷窗外的海是否还在。

默认是否改成 `depth`，等用户实机回报后由 Fable 定，届时另提一个一行的改动。VIS-2 及以后的阶段本卡不做。

## 7 猜测与未决（不是事实）
- （执行者 11-23，已由 6.7 A2 支持，非定论）`depth` 下墙根的残留可能来自 BSL 的水面波浪顶点位移：位移超过了 `OFFSET=0.004`，海面在有的地方升到遮罩平面以上。GUI 前后残留的位置不同，也符合这个猜测。未验证，候选做法由审查者定（本卡不做）。
- 只写深度的一遍在 BSL 下大概率能挡住海面，但会在“不含半透明的深度图”上留下一块平面，后处理可能在那里画出雾带——所以默认关、先看图。
- 若副作用不可接受，候选是把遮罩挪到光影复制那张深度图之后、半透明地形之前（需要 Mixin，顺序依赖 Oculus），另开卡。
