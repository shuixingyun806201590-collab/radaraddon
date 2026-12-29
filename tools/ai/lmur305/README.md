# LMUR 305 · TK-017 实机自检

只在仓库根目录运行，用同一工作树的 JDK 17、Gradle 构建输出和已封装的正式候选包。把示例中的 `$candidate` 设为该包的完整路径。

```powershell
.\gradlew.bat --offline -I tools/ai/lmur305/classpath.gradle directorClasspath reobfJar
python -B tools/ai/lmur305/pack.py $candidate
wsl.exe -d HseBench --cd /mnt/d/CodexBuilds/lmur1229 -- bash tools/ai/lmur305/run.sh
```

`pack.py` 在 `build/lmur305/check-lmur305.jar` 追加独立测试类并校验原包条目。该副本仅供测试，禁止投入玩家目录。运行前仍执行 TK-017 玩家检查与池占用检查。脚本只提交一次 VS2 任务，不设置部署路径。探针确认客户端及临时存档路径后才修改测试世界。

## 同一个世界中的检查顺序

- 01–06 分别从正侧、斜前下方、斜后上方观察单挂与满载四联。实际装填前检查模拟插入，随后检查溢出拒绝、准备时间和逐发退回空架的方块状态。
- 07–08 以受控位置和姿态调用已注册的飞行实体渲染器，分别观察第 1 tick 和第 48 tick 的翼面。这两帧不测飞行动力学。
- 09–10 使用服务器读取的挂架快照和受控头瞄输入绘制实际 HMD。检查两张图中单挂与四联的图标、×1 与 ×4、选中框、LOBL EO 与 LOAL DL。
- 11–12 使用实放吊舱和正常会话依次跟踪橙色叉形与青色十字靶，检查服务器下发的跟踪点、可发射状态和模式。
- 13 检查无授权及缺少观测时拒发，再执行实际四联 TV 与单挂 IR 发射事务。检查控制会话与弹种绑定，生成的测试弹在同一 tick 结束前移除。最后观察四联余三状态。

`build/lmur305/latest` 记录本次任务号。对应子目录中的日志和 `*-screenshots` 保存原始证据。观察超时会记录 `LMUR305_FAIL`，保存诊断图并继续。完成标记只通知驱动收图。脚本随后用 `verify.py` 核对日志、顺序、尺寸及重复帧，仍需逐张核对明暗、穿模、展开方向、图标与文字。可以离线复查已有结果。

```powershell
$task = (Get-Content build/lmur305/latest).Trim()
python -B tools/ai/lmur305/verify.py "build/lmur305/$task"
```
