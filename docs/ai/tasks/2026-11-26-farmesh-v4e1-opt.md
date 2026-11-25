# FARMESH-OPT / VS-GHOST / FOG-WALL — V4e.1 性能与视角异常
状态：用户已批准将问题纳入计划；未开始根因修复。执行：Claude Fable 5.1（A，跨模块定位），审查：Claude Opus 5.5 高（独立会话）；由用户决定是否派单。GPT 本次只登记计划，不部署。
分支 `feat/farmesh-v4e1-opt`；基线 `freeze/farmesh-atmosphere-v4e1` @ e576983849aba9320e467295204b658587aefc59。V4f 保留实验；FCL 独立，不在本卡混入。

## 1. 用户证据
- 2026-11-26：用户实机认可画质，FPS 略低，明显优于 Claude 初始版本（无 FPS 数字，非量化性能结论）。Spark https://spark.lucko.me/YWgUV5BEvK ，本次尚无可读采样结果，不能据此认定热点。
- 两张用户截图 image(20261125-214304).png、image(20261125-214334).png（聊天附件，未上传仓库）：倾斜视角下海/天背景出现大面积浅蓝灰、硬边多边形，另图与真实木质乘坐平台同时可见；用户明确确认轮廓对应所乘 VS 船体。表现像残影/遮罩，不等于光照投影。未确认实际运行 JAR SHA、光影启停、DH 状态、帧持续时间或发生阶段。
- P0：不能让船体几何/深度残留投射到远景。先证明归属；不得把用户确认轮廓与根因等同。

## 2. P0 VS-GHOST 定位（先测后修）
1. 同一船体与世界机位，最小无光影/有光影 × FAR-MESH 开/关 × DH 开/关（逐项而非全量盲跑）；确认关闭 FAR-MESH 是否仍有轮廓。记录版本、配置、渲染路径、船 ID、相机世界位置、roll/pitch/yaw、坐标与时间戳。对照静止、滚转、快速转向、高空/低空、下船、第三人称、切换光影/窗口。短视频或连续帧记录残影是否锁屏、跟随船或留在世界。
2. 若只在 FAR-MESH 开启时出现：无光影重点 DhGroundComposite/prime、G/W 阶段及 legacy；光影重点 DhGroundMeshAfterPack.keepDepth/keepView/prime/end、DH 深度与 sky/composite ownership。检查同帧 scene depth、DH depth、mesh depth、owner、合成前后颜色；确认深度近远面、viewport、FBO、frame id、世界 generation、实际 VS camera transform 与 roll 一致。旧帧残留、投影不一致、船体被误认作地形或水面、GL 状态泄漏皆是候选，不能预设其中之一。若 FAR-MESH 关闭仍复现，转 VS/Embeddium/Oculus 路径定位。
3. 可选低开销诊断，按需单帧或限频抓取；禁每帧同步 readback/glFinish；记录 shadow/main pass、depth capture/consume frame 与有效性。用 synthetic depth silhouette 测错误 ownership、帧序不匹配、滚转矩阵和保护区域，随后真 VS 台架和实机验证。
4. 修复只针对已证实路径；失效证据不允许覆盖近景，禁止粗暴屏蔽所有 VS 实体、关闭正常深度测试、扩大偏置、整船透明或牺牲视距。不得改变 VS 物理、协议、DH 设置/库。保留 TK-023 所有不变量。

## 2a. P0 FOG-WALL — 特定视角白色雾幕（独立现象，与 VS-GHOST 共用台架）
- 新用户上报（2026-11-26）：仅在特定视角出现类似白色雾气屏障，截图 image(20261125-214937).png、image(20261125-214954).png（聊天附件，未入库）。两图均为乘坐 VS 木质平台、显著滚转视角、太阳可见；地平线附近可见宽亮雾带/灰白渐变。静态图不足以确定是否是异常雾墙、正常太阳散射或突然切换；以用户的角度触发描述为复现线索，尚不确定光影、DH、实际 JAR SHA、触发角范围及是否同 VS-GHOST 根因。
- 优先检查 V4e.1 的实际相机旋转与屏幕射线重建（DhGroundMeshAfterPack.keepView/end、INV 矩阵、horizonPoints、DhGroundMeshSky 以及 DhGroundMesh 的 dip/sky/雾盘）；核对 inverse projection/view 的坐标约定、roll/pitch、视线相对世界 up 的点积、地平线与球面曲率、接近零的交点分母与方向分支、矩阵和深度是否同帧。其次检查 FAR-MESH 外缘雾盘/雾带、云层合成、BSL 自身光晕/散射、ownership 边界，以及加载区/LOD 环切换。均是假设，不直接认定。
- 共用 §2 相机及深度采集。保持相机世界位置、FOV、分辨率、时间、天气、DH 加载状态固定，分别缓慢扫 yaw/pitch/roll（含接近 90°、过零和倒飞），记录异常首次出现及消失的角度；对照不乘船的相同相机姿态。优先做 FAR-MESH on/off，随后只按归属做光影/DH 对照。录制连续帧，判断亮雾是屏幕锁定、世界固定、跟随太阳还是环边界，以及跨角度是否不连续。避免把正常随视角变化的天光当成缺陷。
- 如证实在 FAR-MESH：同一姿态下分离 sky/ground/cloud/composite 输出；先做离线完整旋转矩阵的射线、地平线和雾权重连续性测试（有限值、角度连续、正负 roll 对称于场景条件），再用 GL 合成与真实 VS 台架确认。不能通过关闭正常大气散射、抹平所有雾带或减少视距来规避。
- 验收：在复现角度附近缓慢扫视不再出现非物理突变白幕，正常晨昏辉光/远景雾/海天融合仍保留；正滚转、倒飞、离船、无光影/有光影的受支持路径无新增近景覆盖，且无新增 GL 错误或显著帧时负担。保留冻结 V4e.1 对照截图和触发角/帧序证据。与 VS-GHOST 分开判定通过，除非有证据证明同根因。

## 3. P1 性能
- 固定分辨率、BSL 设置、DH 加载状态、视距、机位、世界时间、航线；对照冻结版、FAR-MESH off、候选。先预热，再重复测静止/高速飞行，报告平均 FPS、median/p95/p99 frame ms、1% low、CPU 工作线程/分配与 GC、GPU pass time（异步 timer queries，避免同步读回）。Spark 只能支持 CPU 采样结论，不冒充 GPU 计时。优先排查深度复制、MRT/合成、shader 热路径、瓦片重复上传及生成预算，按证据排序；不通过降低画质或视距换 FPS。
- 与 P0 共用采集工具，避免重复整机测试。保留 V4e.1 视觉、海岸、近景船体、水面、云、夜间、地平线；不要重新引入 V4f land MRT。
- 验收：相同场景下真实 VS 船体保持正常遮挡，无额外同形残影；连续滚转/转向及离船、切换渲染路径不复现；无新增 GL 错误、无近景误覆盖；保存截图/日志。性能候选需提供配对可复现帧时改善并证明无明显画质退化；目标值待基线测量，不伪造 FPS。
- 仅文档登记；无代码修复、无编译、无部署。冻结分支与 FCL 不变。
