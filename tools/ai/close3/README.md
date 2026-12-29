# 三型单轨实机检查

从本源码工作树根目录执行。先通过单测和合线核对，正式候选包构建时加上 `-I tools/director/test_export/classpath.gradle directorClasspath`，复用同次构建的编译路径与重映射表。`$candidate` 指向该工作树封装后的正式 jar。

```powershell
python -B tools/ai/close3/pack.py $candidate
wsl.exe -d HseBench --cd /mnt/d/CodexBuilds/cm31229 -- bash tools/ai/close3/run.sh
$id = (Get-Content build/close3/latest).Trim()
python D:/5/tools/ai/workspace.py log "build/close3/$id/$id.log"
```

`pack.py` 只在 `build/close3/check-close3.jar` 副本追加探针，禁止部署。仅在独占窗口运行。玩家在线或池占用时退出。任务经 TK-017 提交一次，槽 0 的进程经 `flock --no-fork` 持有槽 1 空闲锁直至退出。若两槽竞争则不启动这次游戏。

分组后核对 `CM3_LOAD PASS`、`CM3_ENTITY`、九条 `CM3_WRITE`、`CM3_DONE PASS`。逐张打开 `build/close3/<任务号>/<任务号>-screenshots/` 的原始 PNG。01–03 是服务端空架实装后的斜视、侧视及挂耳。04–07 以固定姿态调用已注册飞行实体的正式渲染器，检查侧面、正面、镜头与喷口。08 为原生物品栏，09 在同一画面两侧用游戏 GUI 再画一次两个槽位的放大图标。此夹具不测飞行动力学、攻击命中或玩家光影配置。
