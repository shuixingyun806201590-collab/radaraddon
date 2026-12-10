# 独立云影子审

审查者：`/root/weather_independent_review/cloud_shadow_review`，未参与实现。审查日期：2026-12-10。

候选：`a3a515e727a8413a0397cf2b752d4d67da750d3b`，完整 tree `c8bdde578a8af05d0440bdafa66549506f24a951`；冻结父基线 `8644982798f18b74bed14a4f5e202c7a0d0b6e86`。主审已核对 23 个生产 blob，本子审在该冻结工作树读取/执行，未修改生产、旧测试/证据或固定验收。旧 compositor 另行通过 GitHub 精确 SHA 取回核对，执行的文件确与基线 blob `3b568eafe74d2bb8f978b22cc3a54bb2ec9a4b35` 相同，见 `old-identity.json`。

## 源码结论

在固定验收 5/6/7 的本次云影范围内，**未发现应返修的具体源码缺陷**。这是限定的源码/离屏专项结论，不是 REVIEW.md 定义的无条件“通过/直接合”。完整 Forge 发行构建、seal、实际 BSL/原生 DH 游戏画面、硬件帧时间仍未验证；应保持 Draft。

| 项目 | 结论与依据 |
|---|---|
| 5：太阳、真实云场与表面位置产生空间亮度差异 | 源码与受控 GLSL 专项支持。`ground_shadow.frag` 使用现有 `weatherAt/density`，朝同一个 Sun 穿过保守云层范围；`ground_shadow.glsl` 用真实 radial scene distance、InverseView 和相机坐标还原接收点，再采样世界对齐的分层 atlas。当前实际 GLSL 18/18，含晴/阴空间差、太阳方向、相机旋转、near/DH/legacy 各自深度平面、天空/夜晚/高空/覆盖外排除、云 RGB 保持、远水 coverage 所有权。 |
| 5：切世界、开关与 BSL 所有权 | `CumulusRenderer.begin` 63–73 保留 packInUse 门控，停用/换世界失效 atlas；`WeatherConfig` 中独立开关只进入 CloudGroundShadow；`enabled()` 立即 invalidate，重开须 8 层新代完成。实际 Java 状态测试覆盖关前/关中/重开，资源不反复分配。BSL 本体仍未实机运行。 |
| 6：云形/透明/历史与 GL 所有权 | `volume.glsl` 云形/体积密度路径、历史与深度契约未改；composite 只在三个既有输出点增加相同的背景透射衰减，保留原 cloud.rgb。全局状态 guard 增至 0–8 槽；新纹理/FBO 创建在既有 STATE 作用域，CPU 上传由 CloudPixelUnpack finally 恢复；失败清理部分句柄并使新增场失效。真实完整 owner/plan/state/unpack 类的 JDK17 测试 255 断言通过，GL/program/config 是显式录制边界。 |
| 6：入口与后续修水 | `drawClouds` 先做一层 cache，随后明确重新绑定云 FBO/viewport/program；`compositeCloud` 为通常合成与远水修复重绑新增 unit 8。原 AFTER_BLOCK_ENTITIES 捕获世界矩阵、透明前合成顺序保留；AFTER_WEATHER 新 OR 条件为 prefix/rain/lightning 任一路捕获最终效果深度。实际提取 begin/render/updateGroundShadow 方法 32 断言通过，Forge/客户端/GL 为显式 fixture。 |
| 7：边界与成本 | 64×64×8、双 R16F 128 KiB；一帧至多一层、每层 16 步共 65,536 候选；同一代冻结时间/世界相位/扰动/太阳，完整后交换。生产新增路径无 CPU 世界采样/IO/同步读回。已检查成本脚本把所有新增 cache-layer draw 与 composite 一起计量，且保留不利 +8.6–10.3% 与后批 +17.2% 结果及 2 Hz 质量失败。这是新增效果开销，不能称 FPS 优化成功。 |

## 本子审实际复跑

均在候选生产内容上运行，新结果只写本目录：

- `gpu-current.json`：实际 `ground_shadow.frag`、`ground_shadow.glsl`、`composite.frag` 与现有 volume/depth，Mesa EGL/llvmpipe；18 项，0 失败。受控纹理/深度，不是 Minecraft 截图。
- `gpu-old.json`：实际冻结旧 compositor 编译成功后 18 项中 4 项失败，包括晴阴表面空间差、世界位置变化、背景透射新增作用以及真实密度 atlas→composite 全链路；旧路径的 alpha 均为零，准确暴露未实现云影，非编译失败或 source grep。
- `java-current.json`：实际 JDK17 `--release 17`；4 个完整生产类、真实 MC Vec3，GL/program/logging/config 录制边界；compile 0/run 0，255 断言。
- `routes-current.json`：实际 Cumulus 三个入口方法逐字提取，JDK17；compile 0/run 0，32 断言；不是整个 Forge renderer 的运行证明。
- 第一次当前 GLSL 命令漏传必填 `--before`，仅 argparse 退出 2，未执行测试。随即按 README 补参数产生上述 `gpu-current.json`；未将该次误调用算通过。

旧测试差异人工复核：`cloud_motion_probe.py` 仅增加新 cache 的显式边界 stub；`cloud_resources_probe.py` 将新增自有纹理槽扩到 0–8、外部哨兵移至 9，保留并加强状态扰动/恢复断言。未见为迁就生产而删除/放宽旧契约。

## 保留的验证边界

无 G-buffer 时仅能衰减最终背景直射近似份额：室内、发光材质及局部云层上方的分层插值并非物理精确，README/任务卡已披露。此处不把这些既有明确近似当成未经证实的崩溃缺陷；游戏视觉验收仍应覆盖夜间发光、室内、座舱玻璃、DH 远景、云层穿越与独立开关对照。

没有重跑既有庞大资源/运动套件或性能批次：本轮无实现变化，直接核对它们的断言差异和原始成本记录；新测试足够验证本子审负责的具体源码疑点。没有向用户索要权限，没有合并、发行或部署操作。
