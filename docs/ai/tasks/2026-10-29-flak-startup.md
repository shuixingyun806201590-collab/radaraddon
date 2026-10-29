# CBC榴弹显示补丁导致启动停在CONSTRUCT

- Owner本会话GPT；工作树D:/5-package-20261021，release/0.1.4C-20261028；基线3a8fd986，修复源码5e4ef627989dceb5955b51b6b408e8549b321cd9。只改MixinFlakImpactVisual及必要验证/记录，不动其他会话。
- 玩家日志latest.log于20:40:59第606行起：InvalidMixinException @Shadow field level was not located in FlakExplosion，随后cbc_at构造失败，末尾ModernFix invalid loading state。截图停在CONSTRUCT与该失败一致，不能当普通慢加载或内存不足。
- 对编译CBC和海猴实际CBC执行javap：FlakExplosion没有level，父CustomExplosion$Impl有protected final Level level。两份jar hash不同，但此处ABI一致；实际CBC hash F6F6BD172E98525171B234499DFDAB008902D9028247819FA74C1108BA3B0E55。
- 修复：Mixin明确继承真实CustomExplosion.Impl并提供对应super构造器，删除错误叶子类Shadow；客户端显示桥、world检查、异常回退及取消条件保留。未禁用整个显示功能，不改服务端伤害/弹道/协议。
- 回归tools/ai/test_flak_mixin_linkage.py解析真实class字节码/注解/字段引用。旧901C包对实际CBC及libs CBC都失败（D:/5-flak-old-{runtime-abi,abi}.log），新包两者均通过（D:/5-flak-new-{runtime,lib}-abi.log）：目标父类、保护字段、注入方法、构造器和字段引用链接。这个验证不是完整Mixin转换器，也不等同启动成功。
- test_strafe_fx.py通过：生产预算/渐隐39、CBC签名、显示桥、深度与原服务端弹道文件保持检查；D:/5-flak-strafe-test.log。未重跑此前与本修复无关的全套；旧履带模拟超时等缺口保留。
- 完整reobfJar --offline/sealCores成功2m14s，28蓝图；D:/5-package-20261029-flak-build.log。0.1.4C、commit5e4ef627989d、dirty=false；全ZIP CRC、三份封存/无原文Work、mods.toml/Manifest一致通过。
- 产物build/release-candidates/0.1.4C-5e4ef627/early-warning-0.1.4C.jar，72,351,920 bytes；SHA256 25C4271F4F1D37C343D2385058B0750B1B528C6249BAD1925CADFCB2F735C714。同目录manifest/SHA256SUMS/deployment.json。
- 原游戏53144曾运行，未强杀；随后自行退出。两次确认无游戏进程、旧hash未变后，2026-10-29 20:48:14+08:00覆盖海猴；旧901C8DFB包核验备份radaraddon-backups/20261029-204813/early-warning-0.1.4C.jar，安装hash一致。
- 配置/存档/训练/录像未动。主373/履带4/ext7不变，联机同jar；专服未同步。真实重新启动/进入菜单/开战仍待玩家验证，不把编译和ABI守卫写成游戏通过。新测试/文档跟进不改变本包源码。
