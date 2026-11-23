# AIRC-VIS-1 开光影时干舱里不再看到海面；原版路径的遮罩与状态复核

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：已审（待开工）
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
- [ ] 已推送，提交号：
- [ ] 编译通过（命令 + 输出末几行）
- [ ] 验收 2 的断言在旧代码上失败（贴输出）
- [ ] 报告分清：编译通过 / 运行已验（容器，软件渲染）/ 运行待验（实机、真显卡、BSL）
- [ ] 默认行为未变（`maskWithShaders=off`）

## 6 结果（执行者填）

## 7 猜测与未决（不是事实）
- 只写深度的一遍在 BSL 下大概率能挡住海面，但会在“不含半透明的深度图”上留下一块平面，后处理可能在那里画出雾带——所以默认关、先看图。
- 若副作用不可接受，候选是把遮罩挪到光影复制那张深度图之后、半透明地形之前（需要 Mixin，顺序依赖 Oculus），另开卡。
