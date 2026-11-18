# 光影包下每类绘制落到哪个程序：受光、裁剪、阴影

- 状态：源码与字节码已核实；画面后果未实机验证
- 适用范围：客户端渲染；Oculus 1.8.0 + BSL v8.4，Forge 1.20.1；最后核验 2026-11-14
- 检索词：光影 BSL Oculus 标记随视角变亮变暗 偏橙 照明弹投影 曳光影子 低透明度消失 屏幕发白 gbuffers
- 来源：[SHD-2 任务卡](../../docs/ai/tasks/2026-11-14-shd2-bsl-polish.md)（落点总表、盘点、风险排序）；前卡 [bsl84](../../docs/ai/tasks/bsl84.md)

## 事实与根因
- Oculus 只在“世界渲染中且主目标已绑定”时把原版着色器换成光影程序。自有 FBO、GUI、HUD、`AFTER_LEVEL` 仍是原版着色器。
- BSL 的 basic、textured、entities、block 程序全部**受光**：按法线、阴影图、光照图算。全亮光照图不是自发光，夜里白色会偏暖、蓝色变暗。只有 `eyes`（spidereyes）和信标光束程序不受光，而且把颜色乘 4；方块实体批次里的 `eyes` 又会落回受光的 block 程序。
- 透明度：实体半透明、文字、粒子、方块实体批次一律丢弃 ≤0.1 的片元；PositionColor 落到 basic 后透明度不低于 50%；实体实心程序不做透明度测试（上轮软透明标记选它的原因）。
- 法线：光影程序用 `transpose(inverse(mat3(模型视图)))` 乘顶点法线。世界阶段事件里位置已乘相机旋转、模型视图是单位阵，此时写常量 (0,1,0) 等于“相机的上方向”，亮度随俯仰变。
- 阴影阶段只重画实体和方块实体，不触发世界阶段事件；BSL 的阴影程序只看贴图透明度、不看顶点透明度，所以经渲染器画出的光晕、曳光、光斑会投实心影子。
- Oculus 的 G 缓冲用的就是主目标的深度贴图，光影下读主目标深度是真实场景深度；主目标的**颜色**要等 `renderLevel` 返回后才是成品。

## 修复与无效尝试
- 软透明世界标记：`WorldUpNormal` 按本帧视图旋转和模型视图给出“解析后是世界向上”的法线，不改程序选择。
- 纯发光几何：经 `LightOnlyLayer.buffer(...)` 取 buffer，阴影阶段丢弃顶点；模型本体照常投影。
- 自发光（世界标记、屏幕）：BSL 的不受光程序会把颜色放大到饱和（25% 灰显示约 80%），必须按 `PackEmissive` 反推后再送；自绘用 `ImmediateMeshGuard.worldGlow`（eyes 程序），方块实体里的屏幕用 `ScreenGlow.buffer`（信标程序，是批次里唯一不受光的）。只对包名含 bsl 的光影启用。
- 全亮的烟粒子：光影下经 `PackSmokeLight` 改吃环境光；火焰、火花、曳光保持全亮。
- 不要做：把标记换回 PositionColor（透明度变 50% 以上）或 PositionTexColor（低透明度被裁）；指望全亮光照图得到自发光；在方块实体批次里用 `eyes` 求自发光。
- 误判记录：曾推断“光影下主目标深度是空的，热像会坏”，字节码证明不成立。

## 下次如何验证
1. 新增世界内绘制先对任务卡第 2 段的落点表，确认透明度阈值和是否受光。
2. 跑 `tools/ai/test_bsl_world_normal.py`、`test_bsl_light_layers.py`、`test_bsl_emissive.py` 和上轮五项（都要 `--oculus`、`--bsl` 指向安装文件）。
3. 实机：BSL 开，平视与俯视同一标记亮度应一致；照明弹、CIWS 曳光不在地面投影；BSL 关画面不变。以上实机步骤尚未执行。
4. 容器里也能跑 Oculus + BSL 录像（[TK-017](../tech/TK-017-real-game-test-in-container.md) 光影一节），但要用真 `ShaderPipelineCompat`，替身测不到光影分支。

## 定位入口
`client/WorldColorBuffer`、`WorldUpNormal`、`LightOnlyLayer`、`PackEmissive`、`ScreenGlow`、`ShaderPipelineCompat`、`ImmediateMeshGuard.worldColor`。
