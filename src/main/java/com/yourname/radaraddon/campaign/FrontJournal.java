package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.front.FrontEdge;
import com.yourname.radaraddon.campaign.front.FrontPlan;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.SnowyDirtBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;

/** A placement already surveyed. Only the unconsumed tail goes in the save. */
final class FrontJournal {
    static final int WRITE_LIMIT=128;
    final long id;
    final int strip,side,part;
    final List<CampaignVillageWrite> writes=new ArrayList<>();
    // NBT does not store the major axis. Narrow the possibilities once on load.
    private static final int X=1, Z=2;
    private int axes=X|Z;
    int cursor;
    boolean waiting;
    java.util.function.Consumer<CampaignVillageWrite> record;
    FrontSite site;
    FrontJournal(long id,int strip,int side,int part) {
        this.id=id; this.strip=strip; this.side=side; this.part=part;
    }
    boolean belongs(FrontEdge edge) {
        long start=(long)strip*32;
        return (axes & (edge.alongX()?X:Z))!=0 && edge.key(strip,side,FrontPlan.bandFor(part))==id
                && start>=edge.lo() && start+32<=edge.hi();
    }

    boolean stillInside(CampaignSavedData d,CampaignCityData cd,FrontEdge edge,BlockPos p) {
        int x=p.getX(),z=p.getZ(),k=edge.major(x,z);
        if(Math.floorDiv(k,32)!=strip || (edge.minor(x,z)-edge.at(k))*side<=0)return false;
        // The same two towns can still share the strip after a third district clips a flank.
        return FrontSurvey.inDistrict(d,cd,edge,side,x,z);
    }

    // Removing a lower plant half also clears its upper half through updateShape.
    // Consume only redundant vegetation removals, never a replacement or an excavation.
    static boolean cleared(CampaignVillageWrite item,BlockState observed) {
        if(!observed.isAir() || !item.placed().isAir())return false;
        BlockState expected=item.expected();
        return expected.is(Blocks.SNOW) || ((expected.is(Blocks.TALL_GRASS)||expected.is(Blocks.LARGE_FERN))
                && expected.getValue(DoublePlantBlock.HALF)==DoubleBlockHalf.UPPER);
    }

    static boolean matches(BlockState expected,BlockState observed) {
        if(observed.equals(expected))return true;
        // A snow layer removed earlier in this journal updates the soil directly underneath.
        return expected.getBlock() instanceof SnowyDirtBlock && expected.getValue(SnowyDirtBlock.SNOWY)
                && expected.setValue(SnowyDirtBlock.SNOWY,false).equals(observed);
    }

    boolean place(ServerLevel l,CampaignSavedData d,long until,FrontEdge edge,CampaignCityData cd) {
        return place(l,d,until,edge,cd,WRITE_LIMIT);
    }

    boolean place(ServerLevel l,CampaignSavedData d,long until,FrontEdge edge,CampaignCityData cd,int budget) {
        waiting=false;
        Set<Long> changed=new HashSet<>();
        try {
            int end=Math.min(writes.size(),cursor+Math.min(WRITE_LIMIT,budget));
            while(cursor<end && System.nanoTime()<until) {
                var item=writes.get(cursor);
                BlockPos p=item.pos();
                if(l.isOutsideBuildHeight(p) || !l.getWorldBorder().isWithinBounds(p) || !stillInside(d,cd,edge,p)){
                    site=null;cursor=writes.size();return true;
                }
                var old=CampaignVillages.state(l,p);
                if(old==null || !FrontSurvey.loaded(l,p.getX(),p.getZ())){waiting=true;return false;}
                if(cleared(item,old)){cursor++;continue;}
                if(!matches(item.expected(),old) || !FrontSurvey.canClear(l,d,p,old,edge.drill())){
                    // Do not clear or repair a changed site, even after unloading.
                    site=null;cursor=writes.size();return true;
                }
                if(!l.getEntitiesOfClass(LivingEntity.class,new AABB(p).inflate(1.5,2,1.5),
                        entity->entity.isAlive()&&!entity.isSpectator()).isEmpty()){
                    waiting=true;return false;
                }
                cursor++;
                if(l.setBlock(p,item.placed(),record==null?2:2|16)){
                    if(record!=null)record.accept(new CampaignVillageWrite(p,old,item.placed(),false));
                    changed.add(ChunkPos.asLong(p.getX()>>4,p.getZ()>>4));
                }else if(site!=null){site=null;cursor=writes.size();return true;}
            }
            return cursor>=writes.size();
        } finally {
            for(long key:changed)CampaignFarPreparation.changed(l,ChunkPos.getX(key),ChunkPos.getZ(key));
        }
    }

    CompoundTag save(){
        CompoundTag tag=new CompoundTag();
        tag.putLong("id",id);tag.putInt("strip",strip);tag.putInt("side",side);tag.putInt("part",part);
        ListTag tail=new ListTag();
        for(int i=cursor;i<writes.size();i++){
            var w=writes.get(i);
            CompoundTag t=new CompoundTag();
            t.putLong("p",w.pos().asLong());
            t.put("before",NbtUtils.writeBlockState(w.expected()));
            t.put("after",NbtUtils.writeBlockState(w.placed()));
            tail.add(t);
        }
        if(site!=null)tag.put("site",site.save());
        tag.put("tail",tail);return tag;
    }

    private static boolean known(CompoundTag state) {
        if(!state.contains("Name",Tag.TAG_STRING))return false;
        ResourceLocation id=ResourceLocation.tryParse(state.getString("Name"));
        return id!=null && BuiltInRegistries.BLOCK.containsKey(id);
    }

    static FrontJournal load(CompoundTag tag) {
        if(!tag.contains("id",Tag.TAG_LONG) || !tag.contains("strip",Tag.TAG_INT)
                || !tag.contains("side",Tag.TAG_INT) || !tag.contains("part",Tag.TAG_INT))return null;
        var j=new FrontJournal(tag.getLong("id"),tag.getInt("strip"),tag.getInt("side"),tag.getInt("part"));
        ListTag tail=tag.getList("tail",Tag.TAG_COMPOUND);
        if(Math.abs(j.side)!=1 || FrontPlan.bandFor(j.part)<0 || tail.isEmpty() || tail.size()>2048)return null;
        var blocks=BuiltInRegistries.BLOCK.asLookup();
        for(Tag raw:tail) {
            CompoundTag t=(CompoundTag)raw;
            if(!t.contains("p",Tag.TAG_LONG) || !t.contains("before",Tag.TAG_COMPOUND)
                    || !t.contains("after",Tag.TAG_COMPOUND))return null;
            BlockPos pos=BlockPos.of(t.getLong("p"));
            if(Math.floorDiv(pos.getX(),32)!=j.strip)j.axes&=~X;
            if(Math.floorDiv(pos.getZ(),32)!=j.strip)j.axes&=~Z;
            if(j.axes==0)return null;
            CompoundTag from=t.getCompound("before"),to=t.getCompound("after");
            if(!known(from)||!known(to))return null;
            var before=NbtUtils.readBlockState(blocks,from);
            var after=NbtUtils.readBlockState(blocks,to);
            // Vanilla can silently return air or default properties for malformed input.
            if(!NbtUtils.writeBlockState(before).equals(from)||!NbtUtils.writeBlockState(after).equals(to)
                    ||before.hasBlockEntity()||!before.getFluidState().isEmpty()
                    ||after.hasBlockEntity()||!after.getFluidState().isEmpty())return null;
            j.writes.add(new CampaignVillageWrite(pos,before,after,false));
        }
        if(j.part==16 && tag.contains("site",Tag.TAG_COMPOUND)){
            FrontSite site=FrontSite.load(tag.getCompound("site"));
            if(site!=null && site.id==j.id && site.side==j.side && site.strip==j.strip && site.damage()==0)
                j.site=site;
        }
        return j;
    }
}
