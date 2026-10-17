# 常规爆炸冲击波重绘

- 构建负责人/实现：GPT；独立审查未执行；源码分支 feat/conventional-shockwave，基线 integrate-20261014@33cfd845。
- 用户要求：重做贴图冲击波，覆盖常规武器，排除核弹和面包原版粒子；自制美术资源，按小中大区分并提供效果图。沿用不测试、仅 GitHub 不部署。
- 本阶段必交：生成透明尘雾材质；客户端连续曲线波前、分档/介质、有限预算；接线 WariumBlastClient 和小弹 spectacle；独立材质动画预览与静帧；编译封存/来源记录。
- 范围：新增客户端 ConventionalShockwave* 顶层类，仅两入口改动。WariumBlastFx.trigger 含伤害/击退，禁止为了补特效新调用它；SMALL 从既有客户端 spectacle 加纯展示。保持注册/协议/核弹/音爆原粒子不变。
- 实际旧链：WeaponSpectacle 非NUKE/SMALL发 WariumBlastFxPacket；WariumBlastClient >7生成 WariumShockRingParticle（28tick，4帧每21tick跳帧，快速撞到36半宽），没有正常透明消退。Warium粒子另被音爆共用，保留其类和资源以免改变音爆。
- 本轮不重制火球、原音效、面包 dust/waterblast，不改变伤害/半径/飞行。水深/地面仅客户端已加载区域判定，未知地形按空中淡雾处理，不加载区块。
- 真实冲击前沿通常不可见；尘土/水雾用于表达，速度/寿命是游戏美术参数，不是真实武器当量仿真。
- 来源：NASA https://www.nasa.gov/blogs/quesst/2026/08/10/nasa-x-59-explainer-science-of-sonic-booms/ ；ONR https://www.onr.navy.mil/media/document/hydrodynamics-underwater-explosions （介质区别）；新材质由imagegen本轮生成。
- 运行待验：地面/空爆/水下/深水、多弹、光影/水面深度、切维度；预览不等于Minecraft实机截图。

## 实现与美术交付
- 新 ConventionalShockwave / Burst / Mesh / Puff 顶层类型：非核爆走曲面淡雾前沿、原创透明烟尘卷动；地面环落在邻近已加载碰撞表面，空爆不造尘环；水下先球形前沿，32格内找到真实水面才出水面环，表面延迟单独计寿命。
- WariumBlastClient 按包内 power 连续调节；SMALL 从 ClientPacketHooks.nukeSpectacle 仅当kind=SMALL追加轻波，不经过伤害触发器。未修改 WariumShockRingParticle，音爆继续沿用旧粒子；未修改面包/核爆/伤害/网络布局。
- 世界相对真实锚点，相机相对网格，自有常驻buffer；48个事件缓存，每帧最多最近16个；远距/最少粒子减半细分，1200格边缘淡出；尘雾统一排序、深度测试、夜间亮度随采样照度。退出/换世界清理，不生代理实体或区块票。
- 美术：imagegen生成 `textures/fx/shockwave_mist.png`，1254×1254 RGBA，透明边缘，线性过滤；同资源可着色为尘土或水雾，不使用MC原版粒子拼装新冲击波。
- [动态材质预览](../previews/conventional-shockwave.html)、[0.20秒前沿](../previews/shockwave-020s.png)、[0.65秒尘浪](../previews/shockwave-065s.png)。WebGL独立呈现，复用材质及同扩张/消散公式；无原火球/碎片，不是Minecraft截图，也不是帧率验收。每卡相机缩放不同，地面网格间距一致。
- 预览用本机127.0.0.1静态服务展示；headless Chrome缺失、Edge启动退出，改用Codex内置浏览器成功打开/拖动时间轴/保存静帧。未安装浏览器，失败临时脚本仅留build不入库。
- 初轮compileJava通过（47秒）；最终版本reobfJar/封存通过，见下。按用户要求未跑自动化或游戏测试；画面/光影/多人高负载仍待验。

## 构建交付
- 源码 `86d8114bac1c`；完整reobfJar --offline成功（1分50秒），含sealCores AES-GCM封存。jar内commit相同、dirty=false，f/r/p.dat齐全，无Work.class，新renderer四类和PNG/mcmeta齐全。
- jar 60680285字节，SHA-256 `cebe33a007a9991acfb25cf42f156dfdf112bd3615eaefff530b31f8b651572c`。候选 `D:/5-shockwave/build/release-candidates/shockwave-86d8114b/early-warning-1.0.0.jar`。
- 预览页面在内置浏览器显示、时间轴可操作，保存两张真实WebGL材质静帧；非Minecraft实测。未运行自动化/游戏测试、未部署/专服同步。
- GitHub分支 feat/conventional-shockwave。整合只取本分支新增材质/客户端展示，两处入口补丁；不可覆盖整合树其他未提交工作，不修改协议/注册/爆炸伤害。
