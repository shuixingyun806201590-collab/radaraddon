# VAPOR 动画连续性：凝结云低帧感

- 状态：源码修复、独立审查及隔离回归已推送；完整构建、BSL/原版实机与显卡帧时未运行。
- 来源：用户 2026-12-02：“凝结云的那个动画效果感觉动画帧数很低”。本轮承接用户的渲染排错要求。
- 执行/构建负责人：GPT；独立代码与历史审查：本轮 `vapor_temporal_audit` / `vapor_history`；验证：`vapor_temporal_test`。本环境没有既定 Windows Forge 离线构建与部署目标，构建/部署必须如实记为 NOT_RUN。
- 基线：`fix/farmesh-dh-ownership-cloud-20261202@326c9886df110071e23f0116ba58d47fc8674c26`；源码提交：`5b1b763416f290c3ef697189ab0c8b7e3fa9a036`。同一隔离分支继续；整合线不变。
- 范围：`client/vapor/VaporClient.java`、`VaporPuffs.java`、`VaporPreviewMesh.java`；本卡、专用回归工具/证据、经验索引及自己的交接行。
- 前序：[气动凝结云](2026-11-23-vapor3d-aero-condensation.md)、[VAPOR-2](2026-11-23-vapor2-sheet-vortex-look.md)。[本轮地形/天空云](2026-12-02-farmesh-dh-cloud.md)已另行交付，海面覆盖仍阻塞；本卡是独立的飞机凝结云系统。

## 固定目标与验收

1. 从当前生产表达式在真实 Java 中复现长世界的帧间时间量化，并以相同输入证明修复后保留 partial tick；覆盖 60/144 FPS、tick 边界、重复的暂停帧。
2. 默认 puffs 经真实 `add → draw → prune` 路径，在粒子出生、消散和移动的帧间连续；保持出生时间 `tick - 1 + f`、清理时钟 `tick - 1` 和绘制时钟 `tick - 1 + partial` 的一致性，不能提前一 tick 显现。
3. 删除别的粒子引起数组搬移时，存活粒子的固定旋转不改变；原版与光影两条几何路径均验证。保留现有 VS 每帧渲染变换，不提高气动模型/翼面扫描频率。
4. 时间转成 float 的其他已定位入口，在转型前缩小到有效周期；雾片按整层统一相位，翼尖带按整带共享纹理原点，跨周期不破坏相邻端点的 UV 差。体积模式保持既有 1000 秒周期语义。
5. 记录执行的 Java/顶点替身测试及其边界；完整 Forge 构建、真实游戏、BSL GPU 帧时不得由这些替代。提交后核对父提交、精确文件路径与 blob。

## 已定位事实

- 当前默认 `renderMode=puffs`。`AERO_TICKS=4` 约束的是气动模型后台任务提交，不是每帧 draw；tick 内使用 double 随机出生时间，VS 船上粒子已使用渲染变换。
- `double now = world.getGameTime() + partial` 与 `world.getGameTime() - 1 + partial` 在赋值/传参到 double 之前先进行 long→float 加法，丢失部分甚至全部帧间时间。真实 Java 对 144 帧/秒输入的基线反例：世界 tick 为 2^24 时只有 11 个不同的时间值，最大一步 2 tick（100 ms）；年轻世界对照为 144 个不同值。这是动画输入量化，不是测得用户游戏 FPS。
- 两条旧时间表达式各自舍入，还会破坏它们本应恒定的 1 tick 差；粒子出生表达式使用 double `f` 本身没有这一舍入问题。`prune(now - 1)` 与原设计一致，不能改为 `prune(now)`。
- `VaporPuffs.draw` 近正视粒子的旋转来自当前数组索引；`prune` 采用 swap-remove，其他粒子死亡会让存活粒子突然换角。应让旋转跟着粒子一起存储/搬移，不消耗发射随机数流。
- 旧历史中的 BSL“跳过一半粒子”已在后续提交撤回，当前只有陈旧注释；不能依据那句注释再次提高粒子数。BSL 两圈扇形的真实帧时另需实机数据。
- 翼尖带摆动的相位还包含点在动态列表中的 `k`：新点入队/头显隐会改变存活旧点的相位。本轮同范围改为连续年龄驱动，保留正常有头、每 tick 推点时的整数 tick 相位；独立顶点回归覆盖该反例。

## 历史核对（北京时间）

- 11-24 08:03，[`037c93e4`](https://github.com/shuixingyun806201590-collab/radaraddon/commit/037c93e4ad076c710a0746b60fd56133115e0917) 引入后台气动任务每至少 4 tick；与每帧粒子绘制不同。
- 11-24 09:09，[`4042792a`](https://github.com/shuixingyun806201590-collab/radaraddon/commit/4042792af3f8335af42f53d2b787382a4aae9d7f) 引入默认 puffs 和有 long+float 精度缺陷的显示时间表达式。
- 11-24 09:44，[`577b0cd0`](https://github.com/shuixingyun806201590-collab/radaraddon/commit/577b0cd0d635bc109107c61abd76a2a7f446374d) 已把翼上雾团改为船局部坐标 + 每帧 VS render transform，本轮保留。
- 11-24 11:55，[`5409ec0b`](https://github.com/shuixingyun806201590-collab/radaraddon/commit/5409ec0bb61f7840f3ccf670b9ff4c91cc962c76) 曾在 BSL 下减半；12:00 的 [`560a7af5`](https://github.com/shuixingyun806201590-collab/radaraddon/commit/560a7af5d7d00dafa5397a4ed0f1940c8fae8479) 已恢复全量并改成两圈扇形。历史软件渲染录像不能当用户真显卡帧时。

## 修复边界

- 沿用原粒子数量、寿命、大小/透明度曲线和模型更新频率；修复时间精度与稳定身份。
- 不改变网络、服务端、物理、世界存档或天空体积云。
- 体积模式的 1000 秒包裹本来不是严格的噪声周期，本轮只修取模之前的 float 精度损失，不声称消除了该模式已有的周期切换。
- 用户实际运行 jar 提交、世界 gameTime 和 GPU 帧时仍未知；可确认代码反例，不能直接认定它是用户现场的唯一原因。

## 结果与交付

### 已执行与反例

| 验证 | 精确基线 326c9886 | 本轮候选 |
|---|---:|---:|
| 实际 Java 时间、Puffs/Trail 生产类与顶点 | 73 项：32 通过、41 失败 | 73/73 通过 |
| PreviewMesh/Wing 生产类、UV 与体积时间表达式 | 7,722 个数值检查：3,699 通过、4,023 失败（12 组） | 7,722/7,722 通过 |

两工具的 `--expect-baseline` 分别精确匹配预先固定的 41 个失败名称和 12 个失败组，不把基线失败改写成通过。数值检查包含多帧/顶点，不能说成数千个独立游戏场景。

在 `gameTime=2^24`、144 FPS 输入、连续一秒含端点的 145 次采样中，puffs 显示时间从旧 12 个不同值变为 145 个；受控 6 格/秒自由粒子的停留间隔从 133 次降为 0，最大一步从 0.6000004 格降为 0.0416675 格，位置参考误差约 4.2e-7 格，alpha 最大字节跳变从 14 降为 1。这是实际生产 draw 输出，不是硬件 FPS。

同一时刻 swap-remove 后存活雾团的所有顶点/属性差，候选两种绘制分支均为 0；尾迹 head 显隐/新点入队后存活旧点中心差也为 0。雾片和体积时间在 60/144 FPS、长世界时间输入中不再出现冻结间隔。固定 RNG 不变、原出生/清理窗口、暂停重复输入、粒子局部帧均已检查。

### 独立审查与局限

- `vapor_temporal_audit` 已沿实际生命周期与三个生产差异审查，未发现新增阻塞；root 复核了源码差异、测试夹具、报告数据与 hash。外部 API 是顶点记录替身，真实生产算法没有被重写为测试镜像。
- 主工具 `run.py` SHA256：`9d2a5cc98c58cdb78b03830d98cb857bf2d33bcf721fba2e3825db53190b4ed1`；UV 工具 `uv_probe.py`：`1cd9cf81b1b22019a3ecc2fbb94099329caacbe71aa2b35fff66d5f9fdc0ee99`。
- UV 工具首次并行基线运行出现 stdout JSON 解析失败且未生成报告；保留原输出的诊断加入后，顺序重跑基线和候选成功。没有为此改变生产代码。
- `reobfJar --offline`/`sealCores`、整包客户端、真实 VS 插值、GPU/BSL、用户世界和硬件帧时：**NOT_RUN**。没有新 jar、没有部署，用户现场效果待验。
- 新经验条目 3,052 字节、交接页低于 10 KiB。全局经验索引在基线已为 10,942 字节，超过 10 KiB；本轮只在现有云/DH 项增加凝结动画链接（44 字节），保留这个既有预算问题，不宣称全仓文档预算检查通过。
- 证据与复现命令：[证据目录](../evidence/vapor-animation-20261202/README.md)、[回归工具](../../../tools/ai/vapor_animation_regression/README.md)、[长期经验](../../../工作经验/lessons/vapor-animation.md)。

### 源码交付

本轮源码提交：`fix/farmesh-dh-ownership-cloud-20261202@5b1b763416f290c3ef697189ab0c8b7e3fa9a036`；父提交为 `326c9886df110071e23f0116ba58d47fc8674c26`。16 个预期文件路径及 Git blob 已逐项与远端提交核对。后续状态提交只更新本卡及自己的交接行；完整构建、jar 和部署仍为 NOT_RUN。
