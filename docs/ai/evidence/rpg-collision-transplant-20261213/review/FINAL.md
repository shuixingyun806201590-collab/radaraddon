# PR17 RPG 碰撞修复补合 — 独立源码审查

## 结论

**通过，可将冻结的 11 个生产路径合入当前整合线。未发现剩余源码阻断。**

本结论针对 `work/` 的实际移植结果，不代表完整模组构建或游戏验收通过。完整 `reobfJar --offline` / `sealCores`、部署、真实 Minecraft/Forge/VS 区块遍历与动态船体测试仍为 **NOT_RUN / BLOCKED**，不能从本次边界回归推导为 PASS。

- 原修复：PR17，`a5286d78ca18ff6fd84f62cb51499e2355fc1c63`。
- 目标当前源：`integrate-sead-dead-20261210@ed9a201e6e3e0a3ff41f6fea7c6690ade97a9681`。
- 本地精确源基线：`1222aca39f392bb4bce5bbfebe25afe11b652b33`；29 份来源文件的 Git blob 独立计算一致。
- 本地候选：`693aa98`；这是用于验证的局部快照提交，完整远端提交及合并树由 root 发布后读回核对。
- 生产清单与冻结 SHA-256：`reviewed-source-sha256.json`。本轮只读审查生产代码，独立证据写入本目录。

## 实际差异与保留检查

独立从 PR17 原始补丁制作的安全三方补丁在全新临时 Git 仓库重建后，**11 / 11 文件与实施者结果相同**，差异只允许删除历史文件尾部空行。九个文件也与原 PR17 源逐字节一致（相同的 EOF 规范化后）。两个共享文件按当前版本增量移植：

1. `VsPhysics` 只插入原来的八行 `mountedShip` 外观方法，移除这八行后与当前整文件完全一致。现有 `seatedShip`、后续物理 API 及所有既有方法不变。
2. `WorldShipRayClip` 增加真实命中面接口并让旧 `clipOneShipVoxels` 委托新内部方法。独立逐方法核验 **24 个未改方法**完全一致，包括 `loadedChunk`、DDA、区段判断、船坞读取、坐标转换和片段裁剪。旧返回类型仍保留世界触点、船号与局部 BlockPos；新接口同时携带局部 Direction，不改旧调用的字段含义。
3. 当前 `BreadRpgTerminal`、两种 HE/HEAT 过程、`BreadRpgBlockBreak`、规则/枚举、`BlastWorldPoint`、`OwnShipGuard` 共 **9 份依赖**保持当前 Git blob。PR52 的消耗式防护面板入口、闪光、近/远爆炸声及 `BreadCombatEffects` 传输调用没有被旧文件覆盖。
4. 两份原 Java 断言源和 `run.py` 与原 PR17 字节一致，没有删除或放宽旧断言。测试边界仅补 `ParticleTypes.FLASH`、向既有记录世界转发的 `BreadCombatEffects` 和非原生面板样本的 `SingleUsePanel` 接口。后者返回 false 的范围在 README 明确，不冒充原生面板消耗或声光网络测试。

上述检查及输入哈希见 `source-preservation.json`，可用 `verify-transplant.py` 复验。

## 入口与语义审查

两个手持 RPG 实体在父箭移动前执行完整运动线段扫掠，并按世界空间距离比较世界块、船体真实体素与实体。VS 实体包围盒仅参与候选筛选，不能代替实际船体命中。Forge 的取消、跳过实体、停止及无伤停止分别处理；跳过实体后继续查同段后方墙体。命中只在真实触点一次定位并进入原终点；没有周期性位置钉住或把其他模组弹丸回拉的行为。

`BreadRpgFlight.isRocket` 严格限于两种手持 RPG 类型。共享 safety、箭拖拽和 `HullContactFuze` 的新增分支都使用该身份判断；非 RPG 继续执行原有分支，原默认保护未删改。RPG 的实际发射船在发射前固定，排除跨维度候选，精确座椅/船坞或脚下支撑证据才可形成平台归属；命中附近敌船不能反过来成为发射船。枪口检查覆盖实际较低出生路径，惯性只继承一次，不再沿挂架路径额外前移。

`RocketOps.impact` 保留入射速度并使用世界触点。完整当前终点仍保留一次门、原有本舰爆炸后备和原破坏预算；共享代码没有新增载具 HP 写入口。姿态校正仅修改角度和跨角度插值，不修改位置。既有 PR52 终点反馈继续沿原入口运行。

## 独立执行证据

审查者实际执行：

```bash
python tools/ai/rpg_collision_regression/run.py \
  --baseline-ref 1222aca39f392bb4bce5bbfebe25afe11b652b33 \
  --output /workspace/scratch/c18f53f938e7/pr17-audit/review/candidate.json
```

- 候选 **123 / 123 断言通过，0 失败**。
- 当前整合线旧代码 **3 / 3 原始缺陷复现**：两种 RPG 首 tick 穿近墙，实际十二格保护吞掉有效接触。
- 编译执行 15 个完整生产类，以及原样提取的 15 个指定生产方法；完整类与方法哈希再次对照实际候选/基线一致。
- `git diff --check 1222aca HEAD` 通过。审查期间 root 正补发布文档，未将这些文档路径视为生产源差异。

结果：`candidate.json`、`baseline.json`、`independent-run.log`。这份测试为明确 Minecraft/Forge/VS 边界替身环境；完整共享 safety 类、真正 DDA/区块加载、实际事件与 Mixin 挂接不在其覆盖内。Java 编译器使用 `-source 17 -target 17`，没有声称 Java 17 标准库 ABI 或完整 Forge/VS 编译通过。

## 发布后的待核事项

root 应把 11 份生产哈希与远端提交及合并后树读回比对，保留 N90M / Z90M 和其他会话已合更新。当前 PR17 部分与 N/Z 的 29 份生产路径没有重叠，原 N/Z 审查清单继续有效。完整构建与原机专用服/客户端的近墙、静止/旋转/运动船、座椅发射及 APS 联调仍按任务卡验收，不用本审查替代。
