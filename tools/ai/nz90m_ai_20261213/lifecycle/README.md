# N90M / Z90M 出生与战役预算独立验证

审查者：`/root/aps_policy`。本目录验证的是 root 的 body / spawn / reset / campaign 改动，不是审查者本人实现的 APS 库存代码。

## 结论

所审范围未发现剩余源码阻断。当前生产版通过以下检查：

- **46 项 body 行为断言**：完整 `GroundBlueprint`、`GroundTankBuild`、`GroundTankSpawner`、`GroundShipReset`。读取实际生成的两种蓝图 NBT，确认启用武器后的 `kind` 与 WEST core 朝向；原生 Minecraft `BlockState` / `Direction.toYRot()` 执行真实 `localHeading()`。验证 N90M/Z90M 缺 TAOV 模板拒绝出生、不回退普通放块；只有 T72 可以补接参考炮塔；装配等待、失败、异常和 Z90M 缺武器站均正确结束并发出一次失败回调；成功与回池清理也覆盖。
- **42 项战役协调断言**：完整 `CampaignGuardAps`、`CampaignUnit`、`CampaignKind`。原生服务器 `getServer()` / `isSameThread()`、真实 Minecraft NBT；覆盖首次预算、同值不反复 dirty、只减不增、零发往返、未初始化核心、普通/死亡/退役/虚拟单位、错误线程/无效世界/空发射器拒绝、末尾观察与虚拟化前检查点。
- 独立重跑 `../campaign/check.py` 的 **43 项真实压缩 NBT 断言**；精确旧 `CampaignUnit` 在“同一单位耗尽后零发不能丢失”反例上失败。

审查中发现的时序窗口已经修正并复核：设备扫描先服务发射器、最后才将实际总余弹写回核心时，战役记录可能暂时保留旧值。现有 `GroundGuardDevices.defend` 在扫描结束协调一次预算，`CampaignGroundTanks.toVirtual` 和 `lost` 在释放实体前另调用 `CampaignGuardAps.capture`；42 项协调检查包含该场景，保存预算只能下降。

## 精确旧源码反例

`check_body.py` 使用完整旧类，分别运行五个相同场景，均在预期行为断言失败：启用武器后丢失 WEST 朝向、缺 TAOV 模板误回退、错误套用 T72 炮塔、缺少 guard 失败回调、回池缺少 guard 清理。失败回调反例特意将旧 T72 graft 条件排除，避免把 graft 多等一 tick 误作回调缺失。

旧类来自远端整合基线 `ed9a201e6e3e0a3ff41f6fea7c6690ade97a9681` 的精确字节本地快照 `4533d06`。旧 Git blob 与当前生产 SHA256 在 `evidence/body-result.json` 中；测试期间源码 hash 未变化。

## 重跑

```bash
python tools/ai/nz90m_ai_20261213/lifecycle/check_body.py --reference-command /path/to/rpg_aps_feedback_20261213/api/evidence/command.json
python tools/ai/nz90m_ai_20261213/lifecycle/check_reconcile.py --reference-command /path/to/rpg_aps_feedback_20261213/api/evidence/command.json
```

完整 Git 仓库可给第一条命令加 `--baseline ed9a201e6e3e0a3ff41f6fea7c6690ade97a9681`；本工作区默认 `4533d06`。运行仍需已核对的实际 Minecraft 1.20.1 jar、JDK 17 和对应依赖，路径从 reference command 获取。

## 验证边界

TAOV/VS 服务返回值、SavedData 的按船查找、core/APS 的外部观测和其他清理回调是明确的台架边界，见 `body_boundaries.py` 与 `check_reconcile.py`；没有修改、截取或重写被测四个 body 类和战役生产类的方法。body 使用原生服务器世界实例只作为身份，不调用其世界方法；协调检查只给原生 server thread 字段赋当前线程，以执行真实线程检查。该方法不构造运行中的 Minecraft 世界。

这些证据证明生产调用分支和持久数据处理，不代表真正 TAOV 装配、VS 物理、Create 生命周期、原生存档世界或整包 `reobfJar` / `sealCores` 已验收。实际 guard 攻击/设备与扣弹的联合闭环由其他独立检查覆盖。
