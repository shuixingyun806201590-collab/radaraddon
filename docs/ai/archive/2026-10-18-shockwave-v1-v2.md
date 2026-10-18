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

## 初版实现（用户否定，以下保留溯源）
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
- 预览页面在内置浏览器显示、时间轴可操作，保存两张真实WebGL材质静帧；非Minecraft实测。未运行自动化/游戏测试。2026-10-18 05:44 海猴已覆盖，SHA256 `CEBE33A0…`，备份 `.bak-20261018-F419A518`；须全退再进；画面/专服仍待验。
- GitHub分支 feat/conventional-shockwave。整合只取本分支新增材质/客户端展示，两处入口补丁；不可覆盖整合树其他未提交工作，不修改协议/注册/爆炸伤害。

## 第二版返修
- 用户否定初版：范围小、分档不可辨、无空气扭曲/破片、风格不搭MC。仍由GPT实现，自审；不派发其他agent、不覆盖游戏包，不运行自动化/游戏测试。
- 波前半径改为10+1.4p+0.022p²；示例power4/14/32直径约32/68/155格。可见波前0.7–1.5秒，尘浪2.5–6秒。仅美术表现，伤害半径不变。
- 新自制块状灰白透明烟尘PNG、最近邻+32格采样/分阶灰度，较大像素团簇与不规则双层尘浪；水面独立冷白配色。原创灰阶资源可按环境着色，不拼装原版粒子。
- 新ConventionalShockwaveScene/Shaders及core shader：采样当前绘制目标，真正移动背景像素；前向曲面边缘折射、幅度随power和距离调整。一次活跃视图一次拷贝，自有固定2048² RGBA16F目标（约32MiB，保留HDR），避免辅助相机切尺寸时逐帧分配。退出/换世界释放；恢复FBO、读缓冲、viewport、texture、scissor。MSAA目标保留尘浪/破片但跳过折射。
- 新24–136枚可见碎块：确定性初速度、阻力抛物线、旋转、由热转冷短尾迹、地表一次短弹跳、落水消失。纯视觉，无新实体/伤害/区块加载；地面碰撞是爆点局部平面近似，不是完整地形碰撞。
- 保留48事件缓存/最近16展示/最多8折射；远处与最少粒子减细分/碎片。核爆、音爆、面包原版粒子入口及网络布局均不动。
- 预览重做为固定相同镜头，加入2格人形、房屋、树林、共同视野、折射/破片开关。[0.35秒冲击破片](../previews/shockwave-v2-035s.png)、[0.85秒尘浪](../previews/shockwave-v2-085s.png)。独立WebGL复用素材和曲线，不是实机截图。
- 预览修复一次RGB默认framebuffer向RGBA纹理copy产生GL1282/黑边：改为RGB复制，来源/目标像素相同、GL错误为0后移除临时诊断。游戏用FBO blit到RGBA16F，路径不同，不能以网页通过宣称Oculus已验。
- 编译封存/提交/hash见后续交付记录；游戏画面、Shader Pack、Fabulous、多人高负载仍运行待验。

## 第二版交付记录
- 主实现 `e336dae47e37`，减少球面热循环临时向量分配 `bf336d1966d9`；最终reobfJar --offline成功（1分27秒，含sealCores）。jar commit=bf336d1966d9、dirty=false、AES-GCM，f/r/p.dat齐全、无Work.class，新六类/五个shader文件齐全。
- 60304128字节，SHA-256 `98913ba5ec836c6feeaec2f12a7afe79371300e2b883f41379f39d94f9277d63`。候选 `D:/5-shockwave/build/release-candidates/shockwave-v2-bf336d19/early-warning-1.0.0.jar`。
- 文档链接/预算和diff检查通过；独立预览已打开、交互检查、两张1320宽同尺度静帧保存。未运行自动化/游戏测试。2026-10-18 06:28 海猴盖 R2+V2 合包 `F9118378…`（非纯 `98913BA5`），备份 `.bak-20261018-08E6B1E2`；须全退再进；画面仍待验。
