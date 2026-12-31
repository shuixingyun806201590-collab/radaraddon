package com.yourname.radaraddon.campaign.soldier;

import com.yourname.radaraddon.campaign.CampaignCitySiege;
import com.yourname.radaraddon.campaign.CampaignIntel;
import com.yourname.radaraddon.campaign.RegionOrders;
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

/** One garrison per point. The same roster covers live and simulated guards. */
@net.minecraftforge.fml.common.Mod.EventBusSubscriber(modid="radaraddon")
public final class SiegePosts {
    private static final Map<Integer, SiegePosts[]> TOWNS = new HashMap<>();
    private final UUID group;
    private final SiegeStrength wave = new SiegeStrength();
    private int cursor;

    static final int FIELD_BASE=64;
    private static final Map<Integer,java.util.Set<UUID>> FIELD_OWNERS=new HashMap<>();
    public static boolean fieldOwner(int town,UUID owner){
        return FIELD_OWNERS.computeIfAbsent(town,id->{
            var ids=new java.util.HashSet<UUID>();
            for(int i=0;i<com.yourname.radaraddon.campaign.siege.SiegeCommander.LIMIT;i++)ids.add(group(id,FIELD_BASE+i));
            return ids;
        }).contains(owner);
    }
    static UUID group(int town,int sector){
        return UUID.nameUUIDFromBytes(("siege-post/"+town+"/"+sector).getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }
    private SiegePosts(ServerLevel l,int town,int sector){
        group=group(town,sector);
        wave.restore(RegionOrders.remoteGroups(l).postTimers(town,sector));
    }

    public static int alive(ServerLevel l, int town, int sector) {
        int alive = RegionOrders.remoteGroups(l).postCount(town,sector);
        for (FriendlySoldier s : FriendGroup.of(l,group(town,sector))) if (s.isAlive() && !s.idle) alive++;
        return alive;
    }

    static Vec3 home(FriendlySoldier s) {
        if(s.homeSector>=FIELD_BASE){
            var city=CampaignCitySiege.battle(s.homeTown);
            if(city==null)return null;
            int target=city.ours.target(s.squad);
            Vec3 point=CampaignCitySiege.squadGoal(s.homeTown,true,s.squad);
            SoldierSquad q=s.squadData;
            if(q==null)return point;
            if(q.objective!=target){q.objective=target;q.route=null;}
            if(target<0 || q.inContact(s.level().getGameTime()))return point;
            var sec=CampaignCitySiege.sectorsOf(s.homeTown);
            if(q.route==null && sec.at(s.getBlockX(),s.getBlockZ())==target){
                q.route=CampaignCitySiege.watchRoute(s.homeTown,true,s.squad,target);
                q.leg=0;q.legSince=s.level().getGameTime();q.leaveAt=Long.MAX_VALUE;
            }
            return point;
        }
        SiegeSectors sec = CampaignCitySiege.sectorsOf(s.homeTown);
        if (sec == null || s.homeSector<0 || s.homeSector>=sec.zones.size()
                || CampaignCitySiege.holder(s.homeTown,s.homeSector)==SiegeCapture.FOE) return null;
        SiegeZone z = sec.zones.get(s.homeSector);
        return new Vec3(z.x+.5,z.level,z.z+.5);
    }

    public static void step(ServerLevel l, int town, SiegeSectors sec, SiegeCity city, List<ServerPlayer> near, long now) {
        SiegePosts[] posts = TOWNS.computeIfAbsent(town, k -> new SiegePosts[city.sectors]);
        if (posts.length != city.sectors) { clear(l,town); return; }
        if (!near.isEmpty() && SoldierContent.SOLDIER != null && CampaignCitySiege.defense(l,town)==null
                && com.yourname.radaraddon.campaign.CampaignNuke.phase(l,town)!=1)
            SiegeInfantry.reinforce(town,sec,city.frontTarget(),now,
                    com.yourname.radaraddon.campaign.CampaignSiegeData.frontInterval(l,town,false,SiegeStrength.INTERVAL));
        if(!CampaignCitySiege.posts(l,town))return;
        var remote=RegionOrders.remoteGroups(l);
        long interval=com.yourname.radaraddon.campaign.CampaignSiegeData.frontInterval(l,town,true,SiegeStrength.INTERVAL);
        int attempts = 0;
        for (int k = 0; k < posts.length; k++) {
            int i = Math.floorMod(now / 20 + k,posts.length);
            if (city.cap[i].holder != SiegeCapture.OURS) {
                if(city.cap[i].holder==SiegeCapture.FOE){
                    if(remote.endPost(town,i))RegionOrders.remoteDirty(l);
                    if(posts[i]!=null || !FriendGroup.of(l,group(town,i)).isEmpty())
                        for(var s:List.copyOf(FriendGroup.of(l,group(town,i))))s.discard();
                    posts[i]=null;
                }
                continue;
            }
            if (posts[i] == null) posts[i] = new SiegePosts(l,town,i);
            if (attempts >= 2 || SoldierContent.FRIENDLY == null) continue;
            SiegePosts post = posts[i];
            int alive = alive(l,town,i);
            int due = post.wave.due(now,alive,SiegeStrength.POST,interval);
            remote.timers(l,town,i,post.wave.snapshot());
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
            if(sponsor==null){
                var owner=CampaignCitySiege.remoteSponsor(l,town);
                if(owner==null)continue;
                var point=new Vec3(zone.x+.5,zone.level,zone.z+.5);
                int count=remote.placePost(l,town,i,owner,point,due,alive);
                for(int n=0;n<count;n++)post.wave.joined();
                remote.timers(l,town,i,post.wave.snapshot());
                attempts++;continue;
            }
            attempts++;
            post.place(l,town,sec,i,zone,sponsor.getUUID(),due,alive);
            remote.timers(l,town,i,post.wave.snapshot());
        }
    }

    private void place(ServerLevel l, int town, SiegeSectors sec, int sector, SiegeZone zone, UUID owner, int due, int alive) {
        due=Math.min(due,RemoteSquads.CITY_LIMIT-RemoteSquads.cityAlive(l,town));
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
        TOWNS.remove(town);
        if(RegionOrders.remoteGroups(l).endPost(town,-1))RegionOrders.remoteDirty(l);
        for(var s:List.copyOf(FriendGroup.all(l)))if(s.postGroup!=null && s.homeTown==town)s.discard();
    }

    @net.minecraftforge.eventbus.api.SubscribeEvent
    public static void stopping(net.minecraftforge.event.server.ServerStoppingEvent e){
        ServerLevel l=e.getServer().overworld();
        if(l==null)return;
        var remote=RegionOrders.remoteGroups(l);
        for(var s:List.copyOf(FriendGroup.all(l)))if(s.postGroup!=null)remote.parkPost(l,s);
    }

    static void clearTown(int town) {
        var server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
        if (server != null) clear(server.overworld(),town);
        else TOWNS.remove(town);
    }

    static void clearAll() {
        for (int town : List.copyOf(TOWNS.keySet())) clearTown(town);
    }

    static void reset() { TOWNS.clear(); FIELD_OWNERS.clear(); }
}
