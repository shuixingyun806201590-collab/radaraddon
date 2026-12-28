# 联机海面出现整区块灰色替换

guard-50，integrate-flow-1228，D:/CodexBuilds/flow1228，海猴 1.0.0-alpha。对照真实区块物体材质、地形 L0 水样和水体纹理。使用隔离专服和单槽 TK-017，不修改运行配置或旧地形规则。

追加退出联机时 DhGroundObjectClient.startBuild 空拆箱。核对逐组淘汰、首次提交、等待唤醒与换世界清理，在独立 JVM 构造缺失版本并直接调用真实构建入口。

追加多人飞行采样 1798441207517，64,214 帧。范围限本包观测几何批绘、合成分段、物体包材质判别、真值列排队与地图标签。原服 CSV 与隔离专服同场回放分开报告。

追加 ImmediatelyFast 可选快速上传注入冲突，核验 fast_buffer_upload 真、假及无 ImmediatelyFast，隔离环境区分 MixinExtras 0.4.1 / 0.5.3。
