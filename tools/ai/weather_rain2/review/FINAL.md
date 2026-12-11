# WX-RAIN-2 独立源码审查

审查日期：2026-12-11（UTC+8）。主审：`/root/weather_independent_review`；雨/频率子审：`rain_frequency_review`；云柱子审：`footprint_review`。本次审查者均未实施生产改动。

**结论：源码通过，可按用户本轮“完成后直接合线”的授权合入 `integrate-20261014`。未发现需要返修的源码阻断。** 本结论不是发行构建、部署或游戏实测通过。合并后的远端读回、施工结束时间和占用释放由发布负责人实际执行，不能预先记为完成。

## 1 绑定版本与交付真实性

- 冻结生产基线：`67a2fd3a7b8bd06916bfcb84caee1da5a9f04b3e`。
- 已推源码候选：`3780a4af72df62bd1f6db78f8c4776fe6723bf34`，完整 tree `7125ac6f35f11d44ca54b22abf12bb20ea62521f`。
- 审查时 feature head：`78745b21e26e7ef78b664cb101c1463d34f545f7`；与源码候选相比只修改任务卡的一行源码身份说明。
- 审查时最新整合线：`816ed59c0d3439b6f018346fd92218349b80408b`；自冻结基线起仅修改 `AGENTS_HANDOFF.md`，没有并行生产源码改动。
- PR：[#34](https://github.com/shuixingyun806201590-collab/radaraddon/pull/34)。服务端曾返回 `mergeable=true`、`clean`，该次 PR base 回显为 `43aec09d`；最终文档发布后仍需按最新整合线刷新并正常合并。

主审直接调用 GitHub 读取候选、基线比较和 9 份生产文件，未只使用实施者回执。远端 merge-base 确为冻结基线；`db83b012→3780a4af` 的 56 个发布路径与发布快照逐项相同，无删除。9 份生产文件的远端 Git blob 与本地审查字节全部匹配；新增的两个 helper 也在远端存在。其余变更是本任务工具、证据和任务记录。稀疏本地 Git 祖先没有用来证明远端历史或推送。

最初任务卡 `db83b012` 的第 4 节与现任务卡逐字比较，8 条固定验收没有删改。旧雷声检查文件的远端 blob `ce19655e118a74da5b6e19277fcd5125036d017e` 与本地完全相同；旧 scheduler 快照的 blob `a58b9305f9d1ed681f53b8fc77fc1de6a3a8b030` 与冻结生产源码相同。参见 `remote-identity.json`、`remote-reference.json`、`identity-checks.json`。

## 2 沿实际生产入口核实

### 雨与频率

`RegionalPrecipitationRenderer.prepare/draw` 仍使用原缓存、单次实例绘制和预乘混合。实际 `precipitation.vert` 44–77 行改变雨层、可见度、宽长及整条雨线屋顶余量；`precipitation.frag` 35–40 行增强雨 alpha 和夜间底限。雪与地面/水面落点保留原计算。雨线变长后，屋顶余量按真实顶点范围计算，避免只挡中心却让末端穿顶。

`RegionalWeatherField` 与 `volume.glsl` 的 storm formation 区间同改为 0.74–0.90。普通覆盖、湿度、变化噪声、无雷暴区域的普通雨曲线及水平尺度 4 保留；`StormFlashField` 生产字节未改。天气 snapshot 不同步门槛，故共享语义确实变了；独立 `WeatherNetwork` 版本升为 3，双方仍严格比较版本，包号/字段/方向不变。详见 `rain_frequency/REPORT.md`。

### 雷声

真实入口为 `StormWeatherVisual.prepare` 33 行的 `offer`，以及 Forge 客户端 tick。`StormThunderAudio` 36–105 行在登记、等待和播放中检查当前世界/玩家/天气所有权；`StormThunderCoverage` 18–38 行检查事件年龄、随原风向移动的源锚点、当前玩家实际云柱和最多 500 米间隔的区域连线。失去资格即删除待播项或停止该类自有活动声，重新进入不补播已取消旧事件。

玩家资格使用现有 `VsPhysics.viewerPosition` 后加眼高，并拒绝仍在船坞的 fallback。主审直接读回候选中未改的 `VsPhysics`，确认座椅世界坐标转换入口确实存在；测试替身不被当成 VS 实机证明。无待播/活动声音时提前返回，不新增 VS 查询。

主审追查 `MixinRegionalWeatherChunk`：原版 `LightningBolt` 仍会生成，能绕过自定义队列发出原版大范围雷声。候选新增 `PlaySoundEvent` 资产门控，在自定义天气接管时只放行本世界 `playing[]` 中同一对象；先登记对象再调用 `SoundManager.play`，不会把自己误拦。所有权失效时保留原版路径，其他声音资产不改。该过滤是对原版 thunder 资产的接管，原版闪电伤害/火灾机制没有修改。

主审独立从官方 Forge 固定提交 `c974df523e776da36f436433e8623307d433f381` 读回 `PlaySoundEvent` 与 `SoundEngine.java.patch`，blob 与参考源一致；事件的 `setSound(null)` 在声音解析/启动前生效。联合编译实际使用官方声音事件类。Forge 基础事件/注解、音频设备、世界与 VS 服务仍有明确夹具边界，未声称真正启动事件总线或音频设备。

### 实际云柱与成本

`StormCloudFootprint` 复用上传到 GPU 的同一 8 MiB shape 数组，CPU 对 storm body/anvil 做保守密度区间与云下见证。眼位排除、96 步垂直扫描、最多 6 次边界细化合计最多 103 次密度计算；同 tick/同眼位单项缓存供多个声音复用。区域连通单次最多 41 个天气样本，声音仍为 8 待播/8 活动/64 去重。`CumulusRenderer` 只在原 shape 上传后 `install`、原 reload 释放中 `clear` 两处接入。

这里没有块扫描/强制加载、GPU 同步回读或逐 tick 资源读取。世界切换清除雷声所有权；云柱只缓存世界无关的确定性坐标/时间/资源输入，不保存 Level。资源更换使 shape 和缓存失效。雨仍为 2048 雨实例、128 落点、8192 字节 stream、64 次合计列/候选读取与 8 个落点候选每 tick。更大的雨线增加片元工作，helper 微基准不能证明实机 FPS。

## 3 审查者实际复跑

| 检查 | 实际结果 | 审查证据 |
| --- | --- | --- |
| 新生产雨 GLSL | 258/258；三档、日夜、平滑归零、雪/落点/屋顶/深度 | `rain_frequency/rain-current/results.json`、`checks.json` |
| 精确旧雨 GLSL | 成功编译/执行后 21 个目标行为失败，exit 1 | `rain_frequency/rain-baseline/results.json` |
| 保留原雨回归 | 1724 Java、27 GLSL、1300 运动/落点全部通过，原断言字节未改 | `rain_frequency/retained-identity.json` 与对应结果 |
| 当前雷声 | 原 14 断言与新增 20 场景通过 | `thunder/current/results.json` |
| 精确旧 scheduler | 先完成 API/行为编译，15 个目标行为失败；另 5 个正例和原 14 断言仍通过 | `thunder/baseline/results.json` |
| 主审额外雷声边界 | 16 项通过：20 km/41 采样上限、非法年龄/坐标、停用活动声、时间回退、对象身份/换世界 | `thunder/ReviewerBoundaryChecks.java`、`reviewer-boundary-results.json` |
| 原真实云柱专项 | 397 Java 断言；144 列/13968 GPU 点，密度区间违规与空列错放均 0 | `footprint/rerun/results.json`、`java-results.json` |
| 子审追加云柱探针 | 72 列/36936 任意高度与相机偏移点；4751 个允许眼位中云内/无头顶云错放均 0 | `footprint/extended-none/results.json` |
| 合法天气扰动边界 | 对实际雷声强度合格的 36 列分别施加 0.08 清空缩放、最高 1.8 环形叠加；每组 2261 允许眼位，无云内/无头顶云错放 | `footprint/extended-clearing/results.json`、`extended-ring/results.json` |
| 天气出现率 | 当前/旧源各 131072 固定样本；闪电条件点 13373→4656，满强样本 2827；旧场两项减频反例命中 | `rain_frequency/frequency-current/results.json`、`frequency-old/results.json` |
| CPU/GPU 天气场 | 882 点，最大误差 4.930425e-6，小于 5e-5 | `rain_frequency/cpu-gpu-field.json` |
| 实际 MC/LWJGL/JDK17 联合编译 | 36 个协作生产类，exit 0；逐一复核所编字节与冻结源码一致 | `combined-client/results.json`、`compile.txt` |

主审亲自运行雷声当前/旧反例和 36 类联合编译，新增并执行边界检查，直接阅读真实入口与官方声音 API。两名独立子审亲自执行雨/频率与云柱专项；主审已复核报告、结果和追加探针实现。这里的通过数是受控回归证据，不是游戏验证次数。

云柱追加探针曾把 CPU 已 clamp 到 1 的密度上界直接乘 impulse，错误模拟生产的“先缩放、后 clamp”次序；诊断保留在 `footprint/initial-impulse-harness-diagnostic.json`。修正审查探针上界后重跑通过。它不是生产失败，也没有通过放宽云内/无云错放断言来隐藏问题。

## 4 固定 8 项验收

| 固定项 | 判定 | 依据与边界 |
| --- | --- | --- |
| 1 三档增强、递增、小雨持续可见、归零、旧失败 | 完成 | 实际 GLSL 258 项和旧源 21 行为失败；合成视角，不冒称游戏截图。 |
| 2 雪、落点、屋顶/深度、坐标/时间与预算 | 完成 | 原 1724/27/1300 实跑；像素等价和真实顶点屋顶检查，原缓存未改。 |
| 3 当前玩家在对应区域及真实云下、生命周期 | 实现及受控回归完成 | 当前/旧 scheduler、真实形状/GLSL和新增边界支持；逐客户端入口成立，多人实机仍未验。区域连接是有界近似。 |
| 4 去重、传播、方向、容量与原断言 | 完成 | 原雷 14 断言字节未改并实跑；原雨断言保留；新前置条件夹具和真实云 helper 专项明确分开。 |
| 5 明显减频、满强、普通雨/尺度/节奏、双端一致 | 完成 | 固定场样本与旧反例、882 CPU/GPU 点；协议 3，未改闪电节奏。 |
| 6 有界 CPU/内存/频率与清理 | 完成（源码和受控专项） | 103 密度/41 区域样本、8 MiB 单引用、同点缓存、资源失效与声音换世界清理；没有实机 FPS 结论。 |
| 7 同一已推源码编译/回归/独立复核，未验明示 | 完成 | 9 远端 blob、36 编译源指纹和专项绑定候选；整包/实机未验按下节明确保留。 |
| 8 最新整合线/交接、正常合并、读回、结束释放 | 部分：合前核对已完成，合后事项待发布负责人执行 | 最新 `816ed59c` 仅本轮交接变化；没有覆盖他人生产修改。需正常合 PR、读回最终 9 blob/共享交接并记录实际结束时间/耗时，不能以本报告代替。 |

没有发现验收删改、他人生产覆盖或生产范围越界。没有可复现的高/中/阻断缺陷需要实施者返修。

## 5 适用边界与发行状态

连续天气场没有云 ID。500 米连线采样是区域连通近似，真实头顶云柱另做形状验证；不宣称精确分割所有 GPU 云体拓扑。有限垂直采样与保守边缘可能静音细薄云柱。主审认可这些已在任务卡披露的有界方法，没有将它们改写成无误差证明。

云柱 helper 本身没有输入 impulse；正缩放保留几何非零，但 `.01` witness 不能单独作为所有合法扰动下均高于 `.002` 渲染门槛的数学证明。子审对强雷听音区的极限合法扰动真实 GLSL 检查没有发现错误放行。该结论只覆盖实测场与现有真实资源，不外推到所有位置、资源包或硬件。

实施者已实际运行整包 `reobfJar --offline`，在配置阶段因 `net.minecraftforge.gradle:[6.0,6.2)` 离线缺缓存失败。主审读过原始失败记录，没有重复无新证据的构建，也没有把联合编译冒称整包成功。**reobf 未完成、seal 未完成、无发行 JAR、无部署。** 日志在 `docs/ai/evidence/weather-rain-thunder-20261211/full-build-attempt.txt` 和 `full-build-result.json`。

游戏画面/听感、真实 Forge 事件总线、VS 座椅实机、BSL、多人及新旧客户端握手、用户 GPU 帧时间仍未验证。天气协议 3 的部署需客户端/服务端使用同一新版并完全重启；本轮没有制作或部署该发行包。

以上发行限制不会取消用户已经明确给出的源码直接合线授权。发布负责人完成第 8 项并补回真实合并回执后，本审查支持结束施工并释放本条占用。
