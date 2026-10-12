# radaraddon 协作开发环境说明

给并行开发的 AI / 人类：先读本文件，再改代码。

---

## 1. 我们在做什么

| 项 | 值 |
|----|-----|
| 模组 | `radaraddon`（产物名 `radar-standalone-1.5.5.jar`） |
| 包名 | `com.yourname.radaraddon` |
| 定位 | VS2 舰船雷达 / 弹药 / 潜艇 / **船坞蓝图出入库** / 竞技场等，挂在「瓦尔基里大冒险」整合包上跑 |
| MC | **1.20.1** |
| Loader | **Forge 47.x**（`build.gradle` 写死 `1.20.1-47.2.0`） |
| Java | **17** |
| 映射 | official 1.20.1 |
| 网络协议 | `RadarAddonNetwork.PROTOCOL_VERSION`（当前：**342**；改包务必 bump。射线加速和内核密文都没 bump） |

源码根目录：`D:\5`  
- **主测试 / 生产包（VS 2.3 + TAOV 0.7.2）**：  
  `C:\Users\3k9s\Desktop\mcmc\.minecraft\versions\大冒险海权论V2.3 海猴V1.0\`  
  以及 `TAOV2 Sea Power\`（以海猴 TAOV 0.7.2 为运行时基准）

---

## 2. 整合包环境（运行时）

- **主测试包**：`大冒险海权论V2.3 海猴V1.0`（VS **2.3** + TAOV **0.7.2**）
- **部署目标**（两包都覆盖）：
  ```
  ...\versions\大冒险海权论V2.3 海猴V1.0\mods\radar-standalone-1.5.5.jar
  ...\versions\TAOV2 Sea Power\mods\radar-standalone-1.5.5.jar
  （部署后删掉旧的 `radar-standalone-1.5.0.jar` / `1.3.0.jar` / `1.2.0.jar` / `1.1.0.jar` / `1.0.0.jar`，否则 Forge 会加载两份 radaraddon）
  ```
- **核心舰船生态（必知）**

| 角色 | modId / 典型 jar | 说明 |
|------|------------------|------|
| 物理船体 | `valkyrienskies` → **`valkyrienskies-120-2.3.0-beta.10.jar`** | 硬依赖；施力走 `ForceBus`→`GameTickForceApplier`；组船走 `ShipAssemblyKt.createNewShipWithBlocks` |
| Create | **`create-1.20.1-0.5.1.j.jar`** | TAOV 栈 |
| 大炮 | `createbigcannons-5.8.3edited` | CBC |
| TAOV | `taov_core` | 舵/舰船内容；可选 compileOnly |
| ControlCraft | 可选 | |

并行实验包 `22`（VS 2.4.11）暂不作为主部署目标。

---

## 3. 编译用 `libs/`

路径：`D:\5\libs\`（`build.gradle` → `flatDir { dirs 'libs' }`）

| 用途 | 文件 | 配置 |
|------|------|------|
| VS2 **2.3.0-beta.10** | `_backup_vs23_valkyrienskies-120-2.3.0-beta.10.jar` | `implementation files(...)` |
| Create | `create-1.20.1-0.5.1.j.jar` | `fg.deobf` |
| CBC | `createbigcannons-5.8.3edited.jar` | `fg.deobf` |
| CBCMS | `cbcmoreshells-0.2.23.jar` | `compileOnly` |
| TAOV | `The Adventure of Valkyrien-Skies …0.7.2-all.jar` | `compileOnly` |
| ControlCraft | `controlcraft-2.24.13.jar` | `compileOnly` |
| Voice | `voicechat-forge-1.20.1-2.6.11.jar` | `compileOnly` |
| GeckoLib | `geckolib-forge-1.20.1-4.7.jar` | `compileOnly fg.deobf` |

**原则**：对 TAOV / CBC / ControlCraft / VS 尽量 **反射或 registry id 软耦合**；Mixin 目标才 `compileOnly` 具体类。

---

## 4. 构建与部署

```bat
set GRADLE_USER_HOME=C:\Users\3k9s\.gradle
set JAVA_TOOL_OPTIONS=-Xmx1024m
cd /d D:\5
gradlew.bat jar
REM 再 run_reobf.bat（若需要），覆盖到 TAOV mods
```

部署到：`大冒险海权论V2.3 海猴V1.0\mods\radar-standalone-1.5.5.jar`（以及仍存在的 TAOV 2 包同名文件）

---

## 5. 回档备注

- 2.4 源码整树备份：`D:\5\_backup_vs24_src_20260802`
- 回档基准二进制：TAOV 包内 2026-07-30 `radar-standalone-1.0.0.jar`（PROTOCOL 142，无 RTS / 无 ShipPhysicsMux）
- 源码由该 jar 反混淆 + vineflower + SRG→official 还原，可能含反编译痕迹；优先保证与 jar 行为一致

---

## 6. 并行开发边界

两个 Cursor 会话看不见彼此。实时看板：**`D:\5\AGENTS_HANDOFF.md`（必读必写）**。

| Owner 倾向 | 文件/目录 |
|------------|-----------|
| 船坞预览 / 出入库 | `blueprint/*`、`FullShipIO`、`VS2ShipOps` |
| 加固 / 远距爆炸 | `NukeSpectacleRenderer`、`WeaponFlightChunkSupport`、`NukeDetonationGuard`、回收站审计、`NetworkGuards` |
| 机载 FCR / GPS | `LaserPodRackScan`、`AirbornePylonSnap`、`HudStoresBar`、`AirborneFcrScreen`、`WorldMapScreen`、`AirbornePgMission` |
| 共享需先写 HANDOFF | `RadarAddonNetwork`、`ShipYardOps`、`ShipYardSnapshot`、`RecycleBinScreen` |

合并前：`reobfJar --offline`；协议冲突取较大并保证包兼容。打 jar 前看 HANDOFF 里对方是否刚部署，避免互相覆盖 mods。

`reobfJar` 结束后会跑 `sealCores`。飞行积分、雷达方程、传播信道的正文在 `FlightKernelWork`、`RadarKernelWork`、`PropagationChannelWork`（工作区明文）。发行 jar 里这三个 class 被收成 `assets/radaraddon/seal/` 下的密文，入口类名不变。不要把公式搬回 `FlightKernel` / `RadarKernel` / `PropagationChannel`，不要删 Work 类，不要拿没跑过 `sealCores` 的 jar 去覆盖 mods。射线分段和船体分桶在 `WorldShipRayClip`、`ShipRayGrid`，落点语义不变。细节见 `AGENTS_HANDOFF.md` 顶部「2026-09-26 给所有会话」。

---

## 7. 一句话开工清单

1. Read `AGENTS_HANDOFF.md` + 本文件（含 §8 崩端禁区）。  
2. 改代码 → `reobfJar --offline` → 覆盖两包 `mods\radar-standalone-1.5.5.jar`，并删掉旧的 `1.5.0` / `1.3.0` / `1.2.0` / `1.1.0` / `1.0.0`。  
3. 更新 HANDOFF 快照与流水。  
4. 重启双端；动网络就 bump 协议号。

---

## 8. Forge 崩端禁区（2026-08-29 用户点名：别再犯）

这些已经在海猴 `latest.log` / crash-reports 里出现过，不是理论。

| 崩 | 根因 | 正确做法 |
|----|------|----------|
| `NoClassDefFoundError: Foo$Bar`（tick 或开 GUI） | 内部 record/类 + Forge `ModuleClassLoader`；**jar 里有 `$Bar.class` 也会炸** | 独立顶层 `.java`。已修：`ShipLodOccupancySnap`、`NavalFcCicPlot`。禁止把 `Plot` 塞回 `NavalFcCicPainter` |
| VMod 原理图 / Create FakeLevel NPE | 假世界没有 `getGameTime()` / 船表 | `VS2ReflectionHelper.isLiveMinecraftLevel()`，假世界跳过 |
| 退世界 NPE（Farmers Delight / Central Kitchen） | 采样调用 `getBlockEntity` **会新建 BE** | 只读已有 BE，炮座按类名判定 |
| Xaero `Already building!` | `AFTER_LEVEL` 用全局 Tesselator | 自有 `FAR_MESH` + discard |
| mixin 织进 taov 后 `ClassNotFoundException` | mixin 类硬引用 radaraddon | 从 radaraddon ClassLoader 反射 |
| 走不动 / 船加载一半 | 扫描未加载船坞块、超大 chunk 半径 | 半径要小；未加载坐标跳过；能登记就别扫 |
