# AI 坦克炮塔：真装填走 CBC 速射闩接口；射界只有 ~390 m；方向从炮实体读回

- 状态：离线仿真 + 蓝图校验过；Forge 类路径 javac 见 GV-3 卡；游戏待验
- 适用：`ai/ground/gun/*`、`ai/ground/body/*`、`tools/ai/ground_blueprint.py`；CBC 5.8.2、VS 2.3.0-beta.10、Create 0.5.1.j；2026-10-29
- 检索词：GV-3 地面坦克 炮塔 装填 速射闩 大药筒 bigCannonInsert 稳定器 俯角表 蓝图 强力胶 炮身连接 Connections 射程
- 来源：[GV-3 卡](../../docs/ai/tasks/2026-10-29-gv3-turret-blueprint.md)、`test_ground_gunnery.py`、`test_ground_blueprint.py`

## 事实（反编译 / 数据包）
- 组装好的炮能自动装：`CannonMountPoint.bigCannonInsert`（机械臂同路）。速射闩先弹后药筒，每次 40 tick 冷却；冷却只在炮实体 tick 里走（要有控制器，TK-005 有）。
- 初速 = 药筒级数 × 2：满 4 级 = 8 格/tick；钢速射闩只扛 4 级。散布 8 要 6 个减散布格（弹所在药室 + 5 节空炮管）→ 炮至少 8 格。
- 8 格/tick、g = −0.05：+14° 平地射程约 390 m，350 m 飞 3.5 s。超出报 `above elevation limit`，交给战术层换位，不硬打。
- VS 把船坞里刚生成的弹挪到世界并加上船体点速度 ×0.05 → 火控 gunVel = 点速度 / 20；CBC 阻力 ∝ |v| → 求解器 quadratic=true。
- 钢炮方块生存放置不会自动相连：程序放方块必须带 BE `Connections`，否则组不成炮。
- 转台吃结构要强力胶；VS 把 `create:super_glue` 留在船坞（vs_entities），胶要在建船之后补进船坞。
- VS 不算结构实体的质量：炮塔组装后船只剩车体质量（T-72 蓝图 51 t / 组装前 76 t）。

## 做法与反例
- 有效：瞄准误差用炮实体 `toGlobalVector(…, 0)` 读回的炮膛方向算（CBC 开炮用的就是这个），船坞系 = 船体系，不依赖 TAOV 角度约定。
- 有效：世界目标 → 预测下一 tick 的车体姿态 → 船体系方位 / 俯仰；俯仰命令自己限速（CBC 炮座俯仰会瞬跳）。
- 有效：转炮塔时按扫过的整段方位取俯角下限，先抬炮再转（变异 `no-sweep-clamp` 违例 56 次）。
- 反例：每 tick 冷解算（≈150 µs）；热启动 + 每 4 tick 解一次 → 20–45 µs。
- 反例：不带 Connections 放钢炮；在世界里先刷胶再建船（胶留在世界）。

## 验证
`python tools/ai/test_ground_gunnery.py`、`python tools/ai/test_ground_blueprint.py`；游戏内 `/radar_gv3 spawn` → `target me` → `status`。
