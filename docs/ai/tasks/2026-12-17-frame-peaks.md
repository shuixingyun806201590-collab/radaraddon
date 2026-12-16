# 海猴慢帧 P0–P5
Codex / guard-50 / perf-frame-peaks-20261217，基于远景 69946238c6da。交付由本地合线分支保留已装和其他会话提交。

## 证据
99d0e349c47e 的 1797451784771，19,472 有效间隔，577 帧 >50 ms。04:06:07 的铁路更新 2065 ms 含同步取块。280–310 s 反而有 601 个集成服 tick 和 191 个长帧。只用当前样本定位，未证明新包收益。

## 改动
- P0 轨道入口按已加载块复查最多 128 步和边界交叉口，冷边首次及重试均让路。80 tick 后每轮只放行一次仍冷的老请求，保留原图遍历。单次深度访问仍可能等待。
- P1 ChunkSerializer 仅读无附加数据的四种单状态调色板，独立容器，其他交给原 codec。可用 radaraddon.disableUniformRead 关闭。
- P2 地形突发、建网、上传及慢帧压力分两级，控可选磁盘状态查询和新远景准备。渲染提示 550ms 失效，不改 JVM/线程池。MeshCost 新增 paced/severe。radaraddon.disableTerrainPacing 关闭该信号。
- P3 按实际准备数限制 Embeddium 三条队列，保留强制更新和排序。
- P4 高细节非平面分片 2×2，radar.farmesh.opt.noSmallDetail 可回退。压力时限额远景单帧调度和扫描。已验证 DH 版本仅改原任务后截止时间，至少执行一次，不能中断单次 GL 驱动调用。
- P5 保留最近区块、刹车恢复和完整半径。压力下降速回补，延长外圈步进间隔；多人不向服务器上送客户端帧耗。

## 验证
tools/ai/frame_peaks 的三个 Java 检查用 compileJava classpath 加 build/classes/java/main，javac -proc:none。PeakChecks、GroupingCheck、PaletteCheck 均通过，含 82,944 个空间检查、16,384 个方块对照、序列化和 9 类回退。单次预热后 10,000 次空气段 parse 分配 3178→408 字节/段，仅此算例。tools/ai/rail/admission.py 的 2,048 更新、MeshBudgetCheck、test_farmesh_landing_pacer.py、test_flight_chunk_radius.py、test_flight_recovery_liveness.py 通过。check_hooks.py 在开发映射完成四项真实目标转换。确认成品后另记。运行待验，比较相似路线长帧比例、1% low、RailBudget aged/peakUs、MeshCost 和视距恢复时延。

## 交付
- 功能 e5e110eab8e2 已推送登记，合本机 0a0c28ea6fa7 后 3af5c05c37f9，含低速斜飞修正 69946238c6da。已通知组包相关会话。保留本机专用提交不外推。
- 首包 unknown dirty=true 已拦截。仅离线构建进程显式加入 Git PATH，构建前后核对 git rev-parse 和写入的标识。reobfJar --offline 和 sealCores 通过，正式 SRG 包与已装 Create、Embeddium、DH 的四项目标转换检查均通过，安装前后 47 项清单无缺失。旧包 0F230E99 备份到原路径加 .17b999155349.previous。只覆盖海猴 E0A93D4D，协议不变。
- 回放旧 CSV 时使用已知的到块、上传分段、堆和帧时，不含当时未逐帧记录的 Embeddium 开销。280–310 s 的 191 个长帧中 183 个帧开始前已触发节流。该结果只验证门槛覆盖。正式合线空气段分配对照约 3253→408 B。未启动游戏，实际 P99、1% low、铁路延迟及多人环境待验证。
- 仓库 workspace.py check 尚有既有交接、索引、经验篇幅及历史链接问题。未重写其他会话记录。
