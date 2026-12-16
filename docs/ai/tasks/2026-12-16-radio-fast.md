# 电台快速机动与驻楼

基于城市 V54 4b028f98150c。双击快速机动、混编搭车、地图路径、逐栋选楼与出入。

- 战术电台保留配色、兵牌和右拖。移动模式显式选地面组，260 ms 内 6 像素双击右键快速移动（Shift 追加）。蓝色实路、黄色计划，绿色近期航迹，固定翼用驾驶方向，旋翼用下一航点。
- 快移按可用公路网比较起点终点各 4 个接入点，公路距离按 0.48 折算时间，绕远时直达。复用物理限速。超过 12 格时同批次 48 格内步兵复用后甲板攀爬与座位检测，12 秒上车窗口。320 格内末段 20% 下车，最少 5 格，更远按 200 格。超员步行。
- 兼容快照的已建战役城市按单栋点击。每栋门和轮廓从 CityPlan.House 提取，斜楼精确到列。地图至少每格 0.25 像素。首查可能需要等城市异步重建。高亮后右键只派步兵。只检查已加载块，按首层连通区域分配位置。现有双方 AI 处理楼内遭遇。驻守按在场人数统计，不直接改城镇阵营。右键空地出楼。自建建筑不在规划中。
- 无需更换蓝图，radionet 15，联机双端需更新。验证工具 tools/ai/coordination/RadioFastChecks.java、RegionPacketChecks、RegionSaveChecks。实机待验，包括多班进出、楼内相遇、远端加载、路况和物理动画。

## 本机交付

2026-12-16，Codex。integrate-coordination-20261215@c62c9bc90dc4 本机登记未推，已合城市 4b028f98150c。海猴由 9E4770E4 更新到 8685419BB2DAE0EEF957E504FCB8C7D26389A9E9B4117D1A1AC08D54430B5629，共享队列 28/28。仅本地客户端，专服未动。备份与模拟界面、楼内测试桩见 D:/CodexBuilds/releases/radio-fast-20261216-c62c9bc90dc4/。

reobfJar、sealCores、ZIP 及类和协议检查完成。成品 RadioFastChecks 487、RadioMovesChecks 4836、RadioSelectionChecks 33、CoordinationChecks 375、MarchChecks 4110、HeliChecks 39091。映射环境网络、NBT 和 CH-53 接送回归通过。320、543、960 宽模拟点击和五人驻守状态桩通过。未实际启动游戏。workspace.py check 仍报原有交接、索引超预算和历史链接问题。
