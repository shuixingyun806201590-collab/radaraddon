# 爆炸破坏晚到几分钟：调度问题，不是算力问题

- 状态：编译通过、替身测试通过（含旧代码反例）；游戏待验
- 适用：WeaponDestructionService / DestructionJob / AmmoChunkLeases；latest.log 10-27、spark w3zWH1LOrx；卡 BLAST-3
- 卡死到重启（不是晚到）：见 [破坏队列卡死](destruction-wedge.md) / [TK-009](../tech/TK-009-destruction-wedge.md)
- 检索词：`炸了5分钟才坏` `ticks=` `heldBack` `rays=128` `OWNER_TTL` `ACTIVE_PER_DIMENSION` `radaraddon_weapon_destruction_v1`

## 事实
1. 旧窗口取队首 8 个；等区块、被 F1 挡的任务转队尾，新爆炸要等整队转完（N/8 tick）。2000 积压时齐射 2514 tick，服务每 tick 只用 0.05 ms。
2. 租约 40 tick 不续就过期，等区块的任务却要一圈才回来；队列 >320 时区块刚加载就卸载，任务永远完不成，跨存档积压（日志 `ticks=` 到 280 万）。
3. 转队尾还会打乱同 tick 重叠爆炸的先后：结果≠按到达顺序逐个做。
4. `heldBack` 每次扫全队列（spark：破坏时间的 58%）；等区块每步重新申请租约，每次 VS 反射。
5. 积压让每个新爆炸降到 128 射线。

## 修法（BLAST-3，不改结果）
- 队列不转队尾；`enqueue` 记 `seq`，F1 用 32 格网格（随机队列与 `heldBack` 逐个一致）。
- 等地形区块即停车，不再步进；所有租约每 20 tick 续到任务做完；读档任务最多 16 个同时持租。
- 本局任务优先，读档任务补空；被挡的挂到持有者上，持有者走了才再看；读档任务挡住本局任务时立即提升。
- 续租同一租约跳过船坞反射；停车/读档任务不算进降射线的积压。

## 不要做
- 不要丢旧任务、放松 F1、加预算（BLAST-2 这么做过，用户否决：牺牲效果、加卡）。
- 不要只在步进时续租：一圈比 TTL 长就永远做不完。
- 不要让读档任务和本局任务公平轮转而不做优先级继承：节点上的旧任务会一直挡新爆炸。

## 验证
- `test_weapon_destruction_backlog.py`：latency 37-51 对 2514 tick；exact 等于逐个做；drain 380 tick 对永远；inversion 去掉继承 923 tick。
- 游戏：新爆炸 `ticks=` 几十到几百、`rays=` 按半径；旧任务后台做完后不再出现。
