package com.yourname.radaraddon.shipyard;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.yourname.radaraddon.arena.ArenaOps;
import com.yourname.radaraddon.blueprint.AircraftBlueprint;
import net.minecraft.commands.Commands;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.UuidArgument;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import java.util.*;

/** All authoritative state travels with the world's yard, never with a client or uploaded quote. */
final class YardFactory {
    private final Map<UUID,CompoundTag> books=new HashMap<>();
    private final Map<UUID,CompoundTag> offers=new HashMap<>();
    private static final String[] STEPS={"船底","甲板与注水","上层建筑","吊装","内部装配","待入库"};
    private static final String[] AIR={"主梁","机身","翼面","吊装","内部装配","待入库"};

    void save(CompoundTag tag){
        ListTag list=new ListTag();
        books.forEach((owner,book)->list.add(book.copy()));
        tag.put("production75",list);
    }
    void load(CompoundTag tag){
        ListTag list=tag.getList("production75",10);
        for(int i=0;i<list.size();i++){
            CompoundTag book=list.getCompound(i);
            if(book.hasUUID("owner"))books.put(book.getUUID("owner"),book);
        }
    }
    private CompoundTag book(ServerPlayer p){
        return books.computeIfAbsent(p.getUUID(),id->{
            var tag=new CompoundTag();tag.putUUID("owner",id);
            tag.put("plans",new ListTag());tag.put("jobs",new ListTag());return tag;
        });
    }
    private static CompoundTag find(ListTag list,int key){
        for(int j=0;j<list.size();j++)if(list.getCompound(j).getInt("id")==key)return list.getCompound(j);
        return null;
    }
    private static void audit(ServerPlayer p,CompoundTag plan,String event,int price){
        var data=ShipYardSavedData.get(p.server);
        data.appendImportAudit(new BlueprintImportAuditEntry(System.currentTimeMillis(),
            BlueprintImportAuditKind.PRODUCTION,p.getUUID(),p.getGameProfile().getName(),plan.getString("name"),
            event+" / "+plan.getInt("id"),price,plan.getLong("source")));
        data.setDirty();
    }
    static boolean owns(ServerPlayer p,long id){
        var data=ShipYardSavedData.get(p.server);
        return id>0 && p.getUUID().equals(data.worldClaims.get(id)) && data.profile(p.getUUID()).isBound(id);
    }
    // Called exclusively by the successful on-world capture branch after sanitization.
    void register(ServerPlayer p,long source,AircraftBlueprint clean){
        if(!owns(p,source) || clean==null || clean.blocks.isEmpty() || clean.taovShipData!=null){
            say(p,"§c仅限已绑定到本人的实船");return;
        }
        int minutes=FactoryRules.minutes(clean.sizeX,clean.sizeY,clean.sizeZ);
        var b=book(p);
        CompoundTag snapshot=clean.save();
        var plans=b.getList("plans",10);
        for(int j=0;j<plans.size();j++){
            var old=plans.getCompound(j);
            if(old.getLong("source")==source && old.getCompound("bp").equals(snapshot)){
                say(p,"§7相同的蓝图已经保存为 #"+old.getInt("id"));return;
            }
        }
        int id=Math.incrementExact(b.getInt("serial"));
        var plan=new CompoundTag();
        plan.putLong("source",source);plan.putInt("id",id);plan.putString("name",clean.name==null?"载具":clean.name);
        plan.putInt("minutes",minutes);plan.put("bp",snapshot);
        b.getList("plans",10).add(plan);b.putInt("serial",id);
        audit(p,plan,"保存",0);
        say(p,"§a本世界蓝图 #"+id+" · "+plan.getString("name")+" · 单件 "+minutes+" 分钟");
        list(p);
    }
    private static void say(ServerPlayer p,String text){
        p.sendSystemMessage(Component.literal(text));
    }
    private static void button(ServerPlayer p,String label,String action){
        p.sendSystemMessage(Component.literal(label).withStyle(style->style.withClickEvent(
            new ClickEvent(ClickEvent.Action.RUN_COMMAND,"/myship factory "+action))));
    }
    private void list(ServerPlayer p){
        var b=book(p);
        var plans=b.getList("plans",10);var jobs=b.getList("jobs",10);
        long now=System.currentTimeMillis();
        say(p,"§6本世界制造 · "+jobs.size()+"/8 §7 · /myship factory save <绑定船号>");
        for(int j=0;j<plans.size();j++){
            var a=plans.getCompound(j);
            int id=a.getInt("id");
            button(p,"§b#"+id+" "+a.getString("name")+" §7[船坞单件估价]","dock "+id+" 1");
            button(p,"§7[机库单件估价]  批量用 dock 或 hangar 加编号和数量","hangar "+id+" 1");
        }
        for(int j=0;j<jobs.size();j++){
            var a=jobs.getCompound(j);
            long end=a.getLong("end");
            int m=a.getInt("minutes"),id=a.getInt("id");
            int step=FactoryRules.stage(now,end,m);
            String label=now<end-m*60000L?"排队":(a.getBoolean("air")?AIR:STEPS)[step];
            String text="§e工单 "+id+" · "+a.getString("name")+" · "+label;
            if(step==5)button(p,text+" §a[收入我的保管库]","collect "+id);
            else say(p,text+" · 剩余 "+((end-now+59999)/60000)+" 分钟");
        }
    }
    private void forget(ServerPlayer p,int id){
        var b=book(p);var jobs=b.getList("jobs",10);
        var plans=b.getList("plans",10);var a=find(plans,id);
        if(a==null){say(p,"§c没有这张蓝图");return;}
        for(int j=0;j<jobs.size();j++)if(jobs.getCompound(j).getInt("plan")==id){
            say(p,"§c这张蓝图仍有工单，请领完再移除");return;
        }
        offers.remove(p.getUUID());
        plans.remove(a);audit(p,a,"移除蓝图",0);
        say(p,"§7已移除制造蓝图 #"+id+"，原船不变");
    }
    private void quote(ServerPlayer p,int id,int count,boolean air){
        offers.remove(p.getUUID());
        var b=book(p);var a=find(b.getList("plans",10),id);
        if(a==null){say(p,"§c本世界没有这张个人蓝图");return;}
        var bp=AircraftBlueprint.load(a.getCompound("bp").copy());
        var scan=BlueprintImportScan.inspect(bp);
        if(!scan.passed){say(p,"§c复审未通过");return;}
        var price=TaovHarborPriceLookup.price(p,scan.billable);
        if(price.total<=0 || !price.rejects.isEmpty()){say(p,"§c当前市场无法计价");return;}
        int m=a.getInt("minutes"),unit=FactoryRules.unit(m,price.total);
        int total=FactoryRules.total(b.getList("jobs",10).size(),count,unit);
        if(total<0){say(p,"§c余位不足或总价超出支付范围");return;}
        var offer=new CompoundTag();
        UUID token=UUID.randomUUID();
        offer.putUUID("token",token);offer.putLong("until",System.currentTimeMillis()+60000);
        offer.putInt("plan",id);offer.putInt("count",count);offer.putBoolean("air",air);offer.putInt("unit",unit);
        offers.put(p.getUUID(),offer);
        say(p,"§7"+(air?"机库":"船坞")+" · "+a.getString("name")+" × "+count+" · 单价 "+unit+" · 每件 "+m+" 分钟，依次生产");
        button(p,"§6[确认支付 "+total+" 绿宝石券，先扣货款余额再扣背包，60 秒内有效]","pay "+token);
    }
    private void pay(ServerPlayer p,UUID token){
        var offer=offers.get(p.getUUID());
        long now=System.currentTimeMillis();
        if(offer==null || !offer.getUUID("token").equals(token) || now>=offer.getLong("until")){
            say(p,"§c报价失效，请重新估价");return;
        }
        offers.remove(p.getUUID());
        var b=book(p);var jobs=b.getList("jobs",10);
        int count=offer.getInt("count"),id=offer.getInt("plan");
        int total=FactoryRules.total(jobs.size(),count,offer.getInt("unit"));
        var a=find(b.getList("plans",10),id);
        if(a==null || total<=0){say(p,"§c蓝图或余位已变化");return;}
        ListTag updated=jobs.copy();
        int serial=b.getInt("jobSerial");
        long end=jobs.isEmpty()?now:jobs.getCompound(jobs.size()-1).getLong("end");
        for(int j=0;j<count;j++){
            var job=new CompoundTag();serial=Math.incrementExact(serial);
            job.putInt("id",serial);job.putInt("plan",id);job.putBoolean("air",offer.getBoolean("air"));
            job.putString("name",a.getString("name"));job.putInt("minutes",a.getInt("minutes"));
            end=FactoryRules.due(now,end,a.getInt("minutes"));job.putLong("end",end);
            updated.add(job);
        }
        var account=ShipYardSavedData.get(p.server).profile(p.getUUID());
        if(!ChequeCurrency.itemsPresent() || !ChequeCurrency.pay(account,p,total)){
            say(p,ChequeCurrency.shortfall(account,p,total));return;
        }
        b.put("jobs",updated);b.putInt("jobSerial",serial);
        audit(p,a,"开工 × "+count,total);
        list(p);
    }
    private void collect(ServerPlayer p,int id){
        var data=ShipYardSavedData.get(p.server);
        var b=book(p);var jobs=b.getList("jobs",10);var job=find(jobs,id);
        if(job==null || job.getLong("end")<=0 || job.getLong("end")>System.currentTimeMillis()){
            say(p,"§c没有该成品或尚未完工");return;
        }
        var vault=data.profile(p.getUUID());
        if(vault.vaultUsed()>=vault.slotCap()){say(p,"§c保管库已满，成品保留");return;}
        var a=find(b.getList("plans",10),job.getInt("plan"));
        if(a==null){say(p,"§c源蓝图缺失，工单保留");return;}
        var bp=AircraftBlueprint.load(a.getCompound("bp").copy());
        if(bp==null || bp.blocks.isEmpty() || !BlueprintImportScan.inspect(bp).passed){
            say(p,"§c蓝图复审失败，工单保留");return;
        }
        var clean=BlueprintImportScan.sanitize(bp);
        if(clean==null){say(p,"§c空仓处理失败，工单保留");return;}
        var rec=new StoredShipRecord(UUID.randomUUID(),p.getUUID(),a.getString("name"),clean);
        vault.vault.add(rec);
        jobs.remove(job);
        audit(p,a,"入库 "+id+" / "+rec.storageId,0);
        say(p,"§a工单 "+id+" 已入库，可通过 /myship 放出");
    }

    static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> commands(){
        var root=Commands.literal("factory").requires(s->s.getEntity() instanceof ServerPlayer p
                && ShipYardPlayerAccess.mayUse(p) && !ArenaOps.blocksShipYard(p));
        root.executes(ctx->{
            var p=ctx.getSource().getPlayerOrException();
            ShipYardSavedData.get(p.server).factory.list(p);return 1;
        });
        root.then(Commands.literal("save").then(Commands.argument("ship",com.mojang.brigadier.arguments.LongArgumentType.longArg(1))
                .executes(ctx->{
                    var p=ctx.getSource().getPlayerOrException();
                    BlueprintImportOps.captureForFactory(p,com.mojang.brigadier.arguments.LongArgumentType.getLong(ctx,"ship"));
                    return 1;
                })));
        for(String type:new String[]{"dock","hangar"}){
            root.then(Commands.literal(type).then(Commands.argument("plan",IntegerArgumentType.integer(1))
                    .then(Commands.argument("count",IntegerArgumentType.integer(1,8)).executes(ctx->{
                        var p=ctx.getSource().getPlayerOrException();
                        ShipYardSavedData.get(p.server).factory.quote(p,IntegerArgumentType.getInteger(ctx,"plan"),
                                IntegerArgumentType.getInteger(ctx,"count"),type.equals("hangar"));return 1;
                    }))));
        }
        root.then(Commands.literal("pay").then(Commands.argument("quote",UuidArgument.uuid()).executes(ctx->{
            var p=ctx.getSource().getPlayerOrException();
            ShipYardSavedData.get(p.server).factory.pay(p,UuidArgument.getUuid(ctx,"quote"));return 1;
        })));
        root.then(Commands.literal("forget").then(Commands.argument("plan",IntegerArgumentType.integer(1)).executes(ctx->{
            var p=ctx.getSource().getPlayerOrException();
            ShipYardSavedData.get(p.server).factory.forget(p,IntegerArgumentType.getInteger(ctx,"plan"));return 1;
        })));
        root.then(Commands.literal("collect").then(Commands.argument("job",IntegerArgumentType.integer(1)).executes(ctx->{
            var p=ctx.getSource().getPlayerOrException();
            ShipYardSavedData.get(p.server).factory.collect(p,IntegerArgumentType.getInteger(ctx,"job"));return 1;
        })));
        return root;
    }
}
