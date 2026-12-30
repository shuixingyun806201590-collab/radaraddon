# 航炮远景高度查询

独立分支 perf-cannon-surface-1230，基于 integrate-cannon-1230 的 5560171be6ad。保留原有已加载区块精确碰撞与远景命中反馈。

## 修改

- CannonFarSurface 沿用每个 ServerLevel 独立的 4×4 格、16,384 项原生键 LRU。原有 DhGroundServer.cachedSurface 已读取内存实测与完成的瓦片，缺失时原来会在每个新格同步求高。现在所有维度共用 8 次/服务端刻的生成器额度，未命中队列去重，旧请求按维度轮转。维度卸载清队列，区块卸载使本区高度失效。
- 当前缺失区段起点不高于维度海平面直接按水面截停，目标入口之前全段高于维度上限则跳过。按 8 格水平网格采样，在高度余量不超过 16 格时回到 4 格细查。高度跳跃的窄脊仍有粗采样误差，海平面下的干地按用户指定水面规则处理。
- AutocannonBallisticsManager 在服务端刻开始续检。AutocannonShot 等待期间保留原步终点和穿甲计数，CannonFlight 将缺列边界对齐，避免回放邻近实心段或漏查。无新增区块加载、票据、网络或特效改动。

## 检查

- 工作树 D:/CodexBuilds/flow1228。构建前 290/290，compileJava --offline 成功，有既有注解处理器等警告。见 build/far30/gradle.log 和 build/far30/checked/。
- CannonFarSurfaceTest 覆盖海面、维度高限、负坐标、高台垂直俯冲、远景缓存、LRU 驱逐、代理优先、跨维度额度、等待与重入，另测 30 组 400 / 800 / 1200 格俯冲。1,000 次重复 64 格横向弹道模拟，8,000 次采样有 8 次冷求值。4,096 个独立冷格 512 刻清空，最大 8 次/刻，极端分散射击会推迟命中。
- CannonBallisticsTest、CannonImpactTest、CannonPenetrationTest、CannonVtTest、AutocannonVfxProfileTest 全过。64 格同路模拟的命中率仅适用于该用例。未联机复测 Spark、未实拍、未打包或覆盖。
