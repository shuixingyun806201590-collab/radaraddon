package com.yourname.radaraddon.logistics;

import java.util.List;
import java.util.function.*;
import static com.yourname.radaraddon.logistics.SupplyRules.*;

/** Main inventory only. Plan the exact debit before touching either side on the server thread. */
record StockDeposit(int taken,String message) {
    static <T> StockDeposit transfer(SupplyPost post,String key,int value,List<T> slots,int selected,
                               Function<T,String> id,ToIntFunction<T> count,ObjIntConsumer<T> shrink){
        String cargo=cargo(key);
        if(!MATERIALS.equals(cargo)&&!FUEL.equals(cargo))return new StockDeposit(0,"仅可提交工业建材和燃料补给");
        String name=MATERIALS.equals(cargo)?"工业建材":"燃料补给";
        int free=post.free(cargo);
        if(free<=0)return new StockDeposit(0,"仓位不足");
        int limit=value<=0?free:Math.min(value,free), taken=0;
        int[] debit=new int[slots.size()];
        for(int n=0;n<slots.size()&&taken<limit;n++){
            int i=(selected+n)%slots.size();
            T stack=slots.get(i);
            if(!cargo.equals(id.apply(stack)))continue;
            debit[i]=Math.min(limit-taken,Math.max(0,count.applyAsInt(stack)));
            taken+=debit[i];
        }
        if(taken==0)return new StockDeposit(0,"背包内没有可提交的"+name);
        if(!post.add(cargo,taken))return new StockDeposit(0,"仓位不足");
        for(int i=0;i<debit.length;i++)if(debit[i]>0)shrink.accept(slots.get(i),debit[i]);
        return new StockDeposit(taken,"§a已入库："+name+" ×"+taken+"（当前 "+post.get(cargo)+"）");
    }
}
