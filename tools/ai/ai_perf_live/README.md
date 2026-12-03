# 本机 AI 船体数量与帧耗时台架

本台架使用当前正式 jar 与整合包，复制至 build/ai-perf-live/game；不部署候选、不修改正式配置、不读取用户存档。世界来自既有 seed-742011.dat 一次性种子夹具。测试模块独立编译，不触发整包构建。

- 固定真实 TAOV default:noxes-FOX3 船体姿态，控制 0/1/4/8 个，每档看向与背向，共八段。
- 这是静态船体显示/客户端成本对照，AI/方块实体仍注册，但不等同于高速动态空战，也不证明服务器性能已优化。
- 图形设置原样复制，1280×720 窗口，本机 OpenGL；禁止把窗口试验的 FPS 当成用户全屏数值。
- 隔离配置 shouldGenerateAI=false，观察者 spectator，关闭自然生物生成，固定正午晴天。只传送 AiPerfBench，不使用 @a 传送假玩家。
- 世界进入后预热 90 秒；每段额外稳定 20 秒，实际客户端船数就绪后记录至少 22 秒。截图与本来就存在的帧追踪、JFR一起记录。
- 请同时看计分截图、clientHulls、帧数、CPU/GC/服务器采样和完整 END。正常 JVM 退出不等于测试通过；若 FAIL/阶段不全则不得报完整结果。

入口 build_probe.py；run_probe.py --stage（新目录）、--run（确认无其他游戏及可用内存后启动）；analyze_frames.py。

首次准备失败：TAOV shouldGenerateAI 是 static final，不能启动后反射设置。已归档 run-setup-failed，改在隔离配置中启动前关闭；该次无计分数据。基线和探针哈希写入每次 run/manifest.json。

第二次缺少外置 AI 蓝图，仅产生空场记录后失败，归档 run-blueprint-failed。隔离环境必须复制实际 default-noxes-FOX3.nbt 与定义，以及 ai_config；不能只复制模组 jar 就假定自定义飞机存在。

补正：实查 ArenaAiCatalog.splitKey 使用 namespace-name，不接受 namespace:name。此前“蓝图未加载”报错的直接原因是测试接口键写成 default:noxes-FOX3；补文件本身没有解决。已改为 default-noxes-FOX3，并在计时预热前验证 isSchematicLoaded。第三次同样只有空场记录，归档 run-key-failed；第四次使用正确键，结果待采样。不得把失败轮当成飞机数量证据。

分析顺序：analyze_frames.py、extract_jfr.py、analyze_jfr.py、analyze_spawn_jfr.py。extract_jfr 使用 JDK RecordingFile 流式筛选阶段，最大堆256MB；不要将全程所有线程停顿展开JSON（本整合包会产生GB级中间文件）。只有受控窗口、线程与选定事件进入 window-events.jsonl。

第四次已成功完成8段；证据见 docs/ai/evidence/2026-12-03-ai-perf-native。当前测试世界已包含8架飞机，不可直接作为下一轮0架基线。若要再测，应显式归档运行目录和一次性测试世界后，从种子夹具建立新世界；不要清理用户存档。启动器拒绝已有 probe.log，防止追加混淆。

候选开关对照模式：先确认上轮正常结束且测试世界仅含该8架机体，显式归档 run 与截图，替换隔离 mods 内已封存候选与新探针，记录 manifest；运行 `run_probe.py --run --mode cull-ab --hull-ids 24,25,26,27,28,29,30,31`（ID必须来自该夹具实测，不能用于用户存档）。每轮不再新造飞机；n0/n1/n2/n3分别为关/开/开/关，每轮正/背各一段，所有阶段都是8架。启动会校验恰好8艘及每个ID；CULL记录实际考虑/剔除次数。记录原jar、探针哈希与设置，不能拿 count-baseline 标签语义解释此模式。

读档复用限制：船数据存在不保证船体区块恢复。一次复用夹具出现客户端8艘但 VSR sections=0、considered=0，已判无效。推荐全新一次性种子世界执行 `--run --mode cull-ab`（不传 hull-ids），台架会先生成8架并保持同进程比较；开启段若没有实际目标部件提交即失败。不要以这种失败轮的帧率宣布优化收益。

内存条件修正：原生探索及第一轮有效机体ABBA用8GB，后来确认当前包 PCL LatestLaunch 实际15GB。8GB轮出现渲染线程ZGC分配等待，manifest标记 fps_comparison_valid=false；只能证明裁剪接线/视觉，不能宣称FPS提升。launcher现默认 `--heap-mib 15360`，启动前要求可用内存>=heap+2048MiB。JFR提取保留ZAllocationStall，GC MXBean并发回收时间不能当作全部停顿。

## 受控高速飞行验收（flight-check）
新增 `--run --mode flight-check`，必须全新空夹具世界，不接受 hull-ids；需要含 dc05c1ede 游戏代码的新候选（检查 VsPhysics.shipPresence 接口），不能用早先 eb43 包冒充新版回收验证。每次仍记录候选/探针哈希与真实内存设置，输出独立归档，不能覆盖未结束运行。

八架真实 NOXES，出生暂时静止，随后用现有 VsPhysics.cruise 控制水平目标200m/s。AiFarKeep.touch 的我方驾驶员入口每5tick调用；读取真实 DistanceManager 的 follow/lead/terrain 票以及假驾驶员玩家视距登记。先看到慢速票，防止空观察器假通过；全8机速度>=100且保护有效连续120tick后，才判定旧票寿命已排空，要求三类票均0、8个实际机载假驾驶员均不在视距登记中。目标60秒飞行，中途反向以保持在既有8km生命周期距离内；至少20次符合条件采样及1500m真实位移。随后目标速度0，至少5次看到慢速/保护退出/飞行票恢复；最后删除8艘并用VS全部船表确认ABSENT、无剩余船体。

测试读取实际船体、物理运动和票表；这是受控巡航/我方驾驶员接口/直接删除路径验证，**不等于自主空战、Campaign完整调度、静态壳、野生AI回归或xgetl十分钟验收**。没有FPS收益结论。probe.log逐秒记录，flight-summary.json只在全部成功后生成，END flight-check与摘要门槛同时满足才完成；失败保存error.txt，十分钟服务器tick内看门狗。JFR是辅助记录，不用八段帧率分析脚本解释该模式。

build_probe.py只编译测试探针，Javac堆256MB、Windows下较低优先级；不构建生产模组。若其他会话正在游戏实测，本任务不并行启动游戏，不关闭对方进程。

12-03原生flight首轮发现同刻船查询快照：spawn成功返回后VS加载表可能尚未注册，getAllShips仍是该tick的缓存；日志后续VSR已见该船。两个驱动改为池接口先固定船体，再等待后续tick可查（最多10秒）；不会重复spawn、不会将null视为成功。直接purge仍逐船检查uncached ABSENT，最终总船数在下一次采样检查，避免同刻旧快照假失败。该轮FAIL已保留，不冒充高速已测。

15GB第二轮出现原生内存不足退出（非Java堆OOM，尚无AI出生），旧 heap+2GB 物理门不够。启动器改为同时要求物理空闲>=heap+5120MiB、系统提交空闲>=heap+8192MiB，并输出实际门检值。10547MiB可用于明确标注的功能测试；不得把该配置数据当15GB帧率对照。已失败轮保留为 run-flight-15g-native-memory-failed，不无条件重复重启。

受控飞行补正：原10547MiB诊断同时运行测试巡航和TAOV气动力控制，未达到稳定高速，不是有效性能对照。测试jar现含ControlledAirForce Mixin，仅在flight-check且船ID被显式fixture标记时取消TAOV气动力consume；原生VS运动、方块实体、AI网络/驾驶员仍在。记录实际取消次数、AiShipBiomeReads.skippedCount，require=1不允许静默缺钩。该工具绝不复制到正式游戏；验证票/回收而非自主飞控/空战性能。
