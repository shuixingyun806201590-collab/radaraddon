package com.yourname.radaraddon.eventplatform.air;

import com.yourname.radaraddon.aps.CiwsVsTargeting;
import com.yourname.radaraddon.block.entity.AiCiwsBlockEntity;
import com.yourname.radaraddon.eventplatform.EventPlatform;
import com.yourname.radaraddon.fleet.FleetLaunch;
import com.yourname.radaraddon.fleet.FleetLauncherBlockEntity;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import java.util.ArrayList;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;

/** The launcher owns its real cells and firing animation. A node never creates a chunk ticket. */
public final class AirNode {
    final String id,side,dim;
    final boolean close, managed;
    final AirCycle cycle=new AirCycle();
    final BlockPos radar;
    final Direction facing;
    final BlockPos pos;
    final Vec3 center;
    final int range;
    private final ArrayList<AirIntercept> flights=new ArrayList<>(4);
    private long reload=-1, next;
    private AirTarget target;
    private boolean remnants;

    AirNode(ServerLevel level,BlockPos pos,String side,boolean close) {
        this(level,pos,side,close,null,pos);
    }
    AirNode(ServerLevel level,BlockPos pos,String side,boolean close,Direction facing,BlockPos radar) {
        this(UUID.randomUUID().toString(),level.dimension().location().toString(),pos,side,close,facing,radar);
    }
    AirNode(CompoundTag n) {
        this(n.getString("id"),n.getString("dim"),BlockPos.of(n.getLong("pos")),n.getString("team"),n.getBoolean("close"),
                n.contains("face") ? Direction.from2DDataValue(n.getInt("face")) : null, BlockPos.of(n.getLong("radar")));
        cycle.repair=n.getLong("repair");
        remnants=cycle.repair!=0;
        cycle.refill=n.getLong("refill");
        cycle.mute=n.getLong("mute");
        cycle.retired=n.getBoolean("retired");
    }
    private AirNode(String id,String dim,BlockPos pos,String side,boolean close,Direction facing,BlockPos radar) {
        this.facing=facing;
        this.managed=facing!=null;
        this.radar=managed && !close ? radar.immutable() : pos.immutable();
        this.id=id;
        this.dim=dim;
        this.side=side;
        this.close=close;
        this.pos=pos.immutable();
        center=Vec3.atCenterOf(pos);
        range=close ? AirRules.CLOSE_RANGE : AirRules.LONG_RANGE;
    }
    boolean at(ServerLevel level,BlockPos position) {
        return dim.equals(level.dimension().location().toString()) && pos.equals(position);
    }
    static boolean supported(FleetLauncherBlockEntity rack) {
        return rack.intact() && rack.kind().sam() && rack.kind().cells==AirRules.CAPACITY;
    }
    private boolean intact(ServerLevel level) {
        if (managed && (!cycle.armed(level.getGameTime()) || !AirSite.tagged(ExistingBlockEntities.get(level,pos),id)
                || !close && !AirSite.tagged(ExistingBlockEntities.get(level,radar),id))) return false;
        var device=ExistingBlockEntities.get(level,pos);
        return close ? device instanceof AiCiwsBlockEntity :
                device instanceof FleetLauncherBlockEntity rack && supported(rack);
    }

    boolean ready(ServerLevel level) {
        return intact(level) && (!managed || close || ExistingBlockEntities.get(level,radar)
                instanceof com.yourname.radaraddon.array.ArrayCoreEntity array && array.isAntennaAvailable());
    }

    CompoundTag write() {
        var n=new CompoundTag();
        n.putString("team",side);
        n.putString("dim",dim);
        n.putLong("pos",pos.asLong());
        n.putString("id",id);
        n.putBoolean("close",close);
        if (managed) {
            n.putLong("radar",radar.asLong());
            n.putInt("face",facing.get2DDataValue());
            n.putLong("repair",cycle.repair);
            n.putLong("mute",cycle.mute);
            n.putLong("refill",cycle.refill);
            n.putBoolean("retired",cycle.retired);
        }
        return n;
    }
    CompoundTag marker(long now) {
        var tag=new CompoundTag();
        tag.putString("team",side);
        tag.putString("state",cycle.state(now));
        long due=cycle.repair>0 ? cycle.repair : cycle.mute>now ? cycle.mute : cycle.refill;
        tag.putInt("remaining",(int)Math.min(AirCycle.REPAIR,Math.max(0,due-now)));
        tag.putString("kind",close?"close":"long");
        tag.putInt("range",range);
        tag.putInt("x",pos.getX());
        tag.putInt("y",pos.getY());
        tag.putInt("z",pos.getZ());
        return tag;
    }
    CompoundTag view(MinecraftServer server) {
        var tag=marker(server.overworld().getGameTime());
        tag.putString("id",id);
        tag.putString("dim",dim);
        var base=EventPlatform.base(server,side);
        var world=base.level(server);
        boolean valid=world!=null && at(world,pos) && base.contains(world,center) && ready(world);
        tag.putBoolean("ready",valid);
        if (managed && cycle.repair==0 && (!valid || !EventPlatform.active(server))) tag.putString("state","SILENT");
        if (valid) {
            if (ExistingBlockEntities.get(world,pos) instanceof FleetLauncherBlockEntity rack)
                tag.putInt("ammo",rack.ammo());
            else if (ExistingBlockEntities.get(world,pos) instanceof AiCiwsBlockEntity gun)
                tag.putInt("ammo",gun.eventAmmo());
        }
        return tag;
    }

    public boolean close() {return close;}
    public boolean controls(ServerLevel level,AiCiwsBlockEntity gun) {
        return close && cycle.armed(level.getGameTime()) && (!managed || AirSite.tagged(gun,id))
                && EventPlatform.active(level.getServer()) && EventPlatform.base(level.getServer(),side).contains(level,center);
    }
    public String key() {return id;}
    public Entity missile(ServerLevel level) {
        return target==null || !close ? null : target.contact(level,this);
    }
    public CiwsVsTargeting.Aim hull(ServerLevel level) {
        return target==null || !close ? null : AirTarget.hull(level,this,target.ship());
    }

    CiwsVsTargeting.Aim track(ServerLevel level) {
        return target==null ? null : AirTarget.hull(level,this,target.ship());
    }

    // A missing chunk is unknown. Only a missing core in a loaded chunk implies destruction.
    boolean maintain(ServerLevel level,boolean live) {
        if (!managed) return false;
        long now=level.getGameTime();
        if (cycle.repair==0 && AirSite.broken(level,this)) {
            cycle.destroy(now);
            target=null;
            flights.clear();
            remnants=!AirSite.erase(level,this);
            return true;
        }
        if (cycle.repair!=0) {
            if (remnants) remnants=!AirSite.erase(level,this);
            if (!remnants && cycle.due(now) && AirSite.loaded(level,this) && AirSite.build(level,this,null)) {
                cycle.rebuilt();
                next=now+AirCycle.STAGGER;
                return true;
            }
            return false;
        }
        AirSite.identify(level,this,pos,live);
        if (!close) {
            AirSite.identify(level,this,radar,live);
            AirSite.radiate(level,this,live && intact(level));
        }
        return false;
    }

    void tick(ServerLevel level,boolean sample) {
        if (!EventPlatform.base(level.getServer(),side).contains(level,center)) {
            restore(level.getServer());
            return;
        }
        if (sample && managed && !close && cycle.repair==0 && AirSite.loaded(level,this) && !AirSite.broken(level,this)) {
            if (AirTarget.evade(level,this)) EventAir.save(level.getServer());
        }
        if (!ready(level)) {
            target=null;
            flights.clear();
            return;
        }
        if (sample) {
            target=AirTarget.pick(level,this);
            if (managed && !close) AirSite.radiate(level,this,true);
        }
        var device=ExistingBlockEntities.get(level,pos);
        if (close || !(device instanceof FleetLauncherBlockEntity rack)) return;
        for (int i=flights.size()-1;i>=0;--i)
            if (!flights.get(i).advance(level,this)) flights.remove(i);
        long now=level.getGameTime();
        if (!rack.eventPrepare(id)) return;
        if (managed) {
            long before=cycle.refill;
            if (rack.ammo()>=AirRules.CAPACITY) cycle.refill=0;
            else if (cycle.refill==0) cycle.launched(now);
            while (!rack.busy() && cycle.needsRound(now,rack.ammo()) && rack.reload()) cycle.restocked(rack.ammo());
            if (cycle.refill!=before) EventAir.save(level.getServer());
        } else {
            int seconds=EventPlatform.data(level.getServer()).refill;
            if (rack.ammo()>=AirRules.CAPACITY) reload=-1;
            else if (reload<0 || reload>now) reload=now;
            else if (!rack.busy() && AirRules.reloadDue(now,reload,seconds,rack.ammo()) && rack.reload()) reload=now;
        }
        if (!sample || target==null || next>now || !rack.launchReady() || flights.size()>=4) return;
        for (var inFlight:flights) if (inFlight.target.equals(target)) return;
        if (!EventAir.available(side,now)) return;
        Projectile round=FleetLaunch.create(level,rack.kind().round);
        if (round==null) return;
        round.getPersistentData().putString("eventStation",id);
        round.getPersistentData().putLong("eventRound",EventPlatform.round(level.getServer()));
        target.write(round.getPersistentData());
        if (rack.requestCampaign(round)) {
            next=now+rack.kind().openTicks+12;
            EventAir.reserve(side,now);
        }
    }

    boolean release(ServerLevel level,Projectile round,Vec3 origin,Vec3 direction) {
        var tag=round.getPersistentData();
        if (close || !id.equals(tag.getString("eventStation")) || !EventPlatform.active(level.getServer())) return false;
        if (!ready(level) || !tag.contains("eventRound") || tag.getLong("eventRound")!=EventPlatform.round(level.getServer())
                || !EventPlatform.base(level.getServer(),side).contains(level,center)) return false;
        var track=AirTarget.read(tag);
        if (track.point(level,this)==null || flights.size()>=4) return false;
        flights.add(new AirIntercept(track,origin,direction));
        if (managed) {
            cycle.launched(level.getGameTime());
            EventAir.save(level.getServer());
        }
        var sound=net.minecraftforge.registries.ForgeRegistries.SOUND_EVENTS.getValue(
                new net.minecraft.resources.ResourceLocation("radaraddon","missile_launcher"));
        if (sound!=null) level.playSound(null,origin.x,origin.y,origin.z,sound,net.minecraft.sounds.SoundSource.BLOCKS,2,.92f);
        return true;
    }

    void restore(MinecraftServer srv) {
        flights.clear();
        target=null;
        reload=-1;
        next=0;
        for (var level:srv.getAllLevels()) if (at(level,pos)) {
            if (managed) {
                AirSite.identify(level,this,pos,false);
                AirSite.identify(level,this,radar,false);
                AirSite.radiate(level,this,false);
            }
            var device=ExistingBlockEntities.get(level,pos);
            if (managed && !AirSite.tagged(device,id)) continue;
            if (device instanceof FleetLauncherBlockEntity rack && supported(rack)) rack.eventRestore();
            if (device instanceof AiCiwsBlockEntity gun) gun.eventRestore();
        }
    }
}
