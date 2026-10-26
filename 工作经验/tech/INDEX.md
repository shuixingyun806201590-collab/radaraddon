# 技术卡索引

重大、疑难、反复出现的问题。**写任务卡或策划卡前先用关键词搜本页**，命中再打开那张卡，把"不变量"和"无效试法"抄进任务卡第 2 段；没命中写"已查，无"。模板：[tech-card](../../docs/ai/templates/tech-card.md)。

建卡条件（任一）：修了两轮以上或超过一天；根因跨两个以上模块，或涉及坐标系、线程、类加载、存档、协议；刷物品/钱/船；崩服或坏档。

| 编号 | 关键词 | 模块 | 状态 | 一句话 |
|---|---|---|---|---|
| [TK-001](TK-001-vs-shipyard-blast.md) | 打船不掉块 船坞坐标 2.8e7 爆心 外壳不破 copycat 炸弹 导弹 | destruction、bread 导弹、VsPhysics | 已缓解，实测待验 | 爆心用了船坞坐标；薄 copycat 外壳按碰撞盒算剂量；三轮 |
| [TK-003](TK-003-ai-joint-ops.md) | AI 飞机 AI 驱逐舰 敌人脚本 工坊程序 积木 旧图 船策略 双机 僚机 饱和 齐射 鱼雷机 野鼬 SEAD 布雷 精确制导 反舰 基准 蓝图入 jar | ai、deadlystrike、bench、arena、strike | 手册初版 | 通用技术卡：设计敌人机/舰前读[手册](../../docs/ai/designs/ai-joint-ops/00-handbook.md)；不变量 6 条 |
| [TK-002](TK-002-core-obfuscation.md) | 混淆 obfuscateCores ewObfuscate 映射表 obfmap 堆栈看不懂 发布包 | build.gradle、tools/seal/obf | 已实现，默认关 | 开关只用命令行 `-PewObfuscate=true`；映射表存仓库外；deploy-log 写 obf=on/off |
| [TK-003](TK-003-acm-bench.md) | ACM 空战大脑 radar_acm radar_bench 对比测试 训练 -acm.csv tier 转弯变慢 | ai/acm、bench | 已实现，默认关，待验 | 对战一律走 /radar_bench（不用 /cai spawn）；先填 s1 单位重打包；种子固定三组对比 |

## 美术参考

- [TK-ART-001：MC 像素材质与配色](TK-ART-001-minecraft-pixel-materials.md)：Create Palettes、四阶外壳、像素色阶、UV、登机梯不贴合 MC；用户参考已记录，模型视觉仍待确认。

## 待迁移（先读现有经验；下次碰到时升级成技术卡）
- 类加载崩溃 `ClassNotFoundException` / 同名 jar 运行中被覆盖 → [运行边界](../lessons/runtime-boundaries.md)、[复测卡](../../docs/ai/tasks/archive/2026-10-14-stability-classload.md)
- 网络包编号超 256 → [网络容量](../lessons/network-capacity.md)
- CBC/TAOV 炮弹鱼雷在船坞坐标里消失 → [飞行弹坐标](../lessons/projectile-shipyard.md)
- 吊舱视线与服务端不一致、锁不上、丢锁 → [吊舱稳像/跟踪](../lessons/eo-gimbal-stab-track.md)
