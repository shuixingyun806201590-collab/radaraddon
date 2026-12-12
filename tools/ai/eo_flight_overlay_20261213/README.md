# 中央导引头：客户端行为验证

## 本轮结果

| 检查 | 实际结果 | 覆盖范围 |
|---|---|---|
| `behavior_check.py` | 71 项行为通过 | 真实 `RackSeekerTile`、`CraftClient`、`FlightPhotoView/Motion`、`EoMouseInput`、`EoClientSession`、按键锁存等完整生产类；外部 Minecraft、Forge 网络/GL、VS 使用可观测环境夹具 |
| 同一脚本的状态/布局/几何 | 28,221 项边界通过 | 42 项状态及常用尺寸检查、28,080 项屏幕布局采样、99 项挂架角度往返；不是 28,221 个独立游戏场景 |
| 旧源码短 T 负对照 | 9 项中 4 项按预期失败 | 旧代码能编译并运行，但不会自动建立挂架子会话、居中或放大；未以缺新 API 的编译错误充当回归证据 |
| `key_route_check.py` | 28 项通过 | 原样提取完整 `tickFcrKeys`、`tickRadarKeys` 方法体执行；默认 F/G 不同时触发雷达，B 保留，退出无积压，改绑按真实键位分派 |
| 旧 HUD 方法负对照 | 28 项中 6 项按预期失败 | 两种 HUD 各自漏放 F、G、改绑后的 B；独立计数，后续断言不累计前一失败 |
| 既有 `test_eo_camera.py` | 2,429 项通过 | 原有光学输入、视角与机械回转数学 |
| 既有 `test_eo_tgp_feel.py` | 389 项通过 | 原有光学档位、布局、显示和挂架数学；脚本自带的 5° 改 7° 故障注入按预期失败 |
| 既有 `test_eo_client_session.py` | 18 项通过 | 原有握手、乱序、会话切换、断线及在途元数据；先补齐固定基线缺失的测试依赖与 `EoAction.java` 才实际执行 |
| `reobfJar --offline --no-daemon` | **阻塞** | wrapper 缺 Gradle 8.1.1，访问 `services.gradle.org` 失败；未进入 Forge 编译，`sealCores` 未运行 |

验证使用现有 JDK **17.0.21.1**，新脚本以 `javac --release 17` 编译。不是系统 JRE 21 的结果。

## 行为场景

短按原 HUD EO 键进入中央挂架窗口时，只建立 `BEGIN_SUBVIEW`，不请求全屏吊舱；鼠标仍以原敏感度改变实际 `CraftAim`。窗口绘制记录证实中心与飞行指向环重合，常用 GUI 尺寸下比原角落窗口更大。

自由跟随发 `AIM_WORLD`，载机渲染转向不会改变网络里的世界方向。F 的 TRACK 已发而旧 SEARCHING 回包尚到时不再发手动瞄准；ACQUIRING、TRACKING、MEMORY 保留跟踪。G 短按经锁存到达 UNTRACK，旧 TRACKING 回包不覆盖本地释放意图。开火仍通过拥有的 EO 会话。

T 再按或中央模式中按 I 退出时结束自己的会话；同坐标被新 UUID 接管后不会误结束新会话。旧的独立 I 模式仍保留原手动导引头操控。失焦、下座、死亡、换世界、换飞控 token、挂架空载、服务端退出均关闭中央模式；嵌套视频渲染的暂时相机让权不会改变已选择状态。长按 T 与无合格挂架时的旧入口保留。

## 运行

在仓库根目录设置 `RADAR_JAVAC` 指向 JDK 17 的 `javac`，或让 JDK 在 `PATH` 中。

```bash
python3 tools/ai/eo_flight_overlay_20261213/behavior_check.py
python3 tools/ai/eo_flight_overlay_20261213/key_route_check.py
```

旧源码负对照使用基线 `f7a3d8b24767c8d22d9b59a91975c71b27700be1`。本会话的本地稀疏快照将同一份 blob 存在本地提交 `29fb35ef84bef4bd0d01665ddf5b9ab921cfd168`，运行记录来自该快照；正常完整仓库应使用远端基线：

```bash
python3 tools/ai/eo_flight_overlay_20261213/behavior_check.py --negative --baseline-ref f7a3d8b24767c8d22d9b59a91975c71b27700be1
python3 tools/ai/eo_flight_overlay_20261213/key_route_check.py --baseline-ref f7a3d8b24767c8d22d9b59a91975c71b27700be1
```

输出中的 `EXPECTED OLD-CODE FAILURE` / `EXPECTED OLD ROUTING FAILURE` 表示脚本成功证明旧实现不满足新契约；不能计作新实现失败。`--keep <目录>` 可保存运行输出，HUD 专项同时保存两个原方法体的 SHA256。

## 验证边界

上述客户端行为夹具不是游戏实机，也不是完整 Forge API 编译。`key_route_check.py` 只验证原样的两个完整方法，未编译整个 `HeadTrackRenderer`；其余无关 HUD 控制是空实现或计数夹具。世界坐标测试使用确定的 VS 变换夹具，不能替代真实 VS 网络延迟、飞行与渲染验收。

现有真实 Minecraft 1.20.1 Mojmap jar 是原版客户端；`javap` 确认其 `KeyMapping` 没有本项目依赖的 Forge `getKey()` 扩展，当前也没有 Forge patched 客户端及完整 Gradle 缓存。没有通过额外替身冒充完整 API 编译。

未验：实际 framebuffer/显卡、BSL/Iris/Embeddium、完整整合包、专用服务器、真实客户端输入事件顺序、飞行画面和帧率。捕获预算与相机恢复由另一个专项脚本验证，不能从这里的纯 Java 计数宣称游戏 FPS 改善。
