# 台架D · 光影第一组（V2 + V7 覆层 + 外缘水面）：判据 v2（取数前写死；CRITERIA.md 保留不改）

起因：候选 b6a0f6dad 在 meshWithShaders=after 时 meshComposite=true 让光影路径也按场景/Iris DH 深度逐像素保留网格，
合成不再只写天空像素，CRITERIA.md 里"网格侧 M = colourTex.a≥0.5 且 scene 与 DH 都 ≥0.99999"不再等于合成实际写入的像素。

## 取数
- jar：feat/farmesh-unified-composite@b6a0f6dad（台架密钥）；BSL 先 8.4.02.2（Modrinth 官方，sha256 a9498205…f39cbf61），后 8.4（f57821c6…1548）；无用户光影设置。
- meshWithShaders="after"，meshComposite=true，meshShaderClouds="blend"（用户默认），其余用户原 toml + 迁移值；**DH 装回**（用户有 DH）。
- 机位 p1：3632.5,110,-363.5 yaw -90 pitch 15（近处丛林与海岸真实区块，远处网格）；另一张外缘水面机位 deep_ocean 4848.5,100,-1356.5 yaw 90 pitch 17。
- 五态：正午 6000；黄昏 12500；午夜 18000；雨 = 6000+`/weather rain`；雷 = 6000+`/weather thunder`。每态：网格开 S 一帧 + 网格关 R0 两帧（R0' 为噪声底），探针 `stagemark veil` 整帧导出 + 截图。
- 起始状态：status 里 wanted/come/live 与 holes 记录在案；未到齐也拍，但注明。

## 像素分类（每态 S 帧）
- 合成写入 M：AFTER_LEVEL/last 与 /first 主颜色逐像素不同（同一帧内，无动画噪声）。
- 光影侧 P：非 M，且 sceneCopy < 0.99999 或 Iris DH 深度 < 0.99999。
- 条带 M8 / P8、指标（亮度均值、HSV 饱和度均值、两侧均值色色相差）、全帧 + 左/中/右三分、样本不足（<200 px）规则：同 CRITERIA.md。
- 判定线同 CRITERIA.md：亮度比 0.9–1.1、色相差 ≤10°、饱和度比 0.85–1.15，全帧与三分组均过才算该态过线；肉眼"不成线"交审查者。

## V7 覆层（每态）
- 同 1-v7-veil/CRITERIA.md 的 T、ε、V 定义（S 对 R0）；另报 M∩T（合成写在近处真实区块上的像素数及占 T 比）。
- 判定：V/T < 0.5% 且 M∩T 的像素与 R0 差 ≤ ε 的占比 ≥ 99% ⇒ 本态"无额外覆层"；否则报"有覆层"并给 mask 图与位置。ε > 12 时只报数不判。

## 外缘水面
- deep_ocean 机位正午与黄昏各 S/R0 截图，只陈述观感与 M、P 占比，不判过线（光影包接管水、海床插不到包的水下为已知限制）。
