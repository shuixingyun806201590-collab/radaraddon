package com.yourname.radaraddon.campaign;

import java.util.*;
import net.minecraft.nbt.CompoundTag;

/** Executable without a server or save directory on the Forge development classpath. */
public final class SiegePayoutChecks {
    private static void check(boolean condition,String message){
        if(!condition)throw new AssertionError(message);
    }
    public static void main(String[] args){
        UUID a=new UUID(0,1),b=new UUID(0,2),c=new UUID(0,3);
        var draft=new CompoundTag();
        draft.putBoolean("active",true);draft.putInt("target",4);draft.putUUID("key",c);
        var world=new CompoundTag();world.put("draft",draft);
        var board=OperationBoard.load(world);
        check(board.battleId(4).equals(c),"old active plan");
        UUID trial=board.battleId(2);
        check(!trial.equals(c),"temporary siege has separate identity");
        var equal=Map.of(a,1,b,1);
        var first=board.distribute(4,"hold",3,equal,1);
        check(first.size()==1 && first.get(a)==1,"one cheque does not vanish");
        board.credits(2,Map.of(a,100),List.of(Map.of(b,50)),true);
        board=OperationBoard.load(board.save(new CompoundTag()));
        check(trial.equals(board.battleId(2)),"temporary siege survives reload");
        var town=new HashMap<UUID,Integer>();var recent=new HashMap<UUID,Integer>();
        board.credits(2,town,List.of(recent),false);
        check(town.get(a)==100&&recent.get(b)==50,"temporary credits survive reload");
        check(board.distribute(4,"hold",3,equal,1).isEmpty(),"no duplicate or remainder rotation on replay");
        var second=board.distribute(4,"hold",6,equal,1);
        check(second.size()==1 && second.get(b)==1,"second owner paid after reload");
        check(board.distribute(4,"take:0",6,equal,2000).get(a)==1000,"take independent of hold");
        check(board.distribute(4,"take:1",6,equal,2000).get(b)==1000,"same-second second sector");
        check(board.distribute(4,"take:0",7,equal,500).get(a)==250,"retake");
        check(board.distribute(4,"win",7,equal,10000).get(b)==5000,"victory");
        check(board.distribute(4,"win",8,equal,10000).isEmpty(),"one victory");
        board.end(2);board.beginRewards(2);
        UUID next=board.battleId(2);
        check(!trial.equals(next) && board.active()==4,"temporary restart leaves active plan intact");
        var receipts=new HashSet<UUID>();
        for(UUID battle:List.of(trial,next,c))for(UUID owner:List.of(a,b))
            for(String kind:List.of("hold","take:0","take:1","win"))
                check(receipts.add(SiegePayouts.receipt(battle,2,kind,7,owner)),"receipt key collision");
        int paid=0;
        var weighted=Map.of(a,1,b,2,c,0);
        for(int i=1;i<=6000;i++){
            var shares=board.distribute(2,"hold",i,weighted,1);
            check(shares.size()==1 && !shares.containsKey(c),"one eligible recipient");
            paid+=shares.getOrDefault(a,0);
            if(i%127==0)board=OperationBoard.load(board.save(new CompoundTag()));
        }
        check(paid==2000,"1:2 weighted recurrence");
        var random=new Random(92);
        for(int i=0;i<1000;i++){
            int pool=1+random.nextInt(30000);
            var weights=Map.of(a,1+random.nextInt(100),b,random.nextInt(500),c,random.nextInt(500));
            var awards=board.distribute(2,"hold",6001+i,weights,pool);
            check(awards.values().stream().mapToInt(Integer::intValue).sum()==pool,"conserved pool");
        }
        System.out.println("PASS siege rewards, 7000 holds, reloads, concurrent plans, retake and receipts");
    }
}
