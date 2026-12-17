package com.yourname.radaraddon.campaign.soldier;

import com.yourname.radaraddon.campaign.CampaignCitySiege;
import com.yourname.radaraddon.campaign.CampaignIntel;
import com.yourname.radaraddon.campaign.siege.SiegeCapture;
import com.yourname.radaraddon.campaign.siege.SiegeCity;
import com.yourname.radaraddon.campaign.siege.SiegeSectors;
import com.yourname.radaraddon.campaign.siege.SiegeZone;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Server-thread, one independent register per captured sector. Only live siege units, never chunk saves. */
public final class SiegePosts {
    private static final Map<Integer, SiegePosts[]> TOWNS = new HashMap<>();
    private final UUID group = UUID.randomUUID();
    private final SiegeStrength wave = new SiegeStrength();
    private int cursor;

    private SiegePosts() {}

    public static int alive(ServerLevel l, int town, int sector) {
        SiegePosts[] posts = TOWNS.get(town);
        if (posts == null || sector < 0 || sector >= posts.length || posts[sector] == null) return 0;
        int alive = 0;
        for (FriendlySoldier s : FriendGroup.of(l,posts[sector].group)) if (s.isAlive() && !s.idle) alive++;
        return alive;
    }

    static Vec3 home(FriendlySoldier s) {
        SiegeSectors sec = CampaignCitySiege.sectorsOf(s.homeTown);
        if (sec == null || CampaignCitySiege.holder(s.homeTown,s.homeSector) != SiegeCapture.OURS) return null;
        SiegeZone z = sec.zones.get(s.homeSector);
        return new Vec3(z.x+.5,z.level,z.z+.5);
    }

    public static void step(ServerLevel l, int town, SiegeSectors sec, SiegeCity city, List<ServerPlayer> near, long now) {
        SiegePosts[] posts = TOWNS.computeIfAbsent(town, k -> new SiegePosts[city.sectors]);
        if (posts.length != city.sectors) { clear(l,town); return; }
        if (!near.isEmpty() && SoldierContent.SOLDIER != null && CampaignCitySiege.defense(l,town)==null)
            SiegeInfantry.reinforce(town,sec,city.frontTarget(),now,
                    com.yourname.radaraddon.campaign.CampaignSiegeData.frontInterval(l,town,false,SiegeStrength.INTERVAL));
        long interval=com.yourname.radaraddon.campaign.CampaignSiegeData.frontInterval(l,town,true,SiegeStrength.INTERVAL);
        int attempts = 0;
        for (int k = 0; k < posts.length; k++) {
            int i = Math.floorMod(now / 20 + k,posts.length);
            if (city.cap[i].holder != SiegeCapture.OURS) {
                if (posts[i] != null) posts[i].wave.suspend();
                continue;
            }
            if (posts[i] == null) posts[i] = new SiegePosts();
            if (attempts >= 2 || near.isEmpty() || SoldierContent.FRIENDLY == null) continue;
            SiegePosts post = posts[i];
            int alive = alive(l,town,i);
            int due = post.wave.due(now,alive,SiegeStrength.POST,interval);
            if (due == 0 || city.cap[i].status != SiegeCapture.IDLE) continue;
            SiegeZone zone = sec.zones.get(i);
            ServerPlayer sponsor = null;
            double closest = 256;
            for (ServerPlayer p : near) {
                if (!p.isAlive() || p.isSpectator()) continue;
                Vec3 pos = CampaignIntel.playerPos(p);
                double dist = Math.hypot(pos.x-zone.x,pos.z-zone.z);
                if (dist <= closest) { closest = dist; sponsor = p; }
            }
            if (sponsor == null) continue;
            attempts++;
            post.place(l,town,sec,i,zone,sponsor.getUUID(),due,alive);
        }
    }

    private void place(ServerLevel l, int town, SiegeSectors sec, int sector, SiegeZone zone, UUID owner, int due, int alive) {
        SoldierWorld world = new SoldierWorld(l);
        for (int trial = 0; trial < 32 && due > 0; trial++) {
            int idx = Math.floorMod(cursor++ * 137, 625);
            int x = zone.x + idx % 25 - 12, z = zone.z + idx / 25 - 12;
            if (sec.at(x,z) != sector || !world.loaded(x,z)) continue;
            int top = l.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x,z);
            int[] band = SoldierRoster.band(zone.level,top);
            int y = band[0];
            while (y >= band[1] && !world.standable(x,y,z)) y--;
            if (y < band[1] || !world.open(x,y,z)) continue;
            BlockPos at = new BlockPos(x,y,z);
            if (!l.getWorldBorder().isWithinBounds(at) || VS2ReflectionHelper.getShipManagingPos(l,at) != null
                    || !l.getEntitiesOfClass(LivingEntity.class,new AABB(x,y,z,x+1,y+2,z+1)).isEmpty()) continue;
            FriendlySoldier soldier = SoldierContent.FRIENDLY.create(l);
            if (soldier == null) return;
            soldier.owner = owner;
            soldier.postGroup = group;
            soldier.homeTown = town;
            soldier.homeSector = sector;
            soldier.setKind(alive % SiegeStrength.SQUAD == 0 ? SoldierKind.LMG : SoldierKind.RIFLE);
            soldier.dress(alive % SiegeStrength.SQUAD, false, false);
            soldier.moveTo(x+.5,y,z+.5,0,0);
            if (!l.addFreshEntity(soldier)) continue;
            if (soldier.idle) { soldier.discard(); break; }
            wave.joined();
            alive++;
            due--;
        }
    }

    static void clear(ServerLevel l, int town) {
        SiegePosts[] posts = TOWNS.remove(town);
        if (posts == null) return;
        for (SiegePosts post : posts) if (post != null)
            for (FriendlySoldier s : List.copyOf(FriendGroup.of(l,post.group))) s.discard();
    }

    static void clearTown(int town) {
        var server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
        if (server != null) clear(server.overworld(),town);
        else TOWNS.remove(town);
    }

    static void clearAll() {
        for (int town : List.copyOf(TOWNS.keySet())) clearTown(town);
    }

    static void reset() { TOWNS.clear(); }
}
