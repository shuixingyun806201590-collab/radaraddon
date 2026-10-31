# R3 分散阵位、低工事与节点支路证据

基线：`feat/campaign-node-villages@8c7e9488`；实现提交`4075a3b9`。日志仅去除行尾空白，不隐藏失败；变异运行中的AssertionError是预期拒绝，完整测试进程退出码才是结果。

| 项目 | 证据与结果 |
|---|---|
| 生产几何 | `battery-layout-final.log`：762817检查、11变异通过；10005种子，主要阵位中心距42.544–58.830格 |
| 工事运行时 | `fortification-runtime-final.log`：真实生产工事/保存类和提取的真实创建、维修、朝向、选址入口配世界API替身；28299检查、8变异通过 |
| 院区回归 | `r3-compound-regression.log`：358319检查、12变异通过；legacy、迟到道路、拆改和移址保留 |
| Scars | `r3-scars-regression.log`：真实Scars恢复路径与2变异通过；变异进程exit1为预期 |
| 旧回归对照 | `regressions.json`与baseline/candidate对应日志：CIWS13、防空60、车辆77、夺取113、维度、Scars、ensure_backoff均通过；component_repair两边同为17通过/1既有静态格式断言失败 |
| 真实类路径 | `compile.json`、`baseline-compile.log`、`candidate-compile.log`、`compile_compare.py`：JDK17、132项真实ForgeGradle类路径；176/176既有依赖诊断，新增0，23个变更生产类诊断0；两边完整进程exit1，不是完整Forge构建成功。JSON记录生产源文件SHA-256，编译期间及后续核对未变 |
| 工作区 | `workspace-check.log`：exit0，根入口/交接/索引预算与链接通过 |

道路：`road-checks-final.log`/`road-results.json`为完整468检查、23/23变异、exit0；`road-runtime.log`为16检查＋3变异。`road-export.json`是实际规划输出，重复导出一致。

资产：`art-checks.json`记录28资源、8损坏反例、7导出重建一致；`preview-validation.json`记录15场景/54源哈希、144视频帧均无错误；`video-probe.json`确认H.264、1280×800、12秒。独立只读复核的发现与关闭依据见`review.md`，主会话Claude终审仍未做。

纯类和替身结果不代表游戏运行已验；真实射界、开盖、光照、区块加载、旧路翻新与spark性能仍待合线后的游戏验收。本轮不打包、不部署、不合整合线。

只读merge-tree：`4075a3b9`对`origin/integrate-20261014@7311abdd`无冲突，未执行实际合并。
