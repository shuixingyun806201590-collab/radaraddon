# 美术候选转入游戏与整合基线

- 适用：2026-10-16 舰载武器接入，代码 `feat/naval-weapons-integration@20f7b03`。源码/编译/封存已验，游戏与专用服未验。
- 症状：文档中的 Java 美术候选不能编译；从看似最新的整合源码直接构建会缺少先前已部署的舰载弹修复。
- 确认：Mk 62 分组 `case` 被直接当成 Java 变量；Mk 41 导出公式把减负数写成 `--8.3F`。仅几何/UV/层级检查不足以证明 Java 可编译。
- 最小处理：`tools/ai/install_naval_assets.py` 保留字符串分组 ID、几何及 UV，转义 Java 变量、修复负号、接 FleetGeometry 和模型层；`test_naval_integration.py` 对比原候选全部 box/UV，完整 compileJava 验证 Java。
- 基线处理：生产标识 03d7cca 的源码没有完整 fleet 返修，需显式合入已部署的 `fix/fleet-model-runtime@d9ac64d`。不可仅替换 jar 中几个新类掩盖来源不完整。新包与现装类清单对比：旧类缺失 0、新类 47；完整 reobfJar 和 sealCores 通过。
- 工作区准备：libs 与 tools/seal 是本机依赖，未随 Git 自动带入；用已确认路径连接。首轮封存 NO-SOURCE/CNF 是工具目录未接，不是游戏类加载错误。封存工具与密钥不得提交。
- 复查：候选编译、UV/部件一致性、模型层注册、客户端初始化边界、完整旧类清单、三封存 payload、构建身份、独立协议。实际渲染/飞行/VS 仍需游戏证据。
- 入口：[接入卡](../../docs/ai/tasks/2026-10-16-naval-weapons-integration.md)、[待安装清单](../../docs/ai/releases/naval-20f7b03.json)。

## Kh-38MT 接入补充（2026-10-16）
- 复用模型导出器时也会继承UV绘制规则：ESSM点状紧固件缩放到Kh-38后成为黑块。对弹体UV岛覆盖底色，用实际细条/环缝几何表达接缝；307立方体、透明度及Java/BBModel一致性检查通过，游戏渲染待验。
- 单独共享Kh38Mount：模型正比例旋转、出弹位置、服务端/客户端/僚机弹头镜头必须一致；四朝向实际几何回归覆盖。不要用负缩放补轴向。
- 即时光电挂架不能把准备阶段临时实体写入scope.spawned后再序列化换对象。Kh-38即时请求在同一合同作用域中绑定实际加入世界的对象，失败不扣弹；红外合同门槛在请求及加入世界前各校验一次。
- 主通道继承257条溢出：最后PeekCam移至既有ext3并同步发送点，主0–255保持原序；加溢出断言。不能只改协议号掩盖编号冲突。
- 证据：[Kh-38任务卡](../../docs/ai/tasks/2026-10-16-kh38mt-agm.md)。编译/封存/自动回归通过，Minecraft与专用服未验。
