# 专服启动时分开查地形、类加载与蓝图

- 在 TERR-2 包已启用、生成器是 NoiseBasedChunkGenerator 的前提下，查 ContinentWorldOverlay.compatibleBase。八项取自生成器的 NoiseGeneratorSettings，不能用维度的可建高度推算。日志的 noiseSettingsId 供定位，实际拒绝条件看 mismatches。GpsSeedCapture 另查 ID 白名单，不能由一个系统推断另一个系统是否启用。
- 新建原版普通世界用 level-type=minecraft:normal，配合已有的 radaraddon_continent_terrain。启动应见 installed regional continent 与 original settings=minecraft:overworld，重启应读回相同版本的 guide。既有 level.dat 不会随 level-type 改写。
- DISTXFORM 同线程相邻 INFO 不能代替调用栈。启动时用 JFR 记录 jdk.JavaExceptionThrow 含栈，按 invalid dist 分组。Class.getMethod 也可能解析目标类其它重载，等取得所有 Method 后再过滤客户端签名会太晚。验证服务端目标应指定实际返回类型、参数和声明类，记录 objectPos 等挂接结果。
- 大写 NBT 会被原版资源扫描跳过。先查构建索引、DsBundledAiSchematics 补入数，随后核对 TAOV 运行时 getLoaded 的逻辑键和别名。文件名、内部键和历史配方引用可能不同，不要批量小写化。

[专服对照记录](../../docs/ai/tasks/2026-12-28-mp-sea.md)
