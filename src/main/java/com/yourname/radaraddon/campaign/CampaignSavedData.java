package com.yourname.radaraddon.campaign;

import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import java.util.*;

public final class CampaignSavedData extends SavedData {
    public static final long PREFIX=0x4341000000000000L;
    /** Receipts outlive the longest logical/native shot (burn + 600 coast + terrain waits) by a wide margin. */
    public static final long IMPACT_TTL=36000;
    /** New worlds start disabled; an administrator opts in with /campaign enable. Saved worlds keep their stored flag. */
    public boolean enabled=false,paused,initialized;
    // Session override. Saving during an event must preserve the underlying campaign switches.
    transient CampaignVenue venue;
    final CityHeavy heavy=new CityHeavy();
    final CityRoadPatrols patrols = new CityRoadPatrols();
    public final FieldDispatchData dispatch=new FieldDispatchData();
    final FrontlineEncounterDirector encounters=new FrontlineEncounterDirector(this);
    final AirCommand air=new AirCommand();
    // Per-world transient work. No pool IDs or generation futures are persisted.
    final CampaignPoolWarm hullSupply = new CampaignPoolWarm();
    final CampaignAirframes airframes = new CampaignAirframes();
    final CampaignTickPace tickPace = new CampaignTickPace();
    final CampaignSpawnPace spawnPace = new CampaignSpawnPace();

    public boolean waitForGroundBlank(ServerLevel level) {
        return enabled && !paused && hullSupply.groundWait(level,clock);
    }
    public long clock,nextId=1,nextSpawn;
    public int pacTestNode=-1;public boolean pacTestReset,pacTestAir;public double pacTestCreative;
    /** /campaign debug：实体化为什么在等（不存档）。 */
    public transient String spawnWhy="";
    /** 敌方学到的反辐射容忍度：雷达在辐射中被 ARM 打中一次就减 1（下限 0），见 CampaignEmcon。 */
    public int armTolerance=CampaignEmcon.TOLERANCE_START;
    /** 基地空袭开关/提案/计划（CampaignRaids）。 */
    public CampaignRaidState raid=new CampaignRaidState();
    public final CampaignConfig config=new CampaignConfig();
    public final List<CampaignRegion> regions=new ArrayList<>();
    /** 据点（CampaignFront）；nextSite = 下一个据点号；depotDue[区] = 该区工兵补给点建立时刻（0 = 未排期）。 */
    public final java.util.List<CampaignSite> sites=new java.util.ArrayList<>();
    /** 核污染区（x, 半径, z）：CampaignNuke 写入；敌方不建点、不补建、不开据点。 */
    public final java.util.List<net.minecraft.world.phys.Vec3> ruins=new java.util.ArrayList<>();
    /** Persistent field-encounter exclusions, independent of active radiation. */
    public final List<net.minecraft.world.phys.Vec3> grayZones=new ArrayList<>();
    /** 每个核污染区到期的战役时钟（与 ruins 同下标，用户 10-26 改为 3 小时）；旧档没有这个键的按读档时起算 3 小时。 */
    public final java.util.List<Long> ruinUntil=new java.util.ArrayList<>();public int nextSite=1;public long[] depotDue=new long[4];
    /** ZONE-1: 0 = the four zones (saves without the key), 1 = one large irregular zone (CampaignSingleZone.shape), written only by a new campaign. */
    public int layout;
    /** ZONE-1 (layout 1, for /campaign debug): {quadrant, centre x, centre z, shape version} when the zone was laid out; empty otherwise. */
    public int[] zoneQuad=new int[0];
    /** How many control zones this layout has: the regions list must hold exactly that many (arrays stay sized for four). */
    public int zoneCount(){return layout==CampaignSingleZone.LAYOUT_SINGLE?1:4;}
    public final Map<Integer,CampaignNode> nodes=new LinkedHashMap<>();
    public final Map<UUID,CampaignUnit> units=new LinkedHashMap<>();
    public final Map<Long,CampaignUnit> contacts=new HashMap<>();
    public final Map<UUID,CompoundTag> rewards=new LinkedHashMap<>();
    public final Map<UUID,Map<Long,CompoundTag>> intel=new HashMap<>();
    public final Map<UUID,Long> impacts=new HashMap<>();
    public final Map<UUID,CompoundTag> shots=new LinkedHashMap<>();
    /** Contact ids of pruned units. They can never be re-added, so late destruction reports cannot resurrect or re-reward. */
    public final Set<Long> removed=new HashSet<>();
    public final ListTag unread=new ListTag();
    /** Whole tag of an unknown schema; written back verbatim so a newer save is never overwritten. */
    public CompoundTag foreign;
    private final Map<Long,CampaignUnit> byShip=new HashMap<>();
    private boolean shipIndexValid;
    public CampaignSavedData(){}
    public static CampaignSavedData get(ServerLevel l){return l.getDataStorage().computeIfAbsent(CampaignSavedData::load,CampaignSavedData::new,"radaraddon_campaign");}
    public long allocate(){if(nextId>=0x0000ffffffffffffL)throw new IllegalStateException("Campaign identities exhausted");return PREFIX|nextId++;}
    public void add(CampaignUnit u){if(!contactId(u.contact)||removed.contains(u.contact))throw new IllegalArgumentException("Invalid campaign identity");nextId=Math.max(nextId,(u.contact&0x0000ffffffffffffL)+1);units.put(u.id,u);contacts.put(u.contact,u);shipIndexValid=false;setDirty();}
    public static boolean contactId(long id){return (id&0xffff000000000000L)==PREFIX;}
    /** Call after every write to CampaignUnit.shipId. */
    public void shipsChanged(){shipIndexValid=false;}
    /** Exact ship-id lookup. A hit is verified against the unit, so a stale entry never answers; a miss on a valid index is authoritative. */
    public CampaignUnit byShip(long ship){
        if(ship<=0)return null;
        if(shipIndexValid){CampaignUnit u=byShip.get(ship);if(u==null||u.shipId==ship)return u;}
        byShip.clear();for(CampaignUnit u:units.values())if(u.shipId>0)byShip.putIfAbsent(u.shipId,u);shipIndexValid=true;return byShip.get(ship);
    }
    /** Drops long-dead units and expired receipts. Units still referenced by a node, a pending shot or a ship binding stay. */
    public void prune(){
        long ttl=config.ticks("prune_delay");boolean changed=false;Set<UUID> held=new HashSet<>();
        for(CampaignNode n:nodes.values()){held.addAll(n.blocks.values());if(n.inTransit!=null)held.add(n.inTransit);}
        for(Iterator<CampaignUnit> it=units.values().iterator();it.hasNext();){CampaignUnit u=it.next();
            if(!u.retired&&!u.kind.mobile()&&CampaignPacCycle.manages(nodes.get(u.node))&&!CampaignFront.sideVehicle(u))continue;
            if(u.alive()||!(u.settled||u.retired)||u.shipId!=0||!u.pending.isEmpty()||held.contains(u.id))continue;
            if(u.endedAt<0||u.endedAt>clock){u.endedAt=clock;changed=true;continue;}
            if(clock-u.endedAt<ttl)continue;
            it.remove();contacts.remove(u.contact);removed.add(u.contact);changed=true;
        }
        changed|=impacts.values().removeIf(time->clock-time>IMPACT_TTL);
        if(changed){shipIndexValid=false;setDirty();}
    }
    @Override public CompoundTag save(CompoundTag t){if(foreign!=null){for(String k:foreign.getAllKeys())t.put(k,foreign.get(k).copy());return t;}
        // A dying hull is omitted from the patrol NBT even if the next patrol tick has not run.
        for(var patrol:patrols.rows)if(patrol!=null)for(int i=0;i<patrol.tanks.length;i++){
            var tank=patrol.tanks[i];
            if(tank!=null && tank.death>=0)patrol.casualty(this,i,tank);
        }
        for(var unit:units.values())heavy.casualty(this,unit);
        heavy.save(t);
        t.put("roadPatrols",patrols.save(clock));
        t.put("fieldDispatch",dispatch.save());
        t.putInt("pacTestNode",pacTestNode);t.putBoolean("pacTestReset",pacTestReset);t.putBoolean("pacTestAir",pacTestAir);t.putDouble("pacTestCreative",pacTestCreative);t.putInt("schema",1);t.putBoolean("enabled",enabled);t.putBoolean("paused",paused);t.putBoolean("initialized",initialized);t.putLong("clock",clock);t.putLong("nextId",nextId);t.putLong("nextSpawn",nextSpawn);t.putInt("armTolerance",armTolerance);t.put("airCommand",air.save());t.put("raid",raid.save());t.put("config",config.save());
        if(venue!=null){t.putBoolean("enabled",venue.enabled);t.putBoolean("paused",venue.paused);}
        ListTag rs=new ListTag();regions.forEach(r->rs.add(r.save()));t.put("regions",rs);ListTag ns=new ListTag();nodes.values().forEach(n->ns.add(n.save()));t.put("nodes",ns);
        ListTag us=new ListTag();units.values().forEach(u->us.add(u.save()));t.put("units",us);ListTag ws=new ListTag();rewards.forEach((id,value)->{CompoundTag w=value.copy();w.putUUID("id",id);ws.add(w);});t.put("rewards",ws);ListTag ss=new ListTag();shots.values().forEach(s->ss.add(s.copy()));t.put("shots",ss);ListTag intelligence=new ListTag();intel.forEach((player,known)->{CompoundTag record=new CompoundTag();record.putUUID("player",player);ListTag list=new ListTag();known.values().forEach(c->list.add(c.copy()));record.put("contacts",list);intelligence.add(record);});t.put("intel",intelligence);ListTag hitList=new ListTag();impacts.forEach((id,time)->{CompoundTag a=new CompoundTag();a.putUUID("id",id);a.putLong("time",time);hitList.add(a);});t.put("impacts",hitList);
        ListTag front=new ListTag();sites.forEach(x->front.add(x.save()));t.put("sites",front);t.putInt("nextSite",nextSite);t.putLongArray("depotDue",depotDue);if(layout!=0){t.putInt("layout",layout);t.putIntArray("zoneQuad",zoneQuad);}ListTag fallout=new ListTag();for(int i=0;i<ruins.size();i++){CompoundTag x=new CompoundTag();CampaignUnit.vector(x,"r",ruins.get(i));if(i<ruinUntil.size())x.putLong("until",ruinUntil.get(i));fallout.add(x);}t.put("ruins",fallout);
        ListTag gray=new ListTag();
        for(var circle:grayZones){CompoundTag row=new CompoundTag();CampaignUnit.vector(row,"r",circle);gray.add(row);}
        t.put("grayZones",gray);
        t.putLongArray("removed",removed.stream().mapToLong(Long::longValue).sorted().toArray());t.put("unread",unread.copy());return t;}
    public static CampaignSavedData load(CompoundTag t){CampaignSavedData d=new CampaignSavedData();if(t.getInt("schema")!=1){d.enabled=false;d.foreign=t.copy();return d;}
        d.dispatch.load(t.getCompound("fieldDispatch"));
        d.air.load(t.getCompound("airCommand"));
        d.heavy.load(t);
        d.patrols.load(t.getList("roadPatrols",Tag.TAG_COMPOUND),t.getLong("clock"),d.unread);
        d.pacTestNode=t.contains("pacTestNode")?t.getInt("pacTestNode"):-1;d.pacTestReset=t.getBoolean("pacTestReset");d.pacTestAir=d.pacTestNode>=0&&t.getBoolean("pacTestAir");d.pacTestCreative=t.getDouble("pacTestCreative");d.enabled=t.getBoolean("enabled");d.paused=t.getBoolean("paused");d.initialized=t.getBoolean("initialized");d.clock=t.getLong("clock");d.nextId=Math.max(1,t.getLong("nextId"));d.nextSpawn=t.getLong("nextSpawn");d.armTolerance=t.contains("armTolerance")?Math.max(0,Math.min(CampaignEmcon.TOLERANCE_START,t.getInt("armTolerance"))):CampaignEmcon.TOLERANCE_START;if(t.contains("raid"))d.raid=CampaignRaidState.load(t.getCompound("raid"));d.config.load(t.getCompound("config"));
        for(long id:t.getLongArray("removed"))d.removed.add(id);
        // A bad row is set aside and written back under "unread"; the rest keeps running. Only broken region geometry (below) disables the campaign.
        for(Tag a:t.getList("regions",Tag.TAG_COMPOUND)){try{d.regions.add(CampaignRegion.load((CompoundTag)a));}catch(RuntimeException bad){d.unread.add(a.copy());}}
        for(Tag a:t.getList("nodes",Tag.TAG_COMPOUND)){try{CampaignNode n=CampaignNode.load((CompoundTag)a);if(d.nodes.putIfAbsent(n.id,n)!=null)throw new IllegalArgumentException("duplicate node");}catch(RuntimeException bad){d.unread.add(a.copy());}}
        for(Tag a:t.getList("units",Tag.TAG_COMPOUND)){try{CampaignUnit u=CampaignUnit.load((CompoundTag)a);if(d.units.containsKey(u.id)||d.contacts.containsKey(u.contact))throw new IllegalArgumentException("duplicate");d.add(u);}catch(RuntimeException bad){d.unread.add(a.copy());}}
        for(Tag a:t.getList("rewards",Tag.TAG_COMPOUND)){CompoundTag w=(CompoundTag)a;if(w.hasUUID("id")&&w.hasUUID("player")&&w.getInt("money")>=0&&w.getInt("rp")>=0)d.rewards.putIfAbsent(w.getUUID("id"),w.copy());else d.unread.add(w.copy());}for(Tag a:t.getList("shots",Tag.TAG_COMPOUND)){CompoundTag s=(CompoundTag)a;if(s.hasUUID("id"))d.shots.putIfAbsent(s.getUUID("id"),s.copy());}for(Tag a:t.getList("intel",Tag.TAG_COMPOUND)){CompoundTag v=(CompoundTag)a;if(!v.hasUUID("player"))continue;Map<Long,CompoundTag> known=new LinkedHashMap<>();for(Tag c:v.getList("contacts",Tag.TAG_COMPOUND)){CompoundTag row=(CompoundTag)c;if(known.size()<1024)known.put(row.getLong("id"),row.copy());}d.intel.put(v.getUUID("player"),known);}
        for(Tag a:t.getList("impacts",Tag.TAG_COMPOUND)){CompoundTag v=(CompoundTag)a;if(v.hasUUID("id"))d.impacts.put(v.getUUID("id"),v.getLong("time"));}
        for(Tag a:t.getList("sites",Tag.TAG_COMPOUND)){try{d.sites.add(CampaignSite.load((CompoundTag)a));}catch(RuntimeException bad){d.unread.add(a.copy());}}
        d.nextSite=Math.max(1,t.getInt("nextSite"));for(CampaignSite x:d.sites)d.nextSite=Math.max(d.nextSite,x.id+1);
        d.layout=t.getInt("layout")==CampaignSingleZone.LAYOUT_SINGLE?CampaignSingleZone.LAYOUT_SINGLE:0;d.zoneQuad=t.getIntArray("zoneQuad");long[] due=t.getLongArray("depotDue");for(int i=0;i<Math.min(4,due.length);i++)d.depotDue[i]=Math.max(0,due[i]);
        for(Tag a:t.getList("ruins",Tag.TAG_COMPOUND)){
            var row=(CompoundTag)a;
            var r=CampaignUnit.vector(row,"r");
            if(Double.isFinite(r.lengthSqr())&&r.y>0&&d.ruins.size()<CampaignNuke.MAX_RUINS&&r.y<=CampaignNuke.RUIN_RADIUS*2){
                d.ruins.add(r);
                d.ruinUntil.add(row.contains("until")?row.getLong("until"):d.clock+CampaignNuke.LOCK_TICKS);
            }
        }
        for(Tag a:t.getList("grayZones",Tag.TAG_COMPOUND)){
            var r=CampaignUnit.vector((CompoundTag)a,"r");
            if(Double.isFinite(r.lengthSqr())&&r.y>0&&r.y<=CampaignNuke.RUIN_RADIUS*2)CampaignNuke.remember(d,r);
            if(d.grayZones.size()==CampaignNuke.MAX_GRAY)break;
        }
        // Schema 1 before grayZones: keep every extant disc, including one due for its first prune.
        for(var r:d.ruins)CampaignNuke.remember(d,r);
        CampaignFront.updateHoles(d);
        if(d.zoneCount()==1)d.config.mainlandDefaults(t.getCompound("config"));
        d.unread.addAll(t.getList("unread",Tag.TAG_COMPOUND));if(d.initialized&&d.regions.size()!=d.zoneCount())d.enabled=false;return d;}
}
