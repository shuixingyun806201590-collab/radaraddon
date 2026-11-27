# 逻辑弹药：身份、存档与坐标边界

来源：[实施任务](../../docs/ai/tasks/2026-10-12-munition-runtime.md)。2026-10-12；以下为源码/边界桩复现，尚非游戏验收。

- **重复UUID必须隔离到独立列表。** 把重复记录和正常记录重写同一列表，会在排序改变后替换权威状态；原权威弹终止后还会复活隔离旧弹。`MunitionSavedData`使用`unread`单独保留，不能自动回收为active。证据：`test_munition_runtime.py`两轮保存/终止重载回归。
- **实体插入前后都核对事务代次。** `addFreshEntity`可同步触发Forge事件；仅插入前检查不足。插入回调终止/换代后，应撤销新表示，不能覆盖旧引用。证据：同工具的插入重入回归。
- **箭矢朝向不是Entity视线方向。** Projectile的正yaw/pitch按`atan2(vx,vz)`、`atan2(vy,h)`写入；`getLookAngle()`的X/Y符号相反。接入时按弹轴约定恢复，再做一次船坞→世界方向转换；不要用载机总速度代替弹体轴。
- **有票不代表可碰撞/伤害。** `hasChunk`可能仅表明holder等级。地形用`getChunkNow`，伤害需实体区域已就绪；事件等待期间持续续租整个区域，不能只续未loaded块。过小active上限小于单事件需求会永远等待。证据：`test_munition_terrain.py`169块事件、FULL readiness、expiry回归。
- **虚拟显示不能恢复原版物理。** 超时/退出兴趣但原生客户端实体尚存在时继续由快照入口管理，等待删除/重新订阅；旧代次和同tick迟到状态不能复活模型。实际联机仍待验。

每次bug修复的过程与失败试法放任务卡；只有带复现/验证的结论才加入本文件。纯内核零分配、替身测试通过都不能推导TPS/FPS达标。

## G1注册前置（2026-10-12）

二选一构造器会把非0种类默认为火箭，不能只放宽decoder范围就扩弹种。现用不可变目录同时连接配置、工厂、爆炸适配和显示；未知类型拒绝/隔离。schema2写稳定弹种ID，旧schema1仅0/1迁移；网络使用有界ID+profile版本，独立通道升2。临时第三类型kind300的40项回归通过，验证不受原byte种类限制，测试类型不进入jar。旧版本jar不会自动理解schema2，回退须保留配套存档。接口见[接入卡](../../docs/ai/tasks/2026-10-12-munition-g1-registry.md)，真实存档升级/握手仍待测。

## HSE 跟踪交接与远爆（2026-11-27）

- Forge StopTracking 后当 tick 开始回显。按玩家排除原生跟踪，再选距内最近 64 枚，仅到期条目读取完整姿态。每个活跃实体复用一份姿态，同 tick 多个玩家共享；Forge 47.3.32 的 SimpleChannel 在调用线程先编码后投递。同一 UUID 在客户端优先画原生实体。验证入口 `tools/ai/test_hse_echo_server.py`，四玩家、200 枚已跟踪和全超距两个稳态在替身世界各 8000 tick 零分配。
- 远爆的粒子尺寸和远平面是两道独立的限制。远爆沿用面包军火库 AGM 的 ExplosionlargeParticle、ExplosionsmallParticle，每帧对相机相对坐标与粒子尺寸同时缩放，逻辑坐标保留在爆点。单发事件走同一粒子额度但跳过连续尾烟的相位抽样，避免一次性事件永远错过。实测用服务端 Level.explode 发起事件，按实际渲染帧截取 96/500/1500 格画面；软件渲染下同一帧可能跨过多个 tick。
- 开发映射里用 SRG 名直接声明 @Invoker 会被注解处理器拒绝。原版受保护 onHit 通过 Forge 的 ObfuscationReflectionHelper 在服务器启动时解析，失败时整体关闭。这次 47.3.32 候选启动实际记录 ready=true hooks=63。

- 验证高速航弹时按出生 UUID 追到逻辑记录。原生实体被接管后坐标不再更新，实际位移看记录的 position 与 elapsedSeconds。未生成列可无票推进；已卸载待落盘、状态读取失败或缺船体几何都不能当作空气。整机五种挂架的逐拍对照见 HSE 整合卡。
