# TAOV 与 ControlCraft 反编译参考资料

## 当前研究：用户实际安装版本

2026-10-25 按用户提供的两个 jar 重新完整反编译顶层归档内的 Java 类：

- [TAOV 0.7.21](taov-0.7.21/README.md)：2,273 个 class，1,844 个 Java 文件。
- [ControlCraft 2.25.6](controlcraft-2.25.6/README.md)：1,176 个 class，807 个 Java 文件。
- [技术主卡](../../tasks/2026-10-25-taov-controlcraft-ai-study.md)：敌人生成、决策、武器、飞机/舰船物理控制、radaraddon 接管、训练与下一步改进。

这里的“完整”指上述 jar 顶层 class 的来源覆盖；内部类合入外层 Java，因此文件数不相等。未递归反编译内嵌依赖 jar，未复制全部贴图/声音，未宣称反编译文本能直接编译或等同作者源码。完整原 jar 清单、提取资源、字节码与校验范围见各版本目录。

两项元数据都声明 All Rights Reserved；保留原作者信息。本次按用户要求存入现有私有项目作研究参考，不改变第三方许可。ControlCraft 的[公开上游](https://github.com/Rew1nd-dev/Control-Craft)与 TAOV 的[作者发布页](https://www.curseforge.com/minecraft/mc-mods/taov-core)仅供溯源；代码结论以本次 jar 为准。

## 历史局部归档（保留，不用于冒充当前版本）

按用户 2026-10-25 的要求，从 D:/5 现有反编译目录上传；只读参考，不纳入 radaraddon 的编译或打包。

## 内容与来源

- `taov/helm/`：`D:/5/taov_decompiled` 内的 13 个 Java 文件，涵盖玩家舵机、控制上下文与浮力附件。原始 jar 版本未在该目录内得到确认，不依据当前运行包猜测。
- `taov/news/`：`D:/5/_tmp_taov_news17/src` 内的 5 个 Java 文件，为经济日报/新闻界面相关补充；原始 jar 版本同样未确认。
- `controlcraft/`：`D:/5/_cc_decompiled/src` 的 Java 源文件及原始 `summary.txt`。该摘要注明输入 `D:/5/libs/controlcraft-2.24.13.jar`、反编译器 CFR 0.152；摘要说明的是该来源记录，不代表当前游戏中的版本。

TAOV 是局部提取，不能视为完整源码；ControlCraft 也仅保证上传本地现有文件，不宣称已复原全部上游源码。反编译代码可能包含无法编译的结构，未作语义修复或编译验证。

## 文件校验

`manifest.json` 记录逐文件来源、字节数和 SHA-256；`SHA256SUMS` 提供相同文件的校验清单。源码与来源文件按字节核对一致，目录内 `.gitattributes` 禁止 Git 自动转换源码换行。

保留原有包名与代码。原始 class、运行 jar、游戏存档、配置和其他临时目录未上传。第三方内容的权利归原作者；本归档不赋予额外许可。
