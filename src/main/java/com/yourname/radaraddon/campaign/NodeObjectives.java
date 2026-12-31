package com.yourname.radaraddon.campaign;

import net.minecraft.nbt.CompoundTag;

/** Persistent work for one physical emplacement. Offsets are relative to the saved node centre. */
final class NodeObjectives {
    static final int COUNT = 5, LIMIT = 64;
    private static final int[] X = {0,-129,133,120,-122}, Z = {-46,-104,-115,104,114};
    final NodeObjectiveSite[] sites = new NodeObjectiveSite[COUNT];
    int next;
    NodeObjectives() {
        for (int i=0;i<COUNT;i++) sites[i]=new NodeObjectiveSite();
    }
    // Try the reviewed locations first. Vary radius and angle inside each quadrant
    // after a conflict. Check the full footprint including the two corner turfs.
    boolean select(int id) {
        NodeObjectiveSite s=sites[id];
        if (s.selected) return true;
        if (s.attempt>=LIMIT) return false;
        int x=X[id], z=Z[id];
        if (s.attempt!=0) {
            double angle, radius;
            if (id==0) {
                angle=(s.attempt*13%32)*Math.PI/16;
                radius=s.attempt<=32?59:53;
            } else {
                angle=Math.atan2(z,x)+((s.attempt*7)%17-8)*0.072;
                radius=113+(s.attempt*37%99);
            }
            x=(int)Math.round(radius*Math.cos(angle));
            z=(int)Math.round(radius*Math.sin(angle));
        }
        int r2=x*x+z*z;
        if (id==0?r2>60*60:r2<80*80||r2>230*230) return false;
        int u=Math.abs(x)+27,v=Math.abs(z)+21;
        if (u*u+v*v>249*249) return false;
        for (NodeObjectiveSite other:sites) if (other.selected) {
            int dx=other.x-x,dz=other.z-z;
            if (dx*dx+dz*dz<80*80) return false;
        }
        s.x=x;s.z=z;s.selected=true;
        return true;
    }
    boolean reserved(int x,int z) {
        for (NodeObjectiveSite s:sites) if (s.contains(x,z)) return true;
        return false;
    }
    int builtCount() {
        int count=0;
        for (var site:sites) if (site.built) count++;
        return count;
    }
    boolean hasLiveBuilding() {
        for (var site:sites) if (site.built && !site.lost) return true;
        return false;
    }
    // Only commissioned structures count. An unbuilt battery still needs its radar knocked out.
    static boolean cleared(CampaignNode n,boolean radarDestroyed) {
        if (n.targets!=null && n.targets.hasLiveBuilding()) return false;
        if (!CampaignPacCycle.manages(n)) return n.radarOffline;
        return n.pacRepairAt>=0 && (radarDestroyed || n.targets!=null && n.targets.builtCount()>0);
    }
    boolean pending() {
        for (NodeObjectiveSite s:sites) if (!s.built && !s.blocked && s.attempt<LIMIT) return true;
        return false;
    }
    boolean resolved() {
        for (NodeObjectiveSite s:sites) if (!s.lost && !s.blocked && s.attempt<LIMIT) return false;
        return true;
    }
    CompoundTag save() {
        CompoundTag tag=new CompoundTag();
        for (int i=0;i<COUNT;i++) {
            NodeObjectiveSite s=sites[i];
            CompoundTag t=new CompoundTag();
            t.putInt("tries",s.attempt);
            if (s.selected) {
                t.putBoolean("set",true);
                t.putInt("y",s.y);t.putInt("cursor",s.cursor);
                t.putBoolean("blocked",s.blocked);
                t.putBoolean("built",s.built);t.putBoolean("lost",s.lost);
                t.putLong("until",s.effectUntil);
                t.putInt("x",s.x);t.putInt("z",s.z);
            }
            tag.put(Integer.toString(i),t);
        }
        return tag;
    }
    static NodeObjectives read(CompoundTag tag) {
        NodeObjectives out=new NodeObjectives();
        for (int i=0;i<COUNT;i++) {
            NodeObjectiveSite s=out.sites[i];
            CompoundTag t=tag.getCompound(Integer.toString(i));
            s.attempt=Math.max(0,Math.min(LIMIT,t.getInt("tries")));
            if (!t.getBoolean("set") || s.attempt>=LIMIT) continue;
            s.x=t.getInt("x");s.z=t.getInt("z");
            if (Math.abs((long)s.x)>230 || Math.abs((long)s.z)>230) continue;
            s.selected=true;s.y=t.getInt("y");s.cursor=Math.max(0,t.getInt("cursor"));
            s.blocked=t.getBoolean("blocked");
            s.built=t.getBoolean("built");s.lost=s.built&&t.getBoolean("lost");
            if (s.lost) s.effectUntil=t.getLong("until");
        }
        return out;
    }
}
