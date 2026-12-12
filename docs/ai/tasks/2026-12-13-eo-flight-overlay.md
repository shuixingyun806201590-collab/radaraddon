# EO-FLIGHT-1 中央导引头与鼠标飞行并用

> 当前轮：用户于 2026-12-13 补充手绘，要求保留先前平滑翼侧运镜，并区分鼠标操控圈、机头圈、武器实际指向准心。第 1–8 段保留 PR44 历史事实；与手绘冲突的中央固定布局由第 9 段明确取代，不能继续按旧 A7 验收。

- 状态：源码审查通过，整包/实机待验；2026-12-13 01:01（UTC+8）开始，本次用户截图明确指定 GPT 接手。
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

- [x] 源码已推送：c319aaea5fed6d8be8103b254cfa7e8808a3bcff；后续文档/证据提交不改生产 blob。
- [x] 16 个生产类行为夹具联合编译运行；6 个捕获相关生产类使用真实 MC/Forge API 局部编译。范围与限制明确。
- [x] 新旧源码负对照、既有相关回归和独立审查完成，见第 6/8 段。
- [x] 生命周期、nonce、失焦及无 ACK 超时清理；失败不伪造成功帧。
- [x] 网络/存档/注册未变；远端生产 blob 与工作树逐一核对一致。
- [x] 实机/部署未运行，如实保留。
- [ ] 完整 reobfJar/sealCores：BLOCKED，缺 Gradle 8.1.1 缓存，下载 DNS 失败。未生成发行 JAR。

## 6 执行结果

- 初版源码：270f4edea2596fc49dbb5f7d5490c71a6362c53d；独立审查三修：c319aaea5fed6d8be8103b254cfa7e8808a3bcff。基线 merge-base 为 f7a3d8b24767，无其他会话改动被删除。
- 10 个生产文件：中央子视图、飞控共享方向、ACK 屏障、实际绑定隔离、会话身份清理、中央视频预算和正式相机恢复。
- 独立复测：71 项交互行为、28 项真实 HUD 方法路由、28,221 项状态/布局/几何、24,271 项生产调度检查通过。调度默认行为与旧生产实现 12,000 次调用差分一致；不把数量当成游戏或性能验收。
- 旧源码负对照：短 T 契约 9 项中 4 项失败；旧 HUD 方法 28 项中 6 项失败；旧调度在中央 50ms 要求失败。精确初版270f上的额外17项有4项失败，修复版c319同套17项全过。
- 独立审查发现并修复：服务端静默拒绝 BEGIN_SUBVIEW 时永久连接中（未确认5秒退出，不自动重连）；正常退出残留 F/G 锁存；底部两套提示相差2像素造成叠字。均保留初版失败与修复通过证据。
- 既有回归：test_eo_camera 2429、test_eo_tgp_feel 389、test_eo_client_session 18 全过；feel 自带故障注入按预期失败。
- 编译：行为夹具编译16个实际生产类；捕获专项以真实Minecraft1.20.1/Forge API局部编译6个生产类（兄弟模块为声明夹具，-proc:none）。现成MC jar不是完整Forge patched环境，不能宣称全工程编译通过。
- 完整 reobfJar --offline 实际尝试受阻：Gradle 8.1.1 缺缓存，services.gradle.org 报 UnknownHostException，未进入 Forge 编译/sealCores。日志在 build_probe/reobf-offline.log。
- 未覆盖用户游戏目录，未启动游戏，未部署专服；无网络/存档/蓝图迁移。用于实机的发行JAR必须由完整整合线构建、sealCores通过后产生。
- 证据入口：[交互与旧回归](../../../tools/ai/eo_flight_overlay_20261213/README.md)、[独立审查](../../../tools/ai/eo_flight_overlay_20261213/review/REVIEW.md)、[捕获预算](../../../tools/ai/eo_flight_overlay/test_feed_budget.py)。合线状态和最终提交以 [PR44](https://github.com/shuixingyun806201590-collab/radaraddon/pull/44) 为准。

## 7 风险与未知

扩大视频不会自动提高图像分辨率；保持 320×320 以控制额外渲染成本。中央模式提高刷新频率仍需实机判断成本。用户具体键位以控制设置为准。云端没有正在运行的整合包，真实画面和手感必须与代码验收分开。

## 8 审查结论

独立 task_history 审查 c319aaea：源码审查通过，无剩余确定源码阻断。A1–A6 的实际生产交互/旧源码反例、A7 的布局与提示专项、A8 的调度及局部真实API编译均有证据；完整OpenGL/整合包/多人/BSL/真实帧率仍为待验，不记PASS。详见独立报告，审查者未实现本任务生产代码。

## 9 用户手绘纠正：翼侧运镜与三个指向

- 开始：2026-12-13 02:35（UTC+8）；执行/构建负责人：GPT root；投影实现 projection，行为验证 wing_validation，独立审查 camera_review（不实现生产代码）。
- 基线：integrate-20261014@e4f9342d87fd1d3a80c00e2e7962908f58cfdc15；独立分支 fix/eo-wing-camera-20261213。前次合线081e004至该基线的变更仅涉及其他地面载具、交接和经验。
- 已确认根因：PR44在短T成功接通视频后调用motion.reset()，清空420ms相机过渡与变焦；视频固定屏幕中心误把鼠标圈当武器准心。当前纠正保留原相机空间轨迹和投影规则。
- 源码提交：e622f13e9656058608ca2590d35a141a38420a4f，已推送；[PR46](https://github.com/shuixingyun806201590-collab/radaraddon/pull/46)。后续验证/文档提交不改这5个生产blob。

### 本轮固定验收

- B1：短T保留原420ms可反向翼侧相机过渡及1–4倍平滑变焦，同时幂等开启合格挂架子视图；再次T平滑退出相机并关闭子视图。无架仍可翼侧观察。
- B2：I在翼侧模式仅开关导引头视窗，鼠标始终驾驶；I退出/超时/空架后下一次T退出相机，不反向重开视频。独立非翼侧I保留原手动导引头；长T仍走旧吊舱。
- B3：鼠标圈来自飞行指向，机头圈来自VS渲染姿态，武器准心/视窗来自所选挂架实际受限视线；不固定中央，不用鼠标坐标冒充。方向对齐时允许自然重合，不造假偏移；有可信有限视距时保留挂架与翼侧相机视差。
- B4：主画面投影使用同帧真实view/projection与renderTransform，嵌套捕获/阴影不可覆盖；身后/非法投影不伪装成中央真实准心；视窗屏幕边缘处理和文字布局有界。
- B5：导引头启用时不叠加旧摄影大遮罩；保留视频、独立准心、状态及锁定/发射约束，T/I提示区分视角与视窗。
- B6：保留A3–A6中的ACK、唯一鼠标写入、nonce/失效清理与既有输入路由；捕获预算和网络协议不改。真实生产交互及旧版本失败反例验证，局部API编译、整包和实机状态分列。

### 本轮执行与审查

- 五个生产文件：FlightPhotoView保留原过渡/变焦及幂等T入口；CraftFlightHud在退场过渡保留指向环；RackSeekerTile接入I状态、主投影与第三准心；RackSeekerProjection处理有限视距/方向；RackFlightFollowState仅缩小视窗到36%短边、128–240 GUI像素可读范围并保留原ACK屏障。
- 自检：17个完整生产类配记录式MC/Forge/VS环境、真实JOML，87项新运镜/输入/投影和64项未放宽ACK/会话/生命周期通过。已知旧源码12项相机契约中6项预期失败，证明运镜消失；不再执行已被用户取代的固定中央布局要求。
- 投影：真实Minecraft1.20.1 Vec3/JOML 42项解析检查通过。main pass/嵌套/阴影隔离、锁定视差、G后旧回包、屏幕边缘裁剪有整合断言。自由随动与鼠标方向一致时允许自然重合；没有虚构挂架瞄准距离。
- 局部真实API编译：7个完整生产类及RackSeekerTile.onWorldRender原样方法通过，使用实际MC/Forge/JOML/RenderSystem。兄弟模块和原VS射线为声明；缺真实VS jar和Forge patched KeyMapping，不能冒充完整模组编译。
- 远端核对：5个生产blob与独立审查工作文件逐一一致；compare的merge-base为e4f9342；GitHub试合并3b2e18e4935be3490111408677d8f06fbb49faa8的整棵树与已推候选9af2705a961b06969330c79971316c1890fe05ae相同，无额外语义变更。
- 证据：[本轮验证](../../../tools/ai/eo_wing_view_20261213/README.md)、[API编译](../../../tools/ai/eo_wing_view_20261213/api_compile.log)、[本轮独立审查](../../../tools/ai/eo_wing_view_20261213/review/REVIEW.md)。camera_review于02:48 UTC+8完成：e622f13源码通过，无本轮确定阻断；独立重跑87+64、旧反例和42投影通过，5个远端blob与受测源码逐项一致。B1–B6源码/离线结论和实机限制见报告。
- 完整构建：前轮已实际尝试且因缺Gradle8.1.1缓存及DNS失败受阻，无新环境证据，本轮不重复同一失败下载。未产新发行JAR，未部署，未启动用户游戏；翼侧遮挡、实际画面/手感、BSL、高速和多人均为运行待验。

## 10 L/F 吊舱固定激光点

- 用户续加：L开启激光制导，F后持续照射F时的点，超出角度或5km停止。源码已推，开始2026-12-13 03:34 UTC+8。
- 基线：integrate-20261014@542704c8f2c2e371b9024c88a94515d6b89077cc；独立分支feat/eo-laser-hold-20261213。执行/构建负责人root；后端laser_server；验证laser_validation；独立审查laser_path_review（不实现生产）。本机目录radaraddon-laser-hold；任务登记3d9ca211，首个完整生产候选74f9fdef9768253bfda287ae63a39346d25c092e，[PR48](https://github.com/shuixingyun806201590-collab/radaraddon/pull/48)。
- 真实缺口：翼侧为EoRackDevice子视图，LASER被EoRackStations丢弃，设备没有发射器；普通吊舱F是可移动对象跟踪，不能当固定世界点。L未纳入短按锁存。读取TK-018与光电经验，沿用确切源/权限/会话/世界坐标不变量。
- 范围：实体吊舱/僚机可达判定、EoStationRuntime固定点、真实同船吊舱链接、EoStations/EoRackStations/EoRackDevice入口、EoIntent/State/Network、EoClientSession/EoKeyLatch/RackSeekerTile及完整吊舱L键、本任务测试文档。保留原飞控和运镜，不改campaign/天气/武器伤害/蓝图/注册或存档格式。

### C组固定验收

- C1：翼侧L使用实际绑定和短按锁存，仍由鼠标驾驶；真实同船已加载可用吊舱存在且无人争用才启用。无设备、不同船/维度、其他操作者、旧nonce不得产生假照射或夺控。子视图仍单一EoClientSession。
- C2：L后F在服务端接受该按键时以当前光轴取得新鲜中心观测，固定不可变WORLD_POINT；不直接信任客户端point、不延后捕获另一点，不随移动目标或机动漂移。普通非激光对象跟踪保持原行为。
- C3：固定点超过普通60tick记忆仍保持，AIM不覆盖；关闭T/I视窗不删除已建立实体吊舱照射任务。L关/G/显式新指令按定义取消；必要权限失效、退出世界、硬件移除清源。遮挡/未知时暂停有效光斑但保留同一点，恢复只回原点。
- C4：真实吊舱每tick检查距离<=5000以及机械可达范围，越界立即关闭请求/固定点/已发布光斑及陈旧发射许可，不等待2tick测量或5tick光斑TTL。实体155/-12/150度与僚机89.5度上限区分；不用变焦FOV代替云台角。
- C5：翼侧激光发射使用实体吊舱原sourceId/code/group与原服务端光学发射合同，挂架不变发射器；陈旧/替换光源不能放行。原非激光发射及满弹/权限条件保留。
- C6：状态明确区分激光开启请求、固定点与实际有效照射；L/G后旧ACK不得重新钉住准心。实际按键提示、定点/照射状态可见。
- C7：EO协议9→10，BEGIN_FLIGHT_SUBVIEW与laserEnabled/laserHold同步，两端同版；不改主通道编号/存档schema。新旧源码反例、完整受测类行为、真实字节编解码与局部API编译边界明确。
- C8：前轮420ms翼侧运镜、T/I状态、F/G ACK与nonce仍通过相关回归；独立源码审查、受测源码与远端blob相符；完整整包/GL/BSL/多人实际结果与夹具区分。

### 当前证据与限制

- 17个生产文件已推74f9fdef：固定点独立于普通OpticalTrack；完整/翼侧L先于F、短按与ACK屏障；真实吊舱按当前座椅同机、BE对象身份及租约认领，挂架不发光，源失效不自动换源。G回自由照射、L关闭；T/I只清镜像并保留实体已固定任务。协议10，完整HUD显示READY/HOLD/WAIT。
- 验证发现并修复真实缺陷：临时rack adapter被EXIT删除后，retired nonce也丢失，旧BEGIN能恢复flight权限。EoRackSessionHistory按世界/玩家保留有界历史，失效清理先记会话再移除runtime；原23项/1失败与修复后正例保留，不覆盖。
- 客户端完整生产类61项L/F、原翼侧87项和兼容64项通过；真实MC FriendlyByteBuf/NBT/Netty包55项通过；真实桥接10类62项与定向清理/重连3项通过；完整吊舱6个精确方法和连续L/F/G段18项通过，明确不是87KB整控制器编译。
- 服务端完整运行时及实际跟踪/源/值类型：历史51项、新固定点93项通过；实体/僚机精确可达性方法及完整EoGimbalMath336项通过。均记录完整生产文件SHA，物理世界、射线、传输、VS/Create是明确边界。
- 独立laser_path_review已按immutable候选从GitHub取回17个生产blob，逐字节与本地及清单一致；真实runtime+link+rack+directory共25个生产类联合23项通过，覆盖重入、两种tick顺序、G/L立即撤源、过界发射拒绝和关闭100tick仍保持。[独立审查](../../../tools/ai/eo_laser_hold_20261213/review/REVIEW.md)于12-13 04:03 UTC+8完成：源码及列明离线门槛通过，无未修复确定阻断；17变更中12类完整执行、3类方法执行、2类静态审查，限制分别记录。
- [完整证据](../../../tools/ai/eo_laser_hold_20261213/README.md)，包括旧源码负对照、各类源SHA和独立记录。此前C组固定验收未删改；前轮420ms运镜、T/I、投影与鼠标驾驶保留。
- 前轮完整reobfJar --offline已实际证Gradle8.1.1缓存/DNS阻塞，未出现新构建环境；本轮不重复同一失败，无新JAR、seal、部署或实机声明。客户端与服务端同协议10后，仍需实机检查照射、转弯、遮挡、5km/角限位、退出视窗续照、高速/BSL和多人。
