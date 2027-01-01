# 原生航空器命中后没有烟与坠机

01-01 · Codex / cannon1230 · integrate-cannon-1230@069e9bd5bfc1，基线 97ba80a0。服务端结算，协议不变。

- 在基线上用 tools/ai/test_native_airframe.py 复现无租约运输机被 tracksDamage 拒绝。飞控名册只涵盖接管飞行器。只增加命中识别仍会在两刻未刷新后丢失落地检查与烟迹。
- AiAirframes.driven 保留水面租约、待命池和已毁排除，复用当前飞控或黑板航空身份。分维度追加 ACTIVE 的既有目标，重新核验加载、驾驶员、战役和身份，失联按旧时限移除。只读当前机体名，不按可复用的船号缓存蓝图。
- 战役补给机已有双倍血量，仅归一冒烟比例。非战役运输机按相同倍数折算机炮直伤。实际破块和质量损失仍走原账本。
- 离线 30mm 高爆燃烧弹直伤，运输机 8 / 16 / 26 发，普通机 4 / 8 / 13 发，依次为淡烟、浓烟、归零。间隔九刻仍持续检查，质量延迟读回、退出追踪、触地、关飞控与精确沉没调用通过。世界、飞控及特效出口使用替身，未实机或专服验证。
- 证据 D:/CodexBuilds/cannon-delivery/native-airframes-0101，baseline.txt、native.txt、flight.txt、tests.txt 和 jar-check.txt。Gradle 94 suites {'tests': 400, 'skipped': 0, 'failures': 0, 'errors': 0}。海猴客户端读回 E5AE052C，清单 333/333，服务端未动。
