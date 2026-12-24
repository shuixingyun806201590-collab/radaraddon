package com.yourname.radaraddon.campaign.soldier;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;

/** Mapped developer classpath. No live entities, world or server required. */
public final class GarrisonChecks {
    private static int checked;
    private static void check(boolean ok){if(!ok)throw new AssertionError("step "+checked);checked++;}
    private static CompoundTag squad(int number,int town,int post,UUID sponsor){
        var r=new CompoundTag();
        r.putUUID("owner",sponsor);r.putInt("id",number+FriendRules.SQUAD_BASE);
        r.putInt("town",post<0?-1:-2);r.putInt("siege92",town);
        if(post>=0)r.putInt("post92",post);
        var people=new ListTag();
        for(int i=0;i<5;i++){
            var tag=new CompoundTag();tag.putUUID("UUID",UUID.randomUUID());
            tag.putFloat("Health",20);tag.putBoolean("InfantrySmokeSpent",post==2);
            people.add(tag);
        }
        r.put("people",people);return r;
    }
    public static void main(String[] args){
        var sponsor=UUID.randomUUID();
        var garrison=SiegePosts.group(1,2);
        check(garrison.equals(SiegePosts.group(1,2)) && !garrison.equals(SiegePosts.group(2,1)));
        var root=new CompoundTag();var rows=new ListTag();
        for(int i=0;i<3;i++)rows.add(squad(i,1,2,sponsor));
        rows.add(squad(3,1,-1,sponsor));rows.add(squad(4,1,1,sponsor));rows.add(squad(5,2,2,sponsor));
        root.put("outside74",rows);
        var strength=new SiegeStrength();
        check(strength.due(400,10)==5);
        for(int i=0;i<5;i++)strength.joined();
        var timers=new CompoundTag();timers.putLongArray("1/2",strength.snapshot());root.put("postTimers92",timers);
        var units=new RemoteSquads();units.load(root);
        check(units.postCount(1,2)==15 && units.postCount(1,1)==5 && units.postCount(2,2)==5);
        check(units.count(sponsor,-1)==5 && units.count(null,-1)==5 && units.count(null,1)==0);
        int[] counts={0,0};
        units.collect(p->counts[0]+=p.size());
        units.ground(p->counts[1]+=p.size());
        check(counts[0]==5 && counts[1]==30);
        var file=new CompoundTag();units.write(file);
        var guard=file.getList("outside74",10).getCompound(0);
        check(RemoteRoster.hurt(guard,26,i->0)==1);
        check(guard.getList("people",10).getCompound(0).getFloat("Health")==14);
        var reload=new RemoteSquads();reload.load(file);
        check(reload.postCount(1,2)==14);
        var refill=new SiegeStrength();refill.restore(reload.postTimers(1,2));
        check(refill.due(6399,14)==0 && refill.due(6400,14)==1);
        var saved=new CompoundTag();reload.write(saved);
        check(saved.getList("outside74",10).getCompound(0).getList("people",10).getCompound(0).getBoolean("InfantrySmokeSpent"));
        check(reload.endPost(1,2) && !reload.endPost(1,2));
        check(reload.postCount(1,2)==0 && reload.postCount(1,1)==5 && reload.postTimers(1,2).length==0);
        check(reload.endPost(1,-1) && reload.postCount(2,2)==5 && reload.count(sponsor,-1)==5);
        System.out.println("Garrison OK: "+checked+" checks");
    }
}
