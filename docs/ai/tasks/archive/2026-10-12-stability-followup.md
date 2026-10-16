# 已发现的稳定性待验事项

- 状态：网络编号已改代码，实机未验。其余三项仍未修。owner：Grok / 仅网络编号。
- 证据基线：2026-10-12 检查，海猴 jar / 本地 build jar SHA256 B3736B403474618B77E44A8A7C1A9C6919C1A1B8AF49EFBAEDB3C57F2EA0274F，57,051,205 字节；主协议当时 353。
- 本次仅整理记录；后续运行版本必须重新核对，不能沿用这个 hash 当成当前事实。

## VMod 预览
已拆独立卡，owner 待指定：[VMod/Copycats](2026-10-14-stability-vmod-copycats.md)。本卡不再修预览。

## 类加载
已拆独立卡，owner 待指定：[类加载复测](2026-10-14-stability-classload.md)。本卡不再修类加载。

## 手办数组越界（已有修复代码）
- 10/07、10/08 的 DsFigurineBake 越界：交接称 10/08 已修，当前写入前有数组边界保护。
- 下一步：拓印时改变船壳，验证不崩并检查结果完整性；运行未验。

## 网络编号超限（更正前次统计，优先处理）
- 2026-10-12 工具核验：源码和上述 build jar 字节码均有 257 次顺序注册，编号 0–256。先前漏算完整包名 AamConeDebugPacket（编号 173），误报 256。
- 尾包 PeekCamRequestPacket 编号 256，低 8 位与编号 0 的 SetGuidanceModePacket 冲突；本地 Forge 编解码按低 8 位处理。
- 2026-10-13：`PeekCamRequestPacket` 从主通道末位移到 `ExtNetwork` 末尾，0–255 的顺序未重排。主协议 353→354，ext 协议 1→2。注册超过 256 会在启动时抛错。`test_workspace.py` 6 项通过，主通道计数 256。`compileJava` 被别人正在写的 `DsBlueprintService` 挡住，未打包。游戏里的冲突仍未复现。
- [经验与计数陷阱](../../../../工作经验/lessons/network-capacity.md)。
