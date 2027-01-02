package com.yourname.radaraddon.turret;

import com.yourname.radaraddon.tank.TankNetwork;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.*;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.phys.Vec3;
import java.util.*;

public final class TurretGroupTool extends Item {
    public TurretGroupTool(){super(new Properties().stacksTo(1));}

    private static void hint(ServerPlayer p,String line){p.displayClientMessage(Component.literal(line),true);}

    @Override public InteractionResult onItemUseFirst(ItemStack stack,UseOnContext ctx){
        if(!(ctx.getPlayer() instanceof ServerPlayer p))return InteractionResult.SUCCESS;
        if(!p.mayBuild() || ctx.getHand()!=net.minecraft.world.InteractionHand.MAIN_HAND)return InteractionResult.FAIL;
        ServerLevel level=p.serverLevel();
        BlockPos hit=ctx.getClickedPos();
        var ring=TurretRingBlock.resolveMaster(level,hit);
        var rotor=TurretRotorBlock.resolveMaster(level,hit);
        CompoundTag tag=stack.getOrCreateTag();
        if((ring!=null || rotor!=null) && (!p.isShiftKeyDown() || !tag.contains("Base"))){
            if(ring!=null && ring.active()){hint(p,"请先收起炮塔");return InteractionResult.FAIL;}
            BlockPos base=rotor!=null?rotor:ring.getBlockPos();
            tag.putLong("Base",base.asLong());
            tag.putString("World",level.dimension().location().toString());
            tag.remove("Corner");
            tag.remove("Cells");
            var groups=ExistingBlockEntities.get(level,base) instanceof TurretRotorBlockEntity r?r.groups:ring.groups();
            tag.put("PitchGroups",PitchGroup.save(groups,false));
            tag.putBoolean("Rotor",rotor!=null);
            hint(p,"右键两个对角追加选区 · 潜行右键指定耳轴");
            return InteractionResult.SUCCESS;
        }
        if(!valid(p,tag,hit)){hint(p,"请先右键同一车体的静止座圈或内环");return InteractionResult.FAIL;}
        BlockPos origin=origin(tag);
        if(p.isShiftKeyDown()){
            if(tag.getLongArray("Cells").length==0){hint(p,"请先框选武器与防盾");return InteractionResult.FAIL;}
            tag.putLong("Pivot",hit.subtract(origin).asLong());
            int lower=0,upper=0;
            for(long l:tag.getLongArray("Cells")){
                var cell=origin.offset(BlockPos.of(l));
                var be=ExistingBlockEntities.get(level,cell);
                if(be instanceof com.yourname.radaraddon.bread.block.BreadHmgGun ||
                   be instanceof com.yourname.radaraddon.rcws.RcwsStationBlockEntity)lower++;
                else if(net.minecraftforge.registries.ForgeRegistries.BLOCKS.getKey(level.getBlockState(cell).getBlock()).getNamespace().equals("createbigcannons"))upper++;
            }
            var base=ExistingBlockEntities.get(level,BlockPos.of(tag.getLong("Base")));
            var rates=new java.util.LinkedHashMap<String,Integer>();
            float yawRate;
            if(base instanceof TurretRotorBlockEntity r){
                yawRate=r.turretSlewDps;
                for(var g:r.groups)rates.put(g.name,Math.round(g.slewDps));
            }else if(base instanceof TurretRingBlockEntity r){
                yawRate=r.turretSlewDps;
                for(var g:r.groups())rates.put(g.name,Math.round(g.slewDps));
            }else return InteractionResult.FAIL;
            TankNetwork.send(p,new GroupSetupPacket(hit.asLong(),lower>upper,Math.round(yawRate),rates));
        }else if(!tag.contains("Corner")){
            tag.putLong("Corner",hit.asLong());
            hint(p,"起点已选 · 再右键对角");
        }else{
            var start=BlockPos.of(tag.getLong("Corner"));
            tag.remove("Corner");
            if(!valid(p,tag,start)
               || (long)(Math.abs(start.getX()-hit.getX())+1)*(Math.abs(start.getY()-hit.getY())+1)*(Math.abs(start.getZ()-hit.getZ())+1)>4096){
                hint(p,"选区过大");return InteractionResult.FAIL;
            }
            Set<Long> cells=new LinkedHashSet<>();
            for(long l:tag.getLongArray("Cells"))cells.add(l);
            for(var at:BlockPos.betweenClosed(start,hit)){
                if(!level.isLoaded(at))continue;
                var state=level.getBlockState(at);
                if(state.isAir() || state.getBlock() instanceof TurretRotorBlock || state.getBlock() instanceof TurretRingPartBlock
                   || state.getBlock() instanceof TurretRingBlock)continue;
                cells.add(at.subtract(origin).asLong());
            }
            if(cells.size()>PitchGroup.CELLS){hint(p,"单组最多 384 格");return InteractionResult.FAIL;}
            tag.putLongArray("Cells",List.copyOf(cells));
            hint(p,"已选 "+cells.size()+" 格 · 可继续追加或潜行右键耳轴");
        }
        return InteractionResult.SUCCESS;
    }

    public static BlockPos origin(CompoundTag tag){
        return BlockPos.of(tag.getLong("Base")).above(tag.getBoolean("Rotor")?0:1);
    }

    private static boolean valid(ServerPlayer p,CompoundTag tag,BlockPos hit){
        ServerLevel level=p.serverLevel();
        BlockPos base=BlockPos.of(tag.getLong("Base"));
        if(!tag.contains("Base") || !tag.getString("World").equals(level.dimension().location().toString())
           || base.distSqr(hit)>48*48 || !level.isLoaded(base) || !level.isLoaded(hit)
           || !level.mayInteract(p,base) || !p.mayBuild())return false;
        Object ship=VsPhysics.shipAt(level,base);
        Vec3 at=ship==null?Vec3.atCenterOf(base):VsPhysics.pointToWorld(ship,Vec3.atCenterOf(base),false);
        return at!=null && at.distanceToSqr(p.position())<=48*48 && VsPhysics.shipId(ship)==VsPhysics.shipId(VsPhysics.shipAt(level,hit));
    }

    static void commit(ServerPlayer p,GroupSavePacket msg){
        var stack=p.getMainHandItem();
        var tag=stack.getTag();
        if(!(stack.getItem() instanceof TurretGroupTool) || tag==null || !tag.contains("Pivot") || p.isSpectator())return;
        var base=BlockPos.of(tag.getLong("Base"));
        var pivot=BlockPos.of(tag.getLong("Pivot"));
        if(!valid(p,tag,origin(tag).offset(pivot)) || msg.pivot()!=origin(tag).offset(pivot).asLong())return;
        var be=ExistingBlockEntities.get(p.serverLevel(),base);
        TurretRingBlockEntity ring=be instanceof TurretRingBlockEntity r?r:null;
        TurretRotorBlockEntity rotor=be instanceof TurretRotorBlockEntity r?r:null;
        if((rotor==null && ring==null)|| (ring!=null && ring.active()))return;
        List<PitchGroup> groups=new ArrayList<>(rotor!=null?rotor.groups:ring.groups());
        String name=msg.name().strip();
        if(name.isEmpty() || name.contains("§"))return;
        groups.removeIf(g->g.name.equals(name));
        if(!msg.delete()){
            Set<BlockPos> cells=new LinkedHashSet<>();
            for(long l:tag.getLongArray("Cells")){
                BlockPos cell=BlockPos.of(l);
                if(!valid(p,tag,origin(tag).offset(cell)))return;
                cells.add(cell);
            }
            if(groups.size()>=PitchGroup.LIMIT || cells.isEmpty() || cells.size()>PitchGroup.CELLS ||
               groups.stream().anyMatch(g->!Collections.disjoint(g.cells,cells))){
                hint(p,"编组重叠或超限 · 同名保存可替换");return;
            }
            if(msg.min() < -45 || msg.min()>0 || msg.max()<0 || msg.max()>85 ||
               Math.abs(msg.dx())>16 || Math.abs(msg.dy())>16 || Math.abs(msg.dz())>16)return;
            net.minecraft.core.Direction face=rotor!=null?rotor.rotorFacing():ring.ringFacing();
            for(var offset:cells){
                var state=p.serverLevel().getBlockState(origin(tag).offset(offset));
                var prop=net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING;
                if(state.hasProperty(prop) && state.getValue(prop).getAxis().isHorizontal() &&
                        net.minecraftforge.registries.ForgeRegistries.BLOCKS.getKey(state.getBlock()).getPath().contains("barrel")){
                    face=state.getValue(prop);
                    break;
                }
            }
            groups.add(new PitchGroup(name,msg.lower(),cells,Vec3.atLowerCornerOf(pivot).add(msg.dx()*.5,msg.dy()*.5,msg.dz()*.5),
                msg.min(),msg.max(),face));
            groups.get(groups.size()-1).slewDps=PitchGroup.pitchSpeed(msg.pitchRate());
            if(rotor!=null)rotor.turretSlewDps=PitchGroup.yawSpeed(msg.yawRate());
            else ring.turretSlewDps=PitchGroup.yawSpeed(msg.yawRate());
        }
        if(rotor!=null)rotor.groups=List.copyOf(groups);
        else ring.groups=List.copyOf(groups);
        be.setChanged();
        tag.put("PitchGroups",PitchGroup.save(groups,false));
        tag.remove("Cells");tag.remove("Corner");tag.remove("Pivot");
        hint(p,"已更新编组 · "+name);
    }
}
