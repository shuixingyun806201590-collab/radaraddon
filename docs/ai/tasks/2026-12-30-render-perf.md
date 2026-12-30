# 12-30 客户端渲染开销

guard-50 · flow1228 / perf-render-1230 · 从 c4befb5e1 开始，构建前共享清单 283/283。游戏提交 a5df9d071221、09d1134f3179。仅本地验证，未推送、未覆盖。之后其他会话新增的功能不在此基线内。

## 生产文件和约束

1. cannon/client 下 AircraftCannonRenderer、CannonWorldMesh、CannonBeltModel、CannonBeltBuffer。弹链按方块实体缓存，逐项比较推进、抖动、余弹、可见弹种和光照，预解码面数据直写。资源重载、退世界、卸块、拆除均释放。保留包装消费者、近圆柱雾、光影和阴影路径。
2. fleet/client 下 SamModels、SamNode、SamWorldMesh、FleetMissileRenderer，另有 client/perf/FrozenBlockGpu。复用静态网格与现有光照管线，每个活动节点传当前矩阵。少于 64 面、非默认叠层、光影及特殊消费者保留原提交路径。原发射架近远迟滞 48/64 格、舱盖和偏移未改。
3. vs2/VS2ReflectionHelper。船坞带预判与官方坐标查询优先，船表调用句柄按类缓存，每线程每游戏刻复用对应维度的船表快照。
4. dhground/client 下 DhGroundObjectClient、DhGroundObjectCoarse。网络入库按键去重，最多 128 项或 4 MiB，丢弃触发重订阅。每刻最多 8 项、软预算 0.5 ms。粗数据遍历软预算 0.3 ms，最多访问 4096 项、移除 128 项、检查 128 页，最多排队两页、关闭 4 个缓冲，退世界强制清空。单项和驱动调用不受硬实时保证。
5. client/ShaderPipelineCompat，dhground/client/cloud 下 CloudGlState、CumulusRenderer、FalloutFilm、RegionalPrecipitationRenderer、StormWeatherVisual。按云层通道实际使用的纹理目标保存和恢复，保留历史贴图、混合及采样器，保留渲染线程身份至下一帧开头。

## 可复核证据

- 构建在 D:/CodexBuilds/flow1228，compileJava test reobfJar --offline --max-workers 1 含 sealCores，63 项 JUnit 通过。正式包 early-warning-1.0.0-alpha.jar，SHA-256 F2B6F75C8FE0F88E1E53BF027D5207A386BA60E7BE6A91D2EB52E1579C986A3E。25,981 项 CRC、版本、构建来源、资源、AI 索引和封存核对通过。
- 证据在 build/perf30/。belttest/fog.txt 使用实际顶点构建器和模拟枪身、显卡，10 型两组含混合法线共 3,384 对、6,923,072 顶点属性一致。预热后 192 静止帧 CPU 顶点 983,808 → 0，0 上传、192 次模拟绘制。连射顶点数不变。cloudstate/checks.txt 记录 20 组离屏 GL、降水 3388 项、风暴 3493 项。vs-check.txt 记录船厂判定、跨维交替及接口回退。旧 test_vsphys_static_ownership.py 针对 ShipQosManager 的历史签名断言失败，相关两文件与基线相同。
- objectQueue.txt 通过 26 项，bufferRelease.txt 记录 132 个模拟缓冲正常和强制清空。pruneOriginal.txt 与 prunePerf.txt 在 50,176 个合成列、196 页上测量，无 GL，预热 3 轮后取 7 轮。瞬移后各轮最慢单次清理的中位数 19.924 → 0.253 ms，静止每刻摊销 0.027 → 0.028 ms，392–393 次清空。工作摊开后完全清空需更长时间。以上数据不能推算实际 Spark 线程占比。

## 单实例

- TK-017 顺序运行，无覆盖。首轮 perf30-1798603162981863516 原版视距 2 区块，远处仅拍到弹体，远档不计通过。补拍 perf30-1798603707410244513 只改隔离测试档至 6 区块。正式包的全部原始条目与探针副本逐项核对大小和 CRC 一致。图库、逐帧记录与日志见 D:/CodexBuilds/flow1228/build/perf30/index.html。
- 最终 15 张采样图 GL 错误码均为 0。近 18.91 格、远 69.22 格，实读发射架 farState 在默认和 Photon 下为 false / true。弹体以相同世界绘制函数固定陈列。弹链用客户端装填和连续六次发射事件，余弹 64 → 58，实拍是连发后的状态。两次静止、重装与资源重载的 163,014 像素区域分别无差异。光影开关往返后有 6 像素微差。belttest/continuous.txt 用原运动与弹匣逻辑另测 60 / 144 fps 共 408 帧，2,241,120 顶点与旧版一致。拆除后弹链缓存为 0，重载后旧弹链缓冲已关闭，58 个旧网格有效数为 0。
- 2.5 GiB 测试档重载时 DH 提示内存不足，未崩溃。外部 ControlCraft 的相机注入与 Sodium 冲突，旧 tank30-art-1798588343143727682 同样可查。本轮没有新增 Mixin 冲突。历史战利品表缺失物品警告可在旧日志复查。未做玩家显卡同路线前后 Spark 对照、长航时显存曲线或全画面逐像素对比。静态网格在 GPU 转换前量化法线，存在细微明暗差异的可能。
