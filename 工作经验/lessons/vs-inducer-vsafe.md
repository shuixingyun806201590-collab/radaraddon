# VS 施力计时与 VSafe
- 海猴 Forge 1.20.1、VS 2.3 beta.10、VSafe 1.1.1。卡在 CONSTRUCT 时先按项目规则分组 debug.log，追第一处 Redirect conflict 及其后的 InjectionError。Clockwork、Eureka 等可能随 VS 初始化失败。
- VSafe 的 VSPhysicsPipelineStageMixin 已接管 Aq 内两种施力调用。直接 Redirect 会争用同一个位置。仅降低优先级和放宽 require 会丢掉施力器计时。用 WrapOperation 包住既有链，原参数调用 original.call 一次，finally 记录耗时。保留类指纹门控与独立队列采样，外部类不硬引本模组。
- 用 JDK 17 运行 python tools/ai/vs_idle/run.py 版本目录 临时目录 成品路径 [MixinExtras公共jar]。默认使用编译版 0.3.5，海猴另测 0.5.0。确保输出两行 PASS VSafe，分别验证两种发现顺序的真实重定向、计时及队列调用，另测无 VSafe 的原生世界。仅单模组通过无法证明共存。
- 3852D212 能复现失败，12FD8594 通过两版回归及实机 CONSTRUCT。详见[任务卡](../../docs/ai/tasks/2026-12-15-vs-idle.md)。
