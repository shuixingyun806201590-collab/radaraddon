# GPT 验收返修：AGM 气动与过靶

- 状态：changes requested，**本轮不通过**；实现 owner：Grok；验收：GPT；2026-10-13。
- 固定审查提交：`fbddbbb830e794ce5ab300d3f76bcca6fe455cbc`，任务卡提交 `607773a013fc73d1b652775c5a4629070840f825`。审查期间他方合并出 `5d9635d`，与607773a相比只有文档变化。本轮测试在607773a独立导出副本执行。
- 本机仓库：`C:/Users/ZhuanZ（无密码）/Projects/radaraddon`。总体范围继续服从[AGM总卡](2026-10-13-agm-complete-grok.md)；本卡先关闭气动验收缺陷。
- [完整命令输出与环境](../evidence/2026-10-13-aero-review/README.md)。以下行号对应607773a；源码前缀 `src/main/java/com/yourname/radaraddon/`。

## 必须返修的缺陷

### R1 / P1：过靶相对速度混用单位

`MissileGuidanceSystem.java:1321` 传 `targetVelMps`，`guidance/SurfacePassGate.java:47–54` 却用 `getDeltaMovement()` 的格/tick直接相减。高速目标的相对方向可能翻转，导致实际远离时不标记MISSED。

生产Gate替身复现：弹速(3,0,0)格/tick，目标(40,0,40)格/秒，目标在身后、距离10→20。原输入不报错过，先除20的输入会报错过。

修改：入口明确单位，目标速度统一转换；LOS后向角与相对径向远离分别定义，别让参数名掩盖单位。加同向、交叉、静止目标的生产入口回归，包含雷达传入路径和GPS零速度路径。

### R2 / P1：末段远离后重新获得整形豁免

`MissileGuidanceSystem.java:1317–1319`、`guidance/BreadPnSteer.java:41` 仅按当前距离判断shaping；`guidance/SurfacePass.java:31–33` 无条件清除recede并返回。AGM1在末段扑空后，一超过56格又被当成贴海巡航；AGM2的90格攻顶条件有同类状态回退风险。

生产SurfacePass复现：已进入末段、年龄40起、后向180°、速度3.8、加速度84，距离50/52/55/58/61/64/67。无shaping时phase=2；按实际贴海阈值传shaping时phase=1且recede=0，不能停追。

修改：将同一次攻击的末段承诺锁存；离架/整形豁免只作用于真正的前置阶段，远离不能自动恢复豁免。另测合法初始贴海、攻顶仍可用，不能简单删除全部豁免。

### R3 / P1：同tick重复执行仍多转一次弹轴

`flight/FlightStepGuard.java:11` 接受相同writeTick；`FlightPublisher.java:180–182` 读取上次写回的弹轴，而本刻只缓存了速度。第二次steer又运行integrateNow，形成旧速度+新弹轴，结果不是幂等。只把比较改成严格大于也可能丢掉应覆盖hold的有效舵令。

直接编译生产Publisher/Kernel替身复现：同tick同舵令调用两次，积分2次；bodyZ从0.069801307到0.139313723，速度差0.042196709格/tick。

修改：每tick缓存完整起始状态（含弹轴），定义hold、pending、有效舵令的优先级和唯一提交时机；同tick重算也必须基于同一起始状态。过期异步结果不能覆盖较新结果。用真实Publisher入口测steer/hold/pending排列、core开关、tick切换与恢复。

### R4 / P2：新过靶Gate绕过世界坐标转换

`guidance/SurfacePassGate.java:46–47` 直接读实体坐标/速度，但MGS传世界impactAim。`flight/MunitionKinematics` 已说明VS船坞实体需要变换。处于船坞表示时，距离可能异常到lock=false，过靶保护失效。

修改：Gate复用worldPos/worldDelta，与R1一起统一边界；世界普通实体和带旋转/平移船坞表示应产生相同判定。本项为源码调用链证据，未在VS实机复现。

### R5 / P1：回归场景不能证明“高速目标首次规避”

`tools/ai/probe_flight_kernel.py:111,136` 每tick把目标z重置为28/44，只赋tvz却没有按速度推进位置。所谓3档逃离速度并不对应3条逃逸轨迹。第144行用整段minAfter>6判断有效首次脱靶，会把后来二次命中的样本排除，混淆初次与再次接近。

原探针实跑退出1、5项失败：反向转向、AGM二次命中0、AGM有效脱靶数、AAM少量再拦截、静止目标正例。日志AGM second=3/12，AAM=12/12；**这些只是有缺陷探针输出，不能称为游戏命中率**。

修改：连续推进目标轨迹，位置导数与传入速度一致；首次接近/规避成功/再次接近分别统计，并在真实碰撞/命中条件成立时终止弹体。反向测试不要强制正yaw（稳定负yaw也合法）；静止正例不要命中后继续飞完220tick，再要求从未进入MISSED。保留正例、加入AAM可恢复正例和SAM覆盖，基线证明能暴露旧bug；不可放宽断言掩盖失败。

## 全部AGM问题的交付缺口

- A01/A02：纯转向、阻力、低速等部分断言通过；尚不能宣称全入口动力正确。
- A03/A04/A08：R1–R4阻塞；重复调用、合同/旧目标/模式切换仍需补完整回归。
- A05：Agm1trail:71–73、Agm2trail:70–72的前10tick乘速仍在。不能仅命名为离架边界就视为已统一动力。
- A06：GPS的9.0入参及Publisher的max提速仍在；不代表实际一定到9.0，但物理包线尚未统一。
- A07：AGM3复用1、AGM4复用2与分散字符串分类尚未统一核对。
- A09/A12：安全期、水、引信、客户端/专服/存档未验，不能称通过。
- A10/A11：本提交无区块路径优化和AGM运行时迁移。继续[区块子卡](2026-10-13-munition-terrain-perf-grok.md)，已有getChunkNow路径不能冒称没有读取/加载成本；必须采样，不报未经测量的提升。

## 给Grok的可直接执行提示词

读取AGENTS.md、AGENTS_HANDOFF.md、AGM总卡和本返修卡。先核对当前HEAD/他人修改，保留本次合并和验收证据。先修R1–R4的生产入口，再修R5测试语义；不要只调参数或改期望值。复跑 `probe_flight_kernel.py` 和 `probe_aero_acceptance.py --repo . --jdk <JDK目录>`；后者编译生产Publisher/Gate/Kernel，Minecraft边界为最小替身，只能证明局部不变量。完善上述真实入口回归后再扩A05–A12，按总卡逐项回填，不能把气动小修报成AGM整体完成。运行现有kernel/G2/G3/G4、workspace检查；恢复构建环境后compileJava、reobfJar及sealCores，最后客户端/专服验收。交新提交与日志，标review，GPT再复核；禁止自己填写GPT通过。

## 本轮结果

- 源码：不通过，R1–R4；数值/替身：新增探针5失败，独立验收3失败。
- 旧kernel 73841、G2 9186、G3 30、G4 core 9408、G4 runtime 19条检查通过；不等于AGM实机通过。
- workspace：原607773a及合并后任务卡超过8KiB；本轮将旧交付记录移入证据并压缩当前卡，重新检查见证据README。
- 构建：JDK17已可用；compileJava两次均因 `Unable to establish loopback connection` 在Gradle启动阶段失败；还缺本地libs及Forge缓存的核验。未得到Java源码全量编译结果，reobf/seal未跑，无新jar。
- 游戏/性能/部署：均未执行。审查期间的文档合并由另一执行者完成，本轮未push、未部署。
