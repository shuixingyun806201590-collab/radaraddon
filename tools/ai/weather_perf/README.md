# WX-PERF-1：云影性能对照与撤回记录

**本轮没有接受生产性能改动。** 三维缓存、缓存提前结束和 Java 重复绑定清理均
已撤回；正式天气实现继续使用冻结基线。这里保存实验补丁、验证工具、完整原始
数据和决策依据。不能将这些实验数据写成游戏 FPS 提升或已安装的优化版本。

- 任务与固定验收：[任务卡](../../../docs/ai/tasks/2026-12-10-weather-shadow-performance.md)。
- 基线：`integrate-20261014@013489afba8ce2a3cdba4e2b4b80539472e3eecc`。
- 完整基线 tree：`a980a847ca423f424f4b46da928482759353bd71`。
- 软件 GL：llvmpipe / LLVM 19.1.7，固定 `LP_NUM_THREADS=4`，独占共享 GPU 锁。
- 保留 64×64×8、双 R16F 128 KiB、16 样本上限、每帧一层、4 tick 调度和完整换代。

## 结论

1. **3D 缓存撤回。** 在真实生产纹理下，缓存更新的同批配对中位耗时达到基线的
   2.36 倍（高太阳）和 1.70 倍（低太阳），两组均 0/6 更快。完整阶段相对
   cache-only 的优势也不稳定，无法证明切片 FBO/资源布局复杂度值得保留。
2. **cache-only 也撤回。** 它减少了缓存阶段工作；低太阳的缓存阶段 6/6 更快，
   配对中位比值 0.6431。但固定验收要求完整缓存加合成阶段有稳定收益，局部
   省时不能替代这个门槛。最终交错对照没有证明稳定的完整阶段收益。
3. **Java 绑定去重一并撤回。** 实际入口检查证明可以少一次 uniform 准备阶段
   绑定且保留每个 draw 的绑定，包括 far-water repair。但 GL 计时不包含这项
   Java 准备工作，没有单独的完整阶段性能证据；本轮不将它作为额外清理合入。

### 最终交错对照

每个高/低太阳场景各 6 轮，ABBA/BAAB 交替；每个小批 24 帧（完整 2 代），
同轮交错完整阶段与代码未改变的合成控制项，保留全部 96 个小批。表中比值是
**同轮候选/基线** 的中位数，低于 1 表示该轮候选耗时较小。

| 项目 | 高太阳 | 低太阳 |
|---|---:|---:|
| 完整阶段更快的轮次 | 3/6 | 5/6 |
| 完整阶段配对中位比值 | 0.993571 | 0.981754 |
| 未改合成控制项配对中位比值 | 1.007413 | 1.009776 |
| 控制项配对比值范围 | 0.981990–1.192771 | 1.000639–1.073834 |

高太阳没有稳定方向，较小的表面收益与控制项波动处于同一量级；一次约 19%
的非线性漂移也原样保留。未筛掉异常、未改误差门槛、未再追加有利场景。
这是“尚未证明稳定收益”，并非证明该算法在所有显卡上必然无效。

## 变体与质量边界

- [cache-only.patch](variants/cache-only.patch)：仅改变 ground_shadow.frag。
  顶层零步长精确返回透射 1；optical 达到 512 后返回 0 是有界近似。
  完整数学界限与原 shader 身份见 [cache/README.md](cache/README.md) 和
  [cache/identity.json](cache/identity.json)。
- [final-atlas-candidate.patch](variants/final-atlas-candidate.patch)：cache-only
  加 Java 准备阶段绑定去重，仍是二维 atlas；此方案同样未保留生产。
- [candidate-3d.patch](variants/candidate-3d.patch)：三维资源布局、三线性采样、
  两个缓存提前结束和绑定去重的完整生产实验。
- [3d-fixtures.patch](variants/3d-fixtures.patch)：三维实验对应的旧夹具适配。
  正式既有夹具已恢复原字节，未删除原断言来获得通过。

生产 GLSL 的受控质量对照通过预设门槛；随后使用正式纹理的 18 项质量对照也
通过：缓存最大误差 `2.74181366e-6`，最终 RGBA32 alpha 最大误差
`2.98023224e-7`，云 RGB 差异为 0。门槛分别是 `3e-6`、`2e-6` 和 0。
质量通过并不等于性能通过，也不能证明其他显卡的三线性精度。

## 证据索引

| 文件 | 用途与限制 |
|---|---|
| [real-resources-3d.json](evidence/real-resources-3d.json) | 正式纹理，高太阳，cache/composite/total 各全部 6 排列；含质量与生产源码 SHA256 |
| [real-resources-low-sun-3d.json](evidence/real-resources-low-sun-3d.json) | 同样条件的低太阳补测；没有替换高太阳结果 |
| [real-resources-atlas-abba.json](evidence/real-resources-atlas-abba.json) | 最终 ABBA/BAAB 全部 96 小批、真实 front 换代观测、配对统计、脚本及输入身份 |
| [quality-3d.json](evidence/quality-3d.json) | 282 项受控诊断：层间/边缘/高度、near/DH/legacy、天空/关闭/夜间与完整换代；并非游戏画面 |
| [timing-3d.json](evidence/timing-3d.json) | 最初三排列受控诊断历史；顺序未完全平衡，不能作为最终收益证据 |
| [java-owner-3d.json](evidence/java-owner-3d.json) | 实验 owner/plan/state/unpack 的 297 项检查，原 255 项语义保留 |
| [java-draw-bindings-3d.json](evidence/java-draw-bindings-3d.json) | 实验 owner 与实际 Cumulus draw/repair 方法的 26 项检查 |
| [java-cumulus-routes.json](evidence/java-cumulus-routes.json) | 既有真实 Cumulus 入口 32 项检查 |
| [java-draw-bindings-fixture-counter-error.json](evidence/java-draw-bindings-fixture-counter-error.json) | 首轮夹具把 guard 恢复计入 draw 绑定，失败原样保留；已纠正计数时点，不是生产 bug |
| [reference](reference/README.md) | 正式纹理、实际 WeatherNoise 导出、官方 MC/JDK/LWJGL 来源与校验 |
| [document-check.json](evidence/document-check.json) | 新增文档链接均有效；仓库总检查仍为 FAIL，区分原有预算与稀疏副本缺文件 |

最初两份受控诊断没有保存当时的精确 harness 快照，也没有记录 harness SHA；
它们保留生产 shader 身份和原始结果，但不伪称脚本版本可逐字节复现。
正式性能结论仅采用后三轮真实资源对照：高太阳脚本的精确快照是
[shadow_compare_high_sun.py](variants/shadow_compare_high_sun.py)，低太阳对应
[shadow_compare.py](gpu/shadow_compare.py)，最终交错对应
[drift_compare.py](gpu/drift_compare.py) 及其记录的依赖 SHA。

## 复现方法

需要完整 Git checkout、Linux EGL/OpenGL 和 NumPy。输入准备见
[reference/README.md](reference/README.md)。在独立树应用补丁，不能把本目录
的实验补丁误当成当前生产已启用代码。例如在完整仓库根目录：

```sh
WX_REPO="$(pwd)"
git worktree add --detach /tmp/wx-base 013489afba8ce2a3cdba4e2b4b80539472e3eecc
git worktree add --detach /tmp/wx-cache 013489afba8ce2a3cdba4e2b4b80539472e3eecc
git -C /tmp/wx-cache apply "$WX_REPO/tools/ai/weather_perf/variants/cache-only.patch"
```

按 reference 中的命令导出 `/tmp/weather-perf-inputs/weather-noise32.rgba32f`，
然后复现最后的交错对照（输出不是 FPS）：

```sh
LP_NUM_THREADS=4 flock /tmp/weather-perf-gpu.lock \
  python tools/ai/weather_perf/gpu/drift_compare.py \
  --baseline /tmp/wx-base/src/main/resources/assets/radaraddon/shaders/cloud \
  --candidate /tmp/wx-cache/src/main/resources/assets/radaraddon/shaders/cloud \
  --noise-rgba32f /tmp/weather-perf-inputs/weather-noise32.rgba32f \
  --shape-rgba8 /tmp/wx-base/src/main/resources/assets/radaraddon/clouds/shape128.rgba8 \
  --quality-evidence tools/ai/weather_perf/evidence/real-resources-3d.json \
  --report /tmp/weather-perf-inputs/repeated-abba.json
```

脚本会核对全部 shader 和真实输入 SHA、二维布局、两组除 cache frag 外字节
相同，并实际消费双缓冲 front。glFinish/readback 只属于实验工具；没有加入生产。
每项实际生成八层后发布，不用固定 atlas 或未被消费的后台纹理冒充完整反馈。

`java/draw_bindings.py` 验证的是应用相应实验补丁后的 owner/draw 边界，断言包含
去重后的绑定次数；不要直接对已撤回的正式树运行并把预期不匹配报成生产缺陷。
本轮 Java 检查明确记录真实 MC API 与夹具边界；它们不代表完整 Forge 运行。

## 发布边界

发布内容仅为文档、复现工具、实验补丁和证据。正式 src、配置、依赖和既有
验证夹具恢复基线，不重复运行与它们字节完全相同的已过检查。
上一轮完整 reobfJar/seal 尝试受离线 ForgeGradle 插件缓存缺失阻塞；本轮没有
变化后的完整构建输入，故不重复相同失败命令。无新发行 jar、无部署、无实机
BSL/听感/显卡 FPS 验收。后续候选仍需遵守完整阶段收益门槛。

仓库总检查实际运行并保留 [workspace-check.txt](evidence/workspace-check.txt)：
冻结基线交接文件已为 15031 字节，超过 10240 字节预算；本稀疏副本另缺原有
文档目标、AI-sense 检查脚本和 DH jar。234 条缺失链接均已出现在冻结基线，
本轮新增文档链接单独检查通过。总检查不记 PASS，也不为通过它删除其他 owner
的交接或修改共享检查规则。
