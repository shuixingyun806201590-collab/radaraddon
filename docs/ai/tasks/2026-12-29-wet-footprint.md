# 海猴中雨和暴雨湿面原景测试

独立分支 investigate-wet-footprint-1229 从 d03c3082c482 接续。a45cec35dffb 已安装，SHA256 D1FC685D8667C7B14197942F5744DC5595C44FA49563F7E0A931C66E3DA333E0。旧包在海猴目录下 `.radaraddon-backups/early-warning-1.0.0-alpha-d03c3082c482-9AA3EE46-before-wet29.jar.backup`。仅替换海猴客户端，清单前后 251/251。

旧版按累计扫描数放开整体暗化，缺列和有效列间存在硬边。测试版按连续覆盖淡出，阴雨天光沿用原路径。草地保留反光，铺装保留积水边缘。内置云与光影合成都在逐像素分支前重建法线，过滤贴近顶部的竖面。未改雨幕、草层模型、配置或协议。

离线 reobfJar、sealCores、24,916 项 CRC、test_wet_ground.py、test_wet_lifecycle.py 和 test_pack_sky.py 通过。AMD 610M 上雨量 0.5 和 1.0 两路径的竖面均与同雨量关闭湿面一致。地面缓存抽取检查 14,290 次，最大 16 列/tick。脚本及结果在 D:/CodexBuilds/wetpatch29/。

按用户选择跳过 TK-017。此前 wet29a 零雨量作废。玩家在原场景确认暗框、黑线和草地亮度前不合线。若仍有黑线，在相同机位核对实际雨量、湿度与降水绘制状态，再单独切换雨幕确认归因。
