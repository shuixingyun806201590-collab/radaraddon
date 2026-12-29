package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.front.FrontPressure;
import com.yourname.radaraddon.campaign.front.FrontRoster;
import com.yourname.radaraddon.campaign.siege.*;
import com.yourname.radaraddon.campaign.soldier.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** One disposable NPC platoon per attacking town. Never enters capture, orders or logistics accounts. */
final class CampaignBridgehead {
    private static final CampaignBridgehead[] ACTIVE = new CampaignBridgehead[CampaignCitySiege.MAX_SLOTS];
    private final BridgeheadWaves waves = new BridgeheadWaves();
    private final FrontPlatoon troops;
    private int cursor, rotation;

    private CampaignBridgehead(long key) {
        troops = new FrontPlatoon(true, key, new FrontPressure(key), new FrontRoster());
    }

    static void restored(int slot, long seed, SiegeCity city) {
        // lastTaken is already saved by SiegeCity. Don't replay the first capture after a restart.
        if (city.lastTaken >= 0) get(slot, seed).waves.restored();
    }

    private static CampaignBridgehead get(int slot, long seed) {
        if (ACTIVE[slot] == null) ACTIVE[slot] = new CampaignBridgehead(seed ^ (0x434954590000L + slot));
        return ACTIVE[slot];
    }

    static void clear() {
        for (int i=0; i<ACTIVE.length; ++i) end(i);
    }

    static void end(int slot) {
        if (ACTIVE[slot] != null) ACTIVE[slot].troops.close();
        ACTIVE[slot] = null;
    }

    static void update(ServerLevel l, CampaignSavedData data, int slot, SiegeCity city, SiegeSectors sec,
                       List<ServerPlayer> near) {
        if (city.won()) { end(slot); return; }
        int held = city.held();
        if (ACTIVE[slot] == null && held == 0) return;
        CampaignBridgehead pool = get(slot, l.getSeed());
        long now = l.getGameTime();
        // A lost flag changes the wave gate only. Do not shrink the live limit when players leave.
        pool.troops.update(now, now, BridgeheadWaves.LIMIT);
        boolean allowed = !city.paused() && CampaignNuke.phase(l, slot) != 1;
        int count = pool.waves.request(now, held, allowed ? near.size() : 0, pool.troops.count());
        if (held == 0) return;
        if (allowed && !near.isEmpty() && pool.waves.first(held)) {
            for (ServerPlayer p : near) {
                p.playNotifySound(com.yourname.radaraddon.init.ModSounds.ASSAULT_WHISTLE.get(),
                        net.minecraft.sounds.SoundSource.PLAYERS, .55f, 1f);
                p.sendSystemMessage(Component.literal("§b[争夺战] 桥头堡已建立，前线友军开始增援！"));
            }
        }
        pool.advance(l, data, city, sec, count);
    }

    private void advance(ServerLevel l, CampaignSavedData data, SiegeCity city, SiegeSectors sec, int count) {
        SoldierWorld world = new SoldierWorld(l);
        int n = city.sectors, tests = 0;
        // Redirect the nearest section already in or next to a threatened sector. Other waves still push.
        int respond = -1;
        SiegeZone relief = null;
        double nearest = Double.POSITIVE_INFINITY;
        for (int j=0; j<n; j++) {
            SiegeCapture cap=city.cap[j];
            if (cap.holder!=SiegeCapture.OURS || cap.status!=SiegeCapture.LOSING
                    && cap.status!=SiegeCapture.CONTESTED && cap.status!=SiegeCapture.BLOCKED) continue;
            SiegeZone point=sec.zones.get(j);
            for (int i=0; i<BridgeheadWaves.LIMIT; i++) {
                var member=troops.at(i);
                if (member==null || !member.isAlive()) continue;
                int at=sec.at(member.getBlockX(),member.getBlockZ());
                if (at!=j && (at<0 || !sec.touch[at][j])) continue;
                double distance=member.distanceToSqr(point.x,point.level,point.z);
                if (distance >= nearest) continue;
                nearest=distance;
                respond=i/5;
                relief=point;
            }
        }
        // Do not let an unsafe or unloaded sector starve the other platoon sections.
        int first = rotation;
        for (int q=0; q<5; ++q) {
            int base = ((q+first)%5)*5;
            int edge = BridgeheadWaves.edge(city.cap, sec.touch, base / 5);
            if (edge < 0) break;
            int from = edge / n;
            SiegeZone rear = sec.zones.get(from), enemy = sec.zones.get(edge % n);
            double yaw = Math.atan2(enemy.z - rear.z, enemy.x - rear.x);
            double dx = Math.cos(yaw), dz = Math.sin(yaw);
            for (int i=base; i<Math.min(base+5,BridgeheadWaves.LIMIT); i++) {
                int side = (i-base-2)*3;
                BlockPos goal = new BlockPos(enemy.x-(int)Math.round(dz*side), enemy.level,
                        enemy.z+(int)Math.round(dx*side));
                var soldier = troops.at(i);
                if (soldier != null) {
                    troops.movePost(soldier, base/5!=respond ? goal :
                            new BlockPos(relief.x-(int)Math.round(dz*side),relief.level,relief.z+(int)Math.round(dx*side)));
                    continue;
                }
                if (count <= 0 || tests >= 16) continue;
                for (int trial=0; trial<8 && tests<16; trial++) {
                    ++tests;
                    int k = Math.floorMod(cursor++, 48);
                    double angle = yaw + Math.PI + (k%8-3.5)*.40;
                    int range = 10 + (k/8)*4;
                    int x = rear.x + (int)Math.round(range*Math.cos(angle));
                    int z = rear.z + (int)Math.round(range*Math.sin(angle));
                    if (tests == 16) rotation = (base / 5 + 1) % 5;
                    if (sec.at(x,z)!=from || !world.loaded(x,z)) continue;
                    BlockPos p = site(l,world,x,rear.level,z);
                    if (p == null || !safe(l,data,p)) continue;
                    if (troops.spawn(l,i,p,goal,(float)Math.toDegrees(yaw)-90,List.of())) {
                        rotation = base / 5;
                        troops.roster.joined(i,l.getGameTime());
                        var ally = troops.at(i);
                        ally.setCustomName(Component.literal("前线友军").withStyle(net.minecraft.ChatFormatting.AQUA));
                        ally.setCustomNameVisible(true);
                        waves.joined();
                        --count;
                    }
                    break;
                }
            }
        }
    }

    private static BlockPos site(ServerLevel l,SoldierWorld world,int x,int y,int z) {
        for (int dy=0; dy<=6; ++dy) {
            int feet = y + ((dy&1)==0 ? dy/2 : -(dy+1)/2);
            if (!world.standable(x,feet,z) || !world.open(x,feet,z)) continue;
            BlockPos p = new BlockPos(x,feet,z);
            if (l.getWorldBorder().isWithinBounds(p) && l.getBlockState(p).isAir()
                    && l.getBlockState(p.above()).isAir()) return p;
        }
        return null;
    }

    private static boolean safe(ServerLevel l, CampaignSavedData data, BlockPos p) {
        Vec3 at = Vec3.atBottomCenterOf(p);
        if (!l.getEntitiesOfClass(LivingEntity.class, new AABB(p).inflate(16,8,16), e ->
                e.isAlive() && !e.isSpectator() && (e instanceof SiegeSoldier || e instanceof Enemy
                        || e.distanceToSqr(at) < 6.25)).isEmpty()) return false;
        for (var u : data.units.values())
            if (u.kind == CampaignKind.ARMOR && u.alive() && CampaignFront.flat(u.pos,at) < 20) return false;
        return true;
    }
}
