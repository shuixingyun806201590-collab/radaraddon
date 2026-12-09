# CONTINENT-FM 默认大陆与远景地形一致性

- 状态：源码与针对性模块验证完成，独立审查通过；2026-12-09 按用户明确要求完成 GitHub 合线。本会话未运行整包构建、封存与游戏部署。
- 来源：用户 2026-12-09 明确要求“把这个功能默认开启”“相关功能适配好，比如远景网格”。本次直接授权 GPT 实施，取代 TERR-2 历史卡的默认关闭要求；不改历史卡的验收结论。
- 执行 / 构建负责人：GPT 当前会话；默认选择与生命周期、FarMesh 两个隔离文件范围并行实现。独立审查：另一个只读审查代理，非实现者。
- 基线：`fix/airborne-near-contact-display-20261209@f2c5e683aeba49a0005c8bf4c8e6d51cd4535ea8`。
- 交付分支：`feat/continent-default-farmesh-20261209`。发布父提交为 `6edb6ecbb9e861c46e3aa90dcd8b3e3f0305c56a`，保留另一会话新提交的雷达捕获/红外太阳干扰修复；原基线到该提交的 67 个变更文件与本轮实现范围无冲突。经验索引从该新基线导入后仅追加本轮条目。
- 环境：通过 GitHub 连接器读取指定提交；本地只取相关源码、资源和验证工具的稀疏快照。发布提交使用远端完整基线 tree 加本任务改动，不能用稀疏快照替换整个仓库。
- 相关技术卡：TK-023 / TK-024 / TK-025 已读。部署遵循 AGENTS_DEV_ENV；本会话无用户 Windows 构建目录和运行整合包，不能把模块验证说成已部署。
- 不改：现有 TERR-2 v2 地形算法、guide 存档格式、Registry ID、战役作战规则、武器与飞行控制、主网络通道。

## 1 目标与玩家可见结果

普通世界默认选择内置 TERR-2 大陆数据包，不再要求用户添加 JVM 参数再手工选包。世界已保存的禁用选择、旧 TERR-1 与安全模式仍有效。已生成区块保留；预测远景显示生成器将产生的大陆、地标山与高位河流，并优先使用已有真实区块的高度/水面。

## 2 已证事实与不变量

- 基线 `ContinentTerrainSetup` 的包只有 JVM 参数为 true 才提供，且 FEATURE 源不自动选择；`/campaign enable` 只开启战役。
- `DhGroundMaker` 已从实际世界的 RandomState/router 取采样函数，但 coast-only 的精细采样与粗糙高度窗口不足以表达大陆的 final_density 河床和高山 top_slide。
- `DhGroundServer.disk` 原 stamp 未包含大陆启用状态、区域多边形或大陆引导图内容；启包之后仍可能读到旧群岛预测数据。
- 原 tile 的 cornerWater 只在客户端真值覆盖使用，未贯通网络/磁盘；水面默认按全局 sea 构造，不能表达高于海面的大陆河流。
- TK-023：不生成/强载新区块；服务端算高度，客户端定颜色；预算与范围有上限；L0/L1 实际地形优先；DH 访问保持反射且不阻塞客户端主线程；海床高度和水面高度分开。
- TK-024：自定义 Visitor 转发 visitNoise，标记/缓存的 y 相关性不改变；区外地形保持原算法；区文件在生成开始前确定。
- TK-025：河床由 final_density 切割，河水由 feature 铺设，生成器高度本身不包含 feature 后水面；必须按生产河道宽度、bedY 和水位规则取水。
- `feat/terr2-continent-guide` 的第三轮改变 shaping / 数据包 / builder 但仍使用 VERSION=2。此次保留现有 v2，避免已有 v2 世界升级后产生算法接缝；第三轮不是本轮默认启用的前置。

## 3 实现边界

1. 在 Minecraft/Forge 解析世界数据包、构造注册表之前，采用无副作用的选择策略默认加入 TERR-2。两个内置包始终可找到；不强制覆盖用户的已存选择，不把 TERR-1 和 TERR-2 同时选上。`false` 只抑制自动选择，不移除已选的存档地形包。
2. 世界启动时发布不可变的地形快照。异步预测任务整段绑定其快照，切世界/停服后拒绝发布过期结果。缓存身份使用稳定内容指纹，不能用进程内递增 ID。
3. FarMesh 在大陆影响区域读取完整地形密度，河床/河水采用现行生成算法的数据。区外保留原采样与预算。
4. 局部水位从服务器传到 tile、网络、预测磁盘、细分/复制以及客户端水面/贴图。真实干地覆盖预测水；海洋与无局部数据的原有快路保持。
5. 更改 `dh_ground` 独立通道格式并提升版本，拒绝旧版误解码；主通道不动。预测缓存升级并分离大陆身份；真实 L0 缓存不能因启用大陆被清空。
6. `/campaign debug` 提供地形已启用/旧方案/已禁用/不适用的可核查状态；文档同步说明旧区块与新生成地形的区别。

## 4 验收（完整保留）

| 编号 | 场景 | 期望与证据 |
|---|---|---|
| A1 | 无参数、默认普通新世界 | 在数据包/注册表加载前选择 TERR-2，生产策略验证 |
| A2 | 明确 disabled / JVM false / 旧 TERR-1 / safe mode | 尊重选择，不双包、不改全局 DEFAULT 的列表 |
| A3 | 已选 TERR-2、重进世界 | 保留同一算法和原 guide；未修改旧区块 |
| A4 | 版本不匹配或生成状态不完整 | 明确报错，不悄悄生成另一种地形 |
| F1 | 大陆平原、河谷、地标山、区域外 | 预测使用正确函数；已确认反例在旧代码失败 |
| F2 | 高位河水、普通海水、干地、未知数据 | 水位与床面区分、无干地灌水、没有未知当海洋 |
| F3 | 水位跨 tile/packet/disk/细分/复制/真值覆盖 | 数据往返和几何结果一致，长度与范围有界 |
| F4 | 开关大陆、换多边形、换 guide、同世界重启 | 预测缓存应失效时失效，稳定重启不随机失效；旧真实数据保留 |
| F5 | 换世界/停服时仍有后台任务 | 任务只读捕获的数据，过期结果不能写缓存或发包 |
| F6 | 未装 DH、单人、专用服 | 类加载边界不新增客户端硬依赖，DH 仍可缺省 |
| V1 | 生产类编译与针对性回归 | 模块编译、测试、旧基线反例分别记录；不以源码 grep 代替行为测试 |
| V2 | 整包和实机 | reobfJar + sealCores、BSL/无光影、旧存档/新世界/多人分别记录，缺环境写未运行 |

## 5 验证与交付记录

源码已冻结。默认选包、世界快照、FarMesh 高度/水位/几何/颜色、预测缓存身份及过期任务拦截已实现；道路、战役地形探测、Ammo/ShipDepth 同步使用匹配世界的固定输入。`/campaign debug` 可显示地形实际状态。主通道与 TERR-2 v2 算法不变，`dh_ground` 独立协议为 11、预测缓存格式为 2。

| 实际执行 | 结果 | 证据 |
|---|---|---|
| 默认策略/快照生产类、选包 handler fixture | 45 / 8 次检查通过 | [默认与关联 worker](../evidence/continent-default-farmesh-20261209/defaults-workers.md)；fixture 不代替 Forge 注入 |
| 真 Minecraft API/adapter/handler | 9 次检查通过 | [独立审查](../evidence/continent-default-farmesh-20261209/independent-review.md) |
| 真 Minecraft router / ShipDepth worker | 65 次检查通过，22 列 | 默认与关联 worker 报告 |
| 真生成器、guide、快照、道路/Ammo 列 | 2,719 次检查通过；另有 surface 边界 12 次 | 独立审查；272 河柱、80 河岸、42 个高山点、48 个 detached 生产列 |
| 完整生产 FarMesh Maker / 真 Minecraft packet | 7,639 次检查通过；6 tiles、12,149 B | [FarMesh 复现说明](../../../tools/ai/continent_farmesh_review/README.md)、`farmesh-maker-output.txt` |
| 生产 CPU 网格/颜色构建 | 3,403 次检查通过 | `farmesh-render-output.txt`；无 GPU 执行 |
| 原 FarMesh 功能 probe | 43 组通过，0 失败 | `farmesh-existing-pure-probe.txt`；未重复运行昂贵 mutation suite |
| 真值/磁盘/水面/窄河独立回归 | 主用例 9、水几何 170、epoch 12、窄河 167、客户端原语 9 全过 | `independent-pure-final.txt`；同组原基线 4 PASS / 5 FAIL，反例有效 |
| 原始细分几何与共享 helper 差分 | 30,208 次检查通过 | `independent-fine-differential.txt`；不改变旧顶点顺序/三角面 |
| fine 水位 codec | 26 次检查通过 | `fine-water-codec.txt`；最终 helper 依赖已纳入编译清单 |

原始输出全部位于 [本轮证据目录](../evidence/continent-default-farmesh-20261209/)，命令与真实运行时/fixture 边界见各报告。真实 guide 由现有 v2 builder 生成，真实 Minecraft 文件按官方 SHA1 校验；无二进制、guide 大文件或运行时依赖被加入提交。各套断言覆盖有重叠，不能把检查次数相加冒充独立世界样本。

最终 `git diff --check` 和改动资源的 JSON 解析通过。`python tools/ai/workspace.py check` 返回 1：此稀疏工作树未导入其扫描的其他任务/经验文件、AI sense guard 与 DH jar，且共享交接文档在原基线已超过 10 KiB。本轮只维护自己的交接条目，未归档其他会话内容；不把全仓库检查记为通过。

窄河水位复用已有自适应边中点，不增加 density 采样或强制加载区块；满水格仍为 6 顶点。预测中新增水位最多 730 B/tile 加存在标记，来源数组最多另加 221 B。代表性样本的既有 LOD 地面误差 p95 为 1、最大 9 方块，未宣称全世界逐列精确或 FPS 已提高。

整包 `reobfJar --offline` / `sealCores`、真实 Forge 加载/Mixin 注入、游戏 feature 放置、BSL/无光影、专用服与实际飞行均未运行。本机 JDK 21 缺 `ct.sym`，使用 `-source 17 -target 17` 的模块编译不等于验证 Java 17 平台 API 边界。当前没有构建交付 jar，没有替换用户整合包或修改真实存档。

安装包含本轮提交的双端同版构建并重启后，普通世界默认选 TERR-2。已生成群岛保留，检查大陆应使用新世界或战区尚未生成的范围。`/campaign enable` 仍只负责战役运行；`/campaign map` 查战区，`/campaign debug` 查地形状态。

## 6 风险与未完成项

- 稀疏云端环境没有用户 Windows 的 ForgeGradle 缓存、整合包专用依赖与封存密钥；完整生产构建需实证，不用替身结果代替。
- 更改网络语义后客户端/服务器必须同一版本。
- 已生成岛屿会继续保留；不会自动删区块重建大陆。
- 真实地形与预测地形处于不同年代时，已采集的真实列优先；没有加载或观测过的旧区块仍只能采用有明确来源的预测数据。

## 7 独立审查

独立审查者 `/root/continent_history` 已对最终差异、原基线反例及真实运行结果完成审查并冻结报告，本范围无待修阻塞。实现者分别为 `/root/warzone_command`（默认/生命周期/关联 worker）、`/root/continent_farmesh`（远景数据与几何），主会话负责 Campaign 消费者、客户端颜色队列时序修复与最终集成。

审查修正了磁盘 load 期间 epoch 失效时向不可变空 Map 写入，以及颜色 worker 借来的旧 L0 在新 L0 到达后覆盖新真值的两处时序问题；也验证了细河共享边、水位单独变干时 fine 失效和细分几何抽取前后相等。完整范围与限制见 [独立审查记录](../evidence/continent-default-farmesh-20261209/independent-review.md)。

## 8 GitHub 合线记录（2026-12-09）

用户随后明确要求“那就你来合线吧”。[PR #27](https://github.com/shuixingyun806201590-collab/radaraddon/pull/27) 已从草稿转为正式并合并到 `fix/airborne-near-contact-display-20261209`，源码合线提交为 [478ce4ffcb08c7a79eef71909b6dffe2285dc9df](https://github.com/shuixingyun806201590-collab/radaraddon/commit/478ce4ffcb08c7a79eef71909b6dffe2285dc9df)。父提交为 `6edb6ec` 和 `f810ebc1`；合并 tree `9e65168f347f5913a3dcd5a253c505dc6d36a1cb` 与已验证的大陆提交完全一致，没有附带新的源码变化。

已核实传统整合分支 `integrate-20261014@8b951768834213a13fa40a11fda94b8dd36a223b` 完全是 `6edb6ec` 的祖先（ahead 82 / behind 0），随后使用 expected SHA 与非强制快进将其接入同一源码合线提交。没有合入已分叉的其他短期候选分支，也没有改动 `main`。

合线前再次核对默认/Ammo/ShipDepth/Campaign 与 FarMesh 的既有可见接口、构造器及相关调用点；旧重载保留，无可复现的接口缺失，未添加猜测补丁。远端 FarMesh 的 115 个 Java 文件中，本轮 22 个修改文件与已验证本地文件逐字节一致。仅文档记录随后的更新，不重复已经通过且源码未变的测试。

用户截图报告另一会话已在本地整合、封存并将海猴替换为 `26a4460e1 / F4C9D39E`，补了两处旧接口调用，但 GitHub 推送失败、专用服未替换。远端查询 `26a4460e1` 返回未找到，截图未列这两处文件或合入来源。因此本会话的“未部署”仅表示本会话未执行部署，不能否定另一会话后续本地操作；本次远端合线也不宣称包含该未上传本地提交中的未知修复或复用了它的整包构建结果。
