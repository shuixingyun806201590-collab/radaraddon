# WX-VIS-3 独立子审：云影诊断

审查者：`/root/weather_vis3_independent/shadow_review`。生产候选 `9196133104d029709dae6e787163e1261a32d811`；冻结基线 `d9bae296ad9dbe427f21bc34760e2275e1f64f1d`。

**本范围通过，未发现需要返修的源码或证据问题。** 固定验收第5项的云影诊断已独立复跑，支持保留本轮未修改的阴影生产代码。雨珠、闪光门控、远端身份、合线和最终总体验收由主审另行核实；这里不签整项任务完成。

## 实际入口核查

- `CloudGroundShadowPlan.begin/complete` 以256m网格锚点开始冻结代，`complete` 只有第8层完成才更新front坐标并令ready有效。原有front正常换代不重设渐入起点。`CloudGroundShadow.prepare` 绑定 `TARGETS[1-front]`，`drawLayer` 在计划完整发布后才翻转front；不是边填边改当前被采样的纹理。
- `CumulusRenderer.updateGroundShadow` 只在第一层设置冻结的天气时间、相机、太阳和扰动uniform；后续层只恢复原noise/shape纹理绑定。正常composite通过 `CloudGroundShadow.bind` 读取完成代，水面repair另有重绑纹理入口。生产GLSL的 `cloudOverLitSurface` 通过背景透射实施0.70–1.00的表面衰减，未直接增亮云散射RGB。
- 现有失效规则真实存在：front超80tick、离中心超过6144m、太阳角变化过大、海平面或时间异常、夜间、停用和换世界等会撤销阴影。此时 `GroundShadowReady=0` 对最强阴影可将照明因子从约0.70恢复到1.00。这是已存在的保护路径，可能解释符合这些前提的亮度恢复；没有用户运行证据，不据此判定本次发生了这些条件。
- `CumulusRenderer.begin` 在shadow pass提前返回，并把 `!ShaderPipelineCompat.packInUse()` 纳入自定义天气接管条件；停用分支invalidate云影并suspend雨雷。本轮这些源字节未改。这里确认源码门控保留，没有运行BSL或验证用户安装版本的pack检测/曝光。

## 独立执行

执行现有诊断脚本，没有修改断言或生产源码。命令、输入指纹及本地与冻结副本对照见 `identity-and-commands.json`；远端GitHub候选身份由主审独立读取，不能以本地稀疏Git祖先替代。

| 检查 | 本次实跑结果 | 证据 |
| --- | --- | --- |
| 实际生产Plan，真实Temurin JDK17编译与运行 | 编译/运行均exit0；15条各90秒轨迹、69,930帧通过 | `schedule/results.json`、`compile.txt`、`run.txt` |
| 静止、160、1000m/s与10/15/30/60/144fps | warmup后ready丢失、半成品front变化、fade回退均0 | 同上 |
| 明确失效 | 传送6200m、时钟回退、超龄、夜间4项通过 | 同上 |
| 实际生产云影helper/cache GLSL | 11项通过；Mesa llvmpipe | `gpu-results.json` |
| 同内容完整纹理换代 | 32帧稳定、交换前后逐像素完全相同 | 同上 |
| 7层back与第8层发布 | 前7层保持旧front和旧照明，完成后才发布新阴影 | 同上 |
| 256m重锚点 | 18个相同世界接收点误差0 | 同上 |
| 边缘与初次渐入 | 513点每16m最大变化0.00439435；17级渐入单调变暗 | 同上 |

我亲读了 `ShadowScheduleProbe.java` 和 `probe_gpu.py`。Java诊断直接编译真实Plan，按真实帧/tick关系检查ready、完成代坐标和fade，不用替代调度器制造期望。GPU诊断编译真实 `ground_shadow.frag`、`ground_shadow.glsl`，使用受控atlas/density/depth输入；双缓存测试控制器是工具代码，和实际Java调度分开验证。重锚点测试将采样纹理的世界中心与相机相对接收点共同平移，比较同一世界位置，未把两个不同接收点误称相同。

9个相关生产文件及原GL支持脚本共10项，与冻结d9副本逐字相同；源指纹覆盖Plan、CloudGroundShadow、CumulusRenderer、云影/合成/密度/深度/顶点shader及原测试支持。没有删旧断言、改生产或以历史通过充当本轮结果。此子项未修生产，因此没有伪造“旧阴影必须失败”的反例；真正新增修复的旧源反例属于雨和闪光子项。

## 结论边界

上述证据只支持：本轮所测的正常缓存代发布、锚点移动、渐入和15条轨迹中没有复现额外短促变亮。它不穷尽真实天气变化、网络扰动、长停帧、异常资源/GL调用、用户GPU、BSL或所有时空位置，也没有测量FPS。

云影未修改的决定符合现有证据；保留显式失效可能恢复亮度的解释，不把“本次未复现”写成“用户所有云影问题已排除”。本范围不增加发行通过结论，完整构建/部署和实机状态沿主任务明确记录。
