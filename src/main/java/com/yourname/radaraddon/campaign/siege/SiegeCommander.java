package com.yourname.radaraddon.campaign.siege;

import java.util.Arrays;

/** One independent assignment table per side. A partially loaded squad occupies one slot. */
public final class SiegeCommander {
    public static final int LIMIT=20, PER_POINT=4;
    public static final int DIRECT=0, ADVANCE=1, PATROL=2;
    private static final int RESERVATIONS=LIMIT+8;
    private static final double COMMIT_SECONDS=35;
    private final int side;
    private final int[] ids=new int[LIMIT], previous=new int[LIMIT], orders=new int[LIMIT], frontage=new int[LIMIT];
    private final double[] x=new double[LIMIT],z=new double[LIMIT];
    private final double[] committedUntil=new double[LIMIT];
    private final boolean[] guarding=new boolean[LIMIT];
    private final int[] movement=new int[LIMIT];
    private final int[] observed=new int[LIMIT],samples=new int[LIMIT];
    private final double[] sumX=new double[LIMIT],sumZ=new double[LIMIT];
    private final double[] padX=new double[RESERVATIONS],padZ=new double[RESERVATIONS];
    private final double[] reservedUntil=new double[RESERVATIONS];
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
    private int[] assigned=new int[0],desired=new int[0],priority=new int[0],committed=new int[0],occupied=new int[0];

    public SiegeCommander(int side){
        this.side=side;
        Arrays.fill(ids,-1);
        Arrays.fill(orders,-1);
        Arrays.fill(frontage,-1);
    }

    public void begin(){
        strength=0;
    }

    public void observe(int id,double px,double pz){
        if(id<0)return;
        int k=0;
        while(k<strength && observed[k]!=id)k++;
        if(k==strength){
            if(strength==LIMIT)return;
            observed[strength++]=id;
            sumX[k]=sumZ[k]=0;
            samples[k]=0;
        }
        sumX[k]+=px; sumZ[k]+=pz; samples[k]++;
    }

    private int index(int id){
        for(int i=0;i<LIMIT;i++)if(ids[i]==id)return i;
        return -1;
    }

    /** Stable across roster traversal order. A new squad can take a vacated slot on this very muster. */
    private void roster(){
        for(int i=0;i<LIMIT;i++)if(ids[i]>=0){
            int j=0;
            while(j<strength && observed[j]!=ids[i])j++;
            if(j==strength){
                ids[i]=orders[i]=frontage[i]=-1;
                guarding[i]=false;
            }
        }
        for(int j=0;j<strength;j++){
            int i=index(observed[j]);
            if(i<0){i=index(-1);ids[i]=observed[j];}
            x[i]=sumX[j]/samples[j]; z[i]=sumZ[j]/samples[j];
            previous[i]=orders[i];
            orders[i]=-1;
        }
    }

    public int stagingSlot(int id){return id<0?-1:index(id);}

    /** One read per field slot after planning. Live and remote members share this centroid. */
    public int squadAt(int slot){return ids[slot];}
    public int movementAt(int slot){return movement[slot];}
    public double distanceAt(int slot,double px,double pz){return Math.hypot(x[slot]-px,z[slot]-pz);}

    public int target(int id){
        int k=stagingSlot(id);
        return k<0?-1:orders[k];
    }

    /** An assigned point's stable formation position, or -1 for a reserve. */
    public int frontageSlot(int id){
        int i=stagingSlot(id);
        return i<0 || orders[i]<0?-1:frontage[i];
    }

    public int escortCount(){return focus<0?0:assigned[focus];}

    private double distance(int i,SiegeZone zone){
        return Math.hypot(x[i]-zone.x,z[i]-zone.z);
    }

    private boolean secure(SiegeCity city,int point,int[] enemies,int[] armor){
        var cap=city.cap[point];
        return cap.holder==side && side*cap.v>=.999 && enemies[point]==0 && armor[point]==0;
    }

    // Give every owned point its first guard before committing extra squads anywhere.
    // Then cover every approach, reinforce threatened positions and retain a second guard.
    private void allocate(SiegeCity city,int[] enemies,int[] armor){
        int n=city.sectors,limit=n<5?PER_POINT+1:PER_POINT;
        for(int spare=Math.min(strength,n*limit);spare>0;spare--){
            int best=Integer.MIN_VALUE,pick=-1;
            for(int j=0;j<n;j++){
                int i=side>0?j:n-1-j,k=desired[i];
                boolean breakthrough=i==focus && (armor[i]>0 || enemies[i]>=3);
                if(k>=(breakthrough?PER_POINT+1:limit))continue;
                boolean own=city.cap[i].holder==side, safe=secure(city,i,enemies,armor);
                int rank;
                if(k==0)rank=own?5:4;
                else if(!safe && (committed[i]>k || k==1 && (i==focus || own)))rank=3;
                else if(k==1 && own)rank=2;
                else rank=safe?0:1;
                int score=rank*1000+priority[i]-k*18+(i==focus?28:0)+(committed[i]>k?160:0);
                if(score>best){best=score;pick=i;}
            }
            desired[pick]++;
        }
    }

    private void fill(int point,SiegeZone zone,boolean own,boolean retain,double clock){
        while(assigned[point]<desired[point]){
            int pick=-1;
            double best=Double.POSITIVE_INFINITY;
            for(int i=0;i<LIMIT;i++){
                if(ids[i]<0 || orders[i]>=0 || retain && previous[i]!=point)continue;
                double cost=distance(i,zone);
                if(retain && own && guarding[i])cost-=2000;
                if(cost<best){best=cost;pick=i;}
            }
            if(pick<0)return;
            if(!retain){
                frontage[pick]=Integer.numberOfTrailingZeros(~occupied[point]);
                committedUntil[pick]=clock+COMMIT_SECONDS;
            }
            occupied[point]|=1<<frontage[pick];
            orders[pick]=point;
            guarding[pick]=own && assigned[point]<2;
            movement[pick]=assigned[point]<2?DIRECT:assigned[point]==3?PATROL:ADVANCE;
            assigned[point]++;
        }
    }

    public void plan(SiegeCity city,SiegeSectors sec,SiegeTally tally,int[] armor){
        roster();
        int n=city.sectors;
        if(assigned.length!=n){
            assigned=new int[n];desired=new int[n];priority=new int[n];committed=new int[n];occupied=new int[n];
        }
        Arrays.fill(assigned,0);
        Arrays.fill(desired,0);
        Arrays.fill(committed,0);
        Arrays.fill(occupied,0);
        for(int i=0;i<LIMIT;i++){
            int p=previous[i];
            if(ids[i]>=0 && p>=0 && p<n && (city.clock<committedUntil[i]
                    || distance(i,sec.zones.get(p))<=sec.radius[p]+16))committed[p]++;
        }
        int[] friendly=side>0?tally.players:tally.enemies;
        int[] enemies=side>0?tally.enemies:tally.players;
        int mid=city.squareSector();
        if(mid<0)mid=n/2;
        int best=Integer.MIN_VALUE,oldFocus=focus;
        for(int j=0;j<n;j++){
            int i=side>0?j:n-1-j;
            SiegeCapture c=city.cap[i];
            boolean guard=c.holder==side;
            boolean losing=guard && !secure(city,i,enemies,armor);
            boolean adjacent=false;
            for(int j2:sec.links[i])if(city.cap[j2].holder==-side){adjacent=true;break;}
            int value=(losing?48:guard?0:c.holder==0?12:18)+(adjacent?8:0)+Math.min(12,enemies[i])*2+
                    Math.min(12,armor[i])*8+(friendly[i]>0 && enemies[i]>0?14:0)+(i==mid?4:0);
            priority[i]=value;
            if(i==oldFocus)value+=8;
            if(value>best){focus=i;best=value;}
        }
        threat=enemies[focus]+3*armor[focus];
        pressure=enemies[mid]>=3 && friendly[mid]>0 || threat>=4;
        allocate(city,enemies,armor);
        // Lock incumbents across all sectors first, so a casualty cannot pull guards off another point.
        for(int i=0;i<n;i++)fill(i,sec.zones.get(i),city.cap[i].holder==side,true,city.clock);
        for(int pass=0;pass<2;pass++)for(int j=0;j<n;j++){
            int i=side>0?j:n-1-j;
            boolean own=city.cap[i].holder==side;
            if(own==(pass==0))fill(i,sec.zones.get(i),own,false,city.clock);
        }
        // Keep two squads on each objective, even with holes in the frontage slots.
        for(int i=0;i<LIMIT;i++){
            int p=orders[i];
            if(ids[i]<0 || !city.conquest)movement[i]=DIRECT;
            else if(p<0)movement[i]=PATROL;
            else if(movement[i]!=DIRECT){
                // Infantry contact alone should not empty the streets. The fourth squad
                // screens the approaches as long as the point still has a friendly presence.
                boolean screening=movement[i]==PATROL && friendly[p]>0 && enemies[p]>0 && armor[p]==0;
                if(secure(city,p,enemies,armor))movement[i]=PATROL;
                else if(!screening)movement[i]=city.cap[p].holder==side || armor[p]>0
                        || distance(i,sec.zones.get(p))<=sec.radius[p]+16?DIRECT:ADVANCE;
            }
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
        for(int i=0;i<LIMIT;i++)if(ids[i]>=0 && Math.hypot(px-x[i],pz-z[i])<12)return false;
        return true;
    }

    public void reserve(double px,double pz){
        padX[cursor]=px;padZ[cursor]=pz;reservedUntil[cursor]=previousClock+15;
        cursor=(cursor+1)%padX.length;
    }
}
