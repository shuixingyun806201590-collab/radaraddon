# 专服伴随件反射重试

用户 Spark kwezo6jqgO 将 27.5% 活跃时间归到伴随件元数据初始化。Class.getMethod 查询单个方法也可能解析无关签名。隔离夹具中让另一个方法引用仅编译可见的 PoseStack，旧查询报 NoClassDefFoundError。ClassValue 的 computeValue 抛出时不会缓存失败，下次姿态查询会重试。

用 publicLookup 按 float(float) 精确绑定 getAngle，保留原角度插值。控制器及炮座使用已依赖的公开方法。绑定时校验字段类型，失败记录一次并缓存 UNSUPPORTED。调用方停用扩展姿态，继续原有旋转及拆解逻辑。

用 python tools/ai/test_taov_companion.py 回归。四个隔离 JVM 各 1024 轮。正常类引用客户端类型 0 次，告警 0 次。签名不兼容、字段类型缺失、字段类型错误各告警 1 次。缺失字段类型只解析失败 1 次。无真实 Forge 专服性能复测。
