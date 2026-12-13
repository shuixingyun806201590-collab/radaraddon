package com.yourname.radaraddon.ai.ground.debris;

import java.util.*;
import fixture.TestLevel;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.verr1.taov.blocks.cannon_companion.*;
import com.yourname.radaraddon.contraption.weapon.ContraptionWeapons;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.SharedConstants;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.Vec3;
import rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountBlockEntity;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

public final class TurretHandoverChecks {
    private static int checks,scenarios;
    private static final BlockPos MOUNT=new BlockPos(100000,100,100000);
    private static void ok(boolean value,String why){checks++;if(!value)throw new AssertionError(why);}
    private static void same(Vec3 a,Vec3 b,String why){ok(a.distanceTo(b)<1e-8,why+" "+a+" != "+b);}
    private static final class Rig {
        TestLevel level;PitchOrientedContraptionEntity gun;CannonCompanionContraptionEntity shell;CannonMountBlockEntity mount;CannonCompanionBlockEntity companion;
        Rig()throws Exception{
            level=TestLevel.create();gun=new PitchOrientedContraptionEntity(level);shell=new CannonCompanionContraptionEntity(level);
            gun.frame(new Vec3(100001.5,102,100000),.8,.3);shell.frame(new Vec3(100001,101,100000),.8,0);
            cells(gun,3);cells(shell,5);mount=new CannonMountBlockEntity(MOUNT,gun);companion=new CannonCompanionBlockEntity(MOUNT.east(),shell);
            level.put(mount);level.put(companion);VsPhysics.loaded=true;VsPhysics.live=true;
        }
        boolean detach(){return GroundTurretBlowoff.detach(level,7,MOUNT);}
        ThrownTurretEntity wreck(){return (ThrownTurretEntity)level.spawned.get(0);}
    }
    private static void cells(AbstractContraptionEntity e,int n){
        for(int i=0;i<n;i++){
            BlockPos p=new BlockPos(i,0,0);CompoundTag tag=new CompoundTag();tag.putFloat("HmgYaw",17);tag.putString("Items","armed storage");
            e.getContraption().getBlocks().put(p,new StructureBlockInfo(p,Blocks.STONE.defaultBlockState(),tag));
        }
    }
    private static void intact(Rig r,String why){ok(!r.gun.isRemoved()&&!r.shell.isRemoved(),why+" entities retained");ok(r.mount.taov$getContraption()==r.gun&&r.mount.running()&&r.companion.isAssembled(),why+" native links retained");}
    public static void main(String[] args)throws Exception{
        SharedConstants.tryDetectVersion();Bootstrap.bootStrap();
        Rig r=new Rig();var original=List.of(r.gun,r.shell);List<Vec3> points=new ArrayList<>();
        for(var part:original)for(var p:part.getContraption().getBlocks().keySet().stream().sorted().toList())points.add(VsPhysics.pointToWorld(VsPhysics.SHIP,part.toGlobalVector(Vec3.atCenterOf(p),1),false));
        ok(r.detach(),"successful handover");scenarios++;
        ok(r.level.spawned.size()==1,"one complete wreck");ok(r.gun.isRemoved()&&r.shell.isRemoved(),"both real parts retired");
        ok(r.mount.taov$getContraption()==null&&!r.mount.running()&&!r.companion.isAssembled(),"native links cleared without disassembly");
        ok(r.gun.getContraption().disassembled&&r.shell.getContraption().disassembled,"bridge cannot resume originals");
        ok(ContraptionWeapons.forgotten.containsAll(List.of(r.gun.getUUID(),r.shell.getUUID())),"weapon indexes released");
        ok(r.wreck().snapshot.parts().size()==2,"gun and shell retain independent frames");
        int i=0;for(var part:r.wreck().snapshot.parts())for(var cell:part.cells()){
            same(r.wreck().position().add(part.point(Vec3.atCenterOf(cell.pos()))),points.get(i++),"exact transformed cell center");
            ok(!cell.visual().contains("Items"),"wreck never stores live ammunition");
        }
        ok(r.wreck().launch.y==10,"upward blowoff");ok(r.wreck().angular.lengthSqr()>0,"airborne tumble");
        ok(!r.detach()&&r.level.spawned.size()==1,"second HP/core/mount trigger cannot duplicate wreck");scenarios++;
        r=new Rig();r.level.accept=false;ok(!r.detach(),"spawn refusal reports false");intact(r,"spawn refusal");ok(r.level.spawned.isEmpty(),"refusal no spawned wreck");scenarios++;
        r.level.accept=true;ok(r.detach(),"failed attempt did not poison future native handover");scenarios++;
        r=new Rig();Rig rejected=r;r.level.onSpawn=()->rejected.wreck().discard();
        ok(!r.detach(),"onAdded budget rejection reports false after world accepted entity");intact(r,"onAdded rejection");
        ok(r.wreck().isRemoved(),"rejected wreck removed, no duplicate original");scenarios++;
        r=new Rig();Rig recursive=r;boolean[] nested={true};r.level.onSpawn=()->nested[0]=recursive.detach();
        ok(r.detach()&&!nested[0]&&r.level.spawned.size()==1,"join callback reentry suppressed by native UUID");scenarios++;
        r=new Rig();Rig changed=r;var replacement=new PitchOrientedContraptionEntity(r.level);cells(replacement,2);
        r.level.onSpawn=()->changed.mount.replace(replacement);
        ok(!r.detach(),"controller replacement during spawn aborts handover");ok(r.mount.taov$getContraption()==replacement&&!replacement.isRemoved(),"replacement retained");
        ok(!r.gun.isRemoved()&&!r.shell.isRemoved()&&r.wreck().isRemoved(),"snapshot rolled back, originals remain");scenarios++;
        r=new Rig();r.shell.frameReady=false;ok(!r.detach(),"unknown companion render frame rejects handover");intact(r,"frame failure");scenarios++;
        r=new Rig();r.gun.origin=new Vec3(Double.NaN,102,100000);ok(!r.detach(),"invalid world frame rejects handover");intact(r,"invalid pose");scenarios++;
        r=new Rig();r.gun.getContraption().getBlocks().clear();cells(r.gun,513);ok(!r.detach(),"oversized gun never partially detaches");intact(r,"snapshot limit");ok(r.level.spawned.isEmpty(),"limit no spawn");scenarios++;
        r=new Rig();var extra=new CannonCompanionBlockEntity(MOUNT.west(),new CannonCompanionContraptionEntity(r.level));extra.left=Direction.EAST;r.level.put(extra);
        ok(!r.detach(),"ambiguous companion fails closed");intact(r,"ambiguous ownership");scenarios++;
        r=new Rig();r.level.blocks.remove(MOUNT);ok(!r.detach(),"missing pre-remove mount cannot invent a turret");ok(!r.gun.isRemoved()&&!r.shell.isRemoved(),"missing mount retains real entities");scenarios++;
        r=new Rig();VsPhysics.loaded=false;ok(!r.detach(),"unloaded hull rejects handover");intact(r,"unloaded hull");scenarios++;
        r=new Rig();r.gun.stopThrows=true;ok(r.detach(),"third-party stop failure still commits complete handover");ok(r.gun.isRemoved()&&r.shell.isRemoved(),"stop failure cannot leave duplicate original");scenarios++;
        r=new Rig();r.companion.left=Direction.NORTH;ok(r.detach(),"unrelated adjacent companion excluded");
        ok(!r.shell.isRemoved()&&r.companion.isAssembled()&&r.wreck().snapshot.parts().size()==1,"unrelated shell untouched");scenarios++;
        TestLevel budget=TestLevel.create();List<UUID> ids=new ArrayList<>();for(int n=0;n<TurretDebrisBudget.LIMIT;n++){UUID id=UUID.randomUUID();ids.add(id);ok(TurretDebrisBudget.admit(budget,id),"budget admits "+n);}
        ok(!TurretDebrisBudget.admit(budget,UUID.randomUUID()),"loaded debris cap enforced");ok(TurretDebrisBudget.admit(budget,ids.get(0)),"same UUID join idempotent");
        TurretDebrisBudget.remove(budget,ids.remove(0));UUID fresh=UUID.randomUUID();ok(TurretDebrisBudget.admit(budget,fresh),"unload/expiry releases slot");
        for(UUID id:ids)TurretDebrisBudget.remove(budget,id);TurretDebrisBudget.remove(budget,fresh);
        ok(TurretDebrisBudget.admit(budget,UUID.randomUUID()),"empty old level entry can be reused");scenarios++;
        System.out.println("TurretHandoverChecks: "+scenarios+" scenarios, "+checks+" assertions passed");
    }
}
