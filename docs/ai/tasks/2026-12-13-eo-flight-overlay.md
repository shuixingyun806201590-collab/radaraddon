# EO-FLIGHT-1 中央导引头与鼠标飞行并用

- 状态：进行中；2026-12-13 01:01（UTC+8）开始，本次用户截图明确指定 GPT 接手。
- 来源：用户要求将右上角现有挂架导引头窗口平移并放大到中央白圈；按吊舱入口键即接通挂架，仍以鼠标驾驶，未锁视线随白圈。
- 执行：本会话 GPT 6 Astra；用户直接指定，替代旧 roster 中本任务的模型分工。
- 审查：独立 GPT 子会话 task_history；另有独立行为验证 overlay_validation，捕获子任务 feed_capture。
- 基线：integrate-20261014@f7a3d8b24767c8d22d9b59a91975c71b27700be1。
- 分支：feat/eo-flight-overlay-20261213。构建负责人：本会话验证源码；整包/实机仅在可用环境真实执行。
- 部署：本环境无用户 Windows 游戏目录；不宣称部署。完整 reobfJar/sealCores 的实际结果在第 6 段补录。
- 范围：RackSeekerTile、RackFlightFollowState、EoKeyLatch、HeadTrackRenderer、CraftClient/CraftFlightHud、FlightPhotoView；MissileChaseFeedCapture、EoSubviewBudget/Schedule，以及本任务验证和交接条目。
- 不占用：campaign、天气、地形、武器伤害/制导律、存档格式、网络字段/注册、翼侧相机空间算法。
- 相关技术卡：已查技术卡索引；命中既有经验 eo-gimbal-stab-track，沿用世界视线与捕获后让出手动控制的约束。

## 1 目标与玩家可见结果

鼠标飞行时选中已有光电导引头的有弹挂架，短按现有 HUD_EO（默认 T）：原右上角视频放大到中央白色飞行指向环，自动建立 BEGIN_SUBVIEW。鼠标继续控制飞机；未锁定时视频跟同一飞行指向。F 锁定/解锁，G 解除，原发射键沿用服务端权限和武器约束。再次短 T 或 I 退出中央模式并结束自身子会话。

无合格挂架时保留已有短 T 翼侧观察；长按 1.5 秒保留旧吊舱入口。独立 I 接管保留原手动导引头模式。所有操作使用实际绑定，J 默认地图不改。

## 2 已证事实与不变量

- 右上角实际绘制入口是 RackSeekerTile.onRenderGui；EoSeekerPreview 是全屏吊舱里的子预览。
- 原 I 控制使 EoMouseInput 在 RackSeekerTile.captureMouse 提前返回，CraftClient.mouse 收不到输入。
- 中央飞行环表示 CraftClient 的 CraftAim；实际机头小环是另一投影。不能拿玩家 yaw/pitch 代替。
- 全屏 LaserPodClientController 会使 CameraOwnership 阻挡 CraftClient；不能真的进入全屏再声称飞控保持。
- EoStationRuntime/EoRackDevice 已支持 BEGIN_SUBVIEW/AIM_WORLD；客户端 renderTransform 与服务端物理姿态不一致时，本地角不能代替世界视线。
- AIM_SLEWING 会延长 manualUntil，捕获/跟踪时持续重发会破坏区域保持。F/G 后旧包与本地命令必须按 ackSeq 区分。
- EoClientSession 是单会话，tile 保存 nonce；坐标相同不代表同一会话，清理不能关闭别人新开的全屏或子视角。
- 预览仍使用 320×320 视频与全局子画面互斥/预算；原后台至少 200ms 与成本限制保留。

## 3 设计

1. RackSeekerTile 区分手动 I 与中央飞行随动；后者放行鼠标给现有 CraftClient，不设置全屏 camera ownership。
2. CraftClient 只读公开飞行指向；未锁时发已有 AIM_WORLD，客户端按挂架坐标系算视频云台角，保留限位与发射约束。
3. RackFlightFollowState 保护 TRACK/UNTRACK 回执延迟窗；ACQUIRING/TRACKING/MEMORY 交给原跟踪，G 后立即恢复白圈随动。
4. HeadTrackRenderer 按实际 key mapping 隔离 F/G，不同时改雷达；其他按键和输入优先级保持。
5. 本帧 VS renderTransform 更新后刷新视频 pose，渲染回调不发网络包。中央捕获单独有界提频，其他屏幕沿用原预算。
6. 下座/死亡/换维度/切控制模式或 token/失焦/服务端退出时清理中央模式；切挂架只释放自身 nonce。
7. 网络、NBT、Registry ID 均不新增或修改。

## 4 验收（本阶段固定）

- A1：有弹光电挂架 + 鼠标飞行 + 短 T → 中央视频和 BEGIN_SUBVIEW；未 requestEnter，全屏相机不接管。
- A2：中央模式鼠标输入 → CraftClient 改飞行方向；导引头使用同一世界方向，保留云台限位。
- A3：F 发 TRACK 后旧状态延迟 → 不持续 AIM 冲掉捕获；ACQUIRING/TRACKING/MEMORY 保持跟踪；G 后旧 TRACKING 不重新拉回。
- A4：F/G/发射只发给正确操作路径；重绑有效，B/J 等无关键保持原语义。
- A5：T/I 退出、空架/非光电架、服务端拒绝、下座/死亡/换世界/模式/token/失焦 → 退出中央模式；不误关新 nonce，不自动循环重连。
- A6：无合格挂架的短 T、长 T、独立 I 与原后台预览仍可用。
- A7：中央布局在多分辨率和 GUI 缩放下中心对齐、不越界；视频后白圈保持可见。
- A8：capture 正式相机映射、失败恢复与预算验证；失败不得误标有效新帧，旧世界/挂架图不遗留。
- 验证调用真实生产类；夹具结果不等于整包或实机。旧源码负对照必须实际表现出原鼠标输入冲突。
- 实机待验清单：两种光电挂架，左右/上下偏装，高速转弯，F/G锁解/发射，第一/三人称，热像/BSL，帧率和多人；不得用离线通过替代。

## 5 自检

- [ ] 源码和证据推送，准确提交号补在第 6 段。
- [ ] 生产源码相关编译与行为检查；整包构建结果单列。
- [ ] 旧源码负对照、既有相关回归、独立审查。
- [ ] 所有新增静态状态可清理；失败不吞异常伪造成功。
- [ ] 网络/存档/注册未变；整合线变化复核。
- [ ] 实机/部署状态与事实一致。

## 6 执行结果

施工中。已建立隔离源码快照并逐一核对 66 个 GitHub blob，与固定基线完全一致；不会使用其他会话未提交的工作树。
完整 reobfJar --offline 已实际尝试：缺 Gradle 8.1.1 发行缓存，wrapper 访问 services.gradle.org 报 UnknownHostException，尚未进入 Forge 编译或 sealCores。详见 tools/ai/eo_flight_overlay_20261213/build_probe/reobf-offline.log。不能提供发行 JAR 或部署结论。

## 7 风险与未知

扩大视频不会自动提高图像分辨率；保持 320×320 以控制额外渲染成本。中央模式提高刷新频率仍需实机判断成本。用户具体键位以控制设置为准。云端没有正在运行的整合包，真实画面和手感必须与代码验收分开。

## 8 审查结论

待候选源码与验证证据齐备后，由独立审查会话填写。
