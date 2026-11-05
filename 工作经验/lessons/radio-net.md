# 战术电台：同步错位、越权回复、退款不撤免破坏区

- 状态：源码 + 离线替身已验（javac 编译真实类）；编译与实机待验
- 适用范围：`radionet/`、`network/RadioNetSyncPacket`、`client/RadioNetClient`；2026-11-05 @feat/radio-reset
- 检索词：电台 断线 64 站点 标记太多、别人替我回照办、轮盘收到、不破坏 取消 退券 护盾、地图旧标记
- 来源：[RADIO-R1 卡](../../docs/ai/tasks/2026-11-05-radio-r1-reset.md)、[PL-014](../../docs/ai/plans/PL-014-tactical-radio-reset-20261105.md)

## 事实与根因
1. 同步包解码"最多读 64 条"但不跳过剩余字节，服务端又不限量：>64 条时后面的字段读错位，替身里旧解码器抛 `string too long`（实机即解码失败断线）。列表上限必须编解码两侧一致，且解码要读完声明条目。
2. 回复/回读/MTO 只判同 IFF，不判收件站；`callId=0` 还回落到全网任意呼叫。
3. Milu 退款路径（取消、登出）退券但不撤免破坏区；区对所有爆炸生效，可反复刷成护盾。第一批先让窗口归属任务；第二批按用户 D2 删除全局区，改为只免米露弹体（`MiluNoGrief`）。
4. 客户端静态缓存未挂 `ClientDisconnectGuard`，换档后地图显示旧标记。

## 修复与无效尝试
- 有界视图 `RadioNetView` 作唯一同步出口 + 解码读完丢弃超额；`RadioNetRules.canAnswer`（收件站或同船站点）；米露"不破坏"只认弹体标签与创建时 8 格内归属（`MiluNoGrief`），不再有坐标保护区；`RadioNetClient.clear` 挂断线守卫。
- "按坐标划免破坏区"保护的是所有人的武器，不是自己的弹药；要免就按弹体/归属判。
- 不能只在解码里加大上限：旧客户端仍按 64 截断，服务端必须 ≤64。
- 客户端标记过期不能用"客户端时钟 < 创建时刻就删"：客户端时钟可能略落后，会把刚标的点删掉；留 200 tick 容差。

## 另见
- 队友机呼叫完成却没开火（R6）：[r6-wingman](r6-wingman.md)
- 站点键不一定是方块（BP-1 背负电台用 y=-2040 虚拟键）：凡把站点 pos 当世界坐标 / 方块用的（`ring`、`handoff`、BE 查找）先判 `RadioWornKey.isKey`；`syncNearNet` 不能按"最近"换台，先用玩家最后同步的那台。[BP-1](../../docs/ai/tasks/2026-11-05-bp1-backpack-radio.md)

## 下次如何验证
`python tools/ai/test_radio_r1.py`（含变异体与基线反例）；实机按任务卡第 4 段 a–f。

## 定位入口
`radionet/RadioNetView`、`RadioNetRules`、`RadioNetOps.findCall/answerable`、`MiluNoGrief`、`RadioServerConfig`、`network/RadioNetSyncPacket.decode`、`client/RadioNetClient`。
