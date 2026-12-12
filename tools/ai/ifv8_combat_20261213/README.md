# IFV8 战斗接入：编译与行为证据

## 本轮结果

| 检查 | 实际结果 | 范围 |
|---|---|---|
| `GroundIfvFireGate` 生产类行为 | 665 项通过 | 连续 10 tick 确认、重复 tick、同 tick 重复发射、目标切换、失效后重获、遮挡、跳 tick、时间回退、每发前四项条件组合 |
| `GroundShipReset.pooled` 生产方法 | 3 项通过 | 无效船号不触发；有效船回池调用 IFV 清理；同船号再次回池仍清理 |
| `GroundRcwsGun.firePath/fireRayEnd/ceaseFire` 生产 helper | 22 项通过 | 真实 MC 类型与两份真实弹道 helper；已知 1 tick 数值验证母船速度、重力与原生 0.45 格生成偏移，最多 9 点，非法飞行时间拒绝，近目标仍检查原生最少 8 格，停火清除解 |
| 失败建造残骸禁战生命周期 | 30 项通过 | 执行真实 `GroundTankSpawner.tick`／`GroundIfvCombat.buildFinished/coreTick/forget/unloaded/stopped`；队列退出后继续禁战、驾驶保留、后加载核心补锁、成功解除、分世界隔离、回池／卸载／停止清索引；核心 NBT 方法形状验证旧缺键、true 往返和删除旧 true 键 |
| 旧基线回池反例 | 同一测试按预期失败 | 基线 `e4f9342d87fd1d3a80c00e2e7962908f58cfdc15` 的真实 `GroundShipReset` 被编译并执行，未调用 IFV 清理；不是搜索字符串或自造旧算法 |
| 17 个生产源联合 API 编译 | 通过，0 错误／0 警告 | JDK 17.0.21.1、真正 Minecraft 1.20.1 Mojmap、Forge 47.2.0 等依赖；包括全部 10 个 IFV 源、RCWS／回池／命令／生成队列接线、`GroundGunPort` 与真实两份弹道 helper |
| `GroundCoreBlockEntity` 独立编译尝试 | 环境缺口保留 | 官方 vanilla Mojmap 缺 Forge 注入的 `BlockEntity.onLoad/onChunkUnloaded` 与对应 `super`，共 4 个错误；没有替造 MC 类型让它变绿 |
| 完整 `reobfJar --offline` | 阻塞，未进入源码编译 | 无 Gradle 8.1.1 缓存，wrapper 下载报 `Network is unreachable`；见仓库 `logs/ifv8-reobf-offline.log` |

FireGate 测试的“创造／旁观／死亡／离线”等事件在这个纯 Java 测试里表现为调用方给出的 `valid=false`。它验证失效信号会清除开火资格，不单独证明 Minecraft 玩家状态被正确转换成该信号。实体、阵营与 provider 的独立政策行为测试由同轮 `tools/ai/ifv8_targets/` 提供。

## 边界

联合编译用了 **34 个显式项目签名 facade** 以及一个可选 `Nullable` 注解标记；Minecraft、Forge、Vec3、AABB、命令 API 与事件 API 均来自真实 jar。新增核心引用 facade 只声明 `setIfvCombatBlocked(boolean)`。`compile_facades.py` 完整列出所有替代边界；生成文件逐个 SHA256 在 `evidence/result.json`。这项编译证明修改后的生产源可针对这些真实 MC／Forge API 解析和生成字节码，**不证明完整项目、原生 VS／TAOV／CBC 运行或真实武器伤害已通过**。

回池测试执行真实生产 `GroundShipReset.pooled`，将其他项目清理器隔离为显式空实现，把 IFV 清理入口改为计数器。它证明该生产回池方法已经调用 IFV 清理接口；TAOV 是否正确触发既有外部 Mixin、回池中的真实世界资源释放和重生场景仍需整合包实测。

RCWS helper 测试执行未修改的 `GroundRcwsGun` 和真实 `GunPodBallistics`／`RcwsBallistics`。MC 自带 bootstrap 初始化注册表；测试使用真实 `ServerLevel` 的受控子类，用 `Unsafe.allocateInstance` 绕过原生服务器构造，仅提供“已加载、该位置返回测试武器站”两项状态。VS 船体查询、武器站及船体速度是显式项目边界 fixture，没有创建原生船或真实炮弹。断言采用已知原生 CBC 一 tick 数值，能发现漏加 0.45 格偏移、未继承侧向／竖向船速及未归一化炮口方向。内部测试分配 API 的编译警告如实保留在 `path-javac.log`；它与上表 17 源 API 编译的无警告结论是两个范围。

失败建造回归使用真实 Spawner／Combat 方法和真实 MC／Forge 类型。为了执行核心 NBT 与 tick，工具从当前生产 `GroundCoreBlockEntity` 原文生成一个**明确的部分形状**：保留字段、构造、`load/saveAdditional/setIfvCombatBlocked/serverTick`、`setRemoved` 的源码原文，只移除两个本环境无法链接的 `onLoad/onChunkUnloaded` hook 方法。被移除方法和生成形状的 SHA256 都记录在 `build-failure-result.json`；没有改生产文件，也没有替代 `net.minecraft`／`net.minecraftforge` 类。这个结果证明核心的新 NBT／禁战分支行为，不能改称完整 Core Forge 编译或真实存档落盘。测试中的 `setChanged` 由子类计数，确认锁变化会标脏；磁盘持久化仍待实机。

未执行：完整 Forge 启动、客户端／专服联机、RCWS 原生伤害／弹道实机、TAOV 装配和回池实机、性能 A/B、`sealCores`、发行 jar 或部署。已有证据不得改写为“游戏已验证”。

## 复现

准备合法取得的 Minecraft 1.20.1 Mojmap runtime，含 `classpath.txt`、`jdk-home.txt`；Forge 目录含真实 `forge-universal.jar`、`eventbus.jar`、`fmlcore.jar`、`fmlloader.jar`、`javafmllanguage.jar`、`mixin.jar` 等依赖。传入 exact-base 检出目录作旧码反例：

```bash
python tools/ai/ifv8_combat_20261213/run_checks.py \
  --minecraft-runtime /absolute/path/to/minecraft-1.20.1-runtime \
  --forge-runtime /absolute/path/to/forge-47.2-runtime \
  --baseline-root /absolute/path/to/e4f9342d-base
```

源码稀疏检出时，可用 `--reference-root` 提供该基线的未修改弹道 helper；完整仓库不需要。编译语法修正后若 FireGate／回池源未变，可以加 `--api-only`，只重跑受影响的联合编译，保留已有行为证据；脚本会拒绝对已变化的行为源保留旧结果。

`evidence/result.json` 记录生产源、facade、真实依赖和日志的 SHA256，且核对编译运行期间源文件未变化。`gate-behavior.log`、`pool-current-behavior.log`、`pool-baseline-behavior.log` 保留执行输出；`core-javac.log` 保留未掩盖的环境失败。

补充路径测试：

```bash
python tools/ai/ifv8_combat_20261213/run_path_checks.py \
  --minecraft-runtime /absolute/path/to/minecraft-1.20.1-runtime \
  --forge-runtime /absolute/path/to/forge-47.2-runtime
```

其独立清单为 `evidence/path-result.json`，运行输出为 `path-behavior.log`。该工具不重复 Gate 或回池用例。

失败建造增量回归：

```bash
python tools/ai/ifv8_combat_20261213/run_build_failure_checks.py \
  --minecraft-runtime /absolute/path/to/minecraft-1.20.1-runtime \
  --forge-runtime /absolute/path/to/forge-47.2-runtime
```

该工具不重复已过的 Gate、路径、目标政策或回池接线测试，只验证本轮最后新增的失败建造防护。
