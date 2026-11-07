package com.yourname.radaraddon.client.observer;

import com.yourname.radaraddon.client.observer.replay.ReplayIO;
import com.yourname.radaraddon.client.observer.replay.ReplayRecorder;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import com.yourname.radaraddon.client.screen.EcsUi;
import com.yourname.radaraddon.client.worldmap.WorldMapEngine;

import com.yourname.radaraddon.observer.net.ObserverArchiveEntry;
import com.yourname.radaraddon.observer.net.ObserverArchiveSegment;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Read-only local recording browser. Disk I/O always runs on ReplayIO's bounded worker.
 * OBS-07: while connected, "服务器战局" lists the server's recordings (operators; ServerReplayClient) one row per segment; a click downloads
 * that segment into the local library (srv-*.rarpl), which then opens from the title screen like any local recording.
 */
public final class ReplayLibraryScreen extends Screen {
    private final Screen parent;
    private List<Path> files = List.of();
    private String status = "正在读取录像目录…";
    private boolean busy = true;
    private int page;
    private long request;
    /** OBS-07 server mode and the listing version it was built from. */
    private boolean server;
    private long serverVersion = -1;
    private List<ObserverArchiveEntry> serverEntries = List.of();
    private final List<ObserverArchiveSegment> serverRows = new ArrayList<>();
    private final List<ObserverArchiveEntry> serverOwners = new ArrayList<>();

    public ReplayLibraryScreen(Screen parent) { super(Component.literal("战场录像库")); this.parent = parent; }

    @Override protected void init() {
        addRenderableWidget(Button.builder(Component.literal("返回"), button -> onClose()).bounds(12,12,54,20).build(ReplayKey::new));
        addRenderableWidget(Button.builder(Component.literal("刷新"), button -> { if(server) ServerReplayClient.requestList(); else refresh(); }).bounds(width-66,12,54,20).build(ReplayKey::new));
        if(minecraft.getConnection()!=null) addRenderableWidget(Button.builder(Component.literal(server?"本地录像":"服务器战局"), button -> toggleServer()).bounds(width-176,12,104,20).build(ReplayKey::new));
        if(server) { initServer(); return; }
        addRenderableWidget(Button.builder(Component.literal("上一页"), button -> { page=Math.max(0,page-1); rebuildWidgets(); }).bounds(12,height-32,68,20).build(ReplayKey::new));
        addRenderableWidget(Button.builder(Component.literal("下一页"), button -> { if((page+1)*rows()<files.size()) page++; rebuildWidgets(); }).bounds(86,height-32,68,20).build(ReplayKey::new));
        if(ReplayRecorder.hasFailedSave()) addRenderableWidget(Button.builder(Component.literal("重试未保存录像"),button->{
            busy=true;status="正在重新保存…";rebuildWidgets();
            ReplayRecorder.retrySave().whenComplete((path,failure)->minecraft.execute(()->{
                if(minecraft.screen!=this)return;
                busy=false;status=ReplayRecorder.status();refresh();
            }));
        }).bounds(166,height-32,118,20).build(ReplayKey::new));
        for(int i=0;i<rows();i++) {
            int index=page*rows()+i;
            if(index>=files.size()) break;
            Path path=files.get(index);
            boolean online=minecraft.level!=null;
            int rowWidth=width-32-(online?82:0);
            int rowY=72+i*24;
            Button button=Button.builder(Component.literal(font.plainSubstrByWidth(path.getFileName().toString(),rowWidth-12)), b->open(path))
                    .bounds(16,rowY,rowWidth,21).build(ReplayKey::new);
            if (online) {
                Button survey=Button.builder(Component.literal("补绘底图"), b->survey(path))
                        .bounds(width-94,rowY,78,21).build(ReplayKey::new);
                survey.active=!busy; addRenderableWidget(survey);
            }
            button.active=!busy; addRenderableWidget(button);
        }
        if(request==0) refresh();
    }
    private int rows() { return Math.max(1,(height-135)/24); }
    private void toggleServer() {
        server=!server; page=0;
        if(server) { ServerReplayClient.init(); ServerReplayClient.requestList(); }
        rebuildWidgets();
    }
    private void initServer() {
        addRenderableWidget(Button.builder(Component.literal("上一页"), button -> { page=Math.max(0,page-1); rebuildWidgets(); }).bounds(12,height-32,68,20).build(ReplayKey::new));
        addRenderableWidget(Button.builder(Component.literal("下一页"), button -> { if((page+1)*rows()<serverRows.size()) page++; rebuildWidgets(); }).bounds(86,height-32,68,20).build(ReplayKey::new));
        if(ServerReplayClient.downloading()) addRenderableWidget(Button.builder(Component.literal("取消下载"), button -> { ServerReplayClient.cancel(); rebuildWidgets(); }).bounds(166,height-32,90,20).build(ReplayKey::new));
        serverVersion=ServerReplayClient.version();
        if(serverEntries!=ServerReplayClient.entries()) {
            serverEntries=ServerReplayClient.entries(); serverRows.clear(); serverOwners.clear();
            for(ObserverArchiveEntry e:serverEntries) for(ObserverArchiveSegment s:e.segments()) { serverRows.add(s); serverOwners.add(e); }
            if(page*rows()>=serverRows.size()) page=0;
        }
        for(int i=0;i<rows();i++) {
            int index=page*rows()+i;
            if(index>=serverRows.size()) break;
            ObserverArchiveEntry e=serverOwners.get(index); ObserverArchiveSegment s=serverRows.get(index);
            String label=String.format(Locale.ROOT,"%s%s · %s 第%d段 · %s 起 %s · %.1f MiB",e.name(),e.finished()?"":"（录制中）",
                    s.dimension().replace("minecraft:",""),s.index()+1,clock(s.startMs()),clock(s.durationMs()),s.bytes()/1048576.0);
            Button button=Button.builder(Component.literal(font.plainSubstrByWidth(label,width-58)), b->ServerReplayClient.fetch(e,s)).bounds(16,72+i*24,width-32,21).build(ReplayKey::new);
            button.active=!ServerReplayClient.downloading(); addRenderableWidget(button);
        }
    }
    private static String clock(long ms) { long s=ms/1000; return s>=3600?String.format(Locale.ROOT,"%d:%02d:%02d",s/3600,s/60%60,s%60):String.format(Locale.ROOT,"%d:%02d",s/60,s%60); }
    @Override public void tick() { if(server && serverVersion!=ServerReplayClient.version()) rebuildWidgets(); }
    private void refresh() {
        long token=++request; busy=true; status="正在读取录像目录…";
        ReplayIO.listAsync(minecraft.gameDirectory.toPath()).whenComplete((result,failure)->minecraft.execute(()->{
            if(token!=request || minecraft.screen!=this) return;
            busy=false;
            if(failure!=null) status="读取失败："+message(failure);
            else { files=result; page=0; status=files.isEmpty()?"尚无录像：观战中 Ctrl+R 开始，再按 Ctrl+R 停止并保存。":"共 "+files.size()+" 份本地录像"; }
            rebuildWidgets();
        }));
    }
    private void survey(Path path) {
        var level=minecraft.level;
        var connection=minecraft.getConnection();
        if (busy || level==null || connection==null) return;
        long token=++request;
        busy=true; status="正在读取录像航迹…"; rebuildWidgets();
        ReplayIO.readAsync(path, ReplaySurveyPlan::from).whenComplete((plan,failure)->minecraft.execute(()->{
            if (token!=request || minecraft.screen!=this) return;
            busy=false;
            if (minecraft.level!=level || minecraft.getConnection()!=connection) status="世界已切换，请重新选择录像。";
            else if (failure!=null) status="读取失败："+message(failure);
            else {
                status=plan.unavailableReason(WorldMapEngine.replayMapKey(minecraft),level.dimension().location().toString());
                if (status.isEmpty()) {
                    boolean queued=WorldMapEngine.INSTANCE.surveyRecording(minecraft,plan.mapKey(),plan.dimension(),plan.areas());
                    status=queued?"航迹已加入补绘，可关闭界面，保持世界运行。":"GPS 尚未就绪，请稍后重试。";
                }
            }
            rebuildWidgets();
        }));
    }
    private void open(Path path) {
        if(busy) return;
        if(minecraft.level!=null) {
            status="请先保存并返回标题画面，再从“战场录像”打开；不在运行中的世界嵌套回放。";
            return;
        }
        long token=++request; busy=true; status="正在校验并读取录像…"; rebuildWidgets();
        ReplayIO.readAsync(path).whenComplete((clip,failure)->minecraft.execute(()->{
            if(token!=request || minecraft.screen!=this) return;
            busy=false;
            if(failure!=null) { status="无法打开："+message(failure); rebuildWidgets(); }
            else if(minecraft.level==null) minecraft.setScreen(new ReplayScreen(this,clip));
            else { status="请先返回标题画面。"; rebuildWidgets(); }
        }));
    }
    private static String message(Throwable failure) {
        while(failure.getCause()!=null) failure=failure.getCause();
        return failure.getMessage()==null?failure.getClass().getSimpleName():failure.getMessage();
    }
    @Override public void render(GuiGraphics g,int mx,int my,float partial) {
        EcsUi.milFrame(g,0,0,width,height);
        int titleRight=width-(minecraft.getConnection()==null?70:180);
        g.drawCenteredString(font,font.plainSubstrByWidth(title.getString(),Math.max(0,titleRight-72)),(72+titleRight)/2,17,EcsUi.PHOS);
        if(server) {
            g.drawString(font,font.plainSubstrByWidth(ServerReplayClient.status(),width-24),12,44,ServerReplayClient.downloading()?EcsUi.PHOS:EcsUi.TEXT,false);
            g.drawString(font,font.plainSubstrByWidth("选择片段下载到本地录像库，回标题画面播放",width-24),12,height-52,EcsUi.MUTED,false);
            g.drawString(font,(page+1)+" / "+Math.max(1,(serverRows.size()+rows()-1)/rows()),width-80,height-25,EcsUi.TEXT,false);
            super.render(g,mx,my,partial);
            return;
        }
        g.drawString(font,font.plainSubstrByWidth(status,width-24),12,44,busy?EcsUi.PHOS:EcsUi.TEXT,false);
        String footer=ReplayRecorder.hasFailedSave()?ReplayRecorder.status():"载具战斗场景回放 · 本地文件 · 不恢复存档或实体";
        if (!ReplayRecorder.hasFailedSave() && minecraft.level!=null) {
            String progress=WorldMapEngine.INSTANCE.surveyProgress();
            footer=progress.isEmpty()?"留在录像所属世界即可补绘，返回标题画面可播放。":progress;
        }
        g.drawString(font,font.plainSubstrByWidth(footer,width-24),12,height-52,ReplayRecorder.hasFailedSave()?EcsUi.PHOS:EcsUi.MUTED,false);
        g.drawString(font,(page+1)+" / "+Math.max(1,(files.size()+rows()-1)/rows()),width-80,height-25,EcsUi.TEXT,false);
        super.render(g,mx,my,partial);
    }
    @Override public void onClose() { request++; minecraft.setScreen(parent); }
    @Override public boolean isPauseScreen() { return minecraft==null || minecraft.level==null; }
}
