package com.yourname.radaraddon.campaign.front;

/** Transient, one side of one physical section. No leases, orders or extra seats.
 * Infantry runs on the front clock. Driver staging runs on world ticks. */
public final class FrontRally {
    private final FrontSector area;
    private final long[] ids=new long[FrontArmor.CAP], until=new long[FrontArmor.CAP];
    private final int[] major=new int[FrontArmor.CAP], depth=new int[FrontArmor.CAP];
    private final int[] order=new int[FrontArmor.CAP], lanes=new int[FrontArmor.CAP];
    private int n,ready,repair,spacing,focus,pending;
    private long lead,deadline,started=-1;
    private boolean unsupported,anchored;

    public FrontRally(FrontSector area){
        this.area=area;
        focus=(area.from()+area.to())/2;
    }
    public void begin(){
        n=ready=repair=0;
        spacing=18;
    }
    /** Every slot is sampled once per refresh. A second N1000 seat is empty. */
    public void vehicle(int slot,long id,int k,int rear,boolean heavy,boolean busy){
        if(busy){repair++;id=0;}
        if(ids[slot]!=id)until[slot]=0;
        ids[slot]=id;
        if(id<=0)return;
        major[slot]=k;depth[slot]=rear;
        if(heavy)spacing=32;
        if(rear<=28)ready++;
        int j=n++;
        while(j>0 && major[order[j-1]]>k){order[j]=order[j-1];j--;}
        order[j]=slot;
    }
    public void finish(){
        if(n==0){lead=0;started=-1;anchored=false;focus=(area.from()+area.to())/2;return;}
        int best=0;
        for(int j=0;j<n;j++){
            int i=order[j];
            // Retain the leader while it can support the section. Hand over on loss,
            // repair or when a straggler is overtaken at the trench.
            if(ids[i]==lead && (ready==0 || depth[i]<=28)){best=j;break;}
            if(depth[i]<depth[order[best]])best=j;
        }
        int first=order[best];
        if(ids[first]!=lead){
            lead=ids[first];started=-1;anchored=false;
        }
        if(!anchored){
            focus=area.clamp(major[first]);
            anchored=ready>0;
        }
        // Preserve left-to-right order, including on negative world coordinates.
        // A short section may need its outer lanes on the two flanks.
        int span=spacing*(n-1);
        int left=focus-best*spacing;
        if(span<area.to()-area.from())left=Math.max(area.from(),Math.min(area.to()-1-span,left));
        else left=(area.from()+area.to()-1-span)/2;
        for(int j=0;j<n;j++)lanes[order[j]]=left+j*spacing;
    }

    public boolean hold(long id,boolean crossed,long worldTime){
        if(crossed || n<2 || id<=0)return false;
        for(int j=0;j<n;j++){
            int i=order[j];
            if(ids[i]!=id || depth[i]>28)continue;
            // Never wait for infantry here, or for the last vehicle indefinitely.
            // An already issued movement order is never stopped by the formation.
            if(until[i]<0)return false;
            if(until[i]==0)until[i]=worldTime+80;
            if(id==lead && started<0 && (ready>=2 || worldTime>=until[i]))started=worldTime;
            if(worldTime<until[i] && (started<0 || id!=lead && worldTime<started+10+5*j))return true;
            until[i]=-1;
            return false;
        }
        return false;
    }
    public int lane(long id,int base,int attempt){
        // When the formation lane is obstructed the existing safe pass search
        // gets its full set of alternatives, without changing the common objective.
        if(attempt==0)for(int j=0;j<n;j++){
            int i=order[j];
            if(ids[i]==id)return base+Math.max(-32,Math.min(32,lanes[i]-base));
        }
        return base;
    }

    /** Remember an eligible sortie even when its phase window closes while waiting.
     * Validate the garrison, contact and surviving enemies again before releasing. */
    public int release(int proposed,int people,int enemies,boolean contact,long time){
        if(people<10 || enemies==0 || !contact || people*2<enemies){pending=0;return 0;}
        if(pending==0){
            if(proposed<=0)return 0;
            pending=proposed;deadline=time+200;
        }
        if(n>0 && ready==0 && time<deadline)return 0;
        int result=Math.min(pending,people-5);
        pending=0;unsupported=ready==0;
        return result;
    }
    public String waitStatus(long time){
        return pending>0 && deadline>time?" · 最多等"+((deadline-time+19)/20)+"秒":"";
    }
    public int center(){return focus;}
    public boolean grouped(){return n>0;}
    public boolean visible(){return n>0 || repair>0;}
    public void secured(){pending=0;}
    public int post(int count){return (focus-area.from())*count/(area.to()-area.from());}
    public int destination(int k,int slot,int objective){
        int bias=Math.max(-24,Math.min(24,objective-k));
        return area.clamp(k+bias+slot%7-3);
    }
    public String status(boolean secured,boolean entered,boolean marching,int people){
        String phase=secured?"已占领":entered?"入壕清扫":marching?
            (unsupported || ready==0?"步兵推进":"步坦推进"):pending>0?"等待装甲":ready>0?"装甲到位":n>0?"装甲集结":"步兵守备";
        return phase+" · 步"+people+" 车"+ready+"/"+n+(repair>0?" 检修"+repair:"");
    }
}
