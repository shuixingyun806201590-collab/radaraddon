# G4 PR #1 回归：站距误踢、TickTask 立刻跑、运行中盖 jar

- 状态：2026-10-14 海猴实机已验（G4 1–3/6–18/20–22）。19 的 10 分钟 HUD 浸泡未做。
- 范围：Forge 1.20.1 海猴包；协议 354 / ext 2。

## 结论
- 普通激光吊舱只在自己是该站 `localPod` 时才用无人机站距离；否则按吊舱自身距离。
- 指令线程里 `server.tell(new TickTask(...))` 会因 `runningTask()` 立刻执行，延迟打分要用 `ServerTickEvent` 倒计时。
- 游戏开着时覆盖 mods jar，随后会 `ClassNotFoundException`（类其实在包里）。必须全退再盖。
- 两秒内的 JVM 堆差值不能当 HUD 泄漏；10 分钟浸泡仍待测。

## 证据
- 15：`hasStation=true hasLocal=false inRange=true kick=false kept=true`。
- 9：等 80 tick 后 `state=1 lock=140 gm=survival hit=1`。
- 崩：18:37 进存档，18:40:17 被另一路盖 jar，18:40:43 CNF `BombFallAudio`（jar 内有 class）。

## 无效试法
- 把 9 的失败当成创造切生存后坠落：后一轮 `dist=2 range=128` 仍 `tick=0`，根因是 TickTask 没等。
- 把 19 的 258MB 堆涨当成泄漏：模拟窗口太短，是分配器涨堆。
