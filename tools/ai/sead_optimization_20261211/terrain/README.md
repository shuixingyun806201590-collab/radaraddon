# 道路稀疏高度采样：独立验证与未通过的性能门

本目录记录一个候选的完整验证过程：让道路 `spacing >= 16` 的采样使用单个原生噪声插值格，细网格继续使用原有 16 方块缓冲；单格模式只驻留当前一个格。结果不能直接代表游戏帧时间。

**结论：正确性检查通过，但全区域接线未通过预先约定的稳定非退化门，最终改为保守分流。** 原版配方和区域内部的局部冷采样有改善；真实区域过渡带三对中有两对 CPU 更慢。最终仅在没有区域 table，或 table 已标记为深内陆且距离小于零的粗网格位置使用单格；所有有 table 的边缘、过渡带和外部保持原始完整列采样。该最终分流另通过 537 项针对性检查，未重新计时。本目录保留失败样本，不把分配量下降当作 CPU 或 FPS 改善。

## 证据版本

- 原仓库：`shuixingyun806201590-collab/radaraddon`。
- 冻结基线：`d71025fa33b8e36c80d8d76ea799eb35f2c8816a`。
- `baseline/` 保存两个原始生产源；`provenance.json` 固定 Git blob SHA，运行器验证后只重命名类以便在同一 JVM 中对照。
- 已测候选：`ContinentNativeColumns.java` SHA-256 `8aeb459c358acc4dc82645d95cd48017b850ad5345c442d72031bf12aa3b70f8`；`CampaignRoadNoise.java` SHA-256 `6305c627c34e1baef326aef5457e65dd0b0e48569b0c7255b5afa8526c154280`。
- 最终保守分流：sampler 哈希保持不变；`CampaignRoadNoise.java` SHA-256 `1509b7319fc0b21223de6db56b64d201b6f14fb30fabedbcfc79cab0081fa7ff`。其路径检查单独保存在 `final-gate-checks.txt` 与 `results.json.finalGate`。所有性能数字均来自上一个 `6305…` 版本相同的采样计算路径，未对增加 gate 后的整次调用重新计时。
- `measured-candidate.patch` 固定上述全区域候选相对基线的差异，供历史复核。不要将此补丁当作已经获准保留的生产改动。
- `results.json` 记录全部已测生产源的 SHA-256、初版候选哈希、每个原始样本和汇总。后续如果生产源码变动，应以这些哈希判断数字是否适用，不能把旧基准自动归到新源码。

## 方法和边界

测试运行真实 Minecraft 1.20.1 Mojmap 类与 JDK 17。`NoiseAccessorBridge.java` 只通过 ASM 给真实 `NoiseChunk` 加入生产代码所需的 `wrapped` getter 接口，没有替换噪声、含水层、插值或高度算法。基本 oracle 是实际 `NoiseBasedChunkGenerator.getBaseColumn` 的列，再按旧生产逻辑扫描 floor/surface。

`RoadEntryReview.java` 编译并执行完整的当前及冻结旧版 `CampaignRoadNoise`，通过其实际私有构造器输入独立的配方、种子、高度范围和不可变地形快照，再调用真实 `column(x,z,spacing)`。没有抽出被测方法重写成测试版本。只为不执行的 live-world capture 类提供会立即抛错的链接替身；任何测试意外进入这些入口都会失败。因此这里没有验证真实世界捕获过程、Forge/Mixin 整合启动或 SEAD 游戏运行。

区域测试使用仓库中的真实私有地形 JSON、真实 codec、`ContinentGuideBuilder`、`ContinentWorldOverlay`、`ContinentTransitionSampler` 和不可变 `TerrainWorldSnapshot`。区域性能对照的两侧拥有独立 sampler、settings、`RandomState`、原生缓冲和结果缓存，只共享不可变配方及快照；计时前断言过渡缓存为空、miss 为零。河流检查另用显式不可变 river guide fixture，以隔离验证既有水面/河岸修正规则；它不能代表完整生成世界的所有河流形状。

CPU 来自当前线程的 `ThreadMXBean.getCurrentThreadCpuTime()`，分配量来自 `com.sun.management.ThreadMXBean.getThreadAllocatedBytes()`；两者均只包含被计时调用线程。`CompilationMXBean.getTotalCompilationTime()` 的差值记录的是编译器累计墙钟时间，不是该线程 CPU，也不能从计时结果直接相减。部分样本仍有 JIT 活动，原始差值全部保留。

## 正确性结果

| 检查 | 断言数 | 结果与覆盖范围 |
|---|---:|---|
| `SingleCellReview --checks-only` | 1,252 | 7 种原生设置、负坐标/边界、裁剪/空高度、air/default-air、真实 air-but-solid、原 64 格 LRU/新 1 格驻留、乱序复访、线程隔离、原构造器语义 |
| `RoadEntryReview --checks-only` | 1,151 | 完整道路入口，spacing 32/16/8/2/0/-1，无提示入口，真实区域内/过渡/外侧，原河水修正，错误线程/失效快照拒绝及 scope 恢复 |
| `RoadEntryReview --air-only` | 41 | 实际注册的 air-but-solid block、旧成对扫描提前退出规则与单独 surface 查询的差异；新旧结果一致 |
| 实际道路性能批次的结果校验 | 27 | 各次前后 checksum 一致 |
| 区域性能批次的结果/隔离校验 | 681 | 严格区域权重、独立冷缓存和每次前后 checksum 一致 |
| 最终保守分流 `--gate-only` | 537 | 14 个真实区域位置的分流/结果、先内部后过渡不复用已有 sparse、null table、原 2/8/0 路径、错误线程/失效快照；历史内部坐标的 gate 覆盖 |

前五行针对 `6305…` 全区域候选；最后一行针对 `1509…` 最终分流。各次运行均在开始和结束比较生产源哈希，确认运行期间没有换源。这些断言不等于完整模组构建或游戏内验收。

最终分流的 14 点涵盖 flagged 内部、flagged 块边界、未 flagged 的内陆、`d=0` 与 `d=32` 的满权重边缘、严格过渡带，以及 flagged/未 flagged 外部。通过反射检查实际缓存字段和已创建原生缓冲数量：排除点既不新建 sparse，也不使用先前内陆调用留下的 sparse。原区域性能测试的 192 个计时内部点和 128 个暖机内部点都满足最终 gate；原版每轮 256 点的测试没有区域快照，同样落在保留路径。这里仅重新检查这些坐标的资格，没有重复性能测量。

## 性能结果：限定在被测调用

先进行 8 对实际道路入口暖机，再交替前后次序执行 32/8/2 格冷采样，各 5 对、每对各 256 点。测量包括冷点所需的真实原生采样工作。8/2 格保留原实现，数值波动不作为改善宣传。

| 配方/位置 | 粗网格冷采样点数/对数 | 新版更快对数 | 成对 CPU 降幅中位数 | CPU 降幅范围 | 分配降幅中位数 |
|---|---:|---:|---:|---:|---:|
| 原版 overworld | 256 / 5 | 5/5 | 12.17% | 5.92% 至 15.80% | 19.82% |
| 真实区域内部 | 64 / 3 | 3/3 | 11.52% | 8.51% 至 15.70% | 23.23% |
| 真实区域过渡带 | 64 / 3 | 1/3 | **-1.65%** | **-7.47%** 至 12.43% | 13.56% |

正数表示候选用时减少，负数表示候选更慢。区域批次各自先暖机 2 对，然后交替测量 3 对；每侧都是独立冷 sampler。过渡带三次 old → candidate CPU 分别为 `1104.887 → 1187.454 ms`、`1123.706 → 984.070 ms`、`999.078 → 1015.613 ms`。两侧每次真实过渡 sampler miss 都是 1,024，结果 checksum 相同，未让先测方替后测方预热缓存。

第一轮更早的 quick 候选仍保留 64 个单格对象：两次 CPU 方向不一致（约慢 17.96%、快 4.99%），虽然两次分配均少约 20.4%，没有判定成功。随后根据调用方已有 `RoadHeights` 结果 memo 的事实，修为只驻留当前格，再执行正式检查。此失败阶段保存在 `quick-review.txt` 与 `quick-source-hashes.json`。

`road-benchmark.txt` 也保留同一坐标重复命中的热样本。这些数字用于确认缓存命中工作，**不能当作预期游戏加速比**：正常道路上层 `RoadHeights` 已会缓存同一列，通常不会把这种重复调用送到这里。

未进行 SEAD 帧时间、FPS、TPS、真实整合包道路全图或 Forge/C2ME 并行环境测量。局部采样 CPU 和分配降低只支持局部结论。全区域版本触发退回条件后，最终 gate 保留已测的无区域/深内陆计算路径，并对其余粗网格回到原方法。最终接线有独立路径与正确性验证，没有新的端到端性能百分比。

## 复现

需要合法取得并已映射到 Mojmap 的 Minecraft 1.20.1 客户端 jar、对应依赖目录、JDK 17 和 ASM 9.x。仓库不附带游戏 jar 或编译产物。运行器默认使用本工作环境的只读 runtime，其他环境应设定下列变量：

```bash
export SEAD_TEST_RUNTIME=/absolute/path/to/minecraft-runtime
export SEAD_TEST_JDK=/absolute/path/to/jdk-17
export SEAD_TEST_ASM=/absolute/path/to/asm-9.4.jar
```

`SEAD_TEST_RUNTIME` 中需要 `client-mojmap-1.20.1.jar` 和 `libraries/`（递归查找 jar）。从仓库根目录运行：

```bash
python tools/ai/sead_optimization_20261211/terrain/run_review.py --checks-only
python tools/ai/sead_optimization_20261211/terrain/run_review.py --road --checks-only
python tools/ai/sead_optimization_20261211/terrain/run_review.py --road --air-only
python tools/ai/sead_optimization_20261211/terrain/run_review.py --road --gate-only
python tools/ai/sead_optimization_20261211/terrain/run_review.py --road --bench-only
python tools/ai/sead_optimization_20261211/terrain/run_review.py --road --region-bench
```

运行器会编译真实生产源、检查冻结基线的 blob SHA，并以 `-ea -Xverify:all -Xmx2g -XX:ActiveProcessorCount=2` 启动 JVM。编译内容只写入本目录下忽略的 `build/`，包括基线类重命名、fail-fast link fixtures、ASM getter bridge 和 `.class`。依赖于 Forge 整包的 capture 未执行。

前四条命令验证当前最终接线。后两条可产生新的性能结果，本轮最终分流后没有再次执行。如果要重现本目录的历史性能数字，请在独立 checkout 中保留本目录测试文件，将两个被测生产文件恢复到 `baseline/` 的对应原文，再应用 `measured-candidate.patch`，运行历史正确性或性能入口；`--gate-only` 专门针对最终分流，不能用于历史全区域候选。不要覆盖原结果。性能会受硬件、JDK、JIT 和系统负载影响，应检查全部成对样本、checksum、源码哈希及编译时间，而非只摘最快的一轮。

## 文件索引

| 文件 | 内容 |
|---|---|
| `results.json` | 机器可读全部轮次、暖机、初版失败、源码版本与结论边界 |
| `quick-review.txt` / `quick-source-hashes.json` | 64 格驻留初版，方向不稳的首轮证据 |
| `single-cell-checks.txt` | 原生单格正确性原始输出 |
| `road-checks.txt` / `road-air-check.txt` | 实际道路入口与 air-but-solid 原始输出 |
| `road-benchmark.txt` | 8 对暖机、全部 32/8/2 冷/热轮次、JIT 差值 |
| `region-benchmark.txt` | 独立区域 sampler 的暖机和内侧/过渡带全部轮次 |
| `final-gate-checks.txt` | 最终保守分流的 537 项路径/正确性检查，无新计时 |
| `baseline/` / `measured-candidate.patch` | 原始基线与被测候选的可复核版本 |
| `code-review.md` | 另一审查者的独立语义审查；其正确性判断不覆盖过渡带性能门 |

原始日志保留为可提交的 `.txt`，不包含游戏依赖或 `.class`。
