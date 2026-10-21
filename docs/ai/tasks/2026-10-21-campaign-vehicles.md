# 战役节点地面载具：道尔 / 猎豹 / T-72 + 热成像热源

- 执行：Opus（用户 10-21："接地面载具，给控制区 AI 节点用"）。审查：未执行。
- 美术：`origin/art/vikhr-apu6-20261021`（art/tor、art/gepard、art/t72、art/wrecks），只取生成物。
- 交付：`feat/arm-seeker` → `integrate-20261014`。

## 设计

- 新 `CampaignKind` TOR / GEPARD / T72（末尾追加，按名字存档；固定部件 speed 0）。
- 布置（`CampaignVehicles.add`）：PAC / 岸防节点道尔 1、猎豹 2、T-72 3；雷达节点道尔 2、猎豹 1、T-72 2；
  工兵补给点 T-72 2；打击节点无。旧存档由 `ensure` 补一次。朝向按单位固定。
- 道尔：自带雷达（`enemySees`），只打空中目标（VS 飞行器、飞行的玩家），射程 `tor_range` 2500；
  8 发待发、每车最多 2 发在空中，打完装填 60 秒；用 9M96 弹体做指令制导（道尔活着、目标在射程内才导）。
  走战役 tick，不需要加载区块；登记为辐射源，可被反辐射弹打。
- 猎豹：方块实体驱动，规则同节点近防炮（VS 载具 + 步行玩家），射程 `gepard_range` 500，双炮点射。
- T-72：方块实体驱动，只打地面/水面 VS 载具（`t72_range` 400）和 300 格内步行玩家，约 8 秒一发、散布大；
  打船有方块破坏，打人不炸地。
- 被毁：殉爆特效 → 方块变残骸（WRECK，不再受保护），残骸模型；`vehicle_recovery` 600 秒后、玩家都远离时由
  `repairComponents` 补新单位，新车铺设时清掉残骸。
- 模型：glTF → `tools/ai/import_gltf_vehicle.py` → `vehicle_models/<id>.json`（int16 定点打包三角形，保留部件节点），
  `CampaignVehicleRenderer` 按同步的炮塔偏航 / 炮管俯仰 / 雷达旋转 / 道尔弹位绘制。
- 热成像：`ThermalEmitter` / `ThermalEmitters`，热成像通道重画这些方块实体的渲染器。已接：战役载具（开火、燃烧残骸更热）、
  舰队 / PAC 发射架（刚发射更热）、Patriot 阵列雷达、AI 近防炮。

## 未做 / 待验

- 载具只有根方块碰撞，玩家可穿过车体；伤害按 `CampaignKind` 方形碰撞盒算。
- 美术的发射 / 开火 / T-72 炮塔抛飞动画未接；道尔用 9M96 弹体模型。
- 渲染为逐帧提交顶点（每车 1–1.8 万三角形），视距 192；多节点同屏的帧率需实机看。
- 编译待 Grok 打包；进游戏验收：布置位置、朝向、开火、残骸与复活、热成像发热。
- 测试：`tools/ai/test_campaign_vehicles.py`。
