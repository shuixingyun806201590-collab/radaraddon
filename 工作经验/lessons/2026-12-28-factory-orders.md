# 清理工厂图纸后旧订单仍须按原件数交付

- 已通过独立 Java 与库存边界替身回归。TK-017 首轮 94d41a637d0e 另验真实相邻单块保险库与出货口。航母、传送带和远距卸载仍待核对。
- 适用海猴 1.20.1 的 WorldTechSavedData、FactoryOrders、FactoryInventory 和 FactoryLink，2026-12-28。
- 关键词包括 retiredOrderOutput、retiredOrderCount、outputReady、portId、credit、部分取货、重放。
- 证据见 [工厂第三册](../../docs/ai/tasks/2026-12-28-factory07.md) 和 5248e596094e 下 tools/ai/factory07。

## 两种数量的含义

旧存档只保存配方 ID、批量与倒计时，outputReady 记的是批次数。一份动力铁轨或探测铁轨有 6 个成品。删除图纸后若以单件结算，旧单会少给。若先部分插入再把剩余件数当成批次，二次领取还会放大。

新单在扣料成功时固定成品与目标，旧单首次结算才迁移。订单内 amount 始终使用实际件数。旧槽 0 至 2 保持不变，整备槽追加在最后。旧图纸的交付映射不能用于新开工。

向指定槽写入物品时，先用槽内已有数量和堆叠限制计算能装入的数量。创造模式可能清空插入参数，必须以实际槽内增加数为准。单测覆盖 63/64、满槽、不可堆叠和容器限量。

## 出货端和基地

同一坐标拆掉再放回的方块可能已属于不同订单。核对维度、坐标、所有者及随机端口编号。方块实体的 id 由 Minecraft 保存注册名，编号单独用 portId。邻接保险库先确认控制器与成员均已载入，再获取物品能力。取料失败按实际扣出内容逆序回退。虚拟编制只发票据，收货成功才清槽。

## 同时核对图纸、入库和实际挂载

查到导弹与挂架的物品图纸，仍须逐个核对 UNIT BAY 的下单入口。94d41a637d0e 里 rseji-tv 对应长钉。重用这个键会让已有订单或机队换装。caa26d487873 为 KH-38MT 单独增加 rseji-kh38，沿 HeavyRecipes.unitKey、HeliRoster.kind 和 HeliRack.item 校验实际挂载。离线运行 FactoryLoadoutCheck，再由联合包核对两单入库。

## 收货与调拨方向

首轮 01-fob 图中前线可以选目的地，但 DispatchRoutes 要求来源是已就绪的后方基地。SupplyView.targets 是同阵营列表，存在目标不能证明可以发送。前线保留招募与驻留操作，跳过整组发送控件，后方核对双方 ready。刷新可能早于下一次渲染，点旧按钮时再校验发送方。按钮参数与最终权限仍由服务端校验。

## 复验

1. 运行 FactoryOrdersCheck，覆盖旧三槽、六件一批、整备与制造并发、部分取货、失败改投及同票重放。后端为幂等测试替身。
2. 运行 PaymentChecks.py 和 BlockChecks.py，检查锁箱、失败回退、同址换块、满仓、单向能力、拆副块与跨区保护。
3. 联合游戏中使用真实 Create 保险库和漏斗复核扣料顺序，卸载出货区块并确认手取余量。用后勤真实基地重试，核对接收账本仅增加一次。

## 真实弹药与改送

- [1228 联验](../../docs/ai/tasks/2026-12-28-flow1228.md) 中的 laser_aam、dev_tactical_6 是图纸 ID，后勤补弹以输出物品 ID 计数。两端用 HeavyRecipes.strategicProduct 共用白名单，服务端再验注册、归属、后方、容量和票据。配方数量乘批数后冻结，切勿用批数结算。
- 先入库后丢回执，若改送时先覆盖原址，票据签名不符后将无法正常重试。只用本次目标请求入库，失败保留原址和 UUID。实体 CBC 必须附 Projectile，不能只给空的 autocannon_cartridge。
- 旧核心移位后，单靠登记时验距会继续抽取原址箱子。每次抽取复核，超距解绑，VS 暂时失联只暂停。看 NeighborAmmoChecks 与 FactoryOrdersCheck。
