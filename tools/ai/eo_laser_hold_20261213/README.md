# L/F 吊舱固定激光点

本轮实现用户追加的 L 开启、F 固定按下时世界点、超出机械转角或 5 km 停止照射。此前 PR46 的翼侧平滑运镜与三种指向保留。

## 源码身份与入口

- 远端基线：`integrate-20261014@542704c8f2c2e371b9024c88a94515d6b89077cc`。
- 独立分支：`feat/eo-laser-hold-20261213`；任务登记 `3d9ca211e81c2a0fcc9d237b93f3d731bc6e0a1c`。
- 首个完整生产候选：`74f9fdef9768253bfda287ae63a39346d25c092e`，17 个生产文件，Git tree `9a5bfeed168b3b2a8a5592262f7a9980d1d02eab`。
- [PR48](https://github.com/shuixingyun806201590-collab/radaraddon/pull/48)、[固定验收 C1–C8](../../../docs/ai/tasks/2026-12-13-eo-flight-overlay.md)、[生产文件 SHA-256/Git blob](production-manifest.json)。后续文档不应被误当成另一份生产实现；如审查修正代码，另记新候选。

## 行为

普通完整吊舱和翼侧视窗都使用服务端固定点任务。F 即时测量当前光学轴，复制实际观测位置；目标之后移动不带着点走。实体吊舱逐 tick 计算它到原点的方向和距离，固定任务不使用普通光电目标的 60 tick 记忆。

翼侧 L 只绑定机上实际存在且可用的光电吊舱，采用当前座椅机体身份、已加载 BE 对象身份与任务/会话权限检查。挂架不是发射器；发射仍用原光学武器服务和真实 sourceId/code/group。旧会话、同码替代源、设备替换和后来的操作者均不能继承旧发射许可。

G 解除固定点并回到自由照射；L 关闭。关闭 T/I 视窗清掉挂架镜像，已建立的实体吊舱定点任务继续。遮挡或未知观测暂停有效光斑，保持原点；距离严格大于 5000 m 或实际机械不可达会清点并关闭请求。飞回边界内不会自动重新开激光。实体吊舱与僚机使用各自原有机械范围，变焦不改变这一限制。

状态区分别显示开启、固定和有效照射；完整吊舱有 READY、HOLD / WAIT、LASE / HOLD 区分。L/F 同 tick、短按、快速开关及旧 ACK 已处理。原生完整吊舱固定激光期间不触发普通跟踪的鼠标松手自动重锁，G 后恢复手动操作。

## 验证入口

| 范围 | 当前结果与证据 |
|---|---|
| 新客户端 L/F + 既有翼侧与会话 | [61 + 87 + 64 项通过](client_and_link/README.md)，完整客户端生产类配显式环境边界 |
| EO 状态/指令实际二进制编解码 | [55 项通过](client_and_link/packets/output.log)，真实 Minecraft FriendlyByteBuf/NBT/Netty |
| 实际普通光电运行时 + 新固定点 | [51 + 93 项通过](server/README.md)，完整生产运行时/跟踪/源容器与值类型 |
| 吊舱/僚机机械可达性 | [336 项通过](server/reachability-output.log)，精确生产方法及完整 EoGimbalMath |
| 真实源桥接与路由 | [62 + 3项通过及边界](client_and_link/README.md)，完整生产桥接类；物理世界/BE/runtime 为记录式边界 |
| 完整吊舱客户端的改动路径 | [18 项通过](client_and_link/native_methods/output.log)，6 个精确方法、连续 L/F/G 路由段及实际支持类；不冒充整个控制器编译 |
| 负对照 | [旧客户端](client_and_link/baseline_client/output.log)、[跨 adapter 旧 BEGIN 失败](client_and_link/pre_nonce_fix/output.log) |
| 独立审查 | [源码审查通过](review/REVIEW.md)，17个远端完整文件一致；另以25个完整生产类联合执行真实runtime与link，23项通过 |

独立审查按候选提交重新取回全部17个生产文件，逐字节核对通过；变更中12个类有完整执行、3个类有精确方法执行、2个仅源码审查，均在审查报告标注。真实runtime与bridge的联合调用补充测试通过。

旧反例的保存结果不是最终候选失败。测试日志和输入 SHA 均保留，未修改前轮历史验收或放宽其断言。

## 构建和游戏边界

本轮 EO 协议 9→10；客户端/服务端需要同版。主网络消息编号和存档 schema 未变。

前轮实际执行完整 `reobfJar --offline` 时，Gradle 8.1.1 未缓存、下载域名 DNS 失败，未进入完整 Forge 编译与 sealCores；本轮无新构建环境，不重复同一失败。证据仍在前轮 [build_probe/reobf-offline.log](../eo_flight_overlay_20261213/build_probe/reobf-offline.log)。没有生成发行 JAR、部署到游戏目录或启动用户游戏。

离线记录不等于真实 GPU、VS/Create、BSL、高速飞行、多人联机或性能验收。整包发行时仍需原本机完整构建/封存，实机检查 L→F、目标移动、转弯保持、遮挡恢复、5 km 与机械角度边界、退出 T/I 后导引继续以及双方同版。
