# 三款机载航炮 TK-017 探针

在当前工作树构建封存候选包时一并追加 `-I tools/director/test_export/classpath.gradle directorClasspath`。将 `$candidate` 指向同次构建的正式 jar，从源码根执行。

```powershell
python -B tools/ai/cannon20/pack.py $candidate
wsl.exe -d HseBench --cd /mnt/d/CodexBuilds/cannon1230 -- bash tools/ai/cannon20/run.sh
$id = (Get-Content build/cannon20/latest).Trim()
python D:/5/tools/ai/workspace.py log "build/cannon20/$id/$id.log"
```

脚本仅在 `build/cannon20/check-cannon20.jar` 追加探针。此副本禁止部署。沿用 close3 的独占启动器，玩家在线或槽位忙时退出。

分组后核对三组 `C20_GEOMETRY PASS`、21 对 `C20_SHOT` 和 `C20_STOP`、12 条 `C20_FIRE PASS`、六条 `C20_WRITE` 与 `C20_DONE PASS`。三款炮逐一检查六向碰撞、前后各移一格与默认 250 发。每款先将混链余量设为 4，检验单管两刻一发或转管每刻一发、弹种交替、首帧炮口坐标与墙前截断。基岩表面距 20mm 枪口 4.375 格，距 30mm 枪口 4.15 格。空仓持续通电至少八刻。

每款炮再分别从空仓用 HE-I、AP-I、APDS 生存模式主手补给。检查物品消耗、250 发纯弹链存储、发射一枚后的余量、实际弹种和命中坐标。

逐张打开 `build/cannon20/<任务号>/<任务号>-screenshots/` 的 PNG。01 至 03 依次为 20mm 单管、30mm 单管及 20mm 转管，04 嵌入机翼，05 第一人称手持 HE-I 补给品，06 物品栏及两侧放大图标。此夹具验证地面静态放置，未覆盖移动飞船、玩家输入或整包光影。
