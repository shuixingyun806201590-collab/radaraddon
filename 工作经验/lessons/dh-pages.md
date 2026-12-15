# DH 小批量地形读取和边界复用

海猴 2.4.5-b，案例见[空中地景三期](../../docs/ai/tasks/2026-12-15-dh-column.md)。先看 FarMeshFlight 的 dhLevel、dhImport、miss、failure 和 pages，再看 direct/merged。后两者是给 DH 的列数相关操作，持续增加不能证明反向导入成功。

- Forge 的 BlockStateWrapper.AIR 包着 null。只有 isAir() 明确为真才能还原成空气。缺列、缺少下界、错世界、非空气的未知方块不得冒充空气。
- DhApiTerrainDataCache.clear 遍历键时直接移除，多页有 fastutil 迭代器异常。一个软缓存只拥有一个对齐的 64×64 页，用算术右移计算负区块。确实返回的页在缓存清理前解码，不能长期持有、二次关闭或直接写 DH 的数据。读线程保持单任务闸门和超时。
- DH 邻区读取使用相反边界。例如往北取邻区时读它最南边一排。只在有完整本地边界或有未过期的原生副本时省略原生请求。只复制应用覆盖前的边界，按世界、树、reloadPos 清理，每次给 DH 新建独立数据源。中央区域仍需全覆盖，预览不替换原生列。
- 测试使用 tools/ai/dh_column_probe/pages.py 和 run.py，分别对比同数据的普通 API 和整页导入、四向邻边与未命中，保留临时数据库摘要和真实 Mixin 绘制对照。区块数据已存在、缺失和首次生成分开报数，不能相乘推算 FPS。
