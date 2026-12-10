# DH 原生 POI 接入专项

本目录运行真实 `DhPoiDhAccess`、`DhPoiDhBridge`、`DhPoiPublishHandle`、`DhPoiPublishState` 生产类。

## 运行

```bash
python tools/ai/dh_native_poi/access/run.py \
  --dh-jar /path/to/DistantHorizons-2.4.5-b-1.20.1-fabric-forge.jar \
  --dh-jar /path/to/DistantHorizons-3.2.0-b-1.20.1-fabric-forge.jar \
  --minecraft-classpath /path/to/minecraft-1.20.1-mojmap-classpath.txt \
  --report tools/ai/dh_native_poi/access/results.json
```

`--minecraft-classpath` 是实际 MC 1.20.1 Mojmap 服务端及其依赖的 classpath 文本。脚本不联网下载或更改游戏配置。需要含 `jdk.compiler` 模块的 Java；设置 `JAVA_HOME` 或令 `java` 位于 PATH。

## 实际覆盖

- 首次 `ready` 会安排异步发现，无“始终 false 因而从不发现”的死锁。
- 世界按原生对象身份匹配；同名世界、另一世界的区块及已失效 DH wrapper 均不能代替正确目标。
- API success 只变成 `SUBMITTED_UNCONFIRMED`；没有保存、传送或渲染完成状态。
- 排队数量、排队时限、外部调用时限有界；队列过满拒绝、等待过期清理。
- 取消世界或关闭适配会取消待执行任务；晚返回结果不能翻转取消／超时。
- 外部调用不响应中断时熔断；重复 ready/publish 不会创建替代调用或增长 worker。
- 外部失败记录状态并输出限频日志。
- 真实官方 DH 2.4.5/API 5.1.0 和 DH 3.2/API 7.0.1 类提供反射契约；可控代理验证参数顺序、拒绝原因、只读状态与世界匹配。
- 另外对真实 MC 1.20.1 Mojmap API 编译四个生产类，只替代项目 LOGGER 入口。

## 验证边界

并发行为测试中的 Minecraft 世界／区块是显式边界替身，DH 接口实现是可控代理。它们验证我们的适配代码，不代表真实 DH 入库、同步、渲染或 Forge 启动已通过。`results.json` 单独记录真实 MC API 编译结果。

当前宿主 Java 镜像缺 Java 17 的 `ct.sym`，`--release 17` 试验返回不支持。专项使用 `-source 17 -target 17`；这不替代完整项目的 Gradle/reobf/seal 门禁。

适配只提交真实已施工区块，不加载区块、不改变 ticking／AI 范围、不接管 DH 世界生成器、不写 DH 配置或数据库。FULL lease 由主服务管理。API 受理之后的有限保留时间只给 DH 处理机会，不保证其已完成；不应因此永久续票或无限重试。

如果外部调用永久忽略中断，其唯一 daemon 调用栈仍可能保留当前一个世界／区块引用，直到调用返回或游戏进程结束。取消会清掉排队和注册状态的引用；熔断不另开线程规避这项限制。

同一世界连接内用 `cancelLevel(level)` 清理。`close()` 为终止操作；若正常关闭且旧 worker 已终止，再次 `optional()` 可建立新会话。因调用超时而熔断的进程级实例保持不可用，直到游戏重启。
