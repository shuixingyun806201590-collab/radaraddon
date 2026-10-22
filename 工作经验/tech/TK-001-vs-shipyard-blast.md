# TK-001 武器打 VS 船不掉方块 / 外壳不破

- 状态：已缓解（源码已修，实测待验）｜首次：2026-10-14｜最近复发：2026-10-21｜耗时：4 轮
- 关键词：打船不掉块 船坞坐标 2.8e7 爆心 外壳不破 内部部件碎 copycat 炸弹 JDAM 导弹 weapon-destruction
- 牵涉模块：`destruction/*`、`bread/procedures/*explode*`、`vs2/VsPhysics`、`BlastWorldPoint`
- 相关：[经验](../lessons/destruction-ship-coords.md)、[整合卡](../../docs/ai/tasks/2026-10-14-integrate-jar.md)

## 症状
- 轮 1：导弹/炸弹打船有伤害和特效，船上一块不掉。
- 轮 2：只碎内部部件，外壳不动。
- 轮 3（10-15）：炸弹打船仍一块不掉；当时运行的 jar 来源不明（协议 356，提交未记录）。
- 轮 4（10-21）：吊舱 GPS 发射的鱼叉 / Kh-32 / Kh-35U 命中后什么也不发生；日志 `DETONATE at=-7970974,11523964,-27876473`（|p|≈3.1e7）。

## 根因
1. 约 38 个 bread 武器把 `blockHitResult.getBlockPos()`（船坞坐标，约 ±2.8e7）当爆心；破坏服务在那里找不到船，地形采样把船块当空气，船块区块不申请租约，任务一直等。
2. AI 船外壳几乎全是 Copycats+ 薄形状；射线按碰撞盒内长度给剂量和衰减，1/8 层只吃 1/8 剂量、几乎不挡射线，到不了 CBC 破坏线（10×toughness）。
3. （轮 4）GPS 弹没有 `target_ship`，原始命中直接进 `burst`；实体命中的 `getLocation()` 是被撞实体的原点，目标船上的实体原点按那条船的变换又换算了一次。雷达弹走 MGS 体素接触，不受影响。

## 不变量
- 交给爆炸的任何位置，先经 `BlastWorldPoint.worldOrNull` 换成世界坐标（`WeaponDestruction` 所有入口已做）；换不了就放弃这次爆炸，不猜。
- 方块按整格计剂量和衰减（同原版爆炸），不按碰撞盒长度。
- 炸点离弹自身超过 `2×速度+16` 格就改用弹的世界位置并记 `hit_point_far`（`FleetBurstDiag.nearRound`）；实体命中一律用弹自身位置。新武器路径必须走这道闸，不能再各自换算。
- 船域等待有上限（`SHIP_WAIT_TICKS`=100），过后跳过该船，地形照常。
- 爆炸在船上一块没碎，必须在日志里留下 `[weapon-destruction] blast … -> <结论>` 一行（`DestructionTrace`）。

## 无效试法
- 只把剂量改成整格、衰减仍按薄层厚度：正对爆心的格够了，斜射线从薄层后的空气穿过，面上只破 2 格（整块墙 118 格）。
- 只看 `latest.log`：破坏服务原本不记日志，查不出卡在哪一步（因此加了 trace）。
- 用"jar 里有这个类/方法"判断运行版本：同名 jar 多次覆盖，必须看部署日志提交号或启动协议行。

## 回归保护
- `tools/ai/test_pod_gps_frame.py`：用日志里的真实炸点验证远点被拒、真实船体命中保留。
- `tools/ai/test_weapon_destruction.py`：薄 copycat 层与整块墙伤害相同、toughness 6 能开洞；trace 结论分类 7 条。
- 实测：打船后搜 `[weapon-destruction]`，末尾 `-> ok` 才算船上碎了。

## 复发记录
- 2026-10-14｜船坞坐标爆心｜`eo-fixes-20261014` d04156b
- 2026-10-14｜薄 copycat 外壳｜e78c6d5
- 2026-10-15｜炸弹打船一块不掉，运行 jar 不明｜加 trace facff2a，待用整合线 jar 复测
