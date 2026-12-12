# EO-FLIGHT-1 独立源码审查

日期：2026-12-13（UTC+8）。审查者：独立 GPT 子会话 `task_history`。本次审查只读生产源码；新增文件均为本目录的审查证据。

## 结论与版本

**最终源码候选通过独立审查，未发现仍未修复的具体源码阻断。整包构建、正式映射运行、Minecraft/GL 实机和部署尚未验收；本结论不代表发行 JAR 或实机验收通过。**

- 固定基线：`integrate-20261014@f7a3d8b24767c8d22d9b59a91975c71b27700be1`。
- 首轮候选：`270f4edea2596fc49dbb5f7d5490c71a6362c53d`。
- 本报告绑定的修复源码：`c319aaea5fed6d8be8103b254cfa7e8808a3bcff`。
- 独立读取 GitHub commit：修复提交的父提交为首轮候选，仅修改 `RackSeekerTile.java`；远端与本地 blob 均为 `b856b3419b54875e6786ae3358a1679dab7f29a3`。其余 9 个生产 blob 与已逐一核对的首轮候选一致，完整清单见 [source-receipt.json](source-receipt.json)。
- 独立 GitHub compare 的 merge-base 为上述固定基线，ahead 3 / behind 0。当地工作树是基线的有限源码快照（本地 `29fb35ef84bef4bd0d01665ddf5b9ab921cfd168`），不是完整的远程 git 历史；本审查没有声称在当地运行完整合并树。实际合入整合线及合并后生产 blob 由执行者最终核对并记录。

任务卡 A1–A8 未修改。审查期间的施工卡尚待执行者补勾自检及记录最终源码/证据提交；该记录应保留以下能力边界。

## 首轮发现及修复复核

### R1 高：服务端静默拒绝后，中央模式永远处于等待会话状态

场景：`EoRackStations.handle` 在无权访问或挂架被占用时可以直接返回，既没有 BEGIN ACK，也没有 EXIT。首轮客户端没有未确认会话的超时；中央模式一直保持 `controlling`，按 F 也不能取得会话。

修复：`RackSeekerTile.beginOwnSession` 记录单调时钟；`onClientTick` 只对自身 nonce 且从未 ready 的会话做 5 秒超时，随后 `stop()` 并提示手动重试。ready 的已有会话不受连接超时影响。`endOwnSession` 清理计时器；后续 tick 不自动重连。关键源码：`RackSeekerTile.java:82, 87, 170, 334`。

独立反例没有伪造服务端 EXIT：真实等待 5.2 秒，完全不送 ACK。首轮失败，修复版关闭中央控制和自身会话；再跑 20 tick，BEGIN 数不增加。见 [candidate270-checks.log](candidate270-checks.log) 与 [corrected-checks.log](corrected-checks.log)。

### R2 中：中央视频下方两条提示重叠

场景：首轮 `draw` 已在视频下方绘制旧提示，`onRenderGui` 又在相差 2 像素的位置绘制中央提示，实际文本高度为 9 像素，正常尺寸即重叠。

修复：移除额外 footer，在 `draw` 中为中央模式绘制两行，间隔 `font.lineHeight + 2`，使用实际绑定，按屏宽截断。关键源码：`RackSeekerTile.java:364, 483`。

独立测试记录生产方法对 GUI 文本接口的实际调用并比较文本矩形，未改写生产方法。首轮输出重叠的两个矩形；修复版无重叠。此检查证明调用布局正确，不代表真实字体或光影下的视觉验收。

### R3 中：关闭中央模式时残留 F/G latch，下一次进入意外锁定或解锁

场景：按键事件已锁存 F/G，在下一次 rack tick 之前退出；首轮 `stopFlightFollow` 未清掉 latch。重新进入新会话后，旧按键被送到新会话。

修复：`clearKeyEdges()` 统一消费 TRACK/UNTRACK/RACK_SEEKER latch 并清理 `wasF/wasG`，由中央退出、整体停止及服务端退出调用。关键源码：`RackSeekerTile.java:120, 129, 339, 347`。

独立测试分别执行旧会话 F 与 G 的“按下→释放→退出→新会话→tick”。首轮分别产生意外 TRACK/UNTRACK；修复版两项均通过。

上述三项由执行者修复，审查者未修改生产代码。额外驱动 [additional_checks.py](additional_checks.py) 共 17 个断言，其中 5 个为针对性断言，12 个为短 T 的环境建立校验。精确远端首轮 tile 的结果为 **17 / 4 失败**；修复源码为 **17 / 0 失败**。两次实际编译源码的 SHA-256 清单保留在相邻 JSON 中。

## A1–A8 逐条对照

| 条目 | 本阶段结论 | 独立证据与实际边界 |
| --- | --- | --- |
| A1 | 源码及离线行为完成 | `FlightPhotoView.routeKey`、`RackSeekerTile.toggleFlightFollow`；实际生产类测试短 T 建立唯一 BEGIN_SUBVIEW，未发送 ENTER，主相机未被全屏吊舱替代。 |
| A2 | 源码及离线行为完成 | `captureMouse` 在中央模式放行，实际 `EoMouseInput→CraftClient` 修改同一 `CraftAim`；`sendCurrentAim` 发 AIM_WORLD。测试飞行 yaw/pitch 与发包方向一致，载体转动后坐标逆变换仍一致；真实 VS 飞行手感待验。 |
| A3 | 源码及离线行为完成 | `RackFlightFollowState` 以命令 sequence 和 ACK 屏蔽延迟 SEARCHING/TRACKING；待 TRACK ACK、ACQUIRING、TRACKING、MEMORY 不持续发送手动 AIM；G 后旧包不重新钉住。对照服务端 AIM_WORLD/manualUntil 语义，未改协议。 |
| A4 | 源码及离线行为完成 | `ownsBinding` 按实际绑定判断；`HeadTrackRenderer` 两条 FCR/雷达路径跳过 EO 所有的 F/G。28 个针对真实完整路由方法的检查通过，包括重绑和普通 B/G 路径；J 默认地图未修改。发射继续经原 EO 服务端权限与武器约束。 |
| A5 | 源码及离线行为完成 | nonce 与 world identity 双重保护；T/I、死亡、离座、世界/token 变化、失焦、空架、服务端 EXIT 的测试通过；R1/R3 的真实无 ACK 及旧输入重放反例已修复。`CraftClient.receive/tick` 与 tile 都释放旧中央状态，不关闭同坐标新 nonce。 |
| A6 | 源码及离线行为完成，渲染回归待实机 | 无合格 rack 时保留 photo，长 T 保留原入口，独立 I 仍保留原手动导引头控制。中央捕获才调用 focused 预算，原后台重载保留旧接口与时序。 |
| A7 | 布局算法及调用顺序完成，视觉待实机 | 28,221 项集合覆盖状态/布局/数学；偶数尺寸、多尺寸中心与边界检查通过。`CraftFlightHud` 使中央模式第一人称也显示飞行环，以 LOWEST GUI 优先级画在视频后。R2 已复核；无真实 GUI 缩放截图。 |
| A8 | 源码、真实 API 局部编译和预算完成；GL 故障恢复运行待验 | 真实 MC/Forge API 编译通过；正式 Camera 方法映射经源码检查。capture finally 恢复实体、主 Camera 位置/角度/向量、GUI 与主 RT，并在失败时取消新帧有效标记。world/pose 有效期与 clearPose 路径已检查，调度 24,271 项通过。未运行实际嵌套世界渲染或 shader 故障注入。 |

另外检查了以下约束：新增状态都在客户端；未新增网络字段、注册或 NBT；服务端现有 rack 支持 AIM_WORLD；未把 VS 船坞本地角作为世界角发送；capture 失败记录堆栈并退避，未新增 tick IO 或资源扫描。已有导弹捕获/其他模组兼容分支的历史行为不扩大为本任务的全面认证。

## 独立运行记录

使用 JDK 17，环境变量 `RADAR_JAVAC` 指向实际可用 javac。第一次缺 PATH/JDK 的调用在编译前明确失败；设置环境后重新实际执行。以下只列已执行并检视输出的有效结果。

| 检查 | 版本/执行范围 | 结果与日志 |
| --- | --- | --- |
| `behavior_check.py` 最终复跑 | c319 对应全部实际 EO/flight 类；外部 Minecraft/Forge/VS 环境夹具 | **71 / 0**，附带状态/布局/数学 **28,221 通过**；[日志](behavior_corrected/output.log) |
| `key_route_check.py` 最终复跑 | c319；实际完整 `tickFcrKeys/tickRadarKeys` 方法原样提取，外围 HUD 环境为夹具 | **28 / 0**；[日志](key_route_corrected/output.log)、[方法哈希](key_route_corrected/method-hashes.json) |
| 独立 R1–R3 回归 | 精确 270 tile → c319 tile；其余生产类相同 | 旧候选 **17 / 4 失败** → 修复 **17 / 0**；见上述两个日志 |
| 原基线短 T 负对照 | 本地不可变基线快照中的真实旧类，先成功编译再运行 | **9 / 4 预期失败**，证实旧源码没有中央模式；[日志](original_negative/output.log) |
| 原基线鼠标冲突负对照 | 真实旧 I→EoMouseInput 路由 | **2 / 1 预期失败**，鼠标应使飞行 yaw 增加 3°，旧 I 模式实际增量 **0°**；[脚本](old_mouse_negative.py)、[日志](original_mouse_negative/output.log)。这里只重现原冲突，未要求修改独立 I 语义。 |
| `test_feed_budget.py` | 270 与 c319 的预算生产 blob 完全相同，因此修复后不重复跑 | **24,271 通过**；真实旧 scheduler 对 50ms 中央刷新要求负对照失败（旧 200ms 下限）；[日志](feed-budget.log) |
| `compile_feed_api.py` | 与 c319 相同的 6 个生产类；真实 Minecraft 1.20.1 + Forge API；模组兄弟类仅声明夹具 | **编译通过**；[日志](feed-api-compile.log) |

可复跑示例（在仓库根目录，先设置可用的 `RADAR_JAVAC`）：

```bash
python tools/ai/eo_flight_overlay_20261213/behavior_check.py --keep tools/ai/eo_flight_overlay_20261213/review/behavior_corrected
python tools/ai/eo_flight_overlay_20261213/key_route_check.py --keep tools/ai/eo_flight_overlay_20261213/review/key_route_corrected
python tools/ai/eo_flight_overlay_20261213/review/additional_checks.py --output-prefix corrected
python tools/ai/eo_flight_overlay_20261213/review/old_mouse_negative.py 29fb35ef84bef4bd0d01665ddf5b9ab921cfd168
```

首轮三问题反例使用 `additional_checks.py --tile-source <从 270f4ede 取出的 RackSeekerTile.java>`；其远端 blob 为 `63068767e42c38117dca48de9e71cef2ab234467`。本地基线 ref 只在此次快照仓库有效，完整克隆应使用固定远端基线获取旧生产文件。

## 未完成的验收

整包 `reobfJar --offline` 的实际日志表明：缺少 Gradle 8.1.1 发行缓存，wrapper 访问 services.gradle.org 时 DNS 失败，尚未进入 Forge 编译或 sealCores。局部 javac 结果不能覆盖整包混入、资源打包、正式映射运行、实际 Camera/GL 状态或 shader 兼容性。

仍需在真实整合包检查任务卡列出的两种光电挂架、左右/上下偏装、高速转弯、F/G 锁解/发射、第一/第三人称、热像/BSL、刷新成本和多人权限。中央视频仍为 320×320，布局放大不代表纹理增加分辨率。当前没有发行 JAR、安装或部署完成证据。

后续若只补文档/测试且这 10 个生产 blob 不变，可沿用本源码结论；若修改生产代码，应按受影响验收项复审，不把本报告套用到未审源码。
