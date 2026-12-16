# DH 小批量地形读取和边界复用

海猴 2.4.5-b，案例见[空中地景三期](../../docs/ai/tasks/2026-12-15-dh-column.md)。先看 FarMeshFlight 的 dhLevel、dhImport、miss、failure 和 pages，再看 direct/merged。后两者是给 DH 的列数相关操作，持续增加不能证明反向导入成功。

- Forge 的 BlockStateWrapper.AIR 包着 null。只有 isAir() 明确为真才能还原成空气。缺列、缺少下界、错世界、非空气的未知方块不得冒充空气。
- DhApiTerrainDataCache.clear 遍历键时直接移除，多页有 fastutil 迭代器异常。一个软缓存只拥有一个对齐的 64×64 页，用算术右移计算负区块。确实返回的页在缓存清理前解码，不能长期持有、二次关闭或直接写 DH 的数据。读线程保持单任务闸门和超时。
- DH 邻区读取使用相反边界。例如往北取邻区时读它最南边一排。只在有完整本地边界或有未过期的原生副本时省略原生请求。只复制应用覆盖前的边界，按世界、树、reloadPos 清理，每次给 DH 新建独立数据源。中央区域仍需全覆盖，预览不替换原生列。
- 测试使用 tools/ai/dh_column_probe/pages.py 和 run.py，分别对比同数据的普通 API 和整页导入、四向邻边与未命中，保留临时数据库摘要和真实 Mixin 绘制对照。区块数据已存在、缺失和首次生成分开报数，不能相乘推算 FPS。

## 空中只刷新脚下

- 主世界高度 384，实机 DH 顶部的显式空气常延伸到相对 385。旧测试只用 384，读到了整页也会全部拒绝。快速和公开 API 同步裁到世界上界，仅接受超一格的末段空气。缺底、内部断层、额外两格或实体越界都要拒绝。pages 增长而 dhImport=0 时查 invalid 与 skyTrim，再查读速。
- 高速时只优先最近的前方页仍会追着已经经过的区域补图。在飞行路径前面留出读取距离，按页中心投影枚举，转弯重排，限制近远扫描的占比。FlightChecks 只测队列。实机要看 ahead 和 frame_ms，区分已有数据、读入、地形已上传与屏幕可见。只读现有数据无法替代首次世界生成。

## 导入后帧时间波动

- 看 AllocationWindow 的区间和分配量、FrameCost、TickStall，再看工作线程栈。导入成功不代表单块代价低。起伏地形按侧光切段可能超过输入段数加 512，此时退回整块展开，每块要走近十万格。先合并相同材质和侧光的邻段，再按需扩容。模组材质的地图颜色需要真实邻列，用脱离世界的列查询，不能用空壳。RunBench.irregularTerrain 应触发扩容且不走 dense。
- 慢帧会串行执行多次客户端 tick。视觉工作按帧限制，不能阻断订阅、取消和释放。超时看工作线程完成时间，消费延后也要核对世界和会话。服务端发送的性能用同一块新旧编码逐字节对照，避免协议漂移。

## 进世界或切回旧版网格，先看到断墙再逐渐恢复

- 查截图当局的 build 和 generation。FarMeshWorld 的 answered 可能重复，tiles 是缓存量，last 混有物件调用。FarMeshFlight 的 ahead=off 也可能只是镜头静止。用 FarMeshHorizon 分看 baseDraws、objectDraws、pending、previewReady 和 viewBuffers。后者取当前视线前方 512、1024、2048、4096 格各五个采样点的已发布网格键，不能代替最终像素。
- 只调整请求顺序没有保证。旧上传队列把全部待细化的父块排到精细块之后。用当前地形树的稀疏层级填补空白，请求、着色、发布的在途量一起算，保留精细更新名额。回归见 tools/ai/FarMeshHorizonTest.java，覆盖停留、转向、旧键清理、限流、收敛及关闭配额。冷启动还要单独看 AllocationWindow 的城市线程和 DH 分配，并区分累计分配与堆常驻。

## 飞机偶尔追上地形边界

- 离线只测限流函数会漏掉正式调用点的开关。确认默认 meshPutQuota 开、flightGuard 关时也调用 requestBudget。若 pending 仍长期超过 128，对照版本、速度、迟到回包与着色吞吐。低速稳定时窗口可到 256。
- 联看 FarMeshHorizon 的 viewBuffers 和航向采样 worstMissing。cachedAtWorst 高先看发布与上传，低先看 DH 数据到达、读取机会与 recovered。early 只记提前发布次数。不要用累计缺列推断同一时刻的可见率。用已封装 jar 作类路径编译 tools/ai/dh_column_probe/flight/Arrival.java，对比同预算下延迟可读的页面，真实帧耗时另测。

- 连续空读先看 recovered、retrySkips 和 FarMeshPrepare 的 deferred 与 failed。未命中不代表迟到，不能无限重试。压测需同时覆盖永久缺失、恢复、相同显示列与预览转正式。PageBench 分配量仅含读取线程，不能代替实际帧耗时。

- db3a2fe66 的 aheadRoof 包含在 ahead 内。检查 absent 与 waiting 分辨无数据和上传积压。复用限同资源同内容。
