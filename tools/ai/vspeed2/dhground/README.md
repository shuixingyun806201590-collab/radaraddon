# DH-B 的两个测试架（容器里的真 Forge，不是模组代码）

- 单人：TK-017 的 `vspeed` 台架，`bench-build3.sh.txt` 把 `dhground/`（和 DH-A 的 `dh/`）的真源码编进去，`bench-RadarAddonMod.java.txt` 是替身模组类。跑法：`DH=1 EXTRA_PROPS="-Dvspeed.ground=true" ./rund.sh <名> ship 250`；状态行在 `vspeed.log` / `latest.log` 里以 `DHGROUND` 开头。
- 专用服 + 联机客户端：`build2.sh.txt` 编出两端共用的测试 jar（`VsPhysics.java.txt` 是没有 VS 时的替身），`runsrv.sh.txt` 起服并用 `stop` 正常停服（前后各取一次 DH 配置文件的 sha256），`runmp.sh.txt` 再起一个联机客户端。
  - `-Ddhtest.cam=250`（客户端）：只让镜头以 250 m/s 飞，玩家不动。**不要**用 `-Ddhtest.fly`（服务端每 tick 传送玩家）测高速：玩家被移进没生成的区块时 Forge 会在服务器线程上同步生成它，测试服只剩 3–5 TPS（正式模组里 VSPEED-2 处理了这条路，测试 jar 没带）。
  - `-Ddhtest.netherAt=<秒>`（服务端）：把玩家送进下界。

脚本里的路径是当时会话的临时目录，换环境要改。
