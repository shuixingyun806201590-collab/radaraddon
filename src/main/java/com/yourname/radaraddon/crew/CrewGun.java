package com.yourname.radaraddon.crew;

import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.vs2.WorldShipRayHit;
import com.yourname.radaraddon.crew.backend.CrewCampaignUnits;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * CREW-P3 (card 3.1): a player in any of our crew seats lays and fires the vehicle's gun through its gunner. The client's gun
 * sight sends the line of sight and press counters ({@link CrewGunPacket}); server tick END (after {@link CrewDrive}): per
 * vehicle with seated players, the one at an open sight with the best rank aims ({@link CrewGunRules#pick}); the gun is laid
 * only when it is ours to lay and a live gunner sits in the gunner's seat ({@link CrewGunRules#decide}). The sight ray runs
 * from the gun sight's world point (own hull skipped) to the point the gun lays on; a trigger press waits up to
 * {@link CrewGunRules#FIRE_WINDOW} ticks for the gun to be laid and loaded. When laying stops (sight closed, player off,
 * gunner dead, AI or a player's own hands on the gun) the back end releases the gun once - held, mount stopped. Every 5 ticks
 * the seated players get the gun's state ({@link CrewGunStatusPacket}). Sessions by ship id, memory only, dropped when the
 * ship is deleted / pooled (TK-018 #1). CREW-P3S: the back end's T0 gun scope ({@link CrewGunBackend#optics}) goes to the seated
 * players when it changes and when a sight opens ({@link CrewGunOpticsPacket}); a sight traversed by hand lays for the scope's
 * zero range along the line of sight ({@link CrewGunRules#layPoint}, review M4'); the crew never occupies the scope (review B1).
 * Server thread. Top-level.
 */
public final class CrewGun {
    private CrewGun() {}

    /** Weapon providers, highest discovery priority first; each returned physical mount has its own backend. */
    private static final List<CrewGunBackend> BACKENDS = new java.util.concurrent.CopyOnWriteArrayList<>();
    private static final Map<CrewGunBackend, Integer> PRIORITY = new java.util.concurrent.ConcurrentHashMap<>();
    private static final Map<Long, CrewGunSession> SESSIONS = new HashMap<>();
    private static final Map<UUID, CrewGunLast> INTENTS = new HashMap<>();
    private static final Map<UUID, Long> SEATED_SINCE = new HashMap<>();
    /** Packets this tick per player (card review 8.3 M3: at most {@link #MAX_PER_TICK}, the rest dropped and counted). */
    private static final Map<UUID, int[]> PER_TICK = new HashMap<>();
    /** CREW-P3S: each seated player's optics sent / manual traverse (cleared by the four exits, review L4'). */
    private static final CrewGunSightBook BOOK = new CrewGunSightBook();
    /**
     * SCOPE-M1 (card 3.3): rangefinder / lead-dump presses latched until the player's next tick at the sight (a press rides one
     * intent packet; several packets a tick must not lose it); sights that just opened get the stored range again. Cleared with
     * the other per-player state (forgetPlayer / tickEnd's retain / clear).
     */
    private static final Set<UUID> LASE_PRESS = new HashSet<>(), DUMP_PRESS = new HashSet<>(), LASE_RESEND = new HashSet<>();
    static final int STATUS_EVERY = 5, MAX_PER_TICK = 3;
    /** Review 8.6 L2: an M1 sight is given up only after this many disagreeing optics reads in a row (≈ 3 s, 20-tick cache). */
    static final int M1_FLIP_READS = 60;
    private static long dropped, droppedLogged;
    private static long nextWeaponEpoch;
    /** CREW-DES-1: designate packets per player this tick {tick, count}. */
    private static final Map<UUID, long[]> DES_TICK = new HashMap<>();

    /**
     * Adds a gun back end. Several can be registered (the CBC / TAOV mount one, the turret loader's...): each ship's gun goes to
     * the highest-priority back end whose {@link CrewGunBackend#present} is true for it, kept while present. Equal priority:
     * the earlier registered first.
     */
    public static synchronized void register(CrewGunBackend b, int priority) {
        if (b == null || b == CrewGunBackend.NONE || BACKENDS.contains(b)) return;
        PRIORITY.put(b, priority);
        int at = 0;
        while (at < BACKENDS.size() && PRIORITY.getOrDefault(BACKENDS.get(at), 0) >= priority) at++;
        BACKENDS.add(at, b);
        CrewSeats.log("gun back end: %s (priority %d, %d registered)", b.getClass().getSimpleName(), priority, BACKENDS.size());
    }

    /** Tests / the bench: this back end alone (replaces every registered one). */
    public static synchronized void setBackend(CrewGunBackend b) {
        BACKENDS.clear();
        PRIORITY.clear();
        if (b != null) register(b, 0);
    }

    /** The back ends in the order they are asked (highest priority first). */
    public static List<CrewGunBackend> backends() {
        return java.util.Collections.unmodifiableList(BACKENDS);
    }

    /** Discover physical mounts; a selected backend stays bound to its address, never the nearest remaining weapon. */
    static CrewGunBackend pickBackend(CrewGunSession s, ServerLevel level, Object ship) {
        if(s.armament==null) s.armament=CrewArmamentStore.load(level,ship,s.seat);
        s.weapons.refresh(BACKENDS,level,ship,level.getGameTime());
        s.armament.sync(level,ship,level.getGameTime());
        s.armament.apply(s.weapons);
        s.armament.sync(level,ship,level.getGameTime());
        return s.weapons.selected(level,ship);
    }

    /** Weapon requests use actual seat/ship authority and server-discovered ids. Querying does not acquire a weapon. */
    public static void weapon(ServerPlayer p,CrewWeaponPacket request) {
        if(request.action()<CrewWeaponPacket.QUERY || request.action()>CrewWeaponPacket.CLEAR_GROUP
            || !p.isAlive() || p.isSpectator() || !VsPhysics.isLiveLevel(p.serverLevel())
            || !(p.getVehicle() instanceof CrewSeatEntity seat) || seat.seatPos()==null
            || (seat.seatRole()!=CrewSeatAssign.ROLE_GUNNER && seat.seatRole()!=CrewSeatAssign.ROLE_COMMANDER)) return;
        var ship=VsPhysics.shipAt(p.serverLevel(),seat.seatPos());
        if(ship==null || VsPhysics.shipId(ship)!=request.ship()) return;
        var s=SESSIONS.get(request.ship());
        long now=p.serverLevel().getGameTime();
        if(s==null || s.armament==null || s.weaponRequestAt.getOrDefault(p.getUUID(),Long.MIN_VALUE)==now) return;
        s.weaponRequestAt.put(p.getUUID(),now);
        s.weaponPages.put(p.getUUID(),request.page());
        if(request.action()!=CrewWeaponPacket.QUERY) {
            if(CrewCampaignUnits.campaignUnit(p.serverLevel(),request.ship())) return;
            s.armament.refresh(p.serverLevel(),ship,now);
            var config=s.armament.config;
            if(!CrewWeaponEdits.current(config,request.group(),request.revision())) {
                s.weaponDirty=true;
                p.displayClientMessage(Component.translatable("crew.radaraddon.weapon_config_stale"),true);return;
            }
            // The current sight controller has the gun; another crew member may inspect the list, not redirect his trigger.
            if(s.controller!=null && !s.controller.equals(p.getUUID()) && s.active) {
                p.displayClientMessage(Component.translatable("crew.radaraddon.weapon_busy"),true);
            } else {
                if(CrewWeaponEdits.apply(config,s.weapons,s.armament.frame,request.action(),request.id())) {
                    s.armament.changed();
                    s.armament.sync(p.serverLevel(),ship,now);
                }
            }
        }
        // Send after step has released the old backend and applied the new selection, never an optimistic client change.
        s.weaponDirty=true;
    }

    private static void weaponLists(long shipId,CrewGunSession s,List<CrewGunCand> cands) {
        var mounts=s.weapons.mounts();
        var selection=s.weapons.selection;
        var active=new HashSet<>(selection.active());
        String primary=selection.active().isEmpty()?"":selection.active().get(0);
        Component name=mounts.stream().filter(m->m.id().equals(primary)).map(CrewWeaponMount::name).findFirst()
            .orElse(Component.translatable(primary.isEmpty()?"crew.radaraddon.weapon_none":"crew.radaraddon.weapon_unavailable"));
        var config=s.armament.config;var preset=config.current();
        var info=new CrewWeaponGroupInfo(preset.id,preset.name,new ArrayList<>(config.groups.keySet()).indexOf(preset.id),
            config.groups.size(),preset.members.size(),selection.group().size(),preset.sequential,config.revision);
        var viewers=new HashSet<UUID>();
        for(var c:cands) {
            viewers.add(c.player().getUUID());
            Integer requested=s.weaponPages.get(c.player().getUUID());
            if(requested==null) continue;
            int page=CrewWeaponListPacket.page(requested,mounts.size()),start=page*CrewWeaponListPacket.PAGE_SIZE;
            var entries=new ArrayList<CrewWeaponOption>();
            for(int i=start;i<start+Math.min(CrewWeaponListPacket.PAGE_SIZE,mounts.size()-start);i++) {
                var m=mounts.get(i);
                entries.add(new CrewWeaponOption(m.id(),m.name(),m.position().subtract(c.seat()),active.contains(m.id()),selection.group().contains(m.id())));
            }
            CrewNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(c::player),new CrewWeaponListPacket(shipId,mounts.size(),page,
                primary,name,selection.grouped(),selection.group().size(),entries,info,s.weaponEpoch,s.backend.tools(s.level,s.ship)));
        }
        s.weaponPages.keySet().retainAll(viewers);
        s.weaponRequestAt.keySet().retainAll(viewers);
        s.weaponDirty=false;
    }

    /** Tools act on the currently held weapon (the first member for a group), never on a client-supplied block. */
    public static void weaponTool(ServerPlayer player,CrewWeaponToolPacket request) {
        if(!player.isAlive() || player.isSpectator() || !VsPhysics.isLiveLevel(player.serverLevel())
            || !(player.getVehicle() instanceof CrewSeatEntity seat) || seat.seatPos()==null
            || (seat.seatRole()!=CrewSeatAssign.ROLE_GUNNER && seat.seatRole()!=CrewSeatAssign.ROLE_COMMANDER)) return;
        var ship=VsPhysics.shipAt(player.serverLevel(),seat.seatPos());
        if(ship==null || VsPhysics.shipId(ship)!=request.ship()) return;
        var s=SESSIONS.get(request.ship());long now=player.serverLevel().getGameTime();
        if(s==null || s.level!=player.serverLevel() || !s.taking || !CrewDesignateRules.holds(s.lastState)
            || s.weaponEpoch!=request.epoch() || s.weaponRequestAt.getOrDefault(player.getUUID(),Long.MIN_VALUE)==now
            || CrewCampaignUnits.campaignUnit(s.level,request.ship())) return;
        s.weaponRequestAt.put(player.getUUID(),now);
        if(s.controller!=null && !s.controller.equals(player.getUUID()) && s.active) {
            player.displayClientMessage(Component.translatable("crew.radaraddon.weapon_busy"),true);return;
        }
        if(s.backend.owner(s.level,ship)>CrewGunRules.OWNER_AI || !s.backend.tools(s.level,ship).supports(request.action())) return;
        if(request.action()==CrewWeaponTools.OPTICAL) {
            var primary=s.backend.primaryWeapon();CrewOpticalStations.open(player,request.ship(),s.weaponEpoch,primary,primary.optical(s.level,ship));
        } else if(request.action()==CrewWeaponTools.IR) {
            CrewIrService.toggle(player,request.ship(),s.weaponEpoch,s.backend.primaryWeapon().optical(s.level,ship));
        } else if(request.action()==CrewWeaponTools.ARM) {
            CrewArmService.action(player,request.ship(),s.weaponEpoch,s.backend.primaryWeapon().optical(s.level,ship),CrewArmActionPacket.QUERY,true);
        } else s.backend.tool(s.level,ship,request.action());
        s.weaponDirty=true;
    }

    /** Shared seat/vehicle check. Read-only pages do not take control or create a sensor session. */
    private static CrewGunSession weaponSession(ServerPlayer p,long vehicle,long epoch,boolean control) {
        if(p==null || !p.isAlive() || p.isSpectator() || !VsPhysics.isLiveLevel(p.serverLevel())
            || !(p.getVehicle() instanceof CrewSeatEntity seat) || seat.seatPos()==null
            || (seat.seatRole()!=CrewSeatAssign.ROLE_GUNNER && seat.seatRole()!=CrewSeatAssign.ROLE_COMMANDER))return null;
        var level=p.serverLevel();var ship=VsPhysics.shipAt(level,seat.seatPos());var s=SESSIONS.get(vehicle);
        if(!level.hasChunkAt(seat.seatPos()) || !(level.getBlockState(seat.seatPos()).getBlock() instanceof CrewSeatBlock block)
            || (block.role()!=CrewSeatAssign.ROLE_GUNNER && block.role()!=CrewSeatAssign.ROLE_COMMANDER))return null;
        if(ship==null || VsPhysics.shipId(ship)!=vehicle || s==null || s.level!=level || s.weaponEpoch!=epoch
            || CrewCampaignUnits.campaignUnit(level,vehicle))return null;
        if(control && (!s.taking || !CrewDesignateRules.holds(s.lastState)
            || s.controller!=null && s.active && !s.controller.equals(p.getUUID())))return null;
        return s;
    }
    /** EO still owns only the primary physical weapon. */
    public static boolean opticalAccess(ServerPlayer p,long vehicle,long epoch,BlockPos mount) {
        var s=weaponSession(p,vehicle,epoch,true);
        return s!=null && s.backend.owner(s.level,s.ship)<=CrewGunRules.OWNER_AI && s.backend.present(s.level,s.ship)
            && mount!=null && mount.equals(s.backend.primaryWeapon().heldMount(s.level,s.ship));
    }
    /** Independent IR/ARM heads must belong to the actual held group, never a pending selection intent. */
    public static boolean seekerAccess(ServerPlayer p,long vehicle,long epoch,BlockPos source) {
        var s=weaponSession(p,vehicle,epoch,true);if(s==null || source==null)return false;
        for(var m:s.weapons.boundAt(s.backend,source)) {
            var b=m.backend();
            if(source.equals(m.position()) && source.equals(b.heldMount(s.level,s.ship))
                && b.present(s.level,s.ship) && b.owner(s.level,s.ship)<=CrewGunRules.OWNER_AI)return true;
        }
        return false;
    }
    static boolean primarySensor(ServerLevel level,long vehicle,long epoch,BlockPos source) {
        var s=SESSIONS.get(vehicle);
        return s!=null && s.level==level && s.weaponEpoch==epoch && source!=null
            && source.equals(s.backend.primaryWeapon().heldMount(level,s.ship));
    }
    public static void weaponMember(ServerPlayer p,CrewWeaponMemberPacket request) {
        if(request.action()<CrewWeaponMemberPacket.QUERY || request.action()>CrewWeaponMemberPacket.ARM_CLEAR)return;
        var s=weaponSession(p,request.ship(),request.epoch(),false);if(s==null)return;
        long now=s.level.getGameTime();if(s.weaponRequestAt.getOrDefault(p.getUUID(),Long.MIN_VALUE)==now)return;
        s.weaponRequestAt.put(p.getUUID(),now);
        boolean control=weaponSession(p,request.ship(),request.epoch(),true)!=null
            && s.backend.owner(s.level,s.ship)<=CrewGunRules.OWNER_AI && s.backend.present(s.level,s.ship);
        CrewWeaponMembers.handle(p,s,request,control);
    }

    static void weaponToolsChanged(long vehicle) { var s=SESSIONS.get(vehicle);if(s!=null)s.weaponDirty=true; }
    public static void armAction(ServerPlayer p,CrewArmActionPacket request) {
        if(p==null||!VsPhysics.isLiveLevel(p.serverLevel())||request.action()<CrewArmActionPacket.QUERY||request.action()>CrewArmActionPacket.CLEAR)return;
        var s=SESSIONS.get(request.ship());if(s==null||s.level!=p.serverLevel()||s.weaponEpoch!=request.epoch())return;
        var mount=s.backend.primaryWeapon().optical(s.level,s.ship);
        if(mount==null||!opticalAccess(p,request.ship(),request.epoch(),mount.position()))return;
        long now=p.serverLevel().getGameTime();if(s.weaponRequestAt.getOrDefault(p.getUUID(),Long.MIN_VALUE)==now)return;
        s.weaponRequestAt.put(p.getUUID(),now);
        if(request.action()!=CrewArmActionPacket.QUERY&&s.backend.firePending(s.level,s.ship))return;
        CrewArmService.action(p,request.ship(),request.epoch(),mount,request.action(),false);
    }
    /** The authorized world sight line is a pointing cue, never a target or a sensor capture. */
    static Vec3 sensorDirection(ServerPlayer p,long vehicle,long epoch,BlockPos mount) {
        if(!seekerAccess(p,vehicle,epoch,mount))return null;
        var last=INTENTS.get(p.getUUID());long now=p.serverLevel().getGameTime();
        if(last==null||last.shipId()!=vehicle||!last.intent().view()||!last.intent().valid()
            ||now<last.at()||now-last.at()>CrewGunRules.INTENT_FRESH)return null;
        var dir=CrewGunRules.dir(last.intent().yawDeg(),last.intent().pitchDeg());
        return dir==null?null:new Vec3(dir[0],dir[1],dir[2]);
    }

    /** Coordinate input belongs to the current physical weapon, including the primary member of a group. */
    public static void weaponTarget(ServerPlayer p,CrewWeaponTargetPacket request) {
        if(request.action()<CrewWeaponTargetPacket.QUERY || request.action()>CrewWeaponTargetPacket.CLEAR
            || request.action()==CrewWeaponTargetPacket.SET && !CrewWeaponTarget.valid(request.point())
            || !p.isAlive() || p.isSpectator() || !VsPhysics.isLiveLevel(p.serverLevel())
            || !(p.getVehicle() instanceof CrewSeatEntity seat) || seat.seatPos()==null
            || (seat.seatRole()!=CrewSeatAssign.ROLE_GUNNER && seat.seatRole()!=CrewSeatAssign.ROLE_COMMANDER)) return;
        var level=p.serverLevel();
        if(!level.hasChunkAt(seat.seatPos()) || !(level.getBlockState(seat.seatPos()).getBlock() instanceof CrewSeatBlock block)
            || (block.role()!=CrewSeatAssign.ROLE_GUNNER && block.role()!=CrewSeatAssign.ROLE_COMMANDER)) return;
        var ship=VsPhysics.shipAt(level,seat.seatPos());var s=SESSIONS.get(request.ship());long now=level.getGameTime();
        if(ship==null || VsPhysics.shipId(ship)!=request.ship() || s==null || s.level!=level || s.weaponEpoch!=request.epoch()
            || s.weaponRequestAt.getOrDefault(p.getUUID(),Long.MIN_VALUE)==now || CrewCampaignUnits.campaignUnit(level,request.ship())) return;
        s.weaponRequestAt.put(p.getUUID(),now);
        if(request.action()!=CrewWeaponTargetPacket.QUERY) {
            if(!s.taking || !CrewDesignateRules.holds(s.lastState) || !s.backend.present(level,ship)
                || s.backend.owner(level,ship)>CrewGunRules.OWNER_AI || s.backend.firePending(level,ship)
                || !s.backend.target(level,ship).supported()) return;
            if(s.controller!=null && !s.controller.equals(p.getUUID()) && s.active) {
                p.displayClientMessage(Component.translatable("crew.radaraddon.weapon_busy"),true);return;
            }
            s.backend.target(level,ship,request.action()==CrewWeaponTargetPacket.CLEAR?null:request.point());s.weaponDirty=true;
        }
        var target=s.backend.target(level,ship);
        if(s.backend.firePending(level,ship)) target=new CrewWeaponTarget(target.supported(),target.point(),true);
        var response=target;
        CrewNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(()->p),new CrewWeaponTargetStatePacket(request.ship(),s.weaponEpoch,response));
    }

    public static void weaponProfile(ServerPlayer p,CrewWeaponProfilePacket request) {
        if(request.action()<CrewWeaponProfilePacket.QUERY || request.action()>CrewWeaponProfilePacket.SET
            || request.action()==CrewWeaponProfilePacket.SET && !CrewWeaponProfile.valid(request.choice())
            || !p.isAlive() || p.isSpectator() || !VsPhysics.isLiveLevel(p.serverLevel())
            || !(p.getVehicle() instanceof CrewSeatEntity seat) || seat.seatPos()==null
            || (seat.seatRole()!=CrewSeatAssign.ROLE_GUNNER && seat.seatRole()!=CrewSeatAssign.ROLE_COMMANDER)) return;
        var level=p.serverLevel();
        if(!level.hasChunkAt(seat.seatPos()) || !(level.getBlockState(seat.seatPos()).getBlock() instanceof CrewSeatBlock block)
            || (block.role()!=CrewSeatAssign.ROLE_GUNNER && block.role()!=CrewSeatAssign.ROLE_COMMANDER)) return;
        var ship=VsPhysics.shipAt(level,seat.seatPos());var s=SESSIONS.get(request.ship());long now=level.getGameTime();
        if(ship==null || VsPhysics.shipId(ship)!=request.ship() || s==null || s.level!=level || s.weaponEpoch!=request.epoch()
            || s.weaponRequestAt.getOrDefault(p.getUUID(),Long.MIN_VALUE)==now || CrewCampaignUnits.campaignUnit(level,request.ship())) return;
        s.weaponRequestAt.put(p.getUUID(),now);
        if(request.action()==CrewWeaponProfilePacket.SET) {
            if(!s.taking || !CrewDesignateRules.holds(s.lastState) || !s.backend.present(level,ship)
                || s.backend.owner(level,ship)>CrewGunRules.OWNER_AI || s.backend.firePending(level,ship)
                || !s.backend.profile(level,ship).supports(request.choice())) return;
            if(s.controller!=null && !s.controller.equals(p.getUUID()) && s.active) {
                p.displayClientMessage(Component.translatable("crew.radaraddon.weapon_busy"),true);return;
            }
            s.backend.profile(level,ship,request.choice());s.weaponDirty=true;
        }
        CrewNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(()->p),new CrewWeaponProfileStatePacket(request.ship(),s.weaponEpoch,s.backend.profile(level,ship)));
    }

    /** BE-less rack programming lives in the existing seat replicas, never a global ship-id save table. */
    public static CrewRackCoordinate rackCoordinate(ServerLevel level,Object ship,BlockPos pos) {
        var s=ship==null?null:SESSIONS.get(VsPhysics.shipId(ship));
        if(s==null || s.level!=level || s.armament==null || pos==null) return null;
        var ref=new CrewWeaponRef("rack_gps",s.armament.frame.relative(pos),true);
        return s.armament.config.rackCoordinates.get(ref);
    }
    public static void rackCoordinate(ServerLevel level,Object ship,BlockPos pos,Vec3 point) {
        var s=ship==null?null:SESSIONS.get(VsPhysics.shipId(ship));
        if(s==null || s.level!=level || s.armament==null || pos==null || point!=null&&!CrewWeaponTarget.valid(point)
            || !crewOwnsMount(level,pos) || !s.backend.ownsMount(level,ship,pos) || s.backend.firePending(level,ship)) return;
        s.armament.refresh(level,ship,level.getGameTime());
        var ref=new CrewWeaponRef("rack_gps",s.armament.frame.relative(pos),true);
        var value=point==null?null:new CrewRackCoordinate(level.dimension().location().toString(),point);
        if(java.util.Objects.equals(value,s.armament.config.rackCoordinates.get(ref))) return;
        if(value==null) s.armament.config.rackCoordinates.remove(ref);else s.armament.config.rackCoordinates.put(ref,value);
        s.armament.changed();s.armament.sync(level,ship,level.getGameTime());
    }

    /** Number-key selection: authority is the player's current seat, never a client-supplied block position. */
    public static void selectAmmo(ServerPlayer p,long ship,int choice,long weaponEpoch) {
        var s=SESSIONS.get(ship);
        if(s!=null && s.weaponEpoch==weaponEpoch) selectAmmo(p,ship,choice);
    }

    public static void selectAmmo(ServerPlayer p, long expectedShip, int choice) {
        if (choice < 0 || choice > 1 || !p.isAlive() || p.isSpectator() || com.yourname.radaraddon.MissileChaseChunkSupport.isChasingPlayer(p)
                || !(p.getVehicle() instanceof CrewSeatEntity seat) || seat.seatPos() == null
                || (seat.seatRole() != CrewSeatAssign.ROLE_GUNNER && seat.seatRole() != CrewSeatAssign.ROLE_COMMANDER)) return;
        Object ship = VsPhysics.shipAt(p.serverLevel(), seat.seatPos());
        if (ship == null || VsPhysics.shipId(ship) != expectedShip) return;
        CrewGunSession s = SESSIONS.get(expectedShip);
        if (s == null || s.backend == CrewGunBackend.NONE || !s.backend.present(p.serverLevel(), ship)) return;
        long now = p.serverLevel().getGameTime();
        if (s.ammoRequestAt == now || !s.backend.supportsAmmoSelection(p.serverLevel(), ship)) return;
        s.ammoRequestAt = now;
        int owner = s.backend.owner(p.serverLevel(), ship);
        if (owner != CrewGunRules.OWNER_FREE) return;
        if (s.backend.ammoLocked(p.serverLevel(), ship)) {
            p.displayClientMessage(Component.translatable("crew.radaraddon.ammo_locked"), true); return;
        }
        int[] n = s.backend.rounds(p.serverLevel(), ship, p.serverLevel().getGameTime());
        if (n == null) n = CrewAmmoStore.counts(p.serverLevel(), ship, p.serverLevel().getGameTime(), true);
        if (n[choice] <= 0) {
            p.displayClientMessage(Component.translatable(choice == 1 ? "crew.radaraddon.gun_no_he" : "crew.radaraddon.gun_no_ap"), true); return;
        }
        s.backend.he(p.serverLevel(), ship, choice == 1);
        s.wantHe = s.backend.selectedHe(p.serverLevel(), ship);
    }

    /** A sight intent from a client: kept only from a player in one of our crew seats on a ship, newer than the last. */
    public static void onIntent(ServerPlayer p, CrewGunIntent in,long weaponEpoch) {
        if (in == null || !in.valid() || !(p.getVehicle() instanceof CrewSeatEntity se) || se.seatPos() == null) return;
        Object ship = VsPhysics.shipAt(p.serverLevel(), se.seatPos());
        if (ship == null) return;
        long id = VsPhysics.shipId(ship), now = p.serverLevel().getGameTime();
        var session=SESSIONS.get(id);
        if(session==null || session.weaponEpoch!=weaponEpoch) return;
        int[] pt = PER_TICK.computeIfAbsent(p.getUUID(), k -> new int[]{0, 0});
        if (pt[0] != (int) now) {
            pt[0] = (int) now;
            pt[1] = 0;
        }
        if (++pt[1] > MAX_PER_TICK) {
            dropped++;
            if (now - droppedLogged >= 200) {
                droppedLogged = now;
                CrewSeats.log("gun: %d sight packets dropped (more than %d a tick from one player)", dropped, MAX_PER_TICK);
            }
            return;
        }
        CrewGunLast prev = INTENTS.get(p.getUUID());
        // stale / repeated - unless the sight was closed (a reopened sight, a reconnected client starts over: 8.3 M3)
        if (prev != null && prev.shipId() == id && prev.intent().view() && in.seq() <= prev.intent().seq()) return;
        INTENTS.put(p.getUUID(), new CrewGunLast(in, now, id));
        // CREW-P3S card 3.2: the optics go out again when a sight opens
        if (in.view() && (prev == null || !prev.intent().view() || prev.shipId() != id)) {
            BOOK.opened(p.getUUID());
            LASE_RESEND.add(p.getUUID());                                     // SCOPE-M1: the stored range shows at once
        }
        if (in.view() && in.lase()) LASE_PRESS.add(p.getUUID());
        if (in.view() && in.dump()) DUMP_PRESS.add(p.getUUID());
        boolean manual = in.view() && in.manual();
        if (BOOK.manual(p.getUUID(), id, manual)) {
            CrewSeats.log("gun ship %d: %s %s", id, p.getGameProfile().getName(), manual ? "traverses by hand (zero range along the sight line)" : "aims by the mouse");
        }
    }

    /** CREW-P3S user 11-18: zero range packets this tick per player ({game time, count}; emptied every tick end). */
    private static final Map<UUID, long[]> ZERO_TICK = new HashMap<>();
    /** Per player: game time of the last zero refusal logged, refusals not logged since (a modified client cannot flood the log). */
    private static final Map<UUID, long[]> ZERO_REFUSED_LOGGED = new HashMap<>();
    static final long ZERO_REFUSE_LOG_TICKS = 20;

    /**
     * CREW-P3S user 11-18 "两种都要" (card 3.4): a T0 scope's zero range from a client ({@link CrewGunZeroPacket}). Both targets: at
     * most {@link CrewGunRules#ZERO_PER_TICK} a tick per player, the value clamped 0..500. GUN (crew view, X + wheel): only the
     * player whose sight lays this ship's gun ({@link CrewGunRules#zeroGun}), and only onto a T0 scope hung on that mount (the
     * back end's check) - then the optics are read again and sent to the ship's seated players this same tick (the HUD and the
     * manual lay point move at once). HAND (the item screen): the T0 scope item in that hand on receipt (a modern scope or
     * anything else swapped in after the screen opened: refused). Every change and refusal is logged (refusals at most once per
     * player per {@link #ZERO_REFUSE_LOG_TICKS}); the player gets the outcome in the action bar.
     */
    public static void onZero(ServerPlayer p, int target, net.minecraft.world.InteractionHand hand, int value) {
        long now = p.serverLevel().getGameTime();
        long[] pt = ZERO_TICK.computeIfAbsent(p.getUUID(), k -> new long[]{now, 0});
        if (pt[0] != now) {
            pt[0] = now;
            pt[1] = 0;
        }
        int code = CrewGunRules.zeroRate((int) Math.min(Integer.MAX_VALUE, pt[1]++));
        int v = CrewGunRules.zeroValue(value);
        String who = p.getGameProfile().getName();
        if (code == CrewGunRules.Z_OK && target == CrewGunRules.ZT_HAND) {
            code = CrewGunRules.Z_NOT_T0;
            for (CrewGunBackend b : BACKENDS) {
                if (b.zeroHand(p, hand, v)) {
                    code = CrewGunRules.Z_OK;
                    break;
                }
            }
            if (code == CrewGunRules.Z_OK) {
                CrewSeats.log("gun scope item: %s set the zero of the T0 scope in his %s hand to %d (asked %d)", who,
                        hand == net.minecraft.world.InteractionHand.OFF_HAND ? "off" : "main", v, value);
                p.displayClientMessage(Component.translatable("crew.radaraddon.scope_zero_item", v), true);
                return;
            }
        } else if (code == CrewGunRules.Z_OK && target == CrewGunRules.ZT_GUN) {
            Object ship = p.getVehicle() instanceof CrewSeatEntity se && se.seatPos() != null ? VsPhysics.shipAt(p.serverLevel(), se.seatPos()) : null;
            long id = ship == null ? -1 : VsPhysics.shipId(ship);
            CrewGunSession s = ship == null ? null : SESSIONS.get(id);
            code = CrewGunRules.zeroGun(ship != null, s != null, s == null ? -1 : s.lastState, s != null && p.getUUID().equals(s.controller));
            // SCOPE-M1 (card 3.7.1 #10): in the M1 sight X + wheel sets the stored range by hand (the lead stays), not a zero
            if (code == CrewGunRules.Z_OK && s.optics != null && s.optics.m1() && s.level != null && s.ship != null) {
                int was = s.laseRange;
                s.laseRange = CrewLaser.routeZero(true, v, s.laseRange, s.optics.rangeZero(), s.backend.maxRange(s.level, s.ship))[0];
                CrewSeats.log("gun ship %d: M1 range by hand %d -> %d (%s, asked %d)", id, was, s.laseRange, who, value);
                sendLase(id, s, p.server, false);
                return;
            }
            if (code == CrewGunRules.Z_OK && (s.level == null || s.ship == null || !s.backend.zero(s.level, s.ship, v))) code = CrewGunRules.Z_NO_SCOPE;
            if (code == CrewGunRules.Z_OK) {
                int was = s.optics == null ? -1 : s.optics.rangeZero();
                CrewSeats.log("gun ship %d: zero %d -> %d (%s at the sight, asked %d)", id, was, v, who, value);
                pushOptics(id, s, p.server);                              // the same tick: HUD, marks and the manual lay point
                p.displayClientMessage(Component.translatable("crew.radaraddon.scope_zero_set", s.optics == null ? v : s.optics.rangeZero()), true);
                return;
            }
        } else if (code == CrewGunRules.Z_OK) {
            code = CrewGunRules.Z_TARGET;
        }
        p.displayClientMessage(Component.translatable("crew.radaraddon.scope_zero_refused", Component.translatable("crew.radaraddon.scope_zero_why." + code)), true);
        long[] lg = ZERO_REFUSED_LOGGED.computeIfAbsent(p.getUUID(), k -> new long[]{Long.MIN_VALUE / 2, 0});
        if (now - lg[0] < ZERO_REFUSE_LOG_TICKS && now >= lg[0]) {
            lg[1]++;
            return;
        }
        CrewSeats.log("gun scope zero refused: %s, target %d, value %d (why %d)%s", who, target, value, code,
                lg[1] > 0 ? " - " + lg[1] + " more refused since the last line" : "");
        lg[0] = now;
        lg[1] = 0;
    }

    /** The optics of this ship read again now and sent to its seated players who have not got them (changed). */
    private static void pushOptics(long shipId, CrewGunSession s, MinecraftServer server) {
        List<CrewGunCand> cands = new ArrayList<>();
        for (ServerPlayer q : server.getPlayerList().getPlayers()) {
            if (!q.isAlive() || !(q.getVehicle() instanceof CrewSeatEntity se) || se.seatPos() == null) continue;
            Object ship = VsPhysics.shipAt(q.serverLevel(), se.seatPos());
            if (ship != null && VsPhysics.shipId(ship) == shipId) cands.add(new CrewGunCand(q, q.serverLevel(), ship, se.seatPos(), 0, 0));
        }
        if (!cands.isEmpty()) optics(shipId, s, s.backend, true, cands);
    }

    /** Logout / dimension change (8.3 M3): the player's sight state and counters start over. */
    public static void forgetPlayer(UUID player) {
        INTENTS.remove(player);
        PER_TICK.remove(player);
        SEATED_SINCE.remove(player);
        ZERO_TICK.remove(player);
        ZERO_REFUSED_LOGGED.remove(player);
        BOOK.forget(player);
        LASE_PRESS.remove(player);
        DUMP_PRESS.remove(player);
        LASE_RESEND.remove(player);
    }

    /**
     * CREW-DES-1 (card 3): the commander designates a point - from a commander's seat, the crew holding a gun not held by TAOV /
     * a player's hands, at most {@link CrewDesignateRules#MAX_PER_TICK} a tick; the point held within the gun's range from the
     * commander's eye. A refusal tells him why (action bar). {@code cancel} drops his own designation.
     */
    public static void onDesignate(ServerPlayer p, CrewDesignatePacket pkt) {
        if (!p.isAlive() || !(p.getVehicle() instanceof CrewSeatEntity se) || se.seatPos() == null) return;
        ServerLevel l = p.serverLevel();
        Object ship = VsPhysics.shipAt(l, se.seatPos());
        if (ship == null) return;
        long now = p.server.overworld().getGameTime(), shipId = VsPhysics.shipId(ship);
        long[] t = DES_TICK.computeIfAbsent(p.getUUID(), k -> new long[]{now, 0});
        if (t[0] != now) {
            t[0] = now;
            t[1] = 0;
        }
        t[1]++;
        BlockState bs = l.getBlockState(se.seatPos());
        int role = bs.getBlock() instanceof CrewSeatBlock b ? b.role() : CrewSeatAssign.ROLE_OTHER;
        CrewGunSession s = SESSIONS.get(shipId);
        String who = p.getGameProfile().getName();
        if (pkt.cancel) {
            if (s != null && s.designate != null && p.getUUID().equals(s.designatedBy)) {
                s.clearDesignate();
                CrewSeats.log("gun ship %d: designate cancelled by commander %s", shipId, who);
            }
            return;
        }
        if(com.yourname.radaraddon.MissileChaseChunkSupport.isChasingPlayer(p))return;
        boolean present = s != null && s.backend != CrewGunBackend.NONE && s.level != null && s.ship != null;
        int owner = present ? s.backend.owner(s.level, s.ship) : CrewGunRules.OWNER_FREE;
        // user 11-24: the state as it would be with him designating (an empty gunner's seat: the commander takes the gun)
        int state = s == null ? CrewGunRules.NO_GUN : CrewDesignateRules.state(present, owner, s.gunnerKind != GUNNER_NONE, s.ctlSeen,
                s.gunnerKind == GUNNER_PLAYER, true);
        int r = CrewDesignateRules.validate(role, present, owner, state, (int) Math.min(Integer.MAX_VALUE, t[1]));
        if (r != CrewDesignateRules.OK) {
            if (r != CrewDesignateRules.R_RATE) {
                p.displayClientMessage(Component.translatable("crew.radaraddon.designate_refused." + r), true);
                CrewSeats.log("gun ship %d: designate refused for %s (reason %d, role %d, state %d, owner %d)", shipId, who, r, role, state, owner);
            }
            return;
        }
        Vec3 eye = p.getEyePosition();
        double[] pt = CrewDesignateRules.clampRange(new double[]{eye.x, eye.y, eye.z}, new double[]{pkt.x, pkt.y, pkt.z},
                s.backend.maxRange(s.level, s.ship));
        if (pt == null || !CrewRules.inWorld(pt[0], pt[2])) return;
        if (s.designate != null && CrewDesignateRules.refresh(p.getUUID().equals(s.designatedBy), now - s.designatedAt)) {
            s.designate = new Vec3(pt[0], pt[1], pt[2]);           // user 11-24: the commander's held override moves the point
            s.designatedAt = now;
            return;
        }
        s.designate = new Vec3(pt[0], pt[1], pt[2]);
        s.designatedAt = now;
        s.designatedBy = p.getUUID();
        s.designateGunner = s.controller;
        s.designateLine = null;
        s.designateHeld = 0;
        p.displayClientMessage(Component.translatable("crew.radaraddon.designate_on"), true);
        CrewSeats.log("gun ship %d: designate set by %s at %.1f %.1f %.1f (%.0f blocks)", shipId, who, pt[0], pt[1], pt[2],
                eye.distanceTo(s.designate));
    }

    /** CREW-DES-1: why a designation stops this tick (null = it goes on) - commander / gunner gone, the gun not the crew's, timeout. */
    @Nullable
    private static String designateDrop(CrewGunSession s, List<CrewGunCand> cands, int state, @Nullable CrewGunCand ctl, long now) {
        boolean cmd = false;
        for (CrewGunCand c : cands) cmd |= c.player().getUUID().equals(s.designatedBy) && c.role() == CrewSeatAssign.ROLE_COMMANDER;
        if (!cmd) return "commander left his seat";
        if (!CrewDesignateRules.holds(state)) return "gun not the crew's (state " + state + ")";
        if (CrewDesignateRules.gunnerTookOver(s.lastState, state)) return "a gunner sat down - he has the gun";
        if (s.designateGunner != null && (ctl == null || !ctl.player().getUUID().equals(s.designateGunner))) return "gunner left the sight";
        if (CrewDesignateRules.timedOut(s.designatedAt, now)) return "timed out";
        return null;
    }

    public static void tickEnd(MinecraftServer server) {
        long now = server.overworld().getGameTime();
        Map<Long, List<CrewGunCand>> byShip = new HashMap<>();
        Set<UUID> seated = new HashSet<>();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (!p.isAlive() || !(p.getVehicle() instanceof CrewSeatEntity se) || se.seatPos() == null) continue;
            ServerLevel l = p.serverLevel();
            Object ship = VsPhysics.shipAt(l, se.seatPos());
            if (ship == null) continue;
            BlockState s = l.getBlockState(se.seatPos());
            int role = s.getBlock() instanceof CrewSeatBlock b ? b.role() : CrewSeatAssign.ROLE_OTHER;
            seated.add(p.getUUID());
            long since = SEATED_SINCE.computeIfAbsent(p.getUUID(), k -> now);
            byShip.computeIfAbsent(VsPhysics.shipId(ship), k -> new ArrayList<>()).add(new CrewGunCand(p, l, ship, se.seatPos(), role, since));
        }
        SEATED_SINCE.keySet().retainAll(seated);
        INTENTS.keySet().retainAll(seated);
        PER_TICK.keySet().retainAll(seated);
        ZERO_TICK.clear();                                                    // per tick only (also the item screen's, unseated)
        BOOK.retain(seated);                                                  // CREW-P3S exit 1 (off the seat / dead / gone)
        LASE_PRESS.retainAll(seated);                                         // SCOPE-M1: same exit
        DUMP_PRESS.retainAll(seated);
        LASE_RESEND.retainAll(seated);
        DES_TICK.keySet().retainAll(seated);
        CrewRadar.retain(byShip.keySet());
        for (Map.Entry<Long, List<CrewGunCand>> en : byShip.entrySet()) step(en.getKey(), en.getValue(), now);
        SESSIONS.entrySet().removeIf(en -> {
            if (byShip.containsKey(en.getKey())) return false;
            CrewGunSession gone = en.getValue();
            // the last player left: back to our AI (user 11-18 Q9) without a stop - the AI lays it from the next tick
            int after = gone.lastOwner == CrewGunRules.OWNER_AI ? CrewGunRules.AI_OWNED : gone.lastState;
            release(en.getKey(), gone, now, "no player in a crew seat", after);
            letGo(gone, now);
            gone.weapons.forget(en.getKey());
            return true;
        });
    }

    private static void step(long shipId, List<CrewGunCand> cands, long now) {
        CrewGunSession s = SESSIONS.computeIfAbsent(shipId, k -> new CrewGunSession());
        CrewGunCand any = cands.get(0);
        CrewRadar.tick(any.level(),any.ship(),cands);
        s.level = any.level();
        s.ship = any.ship();
        // who has an open, fresh sight on this ship
        List<CrewGunCand> viewers = new ArrayList<>();
        for (CrewGunCand c : cands) {
            CrewGunLast l = INTENTS.get(c.player().getUUID());
            if (l != null && l.shipId() == shipId && l.intent().view() && now - l.at() <= CrewGunRules.INTENT_FRESH
                && !com.yourname.radaraddon.MissileChaseChunkSupport.isChasingPlayer(c.player())) viewers.add(c);
        }
        @Nullable CrewGunCand ctl = null;
        if (!viewers.isEmpty()) {
            int[] ranks = new int[viewers.size()];
            long[] since = new long[viewers.size()];
            for (int i = 0; i < ranks.length; i++) {
                ranks[i] = CrewGunRules.controlRank(viewers.get(i).role());
                since[i] = viewers.get(i).since();
            }
            ctl = viewers.get(CrewGunRules.pick(ranks, since));
        }
        gunSeat(s, cands, ctl);                                              // CREW-P3T: the seat the gun is chosen from
        CrewGunBackend b = pickBackend(s, any.level(), any.ship());          // read-only (present)
        if (b != s.backend) {
            if (s.backend != CrewGunBackend.NONE) {
                int oldState=CrewGunRules.decide(true,s.backend.owner(any.level(),any.ship()),true,false,true);
                release(shipId, s, now, "weapon changed", oldState);
                letGo(s, now);
                // CREW-P3S exit 4 (mount broken / disassembled): the sight state and the old back end's optics go
                int n = BOOK.backendChanged(shipId);
                CrewSeats.log("gun ship %d: gun back end changed - sight state of %d player(s) and the optics dropped", shipId, n);
            }
            s.backend = b;
            s.optics = CrewGunOptics.NONE;
            s.controller=null;
            s.pendingSince=Long.MIN_VALUE;
            s.clearDesignate();
            s.m1=false;s.m1Flip=0;s.laseRange=CrewLaser.BATTLESIGHT;s.leadVel=new double[3];s.lastLase=null;s.tracker.clear();
            s.weaponDirty=true;
            s.weaponEpoch=++nextWeaponEpoch;
            for(var c:cands) {
                var u=c.player().getUUID();INTENTS.remove(u);LASE_PRESS.remove(u);DUMP_PRESS.remove(u);LASE_RESEND.remove(u);
            }
            ctl=null;
        }
        s.wantHe = b.selectedHe(any.level(), any.ship());
        boolean present = b != CrewGunBackend.NONE;                                 // b.present was true (read-only, 8.1 B1)
        int owner = present ? b.owner(any.level(), any.ship()) : CrewGunRules.OWNER_FREE;
        optics(shipId, s, b, present, cands);
        boolean m1 = s.optics != null && s.optics.m1();
        s.m1Flip = m1 == s.m1 ? 0 : s.m1Flip + 1;
        if (m1 != s.m1 && (s.m1Flip >= M1_FLIP_READS || !s.m1)) {             // SCOPE-M1: a new sight starts at battlesight
            s.m1Flip = 0;
            s.m1 = m1;
            s.laseRange = CrewLaser.BATTLESIGHT;
            s.leadVel = new double[3];
            s.lastLase = null;
            s.tracker.clear();
            if (m1) CrewSeats.log("gun ship %d: M1 sight - battlesight %d", shipId, s.laseRange);
        }
        if (m1) {
            boolean resend = false;
            for (CrewGunCand c : cands) resend |= LASE_RESEND.remove(c.player().getUUID());
            if (resend) sendLase(shipId, s, any.player().server, false);
        }
        int gunner = gunnerKind(any.level(), any.seat());
        boolean staffed = gunner != GUNNER_NONE || b.directCrewControl() && cands.stream().anyMatch(c -> c.role()==CrewSeatAssign.ROLE_GUNNER || c.role()==CrewSeatAssign.ROLE_COMMANDER);
        s.gunnerKind = gunner;
        s.ctlSeen = ctl != null;
        // CREW-DES-1 (user 11-24): a designation counts the commander as a player at the gun; an empty gunner's seat is his to hold
        int state = CrewDesignateRules.state(present, owner, staffed, ctl != null, gunner == GUNNER_PLAYER, s.designate != null);
        if (s.designate != null) {                                            // does the designation still stand
            String drop = designateDrop(s, cands, state, ctl, now);
            if (drop != null) {
                CrewSeats.log("gun ship %d: designate dropped - %s", shipId, drop);
                s.clearDesignate();
                state = CrewGunRules.decide(present, owner, staffed, ctl != null, gunner == GUNNER_PLAYER);
            }
        }
        if (state == CrewDesignateRules.CMD_HELD && s.lastState != CrewDesignateRules.CMD_HELD)
            CrewSeats.log("gun ship %d: commander takes the gun (gunner's seat empty)", shipId);
        if (state != s.lastState) {
            CrewSeats.log("gun ship %d: state %d (gun %s, owner %d, gunner %d, sight %s)", shipId, state, present, owner, gunner,
                    ctl == null ? "-" : ctl.player().getGameProfile().getName());
        }
        int[] own = present ? b.rounds(any.level(), any.ship(), now) : null;   // CREW-P3T: a turret's own stores counted in
        int[] rounds = !present ? new int[3] : own != null ? own : CrewAmmoStore.counts(any.level(), any.ship(), now, false);
        int reason = CrewGunRules.R_NONE;
        if (s.active && state != CrewGunRules.GUN) release(shipId, s, now, "state " + state, state);
        if (!CrewDesignateRules.holds(state) && s.held) release(shipId, s, now, "state " + state, state);
        // user 11-18 Q9: one writer - while the crew holds the gun any AI writer of it stays quiet (renewed every tick)
        if (CrewDesignateRules.holds(state)) {
            b.take(any.level(), any.ship(), now);
            if(b.pollFire(any.level(),any.ship(),now)) CrewSeats.log("gun ship %d: delayed launch confirmed",shipId);
            if (!s.taking) CrewSeats.log("gun ship %d: crew takes the gun (owner %d)", shipId, owner);
            s.taking = true;
        } else {
            letGo(s, now);
        }
        if (state == CrewGunRules.GUN) {
            s.held = true;
            reason = lay(shipId, s, ctl, rounds, now);
        } else if ((state == CrewGunRules.IDLE || state == CrewDesignateRules.CMD_HELD) && s.designate != null) {     // CREW-DES-1: nobody at the sight - the crew lays it
            s.held = true;
            s.controller = null;
            b.aim(any.level(), any.ship(), s.designate, now);
        } else {
            if (CrewDesignateRules.holds(state)) s.held = true;
            s.controller = null;
            s.pendingSince = Long.MIN_VALUE;
            if (s.lastState == CrewGunRules.GUN && state == CrewGunRules.NO_GUNNER) tellSeated(cands, "crew.radaraddon.gun_no_gunner");
        }
        if (s.designate != null && CrewDesignateRules.holds(state)) {          // CREW-DES-1: on the point 10 ticks in a row = done
            s.designateHeld = CrewDesignateRules.onPoint(s.designateHeld, b.aimErrorDeg(any.level(), any.ship()), b.pitchHeld(any.level(), any.ship()));
            if (CrewDesignateRules.done(s.designateHeld)) {
                CrewSeats.log("gun ship %d: designate done (%d ticks, error %.2f deg)", shipId, now - s.designatedAt, b.aimErrorDeg(any.level(), any.ship()));
                s.clearDesignate();
            }
        }
        boolean changed = state != s.lastState;
        s.lastState = state;
        s.lastOwner = owner;
        if (now % STATUS_EVERY == 0 || changed) status(shipId, s, cands, state, rounds, reason);
    }

    /** One tick at the sight: lay on the sight point, handle the trigger and the ammo key. Returns the why-not-fire index. */
    private static int lay(long shipId, CrewGunSession s, CrewGunCand ctl, int[] rounds, long now) {
        CrewGunBackend b = s.backend;
        ServerLevel level = ctl.level();
        Object ship = ctl.ship();
        CrewGunIntent in = INTENTS.get(ctl.player().getUUID()).intent();
        if (s.controller == null || !s.controller.equals(ctl.player().getUUID())) {
            s.controller = ctl.player().getUUID();
            s.fireSeen = in.fireSeq();
            s.ammoSeen = in.ammoSeq();
            s.pendingSince = Long.MIN_VALUE;
            CrewSeats.log("gun ship %d: %s at the sight (seat role %d)", shipId, ctl.player().getGameProfile().getName(), ctl.role());
        }
        Vec3 local = b.sightLocal(level, ship);
        Vec3 origin = local == null ? null : VsPhysics.pointToWorld(ship, local, false);
        double[] dir = CrewGunRules.dir(in.yawDeg(), in.pitchDeg());
        if (origin == null || dir == null || !CrewRules.inWorld(origin.x, origin.z)) return CrewGunRules.R_NO_GUN;
        if (s.designate != null) {                           // CREW-DES-1: the commander's point until the gunner moves his line
            if (s.designateLine == null) s.designateLine = dir.clone();
            else if (CrewDesignateRules.gunnerCancels(s.designateLine, dir)) {
                CrewSeats.log("gun ship %d: designate cancelled by gunner %s", shipId, ctl.player().getGameProfile().getName());
                s.clearDesignate();
            }
        }
        if (s.designate != null) {
            b.aim(level, ship, s.designate, now);
            s.active = true;
            return triggerAndAmmo(shipId, s, ctl, in, rounds, now);
        }
        CrewGunOptics o = s.optics == null ? CrewGunOptics.NONE : s.optics;
        // user 11-19: third person lays for the range under the screen centre's line, as the P3 mouse aim (not the M1's stored range)
        if (o.m1() && !in.third()) return layM1(shipId, s, ctl, in, origin, dir, rounds, now);
        LASE_PRESS.remove(ctl.player().getUUID());                                // not an M1 sight: presses mean nothing
        DUMP_PRESS.remove(ctl.player().getUUID());
        double hitDist = Double.NaN;
        if (!in.manual()) {                                  // mouse aim (P3): the range under the cross
            Vec3 far = origin.add(dir[0] * CrewGunRules.AIM_RAY, dir[1] * CrewGunRules.AIM_RAY, dir[2] * CrewGunRules.AIM_RAY);
            WorldShipRayHit hit = WorldShipRayClip.clip(level, origin, far, shipId);
            hitDist = hit == null || hit.miss() ? Double.NaN : origin.distanceTo(hit.location());
        }
        // CREW-P3S review M4': by hand the gun lays for the scope's zero range along the sight line (no range correction)
        double[] pt = CrewGunRules.layPoint(in.manual(), new double[]{origin.x, origin.y, origin.z}, dir, hitDist, o.rangeZero());
        if (pt == null || !CrewRules.inWorld(pt[0], pt[2])) return CrewGunRules.R_NO_GUN;
        b.aim(level, ship, new Vec3(pt[0], pt[1], pt[2]), now);
        if (!s.active) CrewSeats.log("gun ship %d: laying (sight %.1f %.1f %.1f)", shipId, origin.x, origin.y, origin.z);
        s.active = true;
        return triggerAndAmmo(shipId, s, ctl, in, rounds, now);
    }

    /**
     * SCOPE-M1 (card 3.3): one tick at the M1 sight. The sight line is tracked (with the hull's own velocity at the sight point,
     * review H4); a lead dump clears the lead; a lase ({@link CrewLaser#LASE_COOLDOWN} apart) casts the spot's rays (own hull
     * skipped; blocks and ships only; loaded chunks only) - OK sets the stored range and the lead from the tracking, INVALID /
     * FAR keep the stored range (review B1). The gun lays on the sight line at the stored range, with the lead's velocity by
     * mouse aim and none by hand (CREW 3.7.1 #2b); the fire control (the back end's) adds superelevation and lead.
     */
    private static int layM1(long shipId, CrewGunSession s, CrewGunCand ctl, CrewGunIntent in, Vec3 origin, double[] dir, int[] rounds, long now) {
        CrewGunBackend b = s.backend;
        ServerLevel level = ctl.level();
        Object ship = ctl.ship();
        UUID u = ctl.player().getUUID();
        Vec3 own = VsPhysics.pointVelocity(ship, origin);
        s.tracker.add(now, dir, own == null ? null : new double[]{own.x, own.y, own.z});
        if (DUMP_PRESS.remove(u) && CrewLaser.leadOn(s.leadVel)) {
            s.leadVel = new double[3];
            CrewSeats.log("gun ship %d: M1 lead dumped (%s)", shipId, ctl.player().getGameProfile().getName());
            sendLase(shipId, s, ctl.player().server, false);
        }
        if (LASE_PRESS.remove(u) && now - s.lastLaseAt >= CrewLaser.LASE_COOLDOWN) lase(shipId, s, level, ship, origin, dir, in.lastReturn(), now, ctl);
        double[] pt = CrewGunRules.aimPoint(new double[]{origin.x, origin.y, origin.z}, dir, s.laseRange);
        if (pt == null || !CrewRules.inWorld(pt[0], pt[2])) return CrewGunRules.R_NO_GUN;
        b.aim(level, ship, new Vec3(pt[0], pt[1], pt[2]), CrewLaser.layVelocity(in.manual(), s.leadVel), now);
        if (!s.active) CrewSeats.log("gun ship %d: laying with the M1 sight (sight %.1f %.1f %.1f, range %d)", shipId, origin.x, origin.y, origin.z, s.laseRange);
        s.active = true;
        return triggerAndAmmo(shipId, s, ctl, in, rounds, now);
    }

    /** SCOPE-M1: one lase from the sight point (the spot's {@link CrewLaser#RAYS} rays, {@link CrewLaser#LASE_MAX} long). */
    private static void lase(long shipId, CrewGunSession s, ServerLevel level, Object ship, Vec3 origin, double[] dir, boolean lastReturn,
                             long now, CrewGunCand ctl) {
        s.lastLaseAt = now;
        double[] d = new double[CrewLaser.RAYS];
        for (int i = 0; i < d.length; i++) {
            double[] sd = CrewLaser.spotDir(dir, i);
            Vec3 far = origin.add(sd[0] * CrewLaser.LASE_MAX, sd[1] * CrewLaser.LASE_MAX, sd[2] * CrewLaser.LASE_MAX);
            WorldShipRayHit hit = WorldShipRayClip.clip(level, origin, far, shipId);
            d[i] = hit == null || hit.miss() ? Double.NaN : origin.distanceTo(hit.location());
        }
        double maxR = s.backend.maxRange(level, ship);
        CrewLaseResult r = CrewLaser.evaluate(d, maxR, lastReturn);
        s.lastLase = r;
        s.laseRange = CrewLaser.store(s.laseRange, r);
        if (r.ok()) s.leadVel = s.tracker.leadVelocity(r.range());
        double lv = Math.sqrt(s.leadVel[0] * s.leadVel[0] + s.leadVel[1] * s.leadVel[1] + s.leadVel[2] * s.leadVel[2]);
        CrewSeats.log("gun ship %d: M1 lase %s range %d (%d return(s)%s, max %.0f) -> stored %d, lead %.2f m/s over %d samples (%s)",
                shipId, r.status() == CrewLaser.OK ? "OK" : r.status() == CrewLaser.FAR ? "FAR" : "INVALID", r.range(), r.returns(),
                lastReturn ? ", last return" : "", maxR, s.laseRange, lv, s.tracker.samples(), ctl.player().getGameProfile().getName());
        sendLase(shipId, s, ctl.player().server, true);
    }

    /** SCOPE-M1: the M1 rangefinder reading to the ship's seated players ({@link CrewLaseResultPacket}). */
    private static void sendLase(long shipId, CrewGunSession s, MinecraftServer server, boolean fresh) {
        CrewLaseResult r = s.lastLase;
        int status = fresh && r != null ? r.status() : CrewLaser.OK;
        int shown = fresh && r != null && !r.ok() ? r.range() : s.laseRange;
        boolean multi = fresh && r != null && r.multi();
        CrewLaseResultPacket pkt = new CrewLaseResultPacket(shipId, shown, status, multi, CrewLaser.leadOn(s.leadVel), fresh, s.laseRange);
        for (ServerPlayer q : server.getPlayerList().getPlayers()) {
            if (!q.isAlive() || !(q.getVehicle() instanceof CrewSeatEntity se) || se.seatPos() == null) continue;
            Object sh = VsPhysics.shipAt(q.serverLevel(), se.seatPos());
            if (sh != null && VsPhysics.shipId(sh) == shipId) CrewNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> q), pkt);
        }
    }

    /** The ammo key and the trigger (P3), shared by the P3 / T0 sight and the M1 sight. */
    private static int triggerAndAmmo(long shipId, CrewGunSession s, CrewGunCand ctl, CrewGunIntent in, int[] rounds, long now) {
        CrewGunBackend b = s.backend;
        ServerLevel level = ctl.level();
        Object ship = ctl.ship();
        // the ammo key: switch the next round only to a kind aboard
        if(CrewOpticalStations.controls(ctl.player(),shipId,s.weaponEpoch) || com.yourname.radaraddon.MissileChaseChunkSupport.isChasingPlayer(ctl.player())) {
            s.fireSeen=in.fireSeq();s.ammoSeen=in.ammoSeq();s.pendingSince=Long.MIN_VALUE;
            return b.readout(level,ship).reason();
        }
        if (CrewGunRules.pressed(s.ammoSeen, in.ammoSeq())) {
            s.ammoSeen = in.ammoSeq();
            boolean next = CrewGunRules.ammoToggle(s.wantHe, rounds[0], rounds[1]);
            if (next != s.wantHe) {
                selectAmmo(ctl.player(), shipId, next ? 1 : 0);
            } else {
                ctl.player().displayClientMessage(Component.translatable(s.wantHe ? "crew.radaraddon.gun_no_ap" : "crew.radaraddon.gun_no_he"), true);
            }
        }
        // the trigger
        if (CrewGunRules.pressed(s.fireSeen, in.fireSeq())) {
            s.fireSeen = in.fireSeq();
            // A second click during an accepted lid sequence is not a queued second missile.
            s.pendingSince = b.firePending(level,ship)?Long.MIN_VALUE:now;
            CrewSeats.log("gun ship %d: trigger", shipId);
        }
        CrewGunReadout r = b.readout(level, ship);
        int fw = CrewGunRules.fireWindow(s.pendingSince, now, r.ready());
        if (fw == CrewGunRules.FW_FIRE) {
            boolean fired=b.fire(level,ship,now);
            if(fired || b.firePending(level,ship)) {
                s.pendingSince = Long.MIN_VALUE;
                CrewSeats.log("gun ship %d: %s",shipId,fired?"fired":"launch accepted; waiting for native receipt");
            }
        } else if (fw == CrewGunRules.FW_EXPIRED) {
            s.pendingSince = Long.MIN_VALUE;
            CrewSeats.log("gun ship %d: trigger expired (reason %d)", shipId, r.reason());
            ctl.player().displayClientMessage(Component.translatable("crew.radaraddon.gun_why." + r.reason()), true);
        }
        return r.reason();
    }

    /**
     * Laying (or holding) stopped, the gun now in state {@code now}: the back end stops the mount only while the gun stays the
     * crew's ({@link CrewGunRules#stopOnRelease}); taken over by the AI / a player's hands it only drops the crew's fire control.
     */
    private static void release(long shipId, CrewGunSession s, long now, String why, int nowState) {
        if ((s.active || s.held) && s.level != null && s.ship != null) {
            boolean stop = nowState < 0 || CrewGunRules.stopOnRelease(nowState) || nowState == CrewGunRules.GUN;
            s.backend.release(s.level, s.ship, now, stop);
            CrewSeats.log("gun ship %d: released (%s, %s)", shipId, why, stop ? "mount stopped" : "taken over: nothing written");
        }
        s.active = false;
        s.held = false;
        s.pendingSince = Long.MIN_VALUE;
    }

    /** The crew stopped holding the gun: the back end lets any AI writer lay it again (user 11-18 Q9). */
    private static void letGo(CrewGunSession s, long now) {
        if (!s.taking) return;
        s.taking = false;
        if (s.level != null && s.ship != null) s.backend.letGo(s.level, s.ship, now);
        CrewSeats.log("gun ship %d: crew lets the gun go", s.ship == null ? -1 : VsPhysics.shipId(s.ship));
    }

    private static void status(long shipId, CrewGunSession s, List<CrewGunCand> cands, int state, int[] rounds, int reason) {
        CrewGunBackend b = s.backend;
        boolean hold = CrewDesignateRules.holds(state) && s.level != null && s.ship != null;
        @Nullable Vec3 local = hold ? b.sightLocal(s.level, s.ship) : null;
        CrewGunReadout r = hold ? b.readout(s.level, s.ship) : CrewGunReadout.NONE;
        int flags = (r.laid() ? CrewGunStatusPacket.F_LAID : 0) | (r.loaded() ? CrewGunStatusPacket.F_LOADED : 0)
                | (s.wantHe ? CrewGunStatusPacket.F_HE : 0) | (local != null ? CrewGunStatusPacket.F_SIGHT : 0)
                | (r.shotKnown() ? CrewGunStatusPacket.F_SHOT_KNOWN : 0) | (r.shotKnown() && r.he() ? CrewGunStatusPacket.F_SHOT_HE : 0)
                | (s.m1 && CrewLaser.leadOn(s.leadVel) ? CrewGunStatusPacket.F_LEAD : 0)
                | (s.level != null && s.ship != null && b.ammoLocked(s.level, s.ship) ? CrewGunStatusPacket.F_AMMO_LOCKED : 0);
        int why = reason != CrewGunRules.R_NONE ? reason : r.reason();
        for (CrewGunCand c : cands) {
            // card review 8.2 H4: the sight as an offset from this player's seat entity's block (small: float keeps it exact);
            // shipyard coordinates (~2.8e7) in a float would be off by up to 2 blocks
            Vec3 off = Vec3.ZERO;
            if (local != null && c.player().getVehicle() != null) off = local.subtract(Vec3.atLowerCornerOf(c.player().getVehicle().blockPosition()));
            CrewGunStatusPacket pkt = new CrewGunStatusPacket(shipId, (byte) state, (byte) flags, (short) Math.min(rounds[0], Short.MAX_VALUE),
                    (short) Math.min(rounds[1], Short.MAX_VALUE), (short) Math.min(rounds[2], Short.MAX_VALUE),
                    (float) off.x, (float) off.y, (float) off.z, (byte) why, s.designate != null,
                    s.designate == null ? 0 : s.designate.x, s.designate == null ? 0 : s.designate.y, s.designate == null ? 0 : s.designate.z,
                    s.level != null && s.ship != null && b.supportsAmmoSelection(s.level, s.ship),
                    (byte)((b.directCrewControl()?CrewGunStatusPacket.C_DIRECT:0) | CrewGunStatusPacket.C_FIRE_MODE
                        | (b.automaticFire(s.level,s.ship)?CrewGunStatusPacket.C_AUTOMATIC:0)
                        | (b.simpleAmmo(s.level,s.ship)?CrewGunStatusPacket.C_AMMO_COUNT:0)
                        | (s.level!=null && s.ship!=null && b.firePending(s.level,s.ship)?CrewGunStatusPacket.C_FIRE_PENDING:0)
                        | (s.level!=null && s.ship!=null?CrewRadar.flags(s.level,s.ship):0)),s.weaponEpoch);
            CrewNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(c::player), pkt);
        }
        if(s.weaponDirty || s.level.getGameTime()%20==0) weaponLists(shipId,s,cands);
    }

    /**
     * CREW-P3S (card 3.2): this ship's optics now (the back end caches its read 20 ticks) to every seated player who has not
     * got them yet - changed, another ship, or his sight just opened. Read-only on the gun; never the scope's occupancy.
     */
    private static void optics(long shipId, CrewGunSession s, CrewGunBackend b, boolean present, List<CrewGunCand> cands) {
        CrewGunCand any = cands.get(0);
        CrewGunOptics o = present ? b.optics(any.level(), any.ship()) : null;
        if (o == null) o = CrewGunOptics.NONE;
        String line = o.present() ? String.format(java.util.Locale.ROOT, "T0 scope %s x%.1f-%.1f zero %d side %d", o.reticle(), o.magDefault(), o.magMax(),
                o.rangeZero(), o.side()) : "no scope";
        if (!line.equals(s.opticsLine)) CrewSeats.log("gun ship %d: optics %s (gun entity %d, pitch %.0f..%.0f)", shipId, line, o.poceId(), o.pitchMin(), o.pitchMax());
        s.opticsLine = line;
        s.optics = o;
        for (CrewGunCand c : cands) {
            UUID u = c.player().getUUID();
            if (!BOOK.needsSend(u, shipId, o)) continue;
            CrewNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(c::player), new CrewGunOpticsPacket(shipId, o));
            BOOK.sent(u, shipId, o);
        }
    }

    private static void tellSeated(List<CrewGunCand> cands, String key) {
        for (CrewGunCand c : cands) c.player().displayClientMessage(Component.translatable(key), true);
    }

    static final int GUNNER_NONE = 0, GUNNER_CREW = 1, GUNNER_PLAYER = 2;

    /**
     * Who sits alive in the vehicle's gunner seat(s): a player (user 11-18 Q9: he may take the gun from our AI), one of our crew /
     * a TAOV crew member, or nobody.
     */
    static int gunnerKind(ServerLevel level, BlockPos seat) {
        int kind = GUNNER_NONE;
        for (BlockPos p : CrewBoarding.vehicleSeats(level, seat)) {
            BlockState s = level.getBlockState(p);
            if (!(s.getBlock() instanceof CrewSeatBlock b) || b.role() != CrewSeatAssign.ROLE_GUNNER) continue;
            CrewSeatEntity se = CrewSeats.seatEntityAt(level, p);
            if (se == null) continue;
            for (Entity e : se.getPassengers()) {
                if (!(e instanceof LivingEntity le) || !le.isAlive()) continue;
                if (e instanceof Player) return GUNNER_PLAYER;
                if (CrewKinds.isCrew(e)) kind = GUNNER_CREW;
            }
        }
        return kind;
    }

    /**
     * CREW-P3T (card 3.2, user 11-18 Q-T2): the crew seat a ship's gun is chosen from - the sight's controller's; with no sight
     * open, the last controller's while he still sits; else the first occupied crew seat in shipyard order. Same every tick
     * while nobody changes seat (no flapping between two turrets).
     */
    private static void gunSeat(CrewGunSession s, List<CrewGunCand> cands, @Nullable CrewGunCand ctl) {
        int[][] seats = new int[cands.size()][];
        int ctlAt = -1, lastAt = -1;
        for (int i = 0; i < seats.length; i++) {
            CrewGunCand c = cands.get(i);
            seats[i] = new int[]{c.seat().getX(), c.seat().getY(), c.seat().getZ()};
            if (c == ctl) ctlAt = i;
            if (s.seatPlayer != null && s.seatPlayer.equals(c.player().getUUID())) lastAt = i;
        }
        int i = CrewGunRules.gunSeat(ctlAt, lastAt, seats);
        if (i < 0) {
            s.seat = null;
            return;
        }
        if (ctl != null) s.seatPlayer = ctl.player().getUUID();
        BlockPos seat = cands.get(i).seat().immutable();
        if (!seat.equals(s.seat)) CrewSeats.log("gun ship %d: gun chosen from the seat at %s", VsPhysics.shipId(cands.get(i).ship()), seat.toShortString());
        s.seat = seat;
    }

    /**
     * CREW-P3T: the crew seat (shipyard) this ship's gun is chosen from this tick ({@link #gunSeat}); null: no crew aboard. Read
     * by a back end with several guns on one ship (the turret nearest to it, user 11-18 Q-T2). Server thread.
     */
    @Nullable
    public static BlockPos gunnerSeat(long shipId) {
        CrewGunSession s = SESSIONS.get(shipId);
        return s == null ? null : s.seat;
    }

    /** The ship was deleted / pooled: its session goes (nothing left to release), the back end forgets it. */
    public static void shipGone(long shipId) {
        CrewRadar.forget(shipId);
        var gone=SESSIONS.remove(shipId);
        if(gone!=null) gone.weapons.forget(shipId);
        BOOK.shipGone(shipId);                                                // CREW-P3S exit 2
        CrewAmmoStore.forget(shipId);
        for (CrewGunBackend b : BACKENDS) b.forget(shipId);
    }

    public static void clear() {
        CrewRadar.clear();
        SESSIONS.forEach((id,s)->s.weapons.forget(id));
        SESSIONS.clear();
        INTENTS.clear();
        SEATED_SINCE.clear();
        PER_TICK.clear();
        ZERO_TICK.clear();
        ZERO_REFUSED_LOGGED.clear();
        BOOK.clear();                                                         // CREW-P3S exit 3
        LASE_PRESS.clear();
        DUMP_PRESS.clear();
        LASE_RESEND.clear();
        DES_TICK.clear();                                                     // CREW-DES-1
        CrewAmmoStore.clear();
        for (CrewGunBackend b : BACKENDS) b.clear();
    }

    /**
     * SCOPE-M1 (card 3.1.3, 3.7 #8, CREW 11-18): the crew lays the gun on the mount at {@code mountYard} (shipyard) this tick -
     * its session is GUN, holds the gun ({@code take}) and its back end's {@link CrewGunBackend#heldMount} is that mount.
     * Read-only (never creates a session); server thread. Used to refuse a modern scope's lone entry and its packets.
     */
    public static boolean crewHolds(ServerLevel level, @Nullable BlockPos mountYard) {
        if (!VsPhysics.isLiveLevel(level) || mountYard == null) return false;
        Object ship = VsPhysics.shipAt(level, mountYard);
        if (ship == null) return false;
        CrewGunSession s = SESSIONS.get(VsPhysics.shipId(ship));
        if (s == null || s.lastState != CrewGunRules.GUN || !s.taking || s.level != level || s.ship == null) return false;
        return s.backend.ownsMount(s.level, s.ship,mountYard);
    }

    /** Includes idle holds for autoloaders and redstone arbitration; scope takeover still uses the stricter crewHolds. */
    public static boolean crewOwnsMount(ServerLevel level,@Nullable BlockPos mountYard) {
        if(!VsPhysics.isLiveLevel(level) || mountYard==null) return false;
        var ship=VsPhysics.shipAt(level,mountYard);
        if(ship==null) return false;
        var s=SESSIONS.get(VsPhysics.shipId(ship));
        return s!=null && s.taking && CrewDesignateRules.holds(s.lastState) && s.level==level && s.ship!=null
            && s.backend.ownsMount(s.level,s.ship,mountYard);
    }

    /** Current real gunner/commander for projectile attribution, after ordinary seat and mount ownership checks. */
    @Nullable public static ServerPlayer mountOperator(ServerLevel level,BlockPos mountYard) {
        if(!crewHolds(level,mountYard)) return null;
        var ship=VsPhysics.shipAt(level,mountYard);var s=ship==null?null:SESSIONS.get(VsPhysics.shipId(ship));
        return s==null || s.level!=level || s.controller==null?null:level.getServer().getPlayerList().getPlayer(s.controller);
    }

    /** Tests / debug: the state of a ship's gun session, or -1. */
    public static int state(long shipId) {
        CrewGunSession s = SESSIONS.get(shipId);
        return s == null ? -1 : s.lastState;
    }
}
