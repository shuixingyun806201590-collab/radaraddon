import com.yourname.radaraddon.ai.ground.ifv.*;
import com.yourname.radaraddon.ai.ship.core.ShipCores;
import com.yourname.radaraddon.campaign.soldier.*;
import com.yourname.radaraddon.compat.taov.TaovAllyIff;
import java.util.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

/** Runs the production target policy and built-in feed; MC Vec3/AABB/EntityTypeTest are real.
 * Server/entity/ownership boundaries are controlled state fakes; this is not a running game.
 */
public final class InfantryChecks {
    static int checks, serial;
    static final long SELF=9000;
    static final Vec3 CENTER=new Vec3(0,1,0), MUZZLE=new Vec3(0,1,0), END=new Vec3(100,1,0);
    static final GroundIfvTarget[] OUT=new GroundIfvTarget[32];
    static MinecraftServer server; static ServerLevel world,other;
    static void check(boolean yes,String text){checks++;if(!yes)throw new AssertionError(text);}
    static UUID id(){return new UUID(31,++serial);}
    static void reset(){GroundIfvTargets.clearAll();com.yourname.radaraddon.IffRegistry.FRIENDS.clear();TaovAllyIff.SHIPS.clear();TaovAllyIff.PLAYERS.clear();ShipCores.OWNERS.clear();
        server=new MinecraftServer();world=new ServerLevel("world",server);other=new ServerLevel("other",server);}
    static ServerPlayer player(double x,double z){ServerPlayer p=new ServerPlayer(world,id());p.pos=new Vec3(x,0,z);world.add(p);return p;}
    static FriendlySoldier friendly(ServerPlayer owner,double x,double z){FriendlySoldier s=new FriendlySoldier(world,id(),owner==null?null:owner.getUUID());
        s.pos=new Vec3(x,0,z);world.entities.put(s.getUUID(),s);return s;}
    static SoldierMob campaign(double x,double z){SoldierMob s=new SoldierMob(world,id());s.pos=new Vec3(x,0,z);world.entities.put(s.getUUID(),s);return s;}
    static void bucket(UUID uuid){world.time=Math.floorMod(uuid.hashCode()-(int)SELF,8)*4L;}
    static GroundIfvTarget nativeTarget(UUID uuid){bucket(uuid);GroundIfvTargets.gather(world,SELF,CENTER,220,OUT);
        for(GroundIfvTarget t:OUT)if(t!=null&&uuid.equals(t.entityUuid())&&t.key().startsWith("infantry:"))return t;return null;}
    static GroundIfvTarget fresh(GroundIfvTarget t){return GroundIfvTargets.refresh(world,SELF,CENTER,220,t);}
    static boolean lane(){return GroundIfvTargets.friendlyInLine(world,SELF,MUZZLE,END,null);}
    static class Provider implements GroundIfvTargetProvider {
        final Map<String,GroundIfvTargetRef> refs=new LinkedHashMap<>();
        public String id(){return "test:native-duplicate";}
        public int collect(ServerLevel l,Vec3 c,double r,GroundIfvTargetRef[] out){int i=0;for(GroundIfvTargetRef ref:refs.values())out[i++]=ref;return i;}
        public GroundIfvTargetRef resolve(ServerLevel l,String key){return refs.get(key);}
    }
    static final class Armor extends Provider {
        UUID commander;
        String key = "unit1";
        public String id(){return "radaraddon:armor_support";}
        public UUID ownerOfShip(ServerLevel l,long id){return id==SELF ? commander : null;}
        public long[] campaignHulls(ServerLevel l){return new long[]{72};}
        public String campaignKey(ServerLevel l,long id){return id==72 ? key : null;}
    }
    static void supportChecks() {
        reset();
        ServerPlayer commander=player(180,20), otherPlayer=player(100,18);
        Armor armor=new Armor();
        armor.commander=commander.getUUID();
        check(GroundIfvTargets.register(world,armor),"support bridge");
        FriendlySoldier own=friendly(commander,45,0), ally=friendly(otherPlayer,50,0);
        SoldierMob enemy=campaign(90,0);
        check(nativeTarget(own.getUUID())==null && nativeTarget(ally.getUUID())==null && lane(),"protect both players' infantry");
        check(nativeTarget(enemy.getUUID())!=null,"support sees opposing soldiers");
        world.hulls.put(72L,new com.yourname.radaraddon.vs2.VsPhysics.Hull(80,1,22));
        GroundIfvTargets.gatherNearest(world,SELF,CENTER,220,OUT);
        GroundIfvTarget hull=null;
        for(GroundIfvTarget target:OUT) if(target!=null) {
            check(target.shipId()==72 || enemy.getUUID().equals(target.entityUuid()),"no player target");
            if(target.shipId()==72) hull=target;
        }
        check(hull!=null && fresh(hull)!=null,"confirmed campaign hull");
        armor.key="unit2";
        check(fresh(hull)==null,"reused ship id cannot inherit target");
        armor.key="unit1";
        TaovAllyIff.SHIPS.add(72L);
        check(fresh(hull)==null,"IFF veto on recheck");
        TaovAllyIff.SHIPS.clear();
        armor.commander=null;
        check(fresh(hull)==null,"withdrawn support order");
    }
    public static void main(String[] args){
        supportChecks();
        reset();ServerPlayer owner=player(180,20);FriendlySoldier soldier=friendly(owner,60,0);
        GroundIfvTarget target=nativeTarget(soldier.getUUID());check(target!=null,"native FriendlySoldier is acquired with no external registration");
        check(target.key().equals("infantry:"+soldier.getUUID())&&!target.fromProvider(),"native infantry has stable distinct UUID namespace");
        check(target.owner().equals(owner.getUUID())&&target.shipId()==0,"actual FriendlySoldier.owner identity is retained");
        check(fresh(target)!=null,"native refresh resolves real loaded UUID");
        soldier.velocity=new Vec3(.1,0,.2);check(fresh(target).velocity().equals(new Vec3(2,0,4)),"native velocity is metres per second");
        check(!lane(),"hostile player's infantry is not mislabeled as IFV friendly by class name");
        owner.gameMode.mode=GameType.CREATIVE;
        check(fresh(target)!=null&&!lane(),"creative owner retains hostile native infantry contact and does not shield firing corridor");
        check(nativeTarget(soldier.getUUID())!=null,"creative-owned native infantry can be acquired without survival player");
        for(GameType mode:new GameType[]{GameType.SPECTATOR,GameType.ADVENTURE}){
            owner.gameMode.mode=mode;check(fresh(target)==null,"owner "+mode+" revokes existing native target");check(lane(),"owner "+mode+" infantry blocks firing path");}
        owner.gameMode.mode=GameType.SURVIVAL;owner.alive=false;check(fresh(target)==null&&lane(),"owner death revokes and protects");owner.alive=true;
        world.remove(owner);check(fresh(target)==null&&lane(),"owner logout revokes and protects");world.add(owner);
        owner.world=other;check(fresh(target)==null&&lane(),"owner dimension change revokes and protects");owner.world=world;
        TaovAllyIff.PLAYERS.add(owner.getUUID());check(fresh(target)==null&&lane(),"TAOV friendly player relation protects infantry");TaovAllyIff.PLAYERS.clear();
        ShipCores.OWNERS.put(SELF,owner.getUUID());check(fresh(target)==null&&lane(),"own IFV does not attack its owner's infantry");
        ServerPlayer ally=player(180,30);ShipCores.OWNERS.put(SELF,ally.getUUID());owner.team=ally.team="blue";
        check(fresh(target)==null&&lane(),"allied player team protects infantry");owner.team=ally.team="";ShipCores.OWNERS.clear();
        soldier.ownerId=ally.getUUID();check(fresh(target)==null,"native owner replacement invalidates old contact immediately");
        GroundIfvTarget newOwner=nativeTarget(soldier.getUUID());check(newOwner!=null&&newOwner.owner().equals(ally.getUUID()),"replacement owner can be reacquired");
        soldier.ownerId=null;check(fresh(newOwner)==null&&lane(),"ownerless native soldier never becomes a target");soldier.ownerId=owner.getUUID();
        soldier.alive=false;check(nativeTarget(soldier.getUUID())==null&&!lane(),"dead soldier not targeted or protected as a live body");soldier.alive=true;
        soldier.removed=true;check(nativeTarget(soldier.getUUID())==null&&!lane(),"removed soldier excluded");soldier.removed=false;
        world.entities.remove(soldier.getUUID());check(fresh(target)==null,"entity unload immediately revokes");world.entities.put(soldier.getUUID(),soldier);
        world.loaded=false;check(fresh(target)==null,"unloaded target terrain rejected without force load");world.loaded=true;
        soldier.carried=new Object();check(nativeTarget(soldier.getUUID())==null&&lane(),"carried unconverted body not targeted and corridor stays protected");soldier.carried=null;
        soldier.pos=new Vec3(221,0,0);check(nativeTarget(soldier.getUUID())==null,"native out of range excluded");
        soldier.pos=new Vec3(28_000_000,0,0);check(nativeTarget(soldier.getUUID())==null,"shipyard coordinates excluded");
        LivingEntity pet=new LivingEntity(world,id());pet.pos=new Vec3(20,0,0);world.entities.put(pet.getUUID(),pet);
        GroundIfvTargets.gather(world,SELF,CENTER,220,OUT);check(Arrays.stream(OUT).noneMatch(t->t!=null&&pet.getUUID().equals(t.entityUuid())),"unregistered generic pet/crew is not native infantry");

        reset();SoldierMob camp=campaign(50,0);check(nativeTarget(camp.getUUID())==null,"unowned hostile IFV does not target campaign ENEMY infantry");
        check(lane(),"campaign ENEMY infantry protects hostile IFV firing corridor");
        ServerPlayer own=player(180,20);ShipCores.OWNERS.put(SELF,own.getUUID());GroundIfvTarget campTarget=nativeTarget(camp.getUUID());
        check(campTarget!=null&&campTarget.owner()==null,"player-owned IFV may target campaign infantry without inventing a player owner");
        check(fresh(campTarget)!=null&&!lane(),"campaign infantry remains valid for player-side IFV");
        own.gameMode.mode=GameType.CREATIVE;check(fresh(campTarget)!=null&&!lane(),"creative owner keeps player-owned IFV combat against hostile campaign infantry");
        for(GameType mode:new GameType[]{GameType.SPECTATOR,GameType.ADVENTURE}){
            own.gameMode.mode=mode;check(fresh(campTarget)==null&&lane(),"source owner "+mode+" keeps prior campaign infantry exemption");}
        own.gameMode.mode=GameType.SURVIVAL;
        world.remove(own);check(fresh(campTarget)==null&&lane(),"source owner offline ceases native combat");world.add(own);
        own.team=camp.team="blue";check(fresh(campTarget)==null&&lane(),"explicit source owner and native campaign entity team protects");own.team=camp.team="";
        camp.pos=new Vec3(50,0,5);ShipCores.OWNERS.clear();check(!lane(),"off-corridor campaign ally does not globally block firing");
        camp.pos=new Vec3(50,1,3.5);Vec3[] curve={MUZZLE,new Vec3(50,2,3.5),END};
        check(!lane()&&GroundIfvTargets.friendlyInPath(world,SELF,curve,null),"actual curved path protects native ally missed by barrel chord");

        reset();owner=player(180,20);List<FriendlySoldier> group=new ArrayList<>();for(int i=0;i<32;i++)group.add(friendly(owner,20+i,0));
        check(!lane(),"normal 32 hostile native infantry do not saturate external-provider safety buffer");
        Set<UUID> detected=new HashSet<>();for(int turn=0;turn<8;turn++){world.time=turn*4L;GroundIfvTargets.gather(world,SELF,CENTER,220,OUT);
            for(GroundIfvTarget t:OUT)if(t!=null&&t.key().startsWith("infantry:"))detected.add(t.entityUuid());}
        check(detected.size()==32,"eight sensing buckets cover every normal native infantry identity");
        check(world.maxResultsRequested<=129,"native query result cap is explicit");
        check(world.spatialQueries>0,"native acquisition actually uses spatial entity query");
        for(int i=0;i<4;i++)check(GroundIfvTargets.register(world,new TargetPolicyCheck.Provider("test:slot"+i)),"native feed leaves external provider slot "+i+" available");
        check(!lane(),"four external adapters do not disable normal native infantry fire");
        owner.gameMode.mode=GameType.CREATIVE;check(!lane(),"normal hostile native infantry are not protected by creative owner");
        TaovAllyIff.PLAYERS.add(owner.getUUID());check(lane(),"normal native infantry with truly allied creative owner are protected");TaovAllyIff.PLAYERS.clear();

        reset();owner=player(180,20);for(int i=0;i<128;i++)friendly(owner,10+i*.5,0);check(!lane(),"128 hostile native bodies fit native safety query without provider overflow");
        friendly(owner,90,0);check(lane(),"129 matching corridor bodies conservatively withhold rather than omit protected body");
        for(net.minecraft.world.entity.Entity entity:world.entities.values())if(entity instanceof SoldierMob)entity.pos=new Vec3(50,0,10);
        check(!lane(),"dense infantry outside tight trajectory extent does not globally disable cannon");

        reset();owner=player(180,20);soldier=friendly(owner,60,0);Provider provider=new Provider();
        provider.refs.put("same",GroundIfvTargetRef.entity("same",owner.getUUID(),soldier.getUUID()));GroundIfvTargets.register(world,provider);
        target=nativeTarget(soldier.getUUID());check(target!=null,"native infantry remains connected when extension also supplies it");
        UUID duplicateId=soldier.getUUID();long duplicates=Arrays.stream(OUT).filter(t->t!=null&&duplicateId.equals(t.entityUuid())).count();check(duplicates==1,"native and provider descriptions of one entity coalesce");
        check(!lane(),"correct duplicate provider identity does not block native hostile target");
        ally=player(180,30);provider.refs.put("same",GroundIfvTargetRef.entity("same",ally.getUUID(),soldier.getUUID()));
        owner.gameMode.mode=GameType.CREATIVE;GroundIfvTarget actual=nativeTarget(soldier.getUUID());
        check(actual!=null&&actual.owner().equals(owner.getUUID()),"native creative owner is retained despite extension trying to relabel soldier to another owner");
        check(lane(),"incorrect provider ownership is conservative on native firing corridor");
        owner.gameMode.mode=GameType.SURVIVAL;GroundIfvTargets.clear(world);check(nativeTarget(soldier.getUUID())!=null,"native feed reappears after world extension cleanup without registration");
        ServerLevel replacement=new ServerLevel("world",server);check(GroundIfvTargets.gather(replacement,SELF,CENTER,220,OUT)==0,"new save with same dimension does not inherit loaded infantry");
        creativeInfantryChecks();
        System.out.println("PASS "+checks+" native infantry state/geometry/budget assertions; real MC geometry and EntityTypeTest; controlled world/entity boundaries");
    }
    static void creativeInfantryChecks(){
        reset();ServerPlayer owner=player(180,20);owner.gameMode.mode=GameType.CREATIVE;
        FriendlySoldier soldier=friendly(owner,60,0);GroundIfvTarget target=nativeTarget(soldier.getUUID());
        check(target!=null&&target.owner().equals(owner.getUUID()),"creative owner and native soldier acquire from cold start");
        check(!lane(),"cold-start creative-owned infantry does not stop hostile tank fire");
        for(int i=0;i<6;i++){
            owner.gameMode.mode=(i&1)==0?GameType.SURVIVAL:GameType.CREATIVE;
            check(fresh(target)!=null&&!lane(),"repeated survival/creative transition "+i+" preserves native combat identity");}
        owner.pos=new Vec3(30,0,0);check(lane(),"unrelated creative owner body crossing path still protects player");owner.pos=new Vec3(180,0,20);
        ShipCores.OWNERS.put(SELF,owner.getUUID());check(fresh(target)==null&&lane(),"creative owner is still same-side as own native infantry");
        ServerPlayer own=player(180,30);own.gameMode.mode=GameType.CREATIVE;ShipCores.OWNERS.put(SELF,own.getUUID());
        check(fresh(target)!=null&&!lane(),"creative source owner engages unrelated creative owner's hostile infantry");
        own.team=owner.team="blue";check(fresh(target)==null&&lane(),"creative owners on same scoreboard team protect native infantry");own.team=owner.team="";
        TaovAllyIff.PLAYERS.add(owner.getUUID());check(fresh(target)==null&&lane(),"native infantry honors TAOV friendship for creative owner");TaovAllyIff.PLAYERS.clear();
        own.alive=false;check(fresh(target)==null&&lane(),"dead creative source owner cannot engage native infantry");own.alive=true;
        owner.removed=true;check(fresh(target)==null&&lane(),"removed creative target owner is not accepted");owner.removed=false;
        owner.world=other;check(fresh(target)==null&&lane(),"creative target owner in different dimension is not accepted");owner.world=world;
        net.minecraftforge.common.util.FakePlayer fake=new net.minecraftforge.common.util.FakePlayer(world,id());fake.gameMode.mode=GameType.CREATIVE;world.add(fake);
        soldier.ownerId=fake.getUUID();check(nativeTarget(soldier.getUUID())==null&&lane(),"creative fake owner cannot certify native soldier as hostile player asset");
    }
    static boolean soldierId(GroundIfvTarget t,GroundIfvTarget target){return target.entityUuid().equals(t.entityUuid());}
}
