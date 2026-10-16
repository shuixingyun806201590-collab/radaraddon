"""Execute production repository/runtime/access/host attach with minimal world boundary stubs."""
import subprocess
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / 'src/main/java/com/yourname/radaraddon'
JAVA = Path(r'C:\Program Files\BellSoft\LibericaJDK-17\bin')
STUBS = {
    'net/minecraft/core/BlockPos.java': '''package net.minecraft.core; public record BlockPos(long value) { public long asLong(){return value;} }''',
    'net/minecraft/world/level/Level.java': '''package net.minecraft.world.level; public class Level { public boolean isClientSide; public long ship=42; public Level dimension(){return this;} public String location(){return "test:world";} }''',
    'com/yourname/radaraddon/deadlystrike/DsConsoleOps.java': '''package com.yourname.radaraddon.deadlystrike; import net.minecraft.core.BlockPos; import net.minecraft.world.level.Level; public class DsConsoleOps { public static long shipOf(Level l,BlockPos p){return l.ship;} }''',
    'net/minecraft/server/level/ServerPlayer.java': '''package net.minecraft.server.level; import java.util.UUID; public class ServerPlayer { public final UUID id; public boolean admin; public ServerPlayer(UUID id){this.id=id;} public boolean hasPermissions(int n){return admin;} public UUID getUUID(){return id;} public Object getServer(){return this;} }''',
    'com/yourname/radaraddon/shipyard/ShipYardSavedData.java': '''package com.yourname.radaraddon.shipyard; import java.util.*; public class ShipYardSavedData { public static final ShipYardSavedData DATA=new ShipYardSavedData(); public final Map<Long,UUID> worldClaims=new HashMap<>(); public final Set<UUID> shared=new HashSet<>(); public static ShipYardSavedData get(Object server){return DATA;} public boolean canAccessVaultOwner(UUID actor, UUID owner){return actor.equals(owner)||shared.contains(actor);} }''',
}
HARNESS = r'''
import com.yourname.radaraddon.deadlystrike.*;
import com.yourname.radaraddon.deadlystrike.v2.*;
import com.yourname.radaraddon.shipyard.ShipYardSavedData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.core.BlockPos;
import java.nio.file.*;
import java.util.*;
public class RepairHarness {
 static int n;
 static void check(boolean value, String name) { if(!value) throw new AssertionError(name); n++; }
 public static void main(String[] args) throws Exception {
  DsBrainSpec base=DsBrainSpec.bomber();
  check(DsAssetCodec.decode("schema=oops\n")==null,"bad numeric schema isolated");
  check(DsAssetCodec.decode("mod=broken\n")==null,"truncated module isolated");
  DsAiAsset asset=new DsAiAsset(2,new DsAssetRef("test:plane",1),"test",base,List.of(),"");
  String text=DsAssetCodec.encode(asset);
  DsBlueprintService shop=new DsBlueprintService(base);
  shop.addGun(true);
  DsCompiledBrain compiled=DsModuleCompiler.compile(shop.draft).brain;
  DsBrainRuntime runtime=new DsBrainRuntime(compiled);
  DsTargetRef air=new DsTargetRef("test:world","AIR","A",1,true,false);
  DsTargetRef ground=new DsTargetRef("test:world","SURFACE","G",1,true,false);
  runtime.tick(new DsSituationSnapshot(1,"test:world",ground,air,false,false,false,true,true,-1,0,0,0), (p,s)->DsExecutionReceipt.fired(p,1));
  String state=runtime.saveState();
  DsBrainRuntime restored=new DsBrainRuntime(compiled); restored.restoreState(state);
  check(restored.noseCooldown()==runtime.noseCooldown() && restored.noseCooldown()>0,"reload retains cooldown");
  check(restored.state("gun_attack").chaseTicks==runtime.state("gun_attack").chaseTicks,"reload retains chase time");
  check(restored.state("bomb").targetId.equals("G"),"reload retains independent ground target");
  check(restored.state("gun_attack").targetId.equals("A"),"reload retains independent air target");
  var changedGun=shop.draft.instance("gun_attack").withParams(Map.of("test","changed"));
  var changedSpec=shop.draft.withInstances(List.of(shop.draft.instance("bomb"),changedGun),shop.draft.arbitrationOrder,"bomb");
  DsBrainRuntime changed=new DsBrainRuntime(DsModuleCompiler.compile(changedSpec).brain,runtime);
  check(changed.state("gun_attack").chaseTicks==0,"changed instance cancels previous action");
  check(changed.noseCooldown()==runtime.noseCooldown(),"changed instance cannot refill cooldown");
  check(changed.state("bomb").targetId.equals("G"),"unchanged main state survives edit");
  Level world=new Level(); BlockPos main=new BlockPos(1), slave=new BlockPos(2);
  DsBrainV2Attach.clear(); DsV2Bindings.clear();
  DsBrainV2Attach.ensure(world,main,"schema=oops\n","");
  check(DsV2Bindings.engaged(42) && DsV2Bindings.get(42)==null,"invalid host cannot fall back V1");
  DsBrainV2Attach.ensure(world,slave,text,"");
  check(DsV2Bindings.get(42)==null,"slave cannot override broken authority");
  check(!DsBrainV2Attach.release(world,slave,42),"removing slave cannot clear main");
  check(DsBrainV2Attach.release(world,main,42),"main releases ownership");
  DsV2Bindings.clear();
  DsBrainV2Attach.ensure(world,main,text,"");
  check(DsV2Bindings.get(42)!=null,"valid host binds on load");
  check(!DsBrainV2Attach.canApply(world,slave,42),"apply must target authority");
  check(!DsBrainV2Attach.state(world,main,"").isEmpty(),"authority runtime serializes");
  UUID owner=UUID.randomUUID(), other=UUID.randomUUID();
  ServerPlayer player=new ServerPlayer(owner), stranger=new ServerPlayer(other);
  var data=ShipYardSavedData.DATA; data.worldClaims.put(42L,owner);
  check(DsWorkbenchAccess.allowed(player,42),"owner can edit");
  check(!DsWorkbenchAccess.allowed(stranger,42),"stranger cannot edit");
  data.shared.add(other); check(DsWorkbenchAccess.allowed(stranger,42),"share can edit");
  data.shared.clear(); check(!DsWorkbenchAccess.allowed(stranger,42),"revoked share cannot edit");
  check(!DsWorkbenchAccess.allowed(player,99),"unclaimed ship does not grant edit");
  stranger.admin=true; check(DsWorkbenchAccess.allowed(stranger,99),"admin may edit");
  check(!DsWorkbenchAccess.allowed(stranger,0),"admin still needs a real ship");
  DsWorkbenchHost.clear();
  var draft=DsWorkbenchHost.open(owner,42,base); draft.addGun(true);
  check(DsWorkbenchHost.open(owner,42,null)==draft,"explicit new draft survives next command before apply");
  check(DsWorkbenchHost.open(other,42,null)==null,"drafts isolated by actor");
  Path root=Files.createTempDirectory("ds-repair-transaction-");
  DsAssetRepository repo=new DsAssetRepository(root);
  check(repo.save(asset,0,"one").ok(),"initial commit");
  Files.createDirectory(root.resolve("catalog.tmp"));
  boolean failed=false;
  try {repo.save(asset.next(base),1,"two");}catch(java.io.IOException ex){failed=true;}
  check(failed && repo.load(asset.ref.assetId).ref.revision==1,"catalog failure leaves previous revision");
  check(repo.save(asset,0,"one").ok(),"catalog failure preserves previous receipt");
  Files.delete(root.resolve("catalog.tmp"));
  check(repo.save(asset.next(base),1,"two").ok(),"failed transaction can retry");
  check(repo.save(asset,0,"one").asset.ref.revision==1,"old receipt stays on old revision");
  DsBlueprintService deps=new DsBlueprintService(base);
  deps.dependencies=List.of(new DsAssetRef("test:module",7));
  var depSaved=deps.savePlan(repo,new DsAssetRef("test:deps",1),"deps","deps");
  check(depSaved.ok() && repo.load("test:deps").dependencies.get(0).revision==7,"service preserves locked references");
  System.out.println("PASS "+n+" workbench repair");
 }
}
'''

def main():
    with tempfile.TemporaryDirectory(prefix='ds-repair-') as folder:
        work = Path(folder)
        files = []
        for name, source in STUBS.items():
            path = work / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(source, encoding='utf-8')
            files.append(path)
        harness = work / 'RepairHarness.java'
        harness.write_text(HARNESS, encoding='utf-8')
        files += [harness, *sorted((SRC / 'deadlystrike/v2').glob('*.java')), *sorted((SRC / 'deadlystrike/v2/blocks').glob('*.java'))]
        files += [SRC / 'deadlystrike' / f'{name}.java' for name in ('DsWorkbenchAccess', 'DsBrainV2Attach', 'DsWorkbenchHost')]
        subprocess.run([str(JAVA / 'javac.exe'), '-encoding', 'UTF-8', '-d', str(work), *map(str, files)], check=True)
        subprocess.run([str(JAVA / 'java.exe'), '-cp', str(work), 'RepairHarness'], check=True)

if __name__ == '__main__':
    main()
