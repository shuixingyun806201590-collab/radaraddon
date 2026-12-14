package com.yourname.radaraddon.industry;

import java.util.*;

public final class Park {
    public static final int LIMIT=8, ITEMS=10, SLOTS=3;
    public static final String[] TYPES={"精炼厂","装配厂","仓储中心"};
    public static final String[] NAMES={"铁砂","铜矿","石英矿","碳质矿","工业铁坯","工业铜料","精制硅料","工业碳素","勘探仪","矿机"};
    public static final String[] MODES={"停机","定量","连续","保有"};
    public final int[] stock=new int[ITEMS];
    public final List<Workshop> buildings=new ArrayList<>();
    public long epoch;
    public int city=-1;
    public Park(long tick) { epoch=tick/100; }
    public int capacity() {
        int cap=128;
        for(var w:buildings) if(w.type==2) cap+=256;
        return cap;
    }
    public int lines() {
        int n=1;
        for(var w:buildings) if(w.type!=2) n++;
        return Math.min(3,n);
    }
    public boolean canRemove(Workshop w) {
        int cap=buildings.size()==1?0:capacity()-(w.type==2?256:0);
        for(int n:stock) if(n>cap) return false;
        return true;
    }
    // Each productive step strictly decreases 2 × raw + refined. No catch-up debt when blocked.
    public void settle(long tick) {
        long now=tick/100;
        if(now<=epoch) return;
        long rounds=now-epoch;
        epoch=now;
        while(rounds-->0) {
            boolean ran=false;
            for(int type=0;type<2;type++) for(var w:buildings) if(w.type==type)
                for(int i=0;i<SLOTS;i++) if(w.mode[i]!=0) {
                    int out=w.output(i);
                    if(stock[out]>=capacity() || w.mode[i]==3 && stock[out]>=w.amount[i]) continue;
                    int[] cost=Workshop.cost(out);
                    boolean enough=true;
                    for(int j=0;j<8;j++) if(stock[j]<cost[j]) enough=false;
                    if(!enough) continue;
                    for(int j=0;j<8;j++) stock[j]-=cost[j];
                    stock[out]++;
                    ran=true;
                    if(w.mode[i]==1 && --w.amount[i]<=0) w.mode[i]=0;
                }
            if(!ran) break;
        }
    }
}
