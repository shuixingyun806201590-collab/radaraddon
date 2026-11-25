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

## 动态 a/b（`composite yield true`，参考组，`dynamic-yield/`；脚本 `tools/ai/fullbench-b/dynamic.sh`）
- a1 tp 跳跃 30 次 × 50 m（约一帧一跳，llvmpipe 下≈33 m/s 等效，**不等价于连续飞行**），owner 叠层 + waterdiag 6 开：30 跳全部落地（`a1/chat.txt`），黑像素（max<12）每帧 0，owner 洋红每帧中位 1 px（最大 306）。
- a2 到新地点 12000,-6000 后固定机位每 3 s 截一张共 20 张：黑像素 0；"变化后又恢复"的闪烁像素每帧 0–5 个。
- b 下界往返 ×3、开关网格 ×5：status `releases` 0 → 3（往返后）→ 8（开关后），与操作次数一一对应；全程 composite midframe failures 0；本次日志 OpenGL debug message 0 条（options glDebugVerbosity:1）。到达各阶段 wanted=come=live（1119/1179/1215/1215）。
- **未覆盖**：进出世界（退出到标题再进）与窗口缩放，本脚本没做。

## 到齐顺序效应复核
- 00173fd90 在流程最后补跑一次：tp 后 95 s 全部 live（首次 121 s）⇒ 顺序/缓存效应约 26 s；锁定版 b6a0f6dad 15 s、e6a7ae359 14 s，改善远大于该效应。

## 回退逐条（默认 `composite yield false`，`fallbacks-default/`）与中止说明
- 冷启动（`arrival/arrival-e6a7ae359-2.txt`）tp 后 15 s 全部 live；两机位 × 8 次 force：16 次 status 全部 `composite midframe failures 0`，原因与 `[forced …]` 逐条明示。
- 用户经 AIRC 指示"停掉无关紧要的测试"，yield false 下的动态 a/b 在开头被中止（目录已删，无结论）；改为在 d28c87917 上只跑高速 a，合成开/关各一遍（见 `../8-d28c87917/`）。
