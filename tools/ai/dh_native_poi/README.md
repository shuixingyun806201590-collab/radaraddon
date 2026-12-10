# DH 原生战区扩展：实现与验收入口

用户反馈重复地形路线降低帧率后，本轮让 DH 负责远景，扩展只安排实际城市/静态据点准备。它没有另建一套城市预览网格。

## 使用

- 默认 `radaraddon-dhground.toml` → `[client] terrainMode="native"`。
- `/radar_dhview native`：原生 DH 地形 + 有界城市/静态据点准备需求。
- `/radar_dhview legacy`：显式启用旧 FarMesh。由 native/off 切入时重进世界后再比较画面和帧时间，已有 DH GPU 缓冲需要重新上传才能补回旧模式的 footprint。
- `/radar_dhview off`：只停本扩展地形与 POI 需求；DH 自身与独立体积云保持各自设置。这是与 native 进行建筑准备开销对照的入口。
- `/radar_dhview status`：客户端模式/请求状态。这里的“已请求”不代表服务器已完工。
- `/radar_dhpoi`：权限等级 2 的服务端诊断，报告订阅、准备队列、物理请求、负载暂停、超时、dirty 及 `submitted_unconfirmed`；没有“客户端已显示”计数。

`dh_ground` 协议 **15**，客户端和服务端须使用同一构建并完整退出后重启。

## 范围与默认值

客户端请求半径默认 **4096 格**，可配置 512–16384；服务端 `radaraddon-dh.toml` → `[warzonePreparation] maxRadiusBlocks=8192`。服务端会按玩家实际世界坐标、订阅租期、世界边界和船坞检查范围，整栋建筑范围必须适合。

原生 POI 队列最多同时进行 **2 个**原版 FULL 区块请求，每 tick 最多发起一个，平均 tick 超过 **35 ms** 时暂停新准备/远端施工，取消、超时、释放仍运行。FULL 票据不把区域升级为方块或实体 ticking。建筑施工与地形生成仍有真实成本；这些限制不能证明任何特定 FPS 收益。

城市使用已有选址、规划、保护、施工日志和撤销系统。首版不提前决定尚未选址的全战区城市。既有节点提前建设 revision-3 静态建筑群，武器、驻军和 VS 实体仍由原有近端流程激活。旧 revision-1/2 据点保持原流程。

单人需本机 DH；多人需服务端有匹配的 DH 世界。DH 自身的 LOD 距离、网络半径和同步规则继续生效，POI 请求半径不是已显示距离。缺 DH 时不会自动启用昂贵的旧地形回退。

独立体积云保留现有配置与光影兼容条件。原 FarMesh 自带的高空天空、曲率、海平面圆盘/合成等仍属于 legacy；本轮没有声称将这些效果全部迁入原生模式。

## 验证入口

- [公共 DH API 与异步适配](access/README.md)
- [客户端实际入口、协议与生命周期](client/README.md)
- 服务端生产调度专项：`server/run.py`
- 城市和静态据点生产专项：`campaign/`
- [固定验收与交付状态](../../../docs/ai/tasks/2026-12-10-dh-native-warzone.md)
- [独立最终审查](review/FINAL.md)：绑定已推源码 `fb1928b763f10c7f307ee9a4ebf81040ea8b5528`；保留真实模板、持久填塘竞争、正常重开存档三项修前失败和修后复验。

专项会使用真实 MC API 和明确标注的项目/Forge 边界替身，不等于启动整合包。完整 reobf/seal、Forge/BSL/多人、真实 DH 入库/客户端可见性与帧时间仍须在项目构建和游戏环境完成。

交付见 [Draft PR #31](https://github.com/shuixingyun806201590-collab/radaraddon/pull/31)。源码专项复审与完整发行门槛分开；当前没有发行 jar、没有合线或部署。
