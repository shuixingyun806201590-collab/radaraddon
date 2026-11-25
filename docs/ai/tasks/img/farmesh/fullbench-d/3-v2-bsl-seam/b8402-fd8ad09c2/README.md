# 台架D · 光影第一组（BSL 8.4.02.2）首帧：meshComposite=true 时光影下网格完全不画

**证据等级：整机台架已验（单帧，静止）。判据：../CRITERIA-v2.md（e6e966a8b）。**
- jar：feat/farmesh-unified-composite@fd8ad09c2（= 7be7d12be 代码，sha256 d8a84d31…84cd，台架密钥不可部署）；BSL v8.4.02.2（Modrinth 官方，sha256 a9498205…f39cbf61，shaderPack=BSL_v8.4.02.2.zip）；DH 2.4.5-b 装回；meshWithShaders="after"，meshShaderClouds="blend"。
- 机位 p1 3632.5,110,-363.5 yaw -90 pitch 15，正午 6000，晴。到齐：wanted 1119 = come 1119 = live 1119，holes 0。

| 态 | 网格纹理 colourTex alpha≥0.5 占比 | AfterPack 合成改动的像素 | AFTER_LEVEL 后 DEPTH_TEST |
|---|---|---|---|
| meshComposite=true | **0.000** | **0** | true |
| meshComposite=false（同 jar、同机位、同时刻，对照） | 0.669 | 51745 | true |

- 结论（读数）：在 BSL + after 下，meshComposite=true（光影路径走 prime）时**瓦片一个片元都没画进我方 FBO**，画面里没有网格（`noon-S.jpg` 远处只有 DH LOD 与包的天空/雾）；meshComposite=false 时正常（`noon-compfalse-S.jpg`）。status 同时显示 "with the shader pack: after its composite … depth scene+DH …, 146 frames"（AfterPack 每帧在跑）。原因未查（台架不判）。
- 因此本组 V2 交界、V7 覆层、外缘水面在 meshComposite=true 下**无从测量**：判据 v2 的 M（合成写入）为空集，V7 覆层按定义为"无覆层"（V/T 0.17%，ε 11）但无意义。
- 旁证：1fffc5006 的 DEPTH_TEST 修复生效（AFTER_LEVEL/last depthTest = true，原 f85da94a9 为 false）。
