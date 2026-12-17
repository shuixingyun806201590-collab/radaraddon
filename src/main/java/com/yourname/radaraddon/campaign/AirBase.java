package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.city.CityAirport;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import net.minecraft.server.level.ServerLevel;

/** A light runway descriptor. Never keep a city plan or request chunks for airport checks. */
final class AirBase {
    final int slot,x,y,z,dx,dz,length;
    final long seed;
    final int[] stock=AirRules.CAP.clone();
    final long[] replenish=new long[3];
    long missing,nextLaunch;
    int state;
    AirBase(int slot,long seed,int x,int y,int z,int dx,int dz,int length){
        this.slot=slot;this.seed=seed;this.x=x;this.y=y;this.z=z;this.dx=dx;this.dz=dz;this.length=length;
    }
    static AirBase from(int slot,long seed,CityAirport a){
        if(a==null)return null;
        return new AirBase(slot,seed,a.x(a.first,23),a.floor,a.z(a.first,23),a.ux,a.uz,a.length());
    }
    Vec3 axis(){return new Vec3(dx,0,dz);}
    Vec3 start(){return new Vec3(x+.5,y+9,z+.5).add(axis().scale(22));}
    boolean ready(long now){return state<AirRules.CLOSED && now>=nextLaunch;}
    void spend(int type,long now){
        if(stock[type]<=0)throw new IllegalStateException("empty airport");
        if(stock[type]--==AirRules.CAP[type])replenish[type]=now+AirRules.REPLACE[type];
    }
    void returned(int type){
        if(stock[type]<AirRules.CAP[type])stock[type]++;
        if(stock[type]==AirRules.CAP[type])replenish[type]=0;
    }
    boolean refresh(ServerLevel l,long now){
        long old=missing;
        int before=state;
        boolean taken=CampaignCitySiege.taken(l,slot),changed=false;
        var sectors=CampaignCitySiege.sectorsOf(slot);
        if(sectors!=null)for(int i=0;i<sectors.zones.size();i++){
            if(sectors.zones.get(i).kind==com.yourname.radaraddon.campaign.siege.SiegeZone.AIRPORT
                    &&CampaignCitySiege.holder(slot,i)==com.yourname.radaraddon.campaign.siege.SiegeCapture.OURS)taken=true;
        }
        if(!taken){
            // Only resample loaded strips. Unloading a damaged field cannot repair it.
            for(int i=0;i<60;i++){
                int a=(i/3*2+1)*length/40, b=(i%3-1)*10;
                int px=x+dx*a-dz*b,pz=z+dz*a+dx*b;
                var chunk=l.getChunkSource().getChunkNow(px>>4,pz>>4);
                if(chunk==null)continue;
                BlockPos p=new BlockPos(px,y-1,pz);
                if(chunk.getBlockState(p).isAir()||!chunk.getBlockState(p).getFluidState().isEmpty())missing|=1L<<i;
                else missing&=~(1L<<i);
            }
            for(int i=0;i<stock.length;i++){
                int n=AirRules.restore(stock[i],i,now,replenish[i]);
                if(n!=stock[i]){
                    replenish[i]=n==AirRules.CAP[i]?0:replenish[i]+(n-stock[i])*AirRules.REPLACE[i];
                    stock[i]=n;changed=true;
                }
            }
        }
        state=AirRules.status(taken,Long.bitCount(missing));
        return changed||before!=state||old!=missing;
    }
    CompoundTag save(){
        var t=new CompoundTag();
        t.putInt("slot",slot);t.putInt("x",x);t.putInt("y",y);t.putInt("z",z);
        t.putInt("dx",dx);t.putInt("dz",dz);t.putInt("len",length);t.putLong("seed",seed);
        t.putLong("holes",missing);t.putLong("next",nextLaunch);
        t.putIntArray("stock",stock.clone());t.putLongArray("due",replenish.clone());
        return t;
    }
    static AirBase load(CompoundTag t){
        AirBase a=new AirBase(t.getInt("slot"),t.getLong("seed"),t.getInt("x"),t.getInt("y"),t.getInt("z"),
                t.getInt("dx"),t.getInt("dz"),t.getInt("len"));
        if(a.slot<0||a.slot>=64||Math.abs((long)a.dx)+Math.abs((long)a.dz)!=1||a.length<100||a.length>4096)return null;
        a.missing=t.getLong("holes");a.nextLaunch=t.getLong("next");
        a.state=AirRules.status(false,Long.bitCount(a.missing));
        int[] n=t.getIntArray("stock");long[] due=t.getLongArray("due");
        if(n.length==3&&due.length==3)for(int i=0;i<3;i++){
            a.stock[i]=Math.max(0,Math.min(n[i],AirRules.CAP[i]));a.replenish[i]=due[i];
        }
        return a;
    }
}
