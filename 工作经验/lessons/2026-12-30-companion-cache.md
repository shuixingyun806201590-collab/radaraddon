# 专服伴随件反射重试

用户 Spark kwezo6jqgO 将 27.5% 活跃时间归到伴随件元数据初始化。Class.getMethod 查询单个方法也可能解析无关签名。隔离夹具中让另一个方法引用仅编译可见的 PoseStack，旧查询报 NoClassDefFoundError。ClassValue 的 computeValue 抛出时不会缓存失败，下次姿态查询会重试。

用 publicLookup 按 float(float) 精确绑定 getAngle，非公开方法尝试 privateLookupIn，缺失或签名不符时用前后两帧字段线性插值。控制器及炮座直接调用已有公开方法。必填字段绑定失败记录一次并缓存 INVALID，调用方继续原有旋转及拆解逻辑。

用 python tools/ai/test_taov_companion.py 回归。七个隔离 JVM 各 1024 轮。公开、私有、缺少角度方法、返回类型不符四种布局均无客户端查找或告警。必填字段缺失、字段类型错误、缺失字段类型三组各告警一次。故意将字段类型设成客户端缺失类的负例只解析失败一次。无真实 Forge 专服性能复测。
