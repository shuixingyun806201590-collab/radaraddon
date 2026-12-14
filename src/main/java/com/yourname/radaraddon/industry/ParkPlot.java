package com.yourname.radaraddon.industry;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import com.yourname.radaraddon.campaign.*;

record ParkPlot(BlockPos front, Direction facing, int type, long expires) {
    BlockPos at(int x,int y,int z) {
        return front.relative(facing,z).relative(facing.getClockWise(),x).above(y);
    }
    BlockPos core() { return at(2,1,0); }
    int city(ServerLevel l) { return IndustrialDistrict.held(l,front.getX(),front.getZ()); }

    String validate(ServerPlayer p,Park park) {
        var l=p.serverLevel();
        if(l.getGameTime()>expires || !front.closerThan(p.blockPosition(),9)) return "预览已过期或距离过远，请重新选址";
        if(park.buildings.size()>=Park.LIMIT) return "园区已满";
        int city=city(l);
        if(city<0) return "需要在已占领的城市辖区内选址";
        if(!park.buildings.isEmpty()) {
            if(park.city!=city) return "请在原园区辖区内扩建";
            if(!BlockPos.of(park.buildings.get(0).core).closerThan(core(),96)) return "请在首栋建筑 96 格内扩建";
        }
        if(l.isOutsideBuildHeight(front) || l.isOutsideBuildHeight(front.above(7))) return "超出建筑高度";
        for(int z=0;z<=10;z++) for(int x=-4;x<=4;x++) {
            var base=at(x,0,z);
            if(!CampaignChunks.loaded(l,base) || !l.getWorldBorder().isWithinBounds(base) ||
                    !l.mayInteract(p,base)) return "地块未加载或受保护";
            if(IndustrialDistrict.held(l,base.getX(),base.getZ())!=city) return "厂区跨越辖区边界";
            if(!l.getBlockState(base.below()).isFaceSturdy(l,base.below(),Direction.UP)) return "请先整平地基 "+base.below().toShortString();
            for(int y=0;y<=7;y++) {
                var q=base.above(y);
                if(!l.getBlockState(q).isAir()) return "请清理施工范围 "+q.toShortString();
            }
        }
        if(!l.getEntities((net.minecraft.world.entity.Entity)null,new AABB(at(-4,0,0)).minmax(new AABB(at(4,7,10))),e->!e.isSpectator()).isEmpty())
            return "施工范围有实体，请先移开";
        return "";
    }
    void preview(ServerPlayer p) {
        for(int z=0;z<=10;z++) for(int x=-4;x<=4;x++) if(Math.abs(x)==4 || z==0 || z==10) {
            var q=at(x,0,z);
            p.serverLevel().sendParticles(p,ParticleTypes.END_ROD,true,q.getX()+.5,q.getY()+.3,q.getZ()+.5,2,0,.15,0,0);
        }
    }
    Block material(int x,int y,int z) {
        int a=Math.abs(x);
        boolean wall=a==4 || z==0 || z==10;
        Block stripe=type==0?Blocks.ORANGE_CONCRETE:type==1?Blocks.CYAN_CONCRETE:Blocks.YELLOW_CONCRETE;
        if(y==0) return a==2 && z<9?Blocks.SMOOTH_STONE:Blocks.POLISHED_ANDESITE;
        if(y==7) {
            if(type==0 && z>=8 && a==2) return Blocks.BRICKS;
            return a==0 && z>=3 && z<=7?Blocks.GLASS:null;
        }
        if(y==6) return a==0 && z>=3 && z<=7?Blocks.GLASS:Blocks.DEEPSLATE_TILES;
        if(!wall) {
            if(a==3 && z==8 && y<=2 && type==2) return Blocks.OAK_PLANKS;
            if(a==3 && z==8 && y==1 && type==0) return Blocks.BRICKS;
            if(a==3 && z%3==0 && y==5) return Blocks.SHROOMLIGHT;
            return null;
        }
        if(a==4 && z%5==0) return Blocks.POLISHED_DEEPSLATE;
        if(y==5) return stripe;
        if(z==0 && a<=1 && y<=3) return null;
        if(z==0 && x==2 && y==1) return Industry.CONSOLE.get();
        if(z==0 && y==4 && a<=1) return Blocks.POLISHED_DEEPSLATE;
        if(y==3 || y==4) return z==0?Blocks.SMOOTH_STONE:Blocks.GRAY_STAINED_GLASS;
        return y==1?Blocks.STONE_BRICKS:Blocks.LIGHT_GRAY_CONCRETE;
    }
    boolean build(ServerPlayer p) {
        var l=p.serverLevel();
        var snapshots=new ArrayList<net.minecraftforge.common.util.BlockSnapshot>();
        Map<BlockPos,BlockState> before=new LinkedHashMap<>();
        for(int y=0;y<=7;y++) for(int z=0;z<=10;z++) for(int x=-4;x<=4;x++) {
            Block block=material(x,y,z);
            if(block==null) continue;
            var q=at(x,y,z);
            snapshots.add(net.minecraftforge.common.util.BlockSnapshot.create(l.dimension(),l,q,2));
            var old=l.getBlockState(q);
            if(!old.isAir() || !l.setBlock(q,block.defaultBlockState(),2)) {
                before.forEach((pos,state)->l.setBlock(pos,state,2));
                return false;
            }
            before.put(q,old);
        }
        if(net.minecraftforge.event.ForgeEventFactory.onMultiBlockPlace(p,snapshots,Direction.UP)) {
            before.forEach((pos,state)->l.setBlock(pos,state,2));
            return false;
        }
        return true;
    }
}
