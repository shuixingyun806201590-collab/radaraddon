# 部署记录

交接页只链本文件。追加：`python tools/ai/workspace.py deploy-log --commit <SHA> --note "说明"`（推断提交须写明「推断」）。拷贝步骤见 `AGENTS_DEV_ENV.md`。

| 时间 | 目标 | 字节 | SHA256 | 协议 | 提交 | 注 |
|---|---|---|---|---|---|---|
| 2026-10-14 18:57:36 | 海猴 `大冒险海权论V2.3 海猴V1.0/mods/radar-standalone-1.5.5.jar` | 57774316 | `89C6A382E07BC1EA4C2FD74222871B1FBE131414DC500A91CC82FB825E0942DB` | 源码主 354 | 推断：非本会话产物（C2 曾写 `4402732F`，已被覆盖） | F3/日志加载运行待验 |
| 2026-10-14 18:57:36 | TAOV2 `TAOV2 Sea Power/mods/radar-standalone-1.5.5.jar` | 57774316 | 同上 | 源码主 354 | 同上 | 三包一致 |
| 2026-10-14 18:57:36 | 2.3c `2.3c/mods/radar-standalone-1.5.5.jar` | 57774316 | 同上 | 源码主 354 | 同上 | 三包一致 |
| 2026-10-14 | 专用服 | — | — | — | — | **未同步 / 未知** |
| 2026-10-14 20:13:22 | `大冒险海权论V2.3 海猴V1.0/mods/radar-standalone-1.5.5.jar` | 58021285 | `4CA7711CB0F5863A4B201F0B83B9BDF58AD31FDAD6C6E0E632F555FC27B3DBB9` | 353 | 推断：b5f7778（C10 代码树） | G5返修重记；提交源码协议353；F3/日志加载未做；专用服未同步 |
| 2026-10-14 20:13:22 | `TAOV2 Sea Power/mods/radar-standalone-1.5.5.jar` | 58021285 | `4CA7711CB0F5863A4B201F0B83B9BDF58AD31FDAD6C6E0E632F555FC27B3DBB9` | 353 | 推断：b5f7778（C10 代码树） | G5返修重记；提交源码协议353；F3/日志加载未做；专用服未同步 |
| 2026-10-14 20:13:22 | `2.3c/mods/radar-standalone-1.5.5.jar` | 58021285 | `4CA7711CB0F5863A4B201F0B83B9BDF58AD31FDAD6C6E0E632F555FC27B3DBB9` | 353 | 推断：b5f7778（C10 代码树） | G5返修重记；提交源码协议353；F3/日志加载未做；专用服未同步 |
| 2026-10-14 20:22 | 三包现状 | 58021285 | `4CA7711C…`（同上） | **353** | 推断：b5f7778 | **G4 已回退**：当前包不含 `dca0fef`/协议 354；海猴已验的 G4 修复被 353 覆盖。未合 G4、未重打 354。F3/专用服仍未做。 |
| 2026-10-15 17:11:51 | `大冒险海权论V2.3 海猴V1.0/mods/early-warning-1.0.0.jar` | 58218601 | `347A9C385678E682FAF78197631F86269C5ED237B5731D5FD23736CFB6BF6E05` | main=356 eo=4 munition=6 ext=1 rcws=1 dsAsset=7 dsFigurine=5 dsPolicy=11 bread=1 | d79d78ddb019af6ad353ccbbd32ab87800e50dea | EW-02 整合包 1.0.0；专用服未同步 |
| 2026-10-15 17:11:51 | `TAOV2 Sea Power/mods/early-warning-1.0.0.jar` | 58218601 | `347A9C385678E682FAF78197631F86269C5ED237B5731D5FD23736CFB6BF6E05` | main=356 eo=4 munition=6 ext=1 rcws=1 dsAsset=7 dsFigurine=5 dsPolicy=11 bread=1 | d79d78ddb019af6ad353ccbbd32ab87800e50dea | EW-02 整合包 1.0.0；专用服未同步 |
| 2026-10-15 17:11:51 | `2.3c/mods/early-warning-1.0.0.jar` | 58218601 | `347A9C385678E682FAF78197631F86269C5ED237B5731D5FD23736CFB6BF6E05` | main=356 eo=4 munition=6 ext=1 rcws=1 dsAsset=7 dsFigurine=5 dsPolicy=11 bread=1 | d79d78ddb019af6ad353ccbbd32ab87800e50dea | EW-02 整合包 1.0.0；专用服未同步 |
| 2026-10-16 01:48:28 | `大冒险海权论V2.3 海猴V1.0/mods/early-warning-1.0.0.jar` | 58513006 | `2B2DABAC702D01B8F8FB892799047CA58402E369AD7EBEB70EB87270CFE596C9` | main=356 eo=4 munition=6 ext=1 rcws=2 dsAsset=7 dsFigurine=5 dsPolicy=11 bread=1 | ac3b57a6a5c7 | 舰载弹现场返修：推进/出筒、全占位红石、底部放置、物品/透光/长钉碰撞/抛盖。用户既有覆盖授权；三包旧3ef9331已备份，覆盖前无游戏进程。fleet3，专用服未同步，实机待验。 |
| 2026-10-16 01:48:28 | `TAOV2 Sea Power/mods/early-warning-1.0.0.jar` | 58513006 | `2B2DABAC702D01B8F8FB892799047CA58402E369AD7EBEB70EB87270CFE596C9` | main=356 eo=4 munition=6 ext=1 rcws=2 dsAsset=7 dsFigurine=5 dsPolicy=11 bread=1 | ac3b57a6a5c7 | 舰载弹现场返修：推进/出筒、全占位红石、底部放置、物品/透光/长钉碰撞/抛盖。用户既有覆盖授权；三包旧3ef9331已备份，覆盖前无游戏进程。fleet3，专用服未同步，实机待验。 |
| 2026-10-16 01:48:28 | `2.3c/mods/early-warning-1.0.0.jar` | 58513006 | `2B2DABAC702D01B8F8FB892799047CA58402E369AD7EBEB70EB87270CFE596C9` | main=356 eo=4 munition=6 ext=1 rcws=2 dsAsset=7 dsFigurine=5 dsPolicy=11 bread=1 | ac3b57a6a5c7 | 舰载弹现场返修：推进/出筒、全占位红石、底部放置、物品/透光/长钉碰撞/抛盖。用户既有覆盖授权；三包旧3ef9331已备份，覆盖前无游戏进程。fleet3，专用服未同步，实机待验。 |
