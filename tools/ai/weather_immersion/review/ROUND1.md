# WX-IMMERSION-1 独立审查：第一轮

审查者：`/root/weather_independent_review`，另有全新雨/云影子审；均未参与实现。日期：2026-12-10。

## 对象与结论

已推候选 `a3a515e727a8413a0397cf2b752d4d67da750d3b`，完整 tree `c8bdde578a8af05d0440bdafa66549506f24a951`，唯一直接父基线 `8644982798f18b74bed14a4f5e202c7a0d0b6e86`。GitHub compare 为 ahead 1 / behind 0，88 路径、23 生产文件；23 个远端 Git blob 和取回文本均与本地候选逐字相同（见 identity.json）。固定 8 项文本 SHA256 `d8479a7b1f01d6c4f4ca1a858333c8ac9ce6eef5f127ccddd94f9369bacd9e67`，未改。

**源码需要局部返修：RAIN-1。** 此轮不签“通过/直接合”。完整 reobf/seal、Forge 游戏、真实设备听感、当前 BSL、多人和实机帧时间均未满足，修好源码后也须保持这些结论边界。

## RAIN-1：非对称碰撞形状的雨水花高度错误（中）

位置：`src/main/java/com/yourname/radaraddon/weather/client/RainSurface.java:23`。

场景：雨落在原版石楼梯等 X/Z 不对称碰撞形状的局部点。代码调用 `shape.max(Direction.Axis.Y, px-bx, pz-bz)`；MC 1.20.1 此 API 沿 Y 轴查询时的两个坐标顺序实际为 Z、X。因此将下台阶误当上台阶，或反向。

明确反例：北向楼梯块位于 (2,63,2)，局部 x=0.2,z=0.8。真实 AABB 表面加偏移应为 63.512，生产得到 64.012，水花悬空 0.5 格。局部 x=0.8,z=0.2 时相反，水花埋入 0.5 格。四个朝向、每向 4 点共 16 点中 8 点错误。

建议：沿 Y 查询改传 (z,x)，并加入四朝向及非对称楼梯形状的永久回归。期望值应通过真实形状 AABB 与原始 (x,z) 交点求最高 Y，不能再调用同一个 max 方法作为 oracle。

证据：

- 子审新增 `rain/RainSurfaceReviewProbe.java`、`rain/surface-probe-result.txt`，真实 MC Blocks/BlockState/VoxelShape，world/chunk 是明确受控边界。
- 主审亲自重新编译候选实际 RainSurface 与该探针，compile=0，run=1，16 点 8 错；`main-rain-surface-confirmation/commands.json` 与 `run.txt`。
- 既有大量断言仍通过，因为其主要形状样本为整块、半砖等 X/Z 对称形状。通过数量不覆盖本反例。

## 固定 8 项逐条结论

| 条款 | 此轮结论 | 独立证据与实际限制 |
|---|---|---|
| 1 雨线轨迹/随机性 | 源码与专项完成 | 雨子审实际生产 GLSL 新 1300 断言；精确旧 shader 编译成功后方向行为失败。层/轮次、负坐标、世界锚点及相位环回有效。不是实机画面。 |
| 2 地/水落点与表面 | **部分，RAIN-1 未关闭** | 实际 cache/loaded surface/预算和 renderer 入口专项通过，但新增真实楼梯 oracle 暴露坐标顺序错误；不能用原 14777 数量覆盖。事件池128、每tick≤8候选、共同64读取预算，未见强制加载或逐滴实体。 |
| 3 原版雨雷调度 | 源码与边界专项完成 | 主审 JDK17 独立雨声354、雷声14；实际 subscriber、真实 SoundInstance，控制音频设备/世界/事件边界。短样本重叠、有界声音池、屋檐/去重/延迟/换世界/设备恢复；旧源码先编译再在行为断言失败。真实听感未验。 |
| 4 可见闪电 | 源码与离屏专项完成 | 主审 JDK17 事件4853、视觉入口8；实际事件→生产 GLSL16。相同事件旧地平线0、新285对比像素；不透明云下可见部分246，near/DH遮挡0。前缀为受控云层输入，无实际 Forge 场景。 |
| 5 空间云影 | 源码与离屏专项完成 | 云子审实际密度到 composite18；精确旧 composite 编译后4项空间亮度失败。near/DH/legacy、太阳、天空/夜晚/高空/边界、换世界和独立开关；BSL门控保留。实际 BSL/DH游戏未验。 |
| 6 云/状态/范围 | 所审源码与专项支持 | 云形资源/密度、雷暴面积、历史和透明顺序未改。云影 JDK17 owner/plan/state/unpack255、提取真实 Cumulus入口32。完整34协作生产类真实MC/LWJGL/JDK17 --release17 联合编译通过，Forge/未改项目服务为明确fixture。 |
| 7 预算与计量 | 记录与源码完成，实机待验 | 固定雨2048+落点128一次draw；雨声16、雷声8待播/8活动、闪电4；云影64×64×8双atlas128KiB，一帧≤1层16步。成本脚本包含全部cache+composite，保留软件阶段+8.6–17.2%和2Hz质量失败，不认作FPS提升。 |
| 8 身份/回归/发行边界 | 源码身份与专项完成，发行/审查尚待关闭 | 精确远端候选和固定验收核实；主审实际旧Java四组编译成功后行为失败。reobf离线真实尝试在ForgeGradle插件缺缓存的配置阶段失败，无seal/jar/部署。候选卡§5/8“待推”措辞待文档补录，根已确认收尾。 |

## 集成与证据边界

主审 GitHub compare 核实当时 `integrate-20261014@4f1098cbe0bb630d0b32b144108753b67ea4880d` 是候选祖先：ahead 7 / behind 0、merge-base 为同一整合 SHA，因此该时点无分叉的文本合并冲突。此目录是稀疏可校验副本，没有冒称运行了完整本地 merge-tree 或合并发行测试。DH PR31 未合，天气 PR32 应继续堆叠其上保持 Draft。

所有新证据仅写 review 下。测试受控边界均保留，原测试和固定验收未被审查者更改。后续只在根推送新精确 SHA 后复验 RAIN-1、受影响源码身份和相关测试，不重复无变化的大套件。
