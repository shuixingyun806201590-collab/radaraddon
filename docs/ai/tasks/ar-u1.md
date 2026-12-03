# AR-U1 机载雷达可靠性、退化航迹、蓝宝石-23与N001

- 状态：源码实现与离线验证完成，已推送并经远端95文件核验；PR #18交付整合。完整构建和游戏运行待验。用户直接要求本会话实现，覆盖旧分工建议。
- 来源：用户报告 AESA 经常看不到敌人；2026-12-03 要求受干扰/诱饵/丢失/弱回波目标框闪烁、落后、停留，其他按前述诊断建议修改；追加已确认尺寸的 Sapfir-23 V1.2 模型接入，参数由本会话决定。
- 后续用户明确“再看看，还提交了N001”：在同一授权实现中追加N001 V1.0，保留已完成的Sapfir与AESA可靠性工作。
- 执行：GPT 本会话；并行：航迹纯规则、客户端观测显示、Sapfir 资源接入。审查：独立子任务交叉审查，主任务核对生产接线。
- 开发基线：integrate-20261014@c22af195df7057c101ba764daa1e101fa82dceb8；交付/合并基线：integrate-20261014@79cd1308a57e32e3a4251cf77337ae743fbe3d4e。新增上游提交只有美术及交接，游戏源码未变。
- 源码提交：feat/airborne-reliability-sapfir23-20261203@ac36b9ad8b615510cab418c6cdea260274b21673；[PR #18](https://github.com/shuixingyun806201590-collab/radaraddon/pull/18)。本次证据回填仅改文档，不改已验证的生产代码。
- 构建负责人：按项目既定发布流程，由具备D:/5及本机依赖的Windows构建会话执行。本会话负责源码与Java行为/网络边界离线验证，无法访问该环境；完整Forge/reobf/seal与既定部署未执行。
- 技术索引已查：无对应现成专卡；遵守网络容量、顶层类、只读已加载实体、观测不得用隐蔽实时坐标补点等约束。
- 文件范围：root 管机载 BE/协议/接线验证与交付；kernel 子任务管 Track/Quality/Profile、ScanContext/Raster/Schedule、ScanOps/内核 trace、完整包回归；UI 子任务管机载客户端显示/选择/缓存及诊断命令；Sapfir 子任务管新增块/BE/原生 BB renderer、注册行/资源。共享文件仅改本任务所需行。

## 1 玩家结果

弱回波框闪烁；测量失去可靠更新后短时减速外推，随后冻结在最后估计位置并淡出。干扰不产生新的精确敌机标记。AESA TWS 保留广域搜索，STT 集中跟踪；实际阵面、型号、量程与状态可见，可一键恢复搜索。Sapfir-23与N001分别使用用户确认的V1.2/V1.0美术，形成独立机载雷达档位。

## 2 已证事实

- AirborneScopeMarks/HudRadarScope 原实现直接隐藏 jammed 敌目标；HMD visorPin 可能读取实时 VS 坐标。
- AirborneScanCue 原锁定在 TWS 也缩窗，外围航迹100tick到期；STT 无有效主锁时显示量程被压到2km。
- 原 RF 性能以 aesaBound 布尔分档；黄框8/4不等于多主锁，原系统仍单主锁。
- 原正常探测包括 R^4/回波/遮挡/杂波/PRF/高度，单纯加增益不能修显示/绑定问题。
- 开始时 art/sapfir23/v1.2 尚未出现在集成分支，资源等待用户的制作会话推送；禁止用截图捏造已确认模型。
- 资源随后在 708275b1081f2e387ccfd6fca804fb55eab8f028 到达；相对起始基线新增两次美术提交，既有游戏源码未变。提交本任务时必须保留该资产子树与美术会话的交接行。
- N001随后在58b3fdd762ad66119d04e55312feb39722cf6785到达，新增仅美术/作者交接。78网格、1552可见三角面；长1.5/宽0.937876/高0.943938格，256×256图集，前向−Z。发布前上游又增加79cd1308a57e32e3a4251cf77337ae743fbe3d4e（Zhuk-ME美术）；相对58b仅美术、.gitignore及作者交接变化，无游戏源码交叉。以79cd为交付父提交，完整保留新美术树和更新后的交接行；本任务功能范围仍为Sapfir/N001与既有AESA。
- V1.2 为91个自由网格、1600可见三角面，长1.5/宽0.922658/高0.940748格；256×256 PNG原字节校验通过。复用已有BB网格通路，64个三角面以[a,b,c,c]适配四顶点接口，顶点/UV/pivot/rotation不变；整体平移到安装面，不二次缩放。
- ESM 更新原先刷新与目标共用的 updatedAtMs；现拆出 observationUpdatedAtMs，仅真正替换目标列表时刷新，避免旧航迹被电子侦察心跳续命。

## 3 设计

- AirborneTrackQuality 纯类定义 LIVE/WEAK/COAST/FROZEN=0/1/2/3。可靠阈值0.55；强压制不刷新测量坐标、不从无到有造敌航迹。弱测量低权重校正且不得无限续可靠观测期限。
- 原toAirborne的pdPass或pd≥0.28门槛保留；航迹最低可用quality为0.12，偶发pd<0.12的幸运pass不建轨。quality来自实际pd，不将幸运pass钳成可靠测量。0.28弱样本可显示但不续可靠寿命。
- 记忆160tick；运动前20tick匀速，20–60tick线性减速，60tick后冻结，总外推位移有界。LIVE宽限包含正常完整帧重访时间；TTL后弱回波不能下一tick重建并继续永续跟随。
- 服务器下发估计坐标、可靠观测年龄、quality、trackState；敌RF目标的客户端投影仅用该数据。EO/友军既有独立规则保留。射频压制、诱饵断锁不提供新真坐标。
- Profile ID 1普通PD：gain200/单PRF/cap8km/lock2700/候选4/dwell10；2 AESA：900/多PRF/8km/4500/8/10；3 Sapfir-23：120/单PRF/6km/2000/2/20，默认±45×15°、上限±45×20°。这些是游戏参数，不是真实装备保证性能。
- Profile ID 4 N001：gain360/单PRF/cap8km/lock3300/候选4/dwell15；默认±60×20°、上限±60×25°，默认4bar60tick、最大5bar75tick。线路非法型号映射0未知，不能钳成某个有效硬件。
- 三种固定鼻雷达均复用旧aesa布尔表达前视安装/扇形显示，profileId才决定实际技术与性能；Sapfir/N001并非被设成AESA。普通天线绑定路径仍保留原PD圆盘。STT普通PD保留20tick，其余取型号dwell。
- AESA TWS 每3驻留安排2搜索+1跟踪，一次驻留只做一次查询；搜索时钟在跟踪驻留冻结，4bar默认广搜由40tick变为60tick一轮。STT 保持集中跟踪，所有STT束向只用观测估计。普通/Sapfir保留较低档调度；Sapfir默认3bar×20tick=60tick，最大4bar=80tick。黄框仍是候选，仍为单主锁。
- 主协议380→381：机载观测quality/state、RF profile/readiness、mixed标记与稳定广搜世界中心，FCR观测元数据；SetAirborneMode code14=RESET_SEARCH。无新主通道包号，不重排注册。旧NBT键保留，追加scan_volume_set以区分默认空域与手动设置；老档已存空域按用户设置保留并受设备上限夹紧。
- 增加限时、指定目标的开发诊断：实际扫描/内核拒绝/空地分类/航迹/发送状态；客户端显示诊断区分有航迹但当前窗口或筛选不显示。
- Sapfir注册 radaraddon:sapfir_23；processResources依赖verifySapfir23Assets，缺少模型/图集或哈希不符均阻止打包。tools/ai/import_sapfir23_art.py --check可独立检查。当前使用作者静态模型，未增加机械摆扫动画。
- runtime mesh/import收据追加目录内.gitattributes -text，防Windows core.autocrlf改变原字节并触发哈希门禁；不修改其他资源文本规则。
- N001注册radaraddon:n001，使用同一原生BB方式保真导入；配方使用Sapfir-23加既有馈源/金锭/铁锭/比较器，无新材料ID。其独立资产门禁、import/check、运行资源-text与离线探针一同交付。

## 4 验收（固定）

1. 可靠观测持续刷新，常规完整帧间不误判为失锁；无非有限坐标进入航迹。
2. 干扰样本携带大幅变化的真实坐标也不能刷新既有估计；首次纯干扰样本不建立敌航迹。
3. 弱观测可退化但不能无限续命；失测外推有界，60tick后位置冻结，160tick到期。
4. 客户端敌RF框不按VS实体真位置补点；FROZEN在任意后续帧位置不变，弱/记忆状态闪烁、淡出。
5. 有效搜索空域与显示窗口一致；STT无主锁保留所选量程；恢复搜索同时重置服务端空域和客户端显示筛选。
6. AESA有主锁时仍覆盖原广域；同一目标不获得全知更新；普通/Sapfir参数与候选容量双端同源。
7. 网络观测元数据主/FCR包往返一致，数量/数值有界；协议更新且主包数量不增。
8. Sapfir方块、物品、BE、renderer、配方、掉落、工具标签、创造栏接入完整；真实V1.2几何与贴图一致，缺资产不准发布。
9. 诊断能区分输入缺失、波束/距离、内核回波、空地过滤、航迹状态；关闭时不增加逐目标日志/额外内核查询。
10. 至少一个行为反例在旧生产类上失败，使用实际生产类的Java测试通过；不能以源码grep代替行为回归。
11. 运行待验清单：正常前向1–2km/低空/中空、侧飞/机动、EW/诱饵、失测与重捕获、TWS同时搜索、STT、EO支援、多人/专用服、Sapfir摆放和动画。
12. 后续追加N001：原始V1.0资产保真、独立方块/物品/配方与ID4参数同源，15tick驻留、5bar75tick最大扫描，25°俯仰末档可达；与Sapfir资源/renderer/配方同时存在。两款运行资源在Windows换行配置下原字节不变。

## 5 自检

- [x] GitHub源码提交ac36b9ad8b615510cab418c6cdea260274b21673已推；独立审查逐个远端blob核对95/95一致，2张PNG包括在内，0错误/0差异；清单及父树证据见下文。
- [x] Java行为、网络边界、资源校验实际执行；见下表及tools/ai/airborne_reliability_regression。
- [x] 独立交叉审查完成，本次发现的ready误报、重访宽限、ESM续龄、三处显示/点选投影差异均已修正。
- [ ] 完整Forge编译/reobf/seal：未运行，当前环境无完整checkout/libs/Windows目标。
- [ ] 游戏运行：未验证。
- [ ] 构建部署：未执行，不得称已安装到用户游戏。

| 实际检查 | 结果与范围 |
|---|---|
| track_probe | 106行为断言；真实c22旧类复现4个反例（jam新建/泄露/续命/恒速外推） |
| raster_probe | 346断言；旧API与真实c22指纹1575485753一致 |
| kernel_probe | 26断言；真实Kernel/Work/Propagation，无公式替身，仅未执行的解密后备加载器stub |
| ui_probe | 372显示规则断言；真实生产纯类，语法检查另列 |
| contact_adapter_probe | 51断言；真实View/PpiGeom+MC边界fixtures，ESM不续龄、mixed稳定窗、PPI点击坐标，N001使用实际aesa=true前视几何 |
| diagnostics_probe | 28断言；真实诊断类+MC边界fixtures，含权限/期限/FakeLevel/退出/停服/96上限 |
| wire_probe | 294断言；真实ScanWire/Target+字节缓冲fixtures |
| packet_probe | 17,241字段断言，含全部4型号和未知；完整生产包及Scan/SensorField/EW编解码，MC/Netty/Forge与挂架载荷fixtures |
| server_glue_probe | 62断言；抽取真实BE的17方法及观测循环，真实扫描数学/Track/Raster，含N0015bar；MC边界fixtures，非完整BE/Forge编译 |
| sapfir_probe | 76断言及资产关联/原始SHA/精确派生/尺寸/UV检查；删除模型的临时副本退出2/BLOCKED，Windows换行正负对照通过 |
| n001_probe | 76断言及作者approval/SHA/精确派生/尺寸/UV检查；两型号共存，缺资产退出2/BLOCKED，源和运行文件Windows换行正负对照通过 |
| 源码检查 | Java17语法/纯类major61、git diff --check；用JDK21的compiler模块-source17/-target17，不代称Java17标准库ABI |

实际整合复跑输出见[离线记录](../evidence/ar-u1-20261203/offline-tests.txt)，11组全部退出0。`workspace.py check`已运行：入口/交接/经验索引预算通过；整体FAIL来自部分快照缺少既有链接目标和check_ai_sense_guard.py，DH jar也未提供，不能标为完整仓库check通过。经验总索引原本10947字节，现将维护条目原文移至同目录maintenance-index.md并保留入口，总索引6146/10240字节，不丢待验事项。

## 6 结果

已完成原始资产接入、独立型号性能、扫描调度、观测退化、HUD/PPI/点选、网络观测元数据及主动诊断。只上传本任务95文件增量；远端compare相对79cd恰好95文件，无额外、缺失或删除。固定源码清单见[source-manifest.json](../evidence/ar-u1-20261203/source-manifest.json)，其中哈希对应ac36源码提交，后续任务卡证据回填不改变该源码快照。资源源档仍在art/sapfir23/v1.2与art/n001/v1.0；整个art根树与父提交一致，包含同期新增Zhuk-ME，不修改美术作者交付。

操作：安装/绑定“蓝宝石-23机载雷达”或“N001倒卡雷达”至机载控制台；控制台显示实际型号/就绪/搜索硬上限。恢复搜索按钮同时恢复服务端TWS/AUTO/本型号默认空域并清理客户端显示筛选。FCR远端画面未知来源型号时显示WSO DATA，不猜型号。诊断为OP2 `/radar_airborne trace <id>`，20秒、每秒一条、`status/off`；客户端 `/radar_contact x y z id` 只读已收到的画面。

## 7 风险与未知

玩家反馈未附当时安装包与轨迹，不能声称找到所有漏检的单一根因。新调度和弱回波分级需实飞调校。当前环境无Gradle、完整checkout、libs和用户Windows游戏目录；仓库未配置.github/workflows。完整Forge/reobfJar --offline/sealCores、真实GPU与多人联机、部署均未运行。运行验收11项保留待验，不将API fixtures或语法解析写成整包编译。

现有扇形PPI仍保留原比例，远距大方位目标中心可能落在横向画布外；已统一绘制/点选裁剪，B/C HUD使用扫描窗口。两款静态模型无新机械动画。RF质量与距离均为游戏平衡值，不是实际Sapfir-23性能复刻。

## 8 审查

kernel/UI/Sapfir子任务交叉检查了对方的BE主链与显示投影，root实际复跑生产Track/Kernel/Wire/完整Packet/资源/适配器与BE方法探针。已核实并修正：非扫描tick不能仅因有天线就覆盖crew/feed失效；mixed切换同步已有槽宽限但不续龄；断天线立刻COAST/FROZEN；真实发送wire后再记录trace；FCR先筛有效目标再cap48防止null编码崩溃。原始模型字节与运行派生确认，未改共享BBMesh。

逐项结论：验收1–3源码与离线行为完成（track/kernel）；4–6源码与离线适配/接线完成（ui/contact_adapter/raster/server_glue），真实GPU及实飞待验；7主/FCR真实编解码离线完成（wire/packet），真实双端联机待验；8和12资产/注册/参数及Windows换行离线完成（sapfir/n001），游戏加载摆放待验；9诊断边界离线完成（diagnostics/kernel/server_glue），实机指令待验；10完成，真实c22旧生产Track类4个反例确实失败、新类通过；11未做，完整保留运行待验清单。没有把运行验收写成离线PASS。

独立远端核验：源码提交ac36唯一父提交79cd，树83acb36b83e60bd370da26755e4f4cc03ef27647；95/95远端blob与本地固定清单一致，0读取错误、0差异。整个art根树81de1773614d74517e5d6b3fa95cd4b4cc4471b3和.gitignore与父提交一致；交接去掉唯一AR-U1新增行即等于父提交。[完整远端记录](../evidence/ar-u1-20261203/remote-verification.json)由独立审查子任务只读取得。PR #18只带本任务增量，完整构建/实机仍不在本次通过范围内。
