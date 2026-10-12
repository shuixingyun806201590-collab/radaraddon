# Forge 运行边界：CNF / FakeLevel / 扫描 / 渲染

- 状态：历史防护约定；2026-10-12 复核记录，未重新运行游戏。
- 范围：本项目 Forge 1.20.1 / VS2 生态；不是 Java 所有内部类都不可用的通用结论。
- 来源：[远距加固会话 §2–3](../远距加固会话.md)、旧交接；近期类加载崩溃见待验任务。

## 下次先查
- CNF：先取缺失类、最早初始化异常与 Caused by，核对运行 jar/hash/重启时机、类是否存在、调用者 ClassLoader、客户端类型是否跑入专用服。
- jar 内有 class 不能证明可被当前调用者加载；也不能只凭 CNF 就认定是内部类或仅需重启。
- 保留项目约束：EventBus、Screen、tick/render、网络字段数据类型使用顶层类；外部模组 Mixin 不硬引本模组实现，沿用已验证的加载器桥接。
- FakeLevel 先 `VS2ReflectionHelper.isLiveMinecraftLevel()`；跳过查船/时间/动能等真实世界逻辑，不把真实世界的状态写进假世界。
- 扫描只读已有 BE/已加载块，使用 `ExistingBlockEntities`；禁止用 `getBlockEntity` 探测并意外创建实体。
- 世界绘制用模块自有缓冲，不复用全局 Tesselator；释放/异常路径恢复状态。

## 验证
固定同一产物冷启动客户端与专用服；验证开界面、首次触发功能、进退世界和原理图预览。没完成相应场景前标“运行待验”。
禁止通过盲目全局反射替换、反复重编碰运气或到处吞 Throwable 代替定位根因。
