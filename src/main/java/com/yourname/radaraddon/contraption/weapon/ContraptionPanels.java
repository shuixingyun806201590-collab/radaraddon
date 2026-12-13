package com.yourname.radaraddon.contraption.weapon;

import com.yourname.radaraddon.bread.block.SingleUsePanel;
import com.yourname.radaraddon.bread.rpg.BreadRpgFlight;
import com.yourname.radaraddon.contraption.ContraptionBlockEntitySwap;
import com.yourname.radaraddon.munitions.OwnShipCbcBridge;
import com.yourname.radaraddon.turret.TurretRay;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.Vec3;

/** Single-use ERA on native Create/TAOV structures. A block contact is queried before any plate is consumed. */
public final class ContraptionPanels {
    private static final int MAX_CELLS=256;
    private ContraptionPanels() {}

    /**
     * First solid contact among the indexed ERA-bearing structures, only when that contact is a panel.
     * The ray is bounded to each structure's local bounds and at most 256 cells; no world entity/chunk scan.
     * Intervening armour in the same structure wins, including thin shapes and holes around a panel.
     */
    public static ContraptionPanelHit clip(Entity projectile, Vec3 from, Vec3 to) {
        if(projectile==null || !projectile.isAlive() || !(projectile.level() instanceof ServerLevel level)
                || !level.getServer().isSameThread() || !finite(from) || !finite(to)
                || from.distanceToSqr(to)<1.0e-12)return null;
        ContraptionPanelHit best=null;
        double bestSq=Double.POSITIVE_INFINITY;
        for(var part:ContraptionWeapons.panelParts(level)) {
            var c=part.getContraption();
            if(BreadRpgFlight.isRocket(projectile)
                    ? BreadRpgFlight.isOwnShip(projectile,VsPhysics.shipId(ContraptionWeapons.motherShip(part)))
                    : OwnShipCbcBridge.isOwnHull(projectile,c.anchor))continue;
            try {
                Vec3 a=WeaponMount.worldToLocal(part,from), b=WeaponMount.worldToLocal(part,to);
                if(!finite(a) || !finite(b) || c.bounds==null)continue;
                Vec3 first=c.bounds.contains(a)?a:c.bounds.clip(a,b).orElse(null);
                Vec3 last=c.bounds.contains(b)?b:c.bounds.clip(b,a).orElse(null);
                if(first==null || last==null)continue;
                for(double[] cell:TurretRay.cells(first.x,first.y,first.z,last.x,last.y,last.z,MAX_CELLS)) {
                    BlockPos local=new BlockPos((int)cell[0],(int)cell[1],(int)cell[2]);
                    var info=c.getBlocks().get(local);
                    if(info==null || info.state().isAir())continue;
                    var shape=info.state().getCollisionShape(c.getContraptionWorld(),local);
                    if(shape.isEmpty())continue;
                    var hit=shape.clip(a,b,local);
                    if(hit==null)continue;
                    Vec3 world=WeaponMount.localPoint(part,hit.getLocation());
                    if(!finite(world))return null;
                    double distance=from.distanceToSqr(world);
                    if(distance<bestSq) {
                        bestSq=distance;
                        best=info.state().getBlock() instanceof SingleUsePanel
                                ? new ContraptionPanelHit(part,local,info.state(),hit,world):null;
                    }
                    break; // First solid in this local grid; plates behind armour cannot absorb this contact.
                }
            } catch(RuntimeException failure) {
                ContraptionWeapons.warn("ERA collision "+part.getUUID(),failure);
                return null; // An unreadable intervening shape must not grant an interception through it.
            }
        }
        return best;
    }

    /** One atomic server-thread spend; native setBlock synchronizes the state and writes it into saved/disassembled blocks. */
    public static boolean consume(ContraptionPanelHit hit) {
        if(hit==null || !(hit.part().level() instanceof ServerLevel level) || level.isClientSide || !level.getServer().isSameThread()
                || !ContraptionWeapons.carriesPanels(hit.part()) || hit.part().getContraption()!=hit.source())return false;
        var c=hit.source();
        var old=c.getBlocks().get(hit.local());
        if(old==null || !old.state().equals(hit.state()) || !(old.state().getBlock() instanceof SingleUsePanel))return false;
        var air=Blocks.AIR.defaultBlockState();
        hit.part().setBlock(hit.local(),new StructureBlockInfo(hit.local(),air,null));
        ContraptionBlockEntitySwap.sync(c,level,hit.local(),air,null);
        c.invalidateColliders();
        ContraptionWeapons.invalidate(hit.part());
        level.levelEvent(2001,BlockPos.containing(hit.getLocation()),Block.getId(old.state()));
        return true;
    }

    private static boolean finite(Vec3 point) {
        return point!=null && Double.isFinite(point.x) && Double.isFinite(point.y) && Double.isFinite(point.z);
    }
}
