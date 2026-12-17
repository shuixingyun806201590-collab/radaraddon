# 守城车辆的街面校验

用户报告刷车挂楼、相互挤飞。静态查到未知街高曾以候选高度代替，建造期 VS 世界盒可能尚不可用，固定 12 格间隔小于 N90M 和 IFV8 的 15 格车长。IFV8 蓝图高 4，沿用了卡车的 4.5 高度。物理弹飞原因仍待实机验证。

在 CampaignGroundTanks.siegeSpot 用街道索引和房屋占地筛选，再查 SiegeRoadPad 全车支撑和净空。GroundTankSpawner 预留车身半径。GroundTankBuild 实际创建前重查，沿用蓝图朝向，路面方块顶面加车体重心。不要把未加载的列、房顶或无道路数据的地块当成街道。

验证用 python tools/ai/test_siege_tanks.py --no-mutants。12 个生成场景三款车型均有地形候选，不代表每处都满足实机视线、人员、VS 世界盒和区块加载约束。实机复查连续生成、地面接触、狭道等待和存档恢复。
