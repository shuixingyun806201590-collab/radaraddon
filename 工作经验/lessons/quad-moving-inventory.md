# 四联装构件库存与世界坐标不能混用

- Owner：Codex；2026-12-01；[平台卡](../../docs/ai/tasks/2026-12-01-vehicle-combat-platform.md)。集成前发现，尚未作为游戏运行 bug 验收。
- 原 `QuadFrameEntity.setPart` 会对 `worldPosition` 调 `level.setBlock/sendBlockUpdated`。Create 构件的 BE 可以配真实 Level，却持构件局部坐标；直接沿用会写错世界方块。`QuadMount` 明确区分世界与构件，后者只改现有 BE、结构信息和 actor NBT，不调用世界写入。
- Create 0.5.1.j 的 `AbstractContraptionEntity.setBlock` 同步方块状态，不能替代同类型 BE 的库存同步。四联装另用 `quad` 协议 1 的 S2C 包更新已有客户端 BE，带实体 UUID 防止实体 ID 重用；native block/actor 快照负责重进追踪、存档和拆装。当前帧、快照、显示不能各记一套弹药。
- 扫描只能在同一个 `QuadMount` 的地址空间内沿轴查已有段件；不能用世界邻格填补断开的构件。出生点用源实体实际姿态，再走现有船坐标桥；取速度/操作者的原挂点与局部格分开。
- 原发射入口 `addFreshEntity` 拒绝时，不改段件、GPS、下一槽、快照或客户端弹体。接受后才清当前槽，保留另外三槽。空发动机框的可选 `Launcher` 标记保留车组地址，不是弹药副本。
- `tools/ai/test_crew_quad_mount.py` 执行生产扫描/存储/提交：1308 断言；世界误写、空快照、未变换出生点、假发射成功四个反例均拦截。MC/Create/VS/网络/实体生成边界是显式替身，不能代替真实转炮塔、联机、存档与渲染检查。
- 无效做法：只刷新方块状态；构件用世界 BE API 扣件；世界扫描替补断开的段；只验证“调用了发射”，不看 native 返回值；把离线坐标替身通过说成 VS 运行通过。
- 运行待验：旋转/倾斜船、高低机嵌套、客户端已追踪与晚加入、载弹拆装保存、手动右击命中四槽、弹翼离架。蓝图镜像/绕弹轴旋转后的槽号映射尚未专项验收。

## 原尺寸拼接弹的同类边界（2026-12-01）
- 原 `scanContraption` 在 seed 失效时会找第一导引段；`tryFireMounted` 也自行选第一枚。车组绑定必须走 exact seed + 发动机地址；`OrdinanceMount` 不跨世界/构件、不回落邻弹。原入口保留兼容，车组入口单独限定对象。
- 构件局部 ZERO 不一定是不可消耗的支架；自定义粘胶炮塔可把发动机放在锚点。只清布局内的真实部件，不能通用地跳过 ZERO。生成拒绝不扣件；接受后清相应 block/BE/actor，其他弹体保留。
- GPS 用已有制导段，block/actor 快照用于追踪与拆装；车组页面读服务端确认值。本阶段没有新增渲染库存，不能把原 quad 的包直接套用不同 BE。
- `test_crew_ordinance.py` 的 1553 检查与7反例包括原尺寸扫描/燃料/精确提交、世界误读边界、ZERO与姿态。姿态期望值必须独立计算：使用同一 worldPoint 同时生成实值和期望会放过未变换反例。后端24及原伺服桥69通过；真实 Create 拆装/客户端同步/VS 运动发射仍待验。

- 真实依赖追加核实：Create 0.5.1.j 服务端 `readBlocksCompound` 在生成 block 信息后返回，`presentBlockEntities` 不保证完整；不能让仅 NBT 的燃料落入“无 BE 的旧装药默认值”。`ContraptionSnapshots` 用原 NBT 恢复所需类型，无有效快照拒绝，车组四联装也从 blocks 发现恢复。夹具必须覆盖清空 BE 缓存后的状态。

## 飞行模式补充
- `CrewFlightProfile` 与 GPS 都写同一制导段，但每个操作必须独立提交 block/actor 快照。测试先改模式再改 GPS，会由后一次保存掩盖前一次漏保存；本轮删除模式保存的反例曾存活，增加“只改模式立即清 BE 缓存重载”才捕获。不能只检查两个操作之后的最终快照。
- 原 `copyGps` 同时复制激光频道；显式剖面绕过 GPS 继承时，应单独保留频道，再让原 `stampPlan` 决定目标/点火。`test_crew_profiles.py` 执行实际初始化方法，世界/实体/雷达边界仍为替身，未证明真实飞行或渲染。
