# 大陆离线采样 / Integrated API 空指针

- 执行/构建负责人：本会话 Codex；独立审查：review_pac。
- 源码基线：integrate-sead-dead-20261210 @ 63e5c8a0f；游戏源码 0f126c65824e，已装包 416042EC。
- 范围：ContinentNoiseChunk、专用零结构密度类型、对应源码清单/专项。保留 PAC 流程和测试指令。
- 验收：离线采样不构造真实 Beardifier；原版/放大化高度及并发结果一致；完整 reobf/seal，备份部署海猴。整合包实机复测单列。

## 证据
- 用户粘贴日志附件 52a13cfc-f888-445d-8113-0ddfde1ee65c；先 workspace.py log 分组。海猴 logs/latest.log 2026-12-10 21:51–21:55；日志已分组。
- 16033 首次大陆采样空指针；16254–17359 DH 世界生成重复失败；17494–18027 区块保存失败；21567 停服异常均为同一 EnhancedBeardifierData.getEnhancedRigidIterator() null。
- ContinentNoiseChunk 直接 new Beardifier(empty iterators)。实际 integrated_api-1.5.3+1.20.1-forge.jar javap：BeardifierMixin 的两个新增迭代器仅经 forStructuresInChunk 注入初始化，compute 注入无条件调用 EnhancedBeardifierHelper；直接构造绕过初始化。
- 原版 NoiseBasedChunkGenerator 的独立高度查询使用零贡献 BeardifierMarker；本次使用相同数学语义的无状态 BeardifierOrMarker 实现，避免真实结构对象和外部依赖。正常区块结构地形适配未改变。
- 另有 21466 矿物生成 BulkSectionAccess.close / PalettedContainer 多线程错误；当前无第二写入线程证据，不能归为同一根因。未改 C2ME/存档/线程配置。
- 16000 FarMesh DH public cache close() API 警告属于另一兼容性问题，非本空指针；留后续。

## 验证与交付
- `continentStructureChecks` 40 项通过，日志 build/continent-structure-checks.log；实际 MC 噪声对照及 4 线程结果。
- 旧实现反例已在危险 Beardifier 类型断言处预期失败（build/continent-before-checks.log）。首次运行 Gradle -P 路径未引用导致 PowerShell 把 .java 拆成任务，已引用修正；不是源码失败。
- diff --check 通过；workspace.py check 仍报既有交接/其他经验文件超预算，未改他人归档；本次新增经验未超预算。
- 完整 reobf/seal 与独立审查待完成；整合包运行待验，不把原版真实采样专项当作完整模组环境验证。

## 部署基线核对与合线
- 替换前发现海猴实际已是 E153149D（build identity unknown/dirty），与 D:/CodexBuilds/radar-claude-1202/build/libs/early-warning-0.1.7.0.jar 完全相同；对应工作树干净，HEAD 013489afb，已含 PR31 DH 原生与 PR32 天气，却不含 PAC cycle。此前 416042EC 已被另一轮组包替换。
- 为保留现有功能，将 013489afb 合入本分支；仅 CampaignRuntime 卸载附近冲突，保留 VillageFarWork.clear 和 preparePacTest 两者，交接同时保留最新 DH/天气条目与本轮条目。
- d6dd95869 已完整 reobf/seal 通过，但缺上述现装更新，明确不部署；合线后重新运行 PAC 与大陆专项并完整构建。
- review_pac 独立只读审查 d6dd95869 未见阻断，核对真实 MC 源码及 Integrated API 字节码；未运行游戏。
