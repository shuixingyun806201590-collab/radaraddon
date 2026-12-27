# TK-017 核霾、降水与远景实机探针

本模组只在 WSL 或 Linux 的 [TK-017 接力池](../../../工作经验/tech/TK-017-real-game-test-in-container.md) 中运行。独立测试世界加载候选游戏包和探针，后者布置场景并使用 `Screenshot.grab` 拍摄。池自带的 PoolDriver 负责请求、回执和关闭。测试模组不写池命令，不控制客户端生命周期，不修改锁或 JVM 参数。交付仅允许加载游戏包，禁止将测试模组复制到玩家目录。

## 准备探针

在源码工作树根目录操作，设置下面使用的本机变量。独立测试模组先按官方映射编译，再通过 ForgeAutoRenamingTool 转为 1.20.1 SRG。此步骤不会构建游戏本体或改动池内的 TK017_DRIVER。

```bash
python3 tools/ai/falloutprobe/build.py --out "$OUT" --classes "$MAPPED_CLASSES" --classpath "$COMPILE_PATH" --fart "$FART"
```

- `MAPPED_CLASSES` 为同一 API 的开发命名游戏类目录，`COMPILE_PATH` 为 Forge 开发 classpath 文本文件，`FART` 为 ForgeAutoRenamingTool 完整 jar。映射取当前树 `build/createMcpToSrg/output.tsrg`。Windows 上可用 `--fart-wsl` 指定已有发行版，仅在 WSL 内执行独立重映射工具。
- 在 TK-017 的独立受控 profile 中预装一次 `$OUT/falloutprobe.jar`，保留池自带的 TK017_DRIVER。此处使用 Forge 47.3.32，完整候选包依赖与 VS2 配置由环境负责人准备。海猴还需保留与实装匹配的 TAOV、cbcmoreshells 和 shaolib，缺少 TAOV 时 Forge 在构造阶段找不到 ICannonAccess。需要启用区域天气、区域降水、真体积云、地面云影、legacy FarMesh 与远景物体。请预置正常主世界地形、无战役的临时世界。
- Linux 以真实的池配置运行，含 Xvfb、llvmpipe、分配给池的两线程以及非 UI 的 4 区块视距。VS2 使用 2560 MiB G1，普通 profile 使用 1536 MiB Serial。仅通过生产内存策略入口模拟 96% 高水位，严禁分配内存填满堆。Linux 的交换空间不作 Windows 提交余量使用。每次采样保留真实空闲 RAM 和更高的真实堆占比。
- 在无声音设备的 WSL 中预设 OpenAL 空输出，仍应有真实音源事件。不得把空输出当作人工试听通过。

## 唯一运行入口

在 Linux 中确认 `TK017_HOME`、`TK017_VERSION`、`TK017_DRIVER` 指向带 marker 和附加截图支持的真实池。以下变量使用一次性英数字任务名，`CANDIDATE` 为候选游戏包，`EVIDENCE` 为独立证据目录。部署目标按整合负责人的交接指定。始终等待池自身的最终回执。

```bash
export ALSOFT_DRIVERS=null
id="fallout-$(date +%s%N)"
scene=$(printf '{"fallout":true,"await_marker":"%s.done","timeout_seconds":1800,"settle_ticks":2,"grab_screenshot":true}' "$id")
bash tools/ai/tk017_pool/tk017_submit.sh --task-id "$id" --jar "$CANDIDATE" --mode java_restart --vs2 --out "$EVIDENCE" --scene "$scene"
```

默认 `fallout_stage` 为 `all`，计划拍摄 32 张专项图。可独立指定 `rain`、`sky`、`heap`、`blast`。同签名后续热任务按池规则使用 `hot_shader`，每轮必须使用新的 task-id 和同名 .done。探针只读取当前客户端和当前槽的命令，仅在 `fallout=true`、合法 marker 及独立 gameDir 通过校验后启动。任务结束时先归档截图和记录，再将 `ok` 或 `fail` 原子写入局部 marker。该 marker 只表示专项任务已结束，只有池可发正式回执。

## 观察与判据

- 读取 `/tmp/tk017_pool/fallout/<task_id>/checks.txt` 的 `PHOTO`、`AUDIO`、`[FarMeshMemory]`、`HEAP_END`、`DIRECT_BREAD_EXECUTE`，并逐张查看同目录 `screenshots` 内的 PNG。池同时在 `$EVIDENCE/<task_id>-screenshots/` 保存带任务前缀的图片。先对 `$EVIDENCE/<task_id>.log` 用 `python tools/ai/workspace.py log` 分组，按行核对天气、冲击波的 `[NukePressure]` 及绘制异常。
- 造景后先在地面等候至少 65 个真实云帧，核验附近区块、路面、水面、树干与物体绘制。小雨与暴雨在真实区域场切换游戏时刻，分别等候至少 178 与 190 tick。核对小雨量约 0.15–0.23、灰白背景、细斜雨和地面涟漪。暴雨雨量大于 0.9、风暴大于 0.75，平视和仰视均检查粗白棍、雾边草叶漏亮。每个方向拍三张，相隔至少 1.2 秒。另观测树下和屋檐的 shelter 与音源。北向 60、72、88、105 格各有自海床向上铺设的土坡与草丛、灌木、高树。检查 `NORTH` 记录，超出本地可读区块时单独记作 `beyondVanilla`，切勿将区块存在等同于实际可见。
- 污染区域以正常客户端包入口送入两处 600 格半径的活动区域，覆盖雨天、白天俯视、天顶、夜景和从区外眺望远处云盖。日间城景在地面上方 49 格拍摄，等待至少 20 帧，确认降雨缓存结束。对照同机位的 `outside-clear`、`outside-cap` 与后续的 `outside-cap-plus80`。核对 `FALLOUT` 的 remaining，查看是否发生 `RESET`。检查地面硬切线、地平线和远山的夜间色调，以及云体随视点变化的厚度。此处仅验证客户端表现。
- 无核霾时调用测试专用 HeapProbe，以生产 `publish` 路径注入 14400 / 15000 MiB 读数，保留真实 OS 样本。实测 OS 不足计入失败。严禁实分配至 96%。检查 5、65、125 秒截图，`criticalHits`、`realOSOverrides` 和 `emptyDrawWindows` 均须为零，远景常驻且持续产生绘制调用。额外记录实际 JVM 收集器。
- 最后距玩家约 350 格调用一次真实 `Nuke_dynamite_explodeProcedure.execute`。核对闪光、蘑菇云、冲击波计时与高空云环。核爆调试开关可能在进世界前已初始化，V4 在收到冲击音效请求时直接读取该次波的客户端起始刻与当前刻，见 `PRESSURE_CLOCK`。低帧率会跨越游戏刻，须区分排定刻、实际触发刻、服务器造景刻与墙钟间隔。另检查 `burst` 和 `timelines`。额外保留 `wilson-plus200` 的同机位对照。两组后续镜头目标分别是预热结束后第 80、200 刻。低帧率时以两帧 `PHOTO` 的客户端时钟差为准。此场景不测伤害数值。
- 从 Forge `PlaySoundEvent` 按客户端 tick 汇总每批请求，见 `geiger-ticks.tsv`。第三列逐位记录样本号，单个 tick 最多三位。此事件发生在音效解析之前，只在 `PlaySoundSourceEvent` 回调确认解析后的文件、音量和音高。核对 `GEIGER` 的请求数与实际音源数、六个变体、音高范围、连续重复数及 `PLAY_REQUEST`、`PLAY_SOURCE` 的 boom 和 pressure 次数。此验证不代替人工试听。
- `CAPTURE_OK` 只表示采集与自动断言通过。人工审图另行记录，任一图像不达标均须返修。

## 截图和采样核验

池内 Forge 退出前后都应尽快把 `/tmp/tk017_pool/fallout/<task_id>` 原样复制到证据目录，将同次池回执 `/tmp/tk017_pool/done/<task_id>.json` 保存为该目录内的 `receipt.json`，保留日志并核对候选包 SHA256。用带 Pillow 的普通 Python 进程执行下方命令。完整联验需包含 32 张抓图、对应原始记录和音源统计。分段复测显式追加 `--stage rain|sky|heap|blast` 之一，只代表相应场景。即便池回执为成功，仍需查阅专项结束行和逐张审图。

```bash
python tools/ai/falloutprobe/audit.py "$EVIDENCE/$id"
```

若 WSL 中 Xvfb 未返回显示编号且 `findmnt /tmp/.X11-unix` 显示只读，可在私有挂载命名空间内仅为该 X11 socket 目录挂临时可写目录后调用同一池入口。保留 /tmp 下的池目录和锁以及池自带的显示、渲染、堆和进程管理。

## 核爆保留检查

在正式安装前，从实装包和同次联验的封存候选包读取原始条目。检查既有核弹过程、弹体、战役、演出类、原爆音、六种点击和候选哈希。工具对整组战役类做保守比较，若同时集成其他功能，命中差异时要追到源码与整合提交逐项核对。

```bash
python tools/ai/falloutprobe/compare.py "$REFERENCE" "$CANDIDATE" --receipt "$EVIDENCE/$id/receipt.json"
```
