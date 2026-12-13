# VMod 履带预览时钟

海猴 a0abc28b6 的 latest.log 从 9204 行出现 TrackRenderer.preRender → wheelDistance → refreshRow → Level.getGameTime 空指针。VMod 1.3.0 蓝图预览有方块表，缺少真实世界时钟。先判 VS2ReflectionHelper.isLiveMinecraftLevel，预览按静态方块连接扫描，光照沿用调用方，真实世界仍按 20 tick 刷新。不要用捕获异常后跳过绘制替代修复。

e6df45467 的离线回归见 tools/ai/check_track_preview.py。实机需再看蓝图预览。另一个 Copycats.updateLight 触发的 FakeLevel.getChunkSource 异常属于独立调用栈。
