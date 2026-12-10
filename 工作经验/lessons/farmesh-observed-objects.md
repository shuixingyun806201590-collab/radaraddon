# FarMesh 建筑/树林变成绿色突起

- 状态：真实块材质/几何与离屏 shader 已验；整包/实机状态见[任务](../../docs/ai/tasks/2026-12-10-farmesh-observed-objects.md)。
- 关键词：屋顶 树干 树冠 桥下 空洞 MapColor 绿色坡面 observed objects token 缓存淘汰返航。
- 后续 V2 的材质/光照、未探索来源及分级驻留见[新增经验](farmesh-world-data-lighting.md)；捕获函数仍不强载，用户授权的后台生成走独立受限队列。

## 根因

旧地形网格每列只保留地面/水高。SurfaceRule 主动越过叶、原木与部分薄顶，其余房顶混成地面；meshTruth 默认关，颜色仍取群系。开旧颜色采集只能换顶色，不能恢复竖墙和空气层；直接叠建筑又会被旧绿色坡面埋住。

## 修复与不变量

1. 单独保存完整 16×16 实际区块的一格列、多段高度/颜色/solid/leaves/log/water/lava；后台只处理同 tick 深复制的 palette，不碰 live Level/Chunk/BE，不强载。
2. 地形和建筑一起形成真实占据体；保留一格树干、薄墙、屋顶下空气。仅在段超限时统一六邻居全实心的埋藏内部颜色，边界、空气、水及所有外露颜色不变。仍溢出保旧，不能截成“成功的半片”。
3. 完整空快照能撤掉已拆物体；未知、卸载、失败均不是空。材质-only 改动也算新修订。
4. 新 VBO 完整上传后，和对应 16×16 覆盖掩码一并发布。B 通道只让旧地形/水让位；新对象仍服从实际 vanilla G / DH R 覆盖。DH 数据库命中不是绘制证明。
5. 对象从自身 RGB 取色，绕开草地/海床 atlas；使用同一大气/光照/曲率/合成流程。专服不加载客户端草叶色表，零色需有效 biome override 或稳定默认色。
6. CPU/GPU 缓存淘汰后，靠近时从已缓存快照重建；CPU 数据丢弃后用软订阅重放。不依赖服务端同修订再次自然发送。移动锚点只随 token 更新，不能每次心跳重置，否则慢速累计移动永不重订阅。
7. 新旧连接 identity、Level epoch、subscription token、chunk revision 分别验证。服务端节流应合并最新 token，不能直接丢掉更新。磁盘写入/trim 在真正替换或删除时复核目录 owner。磁盘恢复保持原 revision；写失败后该 owner 的旧盘读取变为 miss，保留完成通知以清 loading，防旧高 revision 复活旧几何。
8. 所有限额按全服或整个客户端计算，不按每世界复制一份 tick 时间；完整复制不可跨 tick 拼接。deadline 只能在步骤间检查，不能承诺硬消除 JVM/GL/GC 停顿。

## 无效方案

只给单高度网格染真颜色；用固定 2×2 采样导致一格墙/树干丢失；用两格 union 填掉窄空气；先发布遮罩再上传；把缺数据当空删除；GPU 淘汰后等新 revision；每次 heartbeat 更新移动锚点。

## 验证

[证据](../../docs/ai/evidence/farmesh-objects-20261210/)区分真实 MC primitives / 真 GLSL 软件 GL / 传输与客户端边界替身。包含建筑树干空气、真实 RGB、CRC 空片恢复、订阅/淘汰、负坐标/邻接、失败保旧；未用台架结果替代整合包实飞。
