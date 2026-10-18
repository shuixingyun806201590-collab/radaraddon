# 常规爆炸冲击波 V4 精简与面包效果研究

- Owner：GPT；D:/5-shockwave，feat/conventional-shockwave；基线 a39517c5。未委派其他 agent。
- 最新要求覆盖 V3：只留透明冲击波、橙色高速破片，其余新增效果全部删除；只读研究用户给的面包2.6.0 jar 全部爆炸效果并汇报。
- 沿用用户“不用测试、只上传GitHub”：源码审阅、编译封存、独立预览；不跑自动化或游戏测试，不覆盖游戏。
- 范围：ConventionalShockwave*、ConventionalDebris*、ConventionalCloudRingMesh、新增shader/纹理、预览及研究报告。伤害、声音、协议、面包已有特效、核爆不改。
- [V1/V2记录](../archive/2026-10-18-shockwave-v1-v2.md)；[V3记录，含其他会话海猴叠R2部署证据](../archive/2026-10-18-shockwave-v3.md)。V3美术已被用户否定，不能再作为当前候选安装。

## 当前实现
- 保留原折射网格、背景采样和橙色高速细丝；保留扫掠已加载体素/船体碰撞、重力、反弹、渐隐及金属撞击橙色火花。
- 删除程序烟团、连续环形云烟、灰色碎块、木屑、粉尘、水柱、水滴、泡沫和水面着色波纹；删除对应类、dust shader及未使用的旧 mist PNG。
- 橙色细丝冷却后不再变成灰色碎片；只在发光生命周期保留，通常0.9–1.5秒，撞击/入水加快渐隐。粒子池512上限，主粒子限384，保留最少粒子档与远距预算。
- 水中新增层只有透明压力前沿；移除找水面和延时喷溅任务。爆炸事件在折射结束即回收，不再等待13秒烟尘。
- 原Warium重复旧碎片/烟迹继续停用，不恢复之前已删除的坏效果。面包自身粒子与核爆不动。
- [独立预览](../previews/conventional-shockwave.html)同步为两层，时间轴0–3秒；网页不是游戏实机，静态墙替代游戏体素/船体，仅研究视觉。

## 研究证据与边界
- 输入：用户提供的 mianbao's modernwarfare-2.6.0-forge-1.20.1 (3).jar；24982027字节。
- SHA256：29c7aa81da4593d220fa2e0f1eca8bf4658fff35a8507af4aefef2e8d77b2363。
- ZIP资源索引、javap、Vineflower对所选效果类作静态分析，未运行或安装附件；提取素材和反编译文本仅在忽略目录 build/bread-v260-audit，不进入源码/GitHub。
- 已确认100个粒子JSON及类，扫描全包程序常量池得到160个直接引用点（含烟火/尾迹），共解析190个相关程序。完成[研究汇报](../previews/bread-explosion-audit.html)、100项参数与190项引用索引；逐帧确认三档普通火球的123张PNG完全相同。
- 游戏仍待验；不声称光影/MSAA或移动船实机已通过。MSAA目标沿用跳过折射的策略。

## 验证与交付
- 精简源码 b188f22a2e69：完整reobfJar含sealCores已通过，2分10秒；已核对无云环/puff类、dust shader/mist纹理和Work.class，三份封存数据齐全。
- 首包在构建期间新增预览截图，构建标识dirty=true；不作为最终候选。已从报告提交后的干净树重新打包，见下。
- [保留层0.20秒预览](../previews/shockwave-v4-020s.png)；浏览器已显示只剩折射和橙色破片。未执行自动化/实机测试，未覆盖游戏。

- 最终干净树包：`5a6cfd084ec4`，dirty=false，reobfJar+sealCores成功（1分49秒）。大小59842568，SHA256 `d0448011e9577275022fa3ac9c4e7722d1bb761cf7c2e16ff577261c1b6ddc72`。
- 候选：`D:/5-shockwave/build/release-candidates/shockwave-v4-5a6cfd08/early-warning-1.0.0.jar`，同目录manifest。确认被删类/资源均不在jar、f/r/p.dat齐全、无Work.class；未部署。
