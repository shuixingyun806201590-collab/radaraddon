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

## 最终交付
- 游戏源码 e33c6b499208，clean；最终合线 `continentStructureChecks` 40 + `pacCycleChecks` 46 PASS，reobfJar/sealCores BUILD SUCCESSFUL 2m7s（build/continent-pac-integrated-release.log）。修复源码合线前后未变。
- review_pac 独立复核合线：卸载清理和 preparePacTest 同时保留；DH 静态准备不创建防空节点/战役单位，测试模式仍限制城市防空发射。未实际启动游戏，未重复全面审查 PR31/32。
- 封存 r/p/f 存在且 Work 明文类不在包中，包含 CampaignPacCycle 和 ContinentNoStructures；SHA256 9f8a42955c3e01dfe64e07ef4e4e53b24d0ffcdc417a1043c5d25bc01255af8a。
- 已确认无 MC 进程，再校验旧包仍为 E153149D，备份后替换海猴，回读 hash 一致。证据/旧包/新包：D:/CodexBuilds/releases/continent-pac-integrated-20261210-e33c6b499208。其他整合包/专服/存档/配置未修改。
- 协议 campaign=12、dh_ground=15；本次结构采样修复没有增加网络字段。
- 本地源码已提交；git push origin 因 GitHub 连接 300 秒超时失败，未声称已推送。
- 后续实机：进入同一大陆区域生成新块，测试 /campaign test pac，观察保存退出；Integrated API 空指针应不再由独立采样触发。PalettedContainer 矿物生成并发、其他模组日志不在本次实机已通过范围。
- 合线 diff --check 命中 PR31/32 既有测试原文末尾空白，保留原始证据；本轮自行修改内容 diff --check 无问题。workspace.py check 既有文档预算失败已如上记录。
