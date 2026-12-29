package com.yourname.radaraddon.factory.client;

import com.yourname.radaraddon.logistics.SupplyRules;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.registries.ForgeRegistries;
import static com.yourname.radaraddon.factory.client.ConsoleCanvas.*;


/** The physical terminal and command map render the same read-only server manifest. */
final class DepotPanel {
    String unit="",target="",cargo="";
    boolean byUnit;
    private int amount=1,groupPage,cargoPage;
    private boolean trips;
    private String focus="",hint="";
    private CompoundTag last;
    private final Map<String,int[]> totals=new LinkedHashMap<>();
    private final Map<String,String> names=new LinkedHashMap<>();
    private final List<String> models=new ArrayList<>();
    private static final int LINES=7, STOCK_ROWS=9;
    private CompoundTag selected,goods,dest;

    static String unitName(String model) {
        return switch(model) {
            case "infantry" -> "步兵班组";
            case "ifv8" -> "IFV8 步兵战车";
            case "n54","n90m","n1000" -> model.toUpperCase(java.util.Locale.ROOT)+" 主战坦克";
            case "z90m" -> "Z90M 装甲车";
            case "truck" -> "运输卡车";
            case "ch53" -> "CH-53 运输机";
            case "rseji" -> "武装直升机";
            case "rseji-aa" -> "防空武直";
            case "rseji-AGM" -> "反装甲武直";
            case "rseji-rk" -> "火箭武直";
            case "rseji-tv" -> "长钉电视制导武直";
            case "rseji-kh38" -> "KH-38MT 武直";
            case "attack" -> "对地攻击机";
            case "fighter" -> "重型战斗机";
            case "il76" -> "IL-76 运输机";
            case "industrial_materials" -> "工业建材";
            case "fuel_supply" -> "燃料补给";
            default -> model;
        };
    }
    static String poolName(CompoundTag row) {
        String model=row.getString("model");
        boolean hired=row.getBoolean("mercenary");
        if("infantry".equals(model)||"squad".equals(model)) {
            // The server sends the actual squad type, including the hire marker.
            String name=row.getString("name").strip();
            if(!name.isEmpty() && !name.equals(model) && !name.equals("infantry · 雇佣")) return name;
        }
        return (hired?"雇佣 ":"")+unitName(model);
    }
    static String poolStatus(CompoundTag row){
        int remaining=row.getInt("remaining");
        return row.getString("status")+(remaining>0?" "+remaining+"s":"");
    }
    String summary(){
        int total=0,home=0,deployed=0;
        for(int[] n:totals.values()){total+=n[0];home+=n[1];deployed+=n[2];}
        return "编制 "+total+"   待命 "+home+"   出战 "+deployed;
    }
    static String transferKey(String target,String cargo,String mode,boolean deploy){
        return target+"|"+cargo+"|"+mode+(deploy?"|deploy":"");
    }
    private int[] group(String name){return totals.computeIfAbsent(name,k->new int[5]);}
    void refresh(CompoundTag state) {
        if(last==state)return;
        last=state;
        totals.clear();models.clear();names.clear();
        for(var e:state.getList("pool",10)){
            var row=(CompoundTag)e;
            var n=group(row.getString("model"));n[0]++;
            n[row.getBoolean("home")?1:row.getBoolean("deployed")?2:3]++;
        }
        for(var e:state.getList("freight",10)){
            var row=(CompoundTag)e;
            if(row.getBoolean("out"))for(String key:List.of("carrier","unit")){
                if(!row.contains(key))continue;
                var n=group(row.getString(key));n[0]++;n[3]++;
            }
            if(row.contains("goods"))label(row.getString("goods"));
        }
        var lost=state.getCompound("lost");
        for(String k:lost.getAllKeys())group(k)[4]=lost.getInt(k);
        models.addAll(totals.keySet());
        for(var e:state.getList("cargo",10))label(((CompoundTag)e).getString("id"));
        if(!totals.containsKey(focus)){
            focus=lookup(state.getList("pool",10),unit).getString("model");
            if(focus.isEmpty()&&!models.isEmpty())focus=models.get(0);
            groupPage=Math.max(0,models.indexOf(focus))/LINES;
        }
    }
    String label(String key) {
        return names.computeIfAbsent(key,k->{
            if(SupplyRules.MATERIALS.equals(k)||SupplyRules.FUEL.equals(k))return unitName(k.substring(k.indexOf(':')+1));
            if("createbigcannons:autocannon_cartridge".equals(k))return "机炮弹";
            var id=ResourceLocation.tryParse(k);
            var item=id==null?null:ForgeRegistries.ITEMS.getValue(id);
            if(item!=null && item!=net.minecraft.world.item.Items.AIR)return item.getDescription().getString();
            return unitName(k.substring(k.indexOf(':')+1));
        });
    }
    private static CompoundTag lookup(ListTag list,String id){
        for(var e:list)if(id.equals(((CompoundTag)e).getString("id")))return (CompoundTag)e;
        return list.getCompound(0);
    }
    private static String next(ListTag list,String id){
        for(int i=0;i<list.size();i++)if(id.equals(list.getCompound(i).getString("id")))
            return list.getCompound((i+1)%list.size()).getString("id");
        return list.getCompound(0).getString("id");
    }
    private static String choose(ListTag pool,String type,String after){
        String first="";boolean found=after.isEmpty();
        for(var e:pool){
            var t=(CompoundTag)e;
            if(!type.equals(t.getString("model")))continue;
            String id=t.getString("id");
            if(first.isEmpty())first=id;
            if(found)return id;
            if(id.equals(after))found=true;
        }
        return first;
    }

    String draw(ConsoleCanvas ui,CompoundTag state,DepotAction action,Runnable aim){
        refresh(state);
        hint="";
        var pool=state.getList("pool",10);
        selected=lookup(pool,unit);
        if(!focus.equals(selected.getString("model"))){
            unit=choose(pool,focus,"");
            selected=unit.isEmpty()?new CompoundTag():lookup(pool,unit);
        }
        unit=selected.getString("id");
        if(unit.isEmpty())byUnit=false;
        dest=lookup(state.getList("targets",10),target);target=dest.getString("id");
        goods=lookup(state.getList("cargo",10),cargo);cargo=goods.getString("id");
        units(ui,state,pool,action,aim);
        chart(ui,state,action);
        stock(ui,state);
        if(!hint.isEmpty())return hint;
        if(!selected.getString("recallHint").isEmpty())return selected.getString("recallHint");
        if(land(state,selected))return wave(state,selected);
        return "选择兵种后点选具体编制   /   点地图选目的地   /   Shift 加减 16   /   在途页查看配送与待料";
    }
    static String wave(CompoundTag state,CompoundTag row){
        String why=state.getString("landingHint");
        if(!why.isEmpty())return why;
        return row.getBoolean("canLand")?"投送至当前战役海岸或就近已加载干地，自动与手动共用波次":"该编制不在驻留状态或正在执行任务";
    }
    private static boolean land(CompoundTag state,CompoundTag row){
        return state.getBoolean("sea")&&!row.isEmpty()&&!SupplyRules.carrierAllows(row.getString("model"),false);
    }
    private void units(ConsoleCanvas ui,CompoundTag state,ListTag pool,DepotAction action,Runnable aim){
        ui.card(9,38,190,264,LINE);
        int pages=Math.max(1,(models.size()+LINES-1)/LINES);
        groupPage=Math.min(groupPage,pages-1);
        ui.label(16,47,122,"编制   "+(groupPage+1)+" / "+pages,AQUA);
        ui.button(149,43,20,16,"‹",JADE,false,groupPage>0?()->groupPage--:null);
        ui.button(172,43,20,16,"›",JADE,false,groupPage+1<pages?()->groupPage++:null);
        ui.label(16,65,70,"兵种",MUTED);
        ui.compact(91,65,101,"总    驻    战    借    损",MUTED);
        if(ui.over(15,61,178,14))hint="总含在途  /  驻留、已部署、借调或整备  /  损为本基地最近记录，不计入现有总数";
        int y=79;
        for(int i=groupPage*LINES;i<Math.min(models.size(),(groupPage+1)*LINES);i++,y+=16){
            String model=models.get(i);
            int[] n=totals.get(model);
            boolean hover=ui.over(15,y,178,15);
            ui.fill(15,y,178,15,model.equals(focus)||hover?WELL:DARK);
            if(model.equals(focus))ui.fill(15,y,2,15,MINT);
            ui.label(19,y+4,70,unitName(model),model.equals(focus)?MINT:PAPER);
            for(int j=0;j<5;j++)ui.compact(92+20*j,y+4,19,""+n[j],j==4&&n[j]>0?RED:j==1?MINT:PAPER);
            if(hover)hint=unitName(model)+"   总计 "+n[0]+"   驻留 "+n[1]+"   部署 "+n[2]+"   借调 / 整备 "+n[3]+"   近期损失 "+n[4];
            ui.hit(15,y,178,15,()->{unit=choose(pool,model,focus.equals(model)?unit:"");focus=model;byUnit=!unit.isEmpty();amount=1;});
        }
        if(models.isEmpty())ui.label(21,108,171,"暂无驻留编制",MUTED);
        String id=unit;
        ui.fill(16,194,176,1,LINE);
        ui.label(16,201,175,selected.isEmpty()?"未选中编制":poolName(selected)+"    "+id.substring(0,Math.min(id.length(),6)),JADE);
        ui.button(16,216,176,18,selected.isEmpty()?"无可用单位":poolStatus(selected)+"   /   下一单位   ›",PAPER,false,
                selected.isEmpty()?null:()->{unit=choose(pool,focus,id);byUnit=true;amount=1;});
        if(land(state,selected)&&!selected.getBoolean("deployed")){
            boolean can=selected.getBoolean("canLand")&&state.getString("landingHint").isEmpty();
            ui.button(16,240,aim==null?176:86,21,"靠岸投送",MINT,false,can?()->action.send("land",id,1):null);
            if(aim!=null)ui.button(106,240,86,21,"地图指定",GOLD,false,can?aim:null);
            ui.label(16,274,176,can?"舰岸 300 格   /   波次就绪":wave(state,selected),can?JADE:GOLD);
        }else if(selected.getBoolean("deployed")){
            boolean back="RECALL".equals(selected.getString("state"));
            boolean force=selected.getBoolean("force");
            ui.button(16,240,176,21,force?"强制收回驻留":back?"归队中":"收回驻留",force?GOLD:MINT,false,
                    back&&!force?null:()->action.send(force?"force_recall":"recall",id,1));
            ui.label(16,274,176,selected.getString("recallHint"),GOLD);
        }else{
            boolean deploy=aim==null&&selected.getBoolean("home")&&state.getBoolean("ready");
            ui.button(16,240,176,21,aim==null?"从基地派出":"选择单位调拨",JADE,byUnit,
                    deploy?()->action.send("deploy",id,1):aim!=null&&selected.getBoolean("home")?()->{byUnit=true;amount=1;}:null);
            ui.label(16,274,176,"总数含借调，不含近期战损",MUTED);
        }
    }

    // Mirror automatic transport eligibility without pathfinding or reserving a vehicle on a UI poll.
    private String link(CompoundTag state,CompoundTag row){
        if(state.getBoolean("field")||!state.getBoolean("ready")||!row.getBoolean("ready"))return "";
        boolean land=!state.getBoolean("sea")&&!row.getBoolean("sea");
        String load=byUnit?selected.getString("model"):"";
        if(byUnit&&!SupplyRules.carrierAllows(load,false)&&
                ((state.getBoolean("sea")&&!state.getBoolean("barracks"))||
                 (row.getBoolean("sea")&&!row.getBoolean("barracks"))))return "";
        if(row.getBoolean("direct"))return "靠港直达";
        if(!row.getBoolean("capacity"))return "";
        if(land&&state.getInt("trucks")>(load.equals("truck")?1:0))return "卡车，发出时复核公路";
        if(!row.getBoolean("air"))return "";
        if(state.getInt("helis")>(load.equals("ch53")?1:0))return "CH-53";
        if(land&&!row.getBoolean("field")&&state.getInt("planes")>(load.equals("il76")?1:0))return "IL-76";
        return "";
    }

    private void chart(ConsoleCanvas ui,CompoundTag state,DepotAction action){
        ui.card(205,38,190,264,LINE);
        ui.label(212,47,171,"节点与调拨   /   ROUTES",AQUA);
        var targets=state.getList("targets",10);
        ui.fill(212,63,176,106,DARK);
        for(int n=0;n<7;n++)ui.fill(223+n*25,64,1,104,0xff11312e);
        for(int n=0;n<4;n++)ui.fill(213,78+n*25,174,1,0xff11312e);
        int x=state.getInt("x"),z=state.getInt("z");
        double span=64;
        for(var e:targets){var row=(CompoundTag)e;span=Math.max(span,Math.hypot(row.getInt("x")-x,row.getInt("z")-z));}
        double zoom=45/span;
        ui.label(215,66,50,"N ↑",MUTED);
        for(int pass=0;pass<2;pass++)for(var e:targets){
            var row=(CompoundTag)e;
            int dx=row.getInt("x")-x,dz=row.getInt("z")-z;
            int px=(int)Math.round(dx*zoom),py=(int)Math.round(dz*zoom);
            String id=row.getString("id");
            boolean pick=id.equals(target);
            String mode=link(state,row);
            boolean route=!mode.isEmpty();
            if(pass==0){
                if(route)for(int i=1;i<16;i++)ui.fill(300+px*i/16,116+py*i/16,1,1,pick?MINT:LINE);
                continue;
            }
            int ax=300+px,ay=116+py;
            int col=row.getBoolean("sea")?BLUE:row.getBoolean("field")?GOLD:JADE;
            ui.fill(ax-3,ay-3,7,7,route?col:MUTED);
            if(pick){ui.fill(ax-5,ay-5,11,1,col);ui.fill(ax-5,ay+5,11,1,col);}
            ui.hit(ax-5,ay-5,11,11,()->target=id);
            if(ui.over(ax-5,ay-5,11,11))hint=row.getString("name")+"   "+Math.round(Math.hypot(dx,dz))+" m   "+(route?mode:!row.getBoolean("ready")?row.getString("reason"):"无可用链路，检查发货端、运力与设施");
        }
        ui.fill(296,115,9,3,PAPER);ui.fill(299,112,3,9,PAPER);
        if(targets.isEmpty())ui.label(246,140,138,"暂无其他基地",MUTED);
        ui.button(212,174,176,18,target.isEmpty()?"无可选基地":"→ "+dest.getString("name")+"  ›",JADE,false,
                target.isEmpty()?null:()->target=next(targets,target));
        int max=byUnit?1:Math.max(1,Math.min(256,goods.getInt("count")));
        amount=Math.max(1,Math.min(max,amount));
        ui.button(212,198,48,18,byUnit?"单位":"物资",MINT,byUnit,unit.isEmpty()?null:()->{byUnit=!byUnit;amount=1;});
        ui.label(266,203,122,byUnit?poolName(selected):label(cargo),PAPER);
        ui.button(212,222,26,18,"−",AQUA,false,amount>1?()->amount=Math.max(1,amount-(Screen.hasShiftDown()?16:1)):null);
        ui.button(362,222,26,18,"+",AQUA,false,amount<max?()->amount=Math.min(max,amount+(Screen.hasShiftDown()?16:1)):null);
        ui.label(251,227,105,"× "+amount+"   /   "+max,PAPER);
        String key=transferKey(target,byUnit?unit:cargo,"auto",false);
        String mode=link(state,dest);
        boolean send=!mode.isEmpty()&&
                (byUnit?selected.getBoolean("home"):goods.getInt("count")>0);
        if(ui.over(212,247,176,22)&&!state.getBoolean("field"))hint=mode.isEmpty()
                ?"暂无调拨链路，检查双方设施、机场区和空闲运力":send?mode+"  /  出发时复核库存、仓位和运力":"驻留单位或可用库存不足";
        int quantity=amount;
        ui.button(212,247,176,22,state.getBoolean("field")?"前线只接收调拨":"确认调拨",MINT,send,send?()->action.send("transfer",key,quantity):null);
        ui.label(212,279,176,"航母",BLUE);ui.label(250,279,120,"后方",JADE);ui.label(289,279,96,"前线",GOLD);
        ui.label(329,279,60,"本地 ＋",PAPER);
    }

    private void stock(ConsoleCanvas ui,CompoundTag state){
        ui.card(401,38,190,264,LINE);
        ui.button(408,44,84,18,"库存",JADE,!trips,()->{trips=false;cargoPage=0;});
        ui.button(496,44,88,18,"在途 / 待料",JADE,trips,()->{trips=true;cargoPage=0;});
        var list=state.getList(trips?"freight":"cargo",10);
        var pool=state.getList("pool",10);
        int size=list.size();
        if(trips)for(var e:pool)if("WAIT_STOCK".equals(((CompoundTag)e).getString("state")))size++;
        int pages=Math.max(1,(size+STOCK_ROWS-1)/STOCK_ROWS);
        cargoPage=Math.min(cargoPage,pages-1);
        int first=cargoPage*STOCK_ROWS;
        ui.label(408,69,176,trips?"行程     /     货单与状态":"品名                 现有 / 上限",MUTED);
        int printed=0;
        for(int i=first;i<Math.min(list.size(),first+STOCK_ROWS);i++){
            var row=list.getCompound(i);
            int y=83+printed++*18;
            String id=row.getString("id");
            if(!trips){
                boolean hover=ui.over(407,y,178,17);
                ui.fill(407,y,178,17,hover||id.equals(cargo)?WELL:DARK);
                ui.label(410,y+5,88,label(id),id.equals(cargo)?MINT:PAPER);
                ui.compact(500,y+5,82,row.getInt("count")+" / "+row.getInt("max"),row.getInt("count")>0?PAPER:MUTED);
                if(hover)hint=label(id)+"   "+id+"   × "+row.getInt("count")+" / "+row.getInt("max");
                ui.hit(407,y,178,17,()->{cargo=id;byUnit=false;amount=1;});
            }else{
                String status=row.getBoolean("blocked")?"中断":row.getBoolean("back")?"返程":row.getBoolean("out")?"发往":"来自";
                String freight=row.contains("unit")?unitName(row.getString("unit")):
                        row.contains("goods")?label(row.getString("goods"))+" ×"+row.getInt("amount"):"空载";
                ui.label(410,y+5,37,status,row.getBoolean("blocked")?RED:JADE);
                ui.label(449,y+5,134,freight,PAPER);
                if(ui.over(408,y,176,17))hint=status+" "+row.getString("other")+"   "+row.getString("mode")+"   "+freight;
            }
        }
        if(trips){
            int j=list.size();
            for(var e:pool){
                var u=(CompoundTag)e;
                if(!"WAIT_STOCK".equals(u.getString("state"))||j++<first)continue;
                if(printed>=STOCK_ROWS)break;
                ui.label(410,88+18*printed++,172,"待料   "+poolName(u),GOLD);
            }
        }
        if(size==0)ui.label(423,115,156,trips?"暂无在途或待料项":"库存为空",MUTED);
        ui.button(408,254,28,18,"‹",JADE,false,cargoPage>0?()->cargoPage--:null);
        ui.label(461,259,85,(cargoPage+1)+" / "+pages,JADE);
        ui.button(556,254,28,18,"›",JADE,false,cargoPage+1<pages?()->cargoPage++:null);
        ui.label(408,282,174,trips?"悬停查看路线与运力":"按物品独立计量，单次最多 256",MUTED);
    }
}
