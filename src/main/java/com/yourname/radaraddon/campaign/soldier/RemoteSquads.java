package com.yourname.radaraddon.campaign.soldier;

import com.yourname.radaraddon.ai.coordination.Participant;
import com.yourname.radaraddon.campaign.*;
import com.yourname.radaraddon.campaign.siege.SiegeCity;
import com.yourname.radaraddon.campaign.siege.SiegeCommander;
import com.yourname.radaraddon.campaign.siege.SiegeSectors;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import java.util.*;
import java.util.function.Consumer;

/** A squad has one owner of its members. Only walking groups can transfer into this ledger. */
public final class RemoteSquads {
    public static final int CITY_LIMIT=72;
    private static final int ROW_LIMIT=160;
    private final List<CompoundTag> rows=new ArrayList<>();
    public final LogisticsRosterFoot logistics = new LogisticsRosterFoot(rows);
    private CompoundTag postTimers=new CompoundTag();
    private static final String POST="post92";
    private static final int GARRISON=-2;
    // Sight is scoped to the observer, never serialized into the enemy's saved roster.
    private final Map<UUID,Map<Integer,Vec3>> sightings=new HashMap<>();
    private long sightTick=-1;
    private long wakeTick=Long.MIN_VALUE;
    private int wakeCursor;
    private final Map<String,Long> retryWake=new HashMap<>();
    public void load(CompoundTag t){
        postTimers=t.getCompound("postTimers92").copy();
        rows.clear();sightings.clear();reports.clear();retryWake.clear();sightTick=-1;wakeTick=Long.MIN_VALUE;wakeCursor=0;
        for(Tag v:t.getList("outside74",10)){
            var r=(CompoundTag)v;
            if(!r.getList("people",10).isEmpty()){
                rows.add(r);
                if(r.hasUUID("owner"))FriendRules.reserve(r.getInt("id"));else SiegeInfantry.reserve(r.getInt("id"));
            }
        }
    }
    public void write(CompoundTag t){
        t.put("postTimers92",postTimers.copy());
        ListTag out=new ListTag();
        for(var r:rows)out.add(r.copy());
        logistics.write(out);
        t.put("outside74",out);
    }
    private static String id(CompoundTag r){return (r.hasUUID("owner")?"F":"S")+r.getInt("id");}
    private static Vec3 pos(CompoundTag r){return new Vec3(r.getDouble("x"),r.getDouble("y"),r.getDouble("z"));}
    /** Synchronous read-only views. A passenger is represented by its transport. */
    public void visibleRows(Consumer<CompoundTag> sink){
        for(var r:rows)if(!r.contains("carrier76") && !r.getBoolean("aboard76") && !r.getList("people",10).isEmpty())
            sink.accept(r);
    }
    public static int cityAlive(ServerLevel l,int town){
        int[] alive=citySides(l,town);
        return alive[0]+alive[1];
    }
    private static int[] citySides(ServerLevel l,int town){
        int[] alive=new int[2];
        for(var s:SiegeInfantry.of(town))if(s.level()==l && s.isAlive() && !s.isRemoved())alive[0]++;
        for(var s:FriendGroup.all(l))if(s.postGroup!=null && s.homeTown==town && s.isAlive() && !s.isRemoved())alive[1]++;
        return alive;
    }
    private static int city(CompoundTag row){
        if(row.contains(POST))return row.getInt("siege92");
        int town=row.getInt("town");
        return !row.hasUUID("owner") && town>=0 && town<64?town:-1;
    }
    private static void at(CompoundTag r,Vec3 p){
        r.putDouble("x",p.x);r.putDouble("y",p.y);r.putDouble("z",p.z);
    }
    public int count(UUID owner,int town){
        int size=0;
        for(var r:rows)if(r.getInt("town")==town && (owner==null || r.hasUUID("owner") && owner.equals(r.getUUID("owner"))))
            size+=r.getList("people",10).size();
        return size;
    }
    // Garrison quotas are per sector. They do not take player radio, transport, or assault slots.
    boolean full(){
        if(rows.size()<ROW_LIMIT)return false;
        int count=0;
        for(var r:rows)if(!r.contains(POST) && ++count>=ROW_LIMIT)return true;
        return false;
    }
    long[] postTimers(int town,int sector){return postTimers.getLongArray(town+"/"+sector);}
    void timers(ServerLevel l,int town,int sector,long[] state){
        if(Arrays.equals(postTimers(town,sector),state))return;
        postTimers.putLongArray(town+"/"+sector,state);
        RegionOrders.remoteDirty(l);
    }
    boolean endPost(int town,int sector){
        boolean changed=rows.removeIf(r->r.contains(POST) && r.getInt("siege92")==town && (sector<0 || sector==r.getInt(POST)));
        if(sector>=0){
            String key=town+"/"+sector;
            if(postTimers.contains(key)){postTimers.remove(key);changed=true;}
        }else for(String key:List.copyOf(postTimers.getAllKeys()))if(key.startsWith(town+"/")){
            postTimers.remove(key);changed=true;
        }
        return changed;
    }
    int postCount(int town,int sector){
        int n=0;
        for(var r:rows)if(r.contains(POST) && r.getInt("siege92")==town && sector==r.getInt(POST))n+=r.getList("people",10).size();
        return n;
    }
    private static CompoundTag postRow(int town,int sector,UUID owner,int id,Vec3 point){
        var r=new CompoundTag();
        r.putUUID("owner",owner);r.putInt("town",GARRISON);r.putInt("siege92",town);
        r.putInt(POST,sector);r.putInt("id",id);at(r,point);
        r.put("people",new ListTag());
        return r;
    }
    // Defence never runs the conquest commander's objectives pass. Carry the destination
    // through the ledger even when a walking guard is unloaded short of its post.
    static void postGoal(CompoundTag row,SiegeSectors district){
        int sector=row.getInt(POST);
        if(district==null || sector<0 || sector>=SiegePosts.FIELD_BASE || sector>=district.zones.size())return;
        if(district.withinWatch(sector,row.getDouble("x"),row.getDouble("z")))return;
        var home=district.zones.get(sector);
        row.putDouble("gx",home.x+.5);row.putDouble("gz",home.z+.5);
    }
    static CompoundTag member(FriendlySoldier s,int index){
        return member(s,index,true);
    }
    private static CompoundTag member(FriendlySoldier s,int index,boolean deployed){
        var tag=s.saveWithoutId(new CompoundTag());
        if(deployed)tag.putInt("poseLod",s.pose());
        tag.putInt("role74",s.roleId());tag.putInt("kit74",s.kit());tag.putInt("index74",index);
        return tag;
    }
    int placePost(ServerLevel l,int town,int sector,UUID owner,Vec3 point,int want,int alive,SiegeRear rear){
        return placePost(l,town,sector,owner,point,want,alive,null,rear);
    }
    private int placePost(ServerLevel l,int town,int sector,UUID owner,Vec3 point,int want,int alive,int[] roster,SiegeRear rear){
        int slots=roster!=null?roster.length:Math.min(Math.min(want,SiegeStrength.SQUAD),SiegeStrength.POST-alive);
        if(slots<=0 || owner==null || point==null || !l.getWorldBorder().isWithinBounds(BlockPos.containing(point)))return 0;
        var district=CampaignCitySiege.sectorsOf(town);
        if(district==null || sector<0 || sector<SiegePosts.FIELD_BASE && sector>=district.zones.size())return 0;
        if(rear==null)rear=SiegeRear.snapshot(l,district,true);
        int x=(int)Math.floor(point.x),z=(int)Math.floor(point.z);
        if(!rear.safe(x,z,SiegeRear.SAFE))return 0;
        for(int i=0;i<slots;i++)if(!rear.safe(x+(i%3-1)*2,z+(i/3)*2,SiegeRear.SAFE))return 0;
        var row=postRow(town,sector,owner,FriendRules.nextSquadId(),point);
        postGoal(row,district);
        var team=row.getList("people",10);
        for(int i=0;i<slots;i++){
            var actor=SoldierContent.FRIENDLY.create(l);
            if(actor==null)break;
            actor.owner=owner;actor.postGroup=SiegePosts.group(town,sector);
            actor.homeTown=town;actor.homeSector=sector;
            actor.setKind(roster!=null?roster[i]:i==0?SoldierKind.LMG:SoldierKind.RIFLE);actor.dress(i,false,false);
            actor.moveTo(point.x,point.y,point.z,0,0);
            var tag=member(actor,i,false);
            tag.putDouble("dx92",(i%3-1)*2);tag.putDouble("dz92",(i/3)*2);
            team.add(tag);
        }
        if(team.isEmpty() || roster!=null && team.size()!=slots)return 0;
        rows.add(row);RegionOrders.remoteDirty(l);return team.size();
    }
    /** Also used on chunk unload. Post entities have shouldBeSaved=false and must never be
     * re-created in the chunk save as well as the ledger. Merge a split squad by member UUID. */
    void parkPost(ServerLevel l,FriendlySoldier s){
        if(s.postGroup==null || s.idle || s.squad<0 || s.owner==null || s.getHealth()<=0 || s.homeTown<0 || s.homeSector<0)return;
        CompoundTag row=null;
        for(var r:rows)if(r.contains(POST) && r.getInt("id")==s.squad){row=r;break;}
        if(row==null){
            row=postRow(s.homeTown,s.homeSector,s.owner,s.squad,s.position());
            postGoal(row,CampaignCitySiege.sectorsOf(s.homeTown));
            if(s.squadData!=null)row.putDouble("pressure",s.squadData.mind.stress.pressure());
            rows.add(row);
        }
        var team=row.getList("people",10);
        for(int i=0;i<team.size();i++)if(team.getCompound(i).hasUUID("UUID")
                && team.getCompound(i).getUUID("UUID").equals(s.getUUID()))return;
        var tag=member(s,s.member);
        tag.putDouble("dx92",s.getX()-row.getDouble("x"));tag.putDouble("dz92",s.getZ()-row.getDouble("z"));
        team.add(tag);
        boolean spent=false;
        for(int i=0;i<team.size();i++)spent|=team.getCompound(i).getBoolean(SquadSmoke.SPENT);
        if(spent)for(int i=0;i<team.size();i++)team.getCompound(i).putBoolean(SquadSmoke.SPENT,true);
        RegionOrders.remoteDirty(l);
    }
    /** Called before the final dimension save and on unexpected entity unload. No chunk copy exists. */
    public void stopping(ServerLevel l){
        for(var s:SiegeInfantry.everyone())if(s.level()==l && s.isAlive())parkEnemy(l,s);
        for(var s:FriendGroup.all(l))if(s.isAlive() && s.postGroup!=null)parkPost(l,s);
        RegionOrders.remoteDirty(l); // include live FOB members even between two ledger ticks
    }
    void parkEnemy(ServerLevel l,SiegeSoldier s){
        if(s.town<0 || (s.town>=64 && s.town!=FIELD) || s.squad<0 || s.getHealth()<=0 || s.isPassenger())return;
        CompoundTag r=null;
        for(var old:rows)if(!old.hasUUID("owner") && old.getInt("town")==s.town && old.getInt("id")==s.squad){r=old;break;}
        if(r==null){
            r=new CompoundTag();at(r,s.position());r.putInt("town",s.town);r.putInt("id",s.squad);
            if(s.corps!=null)r.putInt("order92",s.rosterOrder);
            if(s.town==FIELD)r.putLong("retire92",l.getGameTime()+18000);
            if(s.hasGoal()){r.putDouble("gx",s.goalX());r.putDouble("gz",s.goalZ());}
            var brain=s.group().squad(s);
            if(brain!=null)r.putDouble("pressure",brain.mind.stress.pressure());
            r.put("people",new ListTag());rows.add(r);
        }
        var people=r.getList("people",10);
        for(int n=0;n<people.size();n++){
            var saved=people.getCompound(n);
            if(saved.hasUUID("UUID") && saved.getUUID("UUID").equals(s.getUUID()))return;
        }
        var tag=s.saveWithoutId(new CompoundTag());
        tag.putInt("poseLod",s.pose());
        tag.putInt("role74",s.roleId());tag.putInt("index74",s.member());tag.putInt("kit74",s.kit());
        tag.putDouble("dx92",s.getX()-r.getDouble("x"));tag.putDouble("dz92",s.getZ()-r.getDouble("z"));
        people.add(tag);
        boolean used=false;
        for(int n=0;n<people.size();n++)used|=people.getCompound(n).getBoolean(SquadSmoke.SPENT);
        if(used)for(int n=0;n<people.size();n++)people.getCompound(n).putBoolean(SquadSmoke.SPENT,true);
        RegionOrders.remoteDirty(l);
    }
    public boolean report(Participant unit,CompoundTag row){
        for(var r:rows)if(r.hasUUID("owner") && r.getUUID("owner").equals(unit.owner()) && id(r).equals(unit.key())){
            double hp=0,stress=r.getDouble("pressure");
            for(var member:r.getList("people",10))hp+=((CompoundTag)member).getFloat("Health");
            String state=stress>=65?"压制":stress>=25?"紧张":"平静";
            String action=r.getBoolean("firing75")?"交战":r.contains("gx") &&
                    Math.hypot(r.getDouble("gx")-r.getDouble("x"),r.getDouble("gz")-r.getDouble("z"))>4?"行军":"驻守";
            if(r.contains("carrier76"))action=r.getBoolean("aboard76")?"搭载中":"等待接送";
            row.putString("activity","远距 · "+action+" · "+state);
            row.putString("detail",state+" · "+(int)Math.ceil(hp)+" HP · "+action);
            row.putString("state",row.getString("detail"));
            return true;
        }
        return false;
    }
    // Share only positions seen by a friendly ground observer, never an enemy destination.
    public void witnessed(long now,java.util.function.Predicate<UUID> allowed,java.util.function.BiConsumer<Integer,Vec3> sink){
        if(sightTick<0 || now<sightTick || now-sightTick>=20)return;
        sightings.forEach((owner,seen)->{if(allowed.test(owner))seen.forEach(sink);});
    }
    public void collect(Consumer<Participant> out){
        for(var r:rows)if(!r.contains(POST) && !r.getList("people",10).isEmpty())
            out.accept(new Participant(id(r),r.hasUUID("owner")?r.getUUID("owner"):null,r.getInt("town"),
                Participant.FOOT,r.getDouble("x"),r.getDouble("z"),r.getList("people",10).size(),true,true));
    }
    public static final int FIELD=92000;
    public void ground(Consumer<Participant> sink){
        for(var r:rows)if(!r.getBoolean("aboard76")&&!r.getList("people",10).isEmpty())
            sink.accept(new Participant(id(r),r.hasUUID("owner")?r.getUUID("owner"):null,r.getInt("town"),
                Participant.FOOT,r.getDouble("x"),r.getDouble("z"),r.getList("people",10).size(),true,true));
    }
    public String smoke(ServerLevel l,Participant p){
        for(var r:rows)if(!r.contains(POST)&&id(r).equals(p.key())&&r.hasUUID("owner")&&r.getUUID("owner").equals(p.owner()))
            return SquadSmoke.remote(l,r);
        return RegionSquads.smoke(l,p);
    }
    public boolean field(ServerLevel l,int x,int z,int tx,int tz){
        if(count(null,FIELD)>=48)return false;
        int before=rows.size();
        var point=new Vec3(x+.5,64,z+.5);
        wave(l,FIELD,new Vec3(point.x,RemoteVehicle.surface(l,point),point.z),new Vec3(tx,64,tz),SquadTemplate.common(l.random.nextInt(8)));
        if(rows.size()==before)return false;
        rows.get(before).putLong("retire92",l.getGameTime()+18000);
        return true;
    }
    public int deploy(ServerLevel l,int town,UUID owner,Vec3 from,Vec3 target,int want){
        if(owner==null||from==null||target==null||SoldierContent.FRIENDLY==null||!l.getWorldBorder().isWithinBounds(BlockPos.containing(from)))return 0;
        int n=FriendRules.room(FriendGroup.countOwner(owner)+count(owner,-1),FriendGroup.countAll()+count(null,-1),want);
        int made=0;
        while(made<n && !full()){
            var r=new CompoundTag();r.putUUID("owner",owner);r.putInt("town",-1);r.putInt("siege92",town);
            r.putInt("id",FriendRules.nextSquadId());at(r,from);
            r.putDouble("gx",target.x);r.putDouble("gz",target.z);
            var team=new ListTag();var template=SquadTemplate.landing(false,town,1+(r.getInt("id")&1));
            var roster=template.roster(0);
            for(int i=0;i<Math.min(FriendRules.SQUAD,roster.length)&&made<n;i++){
                var actor=SoldierContent.FRIENDLY.create(l);
                if(actor==null)break;
                actor.owner=owner;actor.setKind(roster[i]);actor.equip(template,i);actor.dress(i,false,false);
                actor.moveTo(from.x,from.y,from.z,0,0);
                var member=actor.saveWithoutId(new CompoundTag());
                member.putInt("role74",roster[i]);member.putInt("index74",i);member.putInt("kit74",actor.kit());
                team.add(member);made++;
            }
            if(team.isEmpty())break;
            r.put("people",team);rows.add(r);
        }
        return made;
    }
    private static boolean near(ServerLevel l,Vec3 p,int range){
        if(FieldSignals.marked(l,p))return true;
        for(var viewer:l.players()){
            if(viewer.isSpectator()||!viewer.isAlive()||com.yourname.radaraddon.vs2.FarCoordEntityGuard.isForgeFakePlayer(viewer))continue;
            Vec3 at=SoldierPlayers.at(l,viewer);if(at==null||Math.hypot(at.x-p.x,at.z-p.z)>=range)continue;
            if((viewer.isPassenger()||CampaignIntel.playerShip(viewer)!=0||viewer.getAbilities().flying||viewer.isFallFlying())
                    && CampaignIntel.airborne(l,viewer))continue;
            if(at.y-p.y<range)return true;
        }
        return false;
    }
    boolean suppress(int town){
        return rows.removeIf(r->!r.hasUUID("owner")&&r.getInt("town")==town);
    }
    /** Use the same squad id across a partial unload. Field groups have no player command slot. */
    public void muster(ServerLevel l,SiegeCity city){
        city.ours.begin();
        city.foe.begin();
        for(var s:FriendGroup.all(l))if(s.isAlive() && !s.idle && s.postGroup!=null && s.homeTown==city.zone
                && s.homeSector>=SiegePosts.FIELD_BASE)city.ours.observe(s.squad,s.getX(),s.getZ());
        for(var s:SiegeInfantry.everyone())if(s.level()==l && s.town==city.zone && s.isAlive())
            city.foe.observe(s.squad,s.getX(),s.getZ());
        for(var r:rows){
            if(r.getList("people",10).isEmpty())continue;
            boolean ally=fieldPost(r) && r.getInt("siege92")==city.zone;
            if(!ally && (r.hasUUID("owner") || r.getInt("town")!=city.zone))continue;
            (ally?city.ours:city.foe).observe(r.getInt("id"),r.getDouble("x"),r.getDouble("z"));
        }
    }

    private static boolean fieldPost(CompoundTag row){
        return row.contains(POST) && row.getInt(POST)>=SiegePosts.FIELD_BASE;
    }

    public boolean reinforce(ServerLevel l,SiegeCity city,boolean ally,Vec3 pad,SquadTemplate template){
        if((ally?city.ours:city.foe).strength>=SiegeCommander.LIMIT)return false;
        if(ally){
            for(int i=0;i<SiegeCommander.LIMIT;i++){
                int sector=SiegePosts.FIELD_BASE+i;
                if(SiegePosts.alive(l,city.zone,sector)==0)
                    return placePost(l,city.zone,sector,SiegePosts.group(city.zone,sector),pad,0,0,
                            SiegeWakeBudget.roster(template,i),null)>0;
            }
            return false;
        }
        int before=rows.size();
        wave(l,city.zone,pad,pad,template);
        if(rows.size()==before)return false;
        RegionOrders.remoteDirty(l);
        return true;
    }

    public void wave(ServerLevel l,int town,Vec3 from,Vec3 goal,SquadTemplate type){
        if(full() || from==null || !l.getWorldBorder().isWithinBounds(BlockPos.containing(from)))return;
        int phase=CampaignNuke.phase(l,town);
        if(phase==1)return;
        int[] roster=type.roster(0);
        boolean urban=town>=0 && town<64;
        if(urban){
            var district=CampaignCitySiege.sectorsOf(town);
            if(district==null)return;
            var rear=SiegeRear.snapshot(l,district,false);
            for(int n=0;n<roster.length;n++)
                if(!rear.safe((int)Math.floor(from.x+lineOffset(n)),(int)Math.floor(from.z+n%3),SiegeRear.MIN))return;
        }
        var r=new CompoundTag();
        int number=SiegeInfantry.nextRemote();r.putInt("order92",type.order);
        r.putInt("town",town);r.putInt("id",number);at(r,from);
        r.putDouble("gx",goal.x);r.putDouble("gz",goal.z);
        var team=new ListTag();
        for(int n=0;n<roster.length;n++){
            var soldier=SoldierContent.SOLDIER.create(l);
            if(soldier==null)return;
            if(phase==2)roster[n]=SoldierKind.friendly(roster[n]);
            soldier.setKind(roster[n]);
            if(phase==0 || type==SquadTemplate.ASH_FOG_WALKER)soldier.equip(type,n);
            soldier.dress(n,false,false);
            soldier.setCustomName(net.minecraft.network.chat.Component.literal(phase==2 && type!=SquadTemplate.ASH_FOG_WALKER
                    ?"防化步兵 · "+SoldierKind.WORDS[roster[n]]:type.title+" · "+type.label(n,roster[n])));
            soldier.moveTo(from.x,from.y,from.z,0,0);
            var member=soldier.saveWithoutId(new CompoundTag());
            if(urban){
                // Use the exact checked cells in the proxy, the capture tally and the handoff.
                member.putDouble("dx92",Math.floor(from.x+lineOffset(n))+.5-from.x);
                member.putDouble("dz92",Math.floor(from.z+n%3)+.5-from.z);
            }
            member.putInt("role74",roster[n]);member.putInt("index74",n);member.putInt("kit74",soldier.kit());team.add(member);
        }
        r.put("people",team);rows.add(r);
    }
    public int corps(int town,int order){
        int sum=0;
        for(var r:rows)if(!r.hasUUID("owner")&&r.getInt("town")==town&&r.getInt("order92")==order)sum+=r.getList("people",10).size();
        return sum;
    }
    public void objectives(ServerLevel l,int town,com.yourname.radaraddon.campaign.siege.SiegeSectors sec,
                           com.yourname.radaraddon.campaign.siege.SiegeCity city){
        for(var r:rows){
            if(city.conquest && (fieldPost(r) && r.getInt("siege92")==town
                    || !r.hasUUID("owner") && r.getInt("town")==town)){
                Vec3 aim=CampaignCitySiege.remoteGoal(town,fieldPost(r),r.getInt("id"),pos(r));
                if(aim!=null){
                    r.remove("radio76");
                    r.putDouble("gx",aim.x);r.putDouble("gz",aim.z);
                }
                continue;
            }
            if(r.contains(POST)||r.contains(LogisticsRosterFoot.LEASE)||r.contains("carrier76")||r.getBoolean("radio76")||r.getList("people",10).isEmpty())continue;
            var p=pos(r);
            int k=sec.at((int)Math.floor(p.x),(int)Math.floor(p.z));
            boolean ours=r.hasUUID("owner");
            if(ours && k<0 && (!r.contains("siege92")||r.getInt("siege92")!=town))continue;
            if(!ours&&r.getInt("town")!=town)continue;
            int best=-1;double score=Double.POSITIVE_INFINITY;
            for(int i=0;i<city.sectors;i++){
                boolean taken=city.cap[i].holder==com.yourname.radaraddon.campaign.siege.SiegeCapture.OURS;
                if(ours==taken)continue;
                var z=sec.zones.get(i);double dist=Math.hypot(p.x-z.x,p.z-z.z);
                if(i==k)dist=0;
                if(!ours&&city.cap[i].status==com.yourname.radaraddon.campaign.siege.SiegeCapture.IDLE)dist+=48;
                if(dist<score){score=dist;best=i;}
            }
            if(best<0)continue;
            var dest=sec.zones.get(best);
            r.putDouble("gx",dest.x+.5);r.putDouble("gz",dest.z+.5);
        }
    }
    public void tally(ServerLevel l,int town,com.yourname.radaraddon.campaign.siege.SiegeSectors sectors,
                      com.yourname.radaraddon.campaign.siege.SiegeTally tally){
        for(var r:rows){
            if(!r.hasUUID("owner") && r.getInt("town")!=town)continue;
            var p=pos(r);
            if(r.getBoolean("aboard76"))continue;
            var people=r.getList("people",10);
            int[] tallySide=r.hasUUID("owner")?tally.players:tally.enemies;
            for(int i=0;i<people.size();i++){
                var member=people.getCompound(i);
                if(member.getLong("BleedUntil")>0)continue;
                int sector=sectors.at((int)Math.floor(p.x+Math.max(-24,Math.min(24,member.getDouble("dx92")))),
                        (int)Math.floor(p.z+Math.max(-24,Math.min(24,member.getDouble("dz92")))));
                if(sector>=0 && sector<tallySide.length)tallySide[sector]++;
            }
        }
    }
    private void transfer(ServerLevel l,List<SoldierMob> units,List<Vec3> observers){
        if(units.isEmpty() || units.size()>16)return;
        for(var m:units)if(m.getPersistentData().getBoolean("ExerciseUnit"))return;
        SoldierMob first=units.get(0);
        boolean own=first instanceof FriendlySoldier;
        var r=new CompoundTag();
        r.putInt("id",first.squad());
        if(own)r.putUUID("owner",((FriendlySoldier)first).owner);
        else if(((SiegeSoldier)first).corps!=null)r.putInt("order92",((SiegeSoldier)first).rosterOrder);
        r.putInt("town",own?-1:((SiegeSoldier)first).town);
        // A chunk unload may already have parked part of this squad. Validate the live remainder first.
        CompoundTag partial=null;
        for(var old:rows)if(id(old).equals(id(r))){
            if(own || first.squad()<0 || old.getInt("town")!=r.getInt("town"))return;
            partial=old;break;
        }
        if(partial==null && full())return;
        at(r,first.position());
        var mind=first.group().squad(first);
        if(mind!=null)r.putDouble("pressure",mind.mind.stress.pressure());
        if(first.hasGoal()){r.putDouble("gx",first.goalX());r.putDouble("gz",first.goalZ());}
        var people=new ListTag();
        for(var m:units){
            if(m.isPassenger() || m.isVehicle() || !m.isAlive() || m.isRemoved() || m.hurtTime>0 || m.tickCount<60
                || m.distanceToSqr(first)>40*40 || m.isLeashed() || m.smoking() || m.smokeReserved || m.grenadeThrowActive() || !m.onGround())return;
            if(city(r)>=0?!SiegeWakeBudget.outside(observers,m.position()):near(l,m.position(),128))return;
            if(m instanceof FriendlySoldier a && (a.busyTransport() || a.idle || a.paratrooper() || a.postGroup!=null
                    || a.logistics!=null && nearFoot(l,a.position())))return;
            if(m instanceof SiegeSoldier e && (e.town!=FIELD && !CampaignCitySiege.running(l,CampaignSavedData.get(l),e.town)))return;
            if(partial!=null){
                if(!(m instanceof SiegeSoldier s) || s.town!=r.getInt("town") || s.squad!=first.squad())return;
                continue;
            }
            var member=m.saveWithoutId(new CompoundTag());
            member.putInt("poseLod",m.pose());
            member.putDouble("dx92",m.getX()-first.getX());member.putDouble("dz92",m.getZ()-first.getZ());
            member.putInt("role74",m.roleId());member.putInt("index74",m.member());member.putInt("kit74",m.kit());
            if(!r.hasUUID("wounded") && m.getHealth()<m.getMaxHealth())r.putUUID("wounded",m.getUUID());
            people.add(member);
        }
        if(partial!=null){
            for(var m:units)parkEnemy(l,(SiegeSoldier)m);
            for(var m:units)m.discard();
            return;
        }
        if (first instanceof FriendlySoldier leader && leader.logistics != null) {
            r.putUUID(LogisticsRosterFoot.LEASE, leader.logistics);
            r.putBoolean(LogisticsRosterFoot.RETURNING, leader.logisticsRecall);
            if (leader.logisticsGoal != null) {
                r.putDouble("gx", leader.logisticsGoal.x);
                r.putDouble("gz", leader.logisticsGoal.z);
            }
        }
        if(r.getInt("town")==FIELD)r.putLong("retire92",l.getGameTime()+18000);
        r.put("people",people);rows.add(r);
        for(var m:units)m.discard();
    }
    private boolean shouldWake(ServerLevel l, CompoundTag row) {
        return row.hasUUID(LogisticsRosterFoot.LEASE) ? nearFoot(l, pos(row)) : near(l, pos(row), 104);
    }

    private static boolean nearFoot(ServerLevel l, Vec3 center) {
        for (var viewer : l.players()) {
            if (viewer.isSpectator() || !viewer.isAlive() || com.yourname.radaraddon.vs2.FarCoordEntityGuard.isForgeFakePlayer(viewer)) continue;
            Vec3 here = SoldierPlayers.at(l, viewer);
            if (here != null && here.distanceToSqr(center) < 128 * 128) return true;
        }
        return false;
    }

    private static List<Vec3> groundObservers(ServerLevel l){
        var observers=new ArrayList<Vec3>();
        for(var p:SoldierPlayers.of(l)){
            if(!p.isAlive() || p.isSpectator())continue;
            Vec3 at=SoldierPlayers.at(l,p);
            if(at==null)continue;
            if((p.isPassenger() || CampaignIntel.playerShip(p)!=0 || p.getAbilities().flying || p.isFallFlying())
                    && CampaignIntel.airborne(l,p))continue;
            observers.add(at);
        }
        return observers;
    }

    // Keep the old turn order for private squads. A blocked entrance must not starve the next team.
    private CompoundTag wakeCandidate(ServerLevel l,List<Vec3> observers){
        if(wakeTick==l.getGameTime())return null;
        retryWake.values().removeIf(t->t<=l.getGameTime());
        int ordinary=-1;
        var alive=new HashMap<Integer,int[]>();
        var budget=new SiegeWakeBudget();
        for(int n=0;n<rows.size();n++){
            int index=(wakeCursor+n)%rows.size();
            var row=rows.get(index);
            int count=row.getList("people",10).size();
            if(count==0 || row.getBoolean("aboard76"))continue;
            int town=city(row);
            if(town<0){
                if(ordinary<0 && shouldWake(l,row))ordinary=index;
                continue;
            }
            if(retryWake.containsKey(id(row)))continue;
            double d=SiegeWakeBudget.distance(observers,pos(row));
            if(d>SiegeWakeBudget.ENTER*SiegeWakeBudget.ENTER)continue;
            var sides=alive.computeIfAbsent(town,k->citySides(l,k));
            int side=row.hasUUID("owner")?1:0;
            budget.consider(index,d,sides[side],sides[1-side],count,
                    CampaignCitySiege.liveLimit(town),CampaignCitySiege.battle(town)!=null);
        }
        int best=budget.selected();
        if(ordinary>=0 && (best<0 || (l.getGameTime()/20&1)==0))best=ordinary;
        if(best<0)return null;
        wakeCursor=best+1;
        wakeTick=l.getGameTime();
        var row=rows.get(best);
        if(city(row)>=0)retryWake.put(id(row),wakeTick+60);
        return row;
    }

    // Same member position as SoldierLodBatch, including old waves without saved offsets.
    private static double lineOffset(int index){
        return ((index+1)/2)*(index%2==0?1.5:-1.5);
    }
    static double memberOffset(CompoundTag tag,boolean x){
        String key=x?"dx92":"dz92";
        int n=tag.getInt("index74");
        double delta=tag.contains(key)?tag.getDouble(key):x?lineOffset(n):n%3;
        return Math.max(-24,Math.min(24,delta));
    }
    // Live members save their pose when parked. For a newly raised virtual squad, vanilla
    // Pos stays at the pad as the ledger marches. Neither case requires a new save flag.
    static boolean deployed(CompoundTag tag,Vec3 center){
        if(tag.contains("poseLod"))return true;
        var start=tag.getList("Pos",Tag.TAG_DOUBLE);
        return start.size()==3 && (Math.abs(start.getDouble(0)-center.x)>.01
                || Math.abs(start.getDouble(2)-center.z)>.01);
    }

    private void wake(ServerLevel l,CompoundTag r){
        var people=r.getList("people",10);
        Vec3 center=pos(r);
        boolean own=r.hasUUID("owner");
        int activeTown=city(r);
        if(activeTown>=0){
            int[] sides=citySides(l,activeTown);
            if(!SiegeWakeBudget.fits(sides[own?1:0],sides[own?0:1],people.size(),
                    CampaignCitySiege.liveLimit(activeTown),CampaignCitySiege.battle(activeTown)!=null))return;
        }
        boolean urban=activeTown>=0;
        var district=urban?CampaignCitySiege.sectorsOf(activeTown):null;
        if(urban && district==null && CampaignSavedData.get(l).enabled)return;
        if(r.contains(POST) && !fieldPost(r) && (district==null || r.getInt(POST)<0 || r.getInt(POST)>=district.zones.size()))return;
        var rear=district!=null?SiegeRear.snapshot(l,district,own):null;
        int cx=(int)Math.floor(center.x),cz=(int)Math.floor(center.z);
        // Do not wake over capacity into permanently idle units.
        if (r.hasUUID(LogisticsRosterFoot.LEASE)) {
            if (FriendGroup.countAll() + people.size() > FriendRules.ALL) return;
        } else if(own && !r.contains(POST) && FriendRules.room(FriendGroup.countOwner(r.getUUID("owner")),
                FriendGroup.countAll(),people.size())<people.size())return;
        int id=r.getInt("id");
        // A late arrival keeps the same squad identity and its shared smoke charge.
        var staged=new ArrayList<SoldierMob>(people.size());
        var reserved=new HashSet<BlockPos>();
        var ground=new SoldierWorld(l);
        int[] floods=new int[1],why=new int[SiegeInfantry.WHY.length];
        for(int step=0;step<people.size();step++){
            int n=own && !urban?people.size()-1-step:step;
            var tag=people.getCompound(n);
            if(!tag.hasUUID("UUID") || l.getEntity(tag.getUUID("UUID"))!=null)return;
            SoldierMob unit=own?SoldierContent.FRIENDLY.create(l):SoldierContent.SOLDIER.create(l);
            if(unit==null)return;
            unit.load(tag);unit.setKind(tag.getInt("role74"));
            boolean safe=false;
            boolean wedge=r.hasUUID(LogisticsRosterFoot.LEASE);
            boolean positioned=urban || !own && tag.contains("dx92") && tag.contains("dz92");
            int ax=positioned?(int)Math.floor(center.x+memberOffset(tag,true)):cx;
            int az=positioned?(int)Math.floor(center.z+memberOffset(tag,false)):cz;
            int sector=district==null?-1:district.at(ax,az);
            // A close encounter must keep the position already shown by the virtual roster.
            // A completely new squad still needs a legal rear entry, even on a retry.
            boolean local=rear!=null && deployed(tag,center) && (sector>=0 || !rear.safe(ax,az,SiegeRear.SAFE));
            int clearance=own || rear==null || rear.playerSafe(ax,az,SiegeRear.SAFE)?SiegeRear.SAFE:SiegeRear.MIN;
            int span=urban?SiegeWakeBudget.SEARCH:49;
            int spread=ax==cx && az==cz?span:2*span;
            int attempts=local?SiegeWakeBudget.LOCAL:spread+(urban && !staged.isEmpty()?SiegeWakeBudget.AROUND:0);
            for(int j=wedge?-1:0;j<attempts;j++){
                int x,z;
                if(j<0){
                    x=cx+SquadLayout.lateral(n);
                    z=cz+SquadLayout.forward(n);
                }else if(local){
                    int q=SiegeWakeBudget.localCell(j);
                    x=ax+q%5-2;z=az+q/5-2;
                }else if(urban && !staged.isEmpty() && j>0 && j<=SiegeWakeBudget.AROUND){
                    BlockPos leader=staged.get(0).blockPosition();
                    int q=SiegeWakeBudget.sample(j-1,true);
                    x=leader.getX()+q%9-4;z=leader.getZ()+q/9-4;
                }else{
                    int attempt=j==0?0:j-(attempts-spread);
                    int side=urban?13:7;
                    int q=urban?SiegeWakeBudget.sample(attempt,false):(attempt*17+24)%49;
                    x=(attempt<span?ax:cx)+(q%side-side/2)*2;
                    z=(attempt<span?az:cz)+(q/side-side/2)*2;
                }
                if(rear!=null && !local && !rear.safe(x,z,clearance))continue;
                if(district!=null && district.at(x,z)!=sector)continue;
                var chunk=l.getChunkSource().getChunkNow(x>>4,z>>4);
                if(chunk==null)continue;
                int y=1+chunk.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x&15,z&15);
                if(urban){
                    int grade=streetGrade(district,x,z,(int)Math.floor(center.y)-1);
                    y=SiegeInfantry.streetFloor(l,ground,activeTown,x,z,grade,y);
                    if(y==Integer.MIN_VALUE || !ground.open(x,y,z))continue;
                }
                var p=new BlockPos(x,y,z);
                if(reserved.contains(p) || !l.isPositionEntityTicking(p) || !l.getWorldBorder().isWithinBounds(p)
                        || wedge && (!chunk.getFluidState(p).isEmpty()||!chunk.getFluidState(p.below()).isEmpty())
                        || !chunk.getBlockState(p.below()).isFaceSturdy(chunk,p.below(),net.minecraft.core.Direction.UP))continue;
                unit.moveTo(x+.5,y,z+.5,unit.getYRot(),0);
                if(!l.noCollision(unit,unit.getBoundingBox()) || !l.getEntities(unit,unit.getBoundingBox()).isEmpty())continue;
                if(urban){
                    if(VS2ReflectionHelper.getShipManagingPos(l,p)!=null)continue;
                    if(staged.isEmpty()){
                        int reachable=SiegeInfantry.reach(ground,l.getGameTime(),p,floods,why);
                        if(reachable<0)return;
                        if(reachable==0)continue;
                    }
                }
                reserved.add(p);safe=true;break;
            }
            if(!safe){
                if(urban)continue;
                return;
            }
            unit.setDeltaMovement(Vec3.ZERO);unit.fallDistance=0;
            if(unit instanceof SiegeSoldier s){
                s.town=r.getInt("town");s.squad=id;
                var defense=CampaignCitySiege.defense(l,s.town);
                s.rosterOrder=r.getInt("order92");
                if(defense!=null)s.corps=defense.owner(s.rosterOrder);
                s.member=tag.getInt("index74");
                s.hasGoal=r.contains("gx");s.goalX=r.getDouble("gx");s.goalZ=r.getDouble("gz");
                if(urban && s.hasGoal){
                    // Keep the first restored member on the order and fan the rest out at arrival, too.
                    double[] off=SoldierSquads.offset(step,people.size());
                    s.goalX+=off[0];s.goalZ+=off[1];
                }
            }else if(unit instanceof FriendlySoldier s){
                s.remoteId=id;
                if (r.hasUUID(LogisticsRosterFoot.LEASE)) logistics.waking(l, r, s);
                if(r.contains(POST)){
                    s.homeTown=r.getInt("siege92");s.homeSector=r.getInt(POST);
                    s.postGroup=SiegePosts.group(s.homeTown,s.homeSector);
                }
                if(r.contains("gx")){s.hasGoal=true;s.goalX=r.getDouble("gx");s.goalZ=r.getDouble("gz");}
            }
            staged.add(unit);
        }
        for(int n=0;n<staged.size();n++){
            var unit=staged.get(n);
            boolean joined=l.addFreshEntity(unit);
            if(!joined || unit instanceof FriendlySoldier guard && guard.idle){
                if(joined)unit.discard();
                if(urban){staged.remove(n--);continue;}
                for(int i=0;i<n;i++)staged.get(i).discard();
                return;
            }
        }
        var arrived=new HashSet<UUID>();
        for(var unit:staged){
            arrived.add(unit.getUUID());
            if(unit instanceof SiegeSoldier e)SiegeInfantry.resume(e);
            var brain=unit.group().squad(unit);
            if(brain!=null)brain.mind.stress.resumeRemote(r.getDouble("pressure"),l.getGameTime());
        }
        handoff(people,arrived);
    }
    static void handoff(ListTag people,Set<UUID> arrived){
        people.removeIf(t->((CompoundTag)t).hasUUID("UUID") && arrived.contains(((CompoundTag)t).getUUID("UUID")));
    }
    private static void hurt(ServerLevel l,CompoundTag r,double hit){
        int lost=RemoteRoster.hurt(r,hit,l.random::nextInt);
        if(lost>0 && r.hasUUID(LogisticsRosterFoot.LEASE) && r.hasUUID("owner"))
            SquadCamp.casualties(l,r.getUUID("owner"),SoldierKind.RIFLE,lost);
        if(r.hasUUID("owner"))for(int n=0;n<lost;n++)CounterRaid.casualty(l,pos(r));
    }
    private final BlastReceipts receipts=new BlastReceipts();
    public boolean nearby(net.minecraft.world.phys.AABB sweep){
        for(var r:rows)if(!r.getBoolean("aboard76") && sweep.contains(pos(r)))return true;
        return false;
    }
    public boolean blast(ServerLevel l,Vec3 center,double radius,UUID event,boolean primary){
        if(center==null || !Double.isFinite(center.lengthSqr()) || !Double.isFinite(radius) || radius<=0)return false;
        if(!receipts.accept(l.getGameTime(),event,center,primary))return false;
        boolean changed=FrontReserve.of(l).blast(center,radius);
        if(changed)CampaignSiegeData.get(l).setDirty();
        for(var r:rows){
            if(r.getBoolean("aboard76"))continue;
            Vec3 anchor=pos(r);
            if(anchor.distanceToSqr(center)>(radius+41)*(radius+41))continue;
            var group=r.getList("people",10);double worst=0;
            for(int i=group.size()-1;i>=0;i--){
                var member=group.getCompound(i);
                int n=member.getInt("index74");
                double dx=member.contains("dx92")?member.getDouble("dx92"):((n+1)/2)*(n%2==0?1.5:-1.5);
                double dz=member.contains("dz92")?member.getDouble("dz92"):n%3;
                Vec3 body=anchor.add(dx,0,dz);
                double loss=FieldDamage.explosion(radius,body.distanceTo(center));
                if(loss<=0)continue;
                worst=Math.max(worst,loss);changed=true;
                double hp=member.getFloat("Health")-loss;
                if(hp>0)member.putFloat("Health",(float)hp);
                else{
                    if(r.hasUUID("owner"))CounterRaid.casualty(l,body);
                    if(r.hasUUID(LogisticsRosterFoot.LEASE) && r.hasUUID("owner"))
                        SquadCamp.casualties(l,r.getUUID("owner"),member.getInt("role74"),1);
                    group.remove(i);
                }
            }
            if(worst>0)r.putDouble("pressure",Math.min(100,r.getDouble("pressure")+1.7*worst));
        }
        return changed;
    }
    private static void release(CompoundTag r){
        if(r.getBoolean("aboard76"))r.putDouble("y",r.getDouble("ground76"));
        for(String key:List.of("carrier76","aboard76","hull76","stamp76","ground76","pickupX76","pickupZ76","until76","dropX76","dropZ76","return76","absent76"))
            r.remove(key);
    }
    public boolean onboard(String key){
        for(var r:rows)if(key.equals(id(r)) && r.contains("carrier76"))return true;
        return false;
    }
    public boolean hasCargo(String key,UUID owner){
        for(var row:rows)if(key.equals(row.getString("carrier76")) && row.hasUUID("owner") && owner.equals(row.getUUID("owner")))return true;
        return false;
    }
    public boolean cancelLift(ServerLevel l,UUID owner,String key){
        boolean changed=false;
        for(var r:rows)if(key.equals(r.getString("carrier76")) && key.startsWith("R")
                && r.hasUUID("owner") && owner.equals(r.getUUID("owner"))){
            release(r);r.putDouble("y",RemoteVehicle.surface(l,pos(r)));changed=true;
        }
        return changed;
    }
    public boolean dismount(UUID owner,Set<String> keys){
        boolean any=false;
        for(var row:rows)if(keys.contains(id(row)) && row.hasUUID("owner") && owner.equals(row.getUUID("owner"))
                && row.getString("carrier76").startsWith("T")){
            release(row);any=true;
        }
        return any;
    }
    // Null delegates to physical boarding. A mixed manifest must never be submitted twice.
    public String transport(net.minecraft.server.level.ServerPlayer p,String key,String op,Set<String> selected,
                            double x,double z,boolean append){
        if(key==null || rows.isEmpty())return null;
        var l=p.serverLevel();
        var cargo=new ArrayList<CompoundTag>();
        var group=new ArrayList<CompoundTag>();
        for(var r:rows){
            if(r.contains(POST) || !r.hasUUID("owner") || !p.getUUID().equals(r.getUUID("owner")))continue;
            if(selected.contains(id(r)))group.add(r);
            if(key.equals(r.getString("carrier76")))cargo.add(r);
        }
        if(group.isEmpty() && cargo.isEmpty())return null;
        if(append)return "§e远距接送请单独下达指令";
        if(!p.isAlive() || p.isSpectator())return "§e当前无法指挥";
        if(op.equals("unload") && (!Double.isFinite(x+z) || Math.hypot(x-p.getX(),z-p.getZ())>8192
                || !l.getWorldBorder().isWithinBounds(BlockPos.containing(x,0,z))))return "§e落点超出范围";
        var v=RemoteVehicle.collect(l,CampaignSavedData.get(l)).get(key);
        if(v==null || !p.getUUID().equals(v.owner))return "§e载具已离线";
        boolean air=v.type==RemoteBattle.LIFT;
        if(!air && v.type!=RemoteBattle.TANK)return "§e请选择运输载具";
        if(!cargo.isEmpty()){
            if(!air || !selected.isEmpty() || !op.equals("unload"))return "§e请先单独指定卸载位置";
            for(var r:cargo)if(!v.matches(r))return "§e载具已经变化";
            if(cargo.stream().allMatch(r->r.getBoolean("aboard76"))){
                String reply=v.move(p,x,z);
                if(!reply.startsWith("§a"))return reply;
                for(var r:cargo)r.putBoolean("return76",true);
            }
            for(var r:cargo){
                r.putDouble("dropX76",x);r.putDouble("dropZ76",z);
                r.putLong("until76",l.getGameTime()+12000);
            }
            return "§a已指定远距卸载点";
        }
        if(group.size()!=selected.size())return "§e请将远距和实体步兵分开下令";
        if(group.isEmpty())return null;
        int count=0;
        Vec3 center=pos(group.get(0));
        for(var r:group){
            if(r.contains("carrier76"))return "§e班组正在接送";
            if(pos(r).distanceToSqr(center)>24*24)return "§e请先让步兵在 24 格内集结";
            count+=r.getList("people",10).size();
        }
        if(count<1 || count>(air?6:5))return "§e运输机最多 6 人，远距车辆一次搭载 5 人";
        if(air){
            if(AirTaxi.extending(v.flight))return "§e运输机正在接送";
            String reply=v.move(p,center.x,center.z);
            if(!reply.startsWith("§a"))return reply;
        }else if(Math.hypot(v.pos.x-center.x,v.pos.z-center.z)>32)return "§e地面载具请先靠近到 32 格内";
        for(var r:group){
            r.putString("carrier76",key);r.putLong("stamp76",v.stamp());r.putLong("hull76",v.hull);
            r.putDouble("pickupX76",center.x);r.putDouble("pickupZ76",center.z);
            r.putDouble("ground76",pos(r).y);r.putLong("until76",l.getGameTime()+12000);
            r.remove("gx");r.remove("gz");r.remove("radio76");r.putBoolean("firing75",false);
            if(air && op.equals("unload")){r.putDouble("dropX76",x);r.putDouble("dropZ76",z);}
            if(!air){r.putBoolean("aboard76",true);at(r,v.pos);}
        }
        return air?"§a运输直升机已前往接人":"§a远距班组已乘车";
    }
    private void localPickup(ServerLevel l,RemoteVehicle v,CompoundTag first){
        Set<UUID> people=new LinkedHashSet<>();
        Vec3 drop=first.contains("dropX76")?new Vec3(first.getDouble("dropX76"),0,first.getDouble("dropZ76")):null;
        for(var row:rows)if(v.matches(row) && !row.getBoolean("aboard76")){
            var tags=row.getList("people",10);
            var ids=new HashSet<UUID>();
            for(int j=0;j<tags.size();j++)if(tags.getCompound(j).hasUUID("UUID"))ids.add(tags.getCompound(j).getUUID("UUID"));
            release(row);
            wake(l,row);
            // Partial materialization leaves unsummoned members in the ledger, never on the manifest.
            for(int j=0;j<tags.size();j++)if(tags.getCompound(j).hasUUID("UUID"))ids.remove(tags.getCompound(j).getUUID("UUID"));
            people.addAll(ids);
        }
        if(!AirTaxi.resume(l,v.flight,people,drop)){
            var owner=l.getServer().getPlayerList().getPlayer(v.owner);
            if(owner!=null)owner.sendSystemMessage(net.minecraft.network.chat.Component.literal("§e接人点已进入实体范围，未能接续，请重新下达登机指令"));
        }
    }
    private void transportTick(ServerLevel l,Map<String,RemoteVehicle> vehicles){
        long now=l.getGameTime();
        var moved=new HashSet<String>();
        // Test every pickup before moving any of its groups across the boarding boundary.
        for(var r:rows)if(r.contains("carrier76") && !r.getBoolean("aboard76") && near(l,pos(r),104)){
            var vehicle=vehicles.get(r.getString("carrier76"));
            if(vehicle!=null && vehicle.matches(r) && now<r.getLong("until76"))localPickup(l,vehicle,r);
        }
        for(var r:rows){
            if(!r.contains("carrier76"))continue;
            var v=vehicles.get(r.getString("carrier76"));
            if(now>=r.getLong("until76") || v!=null && !v.matches(r)){release(r);continue;}
            if(v==null){
                int absent=r.getInt("absent76")+1;
                if(absent>10)release(r);else r.putInt("absent76",absent);
                continue;
            }
            r.remove("absent76");
            if(!r.getBoolean("aboard76")){
                if(Math.hypot(v.pos.x-r.getDouble("pickupX76"),v.pos.z-r.getDouble("pickupZ76"))>36)continue;
                r.putBoolean("aboard76",true);
            }
            at(r,v.pos);
            if(r.contains("dropX76")){
                double x=r.getDouble("dropX76"),z=r.getDouble("dropZ76");
                if(Math.hypot(v.pos.x-x,v.pos.z-z)<=28){
                    at(r,new Vec3(x,r.getDouble("ground76"),z));release(r);r.putDouble("y",RemoteVehicle.surface(l,pos(r)));continue;
                }
                if(!r.getBoolean("return76") && moved.add(v.key)){
                    var p=l.getServer().getPlayerList().getPlayer(v.owner);
                    if(p!=null && p.serverLevel()==l && v.move(p,x,z).startsWith("§a"))
                        for(var group:rows)if(v.matches(group))group.putBoolean("return76",true);
                }
            }
        }
    }
    private RemoteBattle sample(CompoundTag row,long now){
        var people=row.getList("people",10);
        int[] roles=new int[people.size()],kits=new int[people.size()];
        for(int j=0;j<people.size();j++){
            var member=people.getCompound(j);
            roles[j]=member.getInt("role74");kits[j]=member.getInt("kit74");
        }
        Vec3 p=pos(row);
        return new RemoteBattle(id(row),row.hasUUID("owner")?row.getUUID("owner"):null,RemoteBattle.FOOT,
                false,p.x,p.y,p.z,true,row.getDouble("pressure"),roles,kits).magazines(i->{
                    var m=people.getCompound(i);
                    if(kits[i]==4){
                        if(!m.contains("AtSetup92"))m.putLong("AtSetup92",now+40);
                        if(now<m.getLong("AtSetup92")){row.putBoolean("mounting92",true);return false;}
                    }
                    return now>=m.getLong("AtReady92");
                },i->{
                    var m=people.getCompound(i);
                    m.putLong("AtReady92",now+SoldierRocket.reload(kits[i]));
                    if(kits[i]==4)m.putLong("KitSwap",now);
                });
    }
    private void advance(ServerLevel l,CompoundTag r,RemoteBattle frame){
        Vec3 p=pos(r);
        var goal=r.contains(POST) || (!r.hasUUID("owner") && CampaignCitySiege.battle(r.getInt("town"))!=null) || r.getBoolean(LogisticsRosterFoot.RETURNING)?null:RegionOrders.location(l,id(r),p.y);
        if(goal!=null){
            r.putDouble("gx",goal.x);r.putDouble("gz",goal.z);r.putBoolean("radio76",true);
        }else if(r.getBoolean("radio76")){
            r.remove("gx");r.remove("gz");r.remove("radio76");
        }
        r.putBoolean("firing75",frame.fired);
        r.putDouble("pressure",RemoteBattle.stress(frame.pressure,frame.loss));
        if(frame.loss>0)hurt(l,r,frame.loss);
        boolean split=r.contains(POST) && syncPostSmoke(l,r);
        if(!split && (!r.hasUUID("owner") || r.contains(POST)) && frame.loss>0 && r.getDouble("pressure")>30)
            SquadSmoke.remote(l,r);
        boolean mounting=r.getBoolean("mounting92");
        r.remove("mounting92");
        if(!split && SiegeWakeBudget.march(frame.fired,mounting,goal!=null && city(r)<0))walk(l,r,p);
    }

    static int streetGrade(com.yourname.radaraddon.campaign.siege.SiegeSectors sec,int x,int z,int fallback){
        if(sec==null)return fallback;
        int at=sec.at(x,z);
        if(at>=0)return sec.zones.get(at).level;
        // A march usually lies between circles. The nearest base or street supplies its road grade.
        double nearest=Double.POSITIVE_INFINITY;
        int grade=fallback;
        for(var zone:sec.zones){
            double dist=Math.hypot(zone.x-x,zone.z-z);
            if(dist<nearest){nearest=dist;grade=zone.level;}
        }
        if(sec.layout!=null){
            var blue=sec.layout.friendly;
            var red=sec.layout.enemy;
            double dist=Math.hypot(blue.x-x,blue.z-z);
            if(dist<nearest){nearest=dist;grade=blue.level;}
            if(Math.hypot(red.x-x,red.z-z)<nearest)grade=red.level;
        }
        return grade;
    }

    private static double footHeight(ServerLevel l,CompoundTag row,Vec3 p,RemoteSight sight){
        int town=city(row);
        if(town<0)return sight==null?RemoteVehicle.surface(l,p):sight.surface(p);
        int x=(int)Math.floor(p.x),z=(int)Math.floor(p.z);
        int grade=streetGrade(CampaignCitySiege.sectorsOf(town),x,z,(int)Math.floor(p.y)-1);
        var chunk=l.getChunkSource().getChunkNow(x>>4,z>>4);
        if(chunk!=null){
            int top=chunk.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x&15,z&15)+1;
            int feet=SiegeInfantry.streetFloor(l,new SoldierWorld(l),town,x,z,grade,top);
            if(feet!=Integer.MIN_VALUE)return feet;
        }
        return CampaignCitySiege.infantryStreet(l,town,x,z,grade)+1;
    }

    static Vec3 marchStep(CompoundTag r,Vec3 p){
        if(r.contains("carrier76") || !r.contains("gx") || r.getList("people",10).isEmpty())return null;
        Vec3 delta=new Vec3(r.getDouble("gx")-p.x,0,r.getDouble("gz")-p.z);
        if(delta.lengthSqr()>1)for(var member:r.getList("people",10))((CompoundTag)member).remove("AtSetup92");
        return p.add(delta.normalize().scale(Math.min(3,delta.length())));
    }
    private static void walk(ServerLevel l, CompoundTag r, Vec3 p) {
        Vec3 next=marchStep(r,p);
        if(next!=null && l.getWorldBorder().isWithinBounds(BlockPos.containing(next)))
            at(r,new Vec3(next.x,footHeight(l,r,next,null),next.z));
    }
    /** During a partial wake only the live group can initiate smoke. A spent charge affects both halves. */
    private static boolean syncPostSmoke(ServerLevel l,CompoundTag r){
        var group=FriendGroup.of(l,SiegePosts.group(r.getInt("siege92"),r.getInt(POST)));
        if(group.isEmpty())return false;
        var team=r.getList("people",10);
        boolean split=false,spent=false;
        for(var s:group)if(s.squad==r.getInt("id")){split=true;spent|=s.smokeSpent;}
        if(!split)return false;
        for(int i=0;i<team.size();i++)spent|=team.getCompound(i).getBoolean(SquadSmoke.SPENT);
        if(spent){
            for(int i=0;i<team.size();i++)team.getCompound(i).putBoolean(SquadSmoke.SPENT,true);
            for(var s:group)if(s.squad==r.getInt("id")){
                s.smokeSpent=true;
                if(s.squadData!=null)s.squadData.smokeSpent=true;
            }
        }
        return true;
    }
    private final Map<String,String> reports=new HashMap<>();
    public void vehicleReport(String key,CompoundTag row){
        var state=reports.get(key);
        if(state!=null){
            row.putString("state",state+" · "+row.getString("state"));
            row.putString("activity",state);
        }
    }
    private void encounter(ServerLevel l,CampaignSavedData campaign,Map<String,RemoteVehicle> vehicles,List<Vec3> observers){
        var sight=new RemoteSight(l);
        var foot=new LinkedHashMap<String,CompoundTag>();
        var frames=new ArrayList<RemoteBattle>();
        var next=wakeCandidate(l,observers);
        for(var r:rows){
            if(r.getList("people",10).isEmpty() || r.getBoolean("aboard76"))continue;
            if(r.contains(POST)){
                int town=r.getInt("siege92");
                if(!CampaignCitySiege.running(l,campaign,town)){r.remove("people");continue;}
                if(CampaignCitySiege.sectorsOf(town)==null)continue;
                syncPostSmoke(l,r);
            }
            if(!r.hasUUID("owner") && (r.getInt("town")==FIELD?
                    l.getGameTime()>r.getLong("retire92")&&!r.getBoolean("firing75")&&!near(l,pos(r),128):
                    !CampaignCitySiege.running(l,campaign,r.getInt("town")))){
                r.remove("people");continue;
            }
            if(r==next){
                if(r.contains("carrier76"))release(r);
                wake(l,r);
                if(r.getList("people",10).isEmpty())continue;
            }
            r.putDouble("y",footHeight(l,r,pos(r),sight));
            if(foot.putIfAbsent(id(r),r)==null)frames.add(sample(r,l.getGameTime()));
        }
        for(var v:vehicles.values())if(v.hull==0 || !near(l,v.pos,104)){
            var frame=v.sample(l.getGameTime());
            var order=frame.owner==null?null:RegionOrders.location(l,v.key,v.pos.y);
            if(order!=null)frame.objective(order.x,order.z);
            frames.add(frame);
        }
        int firstPost=frames.size();
        var posts=FrontReserve.of(l);
        posts.sample(frames);
        for(var f:frames)if(f.owner!=null)f.focus=RegionOrders.focusId(l,f.key);
        RemoteBattle.resolve(frames,(observer,enemy)->{
            var seen=sightings.computeIfAbsent(observer.owner,ignored->new LinkedHashMap<>());
            if(seen.size()>=64)return;
            int key=enemy.contact();
            seen.computeIfAbsent(key,ignored->new Vec3(enemy.x,enemy.y,enemy.z));
        },sight::blocked);
        posts.apply(frames,firstPost);
        for(int i=0;i<firstPost;i++){
            var f=frames.get(i);
            if(f.type==RemoteBattle.FOOT)advance(l,foot.get(f.key),f);
            else{
                var v=vehicles.get(f.key);
                v.apply(l,campaign,f);
                if(f.owner!=null){
                    String state=f.fired?"交战":f.loss>0?"受击":f.seen>=0?"发现敌军":"机动";
                    reports.put(f.key,"远距 · "+state);
                }
            }
        }
    }
    public boolean tick(ServerLevel l,boolean enabled){
        sightings.clear();reports.clear();sightTick=-1;
        boolean empty = SoldierPlayers.of(l).isEmpty();
        if (empty && rows.stream().noneMatch(row -> row.hasUUID(LogisticsRosterFoot.LEASE))) return false;
        var campaign=CampaignSavedData.get(l);
        if(campaign.paused)return false;
        // The radio coordination toggle controls orders, not the existence of deployed soldiers.
        if(!empty && !enabled)for(var r:rows)if(r.contains("carrier76"))release(r);
        if(empty || !campaign.enabled){
            // Disabling coordination must not strand a previously parked group.
            boolean changed=false;
            if(!empty)for(var r:rows)if(r.contains("carrier76")){release(r);changed=true;}
            var next=empty?null:wakeCandidate(l,groundObservers(l));
            for(var r:rows){
                if (r.hasUUID(LogisticsRosterFoot.LEASE) && !r.contains("carrier76")) {
                    walk(l,r,pos(r));
                    r.remove("firing75");
                    changed=true;
                }
                if(r!=next)continue;
                int n=r.getList("people",10).size();
                wake(l,r);
                changed|=r.getList("people",10).size()!=n;
            }
            rows.removeIf(r->r.getList("people",10).isEmpty());
            return changed;
        }
        // Imported saves can contain virtual defenders from before the two-stage rules.
        boolean filtered=false;
        if(!campaign.ruins.isEmpty())for(var r:rows){
            if(r.hasUUID("owner"))continue;
            int phase=CampaignNuke.phase(l,r.getInt("town"));
            if(phase==1){r.remove("people");filtered=true;}
            if(phase==2)filtered|=r.getList("people",10).removeIf(t->{
                CompoundTag member=(CompoundTag)t;
                int role=member.getInt("role74");
                return role!=SoldierKind.friendly(role)||member.getInt("kit74")!=0;
            });
        }
        if(filtered)rows.removeIf(r->r.getList("people",10).isEmpty());
        var observers=groundObservers(l);
        Map<String,List<SoldierMob>> candidates=new LinkedHashMap<>();
        var lines=new LinkedHashMap<Integer,List<FriendlySoldier>>();
        for(var s:FriendGroup.all(l)){
            if(s.postGroup!=null && s.homeSector>=SiegePosts.FIELD_BASE && s.isAlive()){
                lines.computeIfAbsent(s.squad,k->new ArrayList<>()).add(s);
                continue;
            }
            if(s.owner==null || s.squadData==null)continue;
            if(s.postGroup==null)candidates.computeIfAbsent("F"+s.squad,k->new ArrayList<>()).add(s);
            else if(s.isAlive() && !s.idle && s.tickCount>=60 && !s.isPassenger() && !s.smoking() && !s.smokeReserved
                    && !s.grenadeThrowActive() && !near(l,s.position(),128)){
                parkPost(l,s);s.discard();
            }
        }
        // Park a complete field squad or none of it. Keep private orders and stationary posts independent.
        for(var line:lines.values()){
            if(line.stream().anyMatch(s->s.owner==null || s.squadData==null || s.homeTown<0 || s.squad<0
                    || s.idle || s.isRemoved() || s.tickCount<60 || s.hurtTime>0 || s.isPassenger() || s.isVehicle()
                    || s.smoking() || s.smokeReserved || s.grenadeThrowActive()
                    || !SiegeWakeBudget.outside(observers,s.position())))continue;
            for(var s:line)parkPost(l,s);
            for(var s:line)s.discard();
        }
        for(var s:SiegeInfantry.everyone())if(s.level()==l && s.town>=0 && (s.town<64||s.town==FIELD))
            candidates.computeIfAbsent("S"+s.squad,k->new ArrayList<>()).add(s);
        int before=rows.size();
        for(var group:candidates.values())if(rows.size()<before+2)transfer(l,group,observers);
        sightTick=l.getGameTime();
        var vehicles=RemoteVehicle.collect(l,campaign);
        if(enabled)transportTick(l,vehicles);
        encounter(l,campaign,vehicles,observers);
        var riders=new HashMap<String,Integer>();
        for(var r:rows)if(r.contains("carrier76")){
            String key=r.getString("carrier76");
            if(r.getBoolean("aboard76"))riders.merge(key,r.getList("people",10).size(),Integer::sum);
            else reports.put(key,"远距 · 接人");
        }
        riders.forEach((key,count)->reports.put(key,"远距 · 搭载 "+count+" 人"));
        rows.removeIf(r->r.getList("people",10).isEmpty());
        return filtered || before!=0 || !rows.isEmpty();
    }
}
