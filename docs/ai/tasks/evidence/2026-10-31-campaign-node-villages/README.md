# CNV-1 验证证据

2026-10-31；基线 `integrate-20261014@bd547ad0`。参见[任务卡](../../2026-10-31-campaign-node-villages.md)。全部为离线验证，未运行Minecraft客户端/专服。日志仅去掉行尾空白以通过Git格式检查，未改结果。

- `final-runtime.log`：真实7个Village生产类配世界/API替身，实际9份建筑JSON、15布局、逐块断言及8项运行时变异。`tools/ai/test_campaign_villages.py` exit 0。
- `final-scars.log`：真实Scars三类的爆炸/维修/退役路径；生产exit 0，两个变异exit 1是预期被断言捕获。`tools/ai/test_campaign_village_scars.py`整体exit 0。
- `assets.json`：实际模板与1.20.1客户端方块状态定义核对、入口检查及SHA256；`reproducibility.json`记录生成器与真实Layout导出逐字节一致。
- `fast-results.json`与对应日志：四项回归exit 0；component_repair在基线与候选同样17过1失败。
- `retry-results.json`及road日志：完整道路生产435项、21变异通过。默认带预览首轮360秒超时，关闭预览后完整重跑382.1秒exit 0。
- `test_ground_nav.py.*.log`：候选/基线均59过1失败，唯一失败是p99耗时阈值；确定性、场景和变异通过。CPU有渲染/测试竞争，不能据此宣称实机性能通过。
- `additional-timeout.json`：额外地面战斗完整回归超时未完成，不记为通过。
- `compile.json`、`baseline-compile.log`、`candidate-compile.log`：同一JDK17、132项ForgeGradle临时类路径与变更入口；两边exit 1、176条依赖诊断，新增0，变更类0。不是完整Forge构建，不产部署jar。
- `source-hashes.json`：最终编译后生产源码摘要；提交前核对未变。

截图、视频、浏览器错误与材质回退统计在[演示目录](../../../../../art/campaign_nodes/README.md)。临时提取的Minecraft纹理、编译产物、原始视频帧不提交。
