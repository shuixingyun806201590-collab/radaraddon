package com.yourname.radaraddon.company;

import com.yourname.radaraddon.campaign.CampaignChunks;
import com.yourname.radaraddon.campaign.DailySpawnBudget;
import com.yourname.radaraddon.campaign.DailyDefense;
import com.yourname.radaraddon.dhground.DhGroundServer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/** The journal contains only blocks we placed into air. Never remove a replacement. */
final class MissionWorks {
    private MissionWorks() {}

    static boolean deploy(ServerLevel l, MissionSpawnLedger b, MissionEntityRecord r) {
        if (r.state != MissionEntityState.PENDING) return true;
        return DailySpawnBudget.place(l, r.role, () -> {
            int offset=r.memory.getInt("sample");
            for (int n=0;n<4;n++) {
                int index=(offset+n)%129;
                int x=(int)r.targetPos.x+(int)Math.round(Math.cos(index*2.39996)*Math.sqrt(index*8));
                int z=(int)r.targetPos.z+(int)Math.round(Math.sin(index*2.39996)*Math.sqrt(index*8));
                if (Math.abs(x-b.x)>39 || Math.abs(z-b.z)>39) continue;
                boolean overlap=false;
                for (var fixed:b.records) if (fixed!=r && !fixed.mobile()
                        && Math.max(Math.abs(fixed.pos.x-x), Math.abs(fixed.pos.z-z)) < 18) { overlap=true;break; }
                if (overlap) continue;
                int y=seat(l,x,z);
                if (y==Integer.MIN_VALUE) continue;
                r.pos=new Vec3(x,y,z);
                if (!install(l,r)) { r.pos=r.targetPos; continue; }
                r.observe(MissionEntityState.SPAWNED,1);
                DhGroundServer.missionPatch(l,x,z);
                return true;
            }
            r.memory.putInt("sample",offset+4);
            if (offset >= 128) b.failed=true;
            return false;
        });
    }

    private static int seat(ServerLevel l, int x, int z) {
        int high=Integer.MIN_VALUE, low=Integer.MAX_VALUE;
        for(int i=-8;i<=8;i++) for(int j=-8;j<=8;j++) {
            var c=l.getChunkSource().getChunkNow((x+i)>>4,(z+j)>>4);
            if(c==null) return Integer.MIN_VALUE;
            int y=c.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,(x+i)&15,(z+j)&15);
            var p=new BlockPos(x+i,y,z+j);
            var floor=c.getBlockState(p);
            if (y<l.getMinBuildHeight() || y+12>=l.getMaxBuildHeight() || !floor.getFluidState().isEmpty()
                    || !floor.isFaceSturdy(l,p,Direction.UP) || floor.hasBlockEntity()) return Integer.MIN_VALUE;
            high=Math.max(high,y); low=Math.min(low,y);
            if(high-low>3) return Integer.MIN_VALUE;
        }
        for(int i=-8;i<=8;i++) for(int j=-8;j<=8;j++) {
            var c=l.getChunkSource().getChunkNow((x+i)>>4,(z+j)>>4);
            if (c==null) return Integer.MIN_VALUE;
            int top=c.getHeight(Heightmap.Types.WORLD_SURFACE,(x+i)&15,(z+j)&15);
            if(top>high && !c.getBlockState(new BlockPos(x+i,top,z+j)).canBeReplaced()) return Integer.MIN_VALUE;
        }
        return high+1;
    }

    private static boolean install(ServerLevel l,MissionEntityRecord r) {
        var log = new ListTag();
        r.memory.put("placed",log);
        BlockPos root=r.root();
        boolean defense=DailyDefense.state(r.role)!=null;
        if (defense && !DailyDefense.install(l,r)) return false;
        boolean trench=r.role.equals("CAS_TRENCH");
        int pad=trench?2:6;
        for (int i=-pad;i<=pad;i++) for (int j=-pad;j<=pad;j++) {
            for(int k=1;k<=3;k++) {
                var p=root.offset(i,-k,j);
                if (!l.getBlockState(p).isAir()) break;
                place(l,p,Blocks.ANDESITE,log);
            }
        }
        if (defense) return true;
        if (trench) {
            for(int i=-7;i<=7;i++) for(int z:new int[]{-2,2}) if(i!=3)
                place(l,root.offset(i,0,z),Math.abs(i)%4==0?Blocks.STRIPPED_SPRUCE_LOG:Blocks.PACKED_MUD,log);
        } else if (r.role.equals("BASE_FUEL")) {
            for (int i=-4;i<=4;i++) for (int j=-4;j<=4;j++) if (i*i+j*j<=18)
                for (int k=0;k<=6;k++) if (k==6 || i*i+j*j>=10)
                    place(l,root.offset(i,k,j),k==5?Blocks.RED_TERRACOTTA:k==0 || k==6?Blocks.POLISHED_DEEPSLATE:Blocks.SMOOTH_STONE,log);
        } else {
            int length=r.role.equals("BASE_STORE")?6:4;
            for(int i=-length;i<=length;i++) for(int j=-4;j<=4;j++) {
                int roof=4+(4-Math.abs(j))/2;
                for(int k=0;k<=roof;k++) {
                    if(k==roof) place(l,root.offset(i,k,j),Blocks.DEEPSLATE_TILES,log);
                    else if((Math.abs(i)==length || Math.abs(j)==4) && !(i==-length && Math.abs(j)<2 && k<3))
                        place(l,root.offset(i,k,j),i%3==0?Blocks.POLISHED_ANDESITE:Blocks.LIGHT_GRAY_TERRACOTTA,log);
                    else if(k==0 && i%2==0 && Math.abs(j)==2) place(l,root.offset(i,k,j),Blocks.SPRUCE_PLANKS,log);
                }
            }
        }
        return !log.isEmpty();
    }

    private static void place(ServerLevel l, BlockPos p, Block block, ListTag log) {
        if(!l.getBlockState(p).isAir() || !l.setBlock(p,block.defaultBlockState(),Block.UPDATE_CLIENTS)) return;
        CompoundTag t=new CompoundTag();
        t.putLong("pos",p.asLong());
        t.putString("type",net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(block).toString());
        log.add(t);
    }

    private static boolean original(ServerLevel l,CompoundTag t,BlockPos p) {
        BlockState s=l.getBlockState(p);
        return !s.hasBlockEntity() && net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString().equals(t.getString("type"));
    }

    static void inspect(ServerLevel level,MissionEntityRecord r) {
        if (r.dead() || r.mobile() || r.state==MissionEntityState.PENDING) return;
        BlockState component = DailyDefense.state(r.role);
        if (component!=null) {
            if (!CampaignChunks.loaded(level,r.root())) { r.observe(MissionEntityState.UNLOADED_ALIVE,0); return; }
            var be = level.getBlockEntity(r.root());
            if (be!=null && be.getBlockState().is(component.getBlock()) && be.getPersistentData().hasUUID("DailyUnit")
                    && r.recordId.equals(be.getPersistentData().getUUID("DailyUnit"))) r.observe(MissionEntityState.SPAWNED,r.health);
            else r.observe(MissionEntityState.DESTROYED,0);
            return;
        }
        var log=r.memory.getList("placed", Tag.TAG_COMPOUND);
        int total=0,standing=0;
        for (var entry:log) {
            CompoundTag t=(CompoundTag)entry;
            var pos=BlockPos.of(t.getLong("pos"));
            if (!CampaignChunks.loaded(level,pos)) { r.observe(MissionEntityState.UNLOADED_ALIVE,0); return; }
            if (pos.getY()<r.root().getY()) continue;
            total++;
            if (original(level,t,pos)) standing++;
        }
        if (total<1) return;
        float hp=(float)standing/total;
        r.observe(hp<=.70f?MissionEntityState.DESTROYED:MissionEntityState.SPAWNED,hp);
    }

    static boolean remove(ServerLevel l,MissionEntityRecord r) {
        if (DailyDefense.state(r.role)!=null && r.state!=MissionEntityState.PENDING) {
            for(int dx=-8;dx<=8;dx+=8) for(int dz=-8;dz<=8;dz+=8)
                if (!CampaignChunks.loaded(l,r.root().offset(dx,0,dz))) return false;
            DailyDefense.remove(l,r);
        }
        var log=r.memory.getList("placed",Tag.TAG_COMPOUND);
        int remaining=256;
        for(int i=log.size()-1;i>=0 && remaining-- >0;i--) {
            var t=log.getCompound(i);
            var pos=BlockPos.of(t.getLong("pos"));
            if(!CampaignChunks.loaded(l,pos)) return false;
            if(original(l,t,pos)) l.setBlock(pos,Blocks.AIR.defaultBlockState(),Block.UPDATE_CLIENTS);
            log.remove(i);
        }
        if(!log.isEmpty()) return false;
        DhGroundServer.missionPatch(l,r.root().getX(),r.root().getZ());
        return true;
    }
}
