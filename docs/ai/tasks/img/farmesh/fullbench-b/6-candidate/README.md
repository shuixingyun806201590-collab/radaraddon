# 台架B · 候选版：编译、到齐时间、海床被盖复查

证据等级：整机台架已验（无光影、DH 开、RD8、llvmpipe ~1 fps，时间不可外推到真 GPU）。meshComposite=true。世界 fbb，同机位 4848.5,100,-1356.5 朝北俯 17°。

## 编译（reobfJar + sealCores，BENCHKEY 不可部署，0 编译错误）
| 提交 | SHA-256 |
|---|---|
| 73f7cd450 | 306ff26d…5d425320 |
| f85da94a9 | c36a2563…83cef8ca |
| 7b931e4bc | c95896b7…c0516083 |
| 786a14bbb | 620ab59d…ea9569e7 |
| b6a0f6dad（代码 = b33ddf1d9，`git diff b33ddf1d9 -- src` 为空） | 构建中，结果另报 |

## 到齐时间（`arrival/`，脚本 `tools/ai/fullbench-b/arrival.sh`）
每次重启客户端（单人档，内置服务端同时重启；meshDiskCacheMB=0 ⇒ 网格冷），进世界 10 s 后 tp 到机位，之后约每 27 s 取一次 status，记到 wanted=come=live 的时间。

| 版本 | 启动→进世界 | tp→全部 live |
|---|---|---|
| 00173fd90 | 160 s | 121 s |
| f85da94a9 | 155 s | 94 s |
| 73f7cd450 | 150 s | 68 s |
| 786a14bbb | 146 s | **41 s** |

- 补跑：00173fd90 最后一次 95 s（首次 121 s），b6a0f6dad 15 s，e6a7ae359 14 s。
- **注意顺序效应**：四次按表中顺序串行跑，时间随运行顺序单调下降；DH 数据库与区块文件、OS 页缓存越往后越热，可能混入差异。待锁定版跑完后补跑一次 00173fd90 检验。采样粒度约 27 s。
- 各版 status 全文 `arrival/status-*.txt`（00173fd90/f85da94a9/73f7cd450 无 put cost / come rate / flushes / arrival 段；786a14bbb 有 arrival 段：`0 coloured waiting … 0 frames by the render tick (no drawing stage reached)`）。

## 海床被盖复查——**更正与定性前描述**（见 `seabed-cover-versions.png`：00173fd90 合成 / 786a14bbb 默认 / 锁定 b6a0f6dad none / 锁定 off（旧路径）/ efc4d81d9 none 同机位裁图）
1. 旧路径里海草脊清楚、合成里看不见：旧路径脊背后是亮的网格水带（剪影对比），合成去掉带后背后是暗的 DH 海底，对比消失；00173fd90 合成开同样。**不是遮盖。**
2. **异常**：一块边界为透视斜直线、像整块网格瓦片足迹的暗平面盖在原版海底上——efc4d81d9 none（盖海山）、**锁定 b6a0f6dad 首、末两次 none 都有**（中央梯形，延续上方一条瓦片列的边）；786a14bbb 三张、00173fd90 B 组无；各回退原因（旧路径画面）下无。出现与否随状态变，层别未定（待时间序列 + diag6/owner）。

## （原）海床被盖复查（786a14bbb，`seabed-786a14bbb/`）——下段"未复现"的结论已由上段更正
efc4d81d9 上那张"近处海山被平面盖住"（`../5-composite-efc4d81d9/seabed-covered-zoom.png`）在 786a14bbb 上**未复现**：默认（diag0、diag6、diag6+owner）、`composite topface true`、`composite topbias 8 0.002` 三种设置下海山都完整可见，画面一致。
- efc4d81d9 那张拍于七条 force 循环之后最后一次 `force none`；锁定版的回退逐条把首、末两次 none 分开存图，以检验是否为"回退后恢复"的状态问题。
- status composite 段：`composite: composite; frames by way: composite=344; composite midframe failures 0`。

## 锁定版 b6a0f6dad 时间序列（`seabed-timeseries-b6a0f6dad/`）
- 从 12000,-6000 tp 回该机位，20 s 后起每约 69 s 一组（diag0 + diag6/owner），05:25:38–05:38:16 共 12 组：**暗平面一次都没出现**（`montage-diag0.png`）。
- 对照：出现那次是冷启动→进世界→直接 tp 到该机位后不久（回退逐条首末两次 none）。出现条件与进入路径/瓦片状态有关，待在 e6a7ae359 上按"冷启动直达"复现并做 ①–⑤。
