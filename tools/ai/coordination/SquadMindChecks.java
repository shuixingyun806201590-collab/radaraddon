import com.yourname.radaraddon.campaign.soldier.*;
import java.util.*;

public class SquadMindChecks {
    static UUID a=new UUID(0,1),b=new UUID(0,2);
    static SquadStress replay(int step,boolean solo,boolean isolated){
        SquadStress state=new SquadStress();
        for(long t=0;t<=40;t+=step){
            if(t%20==0)state.report(t,t==20 && !isolated?b:a,25,solo);
            state.tick(t+step);
            if(t%20==0)assert state.pressure()==25*(1+t/20);
            if(t==0)assert state.mood()==SquadMood.CALM;
            if(t==20)assert state.mood()==SquadMood.NERVOUS;
        }
        assert (state.mood()==SquadMood.PINNED)==(solo || !isolated);
        return state;
    }
    static void queues(int n){
        SoldierPathBudget.clear();
        int[] last=new int[n],grants=new int[n];
        long[] nanos=new long[500];
        ArrayList<Integer> waits=new ArrayList<>();
        for(int t=0;t<500;t++){
            long start=System.nanoTime();
            int used=0;
            for(int i=0;i<n;i++)if(SoldierPathBudget.request(t,i/5,i,false)){
                used++;grants[i]++;waits.add(t-last[i]);last[i]=t;
            }
            nanos[t]=System.nanoTime()-start;
            assert used==4;
        }
        for(int g:grants)assert g>=(500*4/n)-2 : Arrays.toString(grants);
        Collections.sort(waits);Arrays.sort(nanos);
        System.out.printf("%d members, requests every tick, grants %d..%d, interval p50/p95/max %d/%d/%d ticks, scheduler p95 %.3f ms%n",
            n,Arrays.stream(grants).min().getAsInt(),Arrays.stream(grants).max().getAsInt(),
            waits.get(1000),waits.get(1900),waits.get(1999),nanos[475]/1e6);
    }
    public static void main(String[] args){
        SquadStress fast=replay(1,false,false),slow=replay(5,false,false);
        replay(5,true,true);replay(5,false,true);
        long[] saved=fast.save();
        var reload=new SquadStress();reload.restore(saved,45);
        assert reload.mood()==SquadMood.PINNED && reload.pressure()==75;
        for(int t=45;t<=310;t++){
            fast.tick(t);
            if(t%5==0){
                slow.tick(t);
                assert fast.mood()==slow.mood() && fast.since()==slow.since() && fast.pressure()==slow.pressure();
            }
            if(t==99)assert fast.mood()==SquadMood.PINNED;
            if(t==100)assert fast.mood()==SquadMood.NERVOUS;
        }
        assert fast.mood()==SquadMood.CALM && fast.pressure()==0;
        reload.restore(saved,1000000);
        assert reload.mood()==SquadMood.CALM && reload.pressure()==0;
        SquadMind one=new SquadMind(a),two=new SquadMind(b),child=new SquadMind(new UUID(0,3));
        one.profile=SquadProfile.COOPERATIVE;two.profile=SquadProfile.CAUTIOUS;
        for(int i=0;i<5;i++)one.stress.report(10,new UUID(1,i),25,false);
        one.stress.tick(11);
        assert one.stress.pressure()==25;
        one.stress.report(13,a,35,false);
        one.stress.tick(14);
        assert one.stress.pressure()==35 && one.stress.mood()==SquadMood.NERVOUS;
        child.recompose(List.of(one,one),14);
        child.stress.report(15,b,25,false);child.stress.tick(16);
        assert child.stress.pressure()==35 && child.profile==one.profile;
        child.stress.report(24,b,35,false);child.stress.tick(25);
        assert child.stress.mood()==SquadMood.PINNED && one.stress.pressure()==35;
        SquadMind merged=new SquadMind(UUID.randomUUID());
        merged.recompose(List.of(two,two,child),26);
        assert merged.profile==two.profile && merged.stress.pressure()==23;
        assert merged.stress.mood()==SquadMood.PINNED;
        merged.stress.tick(44);assert merged.stress.mood()==SquadMood.NERVOUS;
        var tie=new SquadMind(UUID.randomUUID());tie.recompose(List.of(two,one),40);
        assert tie.profile==one.profile;
        one.observe(a,3,5,20);one.observe(b,9,8,20);
        assert one.shared(b,21) && !one.shared(a,21) && !one.shared(b,100) && one.observedX==3;
        var relay=new SoldierRelay();
        relay.moving(0,false,1);relay.finish(0,true);relay.interrupt(0,2);
        relay.report(0,3,true);assert relay.handoffs()==0;
        for(int n:new int[]{5,25,50})queues(n);
        assert SoldierPathBudget.request(500,0,900,true);
        System.out.println("PASS common stress 25/50/75, release, dedup, solo, isolation, save, split, merge, memory, stale handoff");
    }
}
