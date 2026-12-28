package com.yourname.radaraddon.company.tech;

import com.yourname.radaraddon.company.tech.WorldTechSavedData.LineState;
import com.yourname.radaraddon.factory.FactoryLink;
import com.yourname.radaraddon.factory.FactorySupply;
import com.yourname.radaraddon.industry.ParkData;
import com.yourname.radaraddon.logistics.FastCd;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;
import java.util.*;

/** Single writer on the server thread. An accepted order freezes the product, amount and receiver. */
public final class FactoryOrders {
    private FactoryOrders() {}

    static int slot(List<LineState> lines,boolean unit,int capacity) {
        int from=unit?TechCatalog.FAB_LINES:0;
        int end=unit?TechCatalog.MAX_LINES:Math.min(capacity,TechCatalog.FAB_LINES);
        for(int i=from;i<Math.min(lines.size(),end);i++) {
            LineState line=lines.get(i);
            if(!line.busy && line.outputReady<=0) return i;
        }
        return -1;
    }

    public static String start(ServerPlayer p,String id,int qty,String destination,boolean automatic) {
        if(p.isSpectator() || qty<1 || qty>TechCatalog.MAX_FACTORY_BATCH) return "§e批量应为 1 至 16";
        var data=WorldTechSavedData.get(p.server);
        var r=TechCatalog.recipe(data,id);
        if(!WorldTechOps.recipeAvailable(data,r)) return "§e配方不存在或前置科技尚未完成";
        boolean unit=HeavyRecipes.isUnit(id);
        String product=HeavyRecipes.strategicProduct(r.id(),r.outputId());
        String base=product.isEmpty() || destination==null?"":destination;
        var lines=data.linesOf(p.getUUID());
        int slot=slot(lines,unit,ParkData.lines(p.serverLevel(),p.getUUID()));
        if(slot<0) return unit?"§e整备线已占满":"§e制造线已占满，请先取货或扩建";
        if(unit && (product.isEmpty() || base.isEmpty())) return "§e先从地图选择后方基地";
        int amount=r.outputCount()*qty;
        if(!base.isEmpty()) {
            var b=FactoryLink.backend();
            if(b==null) return "§e基地后勤未连接";
            String why=b.validate(p,base,product,amount);
            if(!why.isEmpty()) return "§e"+why;
        }
        CompoundTag job=freeze(r,qty,base);
        if(base.isEmpty() && automatic) {
            var port=FactorySupply.binding(p);
            if(port.isEmpty()) return "§e请绑定默认出货口或关闭自动吐货";
            job.put("port",port.copy());
        }
        if(!FactorySupply.take(p,r,qty)) return "§e原料不足或仓库状态已变，未开工";
        LineState line=lines.get(slot);
        line.recipeId=id;
        line.batchQty=qty;
        line.order=job;
        line.ticksLeft=job.getInt("duration");
        line.dueAt=p.server.overworld().getGameTime()+line.ticksLeft;
        line.busy=true;
        int wait=FastCd.ticks(p.serverLevel(),line.ticksLeft);
        data.nextDeadline=Math.min(data.nextDeadline,p.server.overworld().getGameTime()+wait);
        data.setDirty();
        return "§a已排产  "+r.name()+" ×"+amount+"  /  "+wait/20+" 秒";
    }

    // Quantities and item keys come exclusively from the server's recipe.
    // The same ticket follows a finished job through unload, retry and redirection.
    static CompoundTag freeze(TechCatalog.Recipe r,int qty,String base) {
        CompoundTag job=new CompoundTag();
        job.putString("label",r.name());
        job.putString("out",r.outputId());
        job.putInt("amount",r.outputCount()*qty);
        job.putInt("duration",r.seconds()*20*qty);
        String product=HeavyRecipes.strategicProduct(r.id(),r.outputId());
        if(!product.isEmpty() && !base.isEmpty()) {
            job.putString("base",base);
            job.putString("product",product);
            job.putUUID("ticket",UUID.randomUUID());
        }
        return job;
    }

    static boolean advance(LineState line) {
        if(!line.busy) return false;
        line.ticksLeft=Math.max(0,line.ticksLeft-20);
        return line.ticksLeft==0 && finish(line);
    }

    static int remaining(LineState line,FastCd clock,long now) {
        if(!line.busy)return 0;
        int duration=Math.max(Math.max(line.ticksLeft,line.legacyDuration),line.order.getInt("duration"));
        long due=line.dueAt>0?line.dueAt:now+line.ticksLeft;
        return (int)Math.max(0,clock.deadline(due,duration)-now);
    }

    static boolean advance(LineState line,FastCd clock,long now) {
        if(!line.busy)return false;
        if(line.dueAt<=0)line.dueAt=now+line.ticksLeft;
        if(line.legacyDuration==0&&!line.order.contains("duration"))line.legacyDuration=line.ticksLeft;
        if(remaining(line,clock,now)>0){
            line.ticksLeft=(int)Math.max(0,line.dueAt-now);
            return false;
        }
        return finish(line);
    }

    private static boolean finish(LineState line){
        line.dueAt=0;
        line.legacyDuration=0;
        line.ticksLeft=0;
        line.busy=false;
        line.outputReady=Math.max(1,line.batchQty);
        return true;
    }

    static boolean tick(MinecraftServer server,WorldTechSavedData data) {
        boolean changed=false;
        var clock=server==null?null:FastCd.get(server.overworld());
        long now=server==null?0:server.overworld().getGameTime();
        for(var e:data.lines.entrySet()) for(LineState line:e.getValue()) {
            if(!line.busy) continue;
            changed=true;
            boolean finished=clock==null?advance(line):advance(line,clock,now);
            if(!finished){
                if(server!=null)data.nextDeadline=Math.min(data.nextDeadline,now+remaining(line,clock,now));
                continue;
            }
            if(line.order.contains("base")) credit(server,e.getKey(),line,"");
            else if(line.order.contains("port")) deliver(server,e.getKey(),line,null);
        }
        return changed;
    }

    // A rejected redirect must not overwrite the original address. Its receipt
    // may already exist in the warehouse after a save between credit and reset.
    static String credit(MinecraftServer server,UUID owner,LineState line,String redirect) {
        var b=FactoryLink.backend();
        var job=line.order;
        if(b==null || !job.hasUUID("ticket")) return "基地后勤未连接";
        String address=redirect.isEmpty()?job.getString("base"):redirect;
        String why=b.credit(server,owner,address,job.getString("product"),
                job.getInt("amount"),job.getUUID("ticket"));
        if(why.isEmpty()) reset(line);
        else job.putString("hold",why);
        return why;
    }

    private static void reset(LineState line) {
        line.outputReady=line.batchQty=line.ticksLeft=0;
        line.dueAt=0;
        line.legacyDuration=0;
        line.busy=false;
        line.recipeId="";
        line.order=new CompoundTag();
    }

    // Old saves stored finished batches only. Resolve once before any partial insertion.
    static void migrate(WorldTechSavedData data,LineState line) {
        if(!line.order.isEmpty()) return;
        String retired=TechCatalogSeed.retiredOrderOutput(line.recipeId);
        var r=TechCatalog.recipe(data,line.recipeId);
        boolean legacy=r==null && retired!=null && !retired.isBlank();
        String id=legacy?retired:r==null?"":r.outputId();
        int per=legacy?TechCatalogSeed.retiredOrderCount(line.recipeId):r==null?1:r.outputCount();
        line.order.putString("out",id);
        line.order.putInt("amount",Math.max(1,per)*line.outputReady);
    }

    static int fitting(int requested,int stackLimit,int slotLimit,int occupied) {
        return Math.max(0,Math.min(requested,Math.min(stackLimit,slotLimit)-occupied));
    }

    // Null recipient means delivery to the original terminal. Never spill or discard the remainder.
    private static int deliver(MinecraftServer server,UUID owner,LineState line,ServerPlayer recipient) {
        var job=line.order;
        var id=ResourceLocation.tryParse(job.getString("out"));
        var item=id==null?null:ForgeRegistries.ITEMS.getValue(id);
        if(item==null || item==Items.AIR) return -1;
        int initial=job.getInt("amount"),left=initial;
        for(int step=0;left>0 && step<64;step++) {
            ItemStack stack=new ItemStack(item);
            if ("createbigcannons:autocannon_cartridge".equals(job.getString("out"))) {
                // CBC stores the projectile on a loaded cartridge. An untagged
                // stack looks like ammunition but cannot be fired.
                CompoundTag round=new CompoundTag();
                round.putString("id","createbigcannons:ap_autocannon_round");
                round.putByte("Count",(byte)1);
                stack.getOrCreateTag().put("Projectile",round);
            }
            int n=Math.min(stack.getMaxStackSize(),left);
            stack.setCount(n);
            int rest;
            if(recipient==null) rest=FactorySupply.deliver(server,owner,job.getCompound("port"),stack);
            else {
                var inv=recipient.getInventory();
                // Inventory.add can void a full stack for players with instabuild.
                int slot=inv.getSlotWithRemainingSpace(stack);
                if(slot<0) slot=inv.getFreeSlot();
                if(slot<0) break;
                int before=inv.getItem(slot).getCount();
                n=fitting(n,stack.getMaxStackSize(),inv.getMaxStackSize(),before);
                if(n==0) break;
                stack.setCount(n);
                inv.add(slot,stack);
                // Charge only the observed slot delta. Creative insertion may clear its argument.
                rest=n-Math.min(n,Math.max(0,inv.getItem(slot).getCount()-before));
            }
            if(rest>=n) break;
            left-=n-rest;
            job.putInt("amount",left);
        }
        if(left==0) reset(line);
        else line.outputReady=left;
        return initial-left;
    }

    public static String collect(ServerPlayer p,int requested,String target) {
        if(p.isSpectator()) return "§e旁观模式不能取货";
        var data=WorldTechSavedData.get(p.server);
        var lines=data.linesOf(p.getUUID());
        int got=0;
        String why="没有可取的成品";
        for(int i=0;i<lines.size();i++) {
            var line=lines.get(i);
            if((requested!=-1 && requested!=i) || line.busy || line.outputReady<=0) continue;
            data.setDirty();
            migrate(data,line);
            var job=line.order;
            if(job.contains("base")) {
                if(requested==-1) continue;
                if(!target.isEmpty()) {
                    var b=FactoryLink.backend();
                    if(b==null) return "§e基地后勤未连接";
                    why=b.validate(p,target,job.getString("product"),job.getInt("amount"));
                    if(!why.isEmpty()) return "§e"+why;
                }
                why=credit(p.server,p.getUUID(),line,target);
                return why.isEmpty()?"§a已入战略库":"§e"+why;
            }
            int n=deliver(p.server,p.getUUID(),line,p);
            if(n<0) {
                // Only explicitly acknowledge an old order with no longer registered output.
                if(requested==i && !job.contains("label")) {
                    reset(line);
                    return "§e旧物品已下架，释放原产线";
                }
                why="原成品已下架";
            } else if(n==0) why="背包已满，成品保留在产线";
            else got+=n;
        }
        return got>0?"§a已取货 ×"+got:"§e"+why;
    }

    public static CompoundTag snapshot(ServerPlayer p) {
        var data=WorldTechSavedData.get(p.server);
        var out=new CompoundTag();
        var clock=FastCd.get(p.serverLevel());
        long now=p.server.overworld().getGameTime();
        out.putBoolean("fastcd",clock.enabled());
        var b=FactoryLink.backend();
        if(b!=null) out.merge(b.bases(p));
        out.put("port",FactorySupply.binding(p));
        out.putInt("capacity",Math.min(TechCatalog.FAB_LINES,ParkData.lines(p.serverLevel(),p.getUUID())));
        var costs=new LinkedHashSet<String>();
        for(var r:TechCatalog.mergedRecipes(data).values()) for(var c:r.inputs()) costs.add(c.itemId());
        CompoundTag stock=new CompoundTag();
        FactorySupply.available(p,costs).forEach(stock::putInt);
        out.put("stock",stock);
        ListTag jobs=new ListTag();
        for(var line:data.linesOf(p.getUUID())) {
            var j=new CompoundTag();
            j.putString("id",line.recipeId);
            j.putString("label",line.order.getString("label"));
            j.putString("hold",line.order.getString("hold"));
            j.putBoolean("base",line.order.contains("base"));
            j.putString("destination",line.order.getString("base"));
            j.putBoolean("auto",line.order.contains("port"));
            j.putInt("ticks",remaining(line,clock,now));
            j.putInt("duration",clock.ticks(line.order.getInt("duration")));
            j.putInt("qty",line.batchQty);
            if(line.outputReady>0) j.putInt("ready",line.order.contains("amount")?line.order.getInt("amount"):line.outputReady);
            jobs.add(j);
        }
        out.put("jobs",jobs);
        return out;
    }
}
