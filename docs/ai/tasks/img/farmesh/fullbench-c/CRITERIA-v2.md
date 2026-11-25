# 台架 C · 判据补充 v2（请求方 11-25 02:05–02:10 的口径到达后、任何取数拍图之前写死）

CRITERIA.md 原文不改；以下为补充与覆盖项，冲突处以本文件为准，并在结果里同时给出原口径数字（若可算）。

## ① dhprobe
- jar：`feat/farmesh-client-stutter-water@17ef5da93`（请求方指定，替代 unified-composite；dhprobe/DhGroundDhTerrain 与 00173fd90 相同）。
- dhground 配置：mesh=true，meshArt=true，meshArtLight=false，meshWithShaders=off，meshTruth=false，meshDiskCacheMB=0，meshCornerCurve=false，tilesPerSecond=200，threads=0，meshKm=64，meshCells=48，meshComposite=false；其余默认，结果附全文。原版 RD 8，无光影。
- 每地每态：先 `/radar_farmesh resetstats`，再 dhprobe 8、dhprobe 512，最后 `/radar_farmesh status` 贴 `water texels' depth not known` 段。
- 每次 dhprobe 立即重复一次（"首次与重复执行耗时"）。
- 记录 DH 是否在跑生成任务：数据库 FullData 行数在 probe 前后 60 s 的增量 + DH 线程 jstack（CRITERIA ① 的采样）。
- 一致率陆/水分开：命令只给合计；另在客户端以 F3 无法逐列取，故用数据库直接解码不可行时只报合计并注明。

## ② DH 开交界亮度表
- 原版雾：报 DistantHorizons.toml `enableVanillaFog` 实际值（用户配置 false）。
- 海上机位：4848.5, 100, -1356.5，朝北（yaw 180），俯 17°；F3 复核外缘水面 y 与海床 y。陆地机位：本 seed 附近平原/森林，h160，俯 30°，交界线横在画面中部（写明坐标、群系）。
- 时段：正午 6000、黄昏 12500、午夜 18000、雨、雷（AIRC 派单 5 个，水色会话要求的正午/午夜/雨为其子集）× 水/陆 × 两 jar（冻结 777191339+050a5c846 编译修复；after-freeze 测试开始时的头）。
- 度量（主口径，按水色会话）：每列 → 真区块侧交界内侧 24–40 px 中位数、网格侧交界外侧 0–8 px 中位数 → 各列比值 → 全部列取中位数。另报 CRITERIA.md 的合并像素中位数比（参考）。
- 水/陆像素：水 = HSV 色相 170°–260° 且饱和度 ≥0.20；陆 = 其余非天空像素。水机位只计水像素，陆机位只计陆像素；某列一侧有效像素 <4 个则该列不计。
- 水的"透出网格水面"浅色带（WATER-0，×1.58）：主口径照原样（24–40 px）报，并加报"带外"口径——真区块侧取交界内侧 24–40 px 再向内平移到几何预测带（边界距离×水深/(高出水面+水深)）之内侧；若画面放不下，另截已加载区内浅水（≤3 格）海岸一张并注明。
- 门槛：线性亮度比 0.9–1.1。另报群系、水深、两侧中位 sRGB。

## ③ 高空
- jar：`feat/farmesh-unified-composite@f85da94a9`（代码同 7ff7764df；efc4d81d9 只多文档）。meshCurvature=true，meshPlanetKm=300；meshComposite false/true 改 toml 后重进世界，status 合成段首项核对实际去向。
- 另贴 `/radar_farmesh status` 合成段一份（每帧去向、midframe failures、G/W CPU/GPU）。
- 观感（高空地平线是否变平）只作为台架描述，明确标"主观"，不替代审查者判断。
