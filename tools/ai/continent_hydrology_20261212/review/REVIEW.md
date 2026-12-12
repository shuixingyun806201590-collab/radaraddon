# 战区大陆 v3：独立源码与真实 Minecraft 密度审查

**最终源码结论：候选 `f2ee1da5dabf378201492af24b59bb29b91be18b` 通过本次源码审查与所列回归，可合线；整包构建和游戏实机验收待完成。未进行部署。**

远端基线是 `0ff48850d43c8dd5793fec512f799ece2b5016e8`。本机 `0e2627dffd325ac7b4332e876adeee1dc6950e81` 只用于物化该基线的稀疏源码，不能当作远端交付提交。本审查者未修改生产代码。

## 远端交付源码核对

候选分支为 `fix/continent-hydrology-v3-20261212`，仓库为 `shuixingyun806201590-collab/radaraddon`。从上述不可变提交逐个读取全部 23 份改动生产文件的 Git blob SHA，与本地文件完整字节重新计算的 Git blob SHA 比较，**23/23 完全相同，没有遗漏或不匹配**。此外，最终原生密度/水系批次记录的 24 份候选依赖源 SHA-256 与当前本地源码全部一致。逐文件大小、Git blob、SHA-256 和结论在 `remote-production-receipt.json`。

这项检查把本地审查证据绑定到实际推送的生产代码；它不替代完整 Forge 构建、整合包启动或游戏画面验收。文档与验证工具由主任务另行核对入库。

## 根因与修复审查

- **森林土墙：已证实旧算法可复现。** 自然地面 y65、叶片 y72，旧 `GapFill` 将中间六格空气复制成土/草。旧 `fillable` 接受任何非空气无流体方块；`WORLD_SURFACE_WG` 被当作自然地面。旧算法对五格露天坑写入零格。`GapFillFailureReview.java` 保留旧行为复现；它有意模拟旧的宽泛材料判据，不能当作候选的通过测试。
- **露天小洞：原入口关闭并不覆盖全部 cave 路径。** 私有 v2 final density 最外层仍有独立的 noodle `min`。v3 独立 recipe 去掉 cave 分支与 noodle，保留原样条、jaggedness、上下衰减及原生插值；仅 v3 引导内部去掉产生悬壳的三维项。真实山峰仍达到 y295。旧 v2 recipe/保存图按原版本读取。
- **结构顺序：已核实原生阶段。** `NOISE → SURFACE → CARVERS → FEATURES`；旧补水在 `FLUID_SPRINGS`，晚于地表结构。新水在 CARVERS 后、本区块进入 FEATURES 前落下；树木及村庄使用同一水体规划。
- **结构入口：审查中发现的阻断已修正。** 原生 `Structure.generate` 的高度参数是 `ChunkAccess`，不能判成 `WorldGenLevel`。当前 helper 从所用生成器的区域 density 中取得不可变 snapshot，并核对 seed/current/v3；遍历整座村庄的非道路建筑块范围。实际入口回归归 `../surface/` 套件。
- **接湖水墙：独立发现后闭环。** 单看河中心线未暴露问题；扩展到五个横向偏移后发现 seed12345 `(-11841,12718)` 湖面 y84 邻接 `(-11842,12718)` 河面 y91。生产修复将整段河道的实际宽度纳入接湖判定，并向上游平滑衔接；相同坐标现在均为 y84。前后反例均保存，没有删除断言。

## 验收证据

| 项目 | 本次实际证据 | 结论 |
|---|---|---|
| v2 保存图与噪声地形兼容 | 旧源码/候选独立 JVM；两个种子共 714 完整列、274,176 方块状态、107,100 密度值；每个种子 979,612 字节完全相同 | 通过；不把有意修正的旧补洞 feature 说成装饰结果逐位不变 |
| v3 地面下空腔 | 两种子 7,040 内陆/山地完整列；其中 6,847 陆地列，定向山地样本 4,096；y32 以上空腔零 | 通过该采样；无整包任意第三方 feature 的绝对保证 |
| 山形保留 | 真实地面最高 y295，未将二维山形压平 | 通过 |
| 区外原地形 | 原版、放大化、大型群系三个真实原配方，各种子 48 完整区外列；共 288 列、110,592 方块状态、30,240 密度值无差异；非 router 配置引用保持 | 通过；用户群岛包本身未提供，不能称其已实机验证 |
| 主干河宽深 | 490 横断面，9,275 实际原生河床/湖底列；最窄连续规划水道 111 格、最浅中心 25 格 | 通过 ≥100 / ≥20；实际补水方块由 surface 套件另验 |
| 河湖衔接 | 五横向偏移、278,710 邻接水面对；修复后最大差为 seed12345 3 格、seed42 2 格，未见 >4 格突变 | 通过；保留正常整数水位梯级 |
| 山间源头湖 | 每种子两个，实际周围包含 snowy_slopes/frozen_peaks/jagged_peaks；水位105–147，周峰最高209–287；20–29/32方向高于湖面10格以上 | 通过，确在山地区域而非平原标签 |
| 巨湖 | 每种子另三个；长轴约1.58–2.08 km，中央实际深44–64格；湖岸抽查无无意泄水邻列 | 通过这些种子与岸线样本 |
| 生成入口与材料保护 | 只读复核 mask 与旧 predicate 叠加、不污染 carved bits；未FEATURES本块早填；外部 Mixin 反射桥；旧补洞识别自然地面并保护树干/屋顶 | 源码未发现遗留确定阻断；surface 套件已通过 7,747 断言，另有五原生目标的 Mojmap/SRG 实际 Mixin 转换；转换不等于 handler 整合启动 |

完整数值和湖坐标在 `native-results.json`。`source-hashes.json` 保存每批被测生产源码的 SHA-256。无洞/区外批次通过后未重复扩大检查；后续接湖修复仅变动构图接入路径，已单独重新真实构图并重跑水系批次。最终水系生产源的哈希在 `phases.water.sources.candidate`。

## 可复现命令

需要合法取得的官方 Mojmap Minecraft 1.20.1 runtime、对应 libraries 与 JDK17。runtime 应含 `classpath.txt`、`jdk-home.txt`。本工具没有替代 Minecraft 噪声、含水层、插值、完整列或 registry codec。为脱离 Forge 单独解析真实 codec，仅临时开放该类型 registry，注册生产 `ContinentField` 后立即冻结；这不是 Forge 启动验证。

从真实远端基线建立一个独立只读 checkout，例如 `/tmp/continent-v2-baseline`，在候选仓库根目录执行：

```bash
python tools/ai/continent_hydrology_20261212/review/run_density_review.py --runtime /path/to/runtime --baseline-source /tmp/continent-v2-baseline --phase baseline
python tools/ai/continent_hydrology_20261212/review/run_density_review.py --runtime /path/to/runtime --phase legacy
python tools/ai/continent_hydrology_20261212/review/run_density_review.py --runtime /path/to/runtime --phase v3
python tools/ai/continent_hydrology_20261212/review/run_density_review.py --runtime /path/to/runtime --phase water --rebuild-guide
```

也可用 `--freeze-ref 0ff48850d43c8dd5793fec512f799ece2b5016e8 --phase baseline` 从具有该 Git 提交的本地 clone 取材。工具只把构建/guide/binary写入忽略的 `build/`，不加载或修改用户世界。

## 交付边界

本审查没有启动 Forge/C2ME 整合包、运行客户端画面、部署 jar、修改真实存档或测量帧率。三种真实原版噪声配方的列检查不等于用户破碎群岛包的整合验收。玩家看到的旧已生成地块不会被这里的测试或代码重写；旧 v2 保存图继续使用 v2 河湖几何，新 v3 世界使用新水系。运行包须在新建 v3 大陆确认村庄、树木、雪湖及自然水流画面；旧 v2 世界的未探索区域也不会自动切换为 v3。
