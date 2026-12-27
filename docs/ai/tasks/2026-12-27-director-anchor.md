# director1227 · 导演临时保活与追踪

## 目标与范围
海猴 integrate-director-20261227，基线 be7a73800 含 cedf377851dd 和 106。仅本地集成服所有者，保持多人权限、协议、外部模组与存档格式。复用导演现有取景、视口与 PNG 管线。

## 机制
- 向集成服发布最新焦点，服务端线程校验身份、维度、边界及 VS 船坞。录制跟随录制中心，导出跟随镜头目标，可用 /director anchor set [radiusChunks] 改成固定中心。
- 独立 TicketType radaraddon_director，距离 2、forceTicks=true，先退后加。半径 2–5 含两圈 FULL，默认 25 张实体票覆盖 81 个 FULL，最多 49 张覆盖 121 个。原版玩家视距与生成依赖另计。无永久强加载写入。
- 跟踪依赖真实玩家位置。目标进入实体模拟后，临时旁观移到上方，等待客户端区块与近景网格。恢复位置、朝向、模式、飞行及速度。录制期不改游戏模式。拒绝骑乘、肩宠、睡眠、他人视角。
- stop、abort、clear、末帧、加载失败、客户端退出、服务端掉线、换维度、替换、世界卸载与停服清理。导出期间 clear 会停止导出。手动空闲 6000 tick 清理，票 120 tick 过期，40 tick 续期，30 秒无心跳撤销。

## 验收与审查
- 轻测负坐标、滑窗、瞬移、收缩、上限、续期、失败与幂等清理。
- TK-017 一次性世界。实测原位与目标相隔 192 格，导出前确认地形及步兵已离开客户端。核对首帧前真实客户端 UUID、亮度、地面网格、模型和服务端模拟，再核对取消与正常收尾。
- 核查无 Registry、存档、票据持久化或网络协议变更，不向运行包安装探针。返回状态只在内存中保留，进程异常终止不保证执行清理钩子。

## 首轮问题
TK-017 director-anchor01 的 192 格重载、Forge 实票 49/25/0 和双路径返回通过，但只有一名士兵的 take 首图出现两名与蓝色友军标记。SiegeSoldierRenderer 直接继承 EntityRenderer，绕过了 RenderLivingEvent。改为在 shouldRender 按导演当前帧 UUID 排除实体现身，在主导出视口隐藏专用喊话和友军标记。复测同时检查客户端仍持有该 UUID、实兵绘制时钟冻结、回放模型已画。

## 构建、实测和交付
- 已推登记 81c80b02a7a3，含 147ba13c49a1。干净离线 reobfJar 与 sealCores 通过。正式包 SHA-256 为 6ABA0E6A18A58E9B6BAEC1F50456135391AACA95D36718E481351B2B61A7176A，无探针。共享清单 149/149。轻测窗口 2093、镜头 2652、时间轴 126 项通过，命令见 [nativecheck](../../../tools/director/nativecheck/README.md)。
- TK-017 director-anchor02，960×540、视距 4。临时世界保留 AI，手动半径 999 收缩为 5，Forge 实测 49 张实体票。录制默认 25 张，玩家保持创造。clear、rec stop、abort、完成后两地 shouldForceTicks 均零，getForcedChunks 始终为零。
- 从 (8.5,72,8.5) 两次远切到水平相距 192 格的步兵，客户端事先均无目标区块或该 UUID。首绘亮度 15，步兵已重新同步。3 帧取消和 40 帧完成均恢复创造和原位，误差 0。正常轮实兵 tick 前进 1371，含预热 43 次都有地面及模型，重复绘制 0。40 张 PNG 均不同，首中尾亲审。IS_LAST_CLEANUP=true。
- 证据在 D:/CodexBuilds/director1227-anchor-proof，含原图、视频、events.txt、anchor-check.txt、frames.txt、build.txt 和正式包。首中帧背景远岸仍有 LOD 接缝。按水面 Y=63、首图像素 (600,265) 投影估计约 130 格，超出当前保活窗口，非深度读回。未改远景或扩大票预算。未实机强制掉线、停服及换维度，未测试专服。
- 玩家正常退出后经协调，11:36:30 仅海猴已装 81c80b02a7a3，覆盖前后均为 149/149，SHA-256 与正式包一致。旧 CE6DDA54 在 C:/Users/3k9s/CodexBuilds/director1227-backup，主包已交 limb1227。未启动玩家客户端，未修改配置或插帧附件。workspace.py check 有既存 crew-controls 旧包路径失效。
