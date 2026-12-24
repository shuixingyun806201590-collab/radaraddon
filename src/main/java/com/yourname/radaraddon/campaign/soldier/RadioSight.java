package com.yourname.radaraddon.campaign.soldier;

import com.yourname.radaraddon.vs2.WorldShipRayClip;
import java.util.*;
import net.minecraft.nbt.*;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** Per viewer. A contact contains only a witnessed position, never an entity reference or destination. */
public final class RadioSight {
    private static final Map<ServerPlayer,RadioSight> VIEWS=new WeakHashMap<>();
    // Bound stale clutter while retaining a short gap for the staggered visibility scan.
    static final int LAST_SEEN=20, EXPIRE=100;
    static int visibility(long age){
        return age<0 || age>=EXPIRE ? -1 : age>=LAST_SEEN ? 0 : 1;
    }
    private final Map<Integer,CompoundTag> last=new LinkedHashMap<>();
    private long refresh;
    private int cursor;
    private net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> world;
    public static void append(ServerPlayer viewer,CompoundTag packet){
        var view=VIEWS.computeIfAbsent(viewer,k->new RadioSight());
        var level=viewer.serverLevel();
        long now=level.getGameTime();
        if(level.dimension()!=view.world){
            view.world=level.dimension();view.last.clear();view.refresh=0;
        }
        if(now>=view.refresh){
            view.refresh=now+10;
            view.last.values().removeIf(row->now-row.getLong("seen")>=EXPIRE);
            view.scan(level,viewer,now);
        }
        ListTag contacts=new ListTag();
        for(var row:view.last.values()){
            int visibility=visibility(now-row.getLong("seen"));
            if(visibility<0)continue;
            var copy=row.copy();
            copy.putBoolean("lost",visibility==0);
            copy.remove("seen");contacts.add(copy);
        }
        packet.put("contacts",contacts);
    }
    private void scan(ServerLevel l,ServerPlayer viewer,long now){
        List<SoldierMob> enemies=new ArrayList<>(SiegeInfantry.everyone());
        List<LivingEntity> observers=new ArrayList<>();
        if(!viewer.isSpectator() && viewer.isAlive())observers.add(viewer);
        for(var friend:FriendGroup.all(l))if(friend.isAlive() && !friend.idle)observers.add(friend);
        for(var unit:FrontPlatoon.field())if(unit.level()==l && unit.isAlive()){
            if(unit instanceof FriendlySoldier)observers.add(unit);else enemies.add(unit);
        }
        com.yourname.radaraddon.campaign.RegionOrders.witnessed(viewer,(squad,p)->{
            var row=new CompoundTag();
            row.putLong("seen",now);row.putInt("x",(int)Math.floor(p.x));row.putInt("z",(int)Math.floor(p.z));
            if(squad<0)row.putInt("vehicle76",(squad>>>26)&7);
            last.put(squad,row);
            if(last.size()>64)last.remove(last.keySet().iterator().next());
        });
        Map<Long,Vec3> armor=new HashMap<>();
        if(!enemies.isEmpty())com.yourname.radaraddon.campaign.FriendlyArmor.radioEyes(viewer,armor::put);
        int rays=0;
        for(int n=0;n<Math.min(96,enemies.size()) && rays<18;n++){
            var target=enemies.get(Math.floorMod(cursor++,enemies.size()));
            if(target.level()!=l || !target.isAlive())continue;
            var known=last.get(target.squad());
            if(known!=null && now==known.getLong("seen"))continue;
            LivingEntity nearest=null;double best=192*192;
            for(var eye:observers){
                double dist=eye.distanceToSqr(target);
                if(dist<best){best=dist;nearest=eye;}
            }
            var point=target.getEyePosition();
            boolean observed=nearest!=null && ++rays<=18 && visible(l,nearest.getEyePosition(),point,0);
            if(!observed && nearest!=null && nearest!=viewer && !viewer.isSpectator() && viewer.isAlive()
                    && viewer.distanceToSqr(target)<=192*192 && ++rays<=18)
                observed=visible(l,viewer.getEyePosition(),point,0);
            if(!observed && rays<18){
                double range=192*192;
                long ship=0;
                Vec3 eye=null;
                for(var entry:armor.entrySet()){
                    double dist=entry.getValue().distanceToSqr(point);
                    if(dist<range){range=dist;eye=entry.getValue();ship=entry.getKey();}
                }
                if(eye!=null){rays++;observed=visible(l,eye,point,ship);}
            }
            if(!observed)continue;
            CompoundTag row=new CompoundTag();
            row.putLong("seen",now);
            row.putInt("x",target.getBlockX());row.putInt("z",target.getBlockZ());
            row.putBoolean("inside",l.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,target.getBlockX(),target.getBlockZ())>target.getY()+2);
            last.put(target.squad(),row);
            if(last.size()>64)last.remove(last.keySet().iterator().next());
        }
    }
    private static boolean visible(ServerLevel l,Vec3 from,Vec3 to,long hull){
        int steps=1+(int)(from.distanceTo(to)/4);
        for(int i=0;i<=steps;i++){
            var p=from.lerp(to,(double)i/steps);
            if(l.getChunkSource().getChunkNow(((int)Math.floor(p.x))>>4,((int)Math.floor(p.z))>>4)==null)return false;
        }
        if(com.yourname.radaraddon.weather.RegionalWeatherAccess.enabled(l)
                && com.yourname.radaraddon.weather.RadioWeather.depth(l,from,to)<.22)return false;
        var hit=WorldShipRayClip.clip(l,from,to,hull);
        return hit!=null && hit.miss();
    }
}
