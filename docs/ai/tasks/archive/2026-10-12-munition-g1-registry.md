# G1 正式注册接口交付

- owner：GPT；2026-10-12。G0用户验收已通过。本卡补齐G1注册前置；接口及封存发行完成，解除G1注册前置阻塞；源码占用结束。没有迁移新弹种、修改气动公式或改变伤害规则。
- 基线备份：`D:/5/backups/munition-g1-registry-20261012-201604`；发行证据：`D:/5/build/releases/20261012-munition-g1-registry`。
- 当前生产目录仍只有 `radaraddon:bombtanshe`（kind=0）、`radaraddon:rocketstanshewu`（kind=1）。原型默认关闭不变。kind=300是测试临时注册，未进入源码/游戏jar。

## 冻结接口

以下路径以前缀 `src/main/java/com/yourname/radaraddon/` 为准。

- `munition/runtime/MunitionDefinition` 顶层record：`int kind, String id, Class<? extends Entity> entityClass, MunitionProfile profile, Function<Level,? extends Entity> factory, Predicate<Entity> blocksDetonation, int eventRadius, MunitionImpactHandler impact, MunitionVisualStyle visualStyle`。
- `id`必须为该实体已有的`radaraddon:`注册ID，不是物品ID或新的Registry ID。kind是显式稳定兼容键，不是List下标；0/1及其旧profile/version永久保留，新条目使用未占用的非负键，一旦发行不得重编号。
- `factory`接收共同端Level，可给服务端实体和客户端显示代理创建同一种对象；**只创建，不addFreshEntity、不发射、不重新抽签初速**。RegistryObject.get()必须放在lambda内部，不能静态初始化时提前解引用。`create(Level)`检查非null、精确实体类。
- `MunitionTypes.CATALOG`是唯一生产目录；构造时检查重复ID/kind/精确实体类，重复立即失败。`byId(String)/byKind(int)/byEntity(Entity)`不存在返回null；`requireKind(int)`不存在抛异常。目录不可运行期修改。注册顺序不影响身份；未注册子类不自动接管。
- `MunitionRecord(UUID,int)`通过目录取得共享只读profile及definition，未知kind拒绝，不再默认成火箭。`RepresentationAdapter`和客户端代理均调用definition.create；禁止重新加入kind二选一分支。
- `MunitionImpactHandler.commit(ServerLevel,Entity representation,Vec3 location,Entity target)`只由Runtime在就绪、单次提交防护后调用，target可为null。直接委托现有该弹种实体命中/爆炸入口，不能复制爆炸公式。`blocksDetonation`保留弹种既有安全延迟；eventRadius沿用经核对的旧范围。巨船完整效果区域仍是另一个专项，不能把此整数半径声称为完备证明。
- `MunitionVisualStyle`共同端元数据：NONE/BOMB_FALL/ROCKET_TRAIL。客户端统一tick入口按style调用特效，不回到实体tick或render发射粒子；共同端目录不得引用Minecraft客户端类。未来额外特效需专门扩展，禁止拿火箭尾迹充当所有弹种默认值。

## 存档与协议（已实现）

- `MunitionCodec.VERSION=2`。schema2新增`munitionId`，保留kind校验和profile ID/version；实体NBT、UUID、姿态/角速度、燃料/发动机阶段、待爆炸事件继续保存。
- schema1仅接受旧kind0/1，映射原定义，保持飞行状态，恢复时仍代次+1；下次保存写schema2。schema1缺kind/非法kind，schema2未知ID、ID与kind冲突、profile不匹配或未知schema均保留SavedData隔离，不改成默认弹，不静默丢弃。SavedData文件名不改，仍能找到旧飞行记录。
- 独立`radaraddon:munition`协议从1升至**2**，主协议353未动、未追加主通道包。快照弹种字段由byte kind改为**有界UTF弹种ID（128字符）+VarInt profileVersion**；接收端按目录解析本地kind，未知ID/profile明确拒绝。仍每批状态/删除各≤128。
- 本地快照record保留int kind以少改展示链路，`valid()`按目录验证，不再只认0/1。客户端拒绝同一逻辑UUID切换成另一种弹和错误类型实体套用姿态。新增注册的发行包也要统一核对独立通道版本/双端同包，不能依赖双方List顺序一致。
- schema2写入后，旧schema1版本的jar会隔离新记录；回退须恢复配套旧存档或另做反向迁移，不能承诺原地降级无损。测试前复制存档。

## Grok G1 接入步骤

1. 先读AGENTS、当前交接、[G1批次卡](2026-10-12-munition-grok-batches.md)及本卡。注册接口阻塞已解除；先做普通弹一个类别。高阻展开状态/曲线仍按批次卡单独冻结，不用临时速度补丁。
2. 清点选择弹种的实体Registry ID、全部挂架/手持/AI发射入口、旧推力/重力/位置写入、引信安全和爆炸方法、模型/尾迹。返回清单，不能只改一种发射入口后声称整弹种接入。
3. 新建该弹种只读profile（单位沿用批次卡，公式在封存核），在MunitionTypes追加一个完整definition；ID/kind不复用。用本文件中的两个G0条目作真实接入示例，不复制Runtime核心。
4. 在该实体tick最前面接`MunitionRuntime.entityTick(this)`；返回true时跳过旧物理。服务端尚未开启原型或类型未注册时保留旧路径。所有该弹种旧爆炸入口先接`interceptImpact`，保证只有Runtime提交爆炸；commit回调期间该拦截会放行一次。
5. 特效继续走统一客户端tick；不要在被接管实体分支补旧动力或粒子。检查新弹精确类工厂和原渲染器匹配，不把显示代理加入世界。
6. 跑下列回归，完成该弹所有发射入口的实机近/远飞行、切换与命中记录，再交GPT审查。独立通道版本、统一构建/部署由该批交付者处理；不要直接覆盖运行中游戏jar。

允许：新弹种profile/适配类、MunitionTypes新增条目、所选实体及其爆炸拦截、必要客户端绑定、测试。禁止：改0/1定义、重排身份、改codec/网络字段/线程模型/表示事务/地形置信规则、迁移外部CBC/TAOV原生弹。需要扩展核心时回交GPT，不能绕过约束。

## 验证与证据

- `python tools/ai/test_munition_registry.py`：40项。实际目录/codec/packet代码，临时插入第三定义kind300验证扩展与超过byte范围；覆盖重复键/类、未知子类、错误工厂、目录不可改、旧schema1迁移、schema2隔离与ID网络往返/未知ID及profile拒绝/批次界限。
- `python tools/ai/test_munition_runtime.py --jdk "C:/Program Files/BellSoft/LibericaJDK-17"`：66项存档/表示；`test_munition_farflight_runtime.py`：12项实际Runtime边界；`test_munition_client_fx.py`：134项含类型错配拒绝。均MC/Forge边界替身，不是游戏运行或专用服兼容证明。
- Forge `compileJava --offline`通过；完整reobfJar/sealCores及部署见文末。测试仍需Grok返回新弹种实机证据；不得把接口完成写成G1所有弹种完成。

## 发布

- 完整`reobfJar --offline`（含sealCores）通过；f/r/p.dat存在，Work及测试弹class未入包。13,015份源码/资源构建前后一致。
- 57,386,228字节，SHA256 `4EEED5089680113F89611C178173CBF09FB468A047C66EE62732A8030214833D`；源码差异在发行目录`g1-registry.patch`。
- 20:28已覆盖TAOV2 Sea Power、2.3c并复核同hash。海猴PID41804运行中，未替换其munition1旧包；新包暂存在发行目录，游戏安全退出后覆盖。专用服未部署。双端同新版、全退再开；不需重新入库。
- 文件级/替身与封存验证已做；真实游戏存档升级、双方协议握手及新弹迁移仍要实测，不能写成已经验证。
