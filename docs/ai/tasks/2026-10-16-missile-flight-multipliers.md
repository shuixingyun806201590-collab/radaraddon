# 全导弹飞行倍率指令

- 执行/构建负责人：GPT，本会话；独立审查未执行。
- 基线：feat/naval-weapons-integration@baad2aa3；源码提交待记录。
- 用户授权：全部本模组导弹极速/加速度独立倍率，1 为原版；沿用待安装包，不覆盖三包。
- 范围：flight 新增调参数据/命令，FlightPublisher、MunitionProfile、MunitionRuntime/Record，旧 bread boost 与 OrdinanceBallisticFlight 薄适配；不改 IR 发射门禁、破坏、制导律、注册 ID。
- 指令：OP2 `/radarmissile` 查看；`speed <0.1..16>`、`acceleration <0.1..16>`、`reset`。全维度同设置，世界 SavedData 持久化。
- 语义：调整基础速度上限/平衡速度、纵向动力；不瞬间乘当前速度，不乘平台继承速度、重力、燃烧时长、转弯 G 或弹头威力。刚体弹无硬极速字段，按推力/零升阻力平衡速度缩放。高倍率不保证原来的转弯半径/命中率。
- 入口清单：统一 FlightPublisher hold/stepUnlocked/steerNow；刚体 kind3/5；旧式 bread 初段 boost；模块化旧运行模式 auto/low/high/SAM。航弹、水雷、鱼雷、无制导火箭、外部武器排除。离架动画/安全抛离/水下出筒段保留原动作。
- 必验：默认参数恒等、4倍上限及平衡速度、独立加速度、重复修改不叠乘、非法值拒绝、存档读写、编译与封存。
- 游戏/专服：NOT_RUN；需测试飞行中 1→4→0.5→1、重进存档、跨维度、普通/刚体/模块化弹、雷达锁定与高速扫掠。
- 冻结预测模块 C2 不接线；本轮不宣称预测 HUD 支持实时倍率。

## 实现与验证
- 统一样本在旧 speedCap 覆盖之后只乘一次；刚体 kind3/5 缓存不可变派生 profile，保存的原 profile、燃料和时钟不变。
- 11 个旧 boost 入口及模块化旧模式接入；APS 拦截弹使用独立适配，调速不改变最大转向角。
- 推力乘 acceleration，零升二次阻力乘 acceleration/speed²，保证单独增加加速度不会意外增加平衡极速。真实飞行仍受燃烧时间、重力、转弯损耗和原版实体阻力影响。
- 非默认刚体 profile 限制单子步被动阻力，避免高速飞行中大幅调低倍率导致固定 RK4 数值发散；默认 profile 保持旧路径。
- `test_missile_tuning.py`：86894 断言通过，真实 Brigadier 命令/OP2/非法值/世界隔离/序列化，生产气动和刚体核；模拟速度 5.612→22.598，半速2.781；20组极值/高速初态稳定性。Minecraft 边界为测试替身。
- `test_munition_runtime.py`：76 项通过，补默认 profile 身份、缓存、重置、反复设置不叠乘及航弹排除。
- 旧核73841断言、aero探针、全13弹舰载飞行、G2/G3/G4回归通过。旧运行测试最初缺调参边界桩导致编译失败，已补默认边界桩，未放宽旧断言。
- 本命令只改变服务端求解输入，客户端继续消费原有位置/速度同步；没有新增网络字段、编号或客户端自主求解语义，协议不变。
- 完整封存结果/源码提交随后记录；三包仍不覆盖，独立审查与游戏/专服均 NOT_RUN。

## 发布
- 源码 b50211a0f503，已推 GitHub `feat/naval-weapons-integration`。
- reobfJar --offline + sealCores PASS；commit=b50211a0f503，dirty=false，ZIP CRC通过，三payload齐全，Work明文类为0；比cdfbfec9包新增4类、旧类缺失0。
- 完整包：`build/pending-install/missile-tuning-b50211a0/early-warning-1.0.0.jar`，58,847,457字节，SHA256 `8a4942c512287bd92cb8acdd5d2453b376ac5778ab1e2a7c06aaa2daf0b1aa9c`。
- [发布清单](../releases/missile-tuning-b50211a0.json)。已包含之前舰载目录包；三包未覆盖，游戏/专服未运行。
