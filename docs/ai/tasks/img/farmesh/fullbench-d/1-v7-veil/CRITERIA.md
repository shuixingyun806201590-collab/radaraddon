# 台架D · V7 蓝白纱：判据（取数前写死，取数后不改；如需修订另开 v2 并保留本文）

来源：统一深度合成卡 §6.5 五条假设。证据等级目标：整机台架已验。

## 取数（同一机位、同一时刻、同一 BSL 设置，只变一项）
- 状态 R0：BSL 开 + 网格关（`/radar_farmesh off`）——参考帧。R0' 为 R0 连拍第二帧（噪声底）。
- 状态 S：BSL 开 + 网格开 + meshWithShaders=after，meshShaderClouds = cover / horizon / blend 各一次。
- 状态 S-b：S(blend) 下用探针把 `DhGroundMeshAfterPack.broken=true`（AFTER_LEVEL 的瓦片与合成都不画，AFTER_WEATHER keepDepth 照做）。
- 状态 N：无光影 + 网格开（对照，应无纱）。
- 每帧探针 `stagemark veil` 导出：AFTER_WEATHER/last 主颜色+主深度；AFTER_LEVEL/first 主颜色（我方合成前）；AFTER_LEVEL/last 主颜色（我方合成后）、我方 colourTex（网格 RGBA 含 alpha）、sceneCopy、Iris DH 深度、picCopy；各纹理尺寸/格式；颜色/深度写掩码、Iris DepthColorStorage 锁态、glGetError。

## 定义
- 近处真实区块像素 T：AFTER_WEATHER 主深度 < 0.99999。
- 噪声底 ε：R0 与 R0' 的 AFTER_LEVEL/last 逐像素 max(|ΔR|,|ΔG|,|ΔB|) 在 T 上的 p99（8 位）。若 ε > 12 则先排查（BSL TAA 等），不出结论。
- 纱像素 V：T 中，S 的最终色（AFTER_LEVEL/last）与 R0 的差 > max(ε, 6)，且亮度增加并偏蓝白（S 的 B−R 与亮度都大于 R0）。|V| < 0.5%·|T| 记为「本机位未复现」，换机位；三个机位都未复现则 V7 记"整机台架未复现"并截图上报，不判假设。

## 五条假设的判定（对 S(blend)，cover/horizon 同算并列）
1. 合成 pass 改了该像素：V 中 AFTER_LEVEL/last 与 /first 差 > ε 的比例 ≥ 50% ⇒ **成立**；≤ 5% 且 V 在 /first 已存在（/first 与 R0 差 > ε 的比例 ≥ 90%）⇒ **不成立**；其间 ⇒ 部分，报比例。Clouds 三态下 |V| 相差 > 2 倍 ⇒ 附注 `mix(c,pic,cloud)` 参与。
2. AFTER_SKY 我方 draw 数：读码确认 afterPack 时 AFTER_SKY 早退 + 若 apitrace 可用则实数；=0 ⇒ **不成立**（台架B 已在海面帧测 0，本项在陆地帧复核）。
3. 写掩码：S 的 AFTER_LEVEL/last 与下一帧 AFTER_WEATHER/last 的颜色写掩码、深度写掩码、Iris 锁态与 R0 同位置完全一致，且 glGetError=0 ⇒ **不成立**；任一不同 ⇒ **成立（异常存在）**，再看 S-b 是否消纱定因果。
4. 尺寸：Scene(sceneCopy)、Mesh(colourTex)、主目标颜色/深度纹理宽高全相同 ⇒ **不成立**；任一不同 ⇒ **成立**。
5. 纱像素场景深度：V 中 sceneCopy ≥ 0.99999 的比例 ≥ 50% 且这些像素 colourTex.a ≥ 0.5 ⇒ **成立**；< 1% ⇒ **不成立**；其间报比例。
- 因果旁证：S-b 下 |V| ≤ 5% 的 S(blend) |V| ⇒ 纱来自 AFTER_LEVEL 的瓦片/合成；仍 ≥ 50% ⇒ 来自 AFTER_LEVEL 之外（keepDepth 或模组其他路径），五条之外另报。
- 全部假设不成立时如实写"五条均不成立"，并附 V 的空间分布、/first 是否已有纱、S-b 结果，不臆测根因。
