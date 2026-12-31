package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.munitions.WeaponSpectacle;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;

/** One placement slice across all fixed batteries per campaign tick. No chunk tickets. */
final class NodeSites {
    private NodeSites() {}

    static boolean reserved(CampaignNode n,int x,int z) {
        return n.targets!=null && Math.abs(x-n.pos.x)<=251 && Math.abs(z-n.pos.z)<=251
                && n.targets.reserved(x-floor(n.pos.x),z-floor(n.pos.z));
    }

    static boolean nearPad(CampaignNode n,int x,int z,int gap) {
        if(n.targets==null)return false;
        for (var s:n.targets.sites) if(s.selected && Math.abs(floor(n.pos.x)+s.x-x)<=27+gap
                && Math.abs(floor(n.pos.z)+s.z-z)<=21+gap) return true;
        return false;
    }

    static boolean reserved(CampaignSavedData d,int x,int z) {
        for (var n:d.nodes.values()) if (reserved(n,x,z)) return true;
        return false;
    }

    private static int floor(double x) { return (int)Math.floor(x); }

    static boolean eligible(CampaignNode n) {
        return !n.temporary && !(n.legacyRepair && n.pacRepairAt>=0) && !n.nuked && n.occupied<0 && (n.type.equals("RADAR") || CampaignPacCycle.manages(n));
    }

    static void radarDown(CampaignSavedData d,CampaignNode n) {
        if (n.radarOffline || !eligible(n) || !n.type.equals("RADAR") || n.disabled ||
                CampaignPacTest.active(d) || CampaignNuke.holds(d,n)) return;
        n.radarOffline=true;
        d.setDirty();
    }

    static double placeDistance(CampaignSavedData d) {
        return Math.max(CampaignBases.PLACE_DISTANCE,d.config.get("base_distance"));
    }

    static void tick(ServerLevel l,CampaignSavedData d) {
        if (CampaignPacTest.active(d) || l.players().isEmpty()) return;
        CampaignNode candidate=null;
        int best=Integer.MAX_VALUE;
        for (var n:d.nodes.values()) {
            if (!eligible(n) || n.placing) continue;
            if (n.targets!=null) {
                effects(l,d,n);
                if (!n.disabled && (d.clock+n.id)%5==0) audit(l,d,n);
            }
            if (n.disabled || n.radarOffline || n.pacRepairAt>=0 || !n.placed || n.invulnUntil>d.clock || CampaignNuke.holds(d,n)
                    || n.targets!=null && !n.targets.pending() || CampaignBases.nearFlat(l,n.pos)>placeDistance(d)) continue;
            int rank=(n.id-(int)d.clock)&15;
            if (rank<best) { best=rank;candidate=n; }
        }
        if (candidate==null || CampaignBudget.remaining()<300_000 || !CampaignBudget.take()) return;
        if (candidate.targets==null) candidate.targets=new NodeObjectives();
        place(l,d,candidate);
    }

    private static void place(ServerLevel l,CampaignSavedData d,CampaignNode n) {
        NodeObjectives group=n.targets;
        for (int check=0;check<NodeObjectives.COUNT;check++) {
            int i=group.next;
            group.next=(i+1)%NodeObjectives.COUNT;
            var s=group.sites[i];
            if (s.built || s.blocked || s.attempt>=NodeObjectives.LIMIT) continue;
            if (!s.selected) {
                if (!group.select(i) || !clear(d,n,floor(n.pos.x)+s.x,floor(n.pos.z)+s.z)) {
                    s.reject();
                    d.setDirty();
                    continue;
                }
                d.setDirty();
            }
            int x=floor(n.pos.x)+s.x,z=floor(n.pos.z)+s.z;
            if (l.getChunkSource().getChunkNow(x>>4,z>>4)==null) continue;
            if (s.work==null) {
                s.work=new NodeSiteWork();
                s.work.node(n.id);
                if (s.cursor>0) s.work.resume(s.y,s.cursor);
            }
            int result=s.work.step(l,i,x,z);
            if (result==-2) {
                // A permanent player edit or new protection must not pin the whole node.
                // Keep the original footprint reserved for retirement. Never grant a kill.
                if (s.conflictSince<0) s.conflictSince=d.clock;
                s.y=s.work.y();
                s.cursor=s.work.cursor();
                if (d.clock-s.conflictSince>=1200) {
                    s.blocked=true;
                    s.work=null;
                    d.setDirty();
                }
            } else if (result<0) {
                s.work=null;
                s.reject();
                d.setDirty();
            } else if (result==2 || s.work.cursor()!=s.cursor) {
                s.conflictSince=-1;
                s.y=s.work.y();
                s.cursor=s.work.cursor();
                s.built=result==2;
                if (s.built) s.work=null;
                d.setDirty();
            }
            return;
        }
    }

    // Check the actual seated roots, including replacements and displaced launchers.
    private static boolean clear(CampaignSavedData d,CampaignNode n,int x,int z) {
        for (CampaignUnit u:d.units.values()) {
            if (u.node!=n.id || u.retired || u.kind.mobile() || CampaignVehicles.vehicle(u.kind)) continue;
            int gap=Math.max(9,CampaignBases.extent(u.kind)+5);
            if (Math.abs(floor(u.pos.x)-x)<=27+gap && Math.abs(floor(u.pos.z)-z)<=21+gap) return false;
        }
        return true;
    }

    // Record provenance only. An explosion list may still be filtered or deferred.
    static void hits(CampaignSavedData d, List<BlockPos> blocks, UUID player) {
        if (player==null || blocks.isEmpty()) return;
        int x1=Integer.MAX_VALUE,x2=Integer.MIN_VALUE,z1=x1,z2=x2;
        for (BlockPos p:blocks) {
            x1=Math.min(x1,p.getX());x2=Math.max(x2,p.getX());
            z1=Math.min(z1,p.getZ());z2=Math.max(z2,p.getZ());
        }
        for (var n:d.nodes.values()) {
            if (n.targets==null || n.disabled || !eligible(n) || n.pos.x<x1-251. || n.pos.x>x2+251.
                    || n.pos.z<z1-251. || n.pos.z>z2+251.) continue;
            int cx=floor(n.pos.x),cz=floor(n.pos.z);
            for (int i=0;i<NodeObjectives.COUNT;i++) {
                var s=n.targets.sites[i];
                if (!s.built || s.lost || cx+s.x+27<x1 || cx+s.x-27>x2 || cz+s.z+21<z1 || cz+s.z-21>z2) continue;
                for (BlockPos p:blocks) {
                    if (p.getY()>s.y && p.getY()<=s.y+NodeDesign.height(i) && s.contains(p.getX()-cx,p.getZ()-cz)) {
                        s.attacker=player;s.creditUntil=d.clock+120;
                        break;
                    }
                }
            }
        }
    }

    private static void audit(ServerLevel l,CampaignSavedData d,CampaignNode n) {
        int i=(int)(((d.clock+n.id)/5)%NodeObjectives.COUNT);
        var s=n.targets.sites[i];
        if (!s.built || s.lost || d.clock<n.invulnUntil || CampaignNuke.holds(d,n)) return;
        int x=floor(n.pos.x)+s.x,z=floor(n.pos.z)+s.z;
        if (l.getChunkSource().getChunkNow(x>>4,z>>4)==null || !NodeSiteWork.destroyed(l,i,x,s.y,z)) return;
        s.lost=true;
        if (d.clock<=s.creditUntil) CampaignTargetNotice.send(l,s.attacker,i);
        if (i==1 || i==2) {
            s.effectUntil=d.clock+(i==1?1200:60);
            WeaponSpectacle.visualOnly(l,x+.5,s.y+(i==1?14:10),z+.5,WeaponSpectacle.LARGE,i==1?16:24);
        }
        d.setDirty();
    }

    // The cook-off and secondary fires use the existing visual budget, never a new damaging blast.
    private static void effects(ServerLevel l,CampaignSavedData d,CampaignNode n) {
        for (int i=1;i<=2;i++) {
            var s=n.targets.sites[i];
            long left=s.effectUntil-d.clock;
            if (left<=0 || (i==1?left%5:left%12)!=0) continue;
            int x=floor(n.pos.x)+s.x,z=floor(n.pos.z)+s.z;
            if (l.getChunkSource().getChunkNow(x>>4,z>>4)==null) continue;
            if (i==2) {
                WeaponSpectacle.visualOnly(l,x+(left/12-2)*5,s.y+13,z+.5,WeaponSpectacle.LARGE,18);
                continue;
            }
            int tank=(int)(left/5%3);
            double px=x+(tank==0?-14:tank==1?2:15)+.5,pz=z+(tank==0?1:tank==1?-10:3)+.5;
            if (left==1180 || left==1150) WeaponSpectacle.visualOnly(l,px,s.y+15,pz,WeaponSpectacle.MEDIUM,10);
            for (var player:l.players()) if (player.distanceToSqr(px,s.y,pz)<512*512) {
                l.sendParticles(player,ParticleTypes.LARGE_SMOKE,true,px,s.y+18,pz,10,2,2,2,.12);
                l.sendParticles(player,ParticleTypes.FLAME,true,px,s.y+16,pz,8,2,1,2,.08);
            }
        }
    }
}
