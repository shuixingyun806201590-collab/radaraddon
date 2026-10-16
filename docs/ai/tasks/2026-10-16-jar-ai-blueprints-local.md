# jar 内置 AI 蓝图：本机交接结果

- 构建负责人：GPT，本轮仅本机验证和交接；不替代正式代码审查。
- 源码提交：`taov-jar-blueprints@35019d4a4731cfef6e6bd81eaad2d2fe36e2f7e4`，未修改游戏源码。
- 用户于 2026-10-16 要求停止后续测试，随后要求仅上传 GitHub；不部署、不合并整合线。

## 已有结果

- 工具回归：39 passed，0 failed。
- `reobfJar --offline`：BUILD SUCCESSFUL，含 sealCores，耗时 1m 56s。
- 最终 jar 内 10 份蓝图与源码逐字节一致；ZIP CRC 正常；三个 seal payload 存在，三个 Work.class 不在包中；构建标识 `35019d4a4731`、`dirty=false`。
- 产物：`D:/5-blueprint-verify/build/libs/early-warning-1.0.0.jar`，58,557,206 字节。
- SHA256：`8c68bb5098315de58f30413c51c10a86379cb1d3298506460f01a24261ed790b`。jar 留在本机，本次 Git 提交包含说明和证据，不包含二进制包。
- [包检查](../evidence/2026-10-16-jar-ai-blueprints/package.json)、[运行读数](../evidence/2026-10-16-jar-ai-blueprints/runtime.txt)。

## 实际运行及测试步骤修正

独立客户端 `blueprints-35019d4-test`，Forge 47.3.32、TAOV 0.7.21，使用复制的隔离测试存档和独立配置，未放外部 `ai_schematics` 文件，三个正式整合包未改动。

1. 日志确认本模组 10 份蓝图均从 `radaraddon:ai_schematics/*.nbt` 资源加载。该 TAOV 版本先原生加载数据资源，所以补充注入日志为 `added=0 skipExisting=10`；不能只以 `added=10` 判通过。
2. 当前 TAOV 的 spawn 命令要求坐标。截图中的 `/cai spawn default noxes` 不完整，首次调用失败。
3. 空池执行带坐标的 spawn 会返回 1，但没有生成船；命令返回值不能单独作为成功证据。先 `/cai join default noxes` 建立池，再 `/cai spawn default noxes ~ ~20 ~40`。
4. 随后读到船体 ID 25、`default-noxes`、AI 网络、世界位置与非空多方块包围盒。`cai reload-schematics` 后仍能读到本模组全部 10 个键。

运行读数使用临时 Java attach 探针，在真实 Minecraft `Server thread` 调用原生命令和只读查询；探针未加入发布 jar。它不等于人工画面检查。首次测试数据包的结束函数含仅专服命令，解析失败；未计为通过。后续测试已按用户要求停止。

## 未完成项与已知事项

- DS 库预览、专服、旧 TAOV 仅由本模组注入的路径、同键磁盘覆盖未完成运行验收；不作全部验收通过结论。
- 既有 `default-rseji-AGM.nbt` 内部键为 `default:rsAGM`，与生成池 `default:rseji-AGM` 不一致；工具如实报告 3 条相关警告，本轮未改旧资源。
- 完整本地日志保存在 `D:/5-blueprint-verify/build/`：`blueprints-regression.log`、`blueprints-release.log`、`blueprint-client-console.log`。未上传整合包完整日志。
- 尚未合入整合线，三个正式游戏包未覆盖；现有功能源码此前已在 GitHub，本提交补上本地交接结果。
