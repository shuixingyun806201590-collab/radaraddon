# R1：已提交真实几何的退场证明

本记录是 `1789d7a1` / 交付记录 B 之后的返修。原 [render.md](../render.md)、离屏 PNG、原始 26 项记录和原渲染 manifest 均不是 R1 已通过的证据；旧 manifest 原样另存为 [render-production-files-before-r1.json](render-production-files-before-r1.json)。新代码待主负责人推送 C 后，再由独立主审复核，不在此填写正式审查通过。

## 已复现的问题

独立主审给出的实际生产状态机反例已原样重新运行。达到 192 个细组后，粗页上传故障；再加入近处细组，`makeRoom` 直接退掉远处细组。`(80,-28)` 的实际覆盖从 `4` 变为 `0`，即使 fine CPU 和 coarse CPU 均有该块，也没有任何已提交替代几何。失败输出见 [baseline-eviction.log](baseline-eviction.log)，原反例见 [EvictionCoverageCheck.baseline.java.txt](EvictionCoverageCheck.baseline.java.txt)。该旧反例还硬编码“必须发生一次驱逐”，因此返修使用保留同一失败场景、改为断言安全延后的专项；没有把旧脚本因驱逐数量改变而退出冒充通过。

返修中又实测出同一交接链路的权威漏洞：细块退给 server 粗页以后，粗 CPU 数据被淘汰，再导入 DH，可以通过一个“新细成员”遮住正确的 server 粗页。已保留门闩补全前的 [增量反例](incremental-authority-counterexample.log)。它与容量退场共用最终提交身份检查。

## 生产变更

新增顶层 `DhGroundObjectProof`：按实际建网格时的逐块输入冻结坐标、来源权威和 revision。细组在主线程捕获来源，再随不可变 job 输入送入 worker；粗页取实际参与构建的 detached 快照身份。只有整组 GPU 上传完成，证明才和 `LIVE` 一起发布。CPU cache、ready、staging 或 DH 仓库命中都不能作为已绘制替代。

替代规则为：

| 新提交数据 | 被替代的数据 | 允许条件 |
|---|---|---|
| server | server | 新 revision ≥ 旧 revision |
| DH | DH | 新 revision ≥ 旧 revision |
| server | DH | 允许；两个来源的 revision 不直接比较 |
| DH | server | 拒绝 |
| 任一身份缺失 | 已有几何 | 拒绝证明退场 |

`DhGroundObjectClient` 的同一门闩同时检查：容量退场的全部成员、同组替换丢失的成员、保留成员是否回退，以及新细成员是否会遮住更权威/更新的已提交粗页。完整 coarse LIVE 且处于当前绘制范围内，才可承接失去的细成员。本轮保守地只承认本模组已提交粗页，不引入外部 DH 绘制时序证明。

门闩在开始上传前以及最后一个上传部件完成后分别执行。中途父页不再适用，就关闭新暂存 VBO、保留旧细组并延后候选。粗页自身的替换也不得在 CPU 淘汰后降级为旧来源/旧 revision。父页提交后会唤醒受阻候选，包含 CPU 已完全淘汰但仍有 LIVE 的组，不要求玩家移动或再次收到网络数据。

## 行为证据

重跑命令（项目根目录）：

```bash
python tools/ai/farmesh_v2_render/run_lifecycle_checks.py --output /workspace/scratch/9486b68cb995/farmesh-v2-render-r1-lifecycle
```

[退场专项原始输出](retirement.log)通过 1047 次断言，其中 192 次是逐块覆盖检查，另外包含重复的夹具接收/状态检查；这不是 1047 个独立业务场景。八组检查覆盖以下具体风险：

- 原 192 组 + 粗页上传失败：原 victim `(80,-28)` 保持 `4 → 4`，全部 192 个旧 LIVE 身份和 VBO 保留，新候选延后。
- 父页真正提交后：相机固定且不再送包，候选自动恢复；只退一个有父替代的细组，victim 仍有 coarse `8`，细组数保持 192。
- 显存字节分支：通过计数器边界夹具触发 32 MiB 上限，同一门闩保留旧 VBO。该项是生产容量分支验证，不是实际分配 32 MiB 的显存性能测试。
- 同组 CPU 少一个成员、乃至全部成员都被淘汰：没有完整父提交就保留旧细组；父提交后，LIVE-only 组也能被唤醒并从 `4` 安全转为 `8`。
- LIVE server19 + CPU server30 + ready server30：均不能替 fine server20。只有完整提交 server30 后才允许部分替换；范围外的父页不作为绘制证明。粗页之后也不能退成重新导入的 DH；新 fine 成员不能绕过此权威。
- LIVE DH9000 不能替 fine server20；server30 上传失败不改变旧 DH LIVE 的身份。相反，已提交 server1 可以替 DH9000，不比较两个来源的时钟。
- 身份复制不随输入数组修改而变化；同源较旧 revision、未知证明和键顺序变化均有断言。
- 真实 solid/water 网格跨多个上传部件：第一部件上传后注入父页撤回，末帧检查中止替换，全部新暂存 VBO 只关闭一次，旧细组不关；父恢复提交后可继续。

原 [26 项生命周期回归](lifecycle.log)也通过；这里使用实际生产状态机、几何构建和覆盖位图，GL upload/close 是可计数并可注入失败的明确边界，不声称是整合包实际 GPU 截图。编译输出见 [lifecycle-compile.log](lifecycle-compile.log)。

官方 mapped Minecraft 1.20.1 client API 编译通过。整体 renderer module 编译/几何输出保留在 [official-client-module-compile.log](official-client-module-compile.log) 与 [official-client-geometry.log](official-client-geometry.log)；新增细成员权威门闩完成后又对全部 7 个 R1 生产文件进行最终官方 API 编译，输出见 [official-client-compile.log](official-client-compile.log)。未改 shader，未重复离屏图和复杂全圆压力测试。Forge、外层渲染器和 DH 读取仍是该模块编译的明确边界。

## 边界与内存

沿用一个 fine worker、一个 coarse worker、单一 ready/staging 事务和每帧四次共享上传预算。失败候选释放 CPU rendered parts；等待集合仅保存已有 CACHE/LIVE 组键，由现有有限缓存、组数和范围清理约束，不保留额外网格或启动新线程。已绘制对象离开配置范围、换世界或资源重载时仍由原清理路径退场。

证明只增加逐块两个 long 和一个 byte，以及有界数组头；最大已提交细成员为 `192 × 16 = 3072`，粗成员为 `1024 × 256 = 262144`，原始证明元素理论上限约 4.30 MiB，加上固定数量的对象/数组头与单次候选。这是额外 CPU 元数据上限，不把它写成 64 MiB CPU 样本预算或 32 MiB VBO 预算中的纹理/顶点容量。没有引入无限重试队列。

本次不改变协议、材质计算、shader、用户的战区/群岛规则。主负责人并行处理的 R2–R4 不由本 R1 证据宣告通过。整包 `reobfJar`/sealCores、部署、实际 DH/BSL 同屏和性能对照仍未完成；不声明整合包已运行或比 DH 更快。

## 文件身份

[production-files.json](production-files.json)列出 7 个 R1 生产文件及 SHA256。总渲染 [manifest](../render-production-files.json)已加 Proof 并更新这 7 项；其余项保留修复前身份，R4 材质负责人完成后应更新对应条目再发布。测试文件身份见 [test-files.json](test-files.json)。前版证据保留，不把本轮通过追记成 A/B 当时已经通过。
