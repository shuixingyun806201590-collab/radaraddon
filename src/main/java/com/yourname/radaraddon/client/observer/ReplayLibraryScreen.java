package com.yourname.radaraddon.client.observer;

import com.yourname.radaraddon.client.observer.replay.ReplayIO;
import com.yourname.radaraddon.client.observer.replay.ReplayRecorder;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.nio.file.Path;
import java.util.List;

/** Read-only local recording browser. Disk I/O always runs on ReplayIO's bounded worker. */
public final class ReplayLibraryScreen extends Screen {
    private final Screen parent;
    private List<Path> files = List.of();
    private String status = "正在读取录像目录…";
    private boolean busy = true;
    private int page;
    private long request;

    public ReplayLibraryScreen(Screen parent) { super(Component.literal("战场录像库")); this.parent = parent; }

    @Override protected void init() {
        addRenderableWidget(Button.builder(Component.literal("返回"), button -> onClose()).bounds(12,12,54,20).build());
        addRenderableWidget(Button.builder(Component.literal("刷新"), button -> refresh()).bounds(width-66,12,54,20).build());
        addRenderableWidget(Button.builder(Component.literal("上一页"), button -> { page=Math.max(0,page-1); rebuildWidgets(); }).bounds(12,height-32,68,20).build());
        addRenderableWidget(Button.builder(Component.literal("下一页"), button -> { if((page+1)*rows()<files.size()) page++; rebuildWidgets(); }).bounds(86,height-32,68,20).build());
        if(ReplayRecorder.hasFailedSave()) addRenderableWidget(Button.builder(Component.literal("重试未保存录像"),button->{
            busy=true;status="正在重新保存…";rebuildWidgets();
            ReplayRecorder.retrySave().whenComplete((path,failure)->minecraft.execute(()->{
                if(minecraft.screen!=this)return;
                busy=false;status=ReplayRecorder.status();refresh();
            }));
        }).bounds(166,height-32,118,20).build());
        for(int i=0;i<rows();i++) {
            int index=page*rows()+i;
            if(index>=files.size()) break;
            Path path=files.get(index);
            Button button=Button.builder(Component.literal(font.plainSubstrByWidth(path.getFileName().toString(),width-58)), b->open(path))
                    .bounds(16,72+i*24,width-32,21).build();
            button.active=!busy; addRenderableWidget(button);
        }
        if(request==0) refresh();
    }
    private int rows() { return Math.max(1,(height-135)/24); }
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
        g.fill(0,0,width,height,0xff09121e);
        g.drawCenteredString(font,title,width/2,17,0xffe6f0fa);
        g.drawString(font,font.plainSubstrByWidth(status,width-24),12,44,busy?0xff79d4e6:0xffb3c4d5,false);
        String footer=ReplayRecorder.hasFailedSave()?ReplayRecorder.status():"载具战斗场景回放 · 本地文件 · 不恢复存档或实体";
        g.drawString(font,font.plainSubstrByWidth(footer,width-24),12,height-52,ReplayRecorder.hasFailedSave()?0xffffb677:0xff91a8bd,false);
        g.drawString(font,(page+1)+" / "+Math.max(1,(files.size()+rows()-1)/rows()),width-80,height-25,0xffb3c4d5,false);
        super.render(g,mx,my,partial);
    }
    @Override public void onClose() { request++; minecraft.setScreen(parent); }
    @Override public boolean isPauseScreen() { return true; }
}
