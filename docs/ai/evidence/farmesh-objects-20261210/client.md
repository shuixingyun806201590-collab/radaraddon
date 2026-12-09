# FarMesh 已观察建筑与树木：客户端证据

执行：`/root/far_objects_render`。源码基线为 `integrate-20261014@c57c2044605964261ce9250d631cb0f65562fa44`；本地稀疏重建提交不作为发布基线。验证日期：2026-12-10。

## 实际改动

客户端接收完整、不可变的 16×16 chunk 多段方柱快照，每格精度 1 方块。`DhGroundObjectGeometry` 根据真实空隙生成独立屋顶、墙面、桥底、树干和叶冠的外露面；相邻实心面剔除，同平面、同颜色、同材质的矩形合并。不会把这些结构重新平滑为单高度地面。

`DhGroundObjectMeshBuild` 按 4×4 chunk 合成 64×64 方块组，真实顶点 RGB 直接进入 `far_mesh` 的 `FarObject` 分支。水单独进入水 pass，岩浆保留固体 pass 和独立颜色。物体保留既有雾、日夜、曲率、近区/DH 去重及光影合成；不读取旧地面调色图、海床深度或邻格草地纹理为物体染色。

`DhGroundDhCoverageAtlas` 原有 R=DH、G=已编译原版区块语义保留，新增 B=已完成 GPU 上传的对象 chunk。只有一组的所有所需 VBO 都成功上传，才同时发布新 geometry 和逐个 16×16 footprint。原地面和水在 B 范围内退出，避免旧绿色高度场吞没墙根与桥下空隙。完整空快照可发布真实空白；未知、未完成、超预算、上传失败不会发布新覆盖。分组不等于整个 64×64 都已观察。

## 生命周期与预算

客户端仅保存实际快照，不强载区块，不从构网线程读取实时 Minecraft 世界。

| 项目 | 约束 |
|---|---|
| CPU 快照 | 最多 4,096 chunks，估算快照负载最多 64 MiB |
| GPU 驻留 | 最多 192 个 64×64 组；新旧交换期间的 GPU 缓冲一起受 64 MiB 限制 |
| 每组构网 | 最多 262,144 原始面、65,536 面键、262,140 顶点；超限不发布部分组 |
| 单次上传 | 最多 32,766 顶点，进入现有上传预算的第 4 条公平轮转通道 |
| 并发 | 单构网线程、有界提交队列、单完成结果和单上传事务；世界 generation 变更取消旧结果 |
| 请求 | 40 tick heartbeat；请求至少间隔 10 tick；换世界/reset、移动累计 256 方块或半径变化刷新订阅 token |

普通 heartbeat 不重置位移锚点，慢速连续移动也会重播同 revision 数据。软订阅刷新保留当前世界已收到/已上传内容，旧连接、旧 token、错误维度拒收。GPU 淘汰但 CPU 仍持有的组会在接近或实际提交释放容量后重新驻留，无需等待地形发生变化。

`DhGroundMeshShader.register` 在 `far_mesh` 成功注册的 callback 中仅设原子 pending 标志；下一次 client tick 才回收旧 VBO、使旧 worker generation 失效并更新订阅。资源 reload 不在 callback 线程直接回收 GL。另记录曾因外部覆盖而丢弃的有界 chunk keys，只有 DH 有效绘制半径收缩/关闭或原版视距缩小时，才检查这些 key 并合并申请一次重播；普通 R/G 编译变化、B 变化、未知证明过期不持续重置服务端的远区扫描。

驻留排序使用本帧成功绑定的同一份 R/G 所有权图；只有组内已观察 chunk 全部被实际原版或当前 DH 绘制覆盖，才降低重复内容的优先级。DH 还须覆盖完整 chunk 且处于当前有效半径内。未知证明按可见处理；旧证明最多用于 1 秒的排序，不能改变绘制 mask。CPU 保留和 GPU 淘汰也使用此排序，避免原版 RD32 把全部 192 个槽占满而远环建筑始终无法出现。B 自身变化不会反复唤醒驻留队列。

## 验证结果与边界

| 检查 | 结果 | 范围 |
|---|---|---|
| `run_client_review.py` | **80 几何/顶点/所有权断言 + 79 状态机断言通过** | 构网、客户端事务、订阅和驻留均为生产实现；Minecraft、网络、GL 为可注入失败的边界替身，JOML 为实际依赖 |
| `run_real_client_review.py` API 编译 | **通过** | 官方 Minecraft 1.20.1 客户端映射 jar，生产新 client 类；Forge/channel 和无关模组模块仍为边界替身 |
| 实际 `BufferBuilder` 执行 | **同一组 80 项通过** | 使用官方客户端 `BufferBuilder`、`VertexFormat` 与 LWJGL 本机分配库；验证实际顶点字节、RGB、法线、三角形绕序及 `UV2=(0,-1)` |
| `VertexBuffer.upload` API 核对 | **官方 jar 字节码已核对** | 成功路径消费 `RenderedBuffer`；上传 try 区间异常也有 release。实现成功后回收 builder，抛错后按未知 ownership 隔离，不双重释放 |
| 最终 shader 编译/像素 | 由独立 reviewer 的 shader 证据记录 | EGL/Mesa 软件 OpenGL；不等价于 Minecraft 游戏画面验收 |
| 完整 Forge、`reobfJar`、`sealCores` | **未执行** | 不把模块编译报告成整包通过 |
| 海猴客户端实际游戏、光影、帧时 | **未执行** | 不声称 GPU 实机效果、流畅度或部署成功 |

断言包括：独立红屋顶/白墙、桥下空气、单格树干与冠底、不同流体、未知/空邻 chunk、负坐标、相邻 chunk 剔面、预算拒绝、实际顶点绕序、R/G/B 分离、部分上传失败保旧、空快照替换、旧世界/订阅拒收、GPU 淘汰后不依赖新包恢复、站定释放容量后恢复、16 次 32 方块慢速移动、10 tick 请求合并、reset 后立即禁用、CPU 近区优先、RD32 外环驻留、实际资源 reload 的延迟清理/旧结果拒收/重订阅，以及普通 R/G 变化不重订阅与全局视距缩小才重播的对照。

原始小日志：[`client-compile.txt`](client-compile.txt)、[`client-geometry.txt`](client-geometry.txt)、[`client-lifecycle.txt`](client-lifecycle.txt)、[`client-real-api.txt`](client-real-api.txt)、[`client-real-buffer.txt`](client-real-buffer.txt)。普通/高矿物比例完整 4×4 场景预算由独立 reviewer 复用 capture 场景验证，见同目录 reviewer 记录。

## 复跑

```bash
python tools/ai/farmesh_objects_review/run_client_review.py --source-target --output /tmp/farmesh-object-client-review --joml /path/to/joml-1.10.5.jar
python tools/ai/farmesh_objects_review/run_real_client_review.py --source-target --runtime /path/to/client-runtime --manifest /path/to/version-1.20.1.json --server-runtime /path/to/server-runtime
```

本容器 JDK 21 运行时不包含 `--release 17` 需要的 `ct.sym`，因此使用 `-source 17 -target 17`；该差异已保留在工具参数中。

真实客户端来源是已保存官方版本元数据中的 [client.jar](https://piston-data.mojang.com/v1/objects/0c3ec587af28e5a785c0b4a7b8a30f9a8f78f838/client.jar) 和 [client mappings](https://piston-data.mojang.com/v1/objects/6c48521eed01fe2e8ecdadbd5ae348415f3c47da/client.txt)，下载长度和 SHA-1 都与元数据一致。分别为 `0c3ec587af28e5a785c0b4a7b8a30f9a8f78f838` 和 `6c48521eed01fe2e8ecdadbd5ae348415f3c47da`。用既有 TinyRemapper 0.10.3 执行 `client.jar client-mojmap-1.20.1.jar client.txt target source --ignoreConflicts`；依赖下载仍按官方元数据校验。外部 jar 不纳入本仓库。

曾尝试额外读取项目钉定的 Forge 47.2.0 源码 jar，Forge Maven 返回 HTTP 403；没有因此改依赖或改变访问方式。Forge 通道边界的完整集成仍须正式构建确认。

## 仍有的视觉限制

这是已观察方块的有色体素 LOD，使用 MapColor/生物群系颜色，不是原版完整材质和精细方块模型，也不宣称已具备 DH 的全部功能。未知未生成区不虚构建筑；2,048 方块配置是预算允许的请求/驻留上限，不保证整个圆盘同时以 1 方块细节驻留。真实游戏还需检查屋顶与墙根、森林侧视、近区/DH 交界、高速飞行、光影及既有存档首次采集。
