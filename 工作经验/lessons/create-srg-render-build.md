# Create 生产依赖命名与渲染构建

触发：2026-10-27 整合舰载弹射/拦阻后，实际本地 Create 0.5.1.j 为 SRG 命名，9 个 Java 错误；来源与证据见 [发布卡](../../docs/ai/tasks/2026-10-27-release-0.1.3.md)。

- 先用 javap 查看实际编译依赖，不能照开发版 API 假定默认方法可用。IBE.newBlockEntity 在本地编译接口上为 abstract；使用真实对应实体工厂，保留 START/master/null 的已有生成约束。
- SafeBlockEntityRenderer 的 SRG m_6922_ 为 final。单纯在子类补 Mojmap render 可能编译，却在 reobf 后覆盖 final，不能作为修复。此次四类直接实现 BlockEntityRenderer 并保留 hasLevel/AIR 门；确认没有其他继承方法依赖。
- 修复前真实构建失败；65d33cff 完整 reobf/seal 构建通过。游戏显示及加载仍待验，不能将编译等同运行。
- Windows 美术生成逐字节检查可能因 CRLF 或 PNG 编码差异失败。保留原失败，另比对规范化文本、解码后像素及几何，不覆盖美术源文件或宣称原检查通过。
