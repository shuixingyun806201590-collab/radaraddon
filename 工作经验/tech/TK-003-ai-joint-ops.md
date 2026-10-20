# TK-003 AI 联合作战设计（通用技术卡：指向手册）

- 状态：手册初版｜首次：2026-10-16｜耗时：策划 1 轮（三份读码报告）
- 关键词：AI 飞机 AI 驱逐舰 敌人脚本 工坊程序 prog 积木 B1 旧图 legacy_graph 船策略 pol 双机 僚机 反咬 饱和 齐射 鱼雷机 野鼬 SEAD DEAD 反辐射 布雷 水雷 精确制导 反舰 基准 radar_bench 蓝图入 jar
- 牵涉模块：`ai/`、`deadlystrike/`（含 `v2/`、`v2/blocks/`）、`bench/`、`arena/`、`strike/`、`torpedo/`、`minefield/`、`fleet/`
- 相关：[手册（书）](../../docs/ai/designs/ai-joint-ops/00-handbook.md)、[PL-006](../../docs/ai/plans/PL-006-joint-ops-20261016.md)、[PL-004](../../docs/ai/plans/PL-004-ai-strike-20261015.md)、[TK-001](TK-001-vs-shipyard-blast.md)

## 症状
设计敌人机/舰的会话反复在同一处返工：改了旧图航迹不变；给船挂 V2 脑没反应；以为积木脚本能跑；把水雷/反辐射挂架交给船脑结果乱放；用全知表做 SEAD 被阻断；没有基准数字说"更聪明了"。

## 根因
见手册 00 真相表（积木未接入；船无脚本；执行器不读机动参数；新武器无 AI 路径；协同只有预约）。

## 不变量（设计 AI 时不能破坏）
1. AI 对辐射源的认知只走玩家同款采样，不读全知表（边界约定）。
2. 武器与弹药以蓝图挂架事实为准，不依赖虚拟弹。
3. 鱼雷/反舰命中船体先经 `BlastWorldPoint.worldOrNull`（TK-001）。
4. 每型敌人交付必附改前改后 ≥10 轮基准 CSV 与 `msptP95` 差值。
5. 场景文件与蓝图都在 jar 内，改动必须重新构建并提交三样（`.nbt`、`index.txt`、`bundled.json`）。
6. 新脚本节点/块必须有 `test_ds_blocks.py` 用例，演示去掉它用例失败。

## 无效试法
见手册 07 §1。

## 回归保护
`tools/ai/test_ds_blocks.py`（积木语言）、`tools/ai/test_pl004_action_contract.py`（动作契约）、`tools/ai/test_bench.py`（场景解析）、`tools/ai/check_ai_sense_guard.py`（感知红线）、`tools/ai/test_jar_ai_blueprint.py`（蓝图入 jar）。

## 复发记录
（无）
