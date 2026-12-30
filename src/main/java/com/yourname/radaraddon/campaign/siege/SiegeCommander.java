package com.yourname.radaraddon.campaign.siege;

import java.util.Arrays;

/** One independent assignment table per side. A partially loaded squad occupies one slot. */
public final class SiegeCommander {
    public static final int LIMIT=10, PER_POINT=3;
    private final int side;
    private final int[] ids=new int[LIMIT], previous=new int[LIMIT], orders=new int[LIMIT];
    private final double[] x=new double[LIMIT],z=new double[LIMIT];
    private final int[] samples=new int[LIMIT];
    private final boolean[] seen=new boolean[LIMIT];
    private final double[] padX=new double[LIMIT+4],padZ=new double[LIMIT+4];
    private final double[] reservedUntil=new double[LIMIT+4];
    private int cursor;
    public int focus=-1, strength, threat;
    public boolean pressure;
    public double nextAir, nextArmor;
    public long armorTarget;
    public double armorX,armorY,armorZ;

    public void nominate(long id,double px,double py,double pz,double gx,double gz){
        double gap=Math.hypot(px-gx,pz-gz);
        if(gap>96 || armorTarget!=0 && gap>=Math.hypot(armorX-gx,armorZ-gz))return;
        armorTarget=id;armorX=px;armorY=py;armorZ=pz;
    }
    private double previousClock;
    private int[] assigned=new int[0];

    public SiegeCommander(int side){
        this.side=side;
        Arrays.fill(ids,-1);
        Arrays.fill(orders,-1);
    }

    public void begin(){
        Arrays.fill(seen,false);
        Arrays.fill(samples,0);
        strength=0;
    }

    public void observe(int id,double px,double pz){
        if(id<0)return;
        int k=index(id);
        if(k<0){
            k=index(-1);
            if(k<0)return;
            ids[k]=id;
            orders[k]=-1;
        }
        if(!seen[k]){seen[k]=true;strength++;x[k]=z[k]=0;}
        x[k]+=px; z[k]+=pz; samples[k]++;
    }

    private int index(int id){
        for(int i=0;i<LIMIT;i++)if(ids[i]==id)return i;
        return -1;
    }

    public int target(int id){
        int k=index(id);
        return k<0?-1:orders[k];
    }

    public int escortCount(){return focus<0?0:assigned[focus];}

    private void send(int point,SiegeZone zone){
        if(assigned[point]>=PER_POINT)return;
        int nearest=-1;
        double distance=Double.MAX_VALUE;
        for(int i=0;i<LIMIT;i++)if(seen[i] && orders[i]<0){
            double gap=Math.hypot(x[i]-zone.x,z[i]-zone.z)-(previous[i]==point?18:0);
            if(gap<distance){distance=gap;nearest=i;}
        }
        if(nearest>=0){orders[nearest]=point;assigned[point]++;}
    }

    public void plan(SiegeCity city,SiegeSectors sec,SiegeTally tally,int[] armor){
        for(int i=0;i<LIMIT;i++){
            if(!seen[i])ids[i]=-1;
            else{x[i]/=samples[i];z[i]/=samples[i];}
            previous[i]=orders[i];
            orders[i]=-1;
        }
        int n=city.sectors;
        if(assigned.length!=n)assigned=new int[n];
        Arrays.fill(assigned,0);
        int[] friendly=side>0?tally.players:tally.enemies;
        int[] enemies=side>0?tally.enemies:tally.players;
        int mid=city.squareSector();
        if(mid<0)mid=n/2;
        int home=side>0?0:n-1;
        int rear=side>0?n-1:0;
        int flank=-1,weak=Integer.MAX_VALUE;
        boolean centreFight=enemies[mid]>=3 && friendly[mid]>0;
        int best=Integer.MIN_VALUE;
        focus=home;
        for(int j=0;j<n;j++){
            int i=side>0?j:n-1-j;
            SiegeCapture c=city.cap[i];
            boolean guard=c.holder==side;
            boolean losing=guard && (enemies[i]>0 || side*c.v<.999);
            if(losing)send(i,sec.zones.get(i));
            int value=(losing?48:guard?-30:c.holder==0?12:18)+Math.min(12,enemies[i])*2+
                    armor[i]*8+(friendly[i]>0 && enemies[i]>0?14:0)+(i==mid?4:0);
            if(value>best){focus=i;best=value;}
            if(i!=mid && i!=home && !guard){
                int cost=enemies[i]*4+armor[i]*3+(i==rear?0:1);
                if(cost<weak){flank=i;weak=cost;}
            }
        }
        threat=enemies[focus]+3*armor[focus];
        pressure=centreFight || threat>=4;
        if(city.clock<90){
            for(int pass=0;pass<3;pass++){
                send(home,sec.zones.get(home));
                send(mid,sec.zones.get(mid));
                if(n==5){
                    int flankPoint=(pass+(side>0?0:1))%2==0?1:3;
                    send(flankPoint,sec.zones.get(flankPoint));
                }
            }
        }else if(centreFight && flank>=0){
            send(flank,sec.zones.get(flank));
            send(flank,sec.zones.get(flank));
        }
        for(int j=0;j<2;j++)send(focus,sec.zones.get(focus));
        for(int i=0;i<LIMIT;i++)if(seen[i] && orders[i]<0){
            double cost=Double.POSITIVE_INFINITY;
            int task=-1;
            for(int j=0;j<n;j++){
                if(assigned[j]>=PER_POINT)continue;
                var point=sec.zones.get(j);
                double d=Math.hypot(x[i]-point.x,z[i]-point.z)+assigned[j]*56
                        +(city.cap[j].holder==side && enemies[j]==0?165:0)
                        -(previous[i]==j?38:0)-(j==focus?42:0);
                if(d<cost){cost=d;task=j;}
            }
            if(task>=0){orders[i]=task;assigned[task]++;}
        }
        previousClock=city.clock;
    }

    public boolean heavy(SiegeCity city){
        int lead=side*(city.scoreOurs-city.scoreFoe);
        return escortCount()>=2 && city.clock>=90 && (lead<0 || city.clock>=900 && pressure);
    }

    public boolean free(double px,double pz){
        for(int i=0;i<padX.length;i++)if(reservedUntil[i]>previousClock &&
                Math.hypot(px-padX[i],pz-padZ[i])<12)return false;
        for(int i=0;i<LIMIT;i++)if(seen[i] && Math.hypot(px-x[i],pz-z[i])<12)return false;
        return true;
    }

    public void reserve(double px,double pz){
        padX[cursor]=px;padZ[cursor]=pz;reservedUntil[cursor]=previousClock+15;
        cursor=(cursor+1)%padX.length;
    }
}
