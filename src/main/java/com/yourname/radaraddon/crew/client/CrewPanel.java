package com.yourname.radaraddon.crew.client;

import com.yourname.radaraddon.crew.*;
import com.yourname.radaraddon.client.CameraPositions;
import com.yourname.radaraddon.client.display.*;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.*;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.*;
import net.minecraftforge.fml.common.Mod;
import java.util.*;
import static com.yourname.radaraddon.crew.CrewConsoleAction.NONE;
import static com.yourname.radaraddon.crew.client.CrewGunKeys.*;

@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class CrewPanel {
    private CrewPanel() {}
    static CompoundTag state=new CompoundTag();
    static final String[] ROLES={"驾驶员","炮手","车长","载员"};
    static final String[] USAGE={"通用","步兵","备用"};
    static final int MINT=0xff71f4cb, WHITE=0xffe0f5ee, DIM=0xff8caea5, AMBER=0xffffcc6d;
    static final long EMPTY=Long.MIN_VALUE;
    static long pip=EMPTY, main=EMPTY, current=EMPTY, previous=EMPTY;
    static boolean pinned, control, wheel, requesting;
    static int tick, received=-100, down, page, focus, tier=1, quality, corner, size=1, sensitivity=1;
    static double dx,dy;
    static float yaw,pitch;
    static UUID ride;
    static long firstFrame, frameAt;
    static boolean freshFrame;
    static List<CompoundTag> slices=List.of();
    static String[] labels=new String[0];
    static UUID settingsOwner;
    static final java.util.Set<String> favorites=new java.util.LinkedHashSet<>();
    static String slot(CompoundTag r) { return state.getUUID("vehicle")+"/"+r.getString("slot"); }
    static boolean favorite(CompoundTag r) { return !r.getString("slot").isEmpty() && favorites.contains(slot(r)); }
    static void toggleFavorite(CompoundTag r) {
        String key=slot(r);
        if (!favorites.remove(key)) {
            String prefix=state.getUUID("vehicle")+"/";
            if (favorites.stream().filter(s->s.startsWith(prefix)).count()>=5) {
                // The oldest pin may refer to a removed or unavailable component.
                favorites.stream().filter(s->s.startsWith(prefix)).findFirst().ifPresent(favorites::remove);
            }
            favorites.add(key);
        }
        settings(true);
    }
    static java.nio.file.Path settingsPath;
    static void settings(boolean save) {
        Minecraft mc=Minecraft.getInstance();
        if (mc.player==null || !save && mc.player.getUUID().equals(settingsOwner)) return;
        settingsOwner=mc.player.getUUID();
        settingsPath=mc.gameDirectory.toPath().resolve("config/radaraddon-crew-"+settingsOwner+".properties");
        Properties props=new Properties();
        try {
            if (save) {
                props.setProperty("favorites",String.join(";",favorites));
                props.setProperty("window",quality+","+corner+","+size+","+sensitivity);
                try(var out=java.nio.file.Files.newOutputStream(settingsPath)) { props.store(out,"crew display"); }
            } else {
                quality=corner=0; size=sensitivity=1; favorites.clear();
                if (!java.nio.file.Files.isRegularFile(settingsPath)) return;
                try(var in=java.nio.file.Files.newInputStream(settingsPath)) { props.load(in); }
                for (String key:props.getProperty("favorites","").split(";")) if (!key.isEmpty()) favorites.add(key);
                String[] v=props.getProperty("window","").split(",");
                if (v.length==4) {
                    quality=Mth.clamp(Integer.parseInt(v[0]),0,3); corner=Mth.clamp(Integer.parseInt(v[1]),0,3);
                    size=Mth.clamp(Integer.parseInt(v[2]),0,2); sensitivity=Mth.clamp(Integer.parseInt(v[3]),0,2);
                }
            }
        } catch (java.io.IOException | IllegalArgumentException ex) {
            com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("Crew display preferences: {}",ex.getMessage());
        }
    }
    static void send(String action,UUID target,long cell) {
        CrewNetwork.sendToServer(new CrewConsoleAction(action,state.getLong("ship"),state.hasUUID("vehicle")?state.getUUID("vehicle"):NONE,target,cell));
    }
    static void send(String action) { send(action,NONE,0); }
    static void tell(String text) {
        var p=Minecraft.getInstance().player;
        if (p!=null) p.displayClientMessage(Component.literal(text),true);
    }
    static List<CompoundTag> rows(CompoundTag data) {
        List<CompoundTag> result=new ArrayList<>();
        for (Tag row:data.getList("rows",Tag.TAG_COMPOUND)) result.add((CompoundTag)row);
        return result;
    }
    static CompoundTag seat(long cell) {
        if (cell==EMPTY || tick-received>21) return null;
        for (Tag row:state.getList("rows",Tag.TAG_COMPOUND)) {
            CompoundTag r=(CompoundTag)row;
            if ((r.getString("kind").equals("seat") || r.getString("family").equals("view")) && r.getLong("pos")==cell) return r;
        }
        return null;
    }
    static boolean signal(CompoundTag r) {
        if (r==null || !r.getBoolean("live") || !state.getBoolean("member")) return false;
        var mc=Minecraft.getInstance();
        if (mc.level==null || mc.player==null || !(mc.player.getVehicle() instanceof CrewSeatEntity)) return false;
        BlockPos pos=BlockPos.of(r.getLong("pos"));
        return mc.level.hasChunkAt(pos) && (r.getString("family").equals("view")
                ? com.yourname.radaraddon.world.ExistingBlockEntities.get(mc.level,pos) instanceof com.yourname.radaraddon.block.entity.PeriscopeBlockEntity
                : mc.level.getBlockState(pos).getBlock() instanceof CrewSeatBlock)
            && VsPhysics.shipId(VsPhysics.shipAt(mc.level,pos))==r.getLong("part");
    }
    static void reset() {
        pip=main=previous=current=EMPTY; wheel=pinned=control=requesting=freshFrame=false; down=page=0;
        state=new CompoundTag(); received=-100; ride=null; slices=List.of();
    }
    public static void receive(CompoundTag data) {
        Minecraft mc=Minecraft.getInstance();
        if (data==null || mc.player==null || !data.hasUUID("vehicle")) return;
        if (data.getBoolean("ride") && (!(mc.player.getVehicle() instanceof CrewSeatEntity) || mc.screen!=null)) return;
        if (state.getLong("ship")!=data.getLong("ship") || state.hasUUID("vehicle") && !state.getUUID("vehicle").equals(data.getUUID("vehicle"))) reset();
        state=data; received=tick;
        if (mc.player.getVehicle() instanceof CrewSeatEntity se) ride=se.getUUID();
        if (data.getBoolean("open") && mc.screen==null) mc.setScreen(new CrewVehicleScreen());
        else if (mc.screen instanceof CrewVehicleScreen screen) screen.update();
    }
    static boolean driving() { return tick-received<20 && state.getBoolean("driver"); }
    static void choose(long pos) {
        if (pos==EMPTY) { tell("没有可切换的上一个镜头"); return; }
        for (CompoundTag item:rows(state)) if (("radio".equals(item.getString("family")) || "nav".equals(item.getString("family"))) && item.getLong("pos")==pos) {
            if (!item.getBoolean("panel") || tick-received>21) { tell("岗位未授权或已离线"); return; }
            if (pos!=current) { previous=current; current=pos; }
            if (!pinned) pip=EMPTY;
            main=EMPTY; release(); return;
        }
        CompoundTag r=seat(pos);
        if (!signal(r)) { tell("组件不可用，保留当前画面"); return; }
        release();
        if (pos!=current) { previous=current; current=pos; }
        if (r.getBoolean("self") && r.getString("kind").equals("seat")) { main=EMPTY; if (!pinned) pip=EMPTY; return; }
        if (pinned && pip!=EMPTY && pos!=pip) main=pos;
        else {
            main=EMPTY; pip=pos;
            firstFrame=PeriscopeFeedCapture.frameId(BlockPos.of(pos));
            frameAt=tick; freshFrame=false;
        }
    }
    static void fullscreen() {
        if (main!=EMPTY) { main=EMPTY; return; }
        if (!signal(seat(pip))) { tell("没有可用的观察窗"); return; }
        main=pip;
    }
    static void release() {
        if (requesting) send("release");
        control=requesting=false; yaw=pitch=0;
    }
    public static boolean capture(double x,double y) {
        if (wheel) {
            dx+=x*3; dy+=y*3;
            double length=Math.hypot(dx,dy);
            if (length>80) { dx*=80/length; dy*=80/length; }
            return true;
        }
        if (!control) return false;
        yaw=Mth.wrapDegrees(yaw+(float)x*(0.5f+sensitivity*0.5f));
        pitch=Mth.clamp(pitch+(float)y*(0.5f+sensitivity*0.5f),-80,80);
        return true;
    }
    static void beginWheel() {
        wheel=true; dx=dy=0; focus=-1;
        List<CompoundTag> choices=rows(state);
        choices.removeIf(r->page<0 ? !r.getString("kind").equals("seat") || r.getBoolean("remote") :
                !(r.getString("kind").equals("seat") || r.getString("family").equals("view") || r.getString("family").equals("radio") || r.getString("family").equals("nav")));
        choices.sort(Comparator.<CompoundTag>comparingInt(a->page>=0 && favorite(a)?0:1).thenComparingInt(a->a.getInt("role")));
        int count=Math.max(1,(choices.size()+4)/5);
        int index=page<0?-1-page:page;
        index%=count;
        slices=new ArrayList<>(choices.subList(index*5,Math.min(index*5+5,choices.size())));
        labels=new String[slices.size()+(count>1?3:2)];
        for (int i=0;i<slices.size();i++) {
            var row=slices.get(i);
            String label=switch(row.getString("family")) {case "view"->"观察镜";case "radio"->"电台";case "nav"->"导航";default->ROLES[row.getInt("role")];};
            labels[i]=(page<0?"换·":favorite(row)?"★ ":"")+label+" "+(index*5+i+1);
        }
        labels[slices.size()]=page<0?"观察":"换座";
        labels[slices.size()+1]="管理";
        if (count>1) labels[slices.size()+2]="更多 "+(index+1)+"/"+count;
    }
    static void wheelClick() {
        int i=focus;
        if (i<0) { wheel=false; return; }
        if (i==slices.size()) { page=page<0?0:-1; beginWheel(); return; }
        if (i==slices.size()+2) { page+=page<0?-1:1; beginWheel(); return; }
        wheel=false;
        if (i==slices.size()+1) send("open");
        else if (i<slices.size()) {
            long pos=slices.get(i).getLong("pos");
            if (page<0) send("sit",NONE,pos); else choose(pos);
        }
    }
    @SubscribeEvent public static void mouse(InputEvent.MouseButton.Pre e) {
        if (!wheel) return;
        e.setCanceled(true);
        if (e.getAction()==1) { if (e.getButton()==0) wheelClick(); else wheel=false; }
    }
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent e) {
        if (e.phase!=TickEvent.Phase.END) return;
        tick++;
        Minecraft mc=Minecraft.getInstance();
        if (mc.player==null || mc.level==null) { if (ride!=null || !state.isEmpty()) reset(); return; }
        settings(false);
        if (mc.screen!=null) {
            wheel=false; down=0; release();
            if (mc.screen instanceof CrewVehicleScreen && tick%24==0) send("refresh");
            return;
        }
        boolean seated=mc.player.getVehicle() instanceof CrewSeatEntity;
        if (ride!=null && (!seated || !ride.equals(mc.player.getVehicle().getUUID()))) reset();
        if (CAR_MANAGE.consumeClick()) { send("open"); return; }
        if (!seated) {
            while (CAR_TAKE.consumeClick() || CAR_PIN.consumeClick() || CAR_FULL.consumeClick()) {}
            return;
        }
        if (CAR_TAKE.consumeClick()) send("take");
        if (tick%6==0) send("ride");
        if (quality==0 && tick%30==0) {
            int fps=mc.getFps();
            if (fps<38) tier=0;
            else if (fps>80) tier=2;
            else if (fps>=46 && fps<70) tier=1;
        }
        if (main!=EMPTY && !signal(seat(main))) { main=EMPTY; tell("镜头离线，已返回驾驶视角"); }
        if (pip!=EMPTY && !signal(seat(pip))) {
            firstFrame=PeriscopeFeedCapture.frameId(BlockPos.of(pip)); freshFrame=false;
            if (!pinned) pip=EMPTY;
        }
        if (CAR_SWITCH.isDown()) {
            if (++down==5) { page=0; beginWheel(); }
        } else if (down>0) {
            if (down<5) choose(previous);
            else if (wheel) { wheelClick(); wheel=false; }
            down=0;
        }
        if (CAR_PIN.consumeClick() && pip!=EMPTY) { pinned=!pinned; tell(pinned?"已固定观察窗":"已取消固定"); }
        if (CAR_FULL.consumeClick()) fullscreen();
        long controlled=pip!=EMPTY?pip:main;
        var r=seat(controlled);
        if (!CAR_CONTROL.isDown() || wheel || !signal(r) || !state.getBoolean("commander") || r.getBoolean("remote")) release();
        else if (!r.getBoolean("camera")) {
            release();
            if (tick%20==1) { send("request",NONE,r.getLong("post")); tell("等待在岗玩家同意镜头控制"); }
        } else {
            boolean shared=r.getBoolean("human") && !r.getBoolean("self");
            control=!shared || r.getBoolean("held");
            if (shared && (!requesting || tick%5==2)) {
                send("hold",NONE,r.getLong("post"));
                requesting=true;
            }
        }
        if (pip!=EMPTY && pip!=main && signal(seat(pip))) PeriscopeFeedCapture.request(BlockPos.of(pip));
    }

    public static int feedTier(BlockPos pos) {
        return pos!=null && pip!=EMPTY && pos.asLong()==pip && signal(seat(pip)) ? (quality==0?tier:quality-1) : -1;
    }
    public static PeriscopeViewPose view(BlockPos pos) {
        long cell=pos.asLong();
        CompoundTag r=seat(cell);
        if (!signal(r)) return null;
        Minecraft mc=Minecraft.getInstance();
        if (r.getString("family").equals("view")) {
            var base=PeriscopePoseHelper.resolve(mc.level,pos);
            if (base==null || !control || cell!=(pip!=EMPTY?pip:main)) return base;
            return new PeriscopeViewPose(base.tip,base.yaw+yaw,Mth.clamp(base.pitch+pitch,-88,88),base.mast,false);
        }
        Object ship=VsPhysics.shipAt(mc.level,pos);
        var s=mc.level.getBlockState(pos);
        var f=s.getValue(CrewSeatBlock.FACING);
        Vec3 eye=VsPhysics.pointToWorld(ship,Vec3.atCenterOf(pos).add(0,1.15,0),true);
        Vec3 dir=VsPhysics.directionToWorld(ship,new Vec3(f.getStepX(),0,f.getStepZ()),true);
        if (eye==null || dir==null) return null;
        float y=r.getBoolean("human")?r.getFloat("yaw"):(float)Math.toDegrees(Math.atan2(-dir.x,dir.z));
        float x=r.getBoolean("human")?r.getFloat("pitch"):(float)-Math.toDegrees(Math.asin(Mth.clamp(dir.y,-1,1)));
        if (control && cell==(pip!=EMPTY?pip:main)) { y+=yaw; x=Mth.clamp(x+pitch,-88,88); }
        return new PeriscopeViewPose(eye,y,x,0,false);
    }
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void camera(ViewportEvent.ComputeCameraAngles e) {
        if (main==EMPTY || PeriscopeFeedCapture.isCapturing() || Minecraft.getInstance().screen!=null) return;
        PeriscopeViewPose pose=view(BlockPos.of(main));
        if (pose==null) return;
        try { CameraPositions.set(e.getCamera(),pose.tip); e.setYaw(pose.yaw); e.setPitch(pose.pitch); }
        catch (ReflectiveOperationException ex) { main=EMPTY; }
    }
    @SubscribeEvent public static void hud(RenderGuiOverlayEvent.Post event) {
        if (event.getOverlay()!=VanillaGuiOverlay.HOTBAR.type()) return;
        Minecraft mc=Minecraft.getInstance();
        if (mc.player==null || mc.screen!=null || !(mc.player.getVehicle() instanceof CrewSeatEntity s) || mc.options.hideGui) return;
        GuiGraphics g=event.getGuiGraphics();
        int w=g.guiWidth(),h=g.guiHeight(),cx=w/2,cy=h/2;
        if (state.getBoolean("member") && tick-received<20) {
            String line=ROLES[s.seatRole()]+"  /  "+(driving()?"驾驶中":state.getBoolean("ready")?"车组":"待编入 NPC");
            if (driving()) line+="  "+state.getInt("speed")+" km/h";
            g.fill(8,h-48,18+mc.font.width(line),h-33,0xc309211e);
            g.drawString(mc.font,line,13,h-44,MINT);
        }
        if (current!=EMPTY && tick-received<20) for (Tag row:state.getList("rows",Tag.TAG_COMPOUND)) {
            CompoundTag radio=(CompoundTag)row;
            if (radio.getLong("pos")!=current || !radio.getBoolean("panel")) continue;
            if ("nav".equals(radio.getString("family"))) {
                g.drawString(mc.font,"导航  /  "+radio.getString("reading"),12,h-61,MINT); break;
            }
            if ("radio".equals(radio.getString("family"))) {
                g.drawString(mc.font,"电台  /  "+radio.getString("callsign"),12,h-61,MINT); break;
            }
        }
        if (pip!=EMPTY && main!=pip) {
            int pw=Math.min(w/2,Math.max(90,w*(21+size*5)/100)), ph=pw*9/16;
            int x=(corner&1)==0?w-pw-14:14, y=(corner&2)==0?32:h-ph-58;
            var r=seat(pip); var pos=BlockPos.of(pip);
            g.fill(x-2,y-15,x+pw+2,y+ph+2,0xef071e1a);
            var tex=signal(r)?PeriscopeFeedCapture.textureLocationOrNull(pos):null;
            long frame=PeriscopeFeedCapture.frameId(pos);
            if (frame!=firstFrame) { firstFrame=frame; frameAt=tick; freshFrame=true; }
            if (tex!=null && freshFrame && tick-frameAt<48) g.blit(tex,x,y,pw,ph,0f,ph,pw,-ph,pw,ph);
            else g.drawCenteredString(mc.font,"无信号",x+pw/2,y+ph/2-4,DIM);
            g.drawString(mc.font,(pinned?"◆ ":"")+(r==null?"观察":ROLES[r.getInt("role")])+(control?"  操控中":"  /  观察"),x+3,y-12,MINT);
        }
        if (!wheel) return;
        double a=Math.atan2(dy,dx)+Math.PI/2, step=2*Math.PI/labels.length;
        focus=Math.hypot(dx,dy)<14?-1:Math.floorMod((int)Math.round(a/step),labels.length);
        int radius=Math.max(46,Math.min(88,h/2-24));
        for (int i=0;i<labels.length;i++) {
            int x=cx+(int)(Math.sin(step*i)*radius*1.28),y=cy-(int)(Math.cos(step*i)*radius);
            int half=mc.font.width(labels[i])/2+6;
            g.fill(x-half,y-9,x+half,y+9,i==focus?0xff247b66:0xec0a2120);
            g.drawCenteredString(mc.font,labels[i],x,y-4,i==focus?WHITE:MINT);
        }
        g.drawCenteredString(mc.font,"居中取消",cx,cy-6,WHITE);
        g.drawCenteredString(mc.font,"按住并单击可翻页",cx,cy+6,DIM);
        g.fill(cx+(int)dx-2,cy+(int)dy-2,cx+(int)dx+2,cy+(int)dy+2,MINT);
    }
}
