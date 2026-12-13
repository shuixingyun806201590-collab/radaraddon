#!/usr/bin/env python3
"""Run the actual IFV8 target policy against stateful boundary fakes and real MC Vec3/AABB.

This is policy/state simulation, not a running Minecraft/VS/TAOV server or a full build.
The separate API compilation checks the real ServerLevel/ServerPlayer/Forge signatures.
Usage: python tools/ai/ifv8_targets/run.py --classpath-file /path/to/mojmap-classpath.txt --jdk /path/to/jdk17
"""
import argparse
import hashlib
import json
from pathlib import Path
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[3]
PACKAGE = 'com.yourname.radaraddon.ai.ground.ifv.'
PRODUCTION = ('GroundIfvTarget', 'GroundIfvTargetRef', 'GroundIfvTargetProvider',
              'GroundIfvTargetBody', 'GroundIfvTargetWorld', 'GroundIfvTargets')

STUBS = {
'net.minecraft.world.level.Level': '''
public class Level { public final String name; public boolean live=true; public Level(String n){name=n;}
public net.minecraft.resources.ResourceKey<Level> dimension(){return new net.minecraft.resources.ResourceKey<>(
new net.minecraft.resources.ResourceLocation("test",name));} }
''',
'net.minecraft.resources.ResourceKey': '''
public class ResourceKey<T> { private final ResourceLocation location; public ResourceKey(ResourceLocation at){location=at;}
public ResourceLocation location(){return location;} }
''',
'net.minecraft.server.MinecraftServer': '''
public class MinecraftServer { public final net.minecraft.server.players.PlayerList players=new net.minecraft.server.players.PlayerList();
public net.minecraft.server.players.PlayerList getPlayerList(){return players;} }
''',
'net.minecraft.server.players.PlayerList': '''
public class PlayerList { public final java.util.Map<java.util.UUID,net.minecraft.server.level.ServerPlayer> online=new java.util.HashMap<>();
public net.minecraft.server.level.ServerPlayer getPlayer(java.util.UUID id){return online.get(id);} }
''',
'net.minecraft.server.level.ServerLevel': '''
public class ServerLevel extends net.minecraft.world.level.Level {
public final net.minecraft.server.MinecraftServer server; public final java.util.List<ServerPlayer> people=new java.util.ArrayList<>();
public final java.util.Map<java.util.UUID,net.minecraft.world.entity.Entity> entities=new java.util.HashMap<>();
public final java.util.Map<Long,com.yourname.radaraddon.vs2.VsPhysics.Hull> hulls=new java.util.HashMap<>();
public boolean loaded=true; public int loadedQueries;
public ServerLevel(String name,net.minecraft.server.MinecraftServer s){super(name);server=s;}
public java.util.List<ServerPlayer> players(){return people;} public net.minecraft.server.MinecraftServer getServer(){return server;}
public net.minecraft.world.entity.Entity getEntity(java.util.UUID id){return entities.get(id);}
public boolean isLoaded(net.minecraft.core.BlockPos pos){loadedQueries++;return loaded;}
public void add(ServerPlayer p){people.add(p);entities.put(p.getUUID(),p);server.players.online.put(p.getUUID(),p);}
public void remove(ServerPlayer p){people.remove(p);entities.remove(p.getUUID());server.players.online.remove(p.getUUID());}
}
''',
'net.minecraft.world.entity.Entity': '''
public class Entity {
public net.minecraft.server.level.ServerLevel world; public final java.util.UUID uuid; public int testId;
public net.minecraft.world.phys.Vec3 pos=net.minecraft.world.phys.Vec3.ZERO,velocity=net.minecraft.world.phys.Vec3.ZERO;
public boolean alive=true,removed; public Object carried; public float width=.6f,height=1.8f;
public Entity(net.minecraft.server.level.ServerLevel l,java.util.UUID id){world=l;uuid=id;}
public java.util.UUID getUUID(){return uuid;} public net.minecraft.world.level.Level level(){return world;}
public boolean isAlive(){return alive;} public boolean isRemoved(){return removed;}
public net.minecraft.world.phys.Vec3 position(){return pos;} public net.minecraft.world.phys.Vec3 getDeltaMovement(){return velocity;}
public net.minecraft.world.phys.AABB getBoundingBox(){return new net.minecraft.world.phys.AABB(pos.x-width/2,pos.y,pos.z-width/2,pos.x+width/2,pos.y+height,pos.z+width/2);}
public float getBbWidth(){return width;} public float getBbHeight(){return height;}
}
''',
'net.minecraft.world.entity.LivingEntity': '''
public class LivingEntity extends Entity { public LivingEntity(net.minecraft.server.level.ServerLevel l,java.util.UUID id){super(l,id);} }
''',
'net.minecraft.world.entity.player.Player': '''
public class Player extends net.minecraft.world.entity.LivingEntity {
public String team=""; public Player(net.minecraft.server.level.ServerLevel l,java.util.UUID id){super(l,id);}
public boolean isAlliedTo(net.minecraft.world.entity.Entity e){return e instanceof Player p&&!team.isEmpty()&&team.equals(p.team);} }
''',
'net.minecraft.server.level.ServerPlayerGameMode': '''
public class ServerPlayerGameMode { public net.minecraft.world.level.GameType mode=net.minecraft.world.level.GameType.SURVIVAL;
public net.minecraft.world.level.GameType getGameModeForPlayer(){return mode;} }
''',
'net.minecraft.server.level.ServerPlayer': '''
public class ServerPlayer extends net.minecraft.world.entity.player.Player {
public final ServerPlayerGameMode gameMode=new ServerPlayerGameMode(); public long shipId;
public ServerPlayer(ServerLevel l,java.util.UUID id){super(l,id);} public ServerLevel serverLevel(){return world;}
public boolean isCreative(){return gameMode.mode==net.minecraft.world.level.GameType.CREATIVE;}
public boolean isSpectator(){return gameMode.mode==net.minecraft.world.level.GameType.SPECTATOR;} }
''',
'net.minecraftforge.common.util.FakePlayer': '''
public class FakePlayer extends net.minecraft.server.level.ServerPlayer {
public FakePlayer(net.minecraft.server.level.ServerLevel l,java.util.UUID id){super(l,id);} }
''',
'com.yourname.radaraddon.RadarAddonMod': '''
public class RadarAddonMod { public static final org.slf4j.Logger LOGGER=org.slf4j.LoggerFactory.getLogger("IFV8-policy-test"); }
''',
'com.yourname.radaraddon.IffRegistry': '''
public class IffRegistry { public static final java.util.Set<Long> FRIENDS=new java.util.HashSet<>();
public static boolean isFriend(net.minecraft.server.level.ServerLevel l,long own,long other){return FRIENDS.contains(other);} }
''',
'com.yourname.radaraddon.compat.taov.TaovAllyIff': '''
public class TaovAllyIff { public static final java.util.Set<Long> SHIPS=new java.util.HashSet<>();
public static final java.util.Set<java.util.UUID> PLAYERS=new java.util.HashSet<>();
public static boolean isFriendlyPlayer(net.minecraft.server.level.ServerLevel l,long own,net.minecraft.server.level.ServerPlayer p){return PLAYERS.contains(p.getUUID());}
public static boolean isSameTeamOrAlly(net.minecraft.server.level.ServerLevel l,long own,long other){return SHIPS.contains(other);} }
''',
'com.yourname.radaraddon.ai.ship.core.ShipCores': '''
public class ShipCores { public static final java.util.Map<Long,java.util.UUID> OWNERS=new java.util.HashMap<>();
public static java.util.UUID ownerOf(net.minecraft.world.level.Level l,long ship){return OWNERS.get(ship);} }
''',
'com.yourname.radaraddon.campaign.CampaignIntel': '''
public class CampaignIntel { public static boolean engageCreative=true;
public static long playerShip(net.minecraft.server.level.ServerPlayer p){return p.shipId;}
public static net.minecraft.world.phys.Vec3 playerPos(net.minecraft.server.level.ServerPlayer p){return p.pos;} }
''',
'com.yourname.radaraddon.vs2.VsPhysics': '''
public class VsPhysics {
public static final class Hull { public final net.minecraft.world.phys.AABB bounds; public net.minecraft.world.phys.Vec3 velocity=net.minecraft.world.phys.Vec3.ZERO;
public boolean loaded=true; public Hull(double x,double y,double z){bounds=new net.minecraft.world.phys.AABB(x-2,y-1,z-2,x+2,y+1,z+2);} }
public static boolean isLiveLevel(net.minecraft.world.level.Level l){return l!=null&&l.live;}
public static Object loadedShipById(net.minecraft.world.level.Level l,long id){if(!(l instanceof net.minecraft.server.level.ServerLevel s))return null;Hull h=s.hulls.get(id);return h!=null&&h.loaded?h:null;}
public static net.minecraft.world.phys.AABB worldBounds(Object h){return ((Hull)h).bounds;}
public static net.minecraft.world.phys.Vec3 pointVelocity(Object h,net.minecraft.world.phys.Vec3 p){return ((Hull)h).velocity;}
public static Object seatedShip(net.minecraft.world.entity.Entity e){return e.carried;}
public static Object entityShip(net.minecraft.world.entity.Entity e){return e.carried;}
}
''',
}

HARNESS = r'''
import com.yourname.radaraddon.ai.ground.ifv.*;
import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.ai.ship.core.ShipCores;
import com.yourname.radaraddon.compat.taov.TaovAllyIff;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;

public final class TargetPolicyCheck {
    static int checks, serial;
    static final long SELF=9000;
    static final Vec3 CENTER=new Vec3(0,1,0), MUZZLE=new Vec3(0,1,0), END=new Vec3(100,1,0);
    static final GroundIfvTarget[] OUT=new GroundIfvTarget[32];
    static MinecraftServer server; static ServerLevel world,other;
    static void check(boolean yes,String text){checks++;if(!yes)throw new AssertionError(text);}
    static UUID id(){return new UUID(17,++serial);}
    static void reset(){GroundIfvTargets.clearAll();IffRegistry.FRIENDS.clear();TaovAllyIff.SHIPS.clear();TaovAllyIff.PLAYERS.clear();ShipCores.OWNERS.clear();
        server=new MinecraftServer();world=new ServerLevel("world",server);other=new ServerLevel("other",server);}
    static ServerPlayer player(double x,double z){ServerPlayer p=new ServerPlayer(world,id());p.pos=new Vec3(x,0,z);world.add(p);return p;}
    static void hull(long id,double x,double z){world.hulls.put(id,new VsPhysics.Hull(x,1,z));}
    static int gather(){return GroundIfvTargets.gather(world,SELF,CENTER,250,OUT);}
    static GroundIfvTarget fresh(GroundIfvTarget t){return GroundIfvTargets.refresh(world,SELF,CENTER,250,t);}
    static GroundIfvTarget supplied(){gather();for(GroundIfvTarget t:OUT)if(t!=null&&t.fromProvider())return t;return null;}
    static boolean lane(GroundIfvTarget t){return GroundIfvTargets.friendlyInLine(world,SELF,MUZZLE,END,t);}
    static final class Provider implements GroundIfvTargetProvider {
        final String name; final Map<String,GroundIfvTargetRef> refs=new LinkedHashMap<>(); UUID firingOwner; boolean overflow,throwsNow; int visits;
        Vec3 lastCenter; double lastReach;
        Provider(String name){this.name=name;}
        public String id(){return name;}
        public int collect(ServerLevel l,Vec3 c,double r,GroundIfvTargetRef[] out){visits++;lastCenter=c;lastReach=r;if(throwsNow)throw new IllegalStateException("expected adapter failure");
            if(overflow)return -1;int n=0;for(GroundIfvTargetRef ref:refs.values()){if(n==out.length)return -1;out[n++]=ref;}return n;}
        public GroundIfvTargetRef resolve(ServerLevel l,String key){return refs.get(key);}
        public UUID ownerOfShip(ServerLevel l,long ship){return firingOwner;}
    }
    public static void main(String[] args){
        reset();ServerPlayer p=player(100,0);check(gather()==1,"survival acquired");GroundIfvTarget t=OUT[0];
        check(t.key().equals("player:"+p.getUUID())&&t.shipId()==0,"UUID namespace");
        check(fresh(t)!=null,"same survival identity refreshes");
        for(GameType m:new GameType[]{GameType.CREATIVE,GameType.SPECTATOR,GameType.ADVENTURE}){
            p.gameMode.mode=m;check(gather()==0,m+" excluded regardless campaign engageCreative=true");check(fresh(t)==null,m+" immediate revoke");}
        p.gameMode.mode=GameType.SURVIVAL;p.alive=false;check(fresh(t)==null,"dead revoke");p.alive=true;p.removed=true;check(fresh(t)==null,"removed revoke");p.removed=false;
        world.remove(p);check(fresh(t)==null,"disconnected revoke");world.add(p);p.world=other;check(fresh(t)==null,"other dimension revoke");p.world=world;
        p.pos=new Vec3(251,0,0);check(gather()==0,"out of range");p.pos=new Vec3(Double.NaN,0,0);check(gather()==0,"NaN rejected");
        p.pos=new Vec3(28_000_000,0,0);check(gather()==0,"raw shipyard foot rejected");
        p.pos=new Vec3(100,0,0);p.velocity=new Vec3(.1,0,.2);check(gather()==1&&OUT[0].velocity().equals(new Vec3(2,0,4)),"player velocity m/s");
        FakePlayer fake=new FakePlayer(world,id());fake.pos=new Vec3(5,0,0);world.add(fake);check(gather()==1,"fake pilot excluded");
        world.live=false;check(gather()==0&&fresh(t)==null,"fake level guarded");world.live=true;

        reset();ServerPlayer first=player(100,0),second=player(100,0);hull(7,100,0);first.shipId=second.shipId=7;
        check(gather()==1,"two survival players on same hull coalesce");GroundIfvTarget ship=OUT[0];check(ship.key().equals("ship:7"),"hull namespace");
        world.hulls.get(7L).velocity=new Vec3(8,0,2);check(fresh(ship).velocity().equals(new Vec3(8,0,2)),"VS velocity not tick-scaled");
        // 2026-12-13: creative protects the player body, not the occupied combat hull.
        first.gameMode.mode=GameType.CREATIVE;check(fresh(ship)!=null,"occupied hull survives owner switching to creative");
        check(gather()==1&&OUT[0].owner().equals(first.getUUID()),"creative occupant remains a valid hull identity without requiring survival passenger");
        check(!lane(OUT[0]),"hostile creative passenger does not shield the selected hull");first.pos=new Vec3(100,0,10);check(!lane(OUT[0]),"creative passenger off shot line does not globally block");
        GroundIfvTarget current=OUT[0];first.shipId=0;check(fresh(current)==null,"dismount changes identity");first.shipId=7;
        IffRegistry.FRIENDS.add(7L);check(fresh(current)==null&&gather()==0,"IFF change revokes and prevents reacquisition");IffRegistry.FRIENDS.clear();
        TaovAllyIff.SHIPS.add(7L);check(fresh(current)==null,"TAOV relation change revokes");TaovAllyIff.SHIPS.clear();
        world.hulls.get(7L).loaded=false;check(fresh(current)==null,"unloaded hull rejected");world.hulls.get(7L).loaded=true;
        first.shipId=second.shipId=SELF;check(gather()==0,"source hull excluded for creative and survival occupants");
        first.shipId=second.shipId=7;ServerPlayer foot=player(20,10);foot.testId=7;check(gather()==2,"player entity numeric id cannot collide with ship id");

        reset();ServerPlayer target=player(100,0);check(gather()==1,"lane target");GroundIfvTarget aimed=OUT[0];
        ServerPlayer crossing=player(50,0);crossing.gameMode.mode=GameType.CREATIVE;check(lane(aimed),"creative crossing blocks");
        crossing.gameMode.mode=GameType.SPECTATOR;check(lane(aimed),"spectator crossing blocks");crossing.gameMode.mode=GameType.ADVENTURE;check(lane(aimed),"adventure crossing blocks");
        crossing.gameMode.mode=GameType.SURVIVAL;check(!lane(aimed),"hostile survival crossing not mislabeled friendly");TaovAllyIff.PLAYERS.add(crossing.getUUID());check(lane(aimed),"TAOV friendly crossing blocks");
        crossing.pos=new Vec3(50,0,3);check(!lane(aimed),"off-axis friend no veto");crossing.pos=new Vec3(50,3,0);check(!lane(aimed),"overhead friend no veto");
        crossing.pos=new Vec3(50,0,.5);check(lane(aimed),"near-edge protected body margin");
        crossing.pos=new Vec3(50,0,0);crossing.alive=false;check(!lane(aimed),"dead body no veto");crossing.alive=true;
        check(GroundIfvTargets.friendlyInLine(world,SELF,new Vec3(Double.NaN,0,0),END,aimed),"invalid muzzle withholds");

        reset();ServerPlayer owner=player(200,20);hull(81,80,0);Provider provider=new Provider("test:allies");
        provider.refs.put("81",GroundIfvTargetRef.ship("81",owner.getUUID(),81));
        check(supplied()==null,"no provider auto fleet scan");check(GroundIfvTargets.register(world,provider),"world provider registered");
        GroundIfvTarget ai=supplied();check(ai!=null&&ai.shipId()==81,"explicit player AI supplied");check(fresh(ai)!=null,"provider resolve refresh");
        owner.gameMode.mode=GameType.CREATIVE;check(fresh(ai)!=null,"AI hull owner creative retains contact");check(!lane(ai),"hostile AI hull is not protected by owner's creative mode");
        for(GameType mode:new GameType[]{GameType.SPECTATOR,GameType.ADVENTURE}){
            owner.gameMode.mode=mode;check(fresh(ai)==null&&lane(ai),"AI hull owner "+mode+" still revokes and protects");}
        owner.gameMode.mode=GameType.SURVIVAL;owner.alive=false;check(fresh(ai)==null,"AI owner death revokes");owner.alive=true;
        world.remove(owner);check(fresh(ai)==null,"AI owner offline revokes");world.add(owner);owner.world=other;check(fresh(ai)==null,"AI owner dimension revokes");owner.world=world;
        provider.refs.remove("81");check(fresh(ai)==null,"AI pooled/removed membership revokes");
        ServerPlayer newOwner=player(200,30);provider.refs.put("81",GroundIfvTargetRef.ship("81",newOwner.getUUID(),81));check(fresh(ai)==null,"owner replacement revokes old snapshot");
        ai=supplied();check(ai!=null&&ai.owner().equals(newOwner.getUUID()),"new owner reacquired");
        IffRegistry.FRIENDS.add(81L);check(fresh(ai)==null,"provider hull IFF revokes");IffRegistry.FRIENDS.clear();
        TaovAllyIff.PLAYERS.add(newOwner.getUUID());check(fresh(ai)==null,"friendly owner revokes provider target");TaovAllyIff.PLAYERS.clear();
        provider.firingOwner=newOwner.getUUID();check(fresh(ai)==null,"same owner excludes friendly AI");provider.firingOwner=owner.getUUID();owner.team=newOwner.team="blue";
        check(fresh(ai)==null,"same scoreboard team excludes friendly AI");owner.team=newOwner.team="";provider.firingOwner=null;
        provider.refs.put("81",GroundIfvTargetRef.ship("81",id(),81));check(supplied()==null,"unknown owner rejected");
        check(lane(ai),"unknown-owner AI on shot line remains protected");
        provider.refs.put("81",GroundIfvTargetRef.ship("81",null,81));check(supplied()==null,"null owner rejected");
        check(lane(ai),"invalid ownership entry withholds shot");
        provider.refs.put("81",null);check(lane(ai),"reported but missing provider entry withholds shot");
        provider.refs.put("81",GroundIfvTargetRef.ship("81",newOwner.getUUID(),81));
        LivingEntity npc=new LivingEntity(world,id());npc.pos=new Vec3(50,0,0);world.entities.put(npc.getUUID(),npc);
        provider.refs.clear();provider.refs.put("npc",GroundIfvTargetRef.entity("npc",newOwner.getUUID(),npc.getUUID()));
        ai=supplied();check(ai!=null&&ai.shipId()==0&&ai.entityUuid().equals(npc.getUUID()),"registered loaded NPC acquired");
        npc.removed=true;check(fresh(ai)==null,"NPC removed revoke");npc.removed=false;npc.carried=new Object();check(fresh(ai)==null,"NPC raw carried transform not guessed");npc.carried=null;
        world.loaded=false;check(fresh(ai)==null,"NPC unloaded chunk rejected without loading");world.loaded=true;
        newOwner.gameMode.mode=GameType.CREATIVE;check(fresh(ai)!=null&&!lane(ai),"hostile NPC stays targetable when owner switches to creative");
        TaovAllyIff.PLAYERS.add(newOwner.getUUID());check(fresh(ai)==null&&lane(ai),"actual allied creative-owned NPC remains protected");TaovAllyIff.PLAYERS.clear();newOwner.gameMode.mode=GameType.SURVIVAL;
        provider.refs.put("npc",GroundIfvTargetRef.entity("npc",newOwner.getUUID(),targetId(world)));check(supplied()==null,"nonexistent entity rejected");
        provider.refs.put("npc",GroundIfvTargetRef.entity("npc",newOwner.getUUID(),newOwner.getUUID()));check(supplied()==null,"provider cannot masquerade player as NPC");
        provider.overflow=true;check(lane(ai),"incomplete provider withholds shot");provider.overflow=false;
        GroundIfvTargets.clear(world);check(supplied()==null,"world unload clears provider");check(GroundIfvTargets.register(world,provider),"can reregister");GroundIfvTargets.clearAll();check(supplied()==null,"server stop clears provider");
        check(GroundIfvTargets.register(world,provider),"world A provider registered");ServerLevel replacement=new ServerLevel("world",server);
        check(GroundIfvTargets.gather(replacement,SELF,CENTER,250,OUT)==0,"same dimension name new world does not inherit registration");
        check(!GroundIfvTargets.register(world,new Provider("test:allies")),"duplicate provider cannot overwrite");
        provider.throwsNow=true;check(lane(ai),"failing provider withholds");provider.throwsNow=false;check(lane(ai),"provider stays failed until explicit reset");GroundIfvTargets.unregister(world,provider.id());
        check(GroundIfvTargets.register(world,provider),"explicit re-registration clears failure");

        reset();for(int i=0;i<80;i++)player(10+i,20);check(gather()==32,"output bounded32 even80players");
        check(lane(null),"unexamined player safety budget withholds fire");
        GroundIfvTarget[] small=new GroundIfvTarget[2];check(GroundIfvTargets.gather(world,SELF,CENTER,250,small)==2,"caller small buffer respected");
        check(GroundIfvTargets.gather(world,SELF,CENTER,250,new GroundIfvTarget[0])==0,"empty output accepted");
        check(GroundIfvTargets.gather(world,SELF,CENTER,Double.POSITIVE_INFINITY,OUT)==0,"nonfinite reach rejected");
        check(GroundIfvTargets.gather(world,0,CENTER,250,OUT)==0,"invalid source hull rejected");
        for(int i=0;i<4;i++)check(GroundIfvTargets.register(world,new Provider("test:p"+i)),"provider bounded slot "+i);
        check(!GroundIfvTargets.register(world,new Provider("test:p4")),"provider fifth rejected");

        reset();Vec3[] curved={new Vec3(0,1,0),new Vec3(50,2,3.5),new Vec3(100,1,0)};
        ServerPlayer protectedPlayer=player(50,3.5);protectedPlayer.pos=new Vec3(50,1,3.5);protectedPlayer.gameMode.mode=GameType.CREATIVE;
        check(!lane(null),"barrel chord misses protected player displaced by inherited velocity");
        check(GroundIfvTargets.friendlyInPath(world,SELF,curved,null),"native path catches protected player on curved midpoint");
        protectedPlayer.pos=new Vec3(25,.5,1.75);protectedPlayer.gameMode.mode=GameType.SPECTATOR;
        check(GroundIfvTargets.friendlyInPath(world,SELF,curved,null),"protected player between path vertices blocks");
        protectedPlayer.pos=new Vec3(50,0,0);check(!GroundIfvTargets.friendlyInPath(world,SELF,curved,null),"inside path query envelope but outside all segments does not veto");
        world.remove(protectedPlayer);ServerPlayer aiOwner=player(200,20);aiOwner.gameMode.mode=GameType.CREATIVE;
        Provider pathProvider=new Provider("test:path");LivingEntity pathNpc=new LivingEntity(world,id());pathNpc.pos=new Vec3(25,.5,1.75);
        world.entities.put(pathNpc.getUUID(),pathNpc);pathProvider.refs.put("npc",GroundIfvTargetRef.entity("npc",aiOwner.getUUID(),pathNpc.getUUID()));
        GroundIfvTargets.register(world,pathProvider);
        check(!GroundIfvTargets.friendlyInPath(world,SELF,curved,null),"hostile creative-owned NPC does not become protected on curved path");
        TaovAllyIff.PLAYERS.add(aiOwner.getUUID());check(!lane(null),"barrel chord misses protected NPC");pathProvider.visits=0;
        check(GroundIfvTargets.friendlyInPath(world,SELF,curved,null),"curved path catches protected owned NPC");check(pathProvider.visits==1,"one provider collection for entire curved path");
        TaovAllyIff.PLAYERS.clear();
        pathProvider.refs.clear();hull(91,50,3.5);aiOwner.gameMode.mode=GameType.SURVIVAL;
        pathProvider.refs.put("hull",GroundIfvTargetRef.ship("hull",aiOwner.getUUID(),91));IffRegistry.FRIENDS.add(91L);
        check(!lane(null),"barrel chord misses provider friendly hull");check(GroundIfvTargets.friendlyInPath(world,SELF,curved,null),"curved path catches provider friendly hull");
        pathProvider.refs.clear();Vec3[] longCurve=new Vec3[9];for(int i=0;i<9;i++)longCurve[i]=new Vec3(i*12.5,1+Math.sin(Math.PI*i/8)*30,Math.sin(Math.PI*i/8)*8);
        pathProvider.visits=0;check(!GroundIfvTargets.friendlyInPath(world,SELF,longCurve,null),"empty valid eight-segment path stays clear");
        check(pathProvider.visits==1,"eight segments do not multiply provider collection");
        for(Vec3 pt:longCurve)check(pt.distanceTo(pathProvider.lastCenter)<=pathProvider.lastReach,"provider query covers 3D arc point");
        int visits=pathProvider.visits;
        for(Vec3[] bad:new Vec3[][]{null,new Vec3[0],new Vec3[]{MUZZLE},new Vec3[10],new Vec3[]{MUZZLE,null},
                new Vec3[]{MUZZLE,new Vec3(Double.NaN,0,0)},new Vec3[]{MUZZLE,new Vec3(0,Double.POSITIVE_INFINITY,0)},
                new Vec3[]{MUZZLE,new Vec3(513,1,0)},new Vec3[]{MUZZLE,MUZZLE}})
            check(GroundIfvTargets.friendlyInPath(world,SELF,bad,null),"invalid/excess path withholds");
        check(pathProvider.visits==visits,"invalid paths reject before scanning providers");
        List<Provider> batch=new ArrayList<>();batch.add(pathProvider);for(int i=0;i<3;i++){Provider pr=new Provider("test:budget"+i);batch.add(pr);GroundIfvTargets.register(world,pr);}
        for(Provider pr:batch)pr.visits=0;check(!GroundIfvTargets.friendlyInPath(world,SELF,longCurve,null),"four-provider empty path clear");
        for(Provider pr:batch)check(pr.visits==1,"each provider queried once independent of segment count");
        creativeHullChecks();
        System.out.println("PASS "+checks+" production target-policy state assertions; real Minecraft Vec3/AABB; world/entity/VS/IFF boundary fakes");
    }
    static void creativeHullChecks(){
        reset();ServerPlayer pilot=player(100,0);pilot.gameMode.mode=GameType.CREATIVE;pilot.shipId=7;hull(7,100,0);
        check(gather()==1,"single creative occupant acquires loaded VS hull from cold start");GroundIfvTarget ship=OUT[0];
        check(ship.shipId()==7&&ship.entityUuid()==null&&ship.key().equals("ship:7"),"creative occupant supplies hull identity rather than invulnerable player body");
        check(!lane(ship),"single hostile creative occupant on hull aim point does not veto native shot");
        check(lane(null),"missing selected hull does not exempt creative bodies");
        GroundIfvTarget wrongHull=new GroundIfvTarget("ship:8",pilot.getUUID(),8,null,"","",new Vec3(80,1,0),Vec3.ZERO,2);
        check(lane(wrongHull),"creative occupant of another hull remains protected on the path");
        ServerPlayer observer=player(50,0);observer.gameMode.mode=GameType.CREATIVE;
        check(lane(ship),"unrelated on-foot creative observer still blocks hostile hull shot");observer.pos=new Vec3(50,0,4);
        check(!lane(ship),"off-path observer does not disable unrelated hull combat");
        observer.shipId=7;observer.pos=new Vec3(100,0,0);TaovAllyIff.PLAYERS.add(observer.getUUID());
        check(lane(ship),"actual friendly creative passenger in hostile selected hull still protects corridor");
        TaovAllyIff.PLAYERS.clear();check(!lane(ship),"hostile creative passengers no longer veto selected hull");world.remove(observer);
        for(GameType mode:new GameType[]{GameType.SPECTATOR,GameType.ADVENTURE}){
            pilot.gameMode.mode=mode;check(gather()==0&&fresh(ship)==null&&lane(ship),"occupied hull mode "+mode+" keeps prior exemption");}
        pilot.gameMode.mode=GameType.CREATIVE;pilot.shipId=0;check(gather()==0&&fresh(ship)==null&&lane(ship),"creative pilot dismount revokes old hull and protects on-foot body");
        pilot.shipId=7;check(gather()==1,"creative pilot reboarding reacquires hull");
        pilot.alive=false;check(gather()==0&&fresh(ship)==null,"dead creative occupant does not retain hull contact");pilot.alive=true;
        world.remove(pilot);check(gather()==0&&fresh(ship)==null,"offline creative occupant does not retain hull contact");world.add(pilot);
        pilot.world=other;check(gather()==0&&fresh(ship)==null,"cross-dimension creative occupant does not retain hull contact");pilot.world=world;
        IffRegistry.FRIENDS.add(7L);check(gather()==0&&fresh(ship)==null&&lane(ship),"creative occupied hull honors current explicit IFF");IffRegistry.FRIENDS.clear();
        TaovAllyIff.SHIPS.add(7L);check(gather()==0&&fresh(ship)==null&&lane(ship),"creative occupied hull honors TAOV team IFF");TaovAllyIff.SHIPS.clear();
        ServerPlayer own=player(200,20);own.gameMode.mode=GameType.CREATIVE;ShipCores.OWNERS.put(SELF,own.getUUID());
        check(fresh(ship)!=null&&!lane(ship),"creative source owner can engage another player's hostile hull");
        own.team=pilot.team="blue";check(fresh(ship)==null&&lane(ship),"creative source and target scoreboard teammates remain friendly");own.team=pilot.team="";
        ShipCores.OWNERS.put(SELF,pilot.getUUID());check(fresh(ship)==null&&lane(ship),"same creative owner never attacks own occupied hull");ShipCores.OWNERS.put(SELF,own.getUUID());
        for(GameType mode:new GameType[]{GameType.SPECTATOR,GameType.ADVENTURE}){
            own.gameMode.mode=mode;check(fresh(ship)==null&&lane(ship),"source owner "+mode+" retains existing combat exemption");}
        own.gameMode.mode=GameType.CREATIVE;world.remove(own);check(fresh(ship)==null&&lane(ship),"offline source owner remains protected");world.add(own);
        pilot.shipId=0;pilot.gameMode.mode=GameType.SURVIVAL;check(gather()==1&&OUT[0].entityUuid().equals(pilot.getUUID()),"creative source ownership does not suppress real hostile survival player body");
        world.remove(pilot);FakePlayer fake=new FakePlayer(world,id());fake.shipId=7;fake.gameMode.mode=GameType.CREATIVE;fake.pos=new Vec3(100,0,0);world.add(fake);
        check(gather()==0,"creative fake pilot cannot supply a player hull target");
    }
    static UUID targetId(ServerLevel ignored){return id();}
}
'''


def run(command, cwd):
    result = subprocess.run(command, cwd=cwd, text=True, capture_output=True)
    if result.returncode:
        raise RuntimeError(f"Command failed ({result.returncode}): {command[0]}\n{result.stdout}\n{result.stderr}")
    return result.stdout + result.stderr


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--classpath-file', required=True, type=Path)
    parser.add_argument('--jdk', type=Path)
    parser.add_argument('--output', type=Path, default=ROOT / 'logs/ifv-target-policy.json')
    args = parser.parse_args()
    cp = args.classpath_file.read_text().strip()
    java = str(args.jdk / 'bin/java') if args.jdk else 'java'
    javac = str(args.jdk / 'bin/javac') if args.jdk else 'javac'
    sources = [ROOT / 'src/main/java' / Path((PACKAGE + name).replace('.', '/') + '.java') for name in PRODUCTION]
    with tempfile.TemporaryDirectory(prefix='ifv8-target-policy-') as folder:
        work = Path(folder)
        stubs = work / 'stubs'
        stub_sources = []
        for name, body in STUBS.items():
            path = stubs / Path(name.replace('.', '/') + '.java')
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text('package ' + name.rpartition('.')[0] + ';\n' + body)
            stub_sources.append(path)
        check = work / 'TargetPolicyCheck.java'
        check.write_text(HARNESS)
        classes = work / 'classes'
        classes.mkdir()
        command = [javac, '--release', '17', '-encoding', 'UTF-8', '-cp', cp,
                   '-sourcepath', str(stubs), '-d', str(classes)]
        compiled = run(command + [str(p) for p in stub_sources + sources + [check]], work)
        output = run([java, '-ea', '-cp', str(classes) + ':' + cp, 'TargetPolicyCheck'], work)
        print(output)
        args.output.parent.mkdir(parents=True, exist_ok=True)
        args.output.write_text(json.dumps({
            'scope': 'Actual target policy against stateful ServerLevel/ServerPlayer/VS/IFF boundary fakes; real Minecraft Vec3/AABB geometry. Not a game run.',
            'source_sha256': {str(p.relative_to(ROOT)): hashlib.sha256(p.read_bytes()).hexdigest() for p in sources},
            'compile_output': compiled, 'result': output,
        }, ensure_ascii=False, indent=2))


if __name__ == '__main__':
    main()
