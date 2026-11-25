# 台架B · 合成头 efc4d81d9（代码 7ff7764df）：§6.6 #3 回退逐条

证据等级：**整机台架已验**（无光影、DH 开、RD8 正午、llvmpipe）。jar `feat/farmesh-unified-composite@efc4d81d9`，BENCHKEY，SHA-256 `63a2f5eb…8c6eec`。meshComposite=true；网格热 1215/1215/1215；options `glDebugVerbosity:1`。脚本 `tools/ai/fullbench-b/fallbacks.sh`。

## #3 回退逐条（`fallbacks/`）
两机位：water = 4848.5,100,-1356.5 朝北俯 17°（WATER-0 机位）；walls = 4848.5,300,-2200.5 朝南俯 30°（侧墙 S1 机位）。依次 `/radar_farmesh composite force none→off→fabulous→fbo→depth→shader→failed→none`，每条 10 s 后截图并取 status（`status-*.txt`，汇总 `summary.txt`）。

| force | status 原因（原文） | water 机位带/内侧亮度比（A 组带掩码） |
|---|---|---|
| none | composite | 1.265（见下"疑似回归"） |
| off | turned off (meshComposite) [forced off] | 1.569 |
| fabulous | Fabulous graphics without a translucent target [forced fabulous] | 1.633 |
| fbo | frame buffer not complete [forced fbo] | 1.587 |
| depth | the main depth texture not to be had [forced depth] | 1.580 |
| shader | the mesh's or the depth prime's shader not loaded [forced shader] | 1.569 |
| failed | a pass failed this frame (held legacy) [forced failed] | 1.579 |

- 每条强制都即时生效，status 明示原因与 `[forced …]`，"frames by way" 计数逐条累加；**全程 composite midframe failures 0**；way switches 有时间戳。
- 六个回退原因的画面与 `off`（旧路径）一致：water 机位带亮度比 1.569–1.633（旧路径 1.569）；与旧路径逐像素 |ΔL|>0.01 的像素占 2.3–8.5%（水面动画噪声量级；合成画面与旧路径差 9.1%）。walls 机位六条与旧路径差 4.0–7.9%，侧墙均不可见。
- GL 错误：本次运行日志中无 `OpenGL debug message` 行（glDebugVerbosity:1；未另外注入错误验证该开关在 llvmpipe 下是否会打出消息）。

## 疑似回归（待候选版确认）
- `fallbacks/water-force-none.png`（合成，最后一次 force none 之后）：近处海底小山在一块矩形区里被一层平面盖住，只有高出该平面的沙顶露出，边界为斜直线；同机位 00173fd90 合成开（`../2-water0/B-dh-on-composite-on/p17-diag0.png`）海山完整。放大对比：`seabed-covered-zoom.png`（上 efc4d81d9、下 00173fd90）。
- 未判定盖上去的是网格海床、网格水还是 DH；下一步在候选 73f7cd450 上用 diag6 + owner 叠层同机位复拍。
