# R4 实测进度（2026-12-05）

版本16d879e5，候选597C8E02，基线e52c5761/5672A171；配置13/DH64/IF=true。

五轮航线END；base3进程退出阻塞，第三轮新版与分配诊断尚未执行。

自动审批拒绝注入退出助手，未执行。已设置stop-after-current，防止后续自动启动。

- base1: FPS 113.48, 1% low 51.55, >50ms 1, max 66.10ms；D:\CodexBuilds\radar-bench-1129\weather-1203\runs\20261205-091245-candidate-f597a

- new1: FPS 101.96, 1% low 31.42, >50ms 12, max 93.18ms；D:\CodexBuilds\radar-bench-1129\weather-1203\runs\20261205-091953-candidate-5b64e

- new2: FPS 96.58, 1% low 30.82, >50ms 3, max 77.20ms；D:\CodexBuilds\radar-bench-1129\weather-1203\runs\20261205-092703-candidate-57d86

- base2: FPS 98.47, 1% low 27.10, >50ms 14, max 85.65ms；D:\CodexBuilds\radar-bench-1129\weather-1203\runs\20261205-093407-candidate-d326f

- base3: FPS 105.70, 1% low 35.59, >50ms 6, max 74.73ms；D:\CodexBuilds\radar-bench-1129\weather-1203\runs\20261205-094111-candidate-49df2

未证明稳定提升：第一对新版较慢，第二对新版low改善。不能用12月3日旧结果与今天直接比较。

正式包未替换；原始结果与退出栈在本目录。需要先处理31116残留进程，再补new3与独立诊断。