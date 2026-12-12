# 翼侧平滑运镜与导引头视框验证

用户在 PR44 后补图，明确要求保留原翼侧平滑运镜，区分鼠标操控圈、机头指向圈和导引头视框内的武器指向准心。上一轮“导引头成功开启便复位翼侧相机、视框固定中央”的要求解释被本轮取代。

## 行为检查

`behavior_check.py` 编译 17 个**完整生产 Java 类**，其中包括 `FlightPhotoView`、`FlightPhotoMotion`、`CraftClient`、`RackSeekerTile` 和 `RackSeekerProjection`。投影矩阵使用真实 JOML 1.10.5。Minecraft、Forge、VS、网络发送和 GUI 绘制环境是记录式夹具，复用历史验证文件中的环境声明，不修改历史证据。

当前结果：

- 新翼侧/渲染契约：**87 项通过，0 项失败**。
- 保留的原 ACK、会话、输入、生命周期契约：**64 项通过，0 项失败**。
- 已合入上一轮的旧源码：12 项相机契约中 **6 项按预期失败**，证明加载光电挂架时相机选中被取消、210/420 ms 过渡都保持为 0、实际主相机没有移向翼侧。

新检查覆盖：

- 短 T 同时保留翼侧相机和导引头会话，420 ms 过渡、中间实际相机位置、平滑反向切换。
- I 仅开关翼侧导引头视窗，鼠标继续驾驶；I 关闭、连接超时、挂架清空及恢复之后，下一次 T 正确退出相机，不反向重开导引头。
- 独立 I 手动接管、滚轮变焦、PgUp 油门、长 T 旧入口、失焦清理继续成立。
- 导引头开启、I 关闭及 T 平滑退场均不闪出旧摄影遮罩；没有光电挂架的独立摄影入口仍保留原构图遮罩。
- 只有有效主世界投影采样才画飞行导引头视框；有限锁定目标使用独立解析预期验证位置和挂架/主相机视差。
- 嵌套导引头捕获及光影 shadow pass 不污染主视角投影；逐帧采样不增加网络包。
- 视框靠近屏幕边缘时裁剪画面，保留真实中心；出屏幕及相机背后的指向不伪装成屏幕中央或边缘瞄准点。
- G 本地解锁后，即使旧 `TRACKING` 包仍带有有限目标位置，新自由视线也立即使用方向投影，不受旧距离视差影响。

保留的 64 项检查直接复用历史 `FULL` Java 检查内容。只替换它的初始 `shortTContract()` 调用，因为该调用包含已被用户更正的“固定中央视框”断言；后续世界 AIM、TRACK/UNTRACK 确认屏障、鼠标所有权、会话 nonce、服务器退出、切架、换世界、下座和长按检查均未放宽。

### 复现命令

在完整仓库根目录执行，并提供实际 JDK 17 与 JOML 路径：

```bash
RADAR_JAVAC=/path/to/jdk-17/bin/javac python tools/ai/eo_wing_view_20261213/behavior_check.py \
  --joml /path/to/joml-1.10.5.jar \
  --keep tools/ai/eo_wing_view_20261213/current_behavior

RADAR_JAVAC=/path/to/jdk-17/bin/javac python tools/ai/eo_wing_view_20261213/behavior_check.py \
  --joml /path/to/joml-1.10.5.jar \
  --baseline-ref e4f9342d87fd1d3a80c00e2e7962908f58cfdc15 \
  --keep tools/ai/eo_wing_view_20261213/baseline_camera
```

本环境的旧源码反例使用本地 `4fa8db6`：这是远端 `integrate-20261014@e4f9342d87fd1d3a80c00e2e7962908f58cfdc15` 的**有限源码快照**，实际生产文件字节已核对。`4fa8db6` 不是远端仓库提交；在完整 clone 中必须使用上面的远端真实提交号。日志及逐文件 SHA-256 位于 `current_behavior/`、`baseline_camera/`。

本环境使用：

- JDK：`/workspace/scratch/6437c2debb1a/weather-vis3-runtime/jdk/jdk-17.0.21.1+2/bin/javac`
- JOML：`/workspace/scratch/6437c2debb1a/weather-vis3-runtime/libraries/org/joml/joml/1.10.5/joml-1.10.5.jar`

## 投影与真实 API 检查

`projection_check.py` 编译生产 RackSeekerProjection 并运行 `projection_check.java`，直接使用真实 Minecraft Vec3/JOML；42项解析检查通过。`compile_wing_api.py` 对7个完整生产类及RackSeekerTile的原样onWorldRender方法使用实际MC/Forge/JOML API编译，结果见 [api_compile.log](api_compile.log)。这两个脚本均通过 `--minecraft-runtime` 指定含真实依赖的目录、`--javac` 指定JDK17；API编译另需 `--forge-runtime`。兄弟项目模块和原VS射线入口使用声明，完整RackSeekerTile的Forge patched KeyMapping以及完整VS环境未覆盖。

[独立审查](review/REVIEW.md)核对远端源码e622f13的5个生产blob，并独立执行行为、旧版本反例和投影验证。合线状态以 [PR46](https://github.com/shuixingyun806201590-collab/radaraddon/pull/46) 为准。

## 验证边界

这些检查证明生产状态机、输入路由、相机计算和投影/GUI 调用在记录环境中的行为；不代表完整 Forge 编译、GL 纹理捕获、真实帧率、BSL 画面、多人实际延迟或游戏内视觉验收。完整整包构建在上一轮已实际尝试，受缺失 Gradle 缓存和下载 DNS 阻塞；本轮没有把同一失败环境重复尝试当成新验证，也未生成或部署发行 JAR。照片式运镜观感、机翼遮挡和用户图所示的实机视觉关系仍需在游戏内验收。
