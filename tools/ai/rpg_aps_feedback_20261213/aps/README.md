# APS 弹药外观与蓝图恢复

## 已确认的源码问题

基线：`integrate-sead-dead-20261210@ab8e07bf7db3ecbc24d4021ddbc3eb640ffa4494`。

`BreadApsBlockEntity.load` 正确恢复原有 `Items`、FE、冷却和朝向，但不再触发弹量外观同步。旧实现只从 `onLoad`、`setChanged` 或方块状态更改时同步；`syncLater` 使用的 `MinecraftServer.execute` 在服务端线程可能立即执行，不能代表下一个 tick。关闭的发射器没有 ticker，因而在先注册空 BE、后读取库存的蓝图粘贴顺序下，可以一直保留 `rounds=0` 模型。

上游 VMOD 1.20.1 的 [`SchematicActionsQueue.placeChunk`](https://github.com/SuperSpaceEye/VMod/blob/74a9d091d7f11d9a8cdbc23ce93e8ce60cb13926/common/src/main/kotlin/net/spaceeye/vmod/schematic/SchematicActionsQueue.kt) 确实先 `addAndRegisterBlockEntity`，再在延迟加载阶段调用 `be.load(tag)`。保存走 `saveWithFullMetadata`。这是上游对应行为的证据，用户实际安装 VMOD 的 jar 版本尚未核对。

## 修复及不变量

- NBT 读取后仅标记外观待更新；下一个真正的服务端 tick 按库存修复 `rounds`。
- 普通世界发射器与 Create 捕获发射器关闭时均能处理一次待更新状态。干净状态只检查布尔值，不查威胁、不扣 FE、不转冷却、不发送更新。
- `Items` 仍是弹药唯一来源，原存档格式、模型映射和网络格式不变。AI 虚拟弹外观仍由既有实时租约决定；保存或复制 AI 外观不会生成实际弹药。
- VMOD 主动关闭容器保存/加载，或蓝图原本没有库存 NBT 时，不从满弹模型推造弹药。
- 不改客户端 renderer；原 renderer 继续使用服务器修正后的方块状态。

## 可重跑验证

```bash
python tools/ai/rpg_aps_feedback_20261213/aps/check.py \
  --javac /path/to/jdk17/bin/javac --java /path/to/jdk17/bin/java \
  --baseline ab8e07bf7db3ecbc24d4021ddbc3eb640ffa4494
```

`b673103` 是本次隔离目录的已核对远端源码快照；在完整仓库可改用上述远端基线 SHA。

结果：8 个场景、198 条断言通过。未修改基线在相同延迟 NBT 顺序下因实际模型弹数错误失败。覆盖六种颜色/类型的部分装填，加载先后顺序，重复 NBT 载入，旧状态回写，客户端 NBT，关闭的移动结构，100 tick 稳定空转，替换 BE/FakeLevel，AI 保存标记恢复及库存不增殖。

测试执行完整生产 `BreadApsBlockEntity`、`BreadApsContraptionDevice`、`GroundTankAps`、租约和 `RadarFeBuffer`，发射器 ticker 从生产源码原样提取。MC/Forge 容器与 Create 绑定是显式替身边界，并非真实 VMOD 文件或游戏运行。特意使用真正的 `RadarFeBuffer.setStored`：它没有脏通知，旧 APS 台架中的同名替身曾错误地添加该回调，不能用于证明蓝图载入时序无问题。

证据在 `evidence/result.json`、`current.log`、`baseline.log` 和两个编译日志；该目录不包含运行生成的类文件。

原机仍需验证：给关闭的 APS 部分装填后 VMOD 保存/重放，确认状态栏弹数与模型一致；消耗一发后再次保存/重放；装配到 companion 后重复；退出重进。已有蓝图只要保留实际 `Items`，应可直接恢复；缺少库存的蓝图需要从有实际弹药的原车重新保存。
