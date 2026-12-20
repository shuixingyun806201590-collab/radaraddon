# 海猴步兵动作

技术卡索引已查，无对应的士兵动画技术卡。本次整理 [局部骨骼与位移](../../../工作经验/tech/TK-INF-rig.md)。

## 实现与边界

- 以 84d373924 开工，b7c675867153 做渲染层、索降与动作回归，合入天气 6c392cac2491。edf8a9f0694a 修正卧姿武器和急停，290afe7089ea 保留天气交接。相对 cdfc20f13 无其它玩法差异。
- 步频仍用原走距系统，速度差驱动转身、急停和头肩姿态。卧姿分开处理持枪与站姿胸口朝向。索降不再把阶段号当作连续的帧时间。动作叠加不写回基础剪辑。
- 无新增协议、AI 决策、物理碰撞或蓝图改动。预览是脚本输入下的模型离线渲染，不能证明游戏实际跑过这些动作。

## 核验与交接

- SoldierMotionCheck 加 -ea，20、40、60、120、240 帧、重复绘制、跳帧、急停、俯卧、绳降循环、落地通过。test_heli_lift.py 通过。GrenadeAttachmentChecks 检查 928 帧、27040 次断言，最大误差 0。
- test_soldier_rules.py --no-mutants 在对照树和合线树均为 16582 过、2 项失败，分别是 FrontPlatoon 假玩家过滤与 SiegeSoldier 分组源码约束。未改这两处。
- 离线 reobfJar + sealCores，海猴已装 B6E75B217226ABFFBC3414844AAF302ACA6F9AB4DB5A28C13B158A7985C3F9CC，上版 BDAC8170。重启后实测转向、探身、快慢步切换、机枪与肩扛兵卧姿、绳降接地及斜坡。未部署到其它整合包或服务器。五类模型已做离线侧视抽查。
- 工作树 C:/workspace/ew-soldier-1220，分支 integrate-soldier-motion-20261220。外推因 GitHub DNS 失败，D:/5 只读，队列只在独立树镜像补登，未能列出活跃会话，未通知。合线前从海猴 radaraddon-jar-backups/soldier-motion-290afe7089ea 中的 bundle 导入本分支，再在主仓库登记。不要回退天气或已装动作。
