package com.yourname.radaraddon.client.observer;

import com.yourname.radaraddon.client.WorldRenderState;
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
import com.yourname.radaraddon.observer.ReplayCombatEvent;
import net.minecraft.world.phys.Vec3;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import com.yourname.radaraddon.client.screen.EcsUi;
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
    private final ReplayBattleTimeline battle;
    private int[] combatPixel;
    private final ReplaySky sky=new ReplaySky();
    private ReplaySkyStyle skyStyle=ReplaySkyStyle.DAY;
    private Button skyButton;
    private ReplayMapLayer mapLayer;
    private Button mapButton;
    private boolean mapShown, tacticalZoomed;
    private final Map<Long,ReplayBody> bodies=new LinkedHashMap<>();
    private final List<ReplayScreenMarker> markers=new ArrayList<>();
    private final Map<Long,int[]> labels=new LinkedHashMap<>();
    private final ReplayShipLabels labelRange=new ReplayShipLabels();
    private final ReplayPairView pairView=new ReplayPairView();
    private Long hovered, neighbour;
    private boolean pairEnabled;
    private final ReplayPoseSampler sampler=new ReplayPoseSampler();
    private Map<Long,ReplayPoseSample> samples=Map.of();
    private Button labelButton;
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
    private final ReplayFreeCamera freeCamera=new ReplayFreeCamera();
    private final java.util.Set<Integer> heldKeys=new java.util.HashSet<>();
    private ObserverPose lastWorldCamera;
    private double lastCameraRange=180;
    private boolean showLabels=true;
    private Button freeButton;
    private int chaseState=ReplayChase.NONE;
    private ReplayScreenPose lastSelected;
    private String renderFailure="", renderNotice="";
    private Button playButton;
    /** OBS-05: the scene fills the window (Z / button; Esc leaves it first); decoys drawn (their own toggle). */
    private boolean fullscreen, showDecoys=true;

    public ReplayScreen(Screen parent,ReplayClip clip) {
        super(Component.literal("战场录像回放")); this.parent=parent; this.clip=clip;
        battle=new ReplayBattleTimeline(clip.events());
        for(ReplayBody body:clip.bodies()) bodies.put(body.id(),body);
        if(!clip.bodies().isEmpty()) selected=clip.bodies().get(0).id();
    }
    @Override protected void init() {
        clearInput();
        lastNanos=System.nanoTime();
        if(mapLayer==null)mapLayer=new ReplayMapLayer(minecraft.gameDirectory.toPath(),clip);
        page=Math.max(0,Math.min(page,(clip.bodies().size()-1)/slots()));
        if(fullscreen) {
            mapButton=null;
            // OBS-05 full-window scene: only the way out; everything else stays on keys (space, ← →, 1–9, F, H, wheel)
            addRenderableWidget(Button.builder(Component.literal("退出全屏 Z"),b->toggleFullscreen()).bounds(width-84,4,80,16).build(ReplayKey::new));
            return;
        }
        int toolWidth=toolbarWidth(),toolStep=toolWidth+4;
        addRenderableWidget(Button.builder(Component.literal("返回录像库"),b->onClose()).bounds(10,10,86,20).build(ReplayKey::new));
        addRenderableWidget(Button.builder(Component.literal(tactical?"战术视图":"模型视图"),b->{tactical=!tactical;if(tactical)meshes.close();b.setMessage(Component.literal(tactical?"战术视图":"模型视图"));})
                .bounds(10,36,toolWidth,18).build(ReplayKey::new));
        mapButton=addRenderableWidget(Button.builder(Component.literal(mapLayer.label()),b->mapLayer.toggle())
                .tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal("显示或隐藏录像所属世界的 GPS 地图")))
                .bounds(10+toolStep,36,toolWidth,18).build(b->new ReplayKey(b,mapLayer::enabled)));
        mapButton.active=mapLayer.canToggle();
        addRenderableWidget(Button.builder(Component.literal(trailSeconds==0?"航迹 关":"航迹 "+trailSeconds+"s"),b->{trailSeconds=trailSeconds==30?60:trailSeconds==60?120:trailSeconds==120?0:30;b.setMessage(Component.literal(trailSeconds==0?"航迹 关":"航迹 "+trailSeconds+"s"));})
                .bounds(10+toolStep*2,36,toolWidth,18).build(b->new ReplayKey(b,()->trailSeconds!=0)));
        addRenderableWidget(Button.builder(Component.literal(showShots?"弹药 开":"弹药 关"),b->{showShots=!showShots;b.setMessage(Component.literal(showShots?"弹药 开":"弹药 关"));})
                .bounds(10+toolStep*3,36,toolWidth,18).build(b->new ReplayKey(b,()->showShots)));
        addRenderableWidget(Button.builder(Component.literal(showDecoys?"干扰 开":"干扰 关"),b->{showDecoys=!showDecoys;b.setMessage(Component.literal(showDecoys?"干扰 开":"干扰 关"));})
                .bounds(10+toolStep*4,36,toolWidth,18).build(b->new ReplayKey(b,()->showDecoys)));
        addRenderableWidget(Button.builder(Component.literal("全屏 Z"),b->toggleFullscreen()).bounds(10+toolStep*5,36,toolWidth,18).build(ReplayKey::new));
        skyButton=addRenderableWidget(Button.builder(Component.literal(skyStyle.label()),b->cycleSky())
                .tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal("K 切换晴天 / 黄昏 / 夜景 / 关闭。展示天空，非战时天气。")))
                .bounds(10+toolStep*6,36,toolWidth,18).build(ReplayKey::new));
        playButton=addRenderableWidget(Button.builder(Component.literal(playing?"暂停":"播放"),b->togglePlay()).bounds(12,height-29,48,20).build(ReplayKey::new));
        addRenderableWidget(Button.builder(Component.literal("−5秒"),b->seek(time-5000)).bounds(66,height-29,45,20).build(ReplayKey::new));
        addRenderableWidget(Button.builder(Component.literal("+5秒"),b->seek(time+5000)).bounds(116,height-29,45,20).build(ReplayKey::new));
        for(int i=0;i<SPEEDS.length;i++) {
            final int speed=i;
            int speedWidth=Math.max(23,Math.min(39,(width-185)/5));
            addRenderableWidget(Button.builder(Component.literal(SPEEDS[i]+"×"),b->{speedIndex=speed;lastNanos=System.nanoTime();})
                    .bounds(173+i*speedWidth,height-29,speedWidth-2,20).build(b->new ReplayKey(b,()->speedIndex==speed)));
        }
        int buttonWidth=Math.max(16,(sceneWidth()-16)/10);
        for(int i=0;i<9;i++) {
            final int preset=i;
            addRenderableWidget(Button.builder(Component.literal((i+1)+(buttonWidth>=32?" "+VIEW_SHORT[i]:"")),b->choosePreset(preset))
                    .bounds(12+i*buttonWidth,height-79,buttonWidth-2,18).build(b->new ReplayKey(b,()->!pairEnabled&&!freeCamera.active()&&view.ordinal()==preset)));
        }
        addRenderableWidget(Button.builder(Component.literal(buttonWidth>=32?"J 对望":"J"),b->togglePair())
                .tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal("从本机看向最近的另一艘载具")))
                .bounds(12+9*buttonWidth,height-79,buttonWidth-2,18).build(b->new ReplayKey(b,()->pairEnabled)));
        int pageWidth=Math.min(62,(width-sceneWidth()-24)/2);
        addRenderableWidget(Button.builder(Component.literal("上一组"),b->{page=Math.max(0,page-1);}).bounds(sceneWidth()+10,height-79,pageWidth,18).build(ReplayKey::new));
        addRenderableWidget(Button.builder(Component.literal("下一组"),b->{if((page+1)*slots()<clip.bodies().size())page++;}).bounds(sceneWidth()+14+pageWidth,height-79,pageWidth,18).build(ReplayKey::new));
        labelButton=addRenderableWidget(Button.builder(Component.literal(labelRange.label()),b->cycleLabelRange())
                .bounds(sceneWidth()+10,focusY(),Math.min(140,width-sceneWidth()-20),18).build(ReplayKey::new));
        freeButton=addRenderableWidget(Button.builder(Component.literal(freeCamera.active()?"F 返回跟随":"F 自由镜头"),b->toggleFree())
                .bounds(sceneWidth()+10,freeY(),Math.min(140,width-sceneWidth()-20),18).build(ReplayKey::new));
    }
    /** Scene rectangle: left edge, right edge (sceneWidth), top, bottom; the whole window in fullscreen bar a timeline strip. */
    private int sceneLeft() { return fullscreen?0:8; }
    private int toolbarWidth() { return Math.min(84,Math.max(30,(width-36)/7)); }
    private int sceneWidth() { return fullscreen?width:Math.max(180,width-Math.min(196,Math.max(146,width/4))); }
    private int sceneTop() { return fullscreen?0:60; }
    private int sceneBottom() { return fullscreen?height-12:Math.max(100,height-86); }
    private int timelineY() { return fullscreen?height-7:height-49; }
    private void toggleFullscreen() { fullscreen=!fullscreen; clearInput(); rebuildWidgets(); }
    private void cycleSky() {
        skyStyle=skyStyle.next();
        if(skyButton!=null)skyButton.setMessage(Component.literal(skyStyle.label()));
        renderNotice=skyStyle.label()+" · 展示背景，非战时天气";
    }
    private void refreshMapControls() {
        if(mapLayer==null)return;
        mapLayer.pollSource();
        boolean shown=mapLayer.enabled();
        if(shown!=mapShown&&!tacticalZoomed)tacticalRadius=Double.NaN;
        mapShown=shown;
        if(mapButton==null)return;
        mapButton.active=mapLayer.canToggle();
        String label=mapLayer.label();
        if(!mapButton.getMessage().getString().equals(label))mapButton.setMessage(Component.literal(label));
    }
    private int focusY() { return Math.max(82,sceneBottom()-170); }
    private int freeY() { return focusY()+22; }
    private int infoY() { return freeY()+24; }
    private int slots() { return Math.max(1,Math.min(9,(sceneBottom()-240)/18)); }
    private boolean insideScene(double x,double y) { return x>=sceneLeft()&&x<sceneWidth()&&y>=sceneTop()&&y<sceneBottom(); }
    private void togglePlay() {
        if(!playing && time>=clip.durationMillis()) seek(0);
        playing=!playing; lastNanos=System.nanoTime();
        if(playButton!=null) playButton.setMessage(Component.literal(playing?"暂停":"播放"));
    }
    /** 1–8 frame the selected vehicle (ending a munition follow); 9 follows the newest munition in flight. */
    private void choosePreset(int index) {
        pairEnabled=false;pairView.reset();
        leaveFree();
        if(index==ObserverView.WEAPON.ordinal()) { startChase(ReplayChase.newest(clip,clip.floorFrame((long)time)));return; }
        if(chase.active())endChase();
        view=ObserverView.values()[index];
    }
    private void startChase(UUID id) {
        if(id==null) { renderNotice="此刻没有在飞弹药";return; }
        if(!chase.follow(clip,id)) return;
        pairEnabled=false;pairView.reset();
        leaveFree();
        if(view!=ObserverView.WEAPON)viewBeforeChase=view;
        view=ObserverView.WEAPON;chaseState=ReplayChase.FOLLOWING;renderNotice="";
    }
    private void endChase() { chase.stop();chaseState=ReplayChase.NONE;if(view==ObserverView.WEAPON)view=viewBeforeChase; }
    private void enterFree() {
        if(freeCamera.active()||lastWorldCamera==null)return;
        pairEnabled=false;pairView.reset();
        freeCamera.enter(lastWorldCamera,Math.max(8,Math.min(512,lastCameraRange*.3)));
        endChase();
        if(freeButton!=null)freeButton.setMessage(Component.literal("F 返回跟随"));
    }
    private void leaveFree() {
        freeCamera.leave();
        if(freeButton!=null)freeButton.setMessage(Component.literal("F 自由镜头"));
    }
    private void cycleLabelRange() {
        labelRange.next();
        if(labelButton!=null)labelButton.setMessage(Component.literal(labelRange.label()));
        renderNotice=labelRange.label();
    }
    private void togglePair() {
        pairEnabled=!pairEnabled;pairView.reset();neighbour=null;
        if(pairEnabled){leaveFree();endChase();}
        renderNotice=pairEnabled?"J 对望机位":"已回到原机位";
    }
    private void toggleFree() { if(freeCamera.active())leaveFree();else enterFree(); }
    private void clearInput() { heldKeys.clear();freeCamera.stopMotion();orbitDrag=false;timelineDrag=false; }
    private boolean held(int key) { return heldKeys.contains(key); }
    private static boolean moveKey(int key) { return key==GLFW.GLFW_KEY_W||key==GLFW.GLFW_KEY_S||key==GLFW.GLFW_KEY_A||key==GLFW.GLFW_KEY_D; }
    private static boolean heightKey(int key) { return key==GLFW.GLFW_KEY_LEFT_SHIFT||key==GLFW.GLFW_KEY_RIGHT_SHIFT||key==GLFW.GLFW_KEY_LEFT_CONTROL||key==GLFW.GLFW_KEY_RIGHT_CONTROL; }
    private void moveCamera(double dt) {
        long window=minecraft.getWindow().getWindow();
        if(GLFW.glfwGetWindowAttrib(window,GLFW.GLFW_FOCUSED)==GLFW.GLFW_FALSE) { clearInput();return; }
        heldKeys.removeIf(key->key>=0&&GLFW.glfwGetKey(window,key)!=GLFW.GLFW_PRESS);
        if(!freeCamera.active())return;
        if(timelineDrag||hasAltDown()) { freeCamera.stopMotion();return; }
        freeCamera.move((held(GLFW.GLFW_KEY_W)?1:0)-(held(GLFW.GLFW_KEY_S)?1:0),
                (held(GLFW.GLFW_KEY_D)?1:0)-(held(GLFW.GLFW_KEY_A)?1:0),
                (held(GLFW.GLFW_KEY_LEFT_SHIFT)||held(GLFW.GLFW_KEY_RIGHT_SHIFT)?1:0)
                        -(held(GLFW.GLFW_KEY_LEFT_CONTROL)||held(GLFW.GLFW_KEY_RIGHT_CONTROL)?1:0),dt);
    }
    private void selectBody(long id) { for(int i=0;i<clip.bodies().size();i++)if(clip.bodies().get(i).id()==id){select(i);return;} }
    private void seek(double value) { time=Math.max(0,Math.min(clip.durationMillis(),value)); lastNanos=System.nanoTime(); lastSelected=null;pairView.reset(); }
    private void select(int index) {
        if(index>=0&&index<clip.bodies().size()) { endChase();selected=clip.bodies().get(index).id(); page=index/slots(); lastSelected=null;tacticalRadius=Double.NaN;if(measure==selected)measure=0;pairView.reset(); }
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
        samples=sampler.sample(clip,time);
        for(ReplayPoseSample sample:samples.values())
            result.put(sample.id(),ReplayScreenPose.interpolate(sample.previous(),sample.next(),sample.fraction()));
        return result;
    }
    /** The vehicle's nearest recorded pose to the current frame (within RECORDED_SEARCH frames either way), for framing it where it has no sample. */
    private static final int RECORDED_SEARCH=600;
    private ReplayScreenPose recordedPose(long id) {
        int n=clip.frames().size(),at=Math.max(0,Math.min(n-1,frameIndex<0?0:frameIndex));
        for(int d=0;d<=RECORDED_SEARCH&&n>0;d++) {
            for(int side=-1;side<=1;side+=2) {
                int i=at+side*d;if(i<0||i>=n||(d==0&&side>0))continue;
                for(ReplayPose p:clip.frames().get(i).poses())if(p.id()==id)return ReplayScreenPose.interpolate(p,null,0);
            }
        }
        return null;
    }
    @Override public void render(GuiGraphics g,int mouseX,int mouseY,float partial) {
        long now=System.nanoTime();
        double dt=lastNanos==0?0:Math.max(0,(now-lastNanos)*1e-9); lastNanos=now;
        refreshMapControls();
        moveCamera(dt);
        if(playing&&!timelineDrag) {
            time=Math.min(clip.durationMillis(),time+dt*1000*SPEEDS[speedIndex]);
            if(time>=clip.durationMillis()) { playing=false; if(playButton!=null)playButton.setMessage(Component.literal("播放")); }
        }
        battle.seek((long)time);
        combatPixel=null;
        EcsUi.milFrame(g,0,0,width,height);
        g.fill(sceneLeft(),sceneTop(),sceneWidth(),sceneBottom(),EcsUi.SCOPE);
        if(!fullscreen){
            EcsUi.frame(g,sceneLeft()-1,sceneTop()-1,sceneWidth()-sceneLeft()+2,sceneBottom()-sceneTop()+2,EcsUi.PHOS_DIM);
            EcsUi.frame(g,sceneWidth()+4,sceneTop()-4,width-sceneWidth()-9,sceneBottom()-sceneTop()+6,EcsUi.PHOS_DIM);
        }
        markers.clear(); labels.clear();hovered=null;neighbour=null;
        Map<Long,ReplayScreenPose> current=poses();
        if(chase.active()) {
            chaseState=chase.update(time,playing&&!timelineDrag?SPEEDS[speedIndex]:0,dt,now);
            if(chaseState==ReplayChase.BEFORE)endChase();
            else if(chaseState==ReplayChase.RETURN) { long launcher=chase.launcher();endChase();selectBody(launcher); }
        }
        if(current.containsKey(selected)) lastSelected=current.get(selected);
        // OBS-05: after a seek to a moment the selected vehicle has no sample, frame its nearest recorded pose instead of drawing
        // nothing (the whole battle used to vanish until another vehicle was picked)
        else if(lastSelected==null) lastSelected=recordedPose(selected);
        if(minecraft.level!=null) renderFailure="请先保存并返回标题画面，再打开历史回放。";
        if(renderFailure.isEmpty()&&(lastSelected!=null||!current.isEmpty()||freeCamera.active())&&minecraft.level==null) {
            g.flush();
            try { scene(current,dt,mouseX,mouseY); }
            catch(Exception failure) {
                renderFailure="回放绘制失败；可返回录像库。";
                RadarAddonMod.LOGGER.error("[ObserverReplay] scene draw failed",failure);
            }
        }
        int tx=sceneLeft()+8,top=sceneTop()+(fullscreen?14:0),tw=sceneWidth()-sceneLeft()-20;
        if(fullscreen) g.drawString(font,(tactical?"战术态势":"载具电影")+"  "+clock(time)+" / "+clock(clip.durationMillis())+"  ·  "+SPEEDS[speedIndex]+"×"+(playing?"":"  ‖ 暂停"),tx,sceneTop()+4,EcsUi.TEXT,true);
        else {
            g.drawString(font,tactical?"战术态势回放":"载具电影回放",106,13,EcsUi.TEXT,false);
            g.drawString(font,clock(time)+" / "+clock(clip.durationMillis())+"  ·  "+SPEEDS[speedIndex]+"×",106,25,EcsUi.PHOS,false);
        }
        if(!renderFailure.isEmpty()) g.drawCenteredString(font,renderFailure,(sceneLeft()+sceneWidth())/2,top+22,EcsUi.TEXT);
        if(!current.containsKey(selected)&&!chase.active()) g.drawString(font,"当前目标在此时刻没有记录（镜头停在它最近的记录处）；可选择其他载具",tx,top+10,EcsUi.PHOS,false);
        if(chase.active()) {
            String phase=chaseState==ReplayChase.LINGER?"弹药已消失（原因未记录），停留后回发射载具"
                    :chaseState==ReplayChase.HOLD?"弹药已消失；无法判定发射载具，停在终点":"跟随弹药："+chase.track().kind();
            g.drawString(font,font.plainSubstrByWidth(phase,tw),tx,top+16,EcsUi.PHOS,false);
            g.drawString(font,font.plainSubstrByWidth("V 最新 · Tab 轮换 · 退格键或 1–8 退出 · 中键环视 · 滚轮距离",tw),tx,top+28,EcsUi.MUTED,false);
        } else if(!renderNotice.isEmpty()) g.drawString(font,renderNotice,tx,top+16,EcsUi.PHOS,false);
        if(time>=clip.durationMillis()) g.drawString(font,font.plainSubstrByWidth("录制终止："+clip.stopReason(),tw),tx,top+24,EcsUi.TEXT,false);
        if(showLabels)drawLabels(g,current);
        for(ReplayScreenMarker marker:markers) if(Math.hypot(mouseX-marker.x(),mouseY-marker.y())<8) {
            String what=ReplayDecoys.is(marker.kind())?ReplayDecoys.label(marker.kind()):marker.kind()+" · "+marker.id();
            g.drawString(font,font.plainSubstrByWidth(what,tw-4),tx,sceneBottom()-31,EcsUi.PHOS,true);
            break;
        }
        String terrain=mapLayer==null?"参考网格":mapLayer.status();
        sceneCaption(g,terrain,tx,sceneBottom()-14,tw);
        sceneCaption(g,freeCamera.active()?"自由镜头 · WASD移动 · Shift升 / Ctrl降 · 中键看方向"
                :"WASD / F 自由移动 · J 最近载具对望 · L 标签范围 · H 标签 · K天空 · Z "+(fullscreen?"退出全屏":"全屏"),tx,top+4,tw);
        drawCombatReport(g,tx,tw);
        if(!fullscreen)sidebar(g,current);
        timeline(g);
        super.render(g,mouseX,mouseY,partial);
        if(fullscreen)return;
        g.drawString(font,"录制范围 [?]",width-100,16,EcsUi.PHOS_DIM,false);
        if(mouseX>=width-108&&mouseY>=10&&mouseY<=32)
            g.renderTooltip(font,Component.literal("录制终止："+clip.stopReason()+"\n"+clip.scopeNote()),mouseX,mouseY);
        else if(mouseX>sceneWidth()&&mouseY>=infoY()&&mouseY<sceneBottom())
            g.renderTooltip(font,font.split(Component.literal("F / WASD 自由移动，Shift 上升，Ctrl 下降，中键转向。滚轮调距离，Ctrl+滚轮变焦。1–9 选机位，左右键换载具，J 对望最近载具，0 复位。L 循环本机标签半径和仅悬停，H 隐藏标签。Z 全屏，空格暂停，K 切天空。"),Math.min(250,width-24)),mouseX,mouseY);
    }
    private void sidebar(GuiGraphics g,Map<Long,ReplayScreenPose> current) {
        int x=sceneWidth()+10,w=width-x-8;
        if(sceneWidth()>=358)g.drawString(font,"载具  "+(page+1)+"/"+Math.max(1,(clip.bodies().size()+slots()-1)/slots()),x,29,EcsUi.PHOS,false);
        for(int row=0;row<slots();row++) {
            int index=page*slots()+row;if(index>=clip.bodies().size())break;
            ReplayBody body=clip.bodies().get(index);int y=60+row*18;
            if(body.id()==selected)g.fill(x-3,y-3,width-8,y+15,EcsUi.alpha(EcsUi.PHOS,72));
            g.drawString(font,font.plainSubstrByWidth(body.name(),w),x,y,
                    current.containsKey(body.id())?EcsUi.TEXT:EcsUi.MUTED,false);
        }
        ReplayBody body=bodies.get(selected);
        int y=infoY();
        String cameraName=pairEnabled?(neighbour==null?"对望 · 暂无邻机":"对望 · "+bodies.get(neighbour).name()):"机位 "+(view.ordinal()+1)+"："+VIEW_NAMES[view.ordinal()];
        side(g,x,y,w,freeCamera.active()?String.format(java.util.Locale.ROOT,"自由移动 · %.0fm/s",freeCamera.speed()):cameraName,EcsUi.PHOS);
        side(g,x,y+12,w,freeCamera.active()?"WASD 平移 · 中键转向":"左键选择 · J 对望",EcsUi.MUTED);
        side(g,x,y+24,w,freeCamera.active()?"Shift 上升 · Ctrl 下降":"WASD 或 F 开始自由移动",EcsUi.MUTED);
        side(g,x,y+36,w,freeCamera.active()?"滚轮速度 · Alt滚轮变焦":"滚轮距离 · Ctrl滚轮变焦",EcsUi.MUTED);
        side(g,x,y+48,w,"1–9 机位 · 0复位 · H标签",EcsUi.MUTED);
        if(body!=null&&!tactical) {
            String note=meshes.note(body.id());
            if(!body.appearanceComplete()) note="外观未完整："+body.appearanceNote();
            side(g,x,y+60,w,note,EcsUi.TEXT);
        } else side(g,x,y+60,w,"颜色仅区分对象 · 高度=Y",EcsUi.MUTED);
        side(g,x,y+72,w,"弹药短尾迹 · 自动淡出",EcsUi.MUTED);
        ReplayBody other=bodies.get(measure);
        side(g,x,y+84,w,"M 测距："+(other==null?"关闭":other.name()),EcsUi.TEXT);
        ReplayScreenPose a=current.get(selected),b=current.get(measure);
        if(a!=null&&b!=null)side(g,x,y+96,w,String.format(java.util.Locale.ROOT,"距离 %.0fm · 高差 %+.0fm",a.position().distance(b.position()),b.position().y-a.position().y),EcsUi.TEXT);
        side(g,x,y+108,w,trails.capped()?"航迹达到显示预算":"空格暂停 · ← → 跳转5秒",EcsUi.MUTED);
    }
    private void side(GuiGraphics g,int x,int y,int w,String text,int color) {
        if(y+9<sceneBottom())g.drawString(font,font.plainSubstrByWidth(text,Math.max(1,w)),x,y,color,false);
    }

    private void drawLabels(GuiGraphics g,Map<Long,ReplayScreenPose> current) {
        List<Long> order=labelRange.visible(labels,current,selected,hovered);
        List<int[]> occupied=new ArrayList<>();
        for(long id:order) {
            if(occupied.size()>=24)break;
            ReplayBody body=bodies.get(id);ReplayScreenPose pose=current.get(id);if(body==null||pose==null)continue;
            int[] p=labels.get(id);String title=font.plainSubstrByWidth(body.name(),120);
            ReplayPoseSample sample=samples.get(id);
            double speed=sample==null?Double.NaN:sample.speed();
            String info=String.format(java.util.Locale.ROOT,"v %s · Y %.0f",Double.isFinite(speed)?String.format(java.util.Locale.ROOT,"%.0fm/s",speed):"未知",pose.position().y);
            int w=Math.max(font.width(title),font.width(info))+8,h=tactical?25:13;
            for(int attempt=0;attempt<3;attempt++) {
                int x=attempt==2?p[0]-w-8:p[0]+8,y=p[1]+(attempt==1?14:-14);
                if(labelRange.hoverOnly()){x=Math.max(sceneLeft()+4,Math.min(sceneWidth()-5-w,x));y=Math.max(sceneTop()+28,Math.min(sceneBottom()-30-h,y));}
                if(x<sceneLeft()+4||x+w>sceneWidth()-5||y<sceneTop()+28||y+h>sceneBottom()-30)continue;
                boolean blocked=false;for(int[] box:occupied)if(x<box[0]+box[2]&&x+w>box[0]&&y<box[1]+box[3]&&y+h>box[1]){blocked=true;break;}
                if(blocked)continue;
                int color=id==selected?EcsUi.PHOS:EcsUi.TEXT;
                g.fill(x,y,x+w,y+h,EcsUi.alpha(EcsUi.BG,204));g.fill(x,y,x+2,y+h,color);
                g.drawString(font,title,x+5,y+3,color,false);if(tactical)g.drawString(font,info,x+5,y+14,EcsUi.TEXT,false);
                occupied.add(new int[]{x,y,w,h});break;
            }
        }
    }
    private void timeline(GuiGraphics g) {
        int left=12,right=width-12,y=timelineY();
        g.fill(left,y-2,right,y+5,EcsUi.PANEL);
        double progress=clip.durationMillis()==0?0:time/clip.durationMillis();
        int at=left+(int)((right-left)*progress);
        g.fill(left,y-2,at,y+5,EcsUi.PHOS_DIM);
        byte[] marks=battle.marks(right-left+1,clip.durationMillis());
        for(int i=0;i<marks.length;i++)if(marks[i]!=0){
            boolean loss=marks[i]==ReplayCombatEvent.DESTROYED;
            g.fill(left+i,y-(loss?6:4),left+i+1,y+1,loss?EcsUi.PHOS:EcsUi.TEXT);
        }
        g.fill(at-2,y-5,at+2,y+8,EcsUi.PHOS);
    }
    private void sceneCaption(GuiGraphics g,String value,int x,int y,int width){
        String text=font.plainSubstrByWidth(value,width);
        g.fill(x-2,y-2,x+font.width(text)+2,y+10,0xbf031008);
        g.drawString(font,text,x,y,EcsUi.TEXT,false);
    }
    private void drawCombatReport(GuiGraphics g,int tx,int maxWidth){
        ReplayCombatEvent event=battle.headline();
        if(event==null)return;
        boolean loss=event.kind()==ReplayCombatEvent.DESTROYED;
        if(combatPixel!=null){
            int x=combatPixel[0],y=combatPixel[1];
            int r=loss?13:8;
            if(x-r>=sceneLeft()&&x+r<sceneWidth()&&y-r>=sceneTop()&&y+r<sceneBottom()){
                com.yourname.radaraddon.client.screen.RadarGuiTheme.drawCornerBrackets(g,x-r,y-r,r*2,r*2,EcsUi.PHOS,4);
            }
        }
        ReplayBody target=bodies.get(event.targetShip());
        String name=target==null?"载具 "+event.targetShip():target.name();
        String line=font.plainSubstrByWidth((loss?"目标已摧毁":"弹药命中")+"  "+name+"  "+clock(event.timeMillis()),maxWidth-8);
        int y=sceneBottom()-40,w=font.width(line)+8;
        g.fill(tx,y,tx+w,y+14,EcsUi.BG);
        g.fill(tx,y,tx+2,y+14,EcsUi.PHOS);
        g.drawString(font,line,tx+5,y+3,EcsUi.TEXT,false);
    }
    private void scene(Map<Long,ReplayScreenPose> current,double dt,int mouseX,int mouseY) {
        ReplayBody focus=bodies.get(selected); if(focus==null)return;
        ReplayScreenPose cameraFocus=lastSelected;
        if(cameraFocus==null)cameraFocus=current.get(selected);
        if(cameraFocus==null&&!current.isEmpty())cameraFocus=current.values().iterator().next();
        if(cameraFocus==null) {
            ObserverPose fp=freeCamera.pose();
            cameraFocus=new ReplayScreenPose(selected,new Vector3d(fp.x(),fp.y(),fp.z()),new Matrix3f());
        }
        List<ReplayBody> wanted=new ArrayList<>();
        neighbour=pairEnabled?pairView.nearest(current,bodies,selected):null;
        if(!tactical){
            Vector3d eye=cameraFocus.position();
            if(freeCamera.active()){
                ObserverPose fp=freeCamera.pose();eye=new Vector3d(fp.x(),fp.y(),fp.z());
            }else{
                wanted.add(focus);
                if(neighbour!=null)wanted.add(bodies.get(neighbour));
            }
            Vector3d reference=eye;
            List<ReplayScreenPose> nearby=new ArrayList<>(current.values());
            nearby.sort(java.util.Comparator.comparingDouble((ReplayScreenPose p)->p.position().distanceSquared(reference)).thenComparingLong(ReplayScreenPose::id));
            for(ReplayScreenPose p:nearby){
                if(wanted.size()>=ReplayMeshes.BODY_BUDGET)break;
                if(!freeCamera.active()&&(p.id()==selected||neighbour!=null&&p.id()==neighbour))continue;
                wanted.add(bodies.get(p.id()));
            }
            meshes.retainWanted(wanted);
            for(ReplayBody body:wanted) if(body!=null&&!meshes.ready(body.id())) { meshes.advance(body); break; }}
        Vector3d origin=cameraFocus.position();
        Vec3 chaseCamera=chase.active()?chase.camera():null,chaseLook=chase.active()?chase.lookAt():null;
        if(chaseCamera!=null&&chaseLook!=null)origin=new Vector3d(chaseLook.x,chaseLook.y,chaseLook.z);
        Direction facing=Direction.from3DDataValue(focus.facing());
        Vector3f forward=cameraFocus.axes().transform(new Vector3f(facing.getStepX(),facing.getStepY(),facing.getStepZ()));
        Vector3f up=cameraFocus.axes().transform(new Vector3f(0,1,0));
        double sx=cameraFocus.axes().getColumn(0,new Vector3f()).length();
        double sy=cameraFocus.axes().getColumn(1,new Vector3f()).length();
        double sz=cameraFocus.axes().getColumn(2,new Vector3f()).length();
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
            Vector3f local=new Matrix3f(cameraFocus.axes()).invert().transform(new Vector3f((float)camera.x(),(float)camera.y(),(float)camera.z()));
            double exterior=ObserverCameraMath.exteriorScale(local.x,local.y,local.z,
                    focus.sizeX()*.5+ObserverRig.MIN_HULL_CLEARANCE/sx,
                    focus.sizeY()*.5+ObserverRig.MIN_HULL_CLEARANCE/sy,
                    focus.sizeZ()*.5+ObserverRig.MIN_HULL_CLEARANCE/sz,0);
            if(Double.isFinite(exterior)&&exterior>1)
                camera=new ObserverPose(camera.x()*exterior,camera.y()*exterior,camera.z()*exterior,0,0,0,0);
        }
        double pairFar=0;
        if(neighbour!=null){
            ReplayScreenPose partner=current.get(neighbour);
            Vector3d delta=new Vector3d(partner.position()).sub(origin);
            double otherRadius=ReplayPairView.radius(partner,bodies.get(neighbour));
            camera=pairView.camera(delta,ReplayPairView.radius(cameraFocus,focus),otherRadius,fov,
                    (sceneWidth()-sceneLeft())/(double)(sceneBottom()-sceneTop()),distanceScale);
            pairFar=1.6*(delta.length()+otherRadius+Math.hypot(Math.hypot(camera.x(),camera.y()),camera.z()));
        }else if(tactical&&!chase.active()&&!freeCamera.active()) {
            if(!Double.isFinite(tacticalRadius)) {
                tacticalZoomed=false;
                tacticalRadius=mapLayer!=null&&mapLayer.enabled()?Math.max(180,Math.abs(origin.y-64)*1.8):180;
                tacticalRadius=Math.max(tacticalRadius,ReplayPairView.radius(cameraFocus,focus)*2.6);
                tacticalRadius=Math.min(32768,tacticalRadius);
            }
            // OBS-05: presets 1–7 sit relative to the selected vehicle's heading (ReplayTacticalView); 8 keeps its free world orbit
            double heading,pitch;
            if(view==ObserverView.ORBIT) { heading=Math.toRadians(orbit);pitch=Math.toRadians(Math.max(-85,Math.min(85,elevation))); }
            else { heading=ReplayTacticalView.heading(ReplayTacticalView.direction(view,forward.x,forward.z));pitch=Math.toRadians(ReplayTacticalView.pitch(view)); }
            double horizontal=tacticalRadius*Math.cos(pitch);
            camera=new ObserverPose(Math.sin(heading)*horizontal,tacticalRadius*Math.sin(pitch),-Math.cos(heading)*horizontal,0,0,0,0);
        }
        if(freeCamera.active()) {
            ObserverPose fp=freeCamera.pose();
            origin=new Vector3d(fp.x(),fp.y(),fp.z());
            camera=new ObserverPose(0,0,0,fp.lookX()-fp.x(),fp.lookY()-fp.y(),fp.lookZ()-fp.z(),0);
        }
        double cameraRange=freeCamera.active()?Math.max(60,Math.abs(origin.y-64)*1.8):Math.hypot(Math.hypot(camera.x(),camera.y()),camera.z());
        lastCameraRange=cameraRange;
        lastWorldCamera=new ObserverPose(origin.x+camera.x(),origin.y+camera.y(),origin.z+camera.z(),
                origin.x+camera.lookX(),origin.y+camera.lookY(),origin.z+camera.lookZ(),camera.rollDegrees());
        if(mapLayer!=null) {
            double mx=origin.x,mz=origin.z,range=cameraRange;
            if(freeCamera.active()) {
                double dx=camera.lookX(),dy=camera.lookY(),dz=camera.lookZ();
                range=Math.min(8192,Math.max(128,cameraRange+freeCamera.speed()*2));
                double ahead=dy<-.02?Math.max(0,(64-origin.y)/dy):range*.5;
                ahead=Math.min(range,ahead);
                mx+=dx*ahead;mz+=dz*ahead;
            }
            ReplayScreenPose partner=neighbour==null?null:current.get(neighbour);
            if(pairEnabled&&partner!=null)mapLayer.updatePair(mx,mz,partner.position().x,partner.position().z,range);
            else mapLayer.update(mx,mz,range);
        }
        Matrix4f viewing=new Matrix4f().lookAt((float)camera.x(),(float)camera.y(),(float)camera.z(),
                (float)camera.lookX(),(float)camera.lookY(),(float)camera.lookZ(),0,1,0);
        if(camera.rollDegrees()!=0)viewing.rotateLocalZ((float)Math.toRadians(-camera.rollDegrees()));
        int sw=sceneWidth()-sceneLeft(),sh=sceneBottom()-sceneTop();
        float far=(float)Math.max(pairFar,Math.max(Math.max(20000,cameraRange*4),Math.max(focus.sizeX(),Math.max(focus.sizeY(),focus.sizeZ()))*30));
        Matrix4f projection=new Matrix4f().perspective((float)Math.toRadians(fov),(float)sw/sh,tactical?(float)Math.max(.1,cameraRange/10000):.08f,far);
        Matrix4f combined=new Matrix4f(projection).mul(viewing);
        markers.clear();labels.clear();
        try(WorldRenderState ignored=new WorldRenderState()) {
            double gui=minecraft.getWindow().getGuiScale();
            int px=(int)(sceneLeft()*gui),py=(int)((height-sceneBottom())*gui),pw=(int)(sw*gui),ph=(int)(sh*gui);
            RenderSystem.viewport(px,py,pw,ph);RenderSystem.enableScissor(px,py,pw,ph);
            RenderSystem.depthMask(true);RenderSystem.enableDepthTest();RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT,false);
            RenderSystem.setProjectionMatrix(projection,VertexSorting.DISTANCE_TO_ORIGIN);
            RenderSystem.setShaderColor(1,1,1,1);RenderSystem.setShaderFogStart(far*.9f);RenderSystem.setShaderFogEnd(far);
            sky.draw(skyStyle,viewing,fov,(float)sw/sh);
            if(mapLayer!=null)mapLayer.draw(viewing,projection,origin);
            for(ReplayScreenPose p:current.values()) {
                Vector3d relative=new Vector3d(p.position()).sub(origin);
                if(relative.length()>far*.8)continue;
                Matrix4f model=new Matrix4f().translation((float)relative.x,(float)relative.y,(float)relative.z()).mul(new Matrix4f(p.axes()));
                if(!tactical)meshes.draw(p.id(),new Matrix4f(viewing).mul(model),projection);
                int[] pixel=project(combined,relative);
                if(pixel!=null)labels.put(p.id(),pixel);
            }
            if(showLabels&&labelRange.hoverOnly()&&insideScene(mouseX,mouseY)){
                float ndcX=2f*(mouseX-sceneLeft())/sw-1,ndcY=1-2f*(mouseY-sceneTop())/sh;
                hovered=ReplayShipLabels.hovered(labels,current,bodies,combined,origin,mouseX,mouseY,ndcX,ndcY,far*.8);
                if(hovered!=null&&!labels.containsKey(hovered))labels.put(hovered,new int[]{mouseX,mouseY});
            }
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();RenderSystem.disableCull();
            LINES.begin(VertexFormat.Mode.DEBUG_LINES,DefaultVertexFormat.POSITION_COLOR);
            try {
                double step=Math.max(10,Math.ceil(Math.max(focus.sizeX(),focus.sizeZ())/50)*10);
                double gx=Math.floor(origin.x/step)*step-origin.x,gz=Math.floor(origin.z/step)*step-origin.z;
                float gy=(float)(freeCamera.active()?64-origin.y:-focus.sizeY()*.6);
                for(int i=-10;i<=10&&(mapLayer==null||!mapLayer.enabled());i++) {
                    line(viewing,gx+i*step,gy,gz-10*step,gx+i*step,gy,gz+10*step,.25f,.36f,.43f,.45f);
                    line(viewing,gx-10*step,gy,gz+i*step,gx+10*step,gy,gz+i*step,.25f,.36f,.43f,.45f);
                }
                for(ReplayScreenPose p:current.values()) {
                    if(tactical){
                        ReplayBody body=bodies.get(p.id());
                        double range=neighbour!=null?p.position().distance(lastWorldCamera.x(),lastWorldCamera.y(),lastWorldCamera.z()):cameraRange;
                        if(body!=null)glyph(viewing,p,body,origin,Math.max(4,range*.012));
                    }
                    else if(!meshes.hasGeometry(p.id())){ReplayBody body=bodies.get(p.id());if(body!=null)box(viewing,p,body,origin);}
                }
                for(ReplayTrailSegment s:trails.update(clip,(long)time,trailSeconds)) {
                    boolean decoy=s.bodyId()==ReplayTrailWindow.DECOY;
                    if(s.projectile()&&(decoy?!showDecoys:!showShots))continue;
                    float opacity=ReplayTrailFade.alpha(s,time,trailSeconds);if(opacity<=0)continue;
                    int c=s.color();
                    line(viewing,s.from().x()-origin.x,s.from().y()-origin.y,s.from().z()-origin.z,s.to().x()-origin.x,s.to().y()-origin.y,s.to().z()-origin.z,
                            ((c>>16)&255)/255f,((c>>8)&255)/255f,(c&255)/255f,opacity);
                }
                ReplayScreenPose measured=current.get(measure);
                if(measured!=null&&current.containsKey(selected)){Vector3d start=new Vector3d(current.get(selected).position()).sub(origin),end=new Vector3d(measured.position()).sub(origin);line(viewing,start.x,start.y,start.z,end.x,end.y,end.z,.45f,1,.65f,1);}
                if(showShots||showDecoys)projectiles(viewing,combined,origin);
                ReplayBattleOverlay.draw(LINES,viewing,origin,current,battle,(long)time,cameraRange);
                ReplayCombatEvent cue=battle.headline();
                if(cue!=null)combatPixel=project(combined,new Vector3d(cue.x(),cue.y(),cue.z()).sub(origin));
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
            boolean decoy=ReplayDecoys.is(p.kind());
            if(decoy?!showDecoys:!showShots)continue;
            int[] pixel=project(combined,at);if(pixel==null)continue;
            markers.add(new ReplayScreenMarker(p.id(),p.kind(),pixel[0],pixel[1]));
            double radius=Math.max(.12,at.length()*.0012);
            if(decoy) {
                // OBS-05 decoys: a flare is a small bright diamond, chaff a grey six-point star, a combined round a peach diamond
                int c=ReplayDecoys.color(p.kind());float r=((c>>16)&255)/255f,gr=((c>>8)&255)/255f,bl=(c&255)/255f,d=(float)(radius*.8);
                if(ReplayDecoys.chaff(p.kind())) {
                    line(viewing,at.x-d,at.y,at.z,at.x+d,at.y,at.z,r,gr,bl,.9f);line(viewing,at.x,at.y-d,at.z,at.x,at.y+d,at.z,r,gr,bl,.9f);line(viewing,at.x,at.y,at.z-d,at.x,at.y,at.z+d,r,gr,bl,.9f);
                } else {
                    line(viewing,at.x-d,at.y,at.z,at.x,at.y+d,at.z,r,gr,bl,1);line(viewing,at.x,at.y+d,at.z,at.x+d,at.y,at.z,r,gr,bl,1);
                    line(viewing,at.x+d,at.y,at.z,at.x,at.y-d,at.z,r,gr,bl,1);line(viewing,at.x,at.y-d,at.z,at.x-d,at.y,at.z,r,gr,bl,1);
                }
                continue;
            }
            float green=.55f+(p.id().hashCode()&255)/1024f;
            line(viewing,at.x-radius,at.y,at.z,at.x+radius,at.y,at.z,1,green,.25f,1);
            line(viewing,at.x,at.y-radius,at.z,at.x,at.y+radius,at.z,1,green,.25f,1);
        }
    }
    /** Followed munition head; its fading trail is drawn once through the shared recorded-time window. */
    private void chaseMarker(Matrix4f viewing,Vector3d origin,double minimum) {
        ReplayMunitionTrack track=chase.track();if(track==null)return;
        float opacity=ReplayTrailFade.headAlpha(time,track.endTime());if(opacity<=0)return;
        ReplayVec3 at=track.position(time),heading=track.velocity(time);
        Vector3d p=new Vector3d(at.x()-origin.x,at.y()-origin.y,at.z()-origin.z);
        double r=Math.max(minimum,Math.max(.6,p.length()*.004));
        line(viewing,p.x-r,p.y,p.z,p.x+r,p.y,p.z,.55f,.95f,1,opacity);line(viewing,p.x,p.y-r,p.z,p.x,p.y+r,p.z,.55f,.95f,1,opacity);line(viewing,p.x,p.y,p.z-r,p.x,p.y,p.z+r,.55f,.95f,1,opacity);
        double speed=Math.hypot(Math.hypot(heading.x(),heading.y()),heading.z());
        if(speed>1e-6&&time<track.endTime()) {
            double k=Math.max(1.5,r)/speed;
            line(viewing,p.x-heading.x()*k,p.y-heading.y()*k,p.z-heading.z()*k,p.x+heading.x()*k,p.y+heading.y()*k,p.z+heading.z()*k,1,1,1,opacity);
        }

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
        return new int[]{sceneLeft()+(int)((p.x/p.w*.5+.5)*(sceneWidth()-sceneLeft())),sceneTop()+(int)((.5-p.y/p.w*.5)*(sceneBottom()-sceneTop()))};
    }
    private void timelineSeek(double x) { seek((x-12)/Math.max(1,width-24)*clip.durationMillis()); }
    @Override public boolean mouseClicked(double x,double y,int button) {
        if(button==0&&y>=timelineY()-8&&y<=timelineY()+10&&!(fullscreen&&y<sceneBottom()-2)) { timelineDrag=true;timelineSeek(x);return true; }
        if(!fullscreen&&button==0&&x>=sceneWidth()+8&&y>=57&&y<57+slots()*18) {
            int index=page*slots()+(int)((y-57)/18);
            select(index);
            return true;
        }
        if(insideScene(x,y)) {
            if(button==0) for(ReplayScreenMarker marker:markers) if(!ReplayDecoys.is(marker.kind())&&Math.hypot(x-marker.x(),y-marker.y())<8) { startChase(marker.id());return true; }
            if(button==0||button==1) { cycleTarget(button==0?-1:1);return true; }
            if(button==2) { orbitDrag=true;if(!chase.active()&&!freeCamera.active()){pairEnabled=false;pairView.reset();view=ObserverView.ORBIT;}return true; }
        }
        return super.mouseClicked(x,y,button);
    }
    @Override public boolean mouseDragged(double x,double y,int button,double dx,double dy) {
        if(timelineDrag&&button==0) { timelineSeek(x);return true; }
        if(orbitDrag&&button==2&&freeCamera.active()) { freeCamera.look(dx,dy);return true; }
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
            if(freeCamera.active()) {
                if(hasAltDown())fov=Math.max(ObserverRig.MIN_FOV_DEGREES,Math.min(ObserverRig.MAX_FOV_DEGREES,fov-delta*3));
                else freeCamera.scrollSpeed(delta);
            }
            else if(hasControlDown()) fov=Math.max(ObserverRig.MIN_FOV_DEGREES,Math.min(ObserverRig.MAX_FOV_DEGREES,fov-delta*3));
            else if(chase.active())chase.rig().zoom(delta);
            else if(pairEnabled)distanceScale=Math.max(.75,Math.min(7.75,distanceScale*Math.pow(.88,delta)));
            else if(tactical){
                tacticalRadius=Math.max(20,Math.min(32768,(Double.isFinite(tacticalRadius)?tacticalRadius:180)*Math.pow(.88,delta)));
                tacticalZoomed=true;
            }
            else distanceScale=Math.max(ObserverRig.MIN_DISTANCE_SCALE,Math.min(ObserverRig.MAX_DISTANCE_SCALE,distanceScale*Math.pow(.88,delta)));
            return true;
        }
        return super.mouseScrolled(x,y,delta);
    }
    @Override public boolean keyPressed(int key,int scan,int modifiers) {
        // Esc leaves fullscreen before the screen; the toggle clears input, so the key is held again and its repeats stay ignored
        if(key==GLFW.GLFW_KEY_ESCAPE&&fullscreen) { toggleFullscreen();heldKeys.add(key);return true; }
        if(!heldKeys.add(key))return true; // discrete actions fire once; GLFW repeats must not rescan the recording
        if(key==GLFW.GLFW_KEY_Z) { toggleFullscreen();heldKeys.add(key);return true; }
        if(moveKey(key)) { enterFree();return true; }
        if(heightKey(key)&&freeCamera.active())return true;
        if(key==GLFW.GLFW_KEY_F) { toggleFree();return true; }
        if(key==GLFW.GLFW_KEY_L) { cycleLabelRange();return true; }
        if(key==GLFW.GLFW_KEY_J) { togglePair();return true; }
        if(key==GLFW.GLFW_KEY_H) { showLabels=!showLabels;return true; }
        if(key==GLFW.GLFW_KEY_K) { cycleSky();return true; }
        if(key>=GLFW.GLFW_KEY_1&&key<=GLFW.GLFW_KEY_9) {
            choosePreset(key-GLFW.GLFW_KEY_1);
            return true;
        }
        if(key==GLFW.GLFW_KEY_V) { startChase(ReplayChase.newest(clip,clip.floorFrame((long)time)));return true; }
        if(key==GLFW.GLFW_KEY_TAB) { startChase(ReplayChase.next(clip,clip.floorFrame((long)time),chase.id()));return true; }
        if(key==GLFW.GLFW_KEY_BACKSPACE&&chase.active()) { endChase();return true; }
        if(key==GLFW.GLFW_KEY_SPACE) { togglePlay();return true; }
        if(key==GLFW.GLFW_KEY_0) { leaveFree();pairEnabled=false;pairView.reset();chase.rig().resetView();distanceScale=1;tacticalRadius=Double.NaN;fov=ObserverRig.DEFAULT_FOV_DEGREES;orbit=0;elevation=35;return true; }
        if(key==GLFW.GLFW_KEY_M) {cycleMeasure();return true;}
        if(key==GLFW.GLFW_KEY_LEFT) { seek(time-5000);return true; }
        if(key==GLFW.GLFW_KEY_RIGHT) { seek(time+5000);return true; }
        if(key==GLFW.GLFW_KEY_LEFT_BRACKET) { page=Math.max(0,page-1);return true; }
        if(key==GLFW.GLFW_KEY_RIGHT_BRACKET) { if((page+1)*slots()<clip.bodies().size())page++;return true; }
        return super.keyPressed(key,scan,modifiers);
    }
    @Override public boolean keyReleased(int key,int scan,int modifiers) { heldKeys.remove(key);return moveKey(key)||heightKey(key)||super.keyReleased(key,scan,modifiers); }
    private static String clock(double ms) { long seconds=(long)(ms/1000);return String.format(java.util.Locale.ROOT,"%02d:%02d.%01d",seconds/60,seconds%60,(long)ms%1000/100); }
    @Override public void removed() { clearInput();freeCamera.leave();meshes.close();sky.close();if(mapLayer!=null){mapLayer.close();mapLayer=null;}super.removed(); }
    @Override public void onClose() { minecraft.setScreen(parent); }
    @Override public boolean isPauseScreen() { return true; }
}
