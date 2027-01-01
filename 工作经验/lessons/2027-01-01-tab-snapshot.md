# 联机进入创造页时注册项缺失

01-01 · Codex / cannon1230 · integrate-cannon-1230@11189303d1a2。仅客户端，协议不变。

海猴 14:19:45 客户端报 Registry entry not present。先对本次启动的调试日志分组。17250、19966 行已注册同名方块与物品，25788 行服务端握手列表没有 crystal_clear，25990–25992 行同步快照。26938 行物品查询插件已报物品组构建失败。29430 行打开创造背包再读失效条目时退出。摘录见 D:/CodexBuilds/cannon-delivery/creative-registry-0101/diagnosis.txt。

只修自定义列表仍会在完整背包失败。隔离第一次在 1.3.3 追加回调处复现，第二次在实际 1.3.11 验出 DataGenContext 包装。集合按次过滤，原表不动。追加回调仅保护该命名空间，直接条目查 isPresent，包装条目核对当前物品表。图标单独检查铜壳方块与物品。没有附属时不要求目标类存在。

TK-017 glass-tab-1798785538008388293 使用客户端相同版本的附属与注册库，私有世界临时移除物品键并刷新引用，恢复后再开创造页。保留记录 D:/CodexBuilds/cannon-delivery/creative-registry-0101/glass-tab-1798785538008388293.txt 和同目录 LodCheck.java。测试辅助类、内嵌测试依赖未进正式包。原多人服未复连。
