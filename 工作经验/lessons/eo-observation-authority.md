# 光电输入、观测与发射边界

适用：2026-10-13独立光电重构。源码和生产类替身回归已验；实机手感、Mixin装载、5公里显示及压力数据待验。

## 症状与已确认原因
- 微移不响应、快扫丢输入：旧镜头手动死区和大增量丢弃；缩放按帧变化，高倍率增益未同步FOV。统一原始增量每帧消费一次、80ms按时间变焦；机械限速和屏幕灵敏度须分别处理。
- 串目标/假锁：雷达shipId、旧锁定NBT和近邻找弹能覆盖光电意图。锁定必须源于服务器真实可见观测；发射前用不可变合同绑定确切出生对象，旧路径按ownership退出。
- 解锁后仍能开火：10Hz测量间隙旧launch缓存仍在有效期。UNTRACK/CHANNEL/RECENTER/ACQUIRE必须立即撤销ready缓存；切挂架必须核对当前rack身份。
- 失锁后继续精确跟踪：记忆不能读隐藏目标新坐标，只按最后位置/速度短时外推。LOST后台设备不继续无限扫描；重新载入只恢复任务，不能恢复有效锁定。
- 无人机歪镜头/误遮挡：站台位置并非机体位置，世界Euler差不能表达横滚。真实ServerLevel适配器保存机体与局部设备引用，全姿态转换后测量；不改组装BE的FakeLevel归属。

## 证据与验证
- `tools/ai/test_eo_camera.py`：生产相机数学，30/60/144FPS、微移/快扫、变焦和高俯角。
- `test_eo_station.py`：生产station的解锁即时撤发、换挂架重新截获、失锁/重启与重复tick。
- `test_eo_weapons.py`、`test_munition_final_runtime.py`：确切出生绑定、固定照射源、旧雷达不可覆盖、新observer单次提交。
- `test_eo_environment.py`：未知/玻璃/水/烟/通道与缓存解码；未知不得当空气，粒子设置不影响判定。

## 不要重复的试法
- 2026-12-11 两型共用相机：VS 2.4.11 不提供 setPositionVS，正式包 Camera 只有 SRG 名；用现有 CameraPositions，不能只反射开发名并吞异常。VS 本帧 renderTransform 在 RenderTick START 后更新，相机须在 setup 后求解并按帧去重。代码/依赖确认，实飞待验；详见 [任务卡](../../docs/ai/tasks/2026-12-11-eo-camera-decoys.md)。
- 不用增大死区或忽略快速鼠标移动来“稳像”；不靠加长禁火秒数修错发。
- 不用射线最大距离、纯公式微基准或大量palette断言替代5公里和游戏性能验收。
- 不从源码目录以外的旧jar/旧副本回填源码；隔离工作副本与原目录存在并行改动时，先核对提交和交接。
- 新worktree除libs还需本机被Git忽略的tools/seal。若sealCores报SealJar CNF，先核对工具是否存在；不得把未封存jar当生产包，也不把私有封存工具/密钥补进Git。

## 2026-12-13 中央导引头与鼠标飞行

- 源码与环境夹具确认：I 的 RackSeekerTile.captureMouse 提前返回会吞掉 CraftClient.mouse；中央模式应保留唯一飞控输入写入者，读取同一个 CraftAim，用 BEGIN_SUBVIEW 接通挂架，不能进入全屏吊舱后再抢回鼠标。
- 自由随动使用已有 AIM_WORLD；TRACK/UNTRACK 后以 ackSeq 隔开旧回包，捕获/跟踪/记忆期间不持续发 AIM_SLEWING。原云台限位、服务端可见性/发射合同不改。
- 子会话所有权必须同时核对位置和 UUID。结束、换挂架、切档及模式退出不得关闭同坐标的新全屏会话；F/G/I 的短按锁存随模式清理。BEGIN_SUBVIEW 可能被服务端静默拒绝，未确认 5 秒退出并提示，只能用户重新发起；已确认会话不按此超时。
- footer 由一个入口负责，避免旧/新提示叠字。用户12-13手绘纠正：鼠标圈、机头圈和导引头准心分开；视频中心取实际导引头主视角投影，不能固定到鼠标圈。已知目标距离才引入挂架视差，无距离时投影方向，不编造屏幕偏移。
- 同轮定位：短T开启视频后motion.reset()清空原420ms翼侧运镜。相机选择拥有过渡，子视图只幂等加入；T退出必须关子视图，不能盲目toggle。I仅开关翼侧子视图，鼠标继续飞控。遮罩在退出过渡中也保持隐藏；主投影拒绝嵌套捕获/阴影。证据见任务卡第9段及eo_wing_view_20261213。
- 子画面相机同样要用正式映射，退出捕获恢复 Camera 内部实体和位置/朝向、主 framebuffer；失败不能标成已交付视频。中央提频必须继续受全局互斥、公平和实际成本预算约束，后台规则保持。
- 证据：[任务卡](../../docs/ai/tasks/2026-12-13-eo-flight-overlay.md)、[交互回归](../../tools/ai/eo_flight_overlay_20261213/README.md)、[捕获预算](../../tools/ai/eo_flight_overlay/test_feed_budget.py)。源码、生产类行为夹具、局部真实 MC/Forge API 编译与整包/实机严格区分；本次整包因缺 Gradle 缓存和 DNS 失败受阻，未部署，BSL/高速实飞待验。

- L/F固定点、真实吊舱租约与旧会话：[定点激光](eo-fixed-laser-point.md)。
