# 坐垫准星测试飞行回归

在仓库根目录运行（Python 标准库、Java compiler module）：

```bash
python tools/ai/testflight_regression/math_probe.py --output /tmp/testflight-math.json
python tools/ai/testflight_regression/session_probe.py --output /tmp/testflight-session.json
python tools/ai/testflight_regression/physics_probe.py --output /tmp/testflight-physics.json
```

## 验证边界

- `math_probe.py`：直接编译并执行生产 `TestFlightMath`。数值积分覆盖 20/60/120 Hz、爬升/下降、刹停/反向、1000 m/s、有界力、四元数双覆盖、完整各向异性惯量与随船视线反馈。外围没有游戏 API。
- `session_probe.py`：真实 Commands / Events / Session / Sessions / Math；MC、Forge、VS 门面、JOML、Brigadier 为显式最小替身。验证命令树/执行、权限/身份、真实乘坐要求、悬停锚点、退出和不自动复活。命令节点重名会失败。
- `physics_probe.py`：真实 VsTestFlight 三类、Math、ReflectCache、VsMountedShip 和已有 CC Mixin；逐字抽取新增 VsPhysics 方法验证（记录方法 hash），其余门面与外部物理 API 为显式替身。执行物理回调、质量/惯量双 getter、严格姿态读取、实际 seatedShip 逻辑、失效/并发退出、CC 五个 modifier 及互斥。自动运行移除 CC 门、忽略心跳两种变异，必须失败。

这些是生产源码的局部 Java 编译和行为测试。Java 21 `-source 17 -target 17` 不证明 Java 17 标准库 ABI。它们不能替代完整 Forge/依赖 jars 编译、Mixin 真正织入、VS native 物理、客户端或专用服实机。

结果与来源见 `docs/ai/evidence/testflight-20261203/`，验收与部署边界见 [任务卡](../../../docs/ai/tasks/2026-12-03-testflight.md)。构建须遵循仓库原有 `reobfJar --offline` / `sealCores`，本目录不生成可投放游戏的 jar。
