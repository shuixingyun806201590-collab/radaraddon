# HSE-VIS-2 implementation candidate

依赖 VIS-1 88d92d0d；分支 feat/hse-vis2-weapon-echo。未合入 FLY-1 待验分支，未部署。
- A：far_visible_weapons = 原 chunkload_weapons + 53 个源码注册清单核对出的显式额外 ID；far_visible_exempt 两项覆盖（exempt 优先），不是已证全部注册类型。尚需全注册表防漏审计，不能声称通过验收 3。实际 join 中漏项 WARN；启动时全注册表类型映射仍待补。
- B：弱引用表 2048、最近 64、按既有同步周期、世界坐标、Forge Start/StopTracking 事件代替原卡的 chunkMap.getPlayers 推断（FLY-1 已纠正原卡“区块发给玩家才会 track”事实）；停止原版跟踪后 10 tick 滞回，原版跟踪开始立即停回显。该差异请审查批准，特别检查初次加入及跨维度。
- C：独立插值器复用原逻辑弹药的有界时间插值规则，而非复用含 CATALOG kind 的 MunitionDisplayTrack（通用 raw id 不适配）；60 tick 过期、128 proxy、实际 UUID/逻辑轨迹优先、2 格视锥、黑名单和自有缓冲。未证动态模型的 NBT/layout 依赖。
- D：尾烟移除 hasChunkAt 硬门，仍只对有已知尾烟判据的类型出样本；保持原索引、频率和距离。尚需确认所有新类型进入 ActiveMissileIndex。
- E：监听 Forge ExplosionEvent.Detonate，使用映射字段只读提取世界爆点/半径，16 个限流；逻辑事件在 commit 前登记坐标同 tick 1 格去重。未证自定义 CBC 爆炸是否发该事件、光影/声音表现、事件跨 tick 及特殊 NBT 模型。
- 弹药通道 9→10；ID 4 WeaponEchoPacket，ID 0–3 不变；主通道不改，客户端/服务端必须同版。旧版本拒绝握手。
- 生产候选未编译/未实机。当前服务器候选列表和网络行仍分配对象，未达到原卡稳态 0 分配；待性能台架测量并优化，不能填为通过。未修改实体飞行、制导、爆炸毁伤、票据规则或外部实体。全部原任务卡验收条款仍需执行。