# R4 邻近建筑组验证证据

基线 `feat/campaign-node-villages@863a5c08`；执行本会话。资源、纯逻辑、生产入口配世界替身及真实Forge类路径差分分别记录，不等于游戏运行通过。最终提交号见任务卡。

| 文件 | 含义 |
|---|---|
| `layout.log` | javac执行真实纯布局：2595计划、67596旋转门路、13330452三宽路格、7/7变异；含旧v1/v2纯布局摘要一致 |
| `runtime-final.log` | 真实Villages入口/持久化配世界替身：280373检查、6/6变异，公共出口预检修复后终版；最大25206状态读取，非实机耗时 |
| `runtime-resource-hashes.json` | 最终运行时测试所用12款资源摘要 |
| `compatibility.log` | v1/v2原布局/旧档/同址改用途等358319检查、12变异；root终检恢复原统一35000读取门后重跑，最高28028，旧断言未放宽 |
| `fortifications.log`、`scars.log` | 工事28299检查+8变异、真实Scars路径+2变异；共享64预算与永久损毁 |
| `road-runtime.log` | 真实道路分类/施工配API替身：16检查、3变异；调度接线另含静态断言 |
| `resources.json`、`art-contract.json` | 40当前资源、17损坏反例、12新模块尺寸/门/造型；状态对照原版1.20.1客户端，非Forge注册表执行 |
| `reproducibility.json`、`historical-resource-hashes.json` | 新12JSON+catalog重建一致；原28当前+9legacy资源不变 |
| `compile.json`、两个`*-compile.log` | 真实JDK17、132项ForgeGradle类路径；基线/候选176/176既有依赖诊断，新增0，6个修改生产类0诊断；两边exit1，不是全量构建通过 |
| `prelock-preview-fixture.log` | 公共通道P2修复后，15个真实道路/缓坡fixture的建筑/基础/支路/锚点与预览导出完全一致 |
| `independent-review.md`、`review-hashes.json` | 独立只读复核结论及当时摘要；本轮P2已关闭，主会话Claude终审未做 |
| `review-p2-before.log`、`review-p2-after.log` | 原精确反例修复前后；后者故障断言预期失败，不作为测试通过 |
| `review-p2-regression.log`、`root-p2-check.log` | 改为正确预期后独立复验，root再核实同一反例：78875检查通过、箱子保留、共同换址/卸载/锁后稳定 |
| `preview-validation.json`、`preview-capture.log` | 最终15组合、10截图，87输入哈希一致；0浏览器错误/纹理回退/非有限矩阵/保护区地形差异 |
| `preview-input-audit.json` | 统一35000测试门收紧前后STUB逐字节相同、15实际布局几何相同；捕获已在终版实际重跑 |
| `video-repair-audit.json`、`video-repair.log` | 修复预览缺省角度导致的NaN后，PAC全景24帧重拍；其余120帧逐帧证明受改单位及12格阴影余量在视锥外，PNG字节保持。未假称整个视频重新录制 |
| `video-probe.json`、`final-manifest.json` | 终版H.264/1280×800/144帧/12秒、10截图与视频SHA256、最终测试输入摘要 |

道路规划、武器和战役战斗没有本轮改动。R3完整道路468项/23变异等证据仍在上一目录，不重复称成本轮运行；此前component_repair静态失败、ground_nav基线时延失败、ground_campaign超时仍未作为通过。

资源检查复现：`python tools/ai/check_campaign_node_resources.py --vanilla-jar <1.20.1-client.jar>`。运行时/Scars测试使用JDK17及本地Gradle缓存中的Gson/Brigadier/fastutil，或各脚本的classpath参数；道路runtime脚本还要求`javac`在PATH中。全部测试脚本位于`tools/ai/`，正式编译对照方法见任务卡第6段。

独立复核后的唯一测试变化是恢复原统一35000读取门，已重跑兼容；`review-hashes.json`保留审查当时摘要，最终测试摘要见`final-manifest.json`。编译生产哈希始终相同。`workspace.log`预算/链接exit0；`merge-check.json`对整合线7311abdd只读merge-tree无文本冲突，未实际合并或验证完整合并树。实现提交f85fc67f，文档收尾见分支HEAD。

预览读生产放置数据和同份资源，地形为示意；完整Forge封装、游戏内通行/新旧档/破坏保护及spark待验。只推功能分支，不合整合线、不部署。
