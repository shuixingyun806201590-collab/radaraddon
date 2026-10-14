# 部署记录

交接页只链本文件。追加：`python tools/ai/workspace.py deploy-log --note "说明"`（推断提交须写明）。本轮未执行 `reobfJar`。

| 时间 | 目标 | 字节 | SHA256 | 协议 | 提交 | 注 |
|---|---|---|---|---|---|---|
| 2026-10-14 18:57:36 | 海猴 `大冒险海权论V2.3 海猴V1.0/mods/radar-standalone-1.5.5.jar` | 57774316 | `89C6A382E07BC1EA4C2FD74222871B1FBE131414DC500A91CC82FB825E0942DB` | 源码主 354 | 推断：非本会话产物（C2 曾写 `4402732F`，已被覆盖） | F3/日志加载运行待验 |
| 2026-10-14 18:57:36 | TAOV2 `TAOV2 Sea Power/mods/radar-standalone-1.5.5.jar` | 57774316 | 同上 | 源码主 354 | 同上 | 三包一致 |
| 2026-10-14 18:57:36 | 2.3c `2.3c/mods/radar-standalone-1.5.5.jar` | 57774316 | 同上 | 源码主 354 | 同上 | 三包一致 |
| 2026-10-14 | 专用服 | — | — | — | — | **未同步 / 未知** |
| 2026-10-14 19:46:32 | `大冒险海权论V2.3 海猴V1.0/mods/radar-standalone-1.5.5.jar` | 57776406 | `98707EBCD1C74690ABD4B43D35EC628BC98F6023633291B49D3E21AFBC094451` | 354 | 推断：不是 HEAD 78bab59 | 19:13 三包一致 98707EBC；日志无 protocol 行；未覆盖 |
| 2026-10-14 19:46:32 | `TAOV2 Sea Power/mods/radar-standalone-1.5.5.jar` | 57776406 | `98707EBCD1C74690ABD4B43D35EC628BC98F6023633291B49D3E21AFBC094451` | 354 | 推断：不是 HEAD 78bab59 | 19:13 三包一致 98707EBC；日志无 protocol 行；未覆盖 |
| 2026-10-14 19:46:32 | `2.3c/mods/radar-standalone-1.5.5.jar` | 57776406 | `98707EBCD1C74690ABD4B43D35EC628BC98F6023633291B49D3E21AFBC094451` | 354 | 推断：不是 HEAD 78bab59 | 19:13 三包一致 98707EBC；日志无 protocol 行；未覆盖 |
