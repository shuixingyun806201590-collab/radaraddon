package com.yourname.radaraddon.campaign.soldier;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.CampaignIntel;
import com.yourname.radaraddon.campaign.LandingRules;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * SOLDIER-4D2a: the player's soldiers as a soldier group - per level and owner, the loaded, living ones (joined / left as they
 * are added to / removed from a level; cleared on level unload and server stop, PL-022 #10), cut into squads of four (the MG
 * gunner at member 0), and once a second their points: behind the owner (following - only when the owner stands in the world,
 * not seated: TK-004, else where each stands), a held spot, or a point to move on. No town memory and no shared vision (PL-022
 * #4: sighted does nothing); the line of fire is blocked by any of the owner's soldiers and by any player (PL-022 #2). A soldier
 * joining past the owner's 8 or the server's 32 is idle (does not think). The pure rules are FriendRules (tested offline). Server thread only. Top-level class.
 */
@Mod.EventBusSubscriber(modid = "radaraddon")
public final class FriendGroup implements SoldierGroup {
    public static final FriendGroup INSTANCE = new FriendGroup();
    public static final int PER_OWNER = FriendRules.PER_OWNER, ALL = FriendRules.ALL, SQUAD = FriendRules.SQUAD;

    private static final Map<ServerLevel, Map<UUID, List<FriendlySoldier>>> REG = new IdentityHashMap<>();
    /** Per level and owner: its squads, each four slots (null = free) - a squad never spans two levels. */
    private static final Map<ServerLevel, Map<UUID, List<FriendlySoldier[]>>> SLOTS = new IdentityHashMap<>();
    private static final Map<FriendlySoldier[], SoldierSquad> SQUADS = new IdentityHashMap<>();

    private FriendGroup() {}

    // ---------------- register ----------------

    /** The player's soldiers loaded in this level (read only). */
    public static List<FriendlySoldier> all(ServerLevel l) {
        Map<UUID, List<FriendlySoldier>> m = REG.get(l);
        if (m == null) return Collections.emptyList();
        List<FriendlySoldier> out = new ArrayList<>();
        for (List<FriendlySoldier> v : m.values()) out.addAll(v);
        return out;
    }

    static int closeEnemies(ServerLevel l,SoldierBody me,SoldierMob[] out) {
        int n = 0;
        var owners = REG.get(l);
        if (owners != null) for (var soldiers : owners.values()) for (int i=0;i<soldiers.size();i++)
            n = SoldierBodies.consider(l,me,soldiers.get(i),out,n);
        return n;
    }

    /** A single squad's live centre. A tank keeps its chosen squad until the last member leaves. */
    public static FriendlySoldier escortLeader(ServerLevel l, UUID owner, int preferred, Vec3 from) {
        FriendlySoldier best = null;
        for (FriendlySoldier s : of(l,owner)) {
            if (!s.isAlive() || s.idle || s.squadData == null || s.isPassenger()) continue;
            if (s.squad == preferred) return s;
            if (best == null || s.position().distanceToSqr(from) < best.position().distanceToSqr(from)) best = s;
        }
        return best;
    }

    /** Keep an active escort while it is nearby. A stopped or lost squad releases its vehicle. */
    public static FriendlySoldier autoEscort(ServerLevel l,UUID owner,int preferred,Vec3 from){
        FriendlySoldier best=null;
        double score=Double.POSITIVE_INFINITY;
        long now=l.getGameTime();
        var nearby=new ArrayList<>(all(l));
        for(var member:FrontPlatoon.field())if(member instanceof FriendlySoldier f && f.level()==l)nearby.add(f);
        for(FriendlySoldier s:nearby){
            if(!s.isAlive() || s.bleedingOut() || s.idle || s.isPassenger() || s.busyTransport()
                    || s.squadData==null || s.logisticsRecall || s.following || s.hold!=null
                    || s.postGroup==null && !owner.equals(s.owner))continue;
            double d=s.distanceToSqr(from);
            if(d>160*160)continue;
            boolean contact=s.threat()!=null && now-s.threatAt()<=100 || s.recentlyHurt();
            double dx=s.goalX()-s.getX(),dz=s.goalZ()-s.getZ();
            if(!contact && s.attack==null && s.frontMarch==null && (!s.hasGoal() || dx*dx+dz*dz<100))continue;
            double value=d-(contact?900:0)-(s.squad==preferred?1600:0);
            if(value<score){best=s;score=value;}
        }
        return best;
    }

    public static Vec3 escortCenter(ServerLevel l,FriendlySoldier leader) {
        Vec3 total = Vec3.ZERO;
        int n = 0;
        if(leader.front!=null){
            for(var s:FrontPlatoon.field())if(s.front==leader.front && s.squad()==leader.squad && s.isAlive()
                    && !s.bleedingOut() && !s.isPassenger()){total=total.add(s.position());n++;}
            return n==0?leader.position():total.scale(1.0/n);
        }
        for (FriendlySoldier s : of(l,leader.groupId())) {
            if (!s.isAlive() || s.idle || s.squad != leader.squad || s.bleedingOut() || s.isPassenger()) continue;
            total = total.add(s.position());
            n++;
        }
        return n == 0 ? null : total.scale(1.0/n);
    }

    /** An owner's loaded soldiers in this level (never null). */
    static List<FriendlySoldier> of(ServerLevel l, UUID owner) {
        Map<UUID, List<FriendlySoldier>> m = REG.get(l);
        List<FriendlySoldier> v = m == null || owner == null ? null : m.get(owner);
        return v == null ? Collections.emptyList() : Collections.unmodifiableList(v);
    }

    static int countAll() { return count(null, false); }
    static int countOwner(UUID owner) { return count(owner, false); }

    private static int count(UUID group, boolean para) {
        int n = 0;
        for (var byOwner : REG.values()) for (var entry : byOwner.entrySet()) {
            if (group != null && !group.equals(entry.getKey())) continue;
            for (FriendlySoldier member : entry.getValue())
                if (!member.getPersistentData().getBoolean("ExerciseUnit") && member.paratrooper() == para && (group != null || member.postGroup == null)) n++;
        }
        return n;
    }

    public static int paraRoom(UUID owner) {
        return Math.max(0, Math.min(FriendRules.PARA_OWNER-count(owner,true), FriendRules.PARA_ALL-count(null,true)));
    }

    /** Called only after a player's parachute landing and rally. Never remove a jumper on failed admission. */
    public static boolean enlist(com.yourname.radaraddon.para.ParatrooperEntity jumper) {
        UUID owner = jumper.owner();
        if (owner == null || !jumper.isAlive() || !(jumper.level() instanceof ServerLevel l)
                || !com.yourname.radaraddon.vs2.VS2ReflectionHelper.isLiveMinecraftLevel(l)
                || SoldierContent.FRIENDLY == null || paraRoom(owner) == 0) return false;
        FriendlySoldier s = SoldierContent.FRIENDLY.create(l);
        if (s == null) return false;
        s.owner = owner;
        s.markParatrooper();
        s.setKind(SoldierKind.RIFLE);
        s.moveTo(jumper.getX(), jumper.getY(), jumper.getZ(), jumper.getYRot(), jumper.getXRot());
        s.yBodyRot = jumper.yBodyRot;
        s.yHeadRot = jumper.yHeadRot;
        s.setCustomName(jumper.getCustomName());
        s.setCustomNameVisible(jumper.isCustomNameVisible());
        s.setHealth(s.getMaxHealth() * (jumper.getHealth()/jumper.getMaxHealth()));
        s.resetOrder(jumper.paraState() == com.yourname.radaraddon.para.ParatrooperEntity.FOLLOW);
        if (!l.addFreshEntity(s)) return false;
        if (s.squadData == null) { s.discard(); return false; }
        jumper.discard();
        return true;
    }

    /** A soldier added to a live level: registered; over the limits it stays idle, else it takes a squad slot. */
    static void join(FriendlySoldier s) {
        if (s.owner == null || !(s.level() instanceof ServerLevel l)) return;
        boolean para = s.paratrooper();
        int own = count(s.groupId(), para), all = s.postGroup == null ? count(null, para) : 0;
        REG.computeIfAbsent(l, k -> new LinkedHashMap<>()).computeIfAbsent(s.groupId(), k -> new ArrayList<>()).add(s);
        if (!s.getPersistentData().getBoolean("ExerciseUnit") && (s.logistics != null ? all >= FriendRules.ALL : FriendRules.full(para, own, all))) {
            s.idle = true;
            RadarAddonMod.LOGGER.info("[Soldier] friendly soldier {} of {} idle: over the limit ({} of {}, {} of {} in all)", s.getId(), s.owner, own, para ? FriendRules.PARA_OWNER : PER_OWNER, all, para ? FriendRules.PARA_ALL : ALL);
            return;
        }
        s.idle = false;
        List<FriendlySoldier[]> squads = SLOTS.computeIfAbsent(l, k -> new LinkedHashMap<>()).computeIfAbsent(s.groupId(), k -> new ArrayList<>());
        UUID stored=SquadSave.id(s);
        boolean conflict=false;
        boolean mg = s.kind() == SoldierKind.LMG;
        for (FriendlySoldier[] q : squads) {
            if(s.remoteId>=FriendRules.SQUAD_BASE && SQUADS.get(q).id!=s.remoteId)continue;
            if (java.util.Arrays.stream(q).anyMatch(member -> member != null && !java.util.Objects.equals(member.logistics, s.logistics))) continue;
            if(stored!=null && !stored.equals(SQUADS.get(q).mind.identity))continue;
            if(stored!=null)conflict=true;
            if (java.util.Arrays.stream(q).anyMatch(member -> member != null && member.paratrooper() != para)) continue;
            int m = FriendRules.slot(taken(q), mg);
            if (m >= 0) { place(s, q, SquadSave.slot(s,q,m)); return; }
        }
        FriendlySoldier[] q = new FriendlySoldier[SQUAD];
        squads.add(q);
        SQUADS.put(q, new SoldierSquad(s.remoteId>=FriendRules.SQUAD_BASE?s.remoteId:FriendRules.nextSquadId(), -1, -1, s.getX(), s.getZ()));
        if(conflict)s.savedMind=null;
        place(s, q, SquadSave.slot(s,q,FriendRules.slot(taken(q), mg)));
    }

    /** Keep the ordered squad ID with the actual passengers. Move only the remainder, never respawn members. */
    public static int splitPassengers(ServerLevel level,UUID owner,java.util.Set<UUID> aboard){
        var groups=SLOTS.getOrDefault(level,Map.of()).get(owner);
        if(groups==null || aboard.isEmpty())return 0;
        int split=0;
        for(var old:List.copyOf(groups)){
            List<FriendlySoldier> rest=new ArrayList<>();
            java.util.Set<UUID> seated=new java.util.HashSet<>();
            for(var s:old)if(s!=null && s.isAlive()){
                if(aboard.contains(s.getUUID()) && s.isPassenger())seated.add(s.getUUID());
                else rest.add(s);
            }
            if(seated.isEmpty() || rest.isEmpty() || java.util.Arrays.stream(old).anyMatch(s -> s != null && (s.smokeReserved || s.logistics != null)))continue;
            var leader=rest.get(0);
            var data=new SoldierSquad(FriendRules.nextSquadId(),-1,-1,leader.getX(),leader.getZ());
            var before=SQUADS.get(old);
            data.mind.recompose(List.of(before.mind),level.getGameTime());
            java.util.Set<UUID> walking=new java.util.HashSet<>();
            for(var s:rest)walking.add(s.getUUID());
            data.mind.retainMembers(walking);before.mind.retainMembers(seated);
            var next=new FriendlySoldier[SQUAD];
            groups.add(next);SQUADS.put(next,data);
            for(int i=0;i<old.length;i++){
                var s=old[i];
                if(s==null || !walking.contains(s.getUUID()))continue;
                old[i]=null;
                s.resetOrder(false);s.getNavigation().stop();
                place(s,next,FriendRules.slot(taken(next),s.kind()==SoldierKind.LMG));
            }
            before.size=seated.size();split++;
        }
        if(split>0)refreshOrder(level,owner);
        return split;
    }

    /** Validate the entire operation before detaching a single slot. REG and entities stay intact. */
    public static String reorganize(ServerLevel l,UUID owner,java.util.Set<String> keys,String action,List<String> result){
        List<FriendlySoldier[]> squads=SLOTS.getOrDefault(l,Map.of()).get(owner);
        if(squads==null || keys.isEmpty())return "没有可调整的步兵班";
        List<FriendlySoldier[]> old=new ArrayList<>();
        List<FriendlySoldier> members=new ArrayList<>();
        for(String key:keys){
            FriendlySoldier[] q=squads.stream().filter(a->key.equals("F"+SQUADS.get(a).id)).findFirst().orElse(null);
            if(q==null)return "只能调整自己的步兵班";
            old.add(q);
            for(FriendlySoldier s:q)if(s!=null){
                if(!s.isAlive() || !owner.equals(s.owner) || s.idle || s.postGroup!=null || s.isPassenger()
                    || s.boarding() || s.meetingTransport() || !s.autonomous() || s.squadData.skipPick(l.getGameTime()))
                    return "请等成员离开载具并结束独立指令";
                if(s.logistics!=null)return "FOB 驻留班组需保持原编制";
                if(s.smokeReserved)return "请等齐投烟雾弹结束再重编";
                if(!members.isEmpty() && members.get(0).paratrooper()!=s.paratrooper())return "不同类型的步兵请分别编组";
                members.add(s);
            }
        }
        int[] sizes=SquadLayout.sizes(action,old.size(),members.size(),SQUAD);
        if(sizes.length==0)return switch(action){
            case "split"->"拆分需要一个至少两人的班";
            case "merge"->"合班需至少两班且合计不超过 "+SQUAD+" 人";
            default->"请选择至少两个班进行均分";
        };
        for(var q:old){squads.remove(q);SQUADS.remove(q);}
        // Round-robin distribution also changes composition for two equally sized squads.
        int i=0;
        for(int count:sizes){
            var q=new FriendlySoldier[SQUAD];
            FriendlySoldier first=members.get(i);
            SoldierSquad data=new SoldierSquad(FriendRules.nextSquadId(),-1,-1,first.getX(),first.getZ());
            List<SquadMind> origins=new ArrayList<>();
            for(int n=0;n<count;n++)origins.add(members.get(i+n*sizes.length).squadData.mind);
            data.mind.recompose(origins,l.getGameTime());
            java.util.Set<UUID> ids=new java.util.HashSet<>();
            for(int n=0;n<count;n++)ids.add(members.get(i+n*sizes.length).getUUID());
            data.mind.retainMembers(ids);
            squads.add(q);SQUADS.put(q,data);
            for(int n=0;n<count;n++){
                FriendlySoldier s=members.get(i+n*sizes.length);
                s.resetOrder(false);s.getNavigation().stop();
                place(s,q,FriendRules.slot(taken(q),s.kind()==SoldierKind.LMG));
            }
            i++;result.add("F"+data.id);
        }
        refreshOrder(l,owner);
        return "§a已重编 "+members.size()+" 人 · "+sizes.length+" 班";
    }

    private static boolean[] taken(FriendlySoldier[] q) {
        boolean[] t = new boolean[q.length];
        for (int i = 0; i < q.length; i++) t[i] = q[i] != null;
        return t;
    }

    private static void place(FriendlySoldier s, FriendlySoldier[] q, int m) {
        q[m] = s;
        SoldierSquad data = SQUADS.get(q);
        SquadSave.apply(s,data.mind);
        // Joining a depleted team cannot recreate its charge. Carry depletion through either kind of split.
        if (s.smokeSpent || data.smokeSpent) {
            data.smokeSpent = true;
            for (var mate : q) if (mate != null) mate.smokeSpent = true;
        }
        s.savedMind=null;
        s.squadData = data;
        int present = 0;
        for (FriendlySoldier slot : q) if (slot != null) present++;
        data.size = Math.max(present, data.size);
        s.squad = data.id;
        s.member = m;
    }

    static void leave(FriendlySoldier s) {
        s.motion.cancel(s);
        if(s.squadData!=null){
            var copy=new net.minecraft.nbt.CompoundTag();
            SquadSave.store(s,copy);
            s.savedMind=copy.getCompound("SquadLife");
        }
        if (s.owner == null) return;
        for (Map<UUID, List<FriendlySoldier>> m : REG.values()) {
            List<FriendlySoldier> v = m.get(s.groupId());
            if (v != null && v.remove(s) && v.isEmpty()) m.remove(s.groupId());
        }
        for (Map<UUID, List<FriendlySoldier[]>> byOwner : SLOTS.values()) {
            List<FriendlySoldier[]> squads = byOwner.get(s.groupId());
            if (squads == null) continue;
            for (FriendlySoldier[] q : squads) for (int i = 0; i < q.length; i++) if (q[i] == s) q[i] = null;
            squads.removeIf(q -> { boolean empty = true; for (FriendlySoldier o : q) if (o != null) empty = false; if (empty) SQUADS.remove(q); return empty; });
            if (squads.isEmpty()) byOwner.remove(s.groupId());
        }
        if (s.squadData != null) {
            s.squadData.relay.remove(s.member);
            s.squadData.claims.release(s.member);
            s.squadData.leanClaims.release(s.member);
        }
        s.squadData = null;
        s.squad = -1;
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload e) {
        if (e.getLevel() instanceof ServerLevel l) {
            Map<UUID, List<FriendlySoldier>> m = REG.remove(l);
            if (m != null) for (List<FriendlySoldier> v : m.values()) for (FriendlySoldier s : new ArrayList<>(v)) leave(s);
            Map<UUID, List<FriendlySoldier[]>> slots = SLOTS.remove(l);
            if (slots != null) for (List<FriendlySoldier[]> squads : slots.values()) for (FriendlySoldier[] q : squads) SQUADS.remove(q);
        }
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent e) {
        REG.clear();
        SLOTS.clear();
        SQUADS.clear();
        FriendRules.resetSquadIds();
    }

    // ---------------- once a second: points ----------------

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent e) {
        if (e.phase != TickEvent.Phase.END || REG.isEmpty()) return;
        var server = e.getServer();
        if (server == null || server.getTickCount() % 20 != 0) return;
        for (Map.Entry<ServerLevel, Map<UUID, List<FriendlySoldier>>> lv : REG.entrySet()) {
            ServerLevel l = lv.getKey();
            for (Map.Entry<UUID, List<FriendlySoldier>> ow : lv.getValue().entrySet()) refresh(l, ow.getKey(), ow.getValue());
        }
    }

    public static void refreshOrder(ServerLevel l, UUID ownerId) {
        List<FriendlySoldier> group=of(l,ownerId);
        if(!group.isEmpty())refresh(l,ownerId,group);
    }

    private static void refresh(ServerLevel l, UUID ownerId, List<FriendlySoldier> list) {
        ServerPlayer owner = l.getServer().getPlayerList().getPlayer(ownerId);
        // TK-004: the owner's world position only when standing in this level's world (never a seat's shipyard position)
        Vec3 at = owner != null && !com.yourname.radaraddon.campaign.FilmMode.hidden(owner) && owner.level() == l && !owner.isPassenger() && CampaignIntel.playerShip(owner) == 0 ? SoldierPlayers.at(l, owner) : null;
        boolean ok = at != null && SoldierWhere.inWorld(at.x, at.z);
        // a squad's point to move on, reached by most of it: hold there from now on
        List<FriendlySoldier[]> squads = SLOTS.getOrDefault(l, Collections.emptyMap()).getOrDefault(ownerId, Collections.emptyList());
        for (FriendlySoldier[] q : squads) {
            Vec3 a = null;
            List<double[]> pos = new ArrayList<>();
            for (FriendlySoldier s : q) if (s != null && s.isAlive()) { if (s.attack != null) a = s.attack; pos.add(new double[]{s.getX(), s.getZ()}); }
            if (a == null || pos.isEmpty()) continue;
            double[] xs = new double[pos.size()], zs = new double[pos.size()];
            for (int i = 0; i < xs.length; i++) { xs[i] = pos.get(i)[0]; zs[i] = pos.get(i)[1]; }
            if (SoldierPatrol.arrived(a.x, a.z, xs, zs)) for (FriendlySoldier s : q) if (s != null && s.attack != null) { s.hold = BlockPos.containing(s.attack); s.attack = null; }
        }
        java.util.Set<Long> assigned = new java.util.HashSet<>();
        for (FriendlySoldier[] slots : squads) {
            SoldierSquad q = SQUADS.get(slots);
            if(q!=null)q.mind.stress.tick(l.getGameTime());
            if (q != null && !q.skipPick(l.getGameTime())) {
                Vec3 point=RegionSquads.goal(l,"F"+q.id,0);
                for (var member : slots) if (member != null && member.logistics != null) {
                    if (point != null && !member.logisticsRecall) member.logisticsGoal = null;
                    if (member.logisticsGoal != null) { point = member.logisticsGoal; break; }
                }
                if(point==null) assign(l, slots, assigned);
                else for(FriendlySoldier member:slots) if(member!=null && member.autonomous()) {
                    member.objective=new Vec3(point.x,member.getY(),point.z);
                    member.localPost=null;
                }
            }
            if (q == null || !q.skipPick(l.getGameTime())) continue;
            double distance = 0;
            for (FriendlySoldier member : slots) if (member != null && member.isAlive())
                distance = Math.max(distance, Math.hypot(member.getX()-q.retreatX,member.getZ()-q.retreatZ));
            q.fallStep(l.getGameTime(), distance);
        }
        for (FriendlySoldier s : list) {
            if (s.idle || !s.isAlive()) continue;
            int n = 0;
            for (FriendlySoldier[] q : squads) for (FriendlySoldier o : q) if (o == s) for (FriendlySoldier p : q) if (p != null) n++;
            double[] g = FriendRules.goal(s.attack == null ? null : new double[]{s.attack.x, s.attack.z}, s.hold == null ? null : new double[]{s.hold.getX() + .5, s.hold.getZ() + .5},
                    s.following && ok, ok ? at.x : 0, ok ? at.z : 0, owner == null || com.yourname.radaraddon.campaign.FilmMode.hidden(owner) ? 0 : owner.getYRot(), s.getX(), s.getZ(), s.member, n);
            if (s.autonomous()) {
                if (s.objective != null) {
                    g[0] = s.objective.x;
                    g[1] = s.objective.z;
                    SquadLayout.fan(g,s.member,s.squad,s.logisticsRecall);
                } else if (s.localPost != null) {
                    g[0] = s.localPost.x;
                    g[1] = s.localPost.z;
                }
            }
            if (s.squadData != null && s.squadData.skipPick(l.getGameTime())) {
                double[] offset = SoldierSquads.offset(s.member,Math.max(n,SoldierSquads.MIN));
                g[0] = s.squadData.retreatX + offset[0];
                g[1] = s.squadData.retreatZ + offset[1];
            }
            s.goalX = g[0];
            s.goalZ = g[1];
            s.hasGoal = true;
            s.catchingUp = s.following && ok && Math.hypot(at.x - s.getX(), at.z - s.getZ()) > FriendRules.CATCH_UP;
            if (s.squadData != null) { s.squadData.goalX = g[0]; s.squadData.goalZ = g[1]; }
        }
    }

    // ---------------- orders (SoldierCommands, OP 2) ----------------

    private static void assign(ServerLevel l, FriendlySoldier[] slots, java.util.Set<Long> assigned) {
        FriendlySoldier lead = null;
        for (FriendlySoldier s : slots)
            if (s != null && s.isAlive() && s.autonomous()) { lead = s; break; }
        if (lead == null) return;
        Vec3 point = lead.postGroup != null ? SiegePosts.home(lead) : null;
        SoldierSquad patrol=lead.squadData;
        if(lead.postGroup!=null && lead.homeSector>=SiegePosts.FIELD_BASE && point!=null
                && patrol!=null && patrol.route!=null && !patrol.inContact(l.getGameTime())){
            int n=0;
            for(var s:slots)if(s!=null && s.isAlive())n++;
            double[] x=new double[n],z=new double[n];
            int i=0;
            for(var s:slots)if(s!=null && s.isAlive()){x[i]=s.getX();z[i++]=s.getZ();}
            patrol.patrolStep(x,z,l.getGameTime(),60+Math.floorMod(patrol.id*17,61));
        }
        if (point == null && lead.postGroup == null) point = com.yourname.radaraddon.campaign.CampaignCitySiege.friendlyPoint(
                l,lead.position(),lead.objective,lead.postGroup == null && !assigned.isEmpty(),assigned,lead.homeTown);
        if (point != null) assigned.add(BlockPos.containing(point.x,0,point.z).asLong());
        for (FriendlySoldier s : slots) {
            if (s == null || !s.isAlive() || !s.autonomous()) continue;
            if (point == null && s.objective != null) s.localPost = null;
            if (s.localPost == null) {
                s.localPost = s.position();
                s.holdYaw = s.getYRot();
            }
            if (point != null && !point.equals(s.objective))
                s.holdYaw = (float)(Math.toDegrees(Math.atan2(point.z-s.getZ(),point.x-s.getX()))-90);
            s.objective = point;
        }
    }

    /** Seated (a vehicle, a hull): the player's position may be the shipyard's (TK-004) - no orders that need it. */
    static boolean seated(ServerPlayer p) {
        return p.isPassenger() || CampaignIntel.playerShip(p) != 0;
    }

    /** n of the player's soldiers 6-10 blocks ahead (an MG gunner first in every four), within the owner's and the server's room. */
    static FriendReply spawn(ServerPlayer p, int want) {
        return spawn(p,want,null);
    }

    public static boolean canLand(ServerPlayer p){
        // A nearby hull's expanded bounds may still cover a player already standing on the beach.
        return SoldierWhere.inWorld(p.getX(),p.getZ())
                && LandingRules.standing(p.onGround(),p.isPassenger(),p.isSwimming(),p.isUnderWater());
    }

    private static boolean reserve(ServerLevel l,List<BlockPos> sites,int x,int y,int z){
        BlockPos q=new BlockPos(x,y,z);
        if(y<=l.getMinBuildHeight() || y+1>=l.getMaxBuildHeight() || !l.getWorldBorder().isWithinBounds(q)
                || l.getChunkSource().getChunkNow(x>>4,z>>4)==null || !l.isPositionEntityTicking(q))return false;
        for(BlockPos used:sites)if(used.getX()==x && used.getZ()==z)return false;
        var floor=l.getBlockState(q.below());
        if(!floor.isFaceSturdy(l,q.below(),net.minecraft.core.Direction.UP)
                || SoldierContent.FRIENDLY.isBlockDangerous(floor))return false;
        for(int i=0;i<2;i++){
            var pos=q.above(i);
            var cell=l.getBlockState(pos);
            var fluid=cell.getFluidState();
            if(!cell.getCollisionShape(l,pos).isEmpty() || SoldierContent.FRIENDLY.isBlockDangerous(cell)
                    || !fluid.isEmpty() && (i!=0 || !fluid.is(net.minecraft.tags.FluidTags.WATER)))return false;
        }
        if(!l.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class,
                new net.minecraft.world.phys.AABB(x,y,z,x+1,y+2,z+1)).isEmpty())return false;
        return sites.add(q);
    }

    public static int land(ServerPlayer p,int want){
        int[] deployed={0};
        spawn(p,want,deployed,null,-1,true);
        return deployed[0];
    }

    private static FriendReply spawn(ServerPlayer p, int want,int[] deployed) {
        return spawn(p,want,deployed,null);
    }
    static FriendReply spawn(ServerPlayer p, int want,int[] deployed,SquadTemplate template) {
        return spawn(p,want,deployed,template,-1,false);
    }

    public static boolean exercise(ServerPlayer p,int index){
        int[] made={0};
        spawn(p,SQUAD,made,null,index,false);
        return made[0]>0;
    }

    private static FriendReply spawn(ServerPlayer p,int want,int[] deployed,SquadTemplate template,int exercise,boolean landing){
        if (!(p.level() instanceof ServerLevel l) || !com.yourname.radaraddon.vs2.VS2ReflectionHelper.isLiveMinecraftLevel(l)) return new FriendReply("radaraddon.soldier.squad.no_level");
        if (SoldierContent.FRIENDLY == null) return new FriendReply("radaraddon.soldier.squad.no_entity");
        if (landing ? !canLand(p) : seated(p)) return new FriendReply("radaraddon.soldier.squad.seated");
        int n = exercise>=0?want:FriendRules.room(countOwner(p.getUUID())+com.yourname.radaraddon.campaign.RegionOrders.remote(l,p.getUUID(),-1),
            countAll()+com.yourname.radaraddon.campaign.RegionOrders.remote(l,null,-1),want);
        if (n <= 0) return new FriendReply("radaraddon.soldier.squad.full", PER_OWNER, ALL);
        SoldierWorld w = new SoldierWorld(l);
        Vec3 look = p.getLookAngle();
        double hx = look.x, hz = look.z, len = Math.hypot(hx, hz);
        if (len < 1e-3) { hx = 0; hz = 1; } else { hx /= len; hz /= len; }
        List<BlockPos> sites=landing?new ArrayList<>(n):null;
        if(landing){
            LandingRules.search(p.getX(),p.getBlockY(),p.getZ(),hx,hz,n,(x,y,z)->reserve(l,sites,x,y,z));
            n=sites.size();
        }
        int made = 0;
        int exerciseId=exercise>=0?FriendRules.nextSquadId():-1;
        for (int i = 0; i < n; i++) {
            int bx,bz,found;
            if(landing){
                BlockPos q=sites.get(i);
                bx=q.getX(); bz=q.getZ(); found=q.getY();
            }else{
                int slot=i%SQUAD;
                double d = 8 + Math.max(0,exercise)*8 + (i / SQUAD) * 6 + SquadLayout.forward(slot), side = SquadLayout.lateral(slot);
                double x = p.getX() + hx * d - hz * side, z = p.getZ() + hz * d + hx * side;
                bx = net.minecraft.util.Mth.floor(x); bz = net.minecraft.util.Mth.floor(z); int by = p.getBlockY();
                found = Integer.MIN_VALUE;
                for (int dy = 3; dy >= -4 && found == Integer.MIN_VALUE; dy--) if (w.standable(bx, by + dy, bz)) found = by + dy;
                if (found == Integer.MIN_VALUE) continue;
                if(!l.isPositionEntityTicking(new BlockPos(bx,found,bz)) || !l.getWorldBorder().isWithinBounds(new BlockPos(bx,found,bz))
                        || !l.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class,
                            new net.minecraft.world.phys.AABB(bx,found,bz,bx+1,found+2,bz+1)).isEmpty())continue;
            }
            FriendlySoldier s = SoldierContent.FRIENDLY.create(l);
            if (s == null) continue;
            s.owner = p.getUUID();
            if(exercise>=0){s.remoteId=exerciseId;s.getPersistentData().putBoolean("ExerciseUnit",true);}
            s.setKind(template==null?SoldierKind.RIFLE:template.roster(0)[i]);
            s.equip(template,i);
            s.dress(i % SQUAD, false, false);
            float yaw = p.getYRot();
            s.moveTo(bx + .5, found, bz + .5, yaw, 0f);
            s.yBodyRot = yaw;
            s.yHeadRot = yaw;
            if (l.addFreshEntity(s)) made++;
        }
        if(deployed!=null)deployed[0]=made;
        // card 3.5: a cut by the limits is said in the reply
        return n < Math.min(want, PER_OWNER) ? new FriendReply("radaraddon.soldier.squad.spawned_capped", made, want, PER_OWNER, ALL)
                : new FriendReply("radaraddon.soldier.squad.spawned", made, want);
    }

    /** hold / follow / dismiss for all the owner's loaded soldiers; returns how many. */
    static int order(ServerPlayer p, String what) {
        if (!(p.level() instanceof ServerLevel l)) return 0;
        int n = 0;
        SquadCamp.command(p,what,"hold".equals(what)?p.position():null);
        for (FriendlySoldier s : new ArrayList<>(of(l, p.getUUID()))) {
            if (what.equals("withdraw")) {
                if (s.squadData == null || seated(p)) continue;
                Vec3 at = SoldierPlayers.at(l,p);
                if (at == null || !SoldierWhere.inWorld(at.x,at.z)) continue;
                s.squadData.startRetreat(l.getGameTime(),at.x,at.z);
                s.resetOrder(false);
                s.hold = BlockPos.containing(at);
                s.holdYaw = p.getYRot();
                s.attack = null;
                s.command(SoldierAction.RETURN,true);
                n++;
                continue;
            }
            if (s.squadData != null) s.squadData.cancelRetreat();
            switch (what) {
                case "hold" -> { s.resetOrder(false); s.hold = s.blockPosition(); s.holdYaw = p.getYRot(); }
                case "follow" -> s.resetOrder(true);
                case "auto" -> s.resetOrder(false);
                case "dismiss" -> s.discard();
                default -> { continue; }
            }
            if(what.equals("hold"))s.command(SoldierAction.STOP,true);
            if(what.equals("follow"))s.command(SoldierAction.ADVANCE,true);
            n++;
        }
        return n;
    }

    /**
     * Move on the point the player looks at: not seated (the eyes are then in the world, TK-004); a march along the look from
     * loaded chunks only (SoldierShot.march: the last free cell before the first solid one, 64 blocks); the point in the world.
     */
    static FriendReply attack(ServerPlayer p) {
        if (!(p.level() instanceof ServerLevel l)) return new FriendReply("radaraddon.soldier.squad.no_level");
        if (seated(p)) return new FriendReply("radaraddon.soldier.squad.seated");
        SoldierWorld w = new SoldierWorld(l);
        Vec3 eye = p.getEyePosition(), look = p.getLookAngle();
        int[] c = SoldierShot.march(eye.x, eye.y, eye.z, new double[]{look.x, look.y, look.z}, 0.5, 64, (x, y, z) ->
                l.getChunkSource().getChunkNow(x >> 4, z >> 4) == null ? SoldierShot.CELL_UNLOADED : w.solid(x, y, z) ? SoldierShot.CELL_SOLID : SoldierShot.CELL_FREE);
        if (c == null || !SoldierWhere.inWorld(c[0] + .5, c[2] + .5)) return new FriendReply("radaraddon.soldier.squad.no_point");
        Vec3 at = new Vec3(c[0] + .5, c[1], c[2] + .5);
        int n = 0;
        float yaw = (float) (Math.toDegrees(Math.atan2(at.z - p.getZ(), at.x - p.getX())) - 90);   // SOLDIER-4B3: owner -> point
        SquadCamp.command(p,"attack",at);
        for (FriendlySoldier s : of(l, p.getUUID())) { if (s.squadData != null) s.squadData.cancelRetreat(); s.resetOrder(false); s.attack = at; s.holdYaw = yaw; s.command(SoldierAction.ADVANCE,true); n++; }
        return new FriendReply("radaraddon.soldier.squad.attack", n, c[0], c[1], c[2]);
    }

    // ---------------- deaths ----------------

    /** A fallen soldier: only another side's soldier's spot is a trade (never a player's: no turning on the owner), "man down". */
    static void down(FriendlySoldier s, Entity killer, long now) {
        if(s.level() instanceof ServerLevel world)com.yourname.radaraddon.campaign.CounterRaid.casualty(world,s.position());
        if (s.postGroup == null) SquadCamp.fallen(s);
        SoldierSquad q = s.squadData;
        if (q == null) return;
        s.motion.cancel(s);
        s.motion.incident(s,now,35);
        if (killer instanceof SoldierMob k && SoldierSide.hostile(k.side(), s.side())) {
            q.tradeX = k.getX();
            q.tradeY = k.getY();
            q.tradeZ = k.getZ();
            q.tradeAt = now;
            q.tradeSoldier = true;   // SOLDIER-4B3
        }
        q.relay.remove(s.member());
        q.claims.release(s.member());
        q.leanClaims.release(s.member());
        if (!(s.level() instanceof ServerLevel l)) return;
        List<FriendlySoldier> mates = new ArrayList<>();
        for (FriendlySoldier o : of(l, s.groupId())) if (o != s && o.isAlive() && o.squad == s.squad) mates.add(o);
        if (SoldierRetreat.trigger(mates.size(),q.size,now-q.lastContact,q.skipPick(now) || now < q.retreatRetry)) {
            Vec3 rally = s.localPost;
            if (s.following && l.getPlayerByUUID(s.owner) instanceof ServerPlayer owner && !com.yourname.radaraddon.campaign.FilmMode.hidden(owner) && !seated(owner))
                rally = SoldierPlayers.at(l,owner);
            else if (s.hold != null) rally = Vec3.atCenterOf(s.hold);
            if (rally != null && SoldierWhere.inWorld(rally.x,rally.z) && rally.distanceToSqr(s.position()) > 36) {
                q.startRetreat(now, rally.x,rally.z);
                q.retreatRetry = now + 1200;
            }
        }
        double[] dist = new double[mates.size()];
        for (int i = 0; i < dist.length; i++) dist[i] = mates.get(i).distanceTo(s);
        for(var mate:mates)mate.noticeLoss(s);
        int i = SoldierShout.nearestWithin(dist, SoldierShout.MAN_DOWN_RANGE);
        if (i >= 0 && q.shout(SoldierShout.MAN_DOWN, now)) mates.get(i).shout(SoldierShout.MAN_DOWN, now);
    }

    // ---------------- SoldierGroup ----------------

    private static FriendlySoldier f(SoldierBody b) {
        return (FriendlySoldier) b;
    }

    @Override
    public SoldierSquad squad(SoldierBody b) {
        FriendlySoldier s = f(b);
        return s.idle ? null : s.squadData;
    }

    @Override
    public Collection<? extends SoldierBody> mates(SoldierBody b) {
        FriendlySoldier s = f(b);
        return s.level() instanceof ServerLevel l ? of(l, s.groupId()) : Collections.emptyList();
    }

    @Override
    public double[] aside(SoldierBody b) {
        return com.yourname.radaraddon.campaign.FriendlyArmor.aside(f(b));
    }

    @Override
    public Vec3 searchSpot(SoldierBody b, long now) {
        return null;
    }

    @Override
    public void visited(SoldierBody b) {
    }

    @Override
    public SoldierSearch searchOf(SoldierBody b) {
        return null;
    }

    @Override
    public boolean relocate(ServerLevel l, SoldierBody b) {
        return false;
    }

    /** PL-022 #4: no town memory, no GV-21 shared vision. */
    @Override
    public void sighted(SoldierBody b, Vec3 aim, UUID person, long ship, ServerLevel l, long now) {
    }

    /** Keep the player and launcher safety margins. Urban small arms use the soldiers' current stance. */
    @Override
    public boolean friendInLine(SoldierBody b, Vec3 eye, Vec3 aim) {
        FriendlySoldier s = f(b);
        if (!(s.level() instanceof ServerLevel l)) return false;
        List<double[]> pts = new ArrayList<>();
        boolean precise = !SoldierKind.launcher(b.kind()) && SoldierBodies.urban(b);
        var owners = REG.get(l);
        if (owners != null) for (var soldiers : owners.values()) for (FriendlySoldier o : soldiers) {
            if (o == s || !o.isAlive()) continue;
            if (!precise) pts.add(new double[]{o.getX(),o.getY()+1,o.getZ()});
            else if (SoldierBodies.blocks(s,eye,aim,o.getBoundingBox())) return true;
        }
        for (ServerPlayer p : SoldierPlayers.of(l)) {
            if (p.isSpectator()) continue;
            Vec3 w = SoldierPlayers.at(l, p);
            if (w != null) pts.add(new double[]{w.x, w.y + 1, w.z});
        }
        return SoldierShot.nearLine(new double[]{eye.x, eye.y, eye.z}, new double[]{aim.x, aim.y, aim.z}, pts, 1.0);
    }

    /** Nearest player's horizontal distance (world positions, as SiegeGroup). */
    @Override
    public double referenceDistance(SoldierBody b, ServerLevel l) {
        var s = b.mob();
        double best = Double.MAX_VALUE;
        for (ServerPlayer p : SoldierPlayers.of(l)) {
            if (p.isSpectator()) continue;
            Vec3 w = SoldierPlayers.at(l, p);
            if (w != null) best = Math.min(best, Math.hypot(w.x - s.getX(), w.z - s.getZ()));
        }
        return best;
    }

    @Override
    public boolean mayThink(SoldierBody b) {
        return !f(b).idle && !(f(b).getVehicle() instanceof com.yourname.radaraddon.campaign.DeckSeat);
    }
}
