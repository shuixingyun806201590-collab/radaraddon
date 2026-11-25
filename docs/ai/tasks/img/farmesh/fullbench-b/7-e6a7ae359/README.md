# 台架B · e6a7ae359（合成头，含天空修正与 `composite yield`）

jar `feat/farmesh-unified-composite@e6a7ae359`，reobfJar+sealCores 成功，0 编译错误，SHA-256 `0802077d…04cf2ea2`，BENCHKEY 不可部署。无光影、DH 开、RD8、meshComposite=true。证据等级：整机台架已验（llvmpipe）。

## 到齐
冷启动（`arrival/`）：tp 后 14 s（首次取样）已 1215/1215/1215 全部 live。

## "暗平面"定性（`seabed/`，冷启动后直达 WATER-0 机位；`steps-montage.png`）
| 步 | 内容 | 结果 |
|---|---|---|
| 复现 | a0–a2 每 10 s diag0 | 暗平面出现（透视斜线 + 区块台阶边界），海山逐步露出 |
| ① | diag6（+owner） | 暗平面 = **网格海床（青）**；海草（原版）在其前面；owner 同处 = 原版水、**无原版海床** |
| ② | topbias 64 0.002 / bias 16 0.01 | 青区**不变** ⇒ 非高度偏置问题 |
| ④ | 20 s 后 | 仍在 |
| ⑤ | yield true / false | 画面一致（该处无原版地面可让） |
| 亮度 | 平面 vs 紧邻有海床真水（diag0） | 0.0403/0.0402 = 1.001；20 s 后 0.995；yield true 0.979、false 1.007 |

结论（整机台架、单机位）：这块平面是**原版海床缺失处（视线越过已加载边界才到海床的那片，即 WATER-0 的带）由网格海床补位**，不是盖住已有的原版地形；亮度与真水一致。它显得平、无细节、边界笔直，是因为冷启动时 DH 尚未在那里画出自己的海底；DH 海底在时（WATER-0 B 组、锁定版时间序列）由 DH 海底充当背景，不出现平面。
- efc4d81d9 上"海山被盖"那张在锁定版 b6a0f6dad 与 e6a7ae359 上未再见（海山在各步都完整）。
- status 原文 `seabed/status.txt`；`composite yield true` 的回复：`loaded yield on (pass G: the mesh gives way to vanilla's ground in the loaded square whatever its height)`。

## 回退逐条（`composite yield true`，`fallbacks-yield/`）
- 两机位 × none→off→fabulous→fbo→depth→shader→failed→none2：每条 status 明示原因 + `[forced …]`，**midframe failures 全程 0**；status 含 `loaded yield on`。
- 首末两次 none（`none-montage.png`）画面一致：海山完整；WATER-0 带处为网格海床补位（平、与真水同亮）；旧路径（off）同处为透出的网格水带 + 海草剪影。侧墙机位无墙。
