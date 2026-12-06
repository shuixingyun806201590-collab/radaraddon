# 雨声/雷暴及本机飞行停顿 2026-12-06

执行/构建：Codex。本轮独立审查未进行，不宣称审查通过。
源码基线：integrate/f15-cloud-fixes-20261206@9f57f4326；海猴 55A89E32。
范围：weather 的声音/降水一致性仍在调查；新增本轮已证实 Seat2 眼部查水同步等块漏网。只改 Seat2、眼部查询 mixin 与专用标记接口；不改碰撞、导弹、区块票或视觉质量。

## 证据与限制
- 用户原始 31.9 秒记录 2927 帧，平均91.6、1% low7.3、>100ms11帧、最大484.243ms；最严重帧 CPU31.25ms、GC0、sky-to-solid459.137ms、自研渲染41.792ms。不能把459ms全归自研网格，也不能把没有CPU时间一律说成GPU。
- 315.164ms帧中网格上传180.301ms。已有pacer=1仍会遇到单次操作超预算，缩总预算不能解决不可抢占的一次GL调用。
- 客户端暴跌前记录服务端最后完成tick566.175ms。该列是最近完成tick，不能视为每帧服务端耗时或当前仍未完成tick。
- speed_est_mps来自相机XZ位移，最低7.462，不是VS刚体速度。用户确认卡后自行恢复；本录制期间未见飞控解除日志。16:21菜单后解除是另一事件。
- 后续16:22:51–16:23:51限时JFR（与原trace不重叠）发现 Seat2.baseTick → updateFluidOnEyes → radaraddon$loadedEyeFluid → Level.getFluidState → getChunkBlocking。服务端该链记录park合计140.873ms；原实现只识别AbstractContraptionEntity，Seat2不在其内。这证明存在漏网路径，不证明原566ms全部由它造成。
- 同次JFR DH渲染列表读锁累计等待219.591ms；GC最大70.674ms；物理线程等待协程及Lua，不能把正常节拍休眠算卡顿。不能凭样本总数声称百分比归因。分配weight只是采样估计且本次权重异常大，不用作实测字节总量。
- 原JFR留本机 C:/Users/3k9s/AppData/Local/Temp/rain-flight-stall-1206.jfr；只入库选定调用栈，避免上传整份诊断元信息。原始用户CSV与摘要在 ../evidence/flight-stall-20261206/。

## 修复与验收
- [x] Seat2眼部探测只读已加载块；已加载水仍走原查询；未知返回空流体。普通生物/弹体查询保持原行为。
- [x] 22项专项覆盖缺块、水、空气、VS多次变换查询、非标记实体；完整reobf/seal。
- [ ] 同航线实机对比服务端长tick、>100ms帧与VS真实速度。未完成前不宣布不卡。
- [ ] 原始484ms帧还缺调用栈；下次trace stacks需覆盖该窗口，区分GL提交/回收、DH锁和调度等待。不能仅按后续JFR推断原始帧。
- [ ] 雨声：原版rain1..8约1.97–2.19s、首尾100ms RMS仅中段12–25%，直接loop周期淡出。待无缝衔接实现与真实听感验收。
- [ ] 雷暴：云storm仅coverage，而雨还受humidity/生物群系/高度约束，闪电又需rain>=.25；需共同场景验证再改，尚未宣布根因。

## 构建与替换记录
- b9e7cd363：22专项和reobf/seal通过。初包9C742C1A已备份替换，但构建前尚有上轮部署文档未提交，导致build.properties标dirty，标准部署日志拒绝。现在提交遗留文档后重打同一代码，不重复跑已过的专项；最终SHA以deploy-log为准。
- 正式游戏已正常退出。旧55A89E32及IF配置备份D:/CodexBuilds/releases/seat-eye-if-compat-20261206-163557/previous。
- 正式IF 1.2.18+1.20.4仍开启fast_buffer_upload。用既有校验工具只改该字段为false，配置a9192ef0→eb8ae0ff；自动备份radaraddon-backups/if-upload-999812c8e92d48dab9ac35f45fb5ebce。依据旧R7原机兼容验证；本版收益仍待同航线复测。
- 13区块未改；本次实际DH配置为64，原样保留；专服未部署；雨声和雷暴显示仍未修完。

最终正式构建 f88e45f80271，dirty=false，reobf/seal成功2m03s；已核验替换海猴SHA256 F159381589111A18AE7F1F9C519DE9E98D4AB3F14D8FF50D85EBF43B3CBD7417。标准deploy-log写入成功。未启动、同航线改善待验。用户已明确批准上传本轮帧记录/筛选栈/修复说明到既定项目分支，完整JFR不上传。

## 低空后续（源码阶段，2026-12-06）
用户当前使用游戏，明确要求先改代码，不退出、不另开实机。Owner Codex；新增范围 vs2/VsAhead{BuilderFactory,Prepared,Preparation,Column,World}、VsTerrainAhead。基线7020581b2。
- 源码确认 dense 碰撞体素在服务器线程逐段写4096次。候选将独立builder组装移至已有地形worker；不移动世界读取/有效性检查/addTerrainUpdates，不改碰撞类型或飞控速度。原始484ms帧仍不能归因给它。
- 每世界预留128个dense段（体素载荷2MiB），满额立即走原路径，不等待；worker异常释放预留并禁用该世界预组装，原raw结果继续。已真实加载、过期覆盖不足、提交异常均释放预留。
- 实际2.3 beta10的VSCoreImpl工厂字节码为new zX；zX仅拥有自己的DenseVoxelShapeUpdate，build交付后不再修改。离线必须用实际VS输出逐体素对照，并验证并发与失败释放。
- 开关 -Dradar.vspeed.noPrepareDense=true 保留完整旧路径，可同jar串行A/B。游戏待空闲后验，未替换运行中的jar。
- 原生VS专项实际通过：16,036断言，14,008,320体素值一致，8生产者同时128列；预留2,097,152字节体素载荷上限，满额回退、不等待，部分失败不发布、预留回收、重复释放无误、后续结果不篡改已发布数组。命令 tools/ai/test_vsahead_preparation.py --game-dir <海猴> --jdk <Java17>。不是实飞FPS证据。
- 增加仅JFR录制期间分配的 radaraddon.VsAheadTick 事件，20ms阈值，分别记give/ask/sweep、后台/主线程段数、急需地形量；用于下一轮与帧记录/真实VS速度对齐。平时无自动采样。
- 新60s采样发生在模型展示场景，有菜单操作；不作为低空回归，也不据此声称低空根因。原始文件留本机。

首候选7de0d4bcad9e完整reobf/seal通过3m38s、zipCRC/封存检查过，SHA f625aa35a1f4e4ed3bd8bdd259a4b481ec701bd50a044f548523464a029b6549。未部署：构建后发现正式包已由天气会话更新为eaa915bc4c7e/1FF0A3A6（排除无网络的假玩家天气发包，且已保留Seat2修复）。已合入该提交，需重建整合候选，不重复未变化的体素专项。当前用户使用游戏，只改代码。
后续同候选jar用 -Dradar.vspeed.noPrepareDense=true/false 单变量A/B，视距13、实际DH64、相同IF配置；记录真实VS速度、Y/已加载列AGL（缺块标unknown）、>50/100ms帧/服务端tick，以及JFR give/ask/sweep、urgent missing。先固定低空路线，再原F15控制学部件低于250m下降/回升；原484ms仍未定位完，实飞和专服待验。

最终合并候选8df75a83c：dirty=false、完整reobf/seal通过2m01s，SHA256 7fa41aa9643f2f9a0f503c81d9b3cd685935315811a4ab8943a181d989d5c300。离线真实VS体素16,036项与JFR诊断开关专项通过；未重跑未改动的专项。候选本机目录 D:/CodexBuilds/releases/lowflight-assembly-20261206；未部署、未实飞、专服/独立审查未验。已保留eaa915天气崩溃修复。Git HTTPS两次被连接重置，改用GitHub连接器仅发布本轮源码、专项测试和指定任务记录。自动审查拒绝整份交接/经验索引及其他任务记录，已从上传范围剔除；保留本地。远端提交身份会不同，本机候选仍以8df75a83c标识，源码内容一致，不能声称整棵文档树一致。
