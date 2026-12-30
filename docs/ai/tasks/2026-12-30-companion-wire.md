# 专服反射与飞行座椅四通道

guard-50 · D:/CodexBuilds/flow1228 · fix-companion-seatwire-1230 · 基线 5a06886f4148。保留航炮高度预算。清单 290/290。仅本地代码及离线验证，未推送、打包或覆盖。

- [伴随件缓存修复与隔离回归](../../../工作经验/lessons/2026-12-30-companion-cache.md)。见 build/wire30/companion.txt。
- 飞行座椅原 ID seatblock 用 SeatblockBlock 子类，gunner_seat 仍用原类。新增无 tick 的 flight_wire_seat 方块实体，存储四路绑定、备注、模式和锁存。原座椅无数据时默认四路未绑定，按住模式。服务端验证座椅实体、乘员和编辑距离，手持扳手才能保存。craft_input 15 需两端同版，原 0–3 号包不变，增加 4 和 5。
- compileOnly 使用 libs/drivebywire-1.20.1-0.0.10.jar。主手导线工具由其原有事件选源。实测建连前的 15 不会自动传给新端，五参数 createConnection 成功时只补发高电平。离座清按住信号，拆座清线路。
- Gradle 默认 768 MiB 全量编译发生连续 GC。临时指定 -Dorg.gradle.jvmargs="-Xmx2560m -XX:ActiveProcessorCount=4" 后 compileJava --offline --max-workers 1 成功。见 build/wire30/compile-final.log。
- tools/ai/cannon20/tests/SeatWireStateTest.java 覆盖 256 组、NBT 与收发包。build/wire30/real-network.txt 使用 0.0.10 实际网络类和模拟船体，直接调用连接回调，165 项通过。without.txt 移除可选模组后验证两处门控及 5 类加载。真实注入、扳手 GUI、移动船上线网及新 Spark 待验。
