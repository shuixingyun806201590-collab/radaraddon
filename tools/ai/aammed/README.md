# 中距主动双型单实例验图

在源码工作树根目录，用 JDK 17、仓库的离线依赖和本树刚生成的封装包。构建前按共享清单核对分支。完成分流与两份参数表的单测后，才运行最后一行。

```powershell
.\gradlew.bat --offline -I tools/director/test_export/classpath.gradle directorClasspath reobfJar
python -B tools/ai/test_medium_radar.py
python -B tools/ai/aammed/check_assets.py
$candidate = "build/libs/early-warning-0.1.7.0.jar"
python -B tools/ai/aammed/pack.py $candidate
wsl.exe -d HseBench --cd /mnt/d/CodexBuilds/aammed1229 --exec bash tools/ai/aammed/run.sh
```

`$candidate` 指向正式候选包。探针只附到 `build/aammed/check-aammed.jar`，禁止部署此副本。脚本检查玩家和两个槽位，忙时退出。全程只提交一次 TK-017 任务，单个客户端和单个临时世界，不重试。原图由 `Screenshot.grab` 顺序生成，写完后再通知驱动收图。

- 01–04 用真实空挂架装填，侧面和斜视上一型、下二型，正面左一型、右二型。核对挂点、翼尖、色环和贴合。
- 05–08 用已注册的飞行实体和渲染器，固定姿态便于对比。侧面上一型、下二型，正面分别对准弹轴，背面左一型、右二型。此场景未发射，不能据此断定实际飞行、光影或远距切换表现。
- 09 原生物品栏左一型、右二型。10 在同一界面额外用物品栏渲染流程放大两份真实物品。

`build/aammed/latest` 记录任务号。查看 `build/aammed/<任务号>/<任务号>-screenshots/` 中的十张 PNG。脚本自动检查探针结果、拍摄顺序、文件头尾、分辨率与重复帧。缺面、错贴或穿模仍须逐图确认。
