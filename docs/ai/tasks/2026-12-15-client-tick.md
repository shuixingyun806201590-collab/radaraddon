# 客户端更新与远景页筛选

Codex combat-client，修改远景物件缓存、选页、材质、飞行实体区块去重和可选计时。无启动器和 JVM 参数修改。采样解释见[经验](../../../工作经验/lessons/client-tick.md)。

- tools/ai/farmesh_cloud_regression/page_check.py 用 fastutil jar 作参数，提取当前生产筛选代码，固定种子，比较全扫描与新路径。768 次首选结果相同，覆盖查询 4×4 从 445568 到 39585，16×16 从 3922432 到 229996。含负坐标、等距、空组及不同覆盖率，并检查 CSV 宽度、峰值和清空。没有测整机 FPS。
- near_coverage_probe.py 237/237。另用临时 Java 模型桩对照 2f77bc94b，1000 组含染色、透明、缺面回退的输出一致，每材质模型调用 12 到 7。验证了未完成不标记、续作和重置。
- 代码 e0fffa4fd，合线 1dde1a595c07 完整 reobfJar --offline 和 sealCores 通过。最终使用包含该提交的更新整合产物 9a789a52f314，含 island_profile=2、limb_drive=14、craft_input=7。校验封装、ZIP、关键类和安装哈希。2026-12-15 05:50:57 海猴正常关闭，latest.log 第 8074 行所有维度已保存。备份 ~/.codex/releases/9a789a52f314/previous-dfc367bfe7b7.jar.bak。另两包和专服未部署。
- 实机待验。重启海猴，同路线穿过已有区块、新区块和密集实体，比较单次最长更新、分配和长帧。检查资源重载和视距变化时远景交接。当前不能承诺帧率倍数。
