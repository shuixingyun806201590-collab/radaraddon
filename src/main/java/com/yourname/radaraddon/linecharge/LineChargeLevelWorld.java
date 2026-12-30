package com.yourname.radaraddon.linecharge;

import com.yourname.radaraddon.destruction.WeaponDestructionService;
import com.yourname.radaraddon.fleet.NavalMineEntity;
import com.yourname.radaraddon.minefield.BreadMineBlock;
import com.yourname.radaraddon.minefield.BreadMineBoom;
import com.yourname.radaraddon.minefield.GhostMine;
import com.yourname.radaraddon.minefield.GhostMineBoom;
import com.yourname.radaraddon.minefield.GhostMinePulse;
import com.yourname.radaraddon.minefield.GhostMineSavedData;
import com.yourname.radaraddon.munitions.AiCombatMass;
import com.yourname.radaraddon.munitions.TaovHeBlast;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.vs2.WorldShipRayHit;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.PacketDistributor;

/**
 * Live adapter for LineChargeRun. Reads only loaded chunks (getChunkNow), blocks go through the destruction
 * service's exact-cell entry (protection / strike zones / CBC grief rules apply there), ships through VsPhysics.
 */
public final class LineChargeLevelWorld implements LineChargeWorld {
    /** How far below the rope the ground is searched before the rope counts as hanging over a drop. */
    static final int DROP_SEARCH=24;
    /** Blast display goes to players this close to the rope's middle. */
    static final double FX_RANGE=512;
    private final ServerLevel level;
    public LineChargeLevelWorld(ServerLevel level){this.level=level;}

    private LevelChunk chunk(int x,int z){
        return level.getChunkSource().getChunkNow(x>>4,z>>4);
    }
    /** Ground the rope rests on: solid collision or a fluid surface; leaves are passed through. */
    private boolean bearing(LevelChunk chunk,BlockPos pos){
        BlockState s=chunk.getBlockState(pos);
        if(s.isAir()||s.is(BlockTags.LEAVES))return false;
        if(!s.getFluidState().isEmpty())return true;
        return !s.getCollisionShape(level,pos).isEmpty();
    }

    @Override public double ground(double x,double z,double nearY){return ground(x,z,nearY,0L);}

    /**
     * Ground the rope rests on at a probe: the world's, or a VS ship's deck there when that is higher (UR77-2: the rope
     * lies over vehicles instead of through them; a hull rising past the step-up is a wall like any other). The ship
     * it was fired from is skipped. Only loaded ships through the destruction index, one shipyard ray each.
     */
    @Override public double ground(double x,double z,double nearY,long skipShip){
        int bx=Mth.floor(x),bz=Mth.floor(z);
        LevelChunk c=chunk(bx,bz);
        if(c==null)return Double.NaN;
        int base=Mth.floor(nearY);
        int top=Math.min(level.getMaxBuildHeight()-1,base+LineChargeGeometry.MAX_STEP_UP+1);
        int low=Math.max(level.getMinBuildHeight(),base-DROP_SEARCH);
        BlockPos.MutableBlockPos p=new BlockPos.MutableBlockPos(bx,top,bz);
        double g=low;
        // Solid at the top of the window: the column rises more than MAX_STEP_UP (a wall), reported as such.
        if(bearing(c,p))g=top+1;
        else for(int y=top-1;y>=low;y--){p.setY(y);if(bearing(c,p)){g=y+1;break;}}
        double from=top+1.5;
        for(Object ship:WeaponDestructionService.shipCandidates(level,new AABB(x-.5,g-.5,z-.5,x+.5,from,z+.5))){
            long id=VsPhysics.shipId(ship);
            if(id<=0||id==skipShip)continue;
            WorldShipRayHit hit=WorldShipRayClip.clipShip(level,id,new Vec3(x,from,z),new Vec3(x,g,z));
            if(hit!=null&&!hit.miss()&&hit.location().y>g)g=hit.location().y;
        }
        return g;
    }

    @Override public List<LineChargeTarget> targets(double minX,double minY,double minZ,double maxX,double maxY,double maxZ){
        List<LineChargeTarget> out=new ArrayList<>();
        for(Entity e:level.getEntities((Entity)null,new AABB(minX,minY,minZ,maxX,maxY,maxZ),e->e.isAlive()&&!e.isRemoved())){
            int kind;
            if(e instanceof NavalMineEntity)kind=LineChargeTarget.NAVAL_MINE;
            else if(e instanceof LivingEntity){
                if(e instanceof Player pl&&(pl.isCreative()||pl.isSpectator()))continue;
                kind=LineChargeTarget.LIVING;
            }else if(e.isPickable()&&!(e instanceof Projectile)&&!(e instanceof ItemEntity)&&!(e instanceof ExperienceOrb)&&!(e instanceof HangingEntity))kind=LineChargeTarget.VEHICLE;
            else continue;
            out.add(new LineChargeTarget(kind,e.getUUID(),e.getId(),e.getX(),e.getY(),e.getZ(),e.getBbWidth()*.5,e));
        }
        return out;
    }
    @Override public void damage(LineChargeLine line,LineChargeTarget target,double amount){
        if(amount<=0||!(target.handle instanceof Entity e)||!e.isAlive())return;
        Entity attacker=line.owner==null?null:level.getServer().getPlayerList().getPlayer(line.owner);
        e.hurt(level.damageSources().explosion(null,attacker),(float)amount);
    }
    @Override public void clearNavalMine(LineChargeLine line,LineChargeTarget mine){
        if(mine.handle instanceof NavalMineEntity m&&m.isAlive())m.hurt(level.damageSources().explosion(null,null),1);
    }
    @Override public List<LineChargeTarget> ships(double minX,double minY,double minZ,double maxX,double maxY,double maxZ){
        List<LineChargeTarget> out=new ArrayList<>();
        for(Object ship:WeaponDestructionService.shipCandidates(level,new AABB(minX,minY,minZ,maxX,maxY,maxZ))){
            long id=VsPhysics.shipId(ship);AABB b=VsPhysics.worldBounds(ship);
            if(id<=0||b==null)continue;
            Vec3 c=b.getCenter();
            out.add(new LineChargeTarget(LineChargeTarget.SHIP,null,id,c.x,c.y,c.z,0,b.minX,b.minY,b.minZ,b.maxX,b.maxY,b.maxZ,ship));
        }
        return out;
    }
    @Override public void punchShip(LineChargeLine line,LineChargeTarget ship,double x,double y,double z){
        if(com.yourname.radaraddon.eventplatform.EventPlatform.protectedHull(level,ship.id,line.launchShip,line.owner))return;
        // Same scale as TaovHeBlast.splashNearbyShips for one ship: AI health once, one HE impulse.
        AiCombatMass.onBurst(level,x,y,z,LineChargeGeometry.SHIP_POWER,null,ship.id);
        double hx=Mth.clamp(x,ship.minX,ship.maxX),hy=Mth.clamp(y,ship.minY,ship.maxY),hz=Mth.clamp(z,ship.minZ,ship.maxZ);
        Vec3 dir=new Vec3(hx-x,hy-y,hz-z);
        if(dir.lengthSqr()<1e-6)dir=new Vec3(0,1,0);
        TaovHeBlast.punchShip(level,ship.id,dir,TaovHeBlast.AGM1_IMPULSE);
    }
    @Override public List<LineChargeTarget> ghostMines(double minX,double minZ,double maxX,double maxZ){
        List<LineChargeTarget> out=new ArrayList<>();
        GhostMineSavedData data=GhostMineSavedData.get(level);
        for(int cx=Mth.floor(minX)>>4;cx<=Mth.floor(maxX)>>4;cx++)for(int cz=Mth.floor(minZ)>>4;cz<=Mth.floor(maxZ)>>4;cz++){
            var ids=data.byChunk.get(ChunkPos.asLong(cx,cz));
            if(ids==null)continue;
            for(int i=0;i<ids.size();i++){
                GhostMine m=data.byId.get(ids.getInt(i));
                if(m!=null)out.add(new LineChargeTarget(LineChargeTarget.GHOST_MINE,null,m.id,m.x,m.y,m.z,.25,m));
            }
        }
        return out;
    }
    @Override public void clearGhostMine(LineChargeLine line,LineChargeTarget mine){
        if(!(mine.handle instanceof GhostMine m))return;
        GhostMineSavedData data=GhostMineSavedData.get(level);
        if(data.byId.get(m.id)!=m)return;
        data.remove(m.id);
        GhostMineBoom.detonate(level,m);
        GhostMinePulse.syncAround(level,m.x,m.z);
    }
    /** A column's own surface is looked for this far below the rope's ground (the corridor's low side, a bank, a ditch). */
    static final int COLUMN_DROP=6;
    /** Ship cells read per column at most (all ships there together). */
    static final int SHIP_READS=6;

    /**
     * One corridor column, measured on its own (UR77-2, user 10-26 "怎么只炸一边": every column used the rope's ground,
     * so where the corridor sloped the low side lay below the three-cell scan and was never hit, and the high side was
     * cut at the rope's level inside the bank). From two cells above the rope's ground down to COLUMN_DROP below: the
     * first non-air cell is the column's top. Cells standing at or above the rope's ground (wire, walls, a bank's face)
     * take the obstacle dose, at most two, then the first cell below them takes the ground dose; a top below the rope's
     * ground is that column's ground and takes the ground dose. Water on top: no trench. Then a VS ship's cells there.
     */
    @Override public int column(LineChargeLine line,int x,int z,double ropeY,double groundY){
        LevelChunk c=chunk(x,z);
        if(c==null)return -1;
        int g=Mth.floor(groundY+1e-6); // first free cell above the rope's ground contact
        int reads=0,hits=0,y=Math.min(level.getMaxBuildHeight()-1,g+LineChargeGeometry.MAX_STEP_UP-1),floor=Math.max(level.getMinBuildHeight(),g-COLUMN_DROP);
        BlockPos.MutableBlockPos p=new BlockPos.MutableBlockPos(x,y,z);
        for(;y>=floor;y--){
            p.setY(y);reads++;
            BlockState s=c.getBlockState(p);
            if(s.isAir())continue;
            if(!s.getFluidState().isEmpty()&&s.getCollisionShape(level,p).isEmpty())return reads+ships(line,x,z,ropeY);
            break;
        }
        if(y<floor)return reads+ships(line,x,z,ropeY);
        for(;y>=g&&hits<2&&y>=floor;y--,hits++){p.setY(y);reads++;if(c.getBlockState(p).isAir())break;hit(c,p.immutable(),LineChargeGeometry.OBSTACLE_DOSE);}
        for(int k=0;k<2&&y>=floor;k++,y--){
            p.setY(y);reads++;
            BlockState s=c.getBlockState(p);
            if(s.isAir())continue;
            if(!s.getFluidState().isEmpty())break;
            hit(c,p.immutable(),LineChargeGeometry.SURFACE_DOSE);
            break;
        }
        return reads+ships(line,x,z,ropeY);
    }

    /**
     * VS ships in this column (not the launcher's): from two blocks above the rope down to three below, the first ship
     * cell takes the obstacle dose and the one under it the ground dose, through the destruction service's ship cells
     * (UR77-2, user 10-26 "注意和 VS 实体的适配"). Returns cells read.
     */
    private int ships(LineChargeLine line,int x,int z,double ropeY){
        int reads=0;
        for(Object ship:WeaponDestructionService.shipCandidates(level,new AABB(x,ropeY-3,z,x+1,ropeY+2,z+1))){
            if(reads>=SHIP_READS)break;
            long id=VsPhysics.shipId(ship);
            if(id<=0||id==line.launchShip)continue;
            int found=0;
            for(double wy=ropeY+2;wy>=ropeY-3&&found<2&&reads<SHIP_READS;wy-=1){
                Vec3 yard=VS2ReflectionHelper.worldPosToShipyard(ship,x+.5,wy,z+.5);
                if(yard==null)break;
                BlockPos cell=BlockPos.containing(yard);
                reads++;
                LevelChunk yc=level.getChunkSource().getChunkNow(cell.getX()>>4,cell.getZ()>>4);
                if(yc==null||yc.getBlockState(cell).isAir())continue;
                WeaponDestructionService.damageCell(level,cell,found==0?LineChargeGeometry.OBSTACLE_DOSE:LineChargeGeometry.SURFACE_DOSE,false,line.launchShip,line.owner);
                found++;
            }
        }
        return reads;
    }
    private void hit(LevelChunk c,BlockPos pos,double dose){
        BlockState s=c.getBlockState(pos);
        if(s.isAir()||!s.getFluidState().isEmpty()&&s.getCollisionShape(level,pos).isEmpty())return;
        if(s.getBlock() instanceof BreadMineBlock mine){BreadMineBoom.forceDetonate(level,pos,s,mine.kind);return;}
        if(s.getDestroySpeed(level,pos)<0)return;
        WeaponDestructionService.damageCell(level,pos,dose,false);
    }
    @Override public void announceBlast(LineChargeLine line){
        LineChargeBlastPacket packet=LineChargeBlastPacket.of(line);
        double mx=line.x(line.end*.5),mz=line.z(line.end*.5);
        for(ServerPlayer p:level.players()){
            if(Math.hypot(p.getX()-mx,p.getZ()-mz)>FX_RANGE)continue;
            LineChargeNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(()->p),packet);
        }
    }
}
