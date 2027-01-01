package com.yourname.radaraddon.company;

import com.yourname.radaraddon.campaign.DailyTrenchSite;
import com.yourname.radaraddon.campaign.DailyWorksDesign;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.LongTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Survey the entire footprint before the first edit. Only the undo pages survive a restart. */
final class MissionWorkPlan {
    static final int BLOCKED=-1, WAIT=0, DONE=1;
    private static final int BELOW=16, MAX_SLOPE=18;
    private static final Map<String,List<Column>> DESIGNS=new HashMap<>();

    private static final class Column {
        final int x,z;
        final BlockState[] cells=new BlockState[46]; // relative -3 .. +42
        int high=-1, low=-1, board=Integer.MIN_VALUE;
        Column(int x,int z) { this.x=x; this.z=z; }
        BlockState at(int dy) { return dy < -3 || dy > 42 ? null : cells[dy+3]; }
    }

    private static List<Column> design(String role) {
        Map<Integer,Column> rows=new LinkedHashMap<>();
        boolean trench=role.equals("CAS_TRENCH");
        DailyWorksDesign.Sink sink=(x,y,z,state,core)->{
            Column c=rows.computeIfAbsent(x*128+z,k->new Column(x,z));
            c.cells[y+3]=state;
            c.low=Math.min(c.low,y);
            c.high=Math.max(c.high,y);
            if (trench && core) c.board=y;
        };
        if (trench) MissionTrench.visit(sink);
        else {
            DailyWorksDesign.visit(role,sink);
            if (DailyWorksDesign.battery(role)) {
                int pad=DailyWorksDesign.padRadius(role);
                for (int x=-pad;x<=pad;x++) for (int z=-pad;z<=pad;z++) {
                    int key=x*128+z;
                    if (!rows.containsKey(key)) rows.put(key,new Column(x,z));
                    rows.get(key).high=9;
                }
            }
        }
        return List.copyOf(rows.values());
    }

    private record Edit(BlockPos pos, BlockState old, BlockState state) {}
    private final MissionEntityRecord record;
    private final List<Column> columns;
    private final List<Edit> edits=new ArrayList<>();
    private final List<Long> seats=new ArrayList<>();
    private final int x,z;
    private final boolean trench;
    private final int[] tops, grounds;
    private int low=Integer.MAX_VALUE, high=Integer.MIN_VALUE, root, surveyed, planned, written;
    private MissionWorkJournal log;

    MissionWorkPlan(MissionEntityRecord record, BlockPos at) {
        this.record=record;
        trench=record.role.equals("CAS_TRENCH");
        columns=DESIGNS.computeIfAbsent(record.role,MissionWorkPlan::design);
        x=at.getX();
        z=at.getZ();
        tops=new int[columns.size()];
        grounds=new int[columns.size()];
    }

    private int survey(DailyTrenchSite site,Column col) {
        int wx=x+col.x,wz=z+col.z;
        int top=site.surface(wx,wz);
        if (top==Integer.MIN_VALUE) return WAIT;
        if (top==Integer.MAX_VALUE || !site.allowed(wx,wz)) return BLOCKED;
        boolean canopy=false;
        for (int y=top;y>top-36;y--) {
            BlockState old=site.read(new BlockPos(wx,y,wz));
            if (old==null) return WAIT;
            if (DailyTrenchSite.soil(old)) {
                low=Math.min(y,low);
                high=Math.max(y,high);
                if (high-low>(trench?2:MAX_SLOPE)) return BLOCKED;
                tops[surveyed]=top;
                grounds[surveyed]=y;
                return DONE;
            }
            canopy|=DailyTrenchSite.foliage(old);
            if (!DailyTrenchSite.vegetation(old,canopy)) return BLOCKED;
        }
        return BLOCKED;
    }

    private boolean excluded(BlockPos p) {
        return record.memory.getList("reserved",Tag.TAG_LONG).contains(LongTag.valueOf(p.asLong()));
    }

    private int column(DailyTrenchSite site,Column c) {
        int wx=x+c.x,wz=z+c.z, ground=grounds[planned],top=tops[planned];
        int end=Math.max(top-root,trench ? c.high+2 : c.high);
        boolean canopy=false;
        // Read top down, including the first solid support. Reverse for placement.
        int start=edits.size();
        for (int y=end;y>=-BELOW;y--) {
            BlockPos p=new BlockPos(wx,root+y,wz);
            BlockState old=site.read(p);
            if (old==null) return WAIT;
            boolean soil=DailyTrenchSite.soil(old);
            if (y<c.low && soil) {
                java.util.Collections.reverse(edits.subList(start,edits.size()));
                if (c.board!=Integer.MIN_VALUE) seats.add(new BlockPos(wx,root+c.board+1,wz).asLong());
                return DONE;
            }
            canopy|=DailyTrenchSite.foliage(old);
            if (excluded(p) || old.hasBlockEntity() || !old.getFluidState().isEmpty()
                    || !soil && !DailyTrenchSite.vegetation(old,canopy)) return BLOCKED;
            BlockState want=c.at(y);
            if (want==null) {
                if (y>=0) want=Blocks.AIR.defaultBlockState();
                else if (soil) continue;
                else want=(trench?Blocks.DIRT:Blocks.ANDESITE).defaultBlockState();
            }
            if (old==want || old.isAir() && want.isAir()) continue;
            if (!site.editable(p,old)) return BLOCKED;
            if (trench && y+root<=ground && want.isAir()) {
                for (Direction dir:Direction.Plane.HORIZONTAL) {
                    BlockState wall=site.read(p.relative(dir));
                    if (wall==null) return WAIT;
                    if (wall.hasBlockEntity() || !wall.getFluidState().isEmpty()) return BLOCKED;
                }
            }
            edits.add(new Edit(p,old,want));
        }
        return BLOCKED;
    }

    int step(DailyTrenchSite site, MissionWorkBudget budget) {
        while (surveyed<columns.size()) {
            if (!budget.available()) return WAIT;
            int result=survey(site,columns.get(surveyed));
            if (result!=DONE) return result;
            surveyed++;
        }
        root=1+Math.floorDiv(low+high,2);
        if (!site.fits(root,trench?6:Math.max(10,DailyWorksDesign.height(record.role)))) return BLOCKED;
        while (planned<columns.size()) {
            if (!budget.available()) return WAIT;
            int checkpoint=edits.size();
            int result=column(site,columns.get(planned));
            if (result!=DONE) {
                edits.subList(checkpoint,edits.size()).clear();
                return result;
            }
            planned++;
        }
        if (trench && seats.isEmpty()) return BLOCKED;
        record.pos=new Vec3(x,root,z);
        if (log==null) log=new MissionWorkJournal(record.memory);
        while (written<edits.size()) {
            if (!budget.available()) return WAIT;
            Edit e=edits.get(written);
            BlockState now=site.read(e.pos);
            if (now==null) return WAIT;
            BlockPos prev=written==0?null:edits.get(written-1).pos;
            if ((prev==null || prev.getX()!=e.pos.getX() || prev.getZ()!=e.pos.getZ() || budget.writes==0)
                    && !site.allowed(e.pos.getX(),e.pos.getZ())) return BLOCKED;
            if (now!=e.old || excluded(e.pos) || !site.editable(e.pos,now)
                    || !e.state.isAir() && site.occupied(e.pos)) return BLOCKED;
            if (!site.write(e.pos,e.state)) return BLOCKED;
            log.record(e.pos,now,e.state);
            budget.writes++;
            written++;
        }
        if (trench) record.memory.putLongArray(MissionTrench.SEATS,seats);
        return DONE;
    }
}
