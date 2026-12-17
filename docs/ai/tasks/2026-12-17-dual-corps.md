# 城市双军团联防
海猴 coord15，已装 29296296d528，59 项无缺。

计划板两支守军共用城址键和战区，campaign 25。开局完整班交替分配，分军团补员，空降补员走 IL-76，无核弹型。重装组合装甲上限三，摩托化搭空降保留两辆 IFV8 和冷却。仅管理测试入口沿用普通编成。
守城刷车采用道路规划高度、房屋排除、整车支撑和净空检测。原车朝向生成，避免刚加载就旋转扫墙。建造队列按半径占位，实体化前再查 VS、人员和地形。城防 TAOV 高度由路面顶和模型重心确定，IFV8 的货车高度超车高时回退几何中心。
本机改动编译、AirCorpsChecks 4096 次、test_airlift、攻城基础检查通过。后续合入电车修复后测试生成城镇、组包，游戏内 VS 落地与联防待验。

已合入现装 a5a64bbe55cc（A53588AC）及电车道 b787776099a4。test_siege_tanks.py --no-mutants 4527 项通过，12 个地形样例均有三款车辆候选，随后把 36 个候选计数改成断言。仅地形回归，实机待验。

海猴已装 c1ba4277df04 / F7E04239，D:/CodexBuilds/releases/dual-corps-c1ba4277df04 保留旧包和校验记录。reobfJar、sealCores、成品与安装校验通过。test_siege_tanks --no-mutants 4563 项通过，AirCorpsChecks、test_airlift 通过。test_siege_rules --no-preview 唯一失败为首都切区 3390ms 超 3s，前版亦超时。待实机观察连续三车、VS 接触、两支守军和地图一致性。
