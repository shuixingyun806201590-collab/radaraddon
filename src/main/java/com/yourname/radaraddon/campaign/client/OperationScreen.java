package com.yourname.radaraddon.campaign.client;

import com.yourname.radaraddon.campaign.*;
import com.yourname.radaraddon.client.worldmap.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import com.yourname.radaraddon.client.GuiShaderSafeMesh;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import java.util.*;
import static com.yourname.radaraddon.campaign.OperationRequest.*;
import static com.yourname.radaraddon.campaign.client.OperationView.*;
import static com.yourname.radaraddon.client.screen.RadarGuiTheme.C_ACCENT;
import static com.yourname.radaraddon.client.screen.RadarGuiTheme.C_AMBER;

public final class OperationScreen extends Screen {
    private static final int PAPER=0xffdfeae5,MUTED=0xff96aca7,BASE=0xff0c1618;
    private static final String[] TOOLS={"选择","手绘","箭头","圆圈","矩形","文字","图章","擦除","撤销","全图"};
    private static final int[] KINDS={0,INK,ARROW,RING,BOX,LABEL,STAMP,ERASE,UNDO,-1};
    private static final String[] STAMPS={"集合","注意","运输","待命"};
    private static final String[] LAYERS={"城市","公路","边界","标绘"};
    private final boolean[] layers={true,true,true,true};
    private final HeliMap heli=new HeliMap();
    public static void helicopters(CompoundTag t){
        if(net.minecraft.client.Minecraft.getInstance().screen instanceof OperationScreen s)s.heli.receive(t);
    }
    private final Screen parent;
    private final BlockPos hall;
    private final WorldMapView camera=new WorldMapView();
    private OperationView map;
    private EditBox text;
    private int selected=-1,tool,stamp,side,rail,bar,counter;
    private int[] stroke,anchor;
    private boolean centered,pan,curve;
    private long confirm;
    private com.yourname.radaraddon.client.worldmap.RegionMapMenu region;
    private final SupplyLayer supply;
    public OperationScreen(Screen parent,BlockPos hall) { this(parent,hall,null); }
    public void updateSupply(BlockPos pos,CompoundTag tag) {
        if(pos.equals(hall)) supply.update(tag);
    }
    public OperationScreen(Screen parent,BlockPos hall,java.util.function.Consumer<String> receiver){
        super(Component.literal("战略计划"));this.parent=parent;this.hall=hall;
        this.supply=new SupplyLayer(receiver);
    }
    @Override protected void init(){
        side=width<470?109:148;
        rail=width-side;bar=height-26;
        map=new OperationView(camera,6,30,rail-12,bar-36);
        text=addRenderableWidget(new EditBox(font,12,bar-30,Math.min(map.w-12,210),16,Component.literal("地图文字")));
        text.setMaxLength(48);text.setVisible(false);anchor=null;stroke=null;
        WorldMapEngine.INSTANCE.mapOpen=true;poll();supply.poll(hall);
        if(!supply.picking())heli.poll();
    }
    @Override public void tick(){
        if(region!=null)region.tick();
        if(++counter%20==0){poll();supply.poll(hall);}
        if(counter%10==0 && !supply.picking())heli.poll();
        if(anchor!=null)text.tick();
        if(!centered&&!atlas.getList("regions",11).isEmpty()){fit();centered=true;selected=target();}
        if(selected>=0&&city(selected)==null)selected=-1;
        if(target()<0&&tool!=0){tool=0;stroke=null;if(anchor!=null)finish(false);}
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override public void removed(){WorldMapEngine.INSTANCE.mapOpen=false;}
    @Override public void onClose(){minecraft.setScreen(parent);}
    private void fit(){
        double x0=Double.MAX_VALUE,z0=x0,x1=-x0,z1=x1;
        for(Tag t:atlas.getList("regions",11)){
            int[] p=((IntArrayTag)t).getAsIntArray();
            for(int i=0;i<p.length;i+=2){
                x0=Math.min(x0,p[i]);x1=Math.max(x1,p[i]);z0=Math.min(z0,p[i+1]);z1=Math.max(z1,p[i+1]);
            }
        }
        if(x1<=x0||z1<=z0)return;
        camera.center((x0+x1)/2,(z0+z1)/2);camera.pxPerBlock=.84*Math.min(map.w/(x1-x0),map.h/(z1-z0));
    }
    private void focus(int id){
        CompoundTag c=city(id);
        if(c==null)return;
        selected=id;camera.center(c.getInt("x"),c.getInt("z"));
        camera.pxPerBlock=.38*Math.min(map.w,map.h)/Math.max(48,c.getInt("extent"));
    }
    private void send(int op,int id,int[] pts,String s){
        long key=plan.hasUUID("key")?plan.getUUID("key").getLeastSignificantBits():0;
        // The control overlay can advance every second while the same town remains selected.
        if(op==CREATE && city(id)!=null)key=city(id).getLong("site");
        CampaignNetwork.operations(new OperationRequest(hall,op,version,key,id,pts,s));
    }
    private void button(GuiGraphics g,int x,int y,int w,int h,String s,boolean on,boolean hover){
        g.fill(x,y,x+w,y+h,on?0xff20553c:hover?0xff2c4140:0xff17282a);
        g.fill(x,y+h-2,x+w,y+h,on?C_ACCENT:hover?C_AMBER:0xff344a47);
        g.drawCenteredString(font,s,x+w/2,y+(h-9)/2,on?C_ACCENT:PAPER);
    }
    private void info(GuiGraphics g,int y,String s,int color){
        g.drawString(font,font.plainSubstrByWidth(s,side-16),rail+8,y,color,false);
    }
    private boolean executing(){return plan.getBoolean("active")&&target()==selected;}
    private boolean canLaunch(){return target()>=0&&selected==target()&&mine()&&!executing();}
    private static final net.minecraft.resources.ResourceLocation BADGE=
        new net.minecraft.resources.ResourceLocation("radaraddon","textures/gui/motorized.png");
    private static final net.minecraft.resources.ResourceLocation MECH_BADGE=
        new net.minecraft.resources.ResourceLocation("radaraddon","textures/gui/mechanized.png");
    private static final net.minecraft.resources.ResourceLocation AIR_BADGE=
        new net.minecraft.resources.ResourceLocation("radaraddon","textures/gui/airborne.png");
    private static final net.minecraft.resources.ResourceLocation BIONIC_BADGE=
        BionicBadge.ICON;
    private CityDefense deployment(CompoundTag city){
        boolean legacy=target()==selected && plan.getLong("site")==city.getLong("site") && !plan.getBoolean("bionicRoster");
        return CityDefense.forSite(selected,city.getLong("site"),legacy);
    }
    private static net.minecraft.resources.ResourceLocation badge(CityCorps corps){
        if(corps==CityCorps.BIONIC)return BIONIC_BADGE;
        if(corps==CityCorps.AIR_ASSAULT)return AIR_BADGE;
        return corps==CityCorps.MECHANIZED?MECH_BADGE:BADGE;
    }
    private String action(){
        if(target()<0){
            var c=city(selected);
            if(c==null)return "选择城市";
            if(!atlas.getBoolean("enabled"))return "战区未启用";
            if(c.getBoolean("locked")||c.getBoolean("held")||!c.contains("tile"))return c.getString("mode");
            return "制定作战计划";
        }
        if(selected!=target())return "定位计划目标";
        if(executing())return plan.getString("phase")+" "+plan.getInt("held")+"/"+plan.getInt("total");
        return mine()?(confirm>System.currentTimeMillis()?"确认撤销":"撤销计划"):available?"接管计划":"共同标绘中";
    }
    private void panel(GuiGraphics g,int mx,int my){
        int l=rail+6,r=width-6,mid=(r+l)/2;
        g.fill(rail,30,width,bar-6,0xff111e20);
        info(g,36,"大陆控制  "+atlas.getInt("held")+" / "+atlas.getInt("expected"),PAPER);
        g.fill(l,49,r,52,0xff8e4542);
        g.fill(l,49,l+(r-l)*atlas.getInt("held")/Math.max(1,atlas.getInt("expected")),52,0xff65afff);
        for(int i=0;i<4;i++){
            int a=i%2==0?l:mid+1,b=57+i/2*17;
            button(g,a,b,mid-l-1,15,LAYERS[i],layers[i],mx>=a&&mx<a+mid-l-1&&my>=b&&my<b+15);
        }
        int p=94;
        String name=target()<0?"自由规划":"计划 · "+plan.getString("author");
        if(executing()){
            int n=plan.getInt("left");
            name=String.format("剩余 %d:%02d:%02d",n/3600,n/60%60,n%60);
        }
        CompoundTag c=city(selected);
        if(c==null||c.getBoolean("held"))info(g,p,name,target()<0?MUTED:C_AMBER);
        int base=bar-29;
        if(c!=null){
            if(c.getBoolean("held"))info(g,p+14,cityLabel(c),PAPER);
            if(!c.getBoolean("held")){
                CityDefense pair=deployment(c);
                int size=side<120?18:24,space=r-l-2*size-6;
                g.drawString(font,font.plainSubstrByWidth(cityLabel(c),space),l+2,p+14,PAPER,false);
                com.yourname.radaraddon.client.GuiShaderSafeMesh.blit(g,badge(pair.first),r-2*size-2,p,size,size,0,0,1,1);
                com.yourname.radaraddon.client.GuiShaderSafeMesh.blit(g,badge(pair.second),r-size,p,size,size,0,0,1,1);
                g.drawString(font,font.plainSubstrByWidth(name,space),l+2,p,executing()?C_AMBER:MUTED,false);
                if(base-19>=p+56){
                    String both=pair.first.title+" + "+pair.second.title;
                    if(executing())info(g,p+42,action(),C_AMBER);
                    else info(g,p+42,font.width(both)<=r-l-4?both:shortName(pair.first)+" + "+shortName(pair.second),MUTED);
                }
            }else if(base-19>=p+56)info(g,p+42,c.getBoolean("liberated")?"行省已解放":"未控节点 "+c.getInt("nodesLeft"),MUTED);
            info(g,p+28,c.getString("mode")+" · "+c.getInt("control")+"%",C_ACCENT);
            if(base-19>=p+70){
                String coast=c.getBoolean("port")?"港口":c.getBoolean("coast")?"沿海":"内陆";
                String stage=c.getString("stage");
                if(executing() && plan.contains("lift92"))info(g,p+56,plan.getString("lift92"),C_ACCENT);
                else info(g,p+56,c.contains("tile") && font.width(coast+" / "+stage)<=r-l-4?coast+" / "+stage:stage,MUTED);
            }

            if(base-19>=p+85)info(g,p+70,"半径  "+c.getInt("radius")+" m",MUTED);
            if(base-19>=p+100){
                if(c.getBoolean("locked")) info(g,p+84,"须先占领全部普通城",C_AMBER);
                else if(c.contains("tile"))info(g,p+84,"建筑 "+c.getInt("buildings")+"  街道 "+c.getInt("streets"),MUTED);
            }
        }else info(g,p+16,"点击地图上的城市",MUTED);
        int listY=p+106;
        for(Tag t:atlas.getList("cities",10)){
            if(listY+15>base-20)break;
            CompoundTag row=(CompoundTag)t;
            int id=row.getInt("id");
            if(selected==id)g.fill(l,listY,r,listY+14,0xff1c3932);
            info(g,listY+3,(target()==id?"◆ ":"· ")+cityLabel(row),row.getBoolean("held")?0xff75baff:PAPER);
            listY+=15;
        }
        button(g,l,base-19,r-l,16,"<  切换城市  >",false,my>=base-19&&my<base-3&&mx>=l);
        if(executing()&&plan.getBoolean("landing")&&target()==selected && plan.getInt("quota")>0){
            button(g,l,base,r-l,20,"派登陆队 · 余 "+plan.getInt("quota"),true,my>=base&&mx>=l);
        }else if(canLaunch()){
            int split=r-(side<120?38:48);
            button(g,l,base,split-l-2,20,"施行计划",true,my>=base&&mx>=l&&mx<split);
            button(g,split,base,r-split,20,confirm>System.currentTimeMillis()?"确认":"撤销",false,my>=base&&mx>=split);
        }else button(g,l,base,r-l,20,action(),target()<0&&c!=null&&c.contains("tile")&&!c.getBoolean("locked")&&!c.getBoolean("held"),my>=base&&mx>=l);
    }
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        g.fill(0,0,width,height,BASE);
        g.fill(6,6,9,23,C_ACCENT);
        g.drawString(font,"战略计划",15,10,PAPER,false);
        boolean industry=com.yourname.radaraddon.industry.Industry.ENABLED;
        if(industry) button(g,72,5,47,19,"资源",false,mx>=72&&mx<119&&my<25);
        button(g,width-106,5,55,19,"补给 L",supply.enabled(),mx>=width-106&&mx<width-51&&my<25);
        if(width>(industry?565:495))g.drawString(font,"OPERATIONS   /   "+(target()<0?"STANDBY":"PLANNING"),industry?127:76,11,MUTED,false);
        if(target()>=0 && width>340)g.drawString(font,font.plainSubstrByWidth("◆ "+(city(target())==null?"":cityLabel(city(target()))),98),width-210,10,C_AMBER,false);
        button(g,width-47,5,41,19,"返回",false,mx>=width-47&&my<25);
        g.enableScissor(map.x,map.y,map.x+map.w,map.y+map.h);
        try{
            WorldMapPainter.draw(g,map.x,map.y,map.w,map.h,camera);
            g.fill(map.x,map.y,map.x+map.w,map.y+map.h,0x66030f12);
            map.terrain(g);
            if(layers[2]){
                for(Tag t:atlas.getList("cities",10)){
                    CompoundTag c=(CompoundTag)t;
                    map.district(g,c.getIntArray("district"),false);
                }
                for(Tag t:atlas.getList("control92",10))new ControlLayer((CompoundTag)t).draw(g,map);
                for(Tag t:atlas.getList("regions",11))map.path(g,((IntArrayTag)t).getAsIntArray(),true,0xfff68972,1.6f);
            }
            if(layers[1])for(Tag t:atlas.getList("roads",11))map.path(g,((IntArrayTag)t).getAsIntArray(),false,0xd6f5cf93,1.4f);
            if(layers[0])map.towns(g,selected,true);
            if(layers[3])map.marks(g);
            AirOverlay.paint(g,map::sx,map::sy);
            map.situation(g);
            supply.draw(g,map,mx,my);
            CompoundTag focus=city(selected);
            if(layers[0] && focus!=null && "登陆战".equals(focus.getString("mode")) && focus.contains("shoreX") && camera.pxPerBlock*focus.getInt("radius")>=32){
                int ax=map.sx(focus.getInt("shoreX")),az=map.sy(focus.getInt("shoreZ"));
                int cyan=0xff76ffe0;
                g.fill(ax-4,az-4,ax+5,az+5,0xff09272d);
                g.fill(ax-2,az-2,ax+3,az+3,cyan);
                g.drawCenteredString(font,"上岸点",ax,az-16,cyan);
            }
            if(stroke!=null)map.mark(g,KINDS[tool],stroke,"",C_ACCENT);
            if(anchor!=null)map.mark(g,LABEL,anchor,text.getValue()+"_",C_ACCENT);
            g.flush();
            if(!supply.picking() && atlas.getList("cities",10).isEmpty())g.drawCenteredString(font,version==0?"同步战区中…":"暂无已选址的城市",rail/2,height/2,PAPER);
            String note=System.currentTimeMillis()<until?notice:anchor!=null?"回车提交文字，Esc 取消":
                tool==2?"拖动绘制直箭头，按住 Shift 绘制曲线":tool==6?"右键图章切换  ·  "+STAMPS[stamp]:tool==0?"Shift + 右键 区域指挥  /  滚轮缩放  /  拖动平移":"右键拖动平移";
            if(executing()&&plan.getBoolean("landing")&&tool==0&&System.currentTimeMillis()>=until)
                note=(plan.contains("shoreX")?"上岸参考 "+plan.getInt("shoreX")+", "+plan.getInt("shoreZ")+"  ·  ":"")+"下船后 /campaign squad land";
            if(tool==0 && heli.visible() && System.currentTimeMillis()>=until && !executing())note=heli.hint();
            if(supply.picking() && System.currentTimeMillis()>=until) note="点选基地  /  拖动平移  /  滚轮缩放";
            g.drawString(font,font.plainSubstrByWidth(note,map.w-10),12,36,0xffe9e7ce,true);
            int edge=map.x+map.w-12;
            g.drawCenteredString(font,"N",edge-2,38,PAPER);
            map.line(g,edge-6,56,edge-2,48,C_ACCENT,1.5f);
            map.line(g,edge-2,48,edge+2,56,C_ACCENT,1.5f);
            map.line(g,edge-2,48,edge-2,65,PAPER,1);
            double span=Math.pow(10,Math.floor(Math.log10(68/camera.pxPerBlock)));
            if(span*camera.pxPerBlock<=13)span*=5;
            else if(span*camera.pxPerBlock<=33)span*=2;
            int start=edge-(int)Math.round(span*camera.pxPerBlock);
            g.fill(start,bar-14,edge,bar-13,PAPER);
            g.fill(start,bar-17,start+1,bar-13,PAPER);g.fill(edge-1,bar-17,edge,bar-13,PAPER);
            String units=span>=1000?(int)(span/1000)+" km":(int)span+" m";
            g.drawString(font,units,edge-font.width(units),bar-27,PAPER,true);
            if(inside(mx,my)&&anchor==null)g.drawString(font,"X "+map.wx(mx)+"   Z "+map.wz(my),12,bar-19,MUTED,true);
            if(tool==0 && !supply.picking())heli.draw(g,map,mx,my);
        }finally{g.disableScissor();}
        RadioCopChrome.drawMapFrame(g,map.x,map.y,map.w,map.h);
        if(supply.picking()){supply.list(g,rail,width,bar,mx,my);return;}
        panel(g,mx,my);
        for(int i=0;i<TOOLS.length;i++){
            int a=i*width/10,b=(i+1)*width/10;
            button(g,a+1,bar,b-a-2,21,TOOLS[i],tool==i,my>=bar&&mx>=a&&mx<b);
        }
        super.render(g,mx,my,partial);
        if(region!=null){region.draw(g,font,width,height,mx,my);return;}
        var chosen=city(selected);
        if(chosen!=null&&!chosen.getBoolean("held")&&mx>=rail&&my>=94&&my<Math.min(150,bar-48)){
            // Keep map labels, including the raised glyphs of shadowed text, behind the card.
            g.flush();
            g.pose().pushPose();
            try{
                g.pose().translate(0,0,400);
                defenseCard(g,deployment(chosen));
                g.flush();
            }finally{g.pose().popPose();}
        }
    }
    private String shortName(CityCorps corps){
        if(corps==CityCorps.BIONIC)return "仿生";
        return corps==CityCorps.MOTORIZED?"摩托化":corps==CityCorps.MECHANIZED?"近卫":"空降";
    }
    private static final ResourceLocation MOTOR_PHOTO=photo("motorized");
    private static final ResourceLocation MECH_PHOTO=photo("mechanized");
    private static final ResourceLocation AIR_PHOTO=photo("air_assault");
    private static final ResourceLocation BIONIC_PHOTO=photo("bionic");

    private static ResourceLocation photo(String name){
        return new ResourceLocation("radaraddon","textures/gui/corps/"+name+".png");
    }

    private static void corpsBackdrop(GuiGraphics g,CityCorps corps,int x,int y,int w,int h){
        ResourceLocation image=switch(corps){
            case MOTORIZED -> MOTOR_PHOTO;
            case MECHANIZED -> MECH_PHOTO;
            case AIR_ASSAULT -> AIR_PHOTO;
            case BIONIC -> BIONIC_PHOTO;
            default -> null;
        };
        if(image==null)return;
        // 16:9 原片只裁长边，UV 关于画面中心对称。
        float ratio=(9f*w)/(16f*h);
        float u=Math.min(1f,ratio)*.5f,v=Math.min(1f,1f/ratio)*.5f;
        GuiShaderSafeMesh.blit(g,image,x,y,w,h,.5f-u,.5f-v,.5f+u,.5f+v);
    }

    private void defenseCard(GuiGraphics g,CityDefense pair){
        int w=Math.min(248,rail-10),x=rail-w-4;
        var firstLines=font.split(Component.literal(pair.first.description),w-16);
        var secondLines=font.split(Component.literal(pair.second.description),w-16);
        int lines=firstLines.size()+secondLines.size();
        boolean detail=height>=114+lines*11;
        int textHeight=detail?lines*11:0;
        // Stay within the map even on short screens. Give spare height to the photos.
        int extra=Math.max(0,Math.min(w*9/16-38-textHeight/2,(height-114-textHeight)/2));
        int h=104+textHeight+2*extra,y=Math.max(4,Math.min(64,height-h-5));
        g.fill(x,y,x+w,y+h,0xff101f22);
        g.fill(x,y,x+w,y+2,C_ACCENT);
        g.drawString(font,"联合守备军团",x+8,y+7,C_ACCENT,false);
        y+=20;
        for(int i=0;i<2;i++){
            CityCorps corps=i==0?pair.first:pair.second;
            var description=i==0?firstLines:secondLines;
            int body=y+38+extra,end=body+(detail?description.size()*11:0);
            corpsBackdrop(g,corps,x+2,y,w-4,end-y+2);
            g.fillGradient(x+2,y,x+w-2,y+30,0xe6061218,0xb0061218);
            g.fillGradient(x+2,y+30,x+w-2,y+38,0xb0061218,0x12061218);
            if(detail){
                if(extra>0)g.fillGradient(x+2,body-Math.min(extra,22),x+w-2,body,0x12061218,0xc8061218);
                g.fillGradient(x+2,body,x+w-2,end+2,0xc8061218,0xf0061218);
            }
            GuiShaderSafeMesh.blit(g,badge(corps),x+6,y+3,32,32,0,0,1,1);
            g.drawString(font,corps.title,x+44,y+6,PAPER,true);
            String units=switch(corps){
                case BIONIC -> "牧蜘者 5 + 灰雾行者 6 · S50";
                case AIR_ASSAULT -> "5 人伞兵班 · IL-76 / JH17 / rseji";
                case MOTORIZED -> "13 人班 · N-54 / IFV8 / 火炮";
                default -> "6 人班 · N90M / Z90M";
            };
            g.drawString(font,font.plainSubstrByWidth(units,w-49),x+44,y+20,C_AMBER,true);
            if(detail)for(var line:description){
                g.drawString(font,line,x+8,body,PAPER,true);body+=11;
            }
            y=end+4;
        }
    }
    private boolean inside(double x,double y){return x>=map.x&&x<map.x+map.w&&y>=map.y&&y<map.y+map.h;}
    private void nextCity(int delta){
        ListTag list=atlas.getList("cities",10);int n=list.size();if(n==0)return;
        int i=0;while(i<n&&list.getCompound(i).getInt("id")!=selected)i++;
        focus(list.getCompound(i==n?0:Math.floorMod(i+delta,n)).getInt("id"));
    }
    private void planAction(){
        if(target()<0){
            if("制定作战计划".equals(action()))send(CREATE,selected,new int[0],"");
        }else if(selected!=target())focus(target());
        else if(executing()&&plan.getBoolean("landing")&&plan.getInt("quota")>0)send(BEACH,target(),new int[0],"");
        else if(executing())focus(target());
        else if(mine()){
            if(confirm>System.currentTimeMillis()){send(CANCEL,0,new int[0],"");confirm=0;tool=0;}
            else confirm=System.currentTimeMillis()+3000;
        }else if(available)send(TAKE,0,new int[0],"");
    }
    @Override public boolean mouseClicked(double x,double y,int b){
        if(supply.picking()) {
            if(y<26 && x>=width-47 || b==0 && supply.choose(map,rail,bar,x,y)) onClose();
            else pan=inside(x,y);
            return true;
        }
        if(region==null && anchor==null && y<26 && x>=width-106 && x<width-51) {
            supply.toggle(hall);return true;
        }
        if(region!=null){region.click(x,y,b);if(region.closed)region=null;return true;}
        if(anchor!=null){if(b==1)finish(false);else super.mouseClicked(x,y,b);return true;}
        if(com.yourname.radaraddon.industry.Industry.ENABLED && y<26&&x>=72&&x<119) {minecraft.setScreen(new MineralScreen(this));return true;}
        if(y<26&&x>=width-47){onClose();return true;}
        if(y>=bar){
            int i=Math.max(0,Math.min(9,(int)(x*10/width)));
            if(i==9){fit();tool=0;}
            else if(i!=0&&target()<0)message("请先选择城市并制定计划");
            else if(i==8)send(UNDO,0,new int[0],"");
            else {if(i==6&&b==1)stamp=(stamp+1)%STAMPS.length;tool=i;if(tool!=0)layers[3]=true;}
            return true;
        }
        if(x>=rail){
            if(y>=57&&y<91){int i=(int)((y-57)/17)*2+(x>=rail+side/2?1:0);layers[i]=!layers[i];}
            else if(y>=bar-29&&y<bar-9&&b==0&&x>=rail+6&&x<width-6){
                if(canLaunch()&&x<width-6-(side<120?38:48)){send(EXECUTE,selected,new int[0],"");confirm=0;}
                else planAction();
            }
            else if(y>=bar-48&&y<bar-32)nextCity(x<rail+side/2?-1:1);
            else if(y>=200){
                int i=(int)((y-200)/15);
                ListTag list=atlas.getList("cities",10);
                if(i<list.size()&&215+i*15<=bar-49)focus(list.getCompound(i).getInt("id"));
            }
            return true;
        }
        if(!inside(x,y))return false;
        if(tool==0 && heli.click(map,x,y,b,hasShiftDown()))return true;
        if(b==1 && hasShiftDown()) {
            region=new com.yourname.radaraddon.client.worldmap.RegionMapMenu(hall,
                new BlockPos(map.wx(x),0,map.wz(y)),(int)x,(int)y);
            return true;
        }
        if(b!=0||tool==0){
            if(b==0&&layers[0]){
                double best=Double.MAX_VALUE;int hit=-1;
                for(Tag t:atlas.getList("cities",10)){
                    CompoundTag c=(CompoundTag)t;
                    double d=Math.hypot(map.sx(c.getInt("x"))-x,map.sy(c.getInt("z"))-y);
                    if(d<best&&d<=Math.max(10,c.getInt("radius")*camera.pxPerBlock)){best=d;hit=c.getInt("id");}
                }
                if(hit>=0){if(selected==hit)focus(hit);else selected=hit;return true;}
            }
            pan=true;return true;
        }
        if(target()<0){tool=0;return true;}
        int a=map.wx(x),z=map.wz(y);
        if(tool==5){
            anchor=new int[]{a,z};text.setValue("");text.setVisible(true);setFocused(text);text.setFocused(true);
        }else if(tool==6)send(STAMP,0,new int[]{a,z},STAMPS[stamp]);
        else if(tool==7)erase(x,y);
        else {curve=tool==2&&hasShiftDown();stroke=new int[]{a,z,a,z};}
        return true;
    }
    private void erase(double x,double y){
        double best=11;int id=-1;
        for(Tag tag:plan.getList("marks",10)){
            CompoundTag t=(CompoundTag)tag;
            int[] p=t.getIntArray("points");int k=t.getInt("kind");
            int a=map.sx(p[0]),b=map.sy(p[1]);
            double d=Double.MAX_VALUE;
            if(k>=LABEL)d=distance(x,y,a,b,a+font.width(t.getString("label")),b);
            else if(k==RING)d=Math.abs(Math.hypot(x-a,y-b)-Math.hypot(map.sx(p[2])-a,map.sy(p[3])-b));
            else if(k==BOX){
                int c=map.sx(p[2]),e=map.sy(p[3]);
                d=Math.min(Math.min(distance(x,y,a,b,c,b),distance(x,y,a,e,c,e)),Math.min(distance(x,y,a,b,a,e),distance(x,y,c,b,c,e)));
            }else for(int i=2;i<p.length;i+=2)d=Math.min(d,distance(x,y,map.sx(p[i-2]),map.sy(p[i-1]),map.sx(p[i]),map.sy(p[i+1])));
            if(d<best){id=t.getInt("id");best=d;}
        }
        if(id>=0)send(ERASE,id,new int[0],"");
    }
    private static double distance(double x,double y,double a,double b,double c,double d){
        double u=c-a,v=d-b,t=Math.min(1,Math.max(0,((x-a)*u+(y-b)*v)/Math.max(1,u*u+v*v)));
        return Math.hypot(a+u*t-x,b+v*t-y);
    }
    @Override public boolean mouseDragged(double x,double y,int b,double dx,double dy){
        if(pan)camera.panPixels(dx,dy);
        if(stroke!=null&&inside(x,y)){
            int n=stroke.length;
            if((tool==1||curve) && n<192&&Math.hypot(map.sx(stroke[n-4])-x,map.sy(stroke[n-3])-y)>3)stroke=Arrays.copyOf(stroke,n+2);
            stroke[stroke.length-2]=map.wx(x);stroke[stroke.length-1]=map.wz(y);
        }
        return true;
    }
    @Override public boolean mouseReleased(double x,double y,int b){
        pan=false;
        if(stroke!=null){
            if(stroke.length>4||stroke[0]!=stroke[2]||stroke[1]!=stroke[3])send(KINDS[tool],0,stroke,"");
            stroke=null;
        }
        return super.mouseReleased(x,y,b);
    }
    @Override public boolean mouseScrolled(double x,double y,double delta){
        if(supply.picking() && x>=rail) {supply.scroll(delta,bar);return true;}
        if(region!=null)return true;
        if(!inside(x,y))return false;
        double a=camera.camX+(x-map.x-map.w*.5)/camera.pxPerBlock,b=camera.camZ+(y-map.y-map.h*.5)/camera.pxPerBlock;
        camera.pxPerBlock=Math.max(.0001,Math.min(8,camera.pxPerBlock*Math.pow(1.25,delta)));
        camera.center(a-(x-map.x-map.w*.5)/camera.pxPerBlock,b-(y-map.y-map.h*.5)/camera.pxPerBlock);
        return true;
    }
    private void finish(boolean submit){
        if(submit&&!text.getValue().isBlank())send(LABEL,0,anchor,text.getValue());
        text.setFocused(false);text.setVisible(false);setFocused(null);anchor=null;
    }
    @Override public boolean keyPressed(int key,int scan,int mods){
        if(key==76 && region==null && anchor==null) {supply.toggle(hall);return true;}
        if(region!=null){if(key==256)region=null;return true;}
        if(anchor!=null&&(key==257||key==335||key==256)){finish(key!=256);return true;}
        if(!supply.picking() && tool==0 && anchor==null && heli.key(key))return true;
        return super.keyPressed(key,scan,mods);
    }
}
