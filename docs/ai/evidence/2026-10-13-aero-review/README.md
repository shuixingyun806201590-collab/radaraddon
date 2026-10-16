# 2026-10-13 气动验收证据

审查结论与返修：[任务卡](../../tasks/archive/2026-10-13-missile-aero-gpt-review.md)。固定源码为607773a（实现fbddbbb），从Git导出到本机临时目录执行；不使用正在合并的工作区作为测试输入。合并后的5d9635d只有文档差异。

## 环境和命令

- Python：Codex bundled Python，`C:/Users/ZhuanZ（无密码）/.cache/codex-runtimes/codex-primary-runtime/dependencies/python/python.exe`。
- JDK：Adoptium官方API返回的Windows x64 Temurin 17.0.20.1+1，ZIP下载后与官方metadata的SHA256核对一致，解压在 `%TEMP%/radar-review-jdk17/jdk-17.0.20.1+1`。没有修改系统Java设置。
- 临时源码：`%TEMP%/radar-review-607773a`；测试设置JAVA_HOME为上述JDK并将bin加入进程PATH，PYTHONUTF8=1。
- 标准命令：`python tools/ai/<脚本名>.py`。独立反例：`python tools/ai/probe_aero_acceptance.py --repo <源码根> --jdk <JDK根>`；实际首次执行时该脚本名为临时目录的review_aero_repro.py，存入仓库只改了帮助说明中的文件名。
- 构建：`gradlew.bat compileJava --offline`，再试 `gradlew.bat --no-daemon -Dorg.gradle.jvmargs= compileJava --offline`，均失败在Gradle启动的loopback连接；不是Java源码编译报错。未运行reobfJar/sealCores。导出快照不含ignored的本地依赖，原工作区也无libs目录。

## 结果索引

- [Grok气动探针](probe_flight_kernel.py.txt)：exit 1，5个FAIL；内含生产公式SHA256。
- [独立反例](independent-repro.txt)：exit 1，3个FAIL；实际生产Publisher、Gate、SurfacePass和Kernel参与，MC/VS及profile提供最小固定替身。验证重复调用、末段豁免和速度单位契约，不模拟真实实体tick/碰撞、完整MGS、网络或VS运行时。
- [kernel](test_munition_kernel.py.txt)：exit 0，73841 checks。
- [G2](test_munition_g2_core.py.txt)：exit 0，9186 assertions。
- [G3](test_munition_g3_lifecycle.py.txt)：exit 0，30 assertions。
- [G4 core](test_munition_g4_core.py.txt)：exit 0，9408 assertions（包含G2，不能当独立总量相加）。
- [G4 runtime](test_munition_g4_runtime.py.txt)：exit 0，19 assertions。
- [原快照workspace](workspace-check.txt)：exit 1，气动任务卡超8KiB。
- [compileJava](compileJava.txt)、[重试](compileJava-no-fork.txt)：exit 1，Unable to establish loopback connection。
- [Grok原交付卡](grok-delivery-607773a.txt)：历史快照，原文中的未测结论不作为验收事实。
- [文档整理后workspace](workspace-check-after.txt)：本轮文档整理后的实际输出。

## 解释限制

探针的AGM 3/12、AAM 12/12是故障测试中的计数：目标逃离速度没有推进位置、初次与二次接近统计混杂，不是游戏命中概率。反向旋转的正负号和静止目标命中后不终止也使断言失真。不能据此直接调平衡。

独立Gate速度反例固定加速度84/110以排除动压干扰，输入与MGS的格/秒调用契约一致；它证明单位错误造成分类差异，不量化实际命中率。末段反例直接传现有贴海56格条件，完整场景仍需实机验证。全部结果不构成发行jar、客户端/专服、TPS、区块加载或部署证据。
