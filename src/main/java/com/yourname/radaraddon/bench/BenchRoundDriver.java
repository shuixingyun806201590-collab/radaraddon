package com.yourname.radaraddon.bench;

/**
 * 外部驱动的基准会话（ACM 训练）：每局开始前问下一局（null = 结束会话），每局写完行后回报结果，会话结束时通知。
 * 全部在服务端线程、BenchRunner 的同步块里调用；实现不得再调 BenchRunner.start（可以调 stop）。
 * ABORT 局也会回报（reason 以 ABORT 开头），由驱动决定是否重跑。
 */
public interface BenchRoundDriver {
    BenchRoundPlan nextRound(int round);

    void roundEnded(BenchRoundPlan plan, BenchEndReason reason, BenchTally tally, BenchAcmTally acm, int fightTicks);

    void sessionEnded(String why);
}
