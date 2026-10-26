package com.yourname.radaraddon.client.observer;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.client.observer.replay.*;
import com.yourname.radaraddon.observer.ObserverPose;
import com.yourname.radaraddon.observer.ObserverRig;
import com.yourname.radaraddon.observer.ObserverView;
import net.minecraft.world.phys.Vec3;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import org.joml.Matrix4f;
import org.joml.Matrix3f;
import org.joml.Vector3d;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL11;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Standalone scene player: recorded poses and initial hulls only, with no live-world simulation. */
public final class ReplayScreen extends Screen {
    private static final String[] VIEW_NAMES={"追尾","左翼下","右翼下","正前","左侧","右侧","俯视","环绕","跟随弹药"};
    private static final String[] VIEW_SHORT={"尾","左翼","右翼","前","左侧","右侧","顶","环绕","跟弹"};
    private static final double[] SPEEDS={.25,.5,1,2,4};
    private static final BufferBuilder LINES=new BufferBuilder(65536);
    private final Screen parent;
    private final ReplayClip clip;
    private final ReplayMeshes meshes=new ReplayMeshes();
    private final ReplayTrailWindow trails=new ReplayTrailWindow();
    private ReplayMapLayer mapLayer;
    private final Map<Long,ReplayBody> bodies=new LinkedHashMap<>();
    private final List<ReplayScreenMarker> markers=new ArrayList<>();
    private final Map<Long,int[]> labels=new HashMap<>();
    private long selected, lastNanos;
    private double time, distanceScale=1, orbit, elevation=35, fov=ObserverRig.DEFAULT_FOV_DEGREES;
    private int speedIndex=2, page, frameIndex=-1;
    private boolean playing=true, timelineDrag, orbitDrag;
    private boolean tactical=true, showShots=true;
    private int trailSeconds=30;
    private double tacticalRadius=Double.NaN;
    private long measure;
    private ObserverView view=ObserverView.ORBIT, viewBeforeChase=ObserverView.ORBIT;
    private final ReplayChase chase=new ReplayChase();
    private int chaseState=ReplayChase.NONE;
    private ReplayScreenPose lastSelected;
    private String renderFailure="", renderNotice="";
    private Button playButton;

    public ReplayScreen(Screen parent,ReplayClip clip) {
        super(Component.literal("战场录像回放")); this.parent=parent; this.clip=clip;
        for(ReplayBody body:clip.bodies()) bodies.put(body.id(),body);
        if(!clip.bodies().isEmpty()) selected=clip.bodies().get(0).id();
    }
    @Override protected void init() {
        lastNanos=System.nanoTime();
        if(mapLayer==null)mapLayer=new ReplayMapLayer(minecraft.gameDirectory.toPath(),clip);
        page=Math.max(0,Math.min(page,(clip.bodies().size()-1)/slots()));
        addRenderableWidget(Button.builder(Component.literal("返回录像库"),b->onClose()).bounds(10,10,86,20).build());
        addRenderableWidget(Button.builder(Component.literal(tactical?"战术视图":"模型视图"),b->{tactical=!tactical;if(tactical)meshes.close();b.setMessage(Component.literal(tactical?"战术视图":"模型视图"));})
                .bounds(10,36,74,18).build());
        addRenderableWidget(Button.builder(Component.literal(mapLayer.label()),b->{mapLayer.cycle();if(mapLayer.enabled())tacticalRadius=Double.NaN;b.setMessage(Component.literal(mapLayer.label()));})
                .bounds(88,36,88,18).build());
        addRenderableWidget(Button.builder(Component.literal("航迹 "+trailSeconds+"s"),b->{trailSeconds=trailSeconds==30?60:trailSeconds==60?120:30;b.setMessage(Component.literal("航迹 "+trailSeconds+"s"));})
                .bounds(180,36,72,18).build());
        addRenderableWidget(Button.builder(Component.literal(showShots?"弹药 开":"弹药 关"),b->{showShots=!showShots;b.setMessage(Component.literal(showShots?"弹药 开":"弹药 关"));})
                .bounds(256,36,58,18).build());
        playButton=addRenderableWidget(Button.builder(Component.literal(playing?"暂停":"播放"),b->togglePlay()).bounds(12,height-29,48,20).build());
        addRenderableWidget(Button.builder(Component.literal("−5秒"),b->seek(time-5000)).bounds(66,height-29,45,20).build());
        addRenderableWidget(Button.builder(Component.literal("+5秒"),b->seek(time+5000)).bounds(116,height-29,45,20).build());
        for(int i=0;i<SPEEDS.length;i++) {
            final int speed=i;
            int speedWidth=Math.max(23,Math.min(39,(width-185)/5));
            addRenderableWidget(Button.builder(Component.literal(SPEEDS[i]+"×"),b->{speedIndex=speed;lastNanos=System.nanoTime();})
                    .bounds(173+i*speedWidth,height-29,speedWidth-2,20).build());
        }
        int buttonWidth=Math.max(18,(sceneWidth()-16)/9);
        for(int i=0;i<9;i++) {
            final int preset=i;
            addRenderableWidget(Button.builder(Component.literal((i+1)+(buttonWidth>=32?" "+VIEW_SHORT[i]:"")),b->choosePreset(preset))
                    .bounds(12+i*buttonWidth,height-79,buttonWidth-2,18).build());
        }
        addRenderableWidget(Button.builder(Component.literal("上一组"),b->{page=Math.max(0,page-1);}).bounds(sceneWidth()+10,height-79,62,18).build());
        addRenderableWidget(Button.builder(Component.literal("下一组"),b->{if((page+1)*slots()<clip.bodies().size())page++;}).bounds(sceneWidth()+78,height-79,62,18).build());
    }
    private int sceneWidth() { return Math.max(180,width-Math.min(196,Math.max(146,width/4))); }
    private int sceneTop() { return 60; }
    private int sceneBottom() { return Math.max(100,height-86); }
    private int slots() { return Math.max(1,Math.min(9,(sceneBottom()-178)/18)); }
    private boolean insideScene(double x,double y) { return x>=8&&x<sceneWidth()&&y>=sceneTop()&&y<sceneBottom(); }
    private void togglePlay() {
        if(!playing && time>=clip.durationMillis()) seek(0);
        playing=!playing; lastNanos=System.nanoTime();
        if(playButton!=null) playButton.setMessage(Component.literal(playing?"暂停":"播放"));
    }
    /** 1–8 frame the selected vehicle (ending a munition follow); 9 follows the newest munition in flight. */
    private void choosePreset(int index) {
        if(index==ObserverView.WEAPON.ordinal()) { startChase(ReplayChase.newest(clip,clip.floorFrame((long)time)));return; }
        if(chase.active())endChase();
        view=ObserverView.values()[index];
    }
    private void startChase(UUID id) {
        if(id==null) { renderNotice="此刻没有在飞弹药";return; }
        if(!chase.follow(clip,id)) return;
        if(view!=ObserverView.WEAPON)viewBeforeChase=view;
        view=ObserverView.WEAPON;chaseState=ReplayChase.FOLLOWING;renderNotice="";
    }
    private void endChase() { chase.stop();chaseState=ReplayChase.NONE;if(view==ObserverView.WEAPON)view=viewBeforeChase; }
    private void selectBody(long id) { for(int i=0;i<clip.bodies().size();i++)if(clip.bodies().get(i).id()==id){select(i);return;} }
    private void seek(double value) { time=Math.max(0,Math.min(clip.durationMillis(),value)); lastNanos=System.nanoTime(); lastSelected=null; }
    private void select(int index) {
        if(index>=0&&index<clip.bodies().size()) { selected=clip.bodies().get(index).id(); page=index/slots(); lastSelected=null;if(measure==selected)measure=0; }
    }
    private void cycleTarget(int direction) {
        int count=clip.bodies().size();
        if(count==0)return;
        int current=0;
        for(int i=0;i<count;i++)if(clip.bodies().get(i).id()==selected) { current=i;break; }
        select(Math.floorMod(current+direction,count));
    }
    private void cycleMeasure() {
        List<Long> ids=new ArrayList<>();ids.add(0L);
        for(ReplayBody body:clip.bodies())if(body.id()!=selected)ids.add(body.id());
        measure=ids.get((ids.indexOf(measure)+1)%ids.size());
    }
    private Map<Long,ReplayScreenPose> poses() {
        Map<Long,ReplayScreenPose> result=new LinkedHashMap<>();
        frameIndex=clip.floorFrame((long)time);
        if(frameIndex<0) return result;
        ReplayFrame a=clip.frames().get(frameIndex);
        if(a.timeMillis()>time) return result;
        ReplayFrame b=clip.frames().get(Math.min(frameIndex+1,clip.frames().size()-1));
        float fraction=b.timeMillis()==a.timeMillis()?0:(float)((time-a.timeMillis())/(b.timeMillis()-a.timeMillis()));
        Map<Long,ReplayPose> next=new HashMap<>();
        for(ReplayPose p:b.poses()) next.put(p.id(),p);
        for(ReplayPose p:a.poses()) {
            ReplayPose n=next.get(p.id());
            if(n!=null&&(b.timeMillis()-a.timeMillis()>250||!ReplayTrailWindow.continuous(p.position(),n.position())))n=null;
            result.put(p.id(),ReplayScreenPose.interpolate(p,n,fraction));
        }
        return result;
    }
    @Override public void render(GuiGraphics g,int mouseX,int mouseY,float partial) {
        long now=System.nanoTime();
        double dt=lastNanos==0?0:Math.max(0,(now-lastNanos)*1e-9); lastNanos=now;
        if(playing&&!timelineDrag) {
            time=Math.min(clip.durationMillis(),time+dt*1000*SPEEDS[speedIndex]);
            if(time>=clip.durationMillis()) { playing=false; if(playButton!=null)playButton.setMessage(Component.literal("播放")); }
        }
        g.fill(0,0,width,height,0xff09121e);
        g.fill(8,sceneTop(),sceneWidth(),sceneBottom(),0xff172433);
        markers.clear(); labels.clear();
        Map<Long,ReplayScreenPose> current=poses();
        if(chase.active()) {
            chaseState=chase.update(time,playing&&!timelineDrag?SPEEDS[speedIndex]:0,dt,now);
            if(chaseState==ReplayChase.BEFORE)endChase();
            else if(chaseState==ReplayChase.RETURN) { long launcher=chase.launcher();endChase();selectBody(launcher); }
        }
        if(current.containsKey(selected)) lastSelected=current.get(selected);
        if(minecraft.level!=null) renderFailure="请先保存并返回标题画面，再打开历史回放。";
        if(renderFailure.isEmpty()&&lastSelected!=null&&minecraft.level==null) {
            g.flush();
            try { scene(current,dt); }
            catch(Exception failure) {
                renderFailure="回放绘制失败；可返回录像库。";
                RadarAddonMod.LOGGER.error("[ObserverReplay] scene draw failed",failure);
            }
        }
        g.drawString(font,tactical?"战术态势回放":"载具电影回放",106,13,0xffdfecf9,false);
        g.drawString(font,clock(time)+" / "+clock(clip.durationMillis())+"  ·  "+SPEEDS[speedIndex]+"×",106,25,0xff81bdd4,false);
        if(!renderFailure.isEmpty()) g.drawCenteredString(font,renderFailure,sceneWidth()/2,sceneTop()+22,0xffffad83);
        if(!current.containsKey(selected)&&!chase.active()) g.drawString(font,"当前目标在此时刻没有记录；请选择其他载具",16,sceneTop()+10,0xffffc273,false);
        if(chase.active()) {
            String phase=chaseState==ReplayChase.LINGER?"弹药已消失（原因未记录），停留后回发射载具"
                    :chaseState==ReplayChase.HOLD?"弹药已消失；无法判定发射载具，停在终点":"跟随弹药："+chase.track().kind();
            g.drawString(font,font.plainSubstrByWidth(phase,sceneWidth()-28),16,sceneTop()+16,0xff8de4ff,false);
            g.drawString(font,font.plainSubstrByWidth("V 最新 · Tab 轮换 · 退格键或 1–8 退出 · 中键环视 · 滚轮距离",sceneWidth()-28),16,sceneTop()+28,0xff9aafc2,false);
        } else if(!renderNotice.isEmpty()) g.drawString(font,renderNotice,16,sceneTop()+16,0xffffc273,false);
        if(time>=clip.durationMillis()) g.drawString(font,font.plainSubstrByWidth("录制终止："+clip.stopReason(),sceneWidth()-28),16,sceneTop()+24,0xffdab480,false);
        drawLabels(g,current);
        for(ReplayScreenMarker marker:markers) if(Math.hypot(mouseX-marker.x(),mouseY-marker.y())<8) {
            g.drawString(font,font.plainSubstrByWidth(marker.kind()+" · "+marker.id(),sceneWidth()-32),16,sceneBottom()-31,0xffffd28a,true);
            break;
        }
        String terrain=mapLayer==null?"参考网格 · 可选择GPS底图":mapLayer.status();
        g.drawString(font,font.plainSubstrByWidth(terrain,sceneWidth()-28),16,sceneBottom()-14,0xff9dafbf,false);
        if(tactical)g.drawString(font,font.plainSubstrByWidth("中键拖动环绕 · 0 重置 · 箭头为记录朝向",sceneWidth()-28),16,sceneTop()+4,0xff8fa6b8,false);
        sidebar(g,current);
        timeline(g);
        super.render(g,mouseX,mouseY,partial);
        g.drawString(font,"录制范围 [?]",width-100,16,0xffc3a879,false);
        if(mouseX>=width-108&&mouseY>=10&&mouseY<=32)
            g.renderTooltip(font,Component.literal("录制终止："+clip.stopReason()+"\n"+clip.scopeNote()),mouseX,mouseY);
    }
    private void sidebar(GuiGraphics g,Map<Long,ReplayScreenPose> current) {
        int x=sceneWidth()+10,w=width-x-8;
        g.drawString(font,"载具  "+(page+1)+"/"+Math.max(1,(clip.bodies().size()+slots()-1)/slots()),x,42,0xffdce8f5,false);
        for(int row=0;row<slots();row++) {
            int index=page*slots()+row;if(index>=clip.bodies().size())break;
            ReplayBody body=clip.bodies().get(index);int y=60+row*18;
            if(body.id()==selected)g.fill(x-3,y-3,width-8,y+15,0xff244d63);
            g.drawString(font,font.plainSubstrByWidth(body.name(),w),x,y,
                    current.containsKey(body.id())?0xffd1e5ef:0xff657888,false);
        }
        ReplayBody body=bodies.get(selected);
        int y=Math.max(82,sceneBottom()-108);
        g.drawString(font,"机位 "+(view.ordinal()+1)+"："+VIEW_NAMES[view.ordinal()],x,y,0xff80d5ed,false);
        g.drawString(font,"左键上一个 · 右键下一个",x,y+12,0xff9aafc2,false);
        g.drawString(font,"滚轮距离 · Ctrl+滚轮变焦",x,y+24,0xff9aafc2,false);
        if(body!=null&&!tactical) {
            String note=meshes.note(body.id());
            if(!body.appearanceComplete()) note="外观未完整："+body.appearanceNote();
            if(!note.isEmpty()) g.drawString(font,font.plainSubstrByWidth(note,w),x,y+36,0xffe6b978,false);
        }
        else g.drawString(font,"轨迹颜色仅区分对象",x,y+36,0xffb3a79a,false);
        g.drawString(font,"速度由记录推算 · 高度=Y",x,y+48,0xffb3a79a,false);
        g.drawString(font,"阵营/锁定/命中未记录",x,y+60,0xffb3a79a,false);
        ReplayBody other=bodies.get(measure);
        g.drawString(font,font.plainSubstrByWidth("M 测距："+(other==null?"关闭":other.name()),w),x,y+72,0xff99d7b2,false);
        ReplayScreenPose a=current.get(selected),b=current.get(measure);
        if(a!=null&&b!=null)g.drawString(font,font.plainSubstrByWidth(String.format(java.util.Locale.ROOT,"距离 %.0fm · 高差 %+.0fm",a.position().distance(b.position()),b.position().y-a.position().y),w),x,y+84,0xff99d7b2,false);
        g.drawString(font,trails.capped()?"航迹达到显示预算（截短）":"空格暂停 · ← → 跳转5秒",x,y+96,0xff9aafc2,false);
    }
    private void drawLabels(GuiGraphics g,Map<Long,ReplayScreenPose> current) {
        List<Long> order=new ArrayList<>();if(labels.containsKey(selected))order.add(selected);
        for(long id:labels.keySet())if(id!=selected)order.add(id);
        List<int[]> occupied=new ArrayList<>();
        for(long id:order) {
            if(occupied.size()>=24)break;
            ReplayBody body=bodies.get(id);ReplayScreenPose pose=current.get(id);if(body==null||pose==null)continue;
            int[] p=labels.get(id);String title=font.plainSubstrByWidth(body.name(),120);
            double speed=ReplayTrailWindow.speed(clip,frameIndex,id);
            String info=String.format(java.util.Locale.ROOT,"v %s · Y %.0f",Double.isFinite(speed)?String.format(java.util.Locale.ROOT,"%.0fm/s",speed):"未知",pose.position().y);
            int w=Math.max(font.width(title),font.width(info))+8,h=tactical?25:13;
            for(int attempt=0;attempt<3;attempt++) {
                int x=attempt==2?p[0]-w-8:p[0]+8,y=p[1]+(attempt==1?14:-14);
                if(x<12||x+w>sceneWidth()-5||y<sceneTop()+28||y+h>sceneBottom()-30)continue;
                boolean blocked=false;for(int[] box:occupied)if(x<box[0]+box[2]&&x+w>box[0]&&y<box[1]+box[3]&&y+h>box[1]){blocked=true;break;}
                if(blocked)continue;
                int color=0xff000000|(id==selected?0x83E2FF:ReplayTrailWindow.color(id));
                g.fill(x,y,x+w,y+h,0xe0142434);g.fill(x,y,x+2,y+h,color);
                g.drawString(font,title,x+5,y+3,color,false);if(tactical)g.drawString(font,info,x+5,y+14,0xffd4e0eb,false);
                occupied.add(new int[]{x,y,w,h});break;
            }
        }
    }
    private void timeline(GuiGraphics g) {
        int left=12,right=width-12,y=height-49;
        g.fill(left,y-2,right,y+5,0xff263849);
        double progress=clip.durationMillis()==0?0:time/clip.durationMillis();
        int at=left+(int)((right-left)*progress);
        g.fill(left,y-2,at,y+5,0xff56bad7);g.fill(at-2,y-5,at+2,y+8,0xffe7f8ff);
    }
    private void scene(Map<Long,ReplayScreenPose> current,double dt) {
        ReplayBody focus=bodies.get(lastSelected.id()); if(focus==null)return;
        List<ReplayBody> wanted=new ArrayList<>(); wanted.add(focus);
        for(ReplayScreenPose p:current.values()) if(p.id()!=focus.id()&&wanted.size()<ReplayMeshes.BODY_BUDGET) wanted.add(bodies.get(p.id()));
        if(!tactical){meshes.retainWanted(wanted);
            for(ReplayBody body:wanted) if(body!=null&&!meshes.ready(body.id())) { meshes.advance(body); break; }}
        Vector3d origin=lastSelected.position();
        Vec3 chaseCamera=chase.active()?chase.camera():null,chaseLook=chase.active()?chase.lookAt():null;
        if(chaseCamera!=null&&chaseLook!=null)origin=new Vector3d(chaseLook.x,chaseLook.y,chaseLook.z);
        Direction facing=Direction.from3DDataValue(focus.facing());
        Vector3f forward=lastSelected.axes().transform(new Vector3f(facing.getStepX(),facing.getStepY(),facing.getStepZ()));
        Vector3f up=lastSelected.axes().transform(new Vector3f(0,1,0));
        double sx=lastSelected.axes().getColumn(0,new Vector3f()).length();
        double sy=lastSelected.axes().getColumn(1,new Vector3f()).length();
        double sz=lastSelected.axes().getColumn(2,new Vector3f()).length();
        boolean alongX=facing.getAxis()==Direction.Axis.X;
        ObserverPose camera=ObserverRig.solve(view,0,0,0,forward.x,forward.y,forward.z,up.x,up.y,up.z,
                (alongX?focus.sizeZ()*sz:focus.sizeX()*sx)*.5,focus.sizeY()*sy*.5,(alongX?focus.sizeX()*sx:focus.sizeZ()*sz)*.5,
                distanceScale,orbit,ObserverRig.DEFAULT_FOV_DEGREES);
        if(chaseCamera!=null&&chaseLook!=null)   // origin is the chase look point; the munition stays in frame
            camera=new ObserverPose(chaseCamera.x-origin.x,chaseCamera.y-origin.y,chaseCamera.z-origin.z,0,0,0,0);
        else if(view==ObserverView.ORBIT) {
            if(playing&&!orbitDrag&&!tactical) orbit=ObserverRig.wrapDegrees(orbit+dt*8);
            double flat=Math.hypot(camera.x(),camera.z()),a=Math.toRadians(elevation);
            camera=new ObserverPose(camera.x()*Math.cos(a),flat*Math.sin(a),camera.z()*Math.cos(a),0,0,0,0);
            // Changing elevation after framing can re-enter a tall/rolled hull at close zoom.
            Vector3f local=new Matrix3f(lastSelected.axes()).invert().transform(new Vector3f((float)camera.x(),(float)camera.y(),(float)camera.z()));
            double exterior=ObserverCameraMath.exteriorScale(local.x,local.y,local.z,
                    focus.sizeX()*.5+ObserverRig.MIN_HULL_CLEARANCE/sx,
                    focus.sizeY()*.5+ObserverRig.MIN_HULL_CLEARANCE/sy,
                    focus.sizeZ()*.5+ObserverRig.MIN_HULL_CLEARANCE/sz,0);
            if(Double.isFinite(exterior)&&exterior>1)
                camera=new ObserverPose(camera.x()*exterior,camera.y()*exterior,camera.z()*exterior,0,0,0,0);
        }
        if(tactical) {
            if(!Double.isFinite(tacticalRadius)) {
                tacticalRadius=mapLayer!=null&&mapLayer.enabled()?Math.max(180,Math.abs(origin.y-64)*1.8):180;
                for(ReplayScreenPose p:current.values())tacticalRadius=Math.max(tacticalRadius,origin.distance(p.position())*1.4);
                tacticalRadius=Math.min(32768,tacticalRadius);
            }
            double heading=Math.toRadians(orbit),pitch=Math.toRadians(view==ObserverView.TOP?80:view==ObserverView.ORBIT?Math.max(-85,Math.min(85,elevation)):25);
            double yawOffset=switch(view){case FRONT->180;case WING_LEFT,SIDE_LEFT->90;case WING_RIGHT,SIDE_RIGHT->-90;default->0;};
            heading+=Math.toRadians(yawOffset);
            double horizontal=tacticalRadius*Math.cos(pitch);
            camera=new ObserverPose(Math.sin(heading)*horizontal,tacticalRadius*Math.sin(pitch),-Math.cos(heading)*horizontal,0,0,0,0);
        }
        double cameraRange=Math.hypot(Math.hypot(camera.x(),camera.y()),camera.z());
        if(mapLayer!=null)mapLayer.update(origin.x,origin.z,cameraRange);
        Matrix4f viewing=new Matrix4f().lookAt((float)camera.x(),(float)camera.y(),(float)camera.z(),
                (float)camera.lookX(),(float)camera.lookY(),(float)camera.lookZ(),0,1,0);
        if(camera.rollDegrees()!=0)viewing.rotateLocalZ((float)Math.toRadians(-camera.rollDegrees()));
        int sw=sceneWidth()-8,sh=sceneBottom()-sceneTop();
        float far=(float)Math.max(Math.max(20000,cameraRange*4),Math.max(focus.sizeX(),Math.max(focus.sizeY(),focus.sizeZ()))*30);
        Matrix4f projection=new Matrix4f().perspective((float)Math.toRadians(fov),(float)sw/sh,tactical?(float)Math.max(.1,cameraRange/10000):.08f,far);
        Matrix4f combined=new Matrix4f(projection).mul(viewing);
        markers.clear();labels.clear();
        try(ReplayMeshesState ignored=new ReplayMeshesState()) {
            double gui=minecraft.getWindow().getGuiScale();
            int px=(int)(8*gui),py=(int)((height-sceneBottom())*gui),pw=(int)(sw*gui),ph=(int)(sh*gui);
            RenderSystem.viewport(px,py,pw,ph);RenderSystem.enableScissor(px,py,pw,ph);
            RenderSystem.depthMask(true);RenderSystem.enableDepthTest();RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT,false);
            RenderSystem.setProjectionMatrix(projection,VertexSorting.DISTANCE_TO_ORIGIN);
            RenderSystem.setShaderColor(1,1,1,1);RenderSystem.setShaderFogStart(far*.9f);RenderSystem.setShaderFogEnd(far);
            if(mapLayer!=null)mapLayer.draw(viewing,projection,origin);
            for(ReplayScreenPose p:current.values()) {
                Vector3d relative=new Vector3d(p.position()).sub(origin);
                if(relative.length()>far*.8)continue;
                Matrix4f model=new Matrix4f().translation((float)relative.x,(float)relative.y,(float)relative.z()).mul(new Matrix4f(p.axes()));
                if(!tactical)meshes.draw(p.id(),new Matrix4f(viewing).mul(model),projection);
                int[] pixel=project(combined,relative);
                if(pixel!=null)labels.put(p.id(),pixel);
            }
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();RenderSystem.disableCull();
            LINES.begin(VertexFormat.Mode.DEBUG_LINES,DefaultVertexFormat.POSITION_COLOR);
            try {
                double step=Math.max(10,Math.ceil(Math.max(focus.sizeX(),focus.sizeZ())/50)*10);
                double gx=Math.floor(origin.x/step)*step-origin.x,gz=Math.floor(origin.z/step)*step-origin.z;
                float gy=(float)(-focus.sizeY()*.6);
                for(int i=-10;i<=10&&(mapLayer==null||!mapLayer.enabled());i++) {
                    line(viewing,gx+i*step,gy,gz-10*step,gx+i*step,gy,gz+10*step,.25f,.36f,.43f,.45f);
                    line(viewing,gx-10*step,gy,gz+i*step,gx+10*step,gy,gz+i*step,.25f,.36f,.43f,.45f);
                }
                for(ReplayScreenPose p:current.values()) {
                    if(tactical){ReplayBody body=bodies.get(p.id());if(body!=null)glyph(viewing,p,body,origin,Math.max(4,cameraRange*.012));}
                    else if(!meshes.hasGeometry(p.id())){ReplayBody body=bodies.get(p.id());if(body!=null)box(viewing,p,body,origin);}
                }
                for(ReplayTrailSegment s:trails.update(clip,(long)time,trailSeconds)) {
                    if(s.projectile()&&!showShots)continue;
                    int c=s.color();float opacity=(float)Math.max(.12,1-(time-s.timeMillis())/(trailSeconds*1000));
                    line(viewing,s.from().x()-origin.x,s.from().y()-origin.y,s.from().z()-origin.z,s.to().x()-origin.x,s.to().y()-origin.y,s.to().z()-origin.z,
                            ((c>>16)&255)/255f,((c>>8)&255)/255f,(c&255)/255f,opacity);
                }
                ReplayScreenPose measured=current.get(measure);
                if(measured!=null&&current.containsKey(selected)){Vector3d end=new Vector3d(measured.position()).sub(origin);line(viewing,0,0,0,end.x,end.y,end.z,.45f,1,.65f,1);}
                if(showShots)projectiles(viewing,combined,origin);
                chaseMarker(viewing,origin,tactical?Math.max(4,cameraRange*.015):0);
                BufferUploader.drawWithShader(LINES.end());
            } finally { if(LINES.building())LINES.end().release(); }
        }
    }
    private static void glyph(Matrix4f view,ReplayScreenPose p,ReplayBody body,Vector3d origin,double size) {
        Matrix4f model=new Matrix4f().translation((float)(p.position().x-origin.x),(float)(p.position().y-origin.y),(float)(p.position().z-origin.z));
        Direction facing=Direction.from3DDataValue(body.facing());
        Vector3f heading=p.axes().transform(new Vector3f(facing.getStepX(),facing.getStepY(),facing.getStepZ())).normalize();
        // Generic directional marker: colour identifies an object, never an inferred coalition/type.
        model.mul(new Matrix4f().lookAlong(new Vector3f(heading).negate(),new Vector3f(0,1,Math.abs(heading.y)>.99f?1:0)).invert());
        Matrix4f matrix=new Matrix4f(view).mul(model);int c=ReplayTrailWindow.color(p.id());
        float r=((c>>16)&255)/255f,g=((c>>8)&255)/255f,b=(c&255)/255f;
        line(matrix,0,0,size,-size*.6,0,-size*.65,r,g,b,1);line(matrix,-size*.6,0,-size*.65,size*.6,0,-size*.65,r,g,b,1);
        line(matrix,size*.6,0,-size*.65,0,0,size,r,g,b,1);line(matrix,0,0,size,0,0,-size,r,g,b,1);
    }
    private void projectiles(Matrix4f viewing,Matrix4f combined,Vector3d origin) {
        if(frameIndex<0)return;
        ReplayFrame a=clip.frames().get(frameIndex),b=clip.frames().get(Math.min(frameIndex+1,clip.frames().size()-1));
        Map<UUID,ReplayProjectile> next=new HashMap<>();
        for(ReplayProjectile p:b.projectiles())next.put(p.id(),p);
        double alpha=b.timeMillis()==a.timeMillis()?0:(time-a.timeMillis())/(b.timeMillis()-a.timeMillis());
        for(ReplayProjectile p:a.projectiles()) {
            ReplayProjectile n=next.get(p.id());ReplayVec3 v=p.position();
            Vector3d at=new Vector3d(v.x(),v.y(),v.z());
            if(n!=null&&b.timeMillis()-a.timeMillis()<=250&&ReplayTrailWindow.continuous(v,n.position()))
                at.lerp(new Vector3d(n.position().x(),n.position().y(),n.position().z()),alpha);
            at.sub(origin);
            int[] pixel=project(combined,at);if(pixel==null)continue;
            markers.add(new ReplayScreenMarker(p.id(),p.kind(),pixel[0],pixel[1]));
            float green=.55f+(p.id().hashCode()&255)/1024f;
            double radius=Math.max(.12,at.length()*.0012);
            line(viewing,at.x-radius,at.y,at.z,at.x+radius,at.y,at.z,1,green,.25f,1);
            line(viewing,at.x,at.y-radius,at.z,at.x,at.y+radius,at.z,1,green,.25f,1);
        }
    }
    /** Followed munition: highlighted, a simple body along its recorded heading and its last 5 s of samples as a trail. */
    private void chaseMarker(Matrix4f viewing,Vector3d origin,double minimum) {
        ReplayMunitionTrack track=chase.track();if(track==null)return;
        ReplayVec3 at=track.position(time),heading=track.velocity(time);
        Vector3d p=new Vector3d(at.x()-origin.x,at.y()-origin.y,at.z()-origin.z);
        double r=Math.max(minimum,Math.max(.6,p.length()*.004));
        line(viewing,p.x-r,p.y,p.z,p.x+r,p.y,p.z,.55f,.95f,1,1);line(viewing,p.x,p.y-r,p.z,p.x,p.y+r,p.z,.55f,.95f,1,1);line(viewing,p.x,p.y,p.z-r,p.x,p.y,p.z+r,.55f,.95f,1,1);
        double speed=Math.hypot(Math.hypot(heading.x(),heading.y()),heading.z());
        if(speed>1e-6&&time<track.endTime()) {
            double k=Math.max(1.5,r)/speed;
            line(viewing,p.x-heading.x()*k,p.y-heading.y()*k,p.z-heading.z()*k,p.x+heading.x()*k,p.y+heading.y()*k,p.z+heading.z()*k,1,1,1,1);
        }
        ReplayVec3 previous=null;
        for(ReplayVec3 s:track.samples(time-5000,Math.min(time,track.endTime()))) {
            if(previous!=null&&ReplayTrailWindow.continuous(previous,s))line(viewing,previous.x()-origin.x,previous.y()-origin.y,previous.z()-origin.z,s.x()-origin.x,s.y()-origin.y,s.z()-origin.z,1,.82f,.45f,.85f);
            previous=s;
        }
        if(previous!=null&&ReplayTrailWindow.continuous(previous,at))line(viewing,previous.x()-origin.x,previous.y()-origin.y,previous.z()-origin.z,p.x,p.y,p.z,1,.82f,.45f,.85f);
    }
    private static void box(Matrix4f view,ReplayScreenPose pose,ReplayBody body,Vector3d origin) {
        Matrix4f model=new Matrix4f().translation((float)(pose.position().x-origin.x),(float)(pose.position().y-origin.y),(float)(pose.position().z-origin.z))
                .mul(new Matrix4f(pose.axes()));
        Matrix4f transform=new Matrix4f(view).mul(model);
        double x=body.sizeX()*.5,y=body.sizeY()*.5,z=body.sizeZ()*.5;
        for(int axis=0;axis<3;axis++)for(int i=-1;i<=1;i+=2)for(int j=-1;j<=1;j+=2) {
            if(axis==0)line(transform,-x,i*y,j*z,x,i*y,j*z,.9f,.65f,.3f,1);
            if(axis==1)line(transform,i*x,-y,j*z,i*x,y,j*z,.9f,.65f,.3f,1);
            if(axis==2)line(transform,i*x,j*y,-z,i*x,j*y,z,.9f,.65f,.3f,1);
        }
    }
    private static void line(Matrix4f matrix,double x1,double y1,double z1,double x2,double y2,double z2,float r,float g,float b,float a) {
        LINES.vertex(matrix,(float)x1,(float)y1,(float)z1).color(r,g,b,a).endVertex();
        LINES.vertex(matrix,(float)x2,(float)y2,(float)z2).color(r,g,b,a).endVertex();
    }
    private int[] project(Matrix4f combined,Vector3d relative) {
        Vector4f p=new Vector4f((float)relative.x,(float)relative.y,(float)relative.z,1).mul(combined);
        if(p.w<=0||Math.abs(p.x)>p.w||Math.abs(p.y)>p.w||Math.abs(p.z)>p.w)return null;
        return new int[]{8+(int)((p.x/p.w*.5+.5)*(sceneWidth()-8)),sceneTop()+(int)((.5-p.y/p.w*.5)*(sceneBottom()-sceneTop()))};
    }
    private void timelineSeek(double x) { seek((x-12)/Math.max(1,width-24)*clip.durationMillis()); }
    @Override public boolean mouseClicked(double x,double y,int button) {
        if(button==0&&y>=height-57&&y<=height-39) { timelineDrag=true;timelineSeek(x);return true; }
        if(button==0&&x>=sceneWidth()+8&&y>=57&&y<57+slots()*18) {
            select(page*slots()+(int)((y-57)/18));return true;
        }
        if(insideScene(x,y)) {
            if(button==0) for(ReplayScreenMarker marker:markers) if(Math.hypot(x-marker.x(),y-marker.y())<8) { startChase(marker.id());return true; }
            if(button==0||button==1) { cycleTarget(button==0?-1:1);return true; }
            if(button==2) { orbitDrag=true;if(!chase.active())view=ObserverView.ORBIT;return true; }
        }
        return super.mouseClicked(x,y,button);
    }
    @Override public boolean mouseDragged(double x,double y,int button,double dx,double dy) {
        if(timelineDrag&&button==0) { timelineSeek(x);return true; }
        if(orbitDrag&&button==2&&chase.active()) { chase.rig().look(dx*.45,dy*.35,System.nanoTime());return true; }
        if(orbitDrag&&button==2) { orbit=ObserverRig.wrapDegrees(orbit+dx*.45);elevation=Math.max(-ObserverCameraMath.MAX_PITCH,Math.min(ObserverCameraMath.MAX_PITCH,elevation+dy*.35));return true; }
        return super.mouseDragged(x,y,button,dx,dy);
    }
    @Override public boolean mouseReleased(double x,double y,int button) {
        if(button==0)timelineDrag=false;
        if(button==2)orbitDrag=false;
        return super.mouseReleased(x,y,button);
    }
    @Override public boolean mouseScrolled(double x,double y,double delta) {
        if(insideScene(x,y)) {
            if(hasControlDown()) fov=Math.max(ObserverRig.MIN_FOV_DEGREES,Math.min(ObserverRig.MAX_FOV_DEGREES,fov-delta*3));
            else if(chase.active()&&!tactical)chase.rig().zoom(delta);
            else if(tactical)tacticalRadius=Math.max(20,Math.min(32768,(Double.isFinite(tacticalRadius)?tacticalRadius:180)*Math.pow(.88,delta)));
            else distanceScale=Math.max(ObserverRig.MIN_DISTANCE_SCALE,Math.min(ObserverRig.MAX_DISTANCE_SCALE,distanceScale*Math.pow(.88,delta)));
            return true;
        }
        return super.mouseScrolled(x,y,delta);
    }
    @Override public boolean keyPressed(int key,int scan,int modifiers) {
        if(key>=GLFW.GLFW_KEY_1&&key<=GLFW.GLFW_KEY_9) {
            choosePreset(key-GLFW.GLFW_KEY_1);
            return true;
        }
        if(key==GLFW.GLFW_KEY_V) { startChase(ReplayChase.newest(clip,clip.floorFrame((long)time)));return true; }
        if(key==GLFW.GLFW_KEY_TAB) { startChase(ReplayChase.next(clip,clip.floorFrame((long)time),chase.id()));return true; }
        if(key==GLFW.GLFW_KEY_BACKSPACE&&chase.active()) { endChase();return true; }
        if(key==GLFW.GLFW_KEY_SPACE) { togglePlay();return true; }
        if(key==GLFW.GLFW_KEY_0) { chase.rig().resetView();distanceScale=1;tacticalRadius=Double.NaN;fov=ObserverRig.DEFAULT_FOV_DEGREES;orbit=0;elevation=35;return true; }
        if(key==GLFW.GLFW_KEY_M) {cycleMeasure();return true;}
        if(key==GLFW.GLFW_KEY_LEFT) { seek(time-5000);return true; }
        if(key==GLFW.GLFW_KEY_RIGHT) { seek(time+5000);return true; }
        if(key==GLFW.GLFW_KEY_LEFT_BRACKET) { page=Math.max(0,page-1);return true; }
        if(key==GLFW.GLFW_KEY_RIGHT_BRACKET) { if((page+1)*slots()<clip.bodies().size())page++;return true; }
        return super.keyPressed(key,scan,modifiers);
    }
    private static String clock(double ms) { long seconds=(long)(ms/1000);return String.format(java.util.Locale.ROOT,"%02d:%02d.%01d",seconds/60,seconds%60,(long)ms%1000/100); }
    @Override public void removed() { meshes.close();if(mapLayer!=null){mapLayer.close();mapLayer=null;}super.removed(); }
    @Override public void onClose() { minecraft.setScreen(parent); }
    @Override public boolean isPauseScreen() { return true; }
}
