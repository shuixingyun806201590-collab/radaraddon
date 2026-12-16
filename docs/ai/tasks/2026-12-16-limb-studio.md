# 步行机与步态编辑
执行 Codex，审查待实机对照。sead-dead 工作树 4ac4f4cc1。范围 limb、client/Limb、tools/ai/limb。保留多个会话的合线结果。
[用户设计](https://chatgpt.com/space/page_7e13e208bdf08191bb503a7d69c565ff)
验收涉及连按与移动、铰链限位、坡面转向、缺腿与补步、多人权限及交接、步态编辑与模拟、预设与蓝图。
## 操作
控制台点步态 / 分工，驾驶座和车长座默认 F9，可改键。选择腿、只看这条腿，拖脚掌调整外展和抬脚，Shift 横拖调前后，拖腿段绕关节弯曲，Shift 微调。复制到指定腿或全部，可保留各腿节奏。整机页调全局。试走、撤销、个人库与分工保留。R 指定落点，长按配滚轮摆腿。limb_drive 17，旧 .gait 和旧设计可读，新版设计需新版双端。

## 检查
javac -encoding UTF-8 -d build/studio-test -sourcepath src/main/java tools/ai/limb/StudioTest.java
java -ea -cp build/studio-test StudioTest
四铰链，循环关键帧，异常数据，四转六，四脚同刻请求，平地、坡面、村庄、台阶、转向、起跳、失腿等八个 100 tick 场景。实机仍需复查控制权转交、触手交叉、真实制动距离、仰俯视角移动持续操作、存档与拷贝。独立场地仅近似机身惯量、底部接触，结果不代表 VS 性能。

## 2026-12-16 交付
功能 d0c4e9c99，f26c074b2e52 已推并登记。通知城市、区块引擎和电台会话。电台 564ceceba498 与直升机 dbc4ada23e61 均包含此提交。海猴最终核对 2BF9AB81，161 个机械肢相关类与本次重混淆、封存成品逐字节一致，队列无遗漏。原始版本 7D6467CD 见 D:/CodexBuilds/releases/radio-formation-20261216-564ceceba498/。未同步专服。
StudioTest、check_motion、check_slopes、check_banks、check_brakes 和 192 组 MovingPoseTest 通过。四足反向横坡 18 的重叠指标仍见 0.0052。StudioTest 简化失腿场地 100 刻前进 2.57 格，未替代实机测试。仓库 workspace.py check 存在交接、索引与旧经验篇幅超限及历史链接失效，未做跨模块归档。

## 单腿直操复测
StudioTest 复核旧版迁移、畸形值、独立复制、四节转三节、落点参与规划以及八种场景。实机待测 F9 与改键、缩放和遮挡、VS 大坐标模型与关节对齐、着色器、控制站与 VMod 重载。仅取已载入机身方块模型，最大预览范围 49×25×49、1536 个机身方块、1024 个腿段方块。动态 BE 特效和未同步的段不复刻，缺段显示骨架。无额外加载票。

功能 cb9e51232a5c，合线 3c11d87c4d73。StudioTest 通过，8 场景各 100 tick，含旧版迁移、复制与异常值验证。reobfJar、sealCores 通过，清单 29/29。已推并通知城市、区块、RTS、呼叫电台。海猴 E2D5B9E3，旧包 8685419B 备份 D:/CodexBuilds/releases/limb-studio-3c11d87c4d73/previous-8685419B.jar。未同步专服，实际游戏待验。

## 轮廓编辑第二版
F9 默认单腿侧视。点右侧轮廓，拖绿色关节点、腿段或脚。试走切到全机，返回后可复制，应用机体提交。微调保留原参数。旧步态和蓝图兼容。limb_drive 18，双端同步更新。
涉及 limb、client/Limb*、LimbLance。准星使用同刻的相机采样和射线内的实体点，末端随前段实际姿态校正，碰撞后同步。日志 9085–9143 只有转向误差和蓄能中断，不能证明画面偏差的唯一原因。仍需复核实机视差、快速移动、网络延迟和单向关节。

交付 af1565b0dd76，已登记，通知电台、城市、乘员和区块相关会话。电台部署 f816be5001f1，SHA256 45ADEB69C7458204B232EADB78E71CA2A066F5D4429BF0B7EAAA91B0FFC5504C。与本树 a876671120ac 的源码树、166 个相关类一致，已核安装包和合线清单，无需重复替换。离线 reobfJar、sealCores、StudioTest、LegShapeTest、MovingPoseTest、ToolPoseTest 通过。15 组平地模拟，四节反折保持次关节弯向 78/80，其余 80/80。192 组移动模拟只检查模拟轴线与目标的偏差，不代表实机命中率。未验证真实客户端及专服。
