# TAOV 与 ControlCraft 本地反编译参考资料

按用户 2026-10-25 的要求，从 D:/5 现有反编译目录上传；只读参考，不纳入 radaraddon 的编译或打包。

## 内容与来源

- `taov/helm/`：`D:/5/taov_decompiled` 内的 13 个 Java 文件，涵盖玩家舵机、控制上下文与浮力附件。原始 jar 版本未在该目录内得到确认，不依据当前运行包猜测。
- `taov/news/`：`D:/5/_tmp_taov_news17/src` 内的 5 个 Java 文件，为经济日报/新闻界面相关补充；原始 jar 版本同样未确认。
- `controlcraft/`：`D:/5/_cc_decompiled/src` 的 Java 源文件及原始 `summary.txt`。该摘要注明输入 `D:/5/libs/controlcraft-2.24.13.jar`、反编译器 CFR 0.152；摘要说明的是该来源记录，不代表当前游戏中的版本。

TAOV 是局部提取，不能视为完整源码；ControlCraft 也仅保证上传本地现有文件，不宣称已复原全部上游源码。反编译代码可能包含无法编译的结构，未作语义修复或编译验证。

## 文件校验

`manifest.json` 记录逐文件来源、字节数和 SHA-256；`SHA256SUMS` 提供相同文件的校验清单。源码与来源文件按字节核对一致，目录内 `.gitattributes` 禁止 Git 自动转换源码换行。

保留原有包名与代码。原始 class、运行 jar、游戏存档、配置和其他临时目录未上传。第三方内容的权利归原作者；本归档不赋予额外许可。
