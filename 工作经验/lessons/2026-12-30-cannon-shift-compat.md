# 补充包启动时找不到挂架微调方法

2026-12-30，用户的海猴客户端同时启用了标识音效补充包 2.14.0 与航炮半像素微调，启动时崩溃。见[任务卡](../../docs/ai/tasks/2026-12-30-cannon.md)、[注入和登录](../../docs/ai/evidence/cannon20-1230/ew-compat/startup.txt)、[单测](../../docs/ai/evidence/cannon20-1230/ew-compat/tests.txt)。

## 识别

模型烘焙阶段 ClientSetup.wrapRackShift 首次加载 RackVisualShift。崩溃栈最内层 InvalidInjectionException 指向 decoshift.mixins.json 的 applyNudge。常规 VS2 测试配置没有 ewextra，所以只在这个配置跑过不能证明整合包兼容。先用 workspace.py log 分组，再按行号找最深层异常和配置来源。只核对报错指向的补充包，查看其 Mixin 配置、注入点及字节码引用。

## 修复

保留 applyNudge(Level, BlockPos, Direction, Player) 返回 boolean 的可用入口，复用服务端合法性检查与同步。外部扩展仍使用整像素 unpackX/Y/Z、applyClient 与原 shiftHud 签名。加载世界后还会访问 RackVisualShiftStorage.map，通过只读实时视图展平分区数据，避免再维护一份存档索引。

装饰模型用 PACKED 高字节存旋转角，原生挂架用独立 PRECISE 属性和 pixelX/Y/Z 保留半像素。不能只把找不到的方法补成空壳，也不能把半像素标记传给装饰旋转处理器。

## 回归

在实际源码树编译后执行 python -B tools/ai/cannon20/tests/run.py。检查旧方法描述符、负坐标区块的实时视图、整像素兼容和半像素 NBT。再在 TK-017 私有 VS2 测试实例加入与玩家目录摘要一致的补充包副本。检查 RackVisualShiftMixin、RackVisualShiftAngleMixin 及登录时的 RackVisualShiftStorageAccessor 均成功加载，并确认进世界后的实际交互。勿改共用测试模板或玩家的补充包。
