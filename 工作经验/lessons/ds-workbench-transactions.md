# 工坊保存：重试、CAS与完整资产提交

检索词：DsBlueprintService / requestId / 旧草稿覆盖 / hullHash / catalog / 半资产。

适用：2026-10-13工坊V2源码。纯Java及故障注入已验，游戏未验。

## 已确认根因

1. 保存时重读最新revision并用作expectedRevision，会允许旧草稿覆盖别人的新内容；请求重放若先分配新revision，同一请求也会被误判不同payload。
2. 请求记录只存hash再返回current，会把旧请求回放成新版本。原结果必须与该次提交绑定。
3. 先发布manifest再写hull，船体写失败就会留下新hash配旧内容；简单地“写了hull.bin”不能证明完整保存。

## 修复及证据

会话保留编辑基线；用稳定原始payload查持久重试结果；revision、原请求结果、最新指针放在同一目录快照原子提交。船体先写不可变hash blob，最后发布目录；禁止原子移动失败时静默降级。

`docs/ai/reviews/ds-ai-workbench-v2/gpt-round2.py`中的3条重试/CAS及船体写失败反例转绿。`tools/ai/test_ds_workbench_repair.py`另验证目录提交失败后旧版本/旧请求仍可读和失败请求可重试。首次投弹反例也保留在二轮脚本。

重要限制：这些用例不证明断电下的文件系统耐久性，也不等于整个资产依赖包/实机生成已经完成。原报告及本轮变更见 [修复记录](../../docs/ai/reviews/ds-ai-workbench-v2/gpt-fix-2026-10-13.md)。
