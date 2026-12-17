package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.*;
import java.util.*;

/** Replay real ring selection, request order and cover, with immediate placeholder answers. */
public final class BaseBudgetChecks {
    public static void main(String[] args){
        DhGroundBaseBudget budget=new DhGroundBaseBudget();
        assert !budget.compact()&&budget.cells(48)==48;
        long second=1_000_000_000L;
        assert budget.update(second,true);
        assert budget.cells(48)==12&&budget.firstTier(0)==2&&budget.reach(64000)==8192;
        assert budget.cells(8)==8&&budget.firstTier(6)==6&&budget.reach(3000)==3000;
        assert budget.requests(second,0,false)==2&&budget.requests(second,5,false)==1;
        assert budget.requests(second,6,false)==0;
        budget.sent(second,true);
        assert budget.requests(second+249_999_999,0,false)==0;
        assert budget.requests(second+250_000_000,0,true)==1;
        budget.built(second);
        assert !budget.buildDue(second+79_999_999)&&budget.buildDue(second+80_000_000);
        assert !budget.update(second*2,false)&&!budget.update(second*12,false);
        assert !budget.update(second*13,true)&&!budget.update(second*14,false);
        assert !budget.update(second*28,false)&&budget.update(second*29,false);
        budget.clear();
        assert budget.update(second,true)&&budget.buildDue(second)&&budget.requests(second,0,false)==2;
        int peak=0,maxRounds=0;
        var random=new Random(8841);
        for(int i=0;i<400;i++){
            int from=budget.firstTier(i%9), cells=budget.cells(48), top=from;
            while(top<DhGroundTile.TIERS-1&&DhGroundTile.cell(top)*cells<budget.reach(64000))top++;
            double x=i==0?11966.37:random.nextInt(200000)-100000;
            double z=i==0?3843.18:random.nextInt(200000)-100000;
            long[] keys=DhGroundRings.tiers(x,z,DhGroundRings.radii(top+1,from,cells));
            assert keys.length>0&&keys.length<180;
            peak=Math.max(peak,keys.length);
            Set<Long> wanted=new HashSet<>(),split=new HashSet<>(),have=new HashSet<>();
            for(long key:keys){
                assert wanted.add(key)&&DhGroundTile.keyTier(key)>=from;
                for(long p=DhGroundTile.parent(key);p!=DhGroundTile.NONE_KEY&&DhGroundTile.keyTier(p)<=top;p=DhGroundTile.parent(p))
                    split.add(p);
            }
            var horizon=new DhGroundHorizon();
            horizon.plan(x,z,from,top,cells,wanted,split,have::contains,true);
            long now=second;
            int rounds=0;
            while(!have.containsAll(wanted)){
                int limit=budget.requests(now,0,false);
                assert limit==2;
                long[] ask=horizon.ask(keys,wanted,split,have::contains,k->false,top,limit);
                assert ask.length>=1&&ask.length<=limit;
                for(long k:ask)assert (split.contains(k)||wanted.contains(k))&&have.add(k);
                assert ++rounds<=120;
                budget.sent(now,false);now+=second/10;
            }
            Set<Long> drawn=DhGroundCover.drawn(wanted,split,have::contains,Set.of(),have::contains,top);
            assert drawn.containsAll(wanted);
            maxRounds=Math.max(maxRounds,rounds);
            budget.clear();budget.update(second,true);
        }
        System.out.println("PASS 400 cuts, peak leaves="+peak+" maximum packets="+maxRounds);
    }
}
