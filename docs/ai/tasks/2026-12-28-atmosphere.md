# 远景氛围与外部光影共存

rivers，海猴 integrate-atmosphere-1228，沿 integrate-flow-1228@3305d19d7，含实装 a2d60db6d3ea。开工含实装 222/222。

- 沿用奇观 d1e3135bf3a4。仅做客户端视觉，保留取色、预测、缓存版本、存档与网络。
- 内置远景采用当帧太阳、云影、陡坡岩层、林冠与冷暖大气。外部包独占雨雪，模组在包后合成天空。保留现有音爆与 GUI 修复。
- 对照 Downloads 中 BSL v8.4.02.2、Complementary Unbound r5.5.1、Photon main 与 Helian-MMCO v1.3.0 Sundial Lite edit。原件只读。
- 验证区分源码核验、离线图形验证及 TK-017 实测。保持海猴的光影选择和插帧设置。

## 实现范围

- 功能 d515b2221162、2aab31badee4、cda016664920。无包时复用世界太阳方向与现有法线，平原移除按高度取周期的条纹，移动云影保留独立开关。陡坡采用带足迹衰减的岩层和裂隙，减轻奇观岩石褪色。林冠顶面、侧面分别着色。见[设置](../SHADER-PACKS.md)。
- 开包时在世界颜色最终合成后加两层轻量云、云内照明、闪电及高空天光。使用原有风场比例、雷暴事件和远空交接，不重复开启未用光影时的体积云管线。用只读原版、DH 和私有深度确定遮挡。无 MRT 写入，保留目标 Alpha 和各颜色槽混合，外部包负责雨雪。
- `packprime` 可选模式下，Terrain 深度 0 是主动让位。新用例在 2aab31bad 复现失去前景云，cda016664920 通过。BSL 和 Complementary 首测的两公里细闪电有断点，改按屏幕导数限制芯宽。交替旋转噪声层以减少高空格纹。

## 构建和独立检查

- 单 worker 离线 `reobfJar` 含 `sealCores`，默认 768 MiB 首次编译内存不足，仅构建进程改用 2600 MiB。终版 cda016664920 干净封存，SHA256 `B92C2FB4C74D65E015B8CC59779057D878F6729C444732A6E28B92A45B915FC0`，24,696 项 CRC 正常。
- AMD Radeon 610M，GL 3.3 离屏 `FarMeshShaderReview` 292 项。固定 XZ 扫 49 个高度，平原亮度差 0、陡壁 0.08750，向阳 0.5404、背阴 0.4563，云影 0.4833 至 0.5363。合成样本不代表游戏帧率。
- `test_pack_sky.py` 在 RGBA8、R11F_G11F_B10F、RGBA16F 检查云、闪电、深度和交接。晴至雨覆盖均值 0.120 到 0.636，云层亮度 0.832 到 0.383。FX 编译 9 组、像素 50 项，GL 4.0 独立槽位状态 256 组通过。`test_atmosphere_packs.py` 验四份原 ZIP。

## TK-017 终验

2026-12-28，WSL HseBench 统一池，Forge 47.3.32，Oculus 1.8.0、Embeddium、DH、VS2，llvmpipe 960×540。私有池副本仅让客户端多复制 shaderpacks，玩家在线守卫、两槽限制和回执均保留。临时世界开启 legacy FarMesh，外部包关闭自身云。无包终验单独设 `meshArtCloudShadows=true`。所有新包回执均核对 B92C2FB4 完整指纹，场景结尾抓图 GL 错误均为 0。

| 场景组 | 任务 | 图 | 包后绘制帧 | 含闪电帧 |
| --- | --- | ---: | ---: | ---: |
| BSL | atmbsl02 | 15 | 181 | 16 |
| Complementary | atmcomplementary02 | 15 | 181 | 19 |
| Photon | atmphoton01 | 15 | 181 | 15 |
| Helian | atmhelian01 | 15 | 181 | 20 |
| 无包 | atmnone02 | 15 | 0 | 沿用原体积云，204 帧 |

- 实拍晴、雨、定时雷暴、背包、暂停、远景设置及三次返回、Y 1260/4200、音爆、斜阳俯视、Y 6100 向北夜景、雪原。四包雨雪可见，GUI 返回未见黑屏。模拟锥体状态送正式音爆渲染器，五组末帧绘制与提交批次都是 13，未见黑洞。未实飞或测 Windows 显卡帧率。内置天气在临时切换为雪原后仍以雨丝为主，此次未改内置降水判定。
- 本机原图与证据 `D:/CodexBuilds/atmos1228/index.html`、`probe/runs/<任务>/{receipt.json,checks.txt,screenshots/}`，驱动 `probe/Board.java`。同配置旧包 Photon 对照 `atmphotonOld01` 也有 15 图。旧版关闭包内云时高空缺云，新增云与闪电现可见。
- 额外发现斜阳俯视图部分海面有接缝和水下竖切面。原包 A8E74B3F 同机位亦有切面，旧、新拍摄时已绘制地形部件为 7 和 20。日志均出现 `Unsupported DH projection convention`，未判定为切面根因。保留原有接管逻辑，未改水面与 DH 预算。

## 部署

仅海猴 `early-warning-1.0.0-alpha.jar`，18:42:13 原子替换，安装前后 223/223，前版备份 `C:/Users/3k9s/CodexBuilds/rivers/backup-atmos-20261228-184212/early-warning-1.0.0-alpha-A8E74B3F.jar`。保留原光影选择、插帧和客户端配置。安装后回查配置短指纹 EE5EA1C6、9A50DB65、96D1E95C 与独立附件 8E6B4C52 不变。测试池已释放。
