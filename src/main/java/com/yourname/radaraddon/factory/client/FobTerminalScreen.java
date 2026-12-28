package com.yourname.radaraddon.factory.client;

import com.yourname.radaraddon.factory.FactoryNetwork;
import com.yourname.radaraddon.client.screen.TechBlueprintRenderer;
import com.yourname.radaraddon.logistics.SupplyRules;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.util.Mth;
import static com.yourname.radaraddon.factory.client.ConsoleCanvas.*;

/** Commands always reference stable backend IDs, never the visual index of a row. */
public final class FobTerminalScreen extends TerminalScreen {
    private static final String[] AREAS={"直升机停机坪","物资仓","维修站","步兵营地","机场跑道"};
    private static final int[] SIDE={15,9,12,11,15}, HEIGHT={8,5,6,5,8};
    private static final String[] MODE={"auto","truck","heli","plane","walk"};
    private static final String[] TRANSPORT={"自动","卡车","直升机","运输机","徒步"};
    private int threshold=-1,mode,qty=1;
    private String unit="",target="",cargo="";
    private boolean transferUnit,detail;
    private final DepotPanel panel=new DepotPanel();
    FobTerminalScreen(FactoryNetwork.Reply reply) { super(reply,"指挥终端","FOB    /    LOGISTICS"); }
    private void action(String op,String key,int value) {
        // A server refresh can arrive between drawing a button and clicking it.
        if ("transfer".equals(op) && (state.getBoolean("field") || !state.getBoolean("ready"))) return;
        send(op,key,value,false);
    }
    private void slider(double x) { threshold=Mth.clamp((int)Math.round((ui.x(x)-211)*100/165),0,100); }
    @Override public boolean mouseClicked(double x,double y,int b) {
        if(!detail && state.getBoolean("field") && b==0 && ui.x(x)>=207 && ui.x(x)<=380 && ui.y(y)>=148 && ui.y(y)<165) {
            slider(x); return true;
        }
        return super.mouseClicked(x,y,b);
    }
    @Override public boolean mouseDragged(double x,double y,int b,double dx,double dy) {
        if(threshold<0) return false;
        slider(x);return true;
    }
    @Override public boolean mouseReleased(double x,double y,int b) {
        if(threshold<0) return false;
        slider(x);action("threshold","",threshold); threshold=-1;return true;
    }
    private int pinned;
    private void areas(GuiGraphics g) {
        ui.card(9,38,184,264,LINE);
        ui.label(17,47,165,"01    蓝图区   /   SITE",AQUA);
        var areas=state.getList("areas",10);
        boolean airport=!state.getBoolean("field");
        int highlight=airport?4:pinned;
        if (!airport && ui.over(15,61,172,72)) highlight=(ui.my-61)/18;
        String measurement="",subject="";
        for(int row=0;row<(airport?1:4);row++) {
            int kind=airport?4:row,y=61+row*18;
            int width=SIDE[kind],depth=SIDE[kind],height=HEIGHT[kind];
            boolean found=false;
            for(var value:areas) {
                var t=(CompoundTag)value;
                if(t.getInt("type")!=kind) continue;
                var a=BlockPos.of(t.getLong("a"));
                var b=BlockPos.of(t.getLong("b"));
                width=Math.abs(a.getX()-b.getX())+1;
                depth=Math.abs(a.getZ()-b.getZ())+1;
                height=Math.abs(a.getY()-b.getY())+1;
                found=true;
            }
            boolean ok=found && width>=SIDE[kind] && depth>=SIDE[kind] && height>=HEIGHT[kind];
            String size=width+"×"+depth+"×"+height;
            boolean focus=kind==highlight;
            ui.fill(15,y,172,17,focus?WELL:DARK);
            if (focus) {
                ui.fill(15,y,2,17,MINT);
                measurement=(found?"实测  ":"至少  ")+size;
                subject="site/"+kind+"/"+width+"/"+depth+"/"+height;
            }
            int index=kind;
            if(!airport) ui.hit(15,y,172,17,()->pinned=index);
            ui.label(20,y+5,67,AREAS[kind],focus?MINT:PAPER);
            ui.compact(89,y+5,62,size,MUTED);
            ui.label(155,y+5,31,ok?"达标":found?"缺格":"未划区",ok?MINT:GOLD);
        }
        if(airport) {
            ui.compact(17,83,168,state.getBoolean("sea")?(state.getBoolean("barracks")?"海上 FOB  /  步兵与装甲":"航母  /  同舰军营可收陆军"):"陆基  /  军营与机场配对",JADE);
            ui.compact(17,96,168,"机械动力扳手右键两角划区",MUTED);
            ui.compact(17,109,168,state.getBoolean("ready")?"战略库在线":state.getString("reason"),state.getBoolean("ready")?MINT:GOLD);
            ui.label(17,122,168,"工业建材    "+state.getInt("materials"),PAPER);
        }
        String name=AREAS[highlight];
        String model="";
        if (!state.getBoolean("sea") && ui.over(211,199,165,19)) model="truck";
        else if (ui.over(211,225,165,19)) model="ch53";
        else if (!airport && ui.over(405,65,177,19)) model=state.getString("vehicle");
        else if (!airport && ui.over(405,87,177,19)) model="infantry";
        else if (ui.over(405,130,177,39) || (airport && transferUnit && ui.over(457,216,125,18)))
            model=find(state.getList("pool",10),unit).getString("model");
        if (!model.isEmpty()) {
            subject="unit/"+model;
            name=unitName(model);
            measurement="";
        }
        TechBlueprintRenderer.preview(g,15,137,172,121,subject,name,measurement);
        boolean road=state.getBoolean("road");
        int hp=state.getInt("hp");
        if (state.getBoolean("sea")) ui.compact(16,264,76,"武直整备 / 无需公路",JADE);
        else ui.label(16,264,76,road?"● 公路连通":"× 公路中断",road?MINT:RED);
        ui.label(97,264,89,"核心耐久 "+hp+"%",hp<35?RED:PAPER);
        ui.bar(16,277,170,3,hp*.01,hp<35?RED:MINT);
        ui.label(16,286,170,hp<35?"低耐久  /  警惕殉爆":"核心正常  ·  悬停查看蓝图",hp<35?RED:MUTED);
    }
    private void stock(String key,String title,int y,int trigger) {
        int n=state.getInt(key),max=state.getInt(key+"Max");
        double ratio=max>0?(double)n/max:0;
        int hue=ratio*100<trigger?GOLD:MINT;
        ui.compact(211,y,165,title+"    "+n+" / "+max,hue==GOLD?GOLD:PAPER);
        ui.bar(211,y+14,165,4,ratio,hue);
        ui.fill(211+165*trigger/100,y+12,1,8,AQUA);
    }
    private String price(String key) {
        int n=state.getInt(key);
        return n>0?"补购 "+n+" 券":"补购";
    }
    private void logistics() {
        ui.card(201,38,186,264,LINE);
        ui.label(211,49,165,"02    库存   /   SUPPLY",AQUA);
        ui.label(211,286,165,"弹药直发与补给箱  ·  悬停查看",MUTED);
        int value=threshold>=0?threshold:state.getInt("threshold");
        stock("ammo","弹药",69,value);
        stock("fuel","燃料",99,value);
        if(state.getBoolean("field")) {
            ui.label(211,134,162,"自动补货阈值    "+value+"%",PAPER);
            ui.bar(211,155,165,3,value*.01,JADE);
            ui.fill(209+165*value/100,151,5,11,JADE);
        } else if(state.getBoolean("sea")){
            ui.label(211,134,162,"直升机缺口    "+state.getInt("needHeli"),GOLD);
            ui.label(211,151,162,"岸舰 300 格内可直调",MUTED);
        } else {
            ui.label(211,134,162,"运力缺口    卡车 "+state.getInt("needTruck")+"  直升机 "+state.getInt("needHeli"),GOLD);
            ui.label(211,151,162,"在前线 FOB 调整补货阈值",MUTED);
        }
        ui.fill(211,173,165,1,LINE);
        ui.label(211,183,162,"运力   /   TRANSPORT",AQUA);
        if(state.getBoolean("sea"))ui.label(211,205,165,"海上基地不派陆路卡车",MUTED);
        else {
            ui.compact(211,205,75,"卡车 "+state.getInt("trucks")+"  缺"+state.getInt("needTruck"),PAPER);
            ui.button(288,199,88,19,price("truckPrice"),MINT,false,()->action("buy_truck","",1));
        }
        ui.compact(211,231,75,"直升机 "+state.getInt("helis")+"  缺"+state.getInt("needHeli"),PAPER);
        ui.button(288,225,88,19,price("heliPrice"),MINT,false,()->action("buy_heli","",1));
        boolean on=state.getBoolean("auto");
        ui.button(211,258,165,23,on?"■ 自动补充运输载具":"□ 自动补充运输载具",MINT,on,()->action("auto","",on?0:1));
    }
    private void offer(String key,String op,int y,int cd) {
        String name=state.getString(key);
        int price=state.getInt(key+"Price");
        boolean enabled=state.getBoolean("field") && state.getBoolean("active") && cd<=0 && !name.isBlank() && price>0;
        ui.compact(405,y+5,110,name.isBlank()?"暂无招募":unitName(name),PAPER);
        ui.button(515,y,67,19,price<=0?"—":price+" 券",MINT,false,enabled?()->action(op,"",1):null);
    }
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
        if(hired && "infantry".equals(model)) {
            // The server sends the actual squad type, including the hire marker.
            String name=row.getString("name").strip();
            if(!name.isEmpty() && !name.equals(model) && !name.equals("infantry · 雇佣")) return name;
        }
        return (hired?"雇佣 ":"")+unitName(model);
    }
    static String poolStatus(CompoundTag row) {
        return switch(row.getString("state")) {
            case "WAIT_STOCK" -> "待料";
            case "REARM" -> "整备 "+row.getInt("remaining")+"s";
            case "RECALL" -> row.getInt("remaining")>0?"整备 "+row.getInt("remaining")+"s":"归队中";
            default -> row.getBoolean("deployed")?"已部署":row.getBoolean("home")?"驻留":
                    row.getInt("remaining")>0?"整备 "+row.getInt("remaining")+"s":"在途";
        };
    }
    private CompoundTag find(ListTag list,String id) {
        for(var e:list) if(((CompoundTag)e).getString("id").equals(id)) return (CompoundTag)e;
        return list.getCompound(0);
    }
    private String next(String key,String id) {
        ListTag list=state.getList(key,10);
        for(int i=0;i<list.size();i++) if(list.getCompound(i).getString("id").equals(id))
            return list.getCompound((i+1)%list.size()).getString("id");
        return list.getCompound(0).getString("id");
    }
    private void garrison() {
        ui.card(395,38,196,264,LINE);
        int cd=state.getInt("cd");
        String time=cd>0?String.format("%d:%02d:%02d",cd/3600,cd/60%60,cd%60):
                state.getBoolean("fastcd")?"冷却 5s":"冷却 8h";
        if(state.getBoolean("field")) {
            ui.compact(405,49,179,"03    明牌招募  /  "+time,AQUA);
            offer("vehicle","hire_vehicle",65,cd);
            offer("infantry","hire_infantry",87,cd);
        } else {
            ui.label(405,49,179,"03    战略库  /  RESERVES",AQUA);
            ui.label(405,69,179,"雇佣兵可在前线 FOB 招募",MUTED);
            ui.label(405,89,179,state.getBoolean("sea")?"可手动靠岸或按波次自动投送":"调拨单位到前线后派出",PAPER);
        }
        var pool=state.getList("pool",10);
        var row=find(pool,unit);
        unit=row.getString("id");
        final String selected=unit;
        boolean busy=row.getBoolean("deployed");
        boolean can=!selected.isEmpty();
        boolean parked=can && row.getBoolean("home");
        boolean returning="RECALL".equals(row.getString("state"));
        String status=poolStatus(row);
        ui.label(405,116,175,"虚拟驻留池    /    "+pool.size(),JADE);
        String title=can?ui.fit(poolName(row),167-ui.font.width(" · "+status+"  ›"))+" · "+status:"暂无驻留单位";
        ui.button(405,130,177,18,title+"  ›",PAPER,false,can?()->unit=next("pool",selected):null);
        if(busy) {
            ui.button(405,151,86,18,"返航补给",JADE,false,returning?null:()->action("service",selected,1));
            boolean force=row.getBoolean("force");
            ui.button(495,151,87,18,force?"强制收回":"收回驻留",force?GOLD:MINT,false,
                    force?()->action("force_recall",selected,1):returning?null:()->action("recall",selected,1));
        } else {
            boolean landing=state.getBoolean("sea")&&!SupplyRules.carrierAllows(row.getString("model"),false);
            ui.button(405,151,86,18,landing&&can?"靠岸投送":"派出",JADE,false,parked&&(!landing||row.getBoolean("canLand"))?()->action(landing?"land":"deploy",selected,1):null);
            ui.button(495,151,87,18,"划入填线池",JADE,false,parked&&!state.getBoolean("sea")&&!row.getBoolean("mercenary")?()->action("fill",selected,1):null);
        }
        if(state.getBoolean("field")) {
            receiving();
            return;
        }
        var dest=find(state.getList("targets",10),target);
        target=dest.getString("id");
        final String to=target;
        ui.label(405,180,176,"基地调拨   /   TRANSFER",AQUA);
        ui.button(405,195,177,18,to.isEmpty()?"没有可选目的地":"→ "+dest.getString("name")+"  ›",dest.getBoolean("ready")?JADE:GOLD,false,
                to.isEmpty()?null:()->target=next("targets",to));
        var stock=find(state.getList("cargo",10),cargo);
        cargo=stock.getString("id");
        final String goods=transferUnit?selected:cargo;
        int limit=transferUnit?1:Math.max(1,stock.getInt("count"));
        qty=Mth.clamp(qty,1,limit);
        ui.button(405,216,48,18,transferUnit?"单位":"物资",MINT,transferUnit,()->{transferUnit=!transferUnit;qty=1;});
        ui.button(457,216,125,18,transferUnit?poolName(row):stock.isEmpty()?"无可用物资":unitName(stock.getString("name"))+" ×"+limit+" ›",PAPER,false,
                transferUnit?null:()->{cargo=next("cargo",goods);qty=1;});
        boolean maritime=state.getBoolean("sea")||dest.getBoolean("sea");
        if(maritime&&mode!=2)mode=0;
        ui.button(405,237,61,18,TRANSPORT[mode]+" ›",JADE,false,()->mode=maritime?(mode==0?2:0):(mode+1)%MODE.length);
        ui.button(470,237,23,18,"−",AQUA,false,()->qty=Math.max(1,qty-(hasShiftDown()?16:1)));
        ui.label(498,242,55,"×"+qty,PAPER);
        ui.button(557,237,25,18,"+",AQUA,false,()->qty=Math.min(limit,qty+(hasShiftDown()?16:1)));
        boolean blocked=transferUnit&&parked&&maritime&&!SupplyRules.carrierAllows(row.getString("model"),
                (!state.getBoolean("sea")||state.getBoolean("barracks"))&&(!dest.getBoolean("sea")||dest.getBoolean("barracks")));
        boolean send=!blocked&&state.getBoolean("ready") && !to.isEmpty() && !goods.isEmpty() && (transferUnit||stock.getInt("count")>0) && (!transferUnit || parked) && dest.getBoolean("ready");
        ui.button(405,264,177,23,blocked?"舰上编制不符或缺军营":"确认调拨",MINT,send,send?()->action("transfer",to+"|"+goods+"|"+MODE[mode],qty):null);
    }
    private void receiving() {
        boolean ready=state.getBoolean("ready");
        ui.label(405,180,176,"前线收货   /   INBOUND",AQUA);
        ui.fill(405,195,177,92,DARK);
        ui.label(413,204,160,ready?"仅接收后方调拨":"暂不可收货",ready?MINT:GOLD);
        ui.label(413,221,160,ready?"在后方战略库选择本基地，":state.getString("reason"),PAPER);
        ui.label(413,235,160,ready?"调入物资或驻留单位。":"就绪后从后方战略库调入物资。",PAPER);
        ui.fill(413,254,160,1,LINE);
        ui.label(413,266,160,"工业建材    "+state.getInt("materials"),MINT);
    }
    @Override String draw(GuiGraphics g,float pt) {
        ui.button(397,6,68,18,"01 总览",MINT,!detail,()->{
            if(!detail)return;
            detail=false;unit=panel.unit;target=panel.target;cargo=panel.cargo;transferUnit=panel.byUnit;
        });
        ui.button(469,6,122,18,"02 单位与物资明细",MINT,detail,()->{
            if(!detail){panel.unit=unit;panel.target=target;panel.cargo=cargo;panel.byUnit=transferUnit;}
            detail=true;threshold=-1;
        });
        if(detail)return panel.draw(ui,state,this::action,null);
        logistics(); garrison(); areas(g);
        if(ui.over(201,38,186,92)||ui.over(201,283,186,18))return AMMO_GUIDE;
        var selected=find(state.getList("pool",10),unit);
        if(ui.over(405,130,177,39) && !selected.getString("recallHint").isEmpty())return selected.getString("recallHint");
        if(ui.over(405,151,86,18) && state.getBoolean("sea") && !selected.getBoolean("deployed")
                && !SupplyRules.carrierAllows(selected.getString("model"),false))
            return DepotPanel.wave(state,selected);
        if(ui.over(405,130,177,39) && "WAIT_STOCK".equals(selected.getString("state")))
            return "待料  /  飞机已离场，等待弹药或建材补足后整备。";
        if(ui.over(405,151,177,18) && selected.getBoolean("deployed"))
            return "返航补给将在整备后继续任务，收回驻留会让单位留在基地。";
        if(ui.over(495,151,87,18)) return "填线后，该常规编制将转入就近已占领战区，退出驻留池与直接指挥。";
        if(ui.over(405,65,177,41) && state.getBoolean("field"))
            return "单击价格招募一项。载具和班组共用本基地的 "+(state.getBoolean("fastcd")?"5 秒":"8 小时")+"冷却。";
        if(!ui.over(9,38,184,264)&&!ui.over(395,38,196,264)&&!ui.over(201,130,186,172))
            return AMMO_GUIDE;
        if(state.getBoolean("field"))
            return "扳手 + Shift 滚轮切换区域   /   拖动滑块调整补货阈值   /   单击单位名称切换驻留单位";
        return "单击名称切换调拨目标   /   Shift 加减 16   /   补购消耗绿宝石券";
    }
}
