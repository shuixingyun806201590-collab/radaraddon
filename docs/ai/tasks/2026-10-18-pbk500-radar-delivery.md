# PBK-500 与雷达交付记录

2026-10-18；执行本会话 GPT。用户最终指示“做进游戏吧，上传 github 就行”：已完成游戏代码与资源接入，上传功能分支，不覆盖运行整合包。

## 源码

仓库 https://github.com/shuixingyun806201590-collab/radaraddon ，分支 `feat/pbk500-assets-gameplay`。

- PBK：`6a96e80c292438922ef8d620cb3f43fa9d256dff`，挂架、母弹、子弹、粒子与游戏伤害逻辑。
- 雷达：`26f1ed20932b8aa37109398cdca3c32eedff31a8`，新版高设备舱、独立阵面转向/俯仰/收放；五种方块、设置保存同步、舰载拼接、已有 AESA/机载雷达控制台接入。
- 后续文档提交不改变上述构建身份。未合并主线；独立审查、真实客户端/专用服/VS 实测 NOT_RUN。

## 最终构建

雷达加 PBK：`reobfJar --offline` 成功，含 sealCores；耗时 1m51s。构建元数据 commit=`26f1ed20932b`、dirty=false、seal=aes-gcm、指纹 c1cd4be4。

本地存档 `D:/5-pbk500/build/deliveries/radar-pbk500-26f1ed20.jar`，60,633,562 字节。
SHA256 `3a28d1b78b4cf9988a2f53a0e35fd76c72cdb3016c600a3c666cb97e330ff1ca`。
ZIP CRC 通过；15 个 array 类已入包；seal/f.dat、r.dat、p.dat 存在；三个内核 Work.class 明文均不存在。日志 `build/array-sealed.log`。

PBK 单独候选存档 `D:/5-pbk500/build/deliveries/pbk500-6a96e80c.jar`；SHA256 `d7d6d721e2e3076b402de53a220e4953a427fab8ee3d5ae079868acd63c322bf`；干净源码 6a96e80c，构建封存/CRC 通过。

候选 jar 只在本地保留，未创建 GitHub Release。共享交接已撤回基线中的 V3 冲击波美术，因此不能把本功能分支候选直接替换运行包；应由整合线选取功能提交后重构建。

## 验证范围

- 雷达生产类替身：姿态/NBT/消息/拼接 121 项，伺服/启停/索引/存档/VS 接口 15 项，通过。
- PBK：数学/装甲 61 项、生命周期 16 项、旧挂架回归 6 项，通过。
- 两套游戏模型与可编辑模型逐顶点对照、动画解码、资源校验通过。测试不是 Forge/VS 实机。
- 爱国者自由极端角度不约束舱体碰撞；面板视觉倾斜不改变方块格碰撞；装饰件扩展不会额外增加雷达距离。

## 可编辑资源

- [雷达包](../assets/fixed_array/Patriot_radar_and_naval_array_models.zip)：SHA256 `2c5fd0c58aa0fd5f31b687619a07357d73c9c2c5fdf6ac77ae7deab9b48b5068`。
- [PBK 包](../assets/pbk500/PBK500U_models_animations.zip)：SHA256 `cea65a0156f25bb606d5fde956bea6d46890504528b1438ef3cb41e35fd15a81`。
- [雷达使用说明](../assets/fixed_array/README.md)。预览是离线模型渲染，不是游戏截图。
