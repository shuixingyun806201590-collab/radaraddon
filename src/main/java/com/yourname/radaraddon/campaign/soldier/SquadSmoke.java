package com.yourname.radaraddon.campaign.soldier;

import com.yourname.radaraddon.eo.OpticalChannel;
import com.yourname.radaraddon.eo.OpticalObscurants;
import com.yourname.radaraddon.eo.OpticalSmokeVolume;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Shared tactical smoke lifecycle. No ownership filtering in the optical field. Signal markers never enter here. */
@Mod.EventBusSubscriber(modid = "radaraddon")
public final class SquadSmoke extends SavedData {
    static final String SPENT = "InfantrySmokeSpent";
    public static final int DURATION = 600;
    private final List<SoldierSmokeThrow> orders = new ArrayList<>();
    private final List<OpticalSmokeVolume> clouds = new ArrayList<>();
    private final Map<UUID, SoldierSmokeCloud> visuals = new HashMap<>();
    private final BionicSignals signals=new BionicSignals();
    static BionicSignals signals(ServerLevel level){return get(level).signals;}
    static boolean inside(ServerLevel level,Vec3 eye){
        long now=level.getGameTime();
        for(var volume:get(level).clouds){
            double r=volume.radius()*Math.min(1,.25+(now-volume.born())/60.0);
            if(volume.active(now) && volume.center().distanceToSqr(eye)<=r*r)return true;
        }
        return false;
    }
    private boolean installed;

    private static SquadSmoke get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(SquadSmoke::load, SquadSmoke::new, "radaraddon_infantry_smoke");
    }

    static boolean autonomous(SoldierMob actor) {
        return !(actor instanceof FriendlySoldier friend) || friend.owner() == null || friend.postGroup != null || actor.onFront();
    }

    public static String command(ServerLevel level, List<? extends SoldierMob> group) {
        return command(level,group,null);
    }
    static String command(ServerLevel level,List<? extends SoldierMob> group,Vec3 threat){
        if (!VsPhysics.isLiveLevel(level) || group.isEmpty()) return "§e班组不在场";
        SoldierMob first = group.get(0);
        Set<SoldierMob> team = new LinkedHashSet<>(group);
        for (SoldierBody mate : first.group().mates(first))
            if (mate.squad() == first.squad() && mate.side() == first.side() && mate.mob() instanceof SoldierMob actor) team.add(actor);
        team.removeIf(actor -> !actor.isAlive() || actor.level() != level || actor.squad() != first.squad()
                || actor.side() != first.side());
        if (team.isEmpty()) return "§e班组无人可用";
        var state = first.group().squad(first);
        if (state != null && state.smokeSpent) return "§e本班烟雾弹已用尽";
        SquadSmoke data = get(level);
        for (SoldierMob member : team) {
            if (member.smokeSpent) return "§e本班烟雾弹已用尽";
            if (member.smokeReserved || member.smoking()) return "§e全班正在投烟";
        }
        for (var order : data.orders) if (!Collections.disjoint(team, order.members)) return "§e全班正在投烟";
        if(first.ashFogWalker())team.removeIf(actor->!actor.smokeOperator());
        if(team.isEmpty())return "§e烟雾干扰手不在场";
        SoldierSmokeThrow order = new SoldierSmokeThrow(level, new ArrayList<>(team));
        int count = order.prepare(level,threat);
        if (count == 0) return "§e全班暂时无法投掷，烟雾弹保留";
        data.orders.add(order);
        return "§a全班投烟，" + count + " 人准备投掷";
    }

    /** The same one-shot charge is stored on member tags in transit, so changing simulation mode cannot refill it. */
    public static String remote(ServerLevel level, CompoundTag row) {
        var members = row.getList("people", 10);
        if (!VsPhysics.isLiveLevel(level) || members.isEmpty() || row.contains("carrier76") || row.getBoolean("aboard76"))
            return "§e班组暂时无法投掷";
        for (int i = 0; i < members.size(); i++)
            if (members.getCompound(i).getBoolean(SPENT)) return "§e本班烟雾弹已用尽";
        Vec3 at = new Vec3(row.getDouble("x"), row.getDouble("y"), row.getDouble("z"));
        if (!SoldierGrenadeWorld.finite(at)) return "§e无法确定班组位置";
        Vec3 advance = row.contains("gx") ? new Vec3(row.getDouble("gx")-at.x, 0, row.getDouble("gz")-at.z).normalize() : Vec3.ZERO;
        int count = 0;
        for (int i = 0; i < members.size(); i++) {
            var member = members.getCompound(i);
            Vec3 forward = advance.lengthSqr() > .5 ? advance : Vec3.directionFromRotation(0, member.getList("Rotation", 5).getFloat(0));
            Vec3 flank = new Vec3(forward.z, 0, -forward.x);
            Vec3 point = at.add(forward.scale(10)).add(flank.scale((i - (members.size()-1)*.5) * 2.2));
            if (!SoldierGrenadeWorld.finite(point)) continue;
            if (SoldierGrenadeWorld.loaded(level, at, point, 1)) {
                var floor = SoldierGrenadeWorld.clip(level, point.add(0,3,0), point.add(0,-4,0));
                if (floor == null || floor.miss()) continue;
                point = floor.location();
                Vec3 mid = at.lerp(point, .5).add(0, 3.3, 0);
                var a = SoldierGrenadeWorld.clip(level, at.add(0,1.65,0), mid);
                var b = SoldierGrenadeWorld.clip(level, mid, point.add(0,.1,0));
                if (a == null || b == null || !a.miss() || !b.miss()) continue;
            }
            cloud(level, point);
            count++;
        }
        if (count == 0) return "§e全班暂时无法投掷，烟雾弹保留";
        for (int i = 0; i < members.size(); i++) members.getCompound(i).putBoolean(SPENT, true);
        return "§a全班投烟，" + count + " 人已投掷";
    }

    public static boolean blocked(ServerLevel level, Vec3 from, Vec3 to) {
        return blocked(transmission(level, from, to));
    }

    static boolean blocked(double transmission) {
        return SoldierSmoke.blocks(transmission);
    }

    static double transmission(ServerLevel level, Vec3 from, Vec3 to) {
        return OpticalObscurants.transmission(level, from, to, OpticalChannel.TV);
    }

    static void cloud(ServerLevel level, Vec3 point) {
        if (!VsPhysics.isLiveLevel(level) || !SoldierGrenadeWorld.finite(point)) return;
        var data = get(level);
        long now = level.getGameTime();
        var volume = new OpticalSmokeVolume(UUID.randomUUID(), point.add(0,1.45,0), 6, now, now+DURATION, false);
        data.clouds.add(volume);
        OpticalObscurants.screen(level, volume.id(), volume.center(), now, now+DURATION);
        data.setDirty();
    }

    @SubscribeEvent public static void tick(TickEvent.LevelTickEvent e) {
        if (e.phase != TickEvent.Phase.END || !(e.level instanceof ServerLevel level) || !VsPhysics.isLiveLevel(level)) return;
        var data = get(level);
        data.orders.removeIf(order -> order.step(level));
        data.signals.tick(level);
        long now = level.getGameTime();
        for (Iterator<OpticalSmokeVolume> it=data.clouds.iterator(); it.hasNext();) {
            var v = it.next();
            if (!v.active(now)) {
                it.remove();
                var visual = data.visuals.remove(v.id());
                if (visual != null) visual.discard();
                data.setDirty();
                continue;
            }
            if (!data.installed) OpticalObscurants.screen(level, v.id(), v.center(), v.born(), v.expires());
            if (now != v.born() && now%10 != 0) continue;
            var current = data.visuals.get(v.id());
            if (current != null && !current.isRemoved()) continue;
            var at = v.center();
            if (!SoldierGrenadeWorld.loaded(level, at, at, 0)) continue;
            var cloud = new SoldierSmokeCloud(SoldierContent.CLOUD, level);
            cloud.setPos(at.x, at.y, at.z);
            cloud.born(v.born());
            if (level.addFreshEntity(cloud)) data.visuals.put(v.id(), cloud);
        }
        data.installed = true;
    }

    @Override public CompoundTag save(CompoundTag root) {
        var rows = new ListTag();
        for (var c : clouds) {
            var row = new CompoundTag();
            row.putLong("born", c.born());
            row.putDouble("x", c.center().x); row.putDouble("y", c.center().y); row.putDouble("z", c.center().z);
            rows.add(row);
        }
        root.put("clouds", rows);
        return root;
    }

    private static SquadSmoke load(CompoundTag root) {
        var data = new SquadSmoke();
        for (var t : root.getList("clouds", 10)) {
            var r = (CompoundTag)t;
            long born = r.getLong("born");
            Vec3 at = new Vec3(r.getDouble("x"), r.getDouble("y"), r.getDouble("z"));
            if (SoldierGrenadeWorld.finite(at))
                data.clouds.add(new OpticalSmokeVolume(UUID.randomUUID(), at, 6, born, born+DURATION, false));
        }
        return data;
    }
}
