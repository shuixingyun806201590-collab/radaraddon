package com.yourname.radaraddon.campaign;

import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** No server, live chunks or client. Verify the actual layout, save and kill edge. */
public final class NodeObjectiveChecks {
    private static int checks;
    private static void require(boolean ok,String msg) {
        if (!ok) throw new AssertionError(msg);
        ++checks;
    }
    static void layouts() {
        for (int seed=0;seed<2048;seed++) {
            var plan=new NodeObjectives();
            for (int k=0;k<5;k++) {
                int i=(k+seed)%5;
                var s=plan.sites[i];
                s.attempt=(seed*(i+3))%41;
                while (!plan.select(i) && s.attempt<NodeObjectives.LIMIT) s.reject();
                require(s.selected,"slot "+i);
                double r=Math.hypot(s.x,s.z);
                require(i==0?r<=60:r>=80&&r<=230,"ring");
                require(Math.hypot(Math.abs(s.x)+27,Math.abs(s.z)+21)<=250,"whole footprint");
                for (var t:plan.sites) if (t.selected&&s!=t)
                    require(Math.hypot(t.x-s.x,t.z-s.z)>=80,"overlap");
            }
        }
    }
    public static void main(String[] args) {
        layouts();
        var data=new CampaignSavedData();
        var n=new CampaignNode();
        n.id=2;n.zone=0;n.pos=new Vec3(-100.5,76,12.5);n.type="RADAR";n.placed=true;
        data.nodes.put(n.id,n);
        var legacy=n.save();
        legacy.putString("type","PAC");legacy.putLong("pacRepairAt",5000);
        require(!NodeSites.eligible(CampaignNode.load(legacy)),"keep pending old repair");
        var pac=CampaignNode.load(legacy);
        pac.legacyRepair=false;
        require(NodeSites.eligible(CampaignNode.load(pac.save())),"new remote outage persists");
        n.targets=new NodeObjectives();
        for (int i=0;i<5;i++) {
            require(n.targets.select(i),"reviewed initial offset");
            var s=n.targets.sites[i];
            s.cursor=17+i;s.y=75;
            require(NodeSites.reserved(data,-101+s.x,12+s.z),"protect footprint");
        }
        require(!NodeSites.reserved(data,9000,9000),"open country");
        var owner=UUID.randomUUID();
        NodeSites.radarDown(data,n);
        data.air.losses.observe(data,n,owner);
        require(n.radarOffline && !n.disabled && n.lossSent,"first loss");
        var after=CampaignNode.load(n.save());
        data.nodes.put(n.id,after);
        require(!after.targets.resolved() && after.targets.pending(),"unfinished is not destroyed");
        var order=data.air.save().getList("nodeLost",10);
        require(order.size()==1 && order.getCompound(0).getUUID("pilot").equals(owner),"credited once");
        var hit=new BlockPos(-101,77,12-46);
        NodeSites.hits(data,List.of(hit),owner);
        require(after.targets.sites[0].attacker==null,"build in progress");
        for (int i=0;i<5;i++) {
            var s=after.targets.sites[i];
            require(s.cursor==17+i&&s.y==75,"resume");
            s.built=true;
        }
        NodeSites.hits(data,List.of(hit),owner);
        require(owner.equals(after.targets.sites[0].attacker),"damage provenance");
        require(!after.targets.pending(),"all built");
        for (var s:after.targets.sites) {
            require(!after.targets.resolved(),"still standing");
            s.lost=true;
        }
        after.targets.sites[1].effectUntil=600;
        after=CampaignNode.load(after.save());
        require(after.targets.resolved()&&after.targets.sites[1].effectUntil==600,"final and fx survive");
        after.disabled=true;
        data.air.losses.observe(data,after,UUID.randomUUID());
        require(data.air.save().getList("nodeLost",10).equals(order),"final cannot retrigger");
        for (int i=0;i<=6;i++) require(CampaignTargetNotice.label(CampaignTargetNotice.kind(i))!=null,"label");
        require(CampaignTargetNotice.label(-1)==null,"legacy");
        System.out.println("NodeObjectiveChecks "+checks);
    }
}
