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
| 2026-10-16 23:57:56 | `大冒险海权论V2.3 海猴V1.0/mods/early-warning-1.0.0.jar` | 59309227 | `882EDD211ABEE42CCCB703FBF24ED84E197E1B888A3ABFD4BF9E58EB4114C1EF` | main=357 eo=5 munition=7 ext=2 rcws=3 fleet=10 | `22fbfbedc047` | J0–J3；obf=off；覆盖时海猴仍在跑，须全退再进；专用服未同步；运行待验 |
| 2026-10-16 23:57:56 | `TAOV2 Sea Power/mods/early-warning-1.0.0.jar` | 59309227 | `882EDD211ABEE42CCCB703FBF24ED84E197E1B888A3ABFD4BF9E58EB4114C1EF` | 同上 | `22fbfbedc047` | 三包一致 |
| 2026-10-16 23:57:56 | `2.3c/mods/early-warning-1.0.0.jar` | 59309227 | `882EDD211ABEE42CCCB703FBF24ED84E197E1B888A3ABFD4BF9E58EB4114C1EF` | 同上 | `22fbfbedc047` | 三包一致 |
| 2026-10-17 04:04:59 | `大冒险海权论V2.3 海猴V1.0/mods/early-warning-1.0.0.jar` | 59334884 | `3934A421041707B450AF37908D8C4EEE5BF4290ABC190EDE8B10C00032CD4208` | main=357 eo=5 munition=7 ext=2 rcws=3 fleet=11 | `ff42cfdbb8d9` | Claude 舰炮/J1 + GPT 水雷定深；obf=off；覆盖时海猴仍在跑，须全退再进；专用服未同步；运行待验 |
| 2026-10-17 04:04:59 | `TAOV2 Sea Power/mods/early-warning-1.0.0.jar` | 59334884 | `3934A421041707B450AF37908D8C4EEE5BF4290ABC190EDE8B10C00032CD4208` | 同上 | `ff42cfdbb8d9` | 三包一致 |
| 2026-10-17 04:04:59 | `2.3c/mods/early-warning-1.0.0.jar` | 59334884 | `3934A421041707B450AF37908D8C4EEE5BF4290ABC190EDE8B10C00032CD4208` | 同上 | `ff42cfdbb8d9` | 三包一致 |
| 2026-10-17 04:41:13 | `大冒险海权论V2.3 海猴V1.0/mods/early-warning-1.0.0.jar` | 59355774 | `2D9DF19F884C185E1E6E805C04C65834C5AA8A3C6D69BBACB7185D5AB4474721` | main=357 eo=5 munition=7 ext=2 rcws=3 fleet=11 | `542d17cd6b3e` | J7/J8/J5/J2；obf=off fingerprint=c1cd4be4；覆盖 `.ff42cfdb.bak`；无 java 进程；须全退再进；专用服未同步；运行待验 |
| 2026-10-17 04:41:13 | `TAOV2 Sea Power/mods/early-warning-1.0.0.jar` | 59355774 | `2D9DF19F884C185E1E6E805C04C65834C5AA8A3C6D69BBACB7185D5AB4474721` | 同上 | `542d17cd6b3e` | 三包一致 |
| 2026-10-17 04:41:13 | `2.3c/mods/early-warning-1.0.0.jar` | 59355774 | `2D9DF19F884C185E1E6E805C04C65834C5AA8A3C6D69BBACB7185D5AB4474721` | 同上 | `542d17cd6b3e` | 三包一致 |
| 2026-10-17 05:17:41 | `大冒险海权论V2.3 海猴V1.0/mods/early-warning-1.0.0.jar` | 59359236 | `25705A9B486DFD14377D5404ECAAB7741F24AA66D13F2492D5FF0180FE046BD6` | main=357 eo=5 munition=7 ext=2 rcws=3 fleet=11 | `1112a9fa04c9` | J 审查修；obf=off fingerprint=c1cd4be4；覆盖 `.542d17cd.bak`；无 java 进程；须全退再进；专用服未同步；运行待验 |
| 2026-10-17 05:17:41 | `TAOV2 Sea Power/mods/early-warning-1.0.0.jar` | 59359236 | `25705A9B486DFD14377D5404ECAAB7741F24AA66D13F2492D5FF0180FE046BD6` | 同上 | `1112a9fa04c9` | 三包一致 |
| 2026-10-17 05:17:41 | `2.3c/mods/early-warning-1.0.0.jar` | 59359236 | `25705A9B486DFD14377D5404ECAAB7741F24AA66D13F2492D5FF0180FE046BD6` | 同上 | `1112a9fa04c9` | 三包一致 |
| 2026-10-18 09:50:37 | `大冒险海权论V2.3 海猴V1.0/mods/early-warning-1.0.0.jar` | 60180735 | `955F6A7EA2FC56399BD6269E1DB7D2E899E148F7DD85D8ECD0C18E3242753225` | main=359 eo=5 munition=8 ext=2 rcws=3 dsAsset=7 dsFigurine=5 dsPolicy=11 bread=1 | `79c1a4141937` | 整合线整包（ACM R2/R3、PBK/爱国者阵面、ECS 控制台与交战簿、冲击波 V4）；sealed dirty=false；备份 `.9A2CB84D.bak` 60386393；无 java；无 TAOV2/2.3c；专服未记路径故未同步；须全退再进；画面运行待验 |
