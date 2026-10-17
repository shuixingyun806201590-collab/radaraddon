# 远距导弹尾烟美化

- 执行/构建：GPT；审查：未执行；运行待验。用户授权大胆修改外观，沿用仅 GitHub、不测试/不部署。
- 工作树 D:/5-missile-trails，分支 feat/missile-trail-visuals，基线 integrate-20261014@e2e467dc。
- 现有 D:/5-deploy 中尾烟 v8 尚未提交且夹杂其他任务。本分支只摘取尾烟 packet/hint、桥接/注册；重写 renderer/history/publisher。不复制 AI、飞行/伤害等其他脏改，不直接改部署树。
- 技术卡索引无此条目；参考 munition-adapter-audit：服务端 powered 决定排烟，不调用旧推进逻辑，不因展示建立实体/区块票；只有编译不能称游戏通过。

## 证据与实现
- 原自绘尾烟：两张交叉硬边矩形，最远半宽 14 格；前三个采样段全橙色，火焰长度随导弹速度增长；没有时间插值，powered=false 时整条不画，40tick收不到数据直接删除。额外大粒子随距离可放大 18 倍。
- 新烟迹：面向相机的渐变柔边烟带、两侧不规则烟团，烟龄控制渐宽/上浮/漂散，80tick余烟寿命。短白热内芯、橙色外焰，长度限制 0.8–4 格，不按采样段数量拉长火焰。
- 2tick显示缓冲，不无界外推；时间戳拒绝重复/旧包，断样超过8tick或单次跳跃512格不跨接，发动机重启断开烟路。熄火只停止新烟，原烟继续淡出；无后续数据6tick内火焰消退。
- 粒子兼容钩子改为最多1.65倍，不再18倍放大；不额外按包喷一遍粒子。保留近距原粒子，远距主要由自绘烟迹承担。
- 全局最多96条轨迹，每条64点；最近2048段参与透明排序渲染，最多128段带烟团；最少粒子设置关闭额外烟团。相机相对坐标，避免远世界浮点抖动；深度测试保留，换世界/退出清理，渲染异常节流报告。
- 服务端每2tick从既有 ActiveMissileIndex 读样，每玩家最近最多64枚、范围2000格；同轮跨玩家复用样本，发powered=false通知熄火；fleet用弹尾而非弹心。渲染不依赖客户端实体/区块，未改变服务器是否继续模拟该弹的规则。
- 既有 munition 注册0/1不变，添加2=MunitionTrailPacket，协议7→8，与部署树现有v8字节布局一致；不改主/fleet通道，未导入其他未提交协议改动。

## 待验与合并说明
- 编译通过；依用户不用测试，不跑自动化/游戏，不声明画面或帧率已实测。
- 游戏待验：近/远、侧看/沿弹轴看、垂发转弯、掉帧/断包、熄火/爆炸余烟、多人/跨维度、最少粒子、透明水面、ImmediatelyFast/光影、多弹齐射。
- 集成到 D:/5-deploy 时保留本版同名尾烟类，MunitionNetwork 保持 v8/消息2，ServerEvents 在索引刷新后仅调用一次 publisher，客户端仅 installTrail 一次。该树已有未提交同名文件，不能盲目整树覆盖或直接覆盖运行 jar。

## 构建交付
- 源码 `7c4a4f8fe5e1`；完整 reobfJar --offline 成功（1分52秒），含编译与 AES-GCM sealCores；使用该基线正常封存工具，没有使用旧版封存覆盖。
- jar 59381534 字节；SHA-256 `d5556b513386d92e13256e6f7c294b0d63afb862848c01bd4ab726fffeba4c74`；内嵌 commit=7c4a4f8fe5e1、dirty=false。f/r/p.dat齐全，无Work.class，尾烟渲染/发布/数据包类齐全。
- 候选 D:/5-missile-trails/build/release-candidates/missile-trails-7c4a4f8f/early-warning-1.0.0.jar，仅供整合者核对；不是当前部署树全部脏改的替代包。
- git diff --check、文档预算/链接检查通过；GitHub 分支 feat/missile-trail-visuals。未合整合线、未覆盖三包、专服未同步，游戏/光影/帧率待验。
