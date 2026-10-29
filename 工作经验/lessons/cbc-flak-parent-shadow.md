# CBC FlakExplosion父类字段不能作为叶子Shadow

检索：CONSTRUCT卡死、MixinFlakImpactVisual、Shadow level not located、cbc_at构造失败。来源[启动修复](../../docs/ai/tasks/2026-10-29-flak-startup.md)，源码5e4ef627。

- 真实玩家20:40:59启动日志报上述致命Mixin错误；不是ModernFix stitcher后续警告导致，也不是截图低内存占用说明内存不足。
- FlakExplosion继承CustomExplosion.Impl，level字段在Impl。没有refmap也不能靠随意改SRG名字解决；先javap实际运行jar，不能只看CBC方法签名存在。
- 此次Mixin直接继承Impl，使用真实protected字段和构造器，取消错误Shadow。保留显示入口及异常回退，不删除伤害或禁用整个补丁。
- 修复前后真实编译class链接守卫旧FAIL/新PASS；完整发行构建通过。守卫未启动完整Mixin转换器，真实游戏重启待验；任何报告应保留这一区别。
- 回归入口tools/ai/test_flak_mixin_linkage.py <mod jar> <实际CBC jar>。库与实际CBC包hash不同，即便此处ABI一致，也应分别核查。
