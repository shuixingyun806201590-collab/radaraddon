package com.yourname.radaraddon.company.strike;

/** 电台领取一笔轰炸合同的计算结果：发多少、扣多少、还欠多少、是否就此结清。 */
public final class StrikeClaim {

    public final int give;
    public final int take;
    public final int debtLeft;
    public final boolean finished;

    public StrikeClaim(int give, int take, int debtLeft, boolean finished) {
        this.give = give;
        this.take = take;
        this.debtLeft = debtLeft;
        this.finished = finished;
    }
}
