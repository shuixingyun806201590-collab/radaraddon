# 单大陆公路分段开放
聚焦区 0 首条路可施工时间和路网快照失效重算。保留多区存档布局。

代码 865fd4075 已合入 integrate-20261014，已安装 8396275F，原包见 deploy-log。
12 组离线大地图平均首路探针 7252→4020、全网 71833→51854，全部连通。另测平地全网 36986→38159。首段快照、存读恢复、运行时 26、预算 22、分片 9、常规 771 项通过。变异 49/54，旧版 d3209f7f9 单独复跑同样漏检 short-channel-low、tall-overlong、shore-face、short-bank、soft-tie。reobfJar 和 sealCores 成功。
实机待测 /campaign roads status 观察首段开放时间，再用 /campaign convoy spawn 和 /campaign convoy status 记录路面完成时间与帧耗时。
