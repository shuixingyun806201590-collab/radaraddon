# FarMesh 真实建筑与树林：独立审查记录

审查者：`/root/far_objects_review`。真实基线：`integrate-20261014@c57c2044605964261ce9250d631cb0f65562fa44`。

**当前是本地冻结候选的预审/协作排障记录，不是正式交付“通过”。** 按 `docs/ai/REVIEW.md`，正式验收需要先核已推送的远端分支、提交和真实基线。主会话发布候选提交后，审查者还须核对远端关键 blob、执行回归与旧版反例，再记录正式结论。本地稀疏提交 `c002e5b` 不能作为发布 ancestry。

## 需求与实现核对

用户要的是远处实际建筑和树林的形状及颜色。旧代码既缺少独立体积，又将 `meshTruth` 默认关闭：顶面可能升到屋顶高度，颜色仍来自草地群系。已有 DH L1 也将完整竖直段压成地表，不能靠打开一个颜色选项恢复屋檐、墙、树干和桥下空气。根因证据见 [independent-baseline.md](independent-baseline.md)。

当前候选保存每个已加载 chunk 的 16×16 一格实测列，按半开高度区间保留实体、原木、叶、水和岩浆；对实际空隙不生成实体。生成外露面并按同平面同材质合并，64×64 组的全部 VBO 成功上传后才发布逐 chunk 的 B 覆盖。旧预测地形和旧水在 B 内让位，避免墙根仍被绿色旧坡面埋住。对象自身继续服从真实 vanilla G / DH R 覆盖。

物体材质走独立 `FarObject` shader 分支，不依赖旧 `meshTruth` 开关，不从地面 atlas、海床深度或邻格草色取材质。没有把未知区域随机补房屋/树木，也没有改变上一轮区域大陆、破碎群岛或城市池修复代码。

## 预审发现并已修正的问题

| 严重度 | 具体场景与错误结果 | 候选的修正与证据 |
| --- | --- | --- |
| 高 | 固定两格采样会永久遗漏奇偶坐标不匹配的一格墙/树干 | 改为一格采样；实际 Minecraft 奇数坐标树干、木建筑和空气层断言通过 |
| 高 | 只叠建筑，原屋顶高度的绿色 terrain 仍埋住墙根/桥下 | 完整表面体积与 B 覆盖一并交接；真实 GLSL 像素证明旧地/水被遮且对象不自遮 |
| 高 | GPU 淘汰/暂时无预算后丢失待构网状态，服务器同 revision 不重发，返航永久缺景物 | `WAITING_ROOM`、接近时重新驻留、净释放容量时唤醒；CPU 丢弃用软订阅重播 |
| 高 | FIFO CPU 缓存和纯近优先 GPU 驻留可让 RD32 已被原版覆盖的近组占满 192 个槽，远环仍为空 | CPU/构网/GPU 统一使用实际 R/G 覆盖作驻留排序；未知或过期证明不降级；B 自己不触发重试循环 |
| 中 | 每次 heartbeat 重设锚点，慢速移动不再触发重播；高速 token 更新又可能被服务器节流直接丢弃 | 位移锚点只随软刷新更新；客户端至少间隔 10 tick；服务器保存并合并最新请求 |
| 高 | 磁盘 pump 双重清 `running` 与 put/close 夹入，或旧 trim 在目录新 owner 接管后继续删文件 | 唯一的锁内 idle 转换；真正写入/删除时在 owner 锁内复核；关闭与重开状态用实际文件测试 |
| 高 | 小 RAM cache 重读磁盘时给未变 chunk 分配新 revision，反复重发近块；写失败后更高旧盘 revision 可能复活旧建筑 | 恢复保留持久 revision，实际变化才递增；有效旧读只能提升 revision floor；写失败后当前磁盘 owner 的后续及已排队读取一律作为 miss，不能覆盖新的 live 几何 |
| 中 | 仅以 nonempty fluid 判断材质会把含水结构当水 | 保留含水楼梯/栅栏等实体；纯液体或可替换水生格才按 fluid 分类；实际 MC 含水楼梯和 lava/water 断言通过 |
| 中 | shader 资源重载期间旧后台结果和事务仍可能沿用旧世代 | 成功 shader 注册只置原子标志，在下一 client tick 统一 reset/token 切代；不在资源 callback 线程释放 VBO |

事件持有类型均为顶层类型。新包使用独立 `dh_ground` 12 版、消息 5/6，主通道未改。维度字符串、连接 identity、world epoch、订阅 token、每 chunk revision 各自检查，不能只用维度 hash 判断世界相同。服务端位置来自实际玩家/船的世界坐标，采集只使用 `getChunkNow`，不为该功能增加 ticket 或生成 chunk。

## 已实际执行的独立证据

### 1. 官方 Minecraft 材质/占据体

`run_material_review.py` clean-compile 实际 `DhGroundObjectCapture.material/build` 与相关 DTO，使用官方映射 Minecraft 1.20.1 的 BlockState、palette、tag、MapColor、fluid。29 个有名行为断言通过，场景输出 641 段。

覆盖红屋顶、木墙、一格树干、冠底空隙、樱花不被染绿、含水楼梯、玻璃、真实草/水色、岩浆类型、同高度改色、完整空快照及两种溢出。额外触发六邻居内部颜色归一后，chunk 边界、露顶、空腔壁/地颜色和空腔空气仍保持。VS live/shipyard guard 是唯一相关编译边界且调用会抛错；没有伪造实时 ServerLevel 来声称完成游戏采集。

原始结果：[independent-material-compile.txt](independent-material-compile.txt)、[independent-material-review.txt](independent-material-review.txt)；对应源码 SHA-256 见 [independent-material-geometry-manifest.txt](independent-material-geometry-manifest.txt)。

### 2. 实测完整地层进入 4×4 客户端组

为排除“单 chunk 有效、普通地层一合组就永远溢出”的具体风险，直接复用采集测试的 `terrain(.012/.055)`，经实际 Capture 后复制平移为 16 chunks，重新编译并执行生产 Geometry 和 vertex writer：

| 384 格高的实际捕获 fixture | 段 / chunk | 原始面 / 262,144 | 合并 quad | 顶点 / 262,140 | 顶点字节 |
| --- | ---: | ---: | ---: | ---: | ---: |
| 1.2% 矿物、洞穴、房屋、树 | 1,922 | 15,544 | 1,519 | 9,114 | 291,648 |
| 5.5% 矿物、洞穴、房屋、树 | 3,467 | 17,216 | 3,756 | 22,536 | 721,152 |

两组均只需一个上传 part，未触及整组面/顶点拒绝阈值。这个联合检查的 BufferBuilder 是捕获顶点输出的边界替身；客户端执行者另用官方真实 BufferBuilder 重跑几何测试。这里的单次 CPU 用时不作为游戏帧时或 GPU 性能结论。

原始结果：[independent-terrain-budget-compile.txt](independent-terrain-budget-compile.txt)、[independent-terrain-budget-review.txt](independent-terrain-budget-review.txt)。

### 3. 实际 GLSL 软件驱动编译、链接和像素

`run_shader_pixels.py` 直接加载生产 vsh/fsh/JSON，通过系统 EGL surfaceless 和 Mesa llvmpipe OpenGL 4.5 编译、链接并绘制，不用源码 grep 代替行为测试，不使用生成图片。

20 个像素断言通过：红屋顶输出 `(218,36,12)`，侧墙 `(165,28,9)`；B 遮旧地/水而不遮对象，R/G 仍遮对象；DH 非活动状态不过遮；正负相邻未知 chunk 不漏 mask；地/水分 pass；海床深度和旧 atlas 颜色不污染对象；普通夜墙变暗而 lava 保留自发光。最终 fsh SHA-256 为 `641d4a52a9d9616ccd38217c4fa2f5be982b1969c833f327784ec32cb6b75f04`。

原始结果：[independent-shader-pixels.txt](independent-shader-pixels.txt)、[independent-shader-manifest.txt](independent-shader-manifest.txt)。这些是实际软件驱动的受控像素，不是 Minecraft 实机画面。

## 已复核的其他模块证据

- [capture.md](capture.md)：采集/API/codec、实际文件缓存、Store 状态、revision/IO 失败等检查；清楚区分官方 MC primitive 和 live Level/Forge 边界。最终检查计数见对应原始日志，不把循环计数当作大量独立场景。
- [client.md](client.md)：生产几何/状态机、部分上传失败保旧、空替换、淘汰恢复、RD32 远环优先、资源重载和策略收缩重播；另有官方客户端 API 编译、真实 BufferBuilder 和 LWJGL allocator 的实际顶点验证。GL 上传故障测试使用边界注入，未冒充显卡实跑。
- [server.md](server.md)：真实 FriendlyByteBuf、独立通道版本、spiral/负坐标/范围/近者优先、有限租约和 token 合并。主循环采用全服一份 capture deadline 与发送总额，发送在发现扫描之前，避免已备妥包饿死；deadline 只能在步骤间检查，不能保证消除 JVM/IO/GL 停顿。
- [full-build.txt](full-build.txt)：`bash gradlew reobfJar --offline` 在 GradleWrapperMain 缺失处退出，未执行实际 Gradle task。不能据模块编译把整包、reobf、seal 或部署写成通过。

## 尚需真实整合包验证的边界

1. 当前层是已观察方块的一格有色体素 LOD，使用 MapColor/群系颜色，不是完整方块纹理/精细模型，也不等于 DH 全部功能。
2. 新对象数据来自本功能采集和独立缓存。旧 DH 数据库仍走原有地表 L1，未迁移成新对象层；旧存档以前探索、但新版本未重新加载过的地方，需要再次加载才能建立这份观测。未知区域不虚构建筑。
3. 默认 2,048 格是预算允许的请求/驻留上限，不能承诺整个圆同时保留一格细节。内存、磁盘、顶点和上传限额会保留较重要的已知区域，其余继续使用旧 FarMesh。
4. 沿用的 G 证明是最高 surface 所在 section 已编译，不证明高楼中间/地下每个 section 已画。实际高楼/大树分 section 到达、near/DH 交界与高速飞行仍需在目标整合包检查；不能把“shader 正确服从 G”写成完整无缝交接已实证。
5. Windows 海猴目录、Forge 完整依赖、目标存档和游戏 GPU 不在本次环境中。真实游戏屋顶/墙根/林冠侧视、卸载返航、重进世界、DH 开关、光影和帧时仍未运行。

## 正式交付结论

待主会话提供真实远端候选 SHA；尚未按 REVIEW 第 1 步确认交付，不在此阶段签“通过”或声称已合线部署。

## 后续正式交付

本文保留预审阶段的原始结论。已推候选的正式审查与合线许可见 [remote-review.md](remote-review.md)；PR29合线身份见 [汇总](README.md)。
