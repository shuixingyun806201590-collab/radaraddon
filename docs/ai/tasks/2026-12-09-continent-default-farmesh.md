# CONTINENT-FM 默认大陆与远景地形一致性

- 状态：§1～8 的默认/FarMesh 工作已合线；§9 的保留原群岛和城市岩浆池修复已通过 PR #28 合入 integrate-20261014，代码提交7ff7aae3、合线32225ee7。本会话未完成整包构建、封存与游戏部署；过渡冷远景仍有额外计算成本。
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


## 9 保留原群岛与城市岩浆池修复

用户追加明确要求：整合包已修改默认主世界为破碎群岛，大陆只能影响战区及附近；城市不能在未处理的岩浆池上布置水池/荷叶。执行 root，私有资源与初始过渡实现 warzone_command，FarMesh/精确采样缓存 continent_farmesh，独立过渡审查及城市初稿 continent_history；城市恢复由 warzone_command 修正，最终城市差异由 root 独立复审。

修复基线为 `integrate-20261014@0d2afa2a68483f0a8768df924c93a751f4087068`：现在已包含 `26a4460e1` 本地提交与 §8 合线。与 `4c34e2a` 对比仅 BombDropSafe / NordenRackGeometry 两个兼容补丁，原样保留。旧 §8 的“尚未上传”是当时观测，现已被此次查询更新。

已确认旧包全局覆盖 `minecraft:overworld` settings 与六个密度函数；`ContinentField` 区外返回的 input 早已是重置后的 vanilla，所以先前“区外等于 vanilla”的验证不能证明保留原群岛。当前环境未挂载 Windows 整合包，仓库未找到其原群岛数据源；用户表示有旧存档，可用 level.dat/datapacks 核验，暂未提供。

实施：删除七个全局覆盖，将完整 v2 密度依赖闭包移到私有键；只给实际主世界 generator 安装 runtime router，保留原字段及保存引用、原所有非 router 设置。战区及外侧64格保留现有大陆，64至240格过渡，240格后回原生成器；考虑原生插值，区外256格作为严格原生对照边界。直接混合 final density 已由真实 MC 反例证明产生薄壳，过渡采用双原生高度的单调剖面。远景、预测缓存、河水/填洞与采样 worker 同步；城市景观岩浆转水限制在已识别池塘范围，不全世界转换岩浆。

新增验收（不删除 §4）：非 vanilla 的原主世界在区外完整列/气候保持；内区与旧 v2 对照；过渡无新增可见薄壳；原设置编码与另一维度不被改变；settings/有效资源变化使预测缓存失效而真实缓存保留；停服/换世界拒绝旧 sampler；城市正确区分岩浆和水，处理后才放荷叶，深层/邻接岩浆不会由未处理池体返流。实际执行结果、生产构建/实机限制见后续记录。


### 9.1 中间验证与被发现的问题（保留过程证据）

真实私有资源27份/19密度依赖的codec与重生成对照通过；没有 `data/minecraft/` 全局覆盖。运行时安装/原holder保存/另一generator隔离与有效原地形指纹38项通过；getter Mixin已对真实MC API/Sponge注解编译，MCP/SRG入口核对，但没有在Forge实际启动中注入。

独立实际生产过渡验证293,598项断言、2,312个完整native columns通过，四个17×17旧薄壳窗口未见可见顶壳或高悬流体，区外与内区端点逐方块/流体/15通道一致。详情见 [生产过渡](../evidence/islands-transition-20261209/production-review.md)。INITIAL恢复廉价辅助混合，FINAL保留单调原生高度。它降低了原生列构建的邻域开销，却没有解决完整FarMesh的609个不同目标列；该阶段正常配置冷tile仍约2.7秒，不能宣称辅助字段修正已消除开销。后续精确native缓存改变须另有原生等值和实际Maker计时证据。

城市第一轮12,112项生产helper/真实MC状态断言通过，但独立审查发现分期填土切断细渠后重启可漏掉旁支：157格原池，先填57格，重启只认回50格而旁支50格遗漏。底部优先本身不保证恢复，故补整池持久意图、取消/undo生命周期。原反例与最终复验须分别保存，不把第一轮通过当作最终恢复通过。

生产构建尝试 `bash gradlew reobfJar --offline` 在加载 wrapper 时退出：稀疏环境缺 `org.gradle.wrapper.GradleWrapperMain`。没有运行到 reobfJar/sealCores；没有打包、覆盖海猴或专用服。缺少用户实际旧存档/破碎群岛数据，验收中的替代原生成器及明确非vanilla fixture不等于该整合包实测。

### 9.2 最终代码与恢复验证

过渡高度的最终缓存采用每线程16×16空间buffer、按需4×4水平cell精确求顶，两分支各最多64个buffer，外层共享2048项不可变高度结果。直接使用真实NoiseChunk/插值/aquifer，保留单次插值生命周期、乱序X切片重建、负坐标和异常后删除损坏buffer；不近似邻列高度。独立helper23,654项与最终接入10,770项通过，覆盖五套输入图、四线程、LRU、部分结果写入后异常、近端点完整方块/流体及epoch取消；最终恢复的源码与该轮冻结SHA一致。见 [精确原生缓存审查](../evidence/islands-transition-20261209/native-cache-review.md)。

性能取舍：同配置独占CPU的实际Maker冷过渡块约1.824秒，直接旧TERR2参考约98.6毫秒；立即复访约2.77毫秒且无新高度对/建图，区外约19.4毫秒（直接参考17.5毫秒）且不启动原生过渡采样。冷块额外成本仍在，不能报完整性能验收。整16×16提前求顶候选虽降到约1.500秒，却让稀疏单列成本约8倍，故不采用；最终4×4版本16个独立块单点检查仍精确，原分支48.5→73.0毫秒、大陆分支33.5→67.3毫秒。单机离线结果不等于海猴实际FPS/TPS。

最终实际FarMesh Maker套件11,555项通过，缓存/直接采样12,966列零差，83个高位河流点水位准确；6个真实MC packet合计12,087 bytes。过渡检查80/81点与原生高度相同，唯一差异为海平面以下59/61，均判水；独立关闭aquifer的诊断确认来源，不修改生产aquifer，不声称81点全相等。worker最终81项/28列与生命周期真实MC API/Sponge注解编译再次通过，同一最终源码SHA保持不变。详细测具边界及原始失败门槛均保留在证据目录。

城市在 chunk 第一笔景观写入之前预检完整连通岩浆池，自动小池两遍转水必须同时符合剩余 tick 预算，大池按预算分期填土。分期前持久化完整原池清单；退出重进后按原清单继续，不把断开的残池重新当小池。新增190项真实文件I/O检查复现并关闭157格断渠反例，余100格在6个≤17写入的slice中完成，孤立岩浆0、水写0。基础12,112项断言覆盖液体类型、完整池底/旁支、预算、保护、未加载、失败和journal后续写入；两组不能相加冒充独立世界样本。

`undo` / `drop` / 新首都选址在改城市坐标与工作状态之前先退休持久任务，保存失败返回并保留原城市，避免从自动选址tick抛异常。多个城市的sidefile各自原子替换，不承诺跨文件事务。root独立核对最终预算、loaded边界、成功写入后journal记账、完整原池恢复、撤销与重新选址路径。真实ServerLevel、完整Build依赖和原journal磁盘往返仍待本地整包验证。详见 [城市修复报告](../evidence/continent-islands-20261209/city-pond-review.md)。

截图的旧池塘新增主世界OP入口：先 `/campaign cities status`，在12格内瞄准岩浆池或荷叶，再 `/campaign cities pond <城市编号>`。该命令只转一处符合范围限制的连通池，不自动重建城市或烧毁的树。

发布基线的40个已有修改路径已逐一与真实远端核对：34个原blob一致，另外6个仅有稀疏导入时的末尾空行差异，无语义旧版本覆盖。发布使用远端完整tree叠加显式增删改，父提交取真实远端SHA；本地稀疏快照的tree和历史不用于推送。见 [发布基线核对](../evidence/continent-islands-20261209/publication-base-check.txt)。

### 9.3 已完成 GitHub 合线

[PR #28](https://github.com/shuixingyun806201590-collab/radaraddon/pull/28) 已按用户“那就你来合线吧”的授权合入 `integrate-20261014`。代码提交 [7ff7aae351e56dfdcc5c92509592e69fe82d4ba8](https://github.com/shuixingyun806201590-collab/radaraddon/commit/7ff7aae351e56dfdcc5c92509592e69fe82d4ba8)，合线提交 [32225ee75ad64dbf606ec26393dbdb057923010d](https://github.com/shuixingyun806201590-collab/radaraddon/commit/32225ee75ad64dbf606ec26393dbdb057923010d)。

发布前后确认：191个显式增删改路径（GitHub检测七组重命名后为184个变更文件），没有额外或遗漏路径；六份关键远端源码/资源blob与发布快照完全一致。合线tree `4f7ad5889f8b0cb903413dc8403db64de37bb957` 与已验证的代码提交tree相同，父提交为原集成 `0d2afa2a` 和新代码 `7ff7aae3`。未强推、未覆盖其它分支；截图26a的两处既有兼容修复保留。

本次GitHub合线完成；本地完整构建、sealCores、双端同版替换与实机验证仍需既定Windows构建环境。没有修改真实存档。若原群岛资源仍在，更新会恢复区外新生成地形对该底图的使用；若原资源本身被删改，还需从旧整合包/旧存档恢复。已生成区块不会自动回滚。
