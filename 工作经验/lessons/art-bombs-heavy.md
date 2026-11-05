# 整尺寸重航弹接入（ART-INT-2，11-05）

- owner：Claude ART-INT-2；卡：[ART-INT-2](../../docs/ai/tasks/2026-11-05-art-int2.md)；前篇 [art-bombs](art-bombs.md)。状态：离线测试过，编译/实机待验。
- 新增型号只追加 `KgBombType` 一项，注册、创造栏、渲染器都是循环生成的。满挂架用“空挂架 OBJ + 弹体 OBJ”合成双材质 Forge OBJ，各用原贴图，不拼图集；弹体按挂耳顶高差平移（看 `mount_interfaces.json`），不要按弹体中心对齐。重跑导入器后用 git diff 确认旧产物字节不变。
- 尺寸边界：紧凑舱里是 0.5 比例弹，整尺寸重弹装不进；`t.bay=false` 的型号不注册舱位，舱位也只收同型号。美术给的加大挂架（4×5×6）是另一个新多格方块，要用户另外定。
- 测试坑：`test_cluster_sub_ops` 依赖旧提交，浅克隆会报 `git show` 128，先 `git fetch --deepen=400 origin integrate-20261014`。
