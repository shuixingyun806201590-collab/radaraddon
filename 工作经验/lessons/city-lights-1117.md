# 老模板补灯、修会掉的方块（CITY-43）：补丁而不是改模板

- 状态：离线已验；容器真游戏普查已验（11-17）；用户整合包未验。最后核验 11-17
- 适用范围：`campaign/city/CityLights`、`CityHouses.patch`、`CityPlanner`（v50）；Minecraft 1.20.1
- 检索词：`补灯` `暗格` `刷怪` `会掉` `canSurvive` `挂墙旗帜` `吊灯` `活板门` `补丁` `CityLights`
- 来源：用户 11-17 原话"234做了吧"；[CITY-43](../../docs/ai/tasks/2026-11-17-city43-old-templates-light.md)；普查见 [城实机](city-realgame-1117.md)

## 事实
- 不改模板，给每个模板算一份补丁，v50 起建房后盖上。这样已建好的城（v49 及以前）重算时逐块不变。
- 规划里每栋房子的配色是抽随机数得到的（`houseColours()`）。补丁要和房子共用同一次抽取，不能再调一次：多抽一次，后面所有房子的配色都会变。
- 离线判断"会掉"照游戏的存活规则写，最后和普查的数字完全一致（旗帜 151、土径 58、吊灯 12、蕨 1）。第一版误报了 76 盏立灯，原因是两种情况没算支撑：
  - 关着的上半活板门顶面是满的，上面能放立灯；
  - 下半楼梯的底面是满的，下面能挂灯。
- 离线光照估计偏保守（半砖、楼梯、树叶当挡光），算出的暗格比实测多（4582 对 1748）。宁可多放灯也不漏，补完后容器普查是 0。
- 找不到天花板时，先放墙角立灯，再插墙上火把。火把没有碰撞，门和楼梯审计也把它当可通行，不挡路。只剩 2 盏立灯只能放在暗格本身。

## 无效尝试
- 灯找不到位置就直接放在暗格上：最初有 15 盏这样挡在过道里，加了"墙上火把"这一档后只剩 2 盏。

## 下次如何验证
- 离线：`python tools/ai/test_city_lights.py`（12 场景 + 变异 64）。
- 真游戏：`tools/ai/city/realgame/` 加 `-Dcity.all=true` 普查，看 `survey:` 两行都为 0。

## 定位入口
`CityLights.patch/make/weak/hang/torch/stand`、`CityHouses.patch`、`CityPlanner` 里 `MUT_NO_LIGHTS` 那一行、`tools/ai/city-tests/CityLightChecks.java`。
