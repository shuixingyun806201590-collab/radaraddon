package com.yourname.radaraddon.campaign;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Low defensive works follow actual seated roots, never the proposed battery offsets. No weapons, roads or inventories are created. */
public final class CampaignFortifications {
    public static final int RESERVE_RADIUS=14;
    private CampaignFortifications() {}
    static boolean eligible(CampaignKind kind){return kind==CampaignKind.PAC2||kind==CampaignKind.PAC3||kind==CampaignKind.ASM||kind==CampaignKind.RADAR||kind==CampaignKind.CIWS;}
    private static String key(CampaignNode n,CampaignUnit u){BlockPos p=BlockPos.containing(u.pos),a=BlockPos.containing(n.pos);return n.id+":"+a.getX()+":"+a.getZ()+":"+p.getX()+":"+p.getZ();}
    private static void finish(CampaignBatterySite s){s.writes.clear();s.cursor=0;s.complete=true;}
    /** True claims this tick's only scenery allowance (64 writes or one planning pass). */
    static boolean tick(ServerLevel l,CampaignSavedData campaign,CampaignVillageData data){
        List<CampaignUnit> units=new ArrayList<>(campaign.units.values());if(units.isEmpty())return false;
        // Retired/moved/retyped components never finish a stale old journal; keep only ownership and the completion marker.
        if(campaign.clock%200==0)for(var e:data.batteries.entrySet())if(!e.getValue().complete){
            boolean present=false;for(CampaignUnit u:units){CampaignNode n=campaign.nodes.get(u.node);if(n!=null&&u.alive()&&!u.retired&&eligible(u.kind)&&key(n,u).equals(e.getKey())&&u.kind.name().equals(e.getValue().kind)&&BlockPos.containing(u.pos).asLong()==e.getValue().root){present=true;break;}}
            if(!present){finish(e.getValue());data.setDirty();}
        }
        int start=(int)Math.floorMod(campaign.clock/20,units.size());
        for(int i=0;i<units.size();i++){
            CampaignUnit u=units.get((start+i)%units.size());CampaignNode n=campaign.nodes.get(u.node);
            if(n==null||n.disabled||!n.placed||n.placing||!u.alive()||u.retired||!eligible(u.kind)||!n.blocks.containsValue(u.id)||CampaignBases.nearFlat(l,u.pos)>320)continue;
            CampaignBatterySite site=data.batteries.get(key(n,u));
            if(site==null){site=new CampaignBatterySite();site.node=n.id;site.anchor=BlockPos.containing(n.pos).asLong();site.root=BlockPos.containing(u.pos).asLong();site.kind=u.kind.name();data.batteries.put(key(n,u),site);data.setDirty();}
            if(site.complete)continue;
            if(site.root!=BlockPos.containing(u.pos).asLong()||!site.kind.equals(u.kind.name())){finish(site);data.setDirty();continue;}
            if(site.cursor<site.writes.size()){
                if(CampaignVillages.state(l,site.writes.get(site.cursor).pos())==null)continue;
                if(!CampaignBudget.take())return true;place(l,campaign,u,data,site);return true;
            }
            if(campaign.clock<site.retry||campaign.clock%20!=0)continue;
            if(!CampaignBudget.take())return true;plan(l,campaign,n,u,data,site);return true;
        }
        return false;
    }
    private static void plan(ServerLevel l,CampaignSavedData campaign,CampaignNode n,CampaignUnit u,CampaignVillageData data,CampaignBatterySite site){
        BlockPos root=BlockPos.of(site.root);if(CampaignVillages.state(l,root)==null){site.retry=campaign.clock+100;data.setDirty();return;}
        boolean sensor=u.kind==CampaignKind.RADAR||u.kind==CampaignKind.CIWS;
        int q=switch(CampaignBases.componentFacing(l,root,CampaignBases.preferredFacing(l,campaign,n,u))){case NORTH->0;case EAST->1;case WEST->3;default->2;};site.quarter=q;
        var cells=CampaignBatteryLayout.fortificationCells(CampaignBases.extent(u.kind),CampaignBases.padRadius(u.kind),sensor);
        Map<Long,Integer> floors=new HashMap<>();Set<Long> blocked=new HashSet<>();Map<Long,Boolean> roadCache=new HashMap<>();
        // A missing chunk defers the whole plan. Obstructed columns are skipped permanently, leaving open low banks instead of cutting a road/house.
        for(int[] b:cells){int[] r=CampaignVillageLayout.rotate(b[0],b[2],q);int x=root.getX()+r[0],z=root.getZ()+r[1];long col=column(x,z);if(floors.containsKey(col)||blocked.contains(col))continue;
            if(CampaignVillages.chunk(l,x,z)==null){site.retry=campaign.clock+100;data.setDirty();return;}
            int floor=CampaignVillages.surface(l,x,z)-1;BlockPos p=new BlockPos(x,floor,z);BlockState ground=CampaignVillages.state(l,p);
            if(floor>root.getY()-1||floor<root.getY()-4||!CampaignVillages.naturalGround(ground)||!safeColumn(l,campaign,x,z,roadCache)||!CampaignVillages.replaceable(l,campaign,p,ground)){blocked.add(col);continue;}
            boolean clear=true;for(int h=1;h<=(sensor?1:2);h++){BlockPos at=new BlockPos(x,floor+h,z);BlockState state=CampaignVillages.state(l,at);if(state==null){site.retry=campaign.clock+100;data.setDirty();return;}if(!CampaignVillages.replaceable(l,campaign,at,state)||!state.isAir()&&!state.canBeReplaced()){clear=false;break;}}
            if(clear)floors.put(col,floor);else blocked.add(col);
        }
        for(int[] b:cells){int[] r=CampaignVillageLayout.rotate(b[0],b[2],q);int x=root.getX()+r[0],z=root.getZ()+r[1];Integer floor=floors.get(column(x,z));if(floor==null)continue;
            BlockPos p=new BlockPos(x,floor+b[1],z);BlockState before=CampaignVillages.state(l,p),after=b[3]==0?Blocks.COARSE_DIRT.defaultBlockState():Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState();
            if(!before.equals(after))site.writes.add(new CampaignVillageWrite(p,before,after,false));
        }
        if(site.writes.isEmpty())finish(site);data.setDirty();
    }
    private static void place(ServerLevel l,CampaignSavedData campaign,CampaignUnit u,CampaignVillageData data,CampaignBatterySite site){
        Map<Long,Boolean> roadCache=new HashMap<>();int budget=CampaignVillages.BLOCKS_PER_TICK;
        while(site.cursor<site.writes.size()&&budget-->0){CampaignVillageWrite w=site.writes.get(site.cursor);BlockState current=CampaignVillages.state(l,w.pos());if(current==null)return;
            site.cursor++;data.setDirty();
            if(!current.equals(w.expected())||!safeColumn(l,campaign,w.pos().getX(),w.pos().getZ(),roadCache)||!CampaignVillages.replaceable(l,campaign,w.pos(),current))continue;
            if(l.setBlock(w.pos(),w.placed(),2)){site.owned.add(w.pos().asLong());data.owned.add(w.pos().asLong());}
        }
        if(site.cursor>=site.writes.size()){finish(site);data.setDirty();}
    }
    private static long column(int x,int z){return ((long)x<<32)|(z&0xffffffffL);}
    private static boolean safeColumn(ServerLevel l,CampaignSavedData campaign,int x,int z,Map<Long,Boolean> roadCache){
        var p=CampaignRoadQuery.params();int clear=1+p.verge+Math.max(p.cutWiden+p.batter,p.treeReach);
        for(int dx=-clear;dx<=clear;dx++)for(int dz=-clear;dz<=clear;dz++){
            int rx=x+dx,rz=z+dz;boolean road=roadCache.computeIfAbsent(column(rx,rz),ignored->CampaignRoadQuery.isPlanned(l,rx,rz)||CampaignRoadQuery.isRoad(l,rx,rz));if(road)return false;
        }
        for(CampaignUnit u:campaign.units.values())if(u.alive()&&!u.retired&&!u.kind.mobile()){
            int radius=CampaignBases.extent(u.kind)+3;if(Math.abs(u.pos.x-x)<=radius&&Math.abs(u.pos.z-z)<=radius)return false;
        }
        return !CampaignTerrain.protectedArea(l,x,z);
    }
}
