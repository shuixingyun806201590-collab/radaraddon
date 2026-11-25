# FM2-1b 真实高度存盘（DhGroundTruthDisk）整机台架复核（单人，llvmpipe，canary replace_streams=false 偏差；不是实机已验，不部署）
- jar：feat/farmesh-srv-throughput @87863c71b（包含 53b514f62 和 9859a528f），bench-key，sha256 53b410d0c8aabbc542d623faabf5e5bf4505666f1f4f92e0b70955e281a1885e
- 配置：`[server] meshTruthHeights = true`，其余为该 jar 的默认值（meshTruth=false）。测试后已恢复。
- 世界：fb2 的新副本（td1），旁观者模式，datapack 每 tick 传送（60 m/s / 120 m/s，y700，x 1300↔4300、z −600）

1. 进世界后：columns read 9359（0 as chunks went），changed 3795，sent 3795，on disk 0，72 regions in memory，0 files read，2 written，0 stale。
   飞 3 min（60 m/s）后：**columns read 13893（376 as chunks went），changed 4235，sent 4235，on disk 0 columns read，144 regions in memory，0 files read，12 written，0 stale**；Overall tick 8.0 ms，TPS 20。
2. Save and Quit to Title（正常退出，日志 All dimensions are saved）后：`td1/radaraddon_farmesh/minecraft_overworld/truth/t.*.bin` **9 个文件，共 4610 字节**（files-after-quit.txt）。
3. 重启进世界：columns read 145，on disk 364 columns read，64 regions，**7 files read，0 stale**；同一路线飞 3 min 后：columns read 4742（2287 as chunks went），changed 1013，sent 1013，on disk 693，120 regions，**9 files read**，30 written，**0 stale**。
4. 坑：在 200,69,−1150（陆地，spreadplayers 落点 y70，上方是森林）`fill 196 65 −1154 205 69 −1145 air`（实际改动 251 块）。
   - 挖之前：5536（2379 as chunks went），changed 1613
   - 挖之后、仍在加载中：5692（2433），changed 1613
   - 飞到 3200,700,−1150 停 100 s 让它卸载后：5766（**2462 as chunks went，+29**），**changed 1658（+45）**，sent 1658，written 34
   - 回到 520,160,−1150 向西看（坑约 320 m 外，在加载区外）：前后截图（pit-before-after-mesh.png）肉眼**看不出凹陷**：坑在森林里、10 m 宽、320 m 远，网格画面基本一致（逐像素差 109300 px 多为树冠/水面细节）。只能确认计数增长，不能确认画面。
5. 120 m/s（每 tick 6 m）飞 2.5 min：Overall tick 12.2 / 15.1 / 13.4 ms，TPS 20；飞行期间无 Can't keep up（本会话 3 次分别在进世界、传送到 3200 远处、/reload 时，2.0–2.8 s）；飞后 columns read 27556（6310 as chunks went），changed 4816，49 written，0 stale；结束时 21 个 truth 文件，共 11877 字节。
   - **truth 每 tick 用时在状态里看不到**：DhGroundServer 状态行里的 `truth (loaded world's tops): read … ms a tick` 只在 `meshTruth = true` 时输出，本次按要求 meshTruth 为默认 false，所以无法给出与 0.5 ms 预算的对比。
- 日志中没有 "true heights on disk" 警告（两次会话都 grep 过）。
