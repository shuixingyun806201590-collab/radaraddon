# RPG 命中没效果 / APS 有弹却空架 / VMOD 放置后外观丢弹
- 状态：源码根因与离线回归已验证；原机整包 / 实机待验。
- 适用基线：integrate-sead-dead-20261210@ab8e07bf；[任务卡](../../docs/ai/tasks/2026-12-13-rpg-aps-feedback.md)。
- 关键词：portable_rpg_item_2、32格、爆反无烟火、APS、rounds、Items、VMOD、onLoad、load。

## 根因和最小修复
1. 普通 RPG 与 APS 特效调用默认 ServerLevel.sendParticles，只向 32 格内玩家发送。坐在 VS / Create 座椅里的玩家还可能以船坞位置参与原版距离判断。修为复用原版粒子 / 声音包，用 VsPhysics.viewerPosition 做世界距离筛选；粒子范围 768 格覆盖 RPG 6格/刻 × 100刻的既有航程，声音保留 SoundEvent 原衰减范围。原烟火 / 碎屑数量保留，仅加一枚短闪光。
2. ERA consume 分支在 effects 前返回；在吸收并销毁弹体后补纯视觉与声音，仍阻止后续伤害终点。
3. APS load 恢复 Items 却不刷新 rounds；旧 execute 同线程可能立即运行，VMOD 注册空 BE 后再 load 会留下空模型。load 标脏，在真实下一 tick 修正，关闭的普通与 Create 捕获 APS 都处理此标记。稳定状态只有布尔检查，不扫描威胁或发包。
4. APS kill 先提交单次收尾，再发可选效果，重复调用不生成第二组破片 / 爆点。

5. 特效收件人排除TAOV/Forge假玩家，依次检查监听器、Connection、Channel及连接状态后才算世界视点，防止假驾驶员空通道崩溃；移除此保护的反例已重现空指针。

## 不变量与无效试法
- Items 是库存权威；rounds 是外观镜像。AI 虚拟弹数只来自现有有效租约，不能保存为玩家实际弹药。
- 不根据蓝图里满弹外观补库存。VMOD 未保存 Items / 禁用容器保存时，必须从真实库存重新保存。
- 不为补特效调用 level.explode 或 WeaponDestruction 写入口；NONE 爆炸也可能触发额外战役 HP 监听。
- 仅调粒子尺寸不能修复服务端不发包；仅在 onLoad 同步不能覆盖注册后延迟 load。
- 测试要用真实 RadarFeBuffer：其 setStored 不触发 dirty；旧 APS 替身错误加入回调，曾掩盖时序缺口。

## 证据与边界
新专项目录 tools/ai/rpg_aps_feedback_20261213：APS 8场景/198断言，反馈80断言，旧源在模型数、远距离、ERA和重复拦截反例失败；独立会话重跑通过。6生产类经真实 MC1.20.1/Forge API 局部编译，部分外部服务为声明边界。176模型状态映射、38模型引用与相关声音资源存在。
原生粒子 / 声音包编码回读10项另验。完整 reobfJar --offline 在下载 Gradle8.1.1 时受网络阻塞，未生成 / 部署 jar；真正 VMOD 文件、BSL画面、移动 VS / Create 实战待原机。
上游 VMOD SchematicActionsQueue 及 Forge LevelChunk patch 支持已分析的注册→onLoad→load顺序；不等同已核对用户安装 jar。

## 原机回归
无防护车体 / ERA / APS 分别在近距、64、300、600格试射；地面与坐车观察均检查声光。
三型号两颜色分别装部分弹→关闭→VMOD保存/放置→消耗一发→再保存；再检查普通读档、companion拆装、AI控制退出后的真实库存与模型。
