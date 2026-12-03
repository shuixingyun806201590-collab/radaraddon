# 区域雨开启后的远景缓冲搬迁卡顿

适用：2026-12-03 海猴，Forge 47.3.32、ImmediatelyFast 1.2.18、NVIDIA RTX 5060 Laptop / 591.86；其他显卡/版本未经验证。构建与台架负责人 Codex，源码 feat/regional-weather-20261203，生产候选 2614d5cb538f / D7AFE29C。

## 已确认的证据
- R6/R7慢帧栈多在本网格 drawOwnedTiers → VertexBuffer.draw → native glDrawElements，单看栈不能分辨驱动等待和GPU执行。
- KHR_debug 同步回调：18条131186均报告VIDEO→HOST搬迁，缓冲ID全部命中本网格LIVE/STAGING/POOL；四条回调现场栈直接来自本网格绘制。记录的是边界/结束所有权，不能据最终POOL标签说当时没有绘制。
- NVX报告仍有约4.4GiB可用，eviction计数未增；本网格235个对象、约43.7MB，不能说显存容量耗尽。
- 原源码请求VertexBuffer.Usage.STATIC，但当前IF的快速上传会改为glNamedBufferStorage。GL查询返回DYNAMIC_DRAW是此API规定的状态，**不是源码误写了DYNAMIC**；不能仅改枚举当修复。[ARB规范表6.3](https://registry.khronos.org/OpenGL/extensions/ARB/ARB_buffer_storage.txt)。
- 同D7AFE/同探针，只在一次性副本关闭IF的fast_buffer_upload，其他选项不动：实际顶点usage恢复STATIC，控制回调存在而搬迁消息0，新雨>50ms从9次变0、最长61.930→26.474ms。支持上传路径兼容关联；驱动内部为何选择HOST尚未解释。

## 处理与边界
当前可验证的规避是该版本IF配置中仅设fast_buffer_upload=false，保留HUD/字体/地图等其他优化，完全重启后生效；不改视距、几何数量或云雨画质。仅隔离副本已改，正式包仍true。部署前备份配置，记录唯一字段差异和相同设置的无诊断三对结果；效果确认前不扩大到其他版本/机器。
不要在运行中清空IF全局上传器，也不要删掉仍待提交的VBO来转换存储。这可能丢失其延后复制任务。若以后做只针对本网格的兼容代码，必须处理IF队列/VAO字段/栅栏回收并测旧缓存与重建，不能用全局临时开关冒充线程安全。

## 无效方向与验证
近雨256列覆盖扫描在137ms帧里仅0.505ms；别延迟覆盖证明造成洞。R6的4KiB雨列缓冲改造只通过结果等价与资源检查，不能把本次改善归功它。地图测速glFinish是另一条已独立修复的等待，需保留真实上传和预算。
当前诊断带抓栈/驱动消息/GPU时间戳，不是正式FPS成绩。150622无额外诊断三对：新雨low32.14/35.66/28.24、>50ms0/0/1；旧雨25.84/22.24/29.94。中位low+24.4%，平均-0.69%，仍未3/3过30；正式B7FC未动。完整航线/多人/听感仍待验。

原始记录：[任务卡](../../docs/ai/tasks/2026-12-03-regional-weather.md)；证据docs/ai/evidence/weather-20261203/{map-timer-r7,rain-driver-r7,rain-driver-buffers-r7,rain-if-upload-off-r7}。主入口仍为INDEX中的云雨经验。

## R3 可执行规避工具

[工具](../../tools/ai/apply_farmesh_upload_compat.py) 读取实际 Forge JAR 元数据，仅接受日志确认的完整版本 `1.2.18+1.20.4`。默认 dry run；`--apply --game-closed` 在操作者确认游戏退出后只替换该顶层布尔 token，保留其他配置字节，先备份和哈希再原子写入；`--restore` 校验当前状态，拒绝覆盖后来编辑。已关闭该项时不写入。20 项临时实例回归已过，JAR 元数据是合成 fixture；不冒称实际安装 JAR 已测、进程已探测或正式配置已改。命令与本轮验证见 [R3 卡](../../docs/ai/tasks/2026-12-03-normal-render-work-r3.md)。
