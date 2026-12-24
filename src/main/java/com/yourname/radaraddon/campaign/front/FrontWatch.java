package com.yourname.radaraddon.campaign.front;

import java.util.Arrays;

/** Persistent post state. Physical members report their own HP, never a platoon average.
 * The campaign clock pauses with the campaign. Departure times are not wall time. */
public final class FrontWatch {
    private static final int SLOTS=FrontSector.SLOTS;
    private static final int WALK=FrontApproach.REAR*5;
    private final float[] hp=new float[SLOTS];
    private final int[] x=new int[SLOTS],y=new int[SLOTS],z=new int[SLOTS];
    private final long[] start=new long[SLOTS];
    private final double[] stress=new double[SLOTS/5];
    private long known,knownHigh;
    public FrontWatch(){Arrays.fill(hp,20);}
    public boolean changed(){return (known|knownHigh)!=0 || Arrays.stream(start).anyMatch(v->v!=0);}
    public boolean known(int slot){return slot<64?(known&(1L<<slot))!=0:(knownHigh&(1L<<(slot-64)))!=0;}
    public boolean manned(long loss,long highLoss){
        return (known&~loss)!=0 || (knownHigh&~highLoss)!=0;
    }
    public float health(int slot){return hp[slot];}
    public void health(int slot,float value){
        if(Float.isFinite(value) && value>0)hp[slot]=Math.min(20,value);
    }
    public void elevation(int slot,int altitude){if(slot<64)known|=1L<<slot;else knownHigh|=1L<<(slot-64);y[slot]=altitude;}
    public int elevation(int slot){return y[slot];}
    public int x(int slot){return x[slot];}
    public int z(int slot){return z[slot];}
    public void position(int slot,int px,int py,int pz){x[slot]=px;z[slot]=pz;elevation(slot,py);}
    public double pressure(int group){return stress[group];}
    public void pressure(int group,double value){stress[group]=Math.min(100,Math.max(0,value));}
    public void lost(int slot){start[slot]=0;hp[slot]=20;}
    public void joined(int slot){start[slot]=0;}
    /** Only call after the slot has received a replacement. At 4 m/s a full
     * approach takes 1250 ticks. Never reset a stalled attempt at the rear. */
    public int distance(int slot,long now){
        if(start[slot]==0 || now<start[slot]-1)start[slot]=now+1;
        return FrontApproach.REAR-(int)(Math.min(WALK,now-(start[slot]-1))/5);
    }
    /** Blast damage has already been measured at this soldier, unlike a group volley. */
    public void blast(FrontRoster roster,int slot,double loss,long now){
        if(!known(slot) || roster.replacement(slot) || !(loss>0))return;
        if(loss>=hp[slot])roster.lost(slot,now);
        else hp[slot]-=(float)loss;
        pressure(slot/5,pressure(slot/5)+loss*1.7);
    }
    /** Sequential loss within a five-person post group. Finish a previous
     * wound before choosing a new slot, preserving each survivor's role. */
    public int damage(FrontRoster roster,int group,double hit,long now,long seed){
        int deaths=0,first=group*5;
        while(hit>0){
            int slot=-1,count=0;
            for(int i=first;i<first+5;i++){
                if(!known(i) || roster.replacement(i))continue;
                if(hp[i]<20){slot=i;break;}
                if(Math.floorMod(FrontEdge.mix(seed+i),++count)==0)slot=i;
            }
            if(slot<0)break;
            if(hit<hp[slot]){hp[slot]=(float)(hp[slot]-hit);break;}
            hit-=hp[slot];roster.lost(slot,now);deaths++;
        }
        return deaths;
    }

    // The optional long array has a fixed versioned shape, no entity references.
    public long[] save(long now){
        long[] values=new long[3+3*SLOTS+stress.length];
        values[0]=2;values[1]=known;values[values.length-1]=knownHigh;
        for(int i=0;i<SLOTS;i++){
            values[2+3*i]=((long)y[i]<<32)|Integer.toUnsignedLong(Float.floatToIntBits(hp[i]));
            values[4+3*i]=((long)x[i]<<32)|Integer.toUnsignedLong(z[i]);
            values[3+3*i]=start[i]==0?0:1+Math.min(WALK,Math.max(0,now-(start[i]-1)));
        }
        for(int i=0;i<stress.length;i++)values[2+3*SLOTS+i]=Math.round(stress[i]*100);
        return values;
    }
    public void load(long[] values,long now){
        int count;
        if(values.length==162 && values[0]==1)count=50;
        else if(values.length==3+3*SLOTS+stress.length && values[0]==2)count=SLOTS;
        else return;
        known=count==50?values[1]&((1L<<50)-1):values[1];
        knownHigh=count==50?0:values[values.length-1]&((1L<<(SLOTS-64))-1);
        for(int i=0;i<count;i++){
            long packed=values[2+3*i],age=values[3+3*i];
            y[i]=(int)(packed>>32);
            x[i]=(int)(values[4+3*i]>>32);
            z[i]=(int)values[4+3*i];
            health(i,Float.intBitsToFloat((int)packed));
            start[i]=age>0 && age<=WALK+1?Math.max(1,now+2-age):0;
        }
        for(int i=0;i<count/5;i++)pressure(i,values[2+3*count+i]/100.);
    }
}
