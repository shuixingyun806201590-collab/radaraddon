# SEAD R2: low-flight visual generation admission and munition prefetch drain

Executor: GPT-6; independent reviewer: pending; builder/deployer: Grok4.6 from integrate-* only.
Base: integrate-sead-dead-20261210@f5ca72cf26c341580d11b16a6ffe3b3c91f5d122
Branch: perf/sead-lowflight-gen-budget-r2-20261211
Owner: world/FlightVisualBudget.java (new), dh/DhPoiServer.java, dhground/DhGroundObjectServer.java, munition/terrain/AmmoBaseHeightService.java.
Technical-card index checked. Related TK-023 DH lifecycle/lease, TK-017 game bench, TK-002 munition collision.
See tools/ai/sead_optimization_20261211/r2/README.md for full constraints and A/B.

Goal: under real low-flight pressure, defer only mod-requested *optional FULL* visual preparations. No forced shutdown of C2ME/DH workers and no actual player, 20km AI, missile, VS physical terrain ticket changes. No data loss, no backlog leak or collision shortcuts.

Implementation: FlightVisualBudget concurrency min(configured,1) and maxMSPT min(configured,24) under FlightWorkPressure with staggered per-200-tick single-start recovery at original configured maxMSPT; both queues still tick lifecycle each frame. R2-only JVM override -Dradaraddon.lowFlightVisualAdmit=false. Ammo.walk normally drains at start/end; near the pending cap it also harvests completions, while urgent offer remains unchanged. No modifications to generator algorithms, visual representation, or protocol.

Acceptance: java17 isolated queue/permit/lease cases, old paths preserved when disabled, direct source diff checks, independent review, full Forge reobf/seal, same-world real Y200+PAC A/B Spark P99/MSPT and 20km invariants, city/base resume, unload and server shutdown. Any NOT_RUN must remain NOT_RUN. Do not merge/deploy as completed until real test.

- 本机会话按用户截图PR40构建指令接手：以现有三会话f5ca72cf2为基线正常合入f0aaf3eb；4生产文件与远端blob逐项一致，其他生产文件保持。本机原队列/策略夹具255+5项复跑通过（build/integration-r2-checks.log）；负责统一reobf/seal及海猴备份部署，实机A/B仍待验。

- 本机交付完成（2026-12-11 21:49）：源码be8eb4b731c4/clean已推GitHub；完整reobfJar --offline含compileJava与sealCores，2m5s通过，日志build/integration-r2-build.log。jar三封存dat/无Work.class及源码标识通过；SHA256 3781BFF31FB1A521DF606D1CFD85E1C430626D4C2EA9EC02C05297A963B29AAD。仅海猴mods已替换并回读一致，旧3B0C及新版保存D:/CodexBuilds/flight-stalls-1211/integrated-r2-20261211-214906。255正常/5回退专项通过；未做游戏A/B、专服未同步，不宣称FPS改善。未改正式配置/存档、未合并行HUD PR39；需后续实机按同场景对照计划确认。

- 本机统一合线回执：R1/PR39、R2/PR40、R3/PR41、R4/PR42均包含于b238b4e73e54；完整编译/reobf/seal通过，27CE2B18已部署海猴并备份3781。专项结果与实机未验边界见[统一交付卡](2026-12-11-flight-stalls.md)。
