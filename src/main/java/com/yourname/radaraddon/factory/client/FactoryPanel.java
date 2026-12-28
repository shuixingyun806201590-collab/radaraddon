package com.yourname.radaraddon.factory.client;

import com.yourname.radaraddon.campaign.client.OperationScreen;
import com.yourname.radaraddon.campaign.client.ParkScreen;
import com.yourname.radaraddon.company.tech.HeavyRecipes;
import com.yourname.radaraddon.company.tech.TechSnapshot;
import com.yourname.radaraddon.company.tech.TechSnapshot.RecipeView;
import com.yourname.radaraddon.factory.FactoryNetwork;
import com.yourname.radaraddon.industry.Industry;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;
import java.util.*;
import static com.yourname.radaraddon.factory.FactoryNetwork.Kind.*;
import static com.yourname.radaraddon.factory.client.ConsoleCanvas.*;

public final class FactoryPanel {
    private static final String[] TABS={"后勤物资","军工装备","友军编制"};
    private final ConsoleCanvas ui=new ConsoleCanvas();
    private final List<RecipeView> rows=new ArrayList<>();
    private TechSnapshot last;
    private BlockPos hall;
    private CompoundTag state=new CompoundTag();
    private int tab,qty=1,offset,tick;
    private boolean auto,unlocked;
    private String selected="",target="",message="";
    private long until;

    private int seconds(RecipeView recipe,int batches) {
        int normal=recipe.seconds*batches;
        return state.getBoolean("fastcd")?Math.min(5,normal):normal;
    }

    public void enter(BlockPos hall,String recipe) {
        this.hall=hall;
        selected=recipe;
        tab=recipe.isEmpty()?0:HeavyRecipes.category(recipe);
        offset=0; qty=1; tick=0; last=null; unlocked=false;
        refresh();
    }
    private void refresh() { FactoryNetwork.request(STOCK,hall,"","",0,false); }
    public void tick() { if(++tick%20==0) refresh(); }
    public void update(CompoundTag tag,String msg) {
        state=tag;
        if(!msg.isBlank()) { message=msg; until=Util.getMillis()+3600; }
    }
    public boolean click(double x,double y,int b) {
        if(b==0 && rows.size()>10 && ui.x(x)>=215 && ui.x(x)<225 && ui.y(y)>=80 && ui.y(y)<328) {
            offset=Mth.clamp((int)Math.round((ui.y(y)-80)/248*rows.size())-5,0,rows.size()-10);
            return true;
        }
        return ui.click(x,y,b);
    }
    public boolean scroll(double x,double y,double delta) {
        int step=(int)Math.signum(delta);
        if(ui.x(x)<225) offset=Mth.clamp(offset-step*3,0,Math.max(0,rows.size()-10));
        else if(ui.y(y)<190) qty=Mth.clamp(qty+step,1,16);
        return true;
    }
    private void rebuild(TechSnapshot tech) {
        if(last==tech) return;
        boolean locate=last==null;
        last=tech;
        rows.clear();
        for(var r:tech.recipes) if(HeavyRecipes.category(r.id)==tab && (!unlocked||r.unlocked)) rows.add(r);
        rows.sort(Comparator.comparing(r->!r.unlocked));
        if(!rows.isEmpty() && rows.stream().noneMatch(r->r.id.equals(selected))) selected=rows.get(0).id;
        if(locate) for(int i=0;i<rows.size();i++) if(rows.get(i).id.equals(selected)) { offset=i; break; }
        offset=Mth.clamp(offset,0,Math.max(0,rows.size()-10));
    }
    private void choose(String id) { selected=id; qty=1; }
    private void page(int n) { offset=Mth.clamp(offset+n,0,Math.max(0,rows.size()-10)); }
    private void catalog(GuiGraphics g) {
        for(int i=0;i<3;i++) {
            int k=i;
            ui.button(9+71*i,36,69,19,TABS[i],i==2?BLUE:MINT,tab==i,()->{
                tab=k; choose(""); offset=0; last=null;
            });
        }
        ui.label(12,64,86,rows.size()>10?(offset+1)+"–"+(offset+10)+" / "+rows.size():"图纸  /  "+rows.size(),MUTED);
        ui.button(103,60,70,16,unlocked?"仅已解锁":"含未解锁",MINT,unlocked,()->{unlocked=!unlocked;offset=0;last=null;});
        ui.button(177,60,20,16,"‹",MINT,false,()->page(-10));
        ui.button(199,60,20,16,"›",MINT,false,()->page(10));
        if(rows.isEmpty()) ui.label(18,94,192,"此分类暂无可用图纸",GOLD);
        for(int i=0;i<10 && i+offset<rows.size();i++) {
            var r=rows.get(i+offset);
            int y=80+25*i;
            boolean focus=selected.equals(r.id);
            ui.fill(9,y,206,23,focus?WELL:ui.over(9,y,206,23)?LINE:CARD);
            ui.fill(9,y,2,23,focus?MINT:r.unlocked?LINE:0xff775d3d);
            if(tab==2) {
                ui.label(16,y+7,16,HeavyRecipes.isAir(r.id)?"空":"陆",BLUE);
            } else if(ForgeRegistries.ITEMS.containsKey(new ResourceLocation(r.outputId))) {
                g.renderItem(new ItemStack(ForgeRegistries.ITEMS.getValue(new ResourceLocation(r.outputId))),15,y+3);
            }
            ui.label(37,y+7,134,r.name,focus?MINT:r.unlocked?PAPER:MUTED);
            ui.label(174,y+7,40,r.unlocked?seconds(r,1)+"s":"锁定",r.unlocked?MUTED:GOLD);
            ui.hit(9,y,206,23,()->choose(r.id));
        }
        if(rows.size()>10) {
            int len=Math.max(9,2480/rows.size());
            ui.fill(217,80,4,248,ui.over(215,80,10,248)?MUTED:LINE);
            ui.fill(217,80+(248-len)*offset/(rows.size()-10),4,len,MINT);
        }
    }
    private CompoundTag base() {
        for(var t:state.getList("bases",10)) if(((CompoundTag)t).getString("id").equals(target)) return (CompoundTag)t;
        return new CompoundTag();
    }
    public void draw(Screen parent,GuiGraphics g,TechSnapshot tech,int w,int h,int mx,int my,Runnable back) {
        rebuild(tech);
        ui.begin(g,w,h,mx,my,"制造序列","FACTORY / PRODUCTION","← 大厅",back);
        ui.label(283,11,117,"绿宝石券 "+tech.walletCheque,GOLD);
        ui.label(405,11,116,"研发点 "+tech.walletRp,AQUA);
        if(Industry.ENABLED) ui.button(536,6,55,18,"工业园",AQUA,false,()->Minecraft.getInstance().setScreen(new ParkScreen(parent)));
        catalog(g);
        ui.card(227,36,364,146,LINE);
        var recipe=tech.recipe(selected);
        if(recipe!=null && !rows.isEmpty()) schematic(parent,recipe,tech);
        else ui.label(240,49,336,"图纸  //  SCHEMATIC     等待生产目录",MUTED);
        bays(state.getList("jobs",10),tech);
        ui.end();
    }
    private static String materialName(String id) {
        return switch(id) {
            case HeavyRecipes.MATERIALS -> "工业建材";
            case HeavyRecipes.FUEL -> "燃料补给";
            case "minecraft:iron_ingot" -> "铁锭";
            case "minecraft:copper_ingot" -> "铜锭";
            case "minecraft:stone_bricks" -> "石砖";
            case "minecraft:coal" -> "煤炭";
            case "minecraft:gunpowder" -> "火药";
            case "minecraft:redstone" -> "红石";
            case "create:andesite_alloy" -> "安山合金";
            default -> {
                var item=ForgeRegistries.ITEMS.getValue(new ResourceLocation(id));
                yield item==null?id:item.getDescription().getString();
            }
        };
    }
    private void schematic(Screen parent,RecipeView r,TechSnapshot tech) {
        ui.label(236,44,119,"图纸  //  SCHEMATIC",AQUA);
        ui.label(356,44,165,r.name,PAPER);
        ui.label(523,44,62,"×"+(qty*r.outputCount),MINT);
        ui.fill(236,58,346,1,LINE);
        var stock=state.getCompound("stock");
        boolean enough=true;
        for(int i=0;i<r.inputs.size();i++) {
            var cost=r.inputs.get(i);
            int need=cost.count()*qty,have=stock.getInt(cost.itemId());
            int x=236+i%2*175,y=65+i/2*14;
            ui.label(x,y,78,materialName(cost.itemId()),PAPER);
            ui.label(x+79,y,92,have+" / "+need,have<need?RED:MINT);
            enough&=have>=need;
        }
        ui.label(236,94,345,"库存 / 需求     出货口  +  相邻容器  +  背包",MUTED);
        ui.label(236,112,43,"批量",PAPER);
        ui.button(276,107,20,17,"−",AQUA,false,()->qty=Math.max(1,qty-1));
        ui.label(301,112,30,"×"+qty,PAPER);
        ui.button(331,107,20,17,"+",AQUA,false,()->qty=Math.min(16,qty+1));
        ui.button(355,107,34,17,"×16",AQUA,false,()->qty=16);
        ui.label(396,112,83,seconds(r,qty)+" 秒",PAPER);
        var port=state.getCompound("port");
        var dest=base();
        boolean cargo=!HeavyRecipes.strategicProduct(r.id,r.outputId).isEmpty();
        boolean strategic=tab==2 || cargo&&!target.isEmpty();
        boolean shipBlocked=tab==2 && dest.getBoolean("sea") && !HeavyRecipes.carrierEligible(r.id,dest.getBoolean("barracks"));
        boolean valid=!strategic || dest.getBoolean("ready") && !shipBlocked;
        boolean enabled=!state.isEmpty() && enough && r.unlocked && valid && (strategic || !auto || !port.isEmpty());
        String id=r.id;
        String receiver=strategic?target:"";
        ui.button(482,107,100,17,enabled?"开工  ▶":!r.unlocked?"待解锁":!enough?"缺料":!valid?"需合格基地":"未绑定",MINT,enabled,
                enabled?()->FactoryNetwork.request(START,hall,id,receiver,qty,!strategic&&auto):null);
        ui.label(236,133,168,strategic?(tab==1?"弹药直发  /  后方战略库":"后方基地收货"):port.isEmpty()?"未绑定  /  使用背包":port.getString("name")+(port.getBoolean("loaded")?"":" · 离线"),port.getBoolean("loaded")?MINT:MUTED);
        ui.button(409,128,88,18,strategic?"战略库入账":auto?"■ 自动吐货":"□ 自动吐货",MINT,!strategic&&auto,strategic?null:()->auto=!auto);
        ui.button(501,128,81,18,"地图选点",BLUE,false,()->Minecraft.getInstance().setScreen(
                new OperationScreen(parent,hall,baseId->{target=baseId;refresh();},id)));
        String route=tab==1&&!strategic?(cargo?"弹药  →  ":"军工  →  ")+(auto?"绑定出货口":"电台取货"):target.isEmpty()?
                (tab==2?"请选择后方基地":"本地出货  /  可用于建造首座基地"):
                (dest.getBoolean("sea")?"航母":"陆基")+"  →  "+dest.getString("name")+"  "+dest.getString("reason");
        if(shipBlocked && dest.getBoolean("ready"))
            route=HeavyRecipes.carrierEligible(r.id,true)?"步兵与装甲需同舰军营核心在线":"航母不接收卡车或固定翼飞机";
        ui.label(236,151,293,route,valid?BLUE:GOLD);
        if(!target.isEmpty()) ui.button(537,148,45,14,"清除",GOLD,false,()->target="");
        var techNode=tech.node(r.techId);
        String note=!r.unlocked?"前置科技  /  "+(techNode==null?r.techId:techNode.name):
                strategic?"完工后直接入库，拒收时可在产线重试或改送。":
                tab==1&&cargo?"地图选定后方基地可直发弹药，未选时按本地方式出货。":
                !port.isEmpty()&&!port.getBoolean("loaded")?"出货口未加载，仅从背包扣料。完工未投递可手取。":"左栏滚轮浏览  ·  图纸区滚轮调整批量";
        ui.label(236,166,346,Util.getMillis()<until?message:note,r.unlocked?MUTED:GOLD);
    }
    private void bays(ListTag jobs,TechSnapshot tech) {
        int running=0,ready=0,idle=0,cap=state.getInt("capacity");
        for(int i=0;i<jobs.size();i++) {
            var j=jobs.getCompound(i);
            if(j.getInt("ticks")>0) running++;
            else if(j.getInt("ready")>0) ready++;
            else if(i>=3 || i<cap) idle++;
        }
        ui.label(229,188,140,"FAB BAY    /    制造与后勤",MINT);
        ui.label(378,188,210,"空闲 "+idle+"     运转 "+running+"     可取 "+ready,PAPER);
        ui.label(229,269,200,"UNIT BAY    /    友军整备",BLUE);
        for(int i=0;i<Math.min(5,jobs.size());i++) {
            var j=jobs.getCompound(i);
            int slot=i,y=i<3?201+21*i:282+23*(i-3);
            int ticks=j.getInt("ticks"),out=j.getInt("ready"),hue=i<3?MINT:BLUE;
            boolean locked=i<3&&i>=cap,idleLine=ticks==0&&out==0;
            ui.fill(227,y,364,19,CARD);
            ui.label(235,y+5,23,"0"+(i<3?i+1:i-2),hue);
            var r=tech.recipe(j.getString("id"));
            String label=j.getString("label");
            if(label.isEmpty()) label=r!=null?r.name:j.getString("id");
            ui.label(260,y+5,149,idleLine?locked?"需要扩建厂房":"空闲":label+" ×"+j.getInt("qty"),idleLine?MUTED:PAPER);
            if(idleLine) continue;
            int total=Math.max(1,j.getInt("duration"));
            if(total==1 && r!=null) total=Math.max(1,seconds(r,j.getInt("qty"))*20);
            ui.bar(413,y+8,95,3,out>0?1:1-(double)ticks/total,out>0?GOLD:hue);
            if(out<=0) ui.label(520,y+5,66,((ticks+19)/20)+" 秒",hue);
            else {
                boolean credit=j.getBoolean("base");
                ui.button(515,y+1,71,17,credit?"重试原址":"取货 ×"+out,GOLD,false,
                        ()->FactoryNetwork.request(TAKE,hall,"","",slot,false));
                String to=target;
                boolean redirect=credit && !to.isEmpty() && !to.equals(j.getString("destination"));
                if(redirect) ui.button(413,y+1,95,17,"改送所选基地",BLUE,false,
                        ()->FactoryNetwork.request(TAKE,hall,"",to,slot,false));
                if(ui.over(227,y,364,19)) {
                    ui.fill(234,164,351,14,CARD);
                    String hint=credit?j.getString("hold")+"  /  可改选基地":j.getBoolean("auto")?"出货口未收完，可手动取货":"领取到背包";
                    if(redirect && ui.over(413,y+1,95,17)) hint="改送  →  "+base().getString("name");
                    ui.label(236,166,346,hint,GOLD);
                }
            }
        }
    }
}
