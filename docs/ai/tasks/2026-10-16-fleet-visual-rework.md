# 舰载模型与水雷运行返修

- 执行/构建负责人：GPT，用户本会话直接要求返修；独立审查待安排。
- 源码基线：feat/naval-weapons-integration@b7563dee；与已部署32bf9c15的fleet模块核对无差异。
- 交付：仅上传GitHub；不启动游戏测试、不覆盖三包。编译与源码检查结果单独记录，不声称游戏通过。
- 技术卡索引：本工作树命中项无；已读naval-model-integration经验。

## 必交范围

1. 触发式水雷、小车比例贯穿轨道和投放实体；离轨/入水运动平滑，水面浮动、锚定不过度跳变。
2. 航空水雷交互断连根因修复，浮起行为与客户端插值；保留原注册ID和归属/存档读入。
3. 旋翼重叠面闪烁、粗糙轮廓返修，细化桨毂、根部连接和叶片；保持功能、旋转轴和扫掠尺寸。
4. p15_launcher去掉底部长方体。
5. Mk41八联装、3S14以及双管外观填满既有占地，单管不扩大；舱盖、装填弹、发射点同步换算。
6. KH31P绕弹轴45度，逐弹核对挂架接触/翼片间隙，保持出弹与飞行姿态一致。

## 定位证据

- 海猴logs/latest.log第8977行：2026-10-16 20:53:21，tried to attack an invalid entity；截图为同样踢出消息。NavalMineEntity继承AbstractArrow，且isPickable=true；不可通过关闭全局校验规避。
- 原始旋翼生成器的leading edge、amber条与主体存在共面外表面；客户端水雷tick仅baseTick后return，继承箭的直接位置更新。
## 本轮实现

- 水雷改为Projectile，发射暂存/还原同步适配；保留Registry ID和Owner/Naval存档字段。左右键不再属于原版禁止攻击的箭类别，没有取消服务器非法攻击校验。
- 位置和朝向客户端插值；服务器重力、入水阻尼、浮力、横向锚定弹簧。MK62按用户玩法要求上浮、逐渐回正，稳定10秒武装；提示词同步修改。锚座以阻尼重力下降至已扫描底面，绳长连续变化。未知块不授权武装。
- 轨道雷体由2/3恢复为1倍原模型（直径约1格，比旧轨道版大50%），手放和离轨一致；不放大轨道一格节距，避免相邻雷体互穿。MK62展示/挂载/实体统一放大25%。小车二次加速、挡块缓动，离轨速度0.05格/tick连续接上。
- 11款旋翼及2个旧别名重建：16段渐缩叶片，前缘/蒙皮/尾缘分区，独立色带、轴承、细连杆、轮毂螺栓；原尺寸、接口和动力代码保留。更新图标、预览。
- P15发射箱去掉矩形底框和侧面小盒，保留四个落地支脚；源模型副本与清单摘要同步。
- Mk41八联装外界5×3×8，3S14为既有4×2×10（甲板根向下9格），玛瑙双管底座外界3×3×10。双管筒体/盖子保持圆截面；外壳、弹位、抛盖、发射点共用变换，弹药本体保持飞行比例。单筒、长钉精细碰撞不扩大。
- KH31P、KH58、LD10、AIM54、AIM260、R37M转45°并反向补偿吊耳；鱼叉/KH38只转翼面，保留进气口/光学头。挂载高度、发射中心、库存/飞行模型共用处理。
- fleet独立通道8→9，主357不变；将来安装时客户端/服务端必须同包全退重进。本轮不部署。

## 检查证据与边界

- 初轮compileJava通过（49秒），无新增编译错误；最终封存构建结果见下方发布记录。
- `fleet_geometry_bounds.py`从生产Java读取立方体与父级变换：Mk41原外界3.45625×2.59625×7.665625、3S14为3.76×1.97×9.58、双管2.62×1.55×9.526。修正与碰撞使用同一空间口径。
- 视觉预览见 [旋翼细节](../previews/original-rotors/rotor-detail-reworked.png) 与 [全系列](../previews/original-rotors/rotor-series.png)，是导出几何预览，不是游戏截图。
- 用户要求不用测试：未启动游戏、未运行测试套件；独立审查未执行，不填审查通过。
- 文档检查唯一失败为基线已有的naval-model-integration经验3445字节超过3 KiB；本轮新增经验2149字节、索引6091字节，未改动其他任务旧经验。
- 待游戏验收：航空水雷左右键、旧水雷存档、轨道跨段与入水、多人位置同步、旋翼不同视角闪烁、各发射器四朝向/CBC/VS、实际出弹与挂载间隙。
- 经验：[水雷与旋翼返修](../../../工作经验/lessons/fleet-visual-rework.md)。

## 构建环境差异

- 首次完整构建在compileSealtoolJava失败：本工作树tools/seal是D:/5共享junction，期间新增的obf源码依赖ASM，且SealJar已切换EW14外部密钥接口；本分支仍是旧封存/解封口径。没有混入EW14或修改共享工具。
- 本地隔离使用D:/5-blueprint-verify/build/classes/java/sealtool的既有旧SealJar.class（同旧口径构建曾成功），复制到本树build/legacy-seal；仅build内init脚本切换sealCores工具classpath，保留reobfJar和sealCores全流程/解封自检。工具含既有私有材料，不提交或打印内容。

## 发布记录

- 源码：feat/naval-weapons-integration@ad055bfd262f（主体a6c9a935；补入水姿态连续性）。
- `reobfJar --offline --init-script build/legacy-seal.init.gradle`：BUILD SUCCESSFUL，1分27秒；sealCores及工具内置解封检查通过。常规Java编译77项已有警告。
- 包：58947392字节，SHA-256 `855cba04d2d0d5e3469062a8061c78314edee99007a1dff24626e7dff3cac779`；build.properties提交ad055bfd262f、dirty=false。f/r/p.dat齐全，所有*Work.class均不在jar内。
- 本地候选保存在`D:/5-naval-integration/build/release-candidates/fleet-visual-ad055bfd/early-warning-1.0.0.jar`。
- 交付范围为GitHub分支源码、模型和文档；不合整合分支、不覆盖三包、不启动游戏。运行与独立审查仍待验。
