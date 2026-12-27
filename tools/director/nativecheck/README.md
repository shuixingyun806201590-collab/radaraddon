# 原生机制实机核验

本目录只给隔离测试使用。正式包不带测试驱动。所有场景都在 TK-017 的 VS2 副本内运行，测试后由池回收。玩家目录不作为测试目标。

## 准备与运行

在本工作树完成共享清单检查和干净构建。若没有 `build/director.cp`，可在现有构建中通过 Gradle 初始化脚本注册 `directorClasspath` 来写出编译依赖。

```groovy
allprojects {
    afterEvaluate {
        tasks.register('directorClasspath') {
            doLast { project.file('build/director.cp').text = sourceSets.main.compileClasspath.asPath }
        }
    }
}
```

Windows PowerShell 示例，要求 JDK 17、ForgeGradle 离线缓存和 2.0.4 renamer 已可用。将上面的脚本保存到 `build/director.gradle`。

```powershell
python D:/5/tools/ai/merge_queue.py check HEAD
if ($LASTEXITCODE -ne 0) { throw '先核对合线清单' }
.\gradlew.bat --offline --max-workers=2 -I build/director.gradle directorClasspath reobfJar
if ($LASTEXITCODE -ne 0) { throw '构建失败' }
python -B tools/director/test_camera/run.py
python -B tools/director/nativecheck/pack.py --mode air
python -B tools/director/nativecheck/pack.py --mode ground
python -B tools/director/nativecheck/pack.py --mode anchor
```

这里只复制和重映射探针到 `build/nativecheck/check-{mode}.jar`，不得把它们安装到玩家目录。下列命令在 WSL 中从同一工作树的项目根目录执行。需要已配好 TK-017 的 `TK017_HOME` 和 `TK017_VERSION`，VS2 模板包含原蓝图所需的 Railways、Copycats 等模组。测试 ID 每次换新，独占窗口顺序执行。

```bash
stamp=$(date +%s)
bash tools/director/nativecheck/pool.sh "air-$stamp" air
bash tools/director/nativecheck/pool.sh "ground-$stamp" ground
bash tools/director/nativecheck/pool.sh "anchor-$stamp" anchor
out="build/nativecheck/ground-$stamp"
python3 tools/ai/workspace.py log "$out/ground-$stamp.log" --groups 3 --frames 1
python3 -B tools/director/nativecheck/verify.py "$out"
```

若 WSLg 将 X11 套接字目录挂成只读，在上述每次 `pool.sh` 调用外使用单独的临时挂载命名空间，保留原来的共享锁和提交入口。

```bash
unshare --mount --propagation private bash -c 'mount -t tmpfs -o mode=1777 tmpfs /tmp/.X11-unix && bash tools/director/nativecheck/pool.sh "$1" "$2"' _ "ground-$stamp" ground
```

## 证据范围

- `anchor` 可独立运行。只在 TK-017 单人临时主世界核验客户端编号、工作目录、测试包与存档真实路径后布置两个着陆点，位于 X=8.5 与 X=200.5。原生友军步兵使用守点命令数据并保留 AI。验证手动半径 999 收缩和清除、自动录制停止、导出中止与正常结束。该场景不运行战斗夹具的强加载命令。
- 两轮导出前均要求原位玩家处于创造模式，步兵和脚下区块已从客户端卸载。自动跟随至目标后记录服务端步兵 tick、客户端同 UUID 实体、脚下草方块及亮度，以及步兵自定义渲染器写入的模型状态。每次释放后核对服务端模式、位置和票数。检查 `build/nativecheck/anchor-$stamp/anchor-check.txt` 和 `anchor-report.json`，另查 `anchor-first.png`、`anchor-middle.png`、`anchor-last.png` 确认构图。成功轮应有 40 帧，未完成轮只保留部分 PNG。此项不采集音频。

- `air` 用两艘 VS 蓝图机攻击测试玩家。只在同编队同轮产生两种真实武器返回计数并进入退出阶段后报告 PASS。检查 `[WingCheck]`，池清理成功本身不能证明玩法通过。
- `ground` 的 S50 自行巡行。N1000 在巡行 300 tick 后以对立阵营加入。机枪和尾刺通过后，测试驱动向活动关节发射 CBC 穿甲弹，断裂后 124 tick 对坦克 AI 核心注入 1 点 CBC 方块伤害，留出完成船壳分批读取的时间。该用例证明真实致命伤后续流程，不能用作自然击杀或主炮命中的证据。
- 对应的 `/director rec`、`/director export` 留下 take、native.json、manifest、无字幕 PNG 序列及游戏音效 WAV。核对弹丸 UUID，原件末帧、残骸首帧与事件、同 tick 原生特效、回放绘制以及四条腿的 12 段关节。仅尾部前两段不动属于正常现象。录制结果的 `nativeDrops` 是队列或预算损失，`rigHeld` 和 `rigCoalesced` 单独计客户端与服务端时钟的重复与合并采样。检查清单中缺失模型及音效，结合抽帧复核。
- 实机步态片取第一个镜头，使用 manifest 的 fps、frames 和 audio 顺序编码。未添加绘制特效、插帧和外部音频。当前原生事件桥覆盖本地集成服主世界，远程客户端只掌握实际同步到本机的实体，不能证明远程致伤者或还原未收到的服务端事件。
