# 固定远端生产候选复审

审查者：`targeting_independent_review`。本子审结论：**root 实现的死亡链通过**，没有剩余已确认的生产阻断。该结论绑定以下真实远端生产内容，不替代整卡、整包或实机验收。

- 分支：`fix/guard-retarget-20261213`
- 固定候选：`dbb8fde5d7f16c920feb76f6d62bedebaf95e2f5`
- 完整树：`cba6aa54f447c5fc2cdd0a3013db3c7a6f695d6d`
- 父提交：`4c7e4adc948e898a7966cb15cecd655bccbf0864`
- GitHub 固定 compare 的 merge-base：`9cb522697f991731edfbb631b792a9d679ee3e13`；ahead 3、behind 0。

## 内容与边界

从固定 SHA 重新读取 23 个本地已核验源/资源文件，全部 blob 一致；另外读取任务卡与 source-manifest。source-manifest 的 **42 项生产 blob** 与远端 compare 的 42 项 `src/` 改动全部一致，未发现删除文件。记录见 `evidence/frozen-readback.json`。

独审覆盖 root 的 `GroundGuardCasualties`、`GroundGuardLife`、Core 早期门、真实 pool Reset、CampaignBodies/CampaignGroundTanks 行政退出与死亡接入、LevelChunk critical-block hook、CBC 正伤害命中接入，以及对应 Mixin 注册。本人实现的 ERA、车尾胶边界、NativeDeath helper 和 AFTER gate 仅在这里核对远端内容；其生产独审由 root 负责，本报告不自审签署这些实现。

## 关键验收

| 要求 | 复审结果 | 固定候选位置 / 行为证据 |
| --- | --- | --- |
| HP0、AI 核心实击、N90M 炮座真实移除进入同一终止路径 | 完成 | `GroundGuardCasualties.java:87/97/107/186`；20 场景中的 HP0/core/mount 用例 |
| 先持久 latch、关驾驶/战斗、清零原生与附着网络血条，再拆塔与殉爆 | 完成 | `GroundGuardCasualties.java:186`；`GroundCoreBlockEntity.java:30`；重复回调与 failed debris 用例 |
| 存档恢复的死亡核心不复活、不重演殉爆 | 完成 | `GroundGuardCasualties.java:57`；N90M/Z90M saved wreck 用例 |
| 不把卸载、构建、回池、入库与行政拆卸当中弹 | 完成 | `eligible:161`；`CampaignBodies.isRetiring:46`；`CampaignGroundTanks.deleteHull:1231` 的 TEARDOWN 包住 disassemble 与 delete |
| 同一个物理 ship 被池复用后，旧死车计时器不能删除新车型 | 完成 | `GroundShipReset.java:22` → `GroundGuardCasualties.forget:146`；真实旧 Reset 反例仅此项失败 |
| 保护/取消/无伤害接触保持原语义 | 完成 | `GroundGuardCasualties.java:87/227`；no-damage/canceled/protected 用例 |
| 在原生 mount remove/disassemble 前取得仍存在的构件 | 完成（源码/实际 MC 字节码层面） | `MixinGuardCriticalBlocks.java:22` HEAD；`evidence/levelchunk-native-order.json` |
| 正伤害 CBC 接触与 campaign 判死不绕过原保护和行政门 | 完成 | `MixinPartialBlockDamageManager.java:158`；`CampaignGroundTanks.java:1348` |
| 静态状态清理、身份隔离与重入 | 完成 | `GroundGuardCasualties.java:146/238/263/268`；pool、world unload、重复 campaign 结算用例 |

## 独立执行的回归

除本人的 callback/helper 测试外，本审查者在固定 blob 一致的工作区首次独立运行了 root 的完整 casualty 行为测试，输出写入本目录，没有覆盖 root 的原证据：

```bash
python tools/ai/guard_casualty_20261213/check.py \
  --output tools/ai/guard_casualty_review_20261213/evidence/root-casualty-independent.json
python tools/ai/guard_casualty_20261213/check.py \
  --baseline-reset-ref a3f8d0dd0bd0a5e89c47ea0bc9c66727b361d3f3 \
  --output tools/ai/guard_casualty_review_20261213/evidence/root-reset-negative-independent.json
```

- 当前：**编译 0、运行 0，20 场景、154 断言通过**。
- 仅换原 Reset：**编译 0、运行 1，20 场景中仅“同 ship、无核心的新车型复用”失败**。旧 Reset 的 blob `db8f6ff27242d5235e89e373e19c1c11fcc610fd` 已从远端 9cb 单独回读，与本地 a3f8 的该文件一致；不是人工制造的编译失败。
- 本人新增 native callback/helper：12 场景、32 断言通过；删除 AFTER gate 的显式 mutation control 为 2 项预期行为失败。其性质和替身边界见 README。

## 结论适用范围

前期发现的跨包可见性、无伤害事件误判、池身份复用、原生双延时队列已逐项关闭，root 也核实并修正了对应生产位置。本次未发现新的阻断。

远端任务卡在候选提交中仍保留“施工中/冻结后填 SHA”的暂存文案；主审需要在最终文档提交中填入此候选、最终证据、独审与合并记录后才可关闭整卡。本报告没有替主审声称整包构建、ASM 实际织入、真实客户端外观、游戏伤害/物理性能或部署已完成。合并与最终 API/构建门继续由 root 记录；只要后续提交不改已冻结生产 blob，本子审结论继续适用。
