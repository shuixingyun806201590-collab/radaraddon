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
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;

/** The launcher owns its real cells and firing animation. A node never creates a chunk ticket. */
public final class AirNode {
    final String id,side,dim;
    final boolean close;
    final BlockPos pos;
    final Vec3 center;
    final int range;
    private final ArrayList<AirIntercept> flights=new ArrayList<>(4);
    private long reload=-1, next;
    private AirTarget target;

    AirNode(ServerLevel level,BlockPos pos,String side,boolean close) {
        this(UUID.randomUUID().toString(),level.dimension().location().toString(),pos,side,close);
    }
    AirNode(CompoundTag n) {
        this(n.getString("id"),n.getString("dim"),BlockPos.of(n.getLong("pos")),n.getString("team"),n.getBoolean("close"));
    }
    private AirNode(String id,String dim,BlockPos pos,String side,boolean close) {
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
    boolean ready(ServerLevel level) {
        var device=ExistingBlockEntities.get(level,pos);
        return close ? device instanceof AiCiwsBlockEntity :
                device instanceof FleetLauncherBlockEntity rack && supported(rack);
    }

    CompoundTag write() {
        var n=new CompoundTag();
        n.putString("team",side);
        n.putString("dim",dim);
        n.putLong("pos",pos.asLong());
        n.putString("id",id);
        n.putBoolean("close",close);
        return n;
    }
    CompoundTag marker() {
        var tag=new CompoundTag();
        tag.putString("team",side);
        tag.putString("kind",close?"close":"long");
        tag.putInt("range",range);
        tag.putInt("x",pos.getX());
        tag.putInt("y",pos.getY());
        tag.putInt("z",pos.getZ());
        return tag;
    }
    CompoundTag view(MinecraftServer server) {
        var tag=marker();
        tag.putString("id",id);
        tag.putString("dim",dim);
        var base=EventPlatform.base(server,side);
        var world=base.level(server);
        boolean valid=world!=null && at(world,pos) && base.contains(world,center) && ready(world);
        tag.putBoolean("ready",valid);
        if (valid) {
            if (ExistingBlockEntities.get(world,pos) instanceof FleetLauncherBlockEntity rack)
                tag.putInt("ammo",rack.ammo());
            else if (ExistingBlockEntities.get(world,pos) instanceof AiCiwsBlockEntity gun)
                tag.putInt("ammo",gun.eventAmmo());
        }
        return tag;
    }

    public boolean close() {return close;}
    public String key() {return id;}
    public Entity missile(ServerLevel level) {
        return target==null || !close ? null : target.contact(level,this);
    }
    public CiwsVsTargeting.Aim hull(ServerLevel level) {
        return target==null || !close ? null : AirTarget.hull(level,this,target.ship());
    }

    void tick(ServerLevel level,boolean sample) {
        if (!ready(level)) {
            target=null;
            flights.clear();
            return;
        }
        if (sample) target=AirTarget.pick(level,this);
        var device=ExistingBlockEntities.get(level,pos);
        if (close || !(device instanceof FleetLauncherBlockEntity rack)) return;
        for (int i=flights.size()-1;i>=0;--i)
            if (!flights.get(i).advance(level,this)) flights.remove(i);
        long now=level.getGameTime();
        if (!rack.eventPrepare(id)) return;
        int seconds=EventPlatform.data(level.getServer()).refill;
        if (rack.ammo()>=AirRules.CAPACITY) reload=-1;
        else if (reload<0 || reload>now) reload=now;
        else if (!rack.busy() && AirRules.reloadDue(now,reload,seconds,rack.ammo()) && rack.reload()) reload=now;
        if (!sample || target==null || next>now || !rack.launchReady() || flights.size()>=4) return;
        for (var inFlight:flights) if (inFlight.target.equals(target)) return;
        Projectile round=FleetLaunch.create(level,rack.kind().round);
        if (round==null) return;
        round.getPersistentData().putString("eventStation",id);
        target.write(round.getPersistentData());
        if (rack.requestCampaign(round)) next=now+rack.kind().openTicks+12;
    }

    boolean release(ServerLevel level,Projectile round,Vec3 origin,Vec3 direction) {
        var tag=round.getPersistentData();
        if (close || !id.equals(tag.getString("eventStation")) || !EventPlatform.active(level.getServer())) return false;
        var track=AirTarget.read(tag);
        if (track.point(level,this)==null || flights.size()>=4) return false;
        flights.add(new AirIntercept(track,origin,direction));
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
            var device=ExistingBlockEntities.get(level,pos);
            if (device instanceof FleetLauncherBlockEntity rack && supported(rack)) rack.eventRestore();
            if (device instanceof AiCiwsBlockEntity gun) gun.eventRestore();
        }
    }
}
