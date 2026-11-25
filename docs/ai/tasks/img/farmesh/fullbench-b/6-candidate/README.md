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

- **注意顺序效应**：四次按表中顺序串行跑，时间随运行顺序单调下降；DH 数据库与区块文件、OS 页缓存越往后越热，可能混入差异。待锁定版跑完后补跑一次 00173fd90 检验。采样粒度约 27 s。
- 各版 status 全文 `arrival/status-*.txt`（00173fd90/f85da94a9/73f7cd450 无 put cost / come rate / flushes / arrival 段；786a14bbb 有 arrival 段：`0 coloured waiting … 0 frames by the render tick (no drawing stage reached)`）。

## 海床被盖复查（786a14bbb，`seabed-786a14bbb/`）
efc4d81d9 上那张"近处海山被平面盖住"（`../5-composite-efc4d81d9/seabed-covered-zoom.png`）在 786a14bbb 上**未复现**：默认（diag0、diag6、diag6+owner）、`composite topface true`、`composite topbias 8 0.002` 三种设置下海山都完整可见，画面一致。
- efc4d81d9 那张拍于七条 force 循环之后最后一次 `force none`；锁定版的回退逐条把首、末两次 none 分开存图，以检验是否为"回退后恢复"的状态问题。
- status composite 段：`composite: composite; frames by way: composite=344; composite midframe failures 0`。
