# 11-06 最新整合发行与海猴覆盖

- Owner本会话GPT；用户授权拉最新、打包并覆盖海猴。工作树D:/5-package-20261021，release/0.1.5.4-20261105；clean树合入origin/integrate-20261014@73f5d1ed5，生成源码b3a5c3e2879b16a66a249df3898c233ec0b68e00，无冲突。版本0.1.5.4，不改生产代码/依赖、不动其他会话工作。
- 本轮含攻城S0–S4a/S8、SOLDIER-1、光束近防/光矛、反装甲集束弹与飞机投放、起重机/绳索/城市/投弹瞄准等已合更新，不代表每张卡整层已实机验收。
- 完整reobfJar --offline+sealCores通过2m28s，32蓝图；D:/5-package-20261106-build.log。无编译错误、108警告；干净源码b3a5c3e2879b、0.1.5.4、全ZIP CRC、三内核封存/无原文Work、mods.toml/Manifest版本一致通过。
- 14组相关专项初跑11通过，GA-CBU因其Java子进程主动移除JAVA_TOOL_OPTIONS而输出GBK、脚本固定UTF8解码失败。原失败及native重跑失败保留；以JDK_JAVA_OPTIONS显式UTF8重跑完整行为/变异后55通过0失败（D:/5-package-20261106-utf8jdk-test_ga_cbu.py.log），未改测试判据。因此12组最终通过/补跑通过。
- 两组未通过：test_light_lance.py为153检查过/1资源逐字节检查失败，test_light_lance_anim.py为169过/同一资源复现失败。生成器plan产生51文件，原始47字节不一致；补充逐项规范化换行文本/精确解码PNG模式尺寸像素比较，51文件内容均一致（D:/5-package-20261106-lance-portability.log）。没有重生成/覆盖资源，不把两组原测试记PASS，完整渲染/视觉待验。
- 其余通过覆盖旧AI恢复、座椅玩家、光束近防/ECS、城市炮位、反装甲集束、攻城规则/接线、步兵、Norden与绳索攀爬。D:/5-package-20261106-tests.json及test_*.py.log；攻城/步兵含离线模拟，Norden含27个变异，不能以断言总数当游戏场景。旧测试缺口未全量重审。
- 攻城测试生成10份已跟踪预览和2份新预览。初始树clean，核对仅这些预览改动后逐文件核hash保留build/test-generated-previews/20261106-b3a5c3e28（含manifest），只恢复这批测试生成的已跟踪文档，将两份新图移出源码目录；未覆盖其他会话。Jar在生成预览之前已写入dirty=false，生产源码未变，后续树也clean。
- 产物build/release-candidates/0.1.5.4-b3a5c3e28/early-warning-0.1.5.4.jar，85,985,110 bytes；SHA256 093399F8F6BA1D0491D17C4CB440BCEC8E8C9D42A7999842E2C6395EEB982EA6。同目录manifest.json/SHA256SUMS.txt/deployment.json。
- 原包B1F679B17D47F3C153683F8BC95C2B9148FFCACCA64834B1B5992AC2446A94B5已核验备份海猴radaraddon-backups/20261106-155421/early-warning-0.1.5.4.jar，同目录atomic-old.jar亦一致。核对旧包无并发变化及暂存hash后，2026-11-06 15:54:22+08:00原子替换海猴mods包；安装hash一致、mods仅一份本模组；当时无游戏进程，未杀/启动进程。
- 配置/存档/训练/录像未动。主376/radionet4/track6/ext13等见manifest。专服未同步；所有端同jar重启，真实游戏玩法/渲染/性能/网络同步运行待验。回退全退后恢复上述B1F备份。
