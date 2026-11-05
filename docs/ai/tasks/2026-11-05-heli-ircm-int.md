# HELI-IRCM-INT：三款吊舱外观接入

- 状态：待审；仅第一段外观。
- 来源：用户 2026-11-05 直接指定 HELI-IRCM-INT，沿用 R4 当前包；本卡固定本轮交付范围。
- 执行 / 构建负责人：本会话 Codex；用户直接指定。资源转换、独立回归及只读审查由本会话子代理分工。
- 准入：可读取固定资源、修改源码并推送 GitHub；用户允许本机不能构建时标记“编译待验、实机待验”。
- 审查：独立子会话核查源码与测试；正式整合审查待用户指定。专责验收：第一段无；选择第二段 c 时须 GPT 6 Astra。
- 基线：`integrate-20261014@b7c1eed45b4e99f91892b61b699031463540c717`；分支：`feat/heli-ircm-int`；源码提交：`50742991f6500bb69de1022ca494cacb1ee7e0ff`（后续仅补交付记录，最终分支头见 GitHub）。
- 美术固定来源：`art/heli-ircm-pod-20261105@9f60861866fe1b8846483e49c34fb0a8262ce726`，[美术卡第 7 段 R4](https://github.com/shuixingyun806201590-collab/radaraddon/blob/9f60861866fe1b8846483e49c34fb0a8262ce726/docs/ai/tasks/2026-11-05-heli-ircm-pod.md)。
- Owner：`heliircm/**`、新资源、`import_heli_ircm.py` / `test_heli_ircm*`、本卡；共享文件只追加注册入口、创造栏、中英键、采集标签，交接登记一行。
- 部署：本卡不部署；只推分支，不合整合线、不动 main、不开 PR。
- 技术卡：已查索引；TK-ART-001。接入参考 ART-INT-1/2 与 `art-bombs`；本次不重画几何或贴图。
- 不许碰：既有 Registry ID、NBT、SavedData、网络协议、效果与判定模块、旧美术方向、任何新效果数值。

## 1 目标与玩家可见结果

创造栏可取三种吊舱方块，像现有吊舱一样放到普通世界或 VS 拼装机体上。首款显示方舱与球头，球头保持资源静止姿态；左右翼尖外窗各朝外。仅外观，没有效果逻辑。

## 2 已证事实

- `RadarAddonMod.java:1886–1900` 注册现有吊舱方块、普通 BlockItem、BE；`EwPodBlockEntity.java:113–121` 按方块位置找到 VS 船；`EwPodIndex.java:34–38` 没有机型或玩家白名单。
- `HeliRotorBlockEntity.java:363,391–402` 将玩家旋翼作用到所在 VS 船。因此可用普通外挂方块，不依赖其他模组载具实体的专有挂点。
- 现有 `ew_pod` 没有朝向或专用挂槽，其 BE 带已有交互与功能。只复用放置方式和方块属性；不继承该 BE 的功能、tick、能源或存档字段。
- R4 首款仅上方舱身方正化，头部为恢复的球头；另一款是左右翼尖长舱。ART-INT-2 旧文字“窗带版”不作为本次输入。
- 不变量：源 PNG 字节不变、GLB 顶点/UV/法线及层级保真；正缩放；固定舱身不随头部变换；客户端类不进入服务端路径；FakeLevel 先判断；世界渲染不取全局 Tesselator。
- 无效做法：复制示意挂梁/机翼进入游戏、负缩放镜像右件、把两个枢轴合成一个、继承旧功能 BE 只换贴图、把查看器示意角度当功能参数。

## 3 设计与映射

| R4 输入 | 新方块 / 物品 ID | 运行模型 | 复用与分层 |
|---|---|---|---|
| `heli_ircm.glb/.bbmodel` + `heli_ircm.png` | `heli_ircm_pod` | 完整 Sam 物品模型 + body/head_yaw/head_pitch 三段 | `SamModels` / `SamNode`；分层 BER；唯一新增 BE |
| `heli_ircm_lateral.glb/.bbmodel` + `heli_ircm_lateral.png` | `heli_ircm_wingtip_left` | 静态 Forge OBJ；保留规范 Sam 转换 | 普通有朝向方块，无 BE |
| `heli_ircm_lateral_right.glb/.bbmodel` + 同一 lateral PNG | `heli_ircm_wingtip_right` | 静态 Forge OBJ；保留规范 Sam 转换 | 同左款，源几何已经烘焙左右差异 |

- 源文件原样复制到 `docs/ai/assets/heli_ircm_20261105/`；`*_mounted` / `*_pair` 工程不进入本次包。README、manifest、验证资料及 README 引用图片保持源字节。
- `import_heli_ircm.py` 复用既有 GLB accessor/矩阵读取工具，导出原尺寸三角面与纹理；`--check` 无写入校核可重复生成。Sam ready/launch 轨为空，运行时不播放美术动作。
- 坐标 +Y 上、−Z 前、1 GLB 单位/格。球头整体平移 `(0.5,0.27,0.5)`，挂耳顶贴锚格顶部；翼尖平移 `(0.5,0.30,0.5)`，中心对齐格内侧向挂载高度。没有缩放游戏模型。
- `head_yaw` 源枢轴 `(0,0.19,-0.52)`；`head_pitch` 源枢轴 `(0,-0.065,-0.52)`。三段各减自身原点，BER 依次加 yaw 原点、pitch−yaw `(0,-0.255,0)`；当前旋转均为静止姿态。完整 Sam 保留源父子节点。
- 朝向：默认 NORTH；放置取玩家水平方向反向；静态 blockstate 北/东/南/西为 0/90/180/270 度，BER 使用 `180-facing.toYRot()`。两款前后方向一致，左右外窗没有通过转身凑镜像。结构旋转保留左右款；非 NONE 镜像同时互换左右款并镜像朝向，保证外窗与接口整体反射正确；球头款仍用普通朝向镜像。
- 顶层类：`HeliIrcmRegistry`、`HeliIrcmMountBlock`、`HeliIrcmPodBlock`、`HeliIrcmPodBlockEntity`、`HeliIrcmGeometry`、`HeliIrcmItem`、`HeliIrcmPodItem`；客户端 `HeliIrcmClient`、`HeliIrcmPodRenderer`、`HeliIrcmItemExtension`、`HeliIrcmItemRenderer`。
- 复用 `HorizontalDirectionalBlock`、`BlockItem`、`BlockEntity`、Forge OBJ loader、`SamModels` / `SamNode`，参考现有三段渲染器；不修改这些共享实现。`Properties.copy(EW_POD_BLOCK)` 仅复制方块属性，新注册监听挂在主注册之后，保证被复制方块先注册。
- 唯一 BE 无 ticker、没有自定义状态/存档/联网/自动转向。物品使用独立客户端扩展子类，不依赖 Item 构造之后才赋值的实例标志。左右款静态烘焙模型，使用普通方块物品渲染。
- BE 渲染先 `isLiveMinecraftLevel`，使用渲染器传入的专用上下文缓冲，未调用全局 Tesselator。没有全局世界绘制事件或扫描。
- 方块为单格锚点、沿用原吊舱的方块碰撞；模型前后会伸出锚格，安装时由玩家预留空间。本次没有多格占位或专用挂槽协议。
- 注册仅追加三个方块/三个物品/一个 BE；原 ID、NBT、SavedData、所有通道及包注册均未改变。用户已答“继续不加配方”；只通过创造栏和指令获取。
- 静态 OBJ 材质和粒子用三张 `textures/sam` PNG，需在 `assets/minecraft/atlases/blocks.json` 追加三个 single 源。原有两个源不变；SamModels 直绑纹理与静态方块图集是两条不同加载路径。

## 4 验收（不删改）

- 三款资源完整：模型、贴图、方块状态、物品模型、中英语键、掉落、创造栏及采集标签齐全；无旧方案或示意工程进入运行资源。
- 固定 R4 输入字节保真；运行 PNG 与源 PNG 字节一致；独立解析 GLB 对比 Sam / OBJ 的几何、UV、法线及三角面数量。
- `head_yaw` / `head_pitch` 父子关系、源枢轴和分段坐标一致；真实生产 SamNode 和 BER 离线调用验证静姿态四个朝向，FakeLevel 先返回。
- 左/右件同前后方向，外窗朝外、连接座朝内；静态模型无部件动画。
- 新 ID 无既有注册冲突；既有文件只增不删，文档预算的显式白名单除外；已有键值、协议与源资源不变。
- 每个变异体都被检测到；至少一条回归在固定旧基线上实际失败，不以 grep 冒充完整执行。
- 至少 `test_antimissile`、`test_emals_assets` 及相关资源回归通过；`workspace.py check` 退出 0；交接 ≤6144 字节。
- 游戏内待验：三物品图标、四向放置/镜像/旋转、左右外窗、球头不动、破坏掉落、重载存档、VS 组装后显示；客户端及专用服注册无异常。未运行不勾已验。

## 5 自检

- [x] 已推送：源码 `50742991f6500bb69de1022ca494cacb1ee7e0ff`，后续记录提交随本分支推送；未合并、未开 PR、未部署。
- [ ] Forge 编译通过：本机无完整依赖，编译待验。
- [x] 相关测试及变异体通过，实际结果填第 6 段。
- [x] 固定旧基线失败证据。
- [x] 无吞异常；无新增世界静态状态或运行逻辑。
- [x] 旧协议 / 存档键 / 注册 ID 未改；只追加新 ID。
- [x] `git merge-tree --write-tree origin/integrate-20261014 50742991` 退出 0，无冲突；整合线头仍为固定基线 `b7c1eed4`，未执行合并。
- [x] 原几何与 PNG 不改；不采用旧方案。

## 6 结果

第一段外观已实现。新增三个方块、三个物品与一个只负责渲染的 BE，源图集/几何和现有功能类均保持原样。球头为 548 个源三角面、两个翼尖各 320 个；三段为 244/120/184 面。导入器 `--check` 17 个生成资源逐字节一致，全部输入与固定 R4 对照。

`python tools/ai/test_heli_ircm.py --jdk <JDK目录>` 退出 0：五类资源/几何/注册/保留检查；实际生产 Item 构造→客户端扩展→物品渲染；BER 四朝向与三个无绘制分支；SamNode 五个枢轴姿态；MountBlock 96 个放置/旋转/镜像案例。共 **35/35 变异体被抓**，其中六个真实 Java 行为变异先成功编译再由结果断言抓到，未将语法失败计为通过。另执行 `python tools/ai/test_heli_ircm.py --against-base`，实际读取固定旧基线，退出 1，失败为 `heli_ircm_pod: texture missing or duplicated in the block atlas`。

现有回归全部退出 0：`test_antimissile`（14/14 变异体）、`test_emals_assets`（73 项）、`test_kg_heavy_bombs`（14/14）、`test_kg_bombs`（18/18）、`test_fleet_models`（生产类 179915 断言及原模型规则）、`test_pod_gps_frame`（13/0）。日志摘要与专项输出见[验证记录](../assets/heli_ircm_20261105/integration_validation.txt)。

当前 `workspace.py check` 退出 0：交接 6131/6144 字节、INDEX 6139/6144 字节；INDEX 沿原条目链接到既有经验入口，交接仅压缩公共导航并加本次一行，他人任务正文原样保留。`git diff --check` 通过。

独立审查发现并修正：静态材质遗漏方块图集登记，以及镜像只改朝向而未互换左右款；对应缺项/错误行为变异都已检测。左右 R4 源件自身的 UV 分配和部分非窗口面法线不同，转换分别严格保留原件；镜像验证完整位置集合和窗口/接口的世界位置、法向，未为迎合测试改画美术。

构建探测：`./gradlew compileJava --offline` 因脚本执行位退出 126；改用 Bash 后因缺少 Gradle 8.1.1 缓存无法启动任务。本机还缺 `libs/` 14 个声明的本地依赖，当前 JDK 21，与构建 toolchain 17 不同；未到源码编译阶段。**编译待验、实机待验**。不下载替代依赖、不部署。

## 7 第二段方向（用户已授权实现）

用户随后明确要求：作用范围内，当前以红外锁定并打击吊舱所在 VS 实体的来袭投射物产生偏移。已选择新增判定方向，不再以“只做外观”作为最终目标。实施与专责验收见[效果卡](2026-11-05-heli-ircm-effect.md)；用户现已指定 300 格并授权其余玩法选择，效果已实现并通过该卡的离线验收。以下仅保留最初选项记录。

a) **只保留外观**：本次三款方块即终点，不新增数据、效果或判定。

b) **复用现有诱饵路径**：先由用户选“控制同船已有投放器”或“吊舱自己装填”。前者可复用 `ShipDecoyControl`；后者需适配现有发射器识别、BE、装填/扣弹/冷却事务，不能直接调用 spawn 绕开消耗。既有链为投放入口 → `DecoyCloudIndex.spawn` → `IrSceneScan`；`CountermeasureCloud.commit` 用于现有其他消费者，并非当前场景扫描的主入口；`IrFlareDiscount` 仅覆盖玩家投射物与战役 AI 的特定快照路径，不能直接当通用装置接口。原路径部分消费者（`DecoyBreakLock`）查询所有诱饵，若要求只影响指定判定，需要另列筛选改动。沿用何种现有行为和消耗须用户选择，本次不接线。

c) **新增判定**：用户须定作用对象、距离、覆盖/遮挡、触发条件、持续/冷却、消耗、概率/强度及叠加规则；不能从资源说明的覆盖图推出玩法数值。另开效果卡，按 `AGENTS-ROSTER` 明确 **专责验收：GPT 6 Astra**，涉及导引头部分由专责设计与验收。

用户最新回复“距离300格，其他的看你怎么写了”已解除待定值限制。最终实现参数、行为和验证以效果卡为准；README 示意本身不作为授权来源。配方继续不加。

## 8 审查结论

独立子会话已复核注册顺序、客户端初始化、原几何/UV、图集登记、四向姿态、静止分层、左右镜像、FakeLevel 保护和协议边界，修正上述两项后未发现剩余源码阻断。专项运行测试全部通过；这不是 Forge 编译或游戏验收。正式整合审查与游戏验收仍待执行，实施者不填正式审查通过。

游戏内获取：合入且构建后，在模组创造栏搜索“球头吊舱”“翼尖吊舱”，或 `/give @s radaraddon:heli_ircm_pod`、`/give @s radaraddon:heli_ircm_wingtip_left`、`/give @s radaraddon:heli_ircm_wingtip_right`。先在地面核对四向、物品显示与掉落，再放到 VS 拼装机体上观察；头部不自动转动；本卡记录第一段外观，后续功能见效果卡。无需配方、无需迁移旧档；本卡没有部署或重启操作。
