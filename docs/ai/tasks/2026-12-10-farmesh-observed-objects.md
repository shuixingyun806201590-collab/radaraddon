# FarMesh 真实建筑与树林

- 任务：用户要求远景网格显示建筑、树木，修复绿色凸起；沿用已授权的 GitHub 合线。
- 基线：`integrate-20261014@c57c2044605964261ce9250d631cb0f65562fa44`；上一轮区域大陆/群岛/城市池修复已合 PR28，本轮保留。
- 工作树：`/workspace/scratch/9486b68cb995/radaraddon-far-objects`，本地稀疏快照 `c002e5b`；仅发布显式差异到远端完整 base tree，禁止把本地快照历史推作主线。
- 执行：GPT `/root`（共享配置/协议/订阅/发布）、`far_objects_capture`（采集/编码/缓存）、`far_objects_render`（几何/上传/覆盖）；审查：`far_objects_review`，正式审查以已推远端 SHA 为准。
- 必读核对：AGENTS / WORKFLOW / DEV_ENV / TK-023；既有真实覆盖归属及无强载约束保持。

## 3 范围与实现契约

默认开启独立 observed object 层。只从真实已加载区块采集，完整同 tick 深复制 section 后脱离世界后台处理。1×1 方块列保存半开竖直区间、材质色及 solid/leaves/log/water/lava 类型；保留屋顶、墙、树干、树冠以及空气间隔。完整区块的新几何上传完成后才替代该处旧预测地形和水面；失败/超限/未知继续显示原地形。空的完整快照可以删除旧对象。

范围默认 2048 格，客户端请求受服务端上限限制。缓存、扫描、采集、传输、几何、上传均有硬上限，不生成/强载区块，不在 worker 读取 live Level/Chunk/BE。变化、换维度、断线、重订阅、资源重载必须清理旧世代；持久缓存只存完整不可变数据。

与实际 vanilla / DH 已画覆盖让位；不能把 DH 有数据库记录当作已经画出。对象用原 FarMesh shader 的独立材质路径，沿用雾、大气、曲率与合成；不再取草地/海床着色。主网络通道不变，`dh_ground` 升 12，双端需同版。

## 4 固定验收

1. 真 MC palette / BlockState 小场景：彩色屋顶与竖墙、一格树干、树冠、木建筑、桥/屋内空气、水/岩浆、含水结构、空快照和颜色-only 修改。
2. 完整复制、4096 span / 64 run per-column 超限保旧、磁盘截断/错误版本、异步旧世代拒绝；典型地层/森林捕获与后台耗时。
3. 真实生产几何的外露面、缺邻居、负坐标、分组/顶点限额；真实 GLSL 编译与离屏像素的颜色和 R/G/B 覆盖。
4. demand 解码/范围/租约/订阅变化、全局预算/公平性；重载/传送/淘汰后无新网络数据仍能从已有缓存恢复。
5. 模块/API 编译和独立审查；整包 Forge/reobf/seal 与实际整合包验收分开记录。

## 5 交付与证据

源码候选已推送：`6f24df48d82d7afe78dec3e7ff755cca7901abca`，分支 `fix/farmesh-objects-20261210`，PR [#29](https://github.com/shuixingyun806201590-collab/radaraddon/pull/29)。其 parent 为卡头基线 c57c2044，完整 tree 为 `485c13bc05499ab87598e0202099eafef134a33d`。文档交付提交 `88f872529530cf45644f88bf0ff587d26a7912a1` 已完成正式审查；PR29 已合入 `integrate-20261014`，合线提交 `48e09bacb6380aeb4fc4151a697fadb051e365d7`，合线 tree 与被审 tree 一致。生产代码仍以该候选 SHA 为审查对象。本地 snapshot commit 仅用于差异比较，不作为发布祖先。

[汇总报告](../evidence/farmesh-objects-20261210/README.md)包含默认设置、预算、旧地图首次采集、验证边界与全部证据链接。专项工具位于 `tools/ai/farmesh_objects_capture/`、`farmesh_objects_server/`、`farmesh_objects_review/`。

| 固定验收 | 当前结果 |
|---|---|
| 1 材质/立体列 | 完成模块验证：195 采集/编码/缓存断言 + 独立 29 项真 MC 材质反例；实机仍待验 |
| 2 完整性/预算/磁盘 | 完成模块验证：同 tick 深复制、旧任务拒绝、CRC、revision 稳定、写失败禁读旧盘；正常与最大高度复制成本分别记录 |
| 3 几何/shader | 80 几何/顶点/atlas 检查通过；官方 client 真 BufferBuilder 执行同组通过；20 项真实软件 GL 像素通过。完整4×4场景9114/22536顶点，低于上限 |
| 4 订阅/恢复 | 79 客户端状态检查及服务端真实字节包/扫描/队列场景通过；RD32 驻留、热 sent 元数据、软 token/资源 reload/覆盖收缩恢复已修。真实多人/高楼section交接未测 |
| 5 编译/审查分层 | 官方 server/client API 模块编译通过，Forge/网络/VS仍有明确边界替身；独立正式审查通过源码合线，PR29已合；整包/实机仍未验 |

旧版未改动 shader 的实际离屏反例：同一个红屋顶输入输出 `(47,140,47,255)`，红色材质断言失败；新版严格像素测试通过。见 [反例输出](../evidence/farmesh-objects-20261210/baseline-counterexample.txt)。没有放宽现版断言。

## 6 剩余环境与实机验收

本轮实际执行 `bash gradlew reobfJar --offline`，在 Gradle tasks 之前失败：缺 `org.gradle.wrapper.GradleWrapperMain`。因此整包、reobf、sealCores 未过；Windows 海猴/专服目录未挂载，没有部署游戏 jar 或修改真实存档。已有官方 mapped MC server/client primitive 和软件 GL 证据不能替代这一步。

真实地图需核验：村庄/密林首次采集后离开、旧存档重新经过、拆建/烧树、F3+T、原版/DH/BSL交接、高楼按section到达、多人专服与高速返航帧时。旧 DH 数据库未迁移到新对象层，未知/未再加载区域仍用原地形预测。原区域大陆的冷过渡性能遗留没有在本轮宣称解决。

`workspace.py check` 未过：基线交接已超预算，稀疏副本缺历史引用和检查脚本；仅压缩本会话条目保留他人记录。新经验页及新增链接单独检查，`git diff --check` 通过。

## 8 审查结论

**通过源码合线。** [正式远端审查](../evidence/farmesh-objects-20261210/remote-review.md)核对41/41生产blob、源码manifest、真实parent及GitHub试合并tree，并亲自复跑最终专项和旧版失败反例。任务卡交付doc提交未改变生产代码；PR29已经以审查的head合入。

[独立预审](../evidence/farmesh-objects-20261210/independent-review.md)保留实施期排障原始记录。此结论仅是源码合线，不把缺失的完整Forge/seal/整合包实机验收改成通过。
