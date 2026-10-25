# 观战与离线录像边界

- 来源：[OBS-01](../../docs/ai/tasks/2026-10-25-cinematic-observer.md)，2026-10-25；生产专项回归/代码审查已验，游戏和真实GL未验。
- 客户端假镜头不是区块订阅：由服务端授权旁观者位置跟随，保存并恢复原位置/模式；连续跟随不每拍重复teleport握手。VS世界跨维共享，查船必须严格验证维度。
- Forge InputEvent.Key 在部分原版操作之后触发；Escape可能已打开PauseScreen，数字键已进入热栏队列。退出和独占快捷键需要处理这些已发生状态，不能只看screen==null。
- START→STOP→START不能只用pending布尔接收active/inactive：旧回执会关掉新会话。取消后等明确stopAck，普通拒绝不算确认，服务端对拒绝/限流后的取消仍回一次确认；客户端32项/服务端187项回归通过。
- 地形裁切会把本来机体外的镜头压回机身；裁切后推回外侧又可能穿地。用固定预算候选点同时满足两项约束，全部失败明确退出。生产反例24项通过。
- 12模型缓存面对13船不能仅依赖访问LRU：draw读取会把非当前优先集合保活、逐帧驱逐下一待烘模型。显式retainWanted，预算失败留就绪占位，避免无限重烘。
- renderSingleBlock 在Fabulous下可能选择 translucentItemSheet，其输出指向 live-world item FBO。标题画面用MAIN_TARGET材质层；仅在finally恢复FBO不能弥补此前画错目标。与真实JOML/缓存回归合计326项通过。
- 离线展示必须说明初始外观/姿态和可见Projectile范围；不得把对象消失记成命中，不补造没有采集的地形、破坏、动画、烟雾和声音。历史场景与真实世界状态隔离。
- 录像失败保留缓冲、提供重试；pending写盘未收主线程回执前不能开始新录像覆盖失败数据。生产Recorder32项、codec261项通过。
- 真实VS运动、断网返回、Oculus/BSL、复杂透明面和长录制帧率必须实机另验；模拟边界和编译不能替代。
