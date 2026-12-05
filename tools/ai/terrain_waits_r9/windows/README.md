# 普通飞行 DH 实机验证

在上一轮使用的 Windows 测试机上解压 `windows-trials.zip`，双击 **`run-dh.cmd`**。脚本会在原测试台目录寻找上轮实测的 EW 文件，并从官方 DH 2.4.5-b 生成独立候选副本。输入须与 R8 记录的 SHA-256 相符。

一次启动会执行六轮计时实飞（原版 A1、候选 B1、B2、A2、A3、B3）和两轮独立画面对照。两组沿用种子 742011、同一架飞机、原 JVM 参数、视距 13 和 DH 距离 64。测试包使用已测过的 Windows 私有桌面启动流程。需要 Python 3.11 以上、原测试台及有该仓库写入权限的本机 Git。

每轮检查模组版本和实际配置。结束后汇总普通飞行及两段加速的 1% low、超过 50 ms 的帧数、等待栈和落地补齐。两轮画面各采集 19 张图，并保存拍摄位置和角度差。脚本生成的报告会标记画面待复核。

结果位于测试台的 `terrain-waits-r9-results` 下。脚本将报告、原始 JFR、逐帧与区块记录、配对 PNG 和校验清单推送至独立的 `verify/terrain-waits-r9-flight-…` 分支。成功后在终端显示报告链接，并写入该批次的 `publication.json`。若 GitHub 连接或登录失败，可按终端给出的命令仅重试上传。

如原测试台移动过位置，可显式指定路径。

```powershell
py -3 run_dh.py --bench 'D:\CodexBuilds\radar-bench-1129\weather-1203'
```

## 单独运行某项测试

下列入口保留给需要单独复核地形数组或 DH 性能的测试。整轮验收使用上面的一键入口。

## 地形密度临时数组

PowerShell 中令 `$ap2` 指向包含两个 AP2 jar 的目录，`$ew` 指向上一轮测试的 R8 jar。输出目录须尚未存在。

```powershell
$bench = 'D:\CodexBuilds\radar-bench-1129\weather-1203'
$ew = 'D:\bench\r8\early-warning-0.1.7.0.jar'
$ap2 = 'D:\bench\r9\ap2'
py -3 flight.py ap2 --bench $bench --ew $ew --agent-dir $ap2 --out D:\bench\r9\ap2-flights --check
py -3 flight.py ap2 --bench $bench --ew $ew --agent-dir $ap2 --out D:\bench\r9\ap2-flights
```

A 组观察，B 组复用。将 agent 参数只写进游戏 JVM 的启动参数，同时写入该轮 `jvm.txt`。每轮收据要求命中全部结构、实际经过候选分支，B 组还须命中成功复用。若原台架清理残留进程导致正常 JVM 关闭收据缺失，该轮保留为诊断，批次停止。完整游戏原盘和台架脚本均保持原样。

## DH 空事件派发

独立跑第二个实验时，先解开 `dh-empty-event-ab.zip`，用其中的 `prepare.py` 从原版在新目录生成候选。两组使用同一文件名，起点均是原 DH 2.4.5-b。以下命令沿用前面的 `$bench` 和 `$ew`。

```powershell
$name = 'DistantHorizons-2.4.5-b-1.20.1-fabric-forge.jar'
New-Item -ItemType Directory D:\bench\r9\dh-candidate
$patched = Join-Path D:\bench\r9\dh-candidate $name
py -3 D:\bench\r9\dh-tool\prepare.py (Join-Path "$bench\dh-ab-1205" $name) $patched
py -3 flight.py dh --bench $bench --ew $ew --dh-candidate $patched --out D:\bench\r9\dh-flights --check
py -3 flight.py dh --bench $bench --ew $ew --dh-candidate $patched --out D:\bench\r9\dh-flights
```

候选 jar 的封装哈希如因压缩器而变化，脚本会复核每个解压后的条目，要求唯一变化的派发器通过已知 SHA-256，并把本机实际 jar 哈希写入收据。DH 对照的两组均使用原来的 JVM 参数。

## 读结果

每个标签的 JSON 记录实际 DH、其他模组哈希、JVM 参数、原 R8 飞行分析指标和区块补齐数据。`paired.json` 中三组对照按相同序号对应；`flight.low` 是 1% low，`flight.over50` 是超过 50 ms 的帧数。`terrain` 按各航段列出有效采样 tick、出现缺块的 tick 数、缺块数之和及峰值。每段帧数与 tick 数可能有差别，请同时看分母。应对照 JFR 中对应长帧的画面线程等待及工作线程用时，并用原画面对照流程检查高速返航和降落；该脚本不自动判定优化成功。

启动脚本、实际模组版本、原测试固定参数、DH 运行后配置、正常结束、原始 JFR、帧/区块 CSV 及 AP2 命中均有检查。首次检查不通过即停止，保留日志和原台架的游戏目录。仅 `--check` 时只核对输入并编译暂用脚本。已在 Linux 用归档的两份真实 Windows 脚本测试注入位置、两种模式、DH 对照无注入、漂移/错误收据拒绝以及补齐统计。可用 `python check.py <R8报告的setup/shared目录>` 复核。

`terrain.landingRecovery` 按 R8 的 `setup/compare.py` 复算。计时起点是 landing 阶段第一条 stopped=1 的采样；分别寻找该时刻及以后第一次完整 13 格半径区域缺块为零、14 格外圈缺块为零的时刻。负数标识没有采样。记录有效样本数、最后一次有效缺块数、首次补齐秒数，以及未落稳/采样不足/观察期未补齐/最后又有缺块等状态。B3 原始记录复算为 13 格区域 6.9482746 秒、最后有效缺块 0；14 格外圈最后缺 33。两个范围落地后均有 169 条有效样本。区块存在量未包含网格是否已绘完。

台架沿用上一轮仅针对本轮隔离且已经保存的测试进程的退出清理，遵从已有的 `dh_ab_cleanup.py`；本入口没有新增终止进程操作。

每轮沿用原 R8 `DhAbJfr.java` 从原始 JFR 提取第 1–8 阶段的等待。收据 `waits` 按原分析的 10 ms 事件门槛，记录画面线程的停放/锁/睡眠等待及各线程 ZAllocationStall 的次数、时长，并为每个超过 50 ms 的有效帧列出重叠的事件、持续与重叠时间及原始堆栈。时窗用原探针的毫秒级单调时钟校准。工作线程的等待可同时发生，累计线程毫秒不可当作整帧耗时。短于门槛或采样窗外的事件可从原始 JFR 独立复核。B3 回放复现第 13611 帧的 49.8766 ms 画面等待和 54.1415 ms Flywheel 3 分配等待。
