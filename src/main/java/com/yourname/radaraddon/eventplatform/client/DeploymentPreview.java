package com.yourname.radaraddon.eventplatform.client;

import com.mojang.math.Axis;
import com.yourname.radaraddon.client.ShaderPipelineCompat;
import com.yourname.radaraddon.eventplatform.EventNetwork;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.lwjgl.glfw.GLFW;

import static com.yourname.radaraddon.eventplatform.client.EventStyle.*;

/** A checked pose is never reused for a new cursor position or orientation. */
final class DeploymentPreview {
    private final HologramMesh mesh=new HologramMesh();
    private final List<CompoundTag> entries=new ArrayList<>();
    private int selected, yaw, sequence, delay, waiting, refresh, requestedYaw;
    private double x,y,z, distance, requestX,requestY,requestZ, snappedY, halfHeight;
    private boolean loaded, checked;
    private String reason="";
    private String dimension="";

    boolean active() { return !entries.isEmpty(); }

    void begin(String vehicle) {
        close();
        var list=EventClient.rows("fleet");
        for (int i=0;i<list.size();i++) {
            CompoundTag entry=list.getCompound(i);
            if (entry.getBoolean("allowed") && !entry.getBoolean("pending")) entries.add(entry);
        }
        for (int i=0;i<entries.size();i++) if (entries.get(i).getString("id").equals(vehicle)) {
            Minecraft mc=Minecraft.getInstance();
            dimension=mc.level.dimension().location().toString();
            mc.setScreen(null);
            mc.options.keyAttack.setDown(false);
            mc.options.keyUse.setDown(false);
            select(i);
            return;
        }
        close();
    }

    private String id() { return entries.get(selected).getString("id"); }

    private void select(int i) {
        mesh.close();
        selected=Math.floorMod(i,entries.size());
        var entry=entries.get(selected);
        distance=Mth.clamp(Math.hypot(entry.getDouble("hx"),entry.getDouble("hz"))+6,8,126);
        halfHeight=entry.getDouble("hy");
        loaded=checked=false;
        requestX=Double.NaN;
        delay=waiting=refresh=0;
        EventClient.send("fleet_preview","id",id());
    }

    void geometry(CompoundTag packet) {
        if (!active() || !id().equals(packet.getString("id"))) return;
        if (packet.getIntArray("points").length==0) {
            EventClient.overlay.note("蓝图无可见方块，请重新选择");
            close();
            return;
        }
        mesh.load(packet);
        loaded=true;
        halfHeight=packet.getDouble("hy");
        delay=0;
    }

    void tick(Minecraft mc) {
        if (!EventClient.active() || mc.screen!=null || mc.player==null || mc.player.isDeadOrDying() ||
                !dimension.equals(mc.level.dimension().location().toString())) {
            close();
            return;
        }
        if (!loaded) {
            if (++waiting==12) EventClient.send("fleet_preview","id",id());
            if (waiting>160) {
                EventClient.overlay.note("未收到蓝图，请重新打开面板");
                close();
            }
            return;
        }
        cursor(mc);
        if (!EventClient.state().getBoolean("base") || EventClient.redeploy>0) {
            checked=true;
            reason=EventClient.redeploy>0?"重部署期间不可出击":"请先返回己方基地";
            requestX=Double.NaN;
            waiting=0;
            return;
        }
        if (delay>0) delay--;
        if (refresh>0) refresh--;
        if (waiting>0) waiting--;
        if (delay==0 && waiting==0 && (!checked || refresh==0)) {
            requestX=x;
            requestY=y;
            requestZ=z;
            requestedYaw=yaw;
            delay=5;
            waiting=16;
            EventNetwork.send("fleet_check",pose(++sequence));
        }
    }

    private void cursor(Minecraft mc) {
        double radians=Math.toRadians(mc.player.getYRot());
        var at=VsPhysics.viewerPosition(mc.player);
        x=Math.rint((at.x-Math.sin(radians)*distance)*4)/4;
        z=Math.rint((at.z+Math.cos(radians)*distance)*4)/4;
        y=Math.rint(at.y*4)/4;
        if (!current()) { checked=false; snappedY=y+halfHeight; }
    }

    private boolean current() {
        return EventLayout.current(x,y,z,yaw,requestX,requestY,requestZ,requestedYaw);
    }

    private CompoundTag pose(int seq) {
        return EventClient.data("id",id(),"x",requestX,"y",requestY,"z",requestZ,"yaw",(double)requestedYaw,"seq",seq);
    }

    void answer(CompoundTag packet) {
        if (!active() || !loaded || !id().equals(packet.getString("id")) || sequence!=packet.getInt("seq")) return;
        waiting=0;
        if (!current()) return;
        reason=packet.getString("reason");
        snappedY=packet.getDouble("y");
        checked=true;
        refresh=11;
    }

    void confirm() {
        cursor(Minecraft.getInstance());
        if (!checked || !reason.isEmpty()) return;
        EventNetwork.send("fleet_spawn",pose(sequence));
        close();
    }

    void scroll(double delta) {
        distance=Mth.clamp(distance+delta*(Screen.hasShiftDown() ? .25 : 1),2,126);
        checked=false;
    }

    boolean key(int key) {
        switch (key) {
            case GLFW.GLFW_KEY_ESCAPE -> close();
            case GLFW.GLFW_KEY_R -> {
                yaw=EventLayout.rotate(yaw,Screen.hasShiftDown());
                checked=false;
            }
            case GLFW.GLFW_KEY_UP, GLFW.GLFW_KEY_DOWN -> {
                if (entries.size()>1) select(selected+(key==GLFW.GLFW_KEY_UP ? -1 : 1));
            }
            default -> { return false; }
        }
        return true;
    }

    void close() {
        mesh.close();
        entries.clear();
        yaw=0;
        loaded=checked=false;
    }

    private int color() { return !checked ? MUTED : reason.isEmpty() ? CYAN : RED; }

    void draw(RenderLevelStageEvent event) {
        if (!loaded || ShaderPipelineCompat.shadowPass()) return;
        var pose=event.getPoseStack();
        var eye=event.getCamera().getPosition();
        pose.pushPose();
        try {
            double py=checked && Double.isFinite(snappedY) ? snappedY : y+halfHeight;
            pose.translate(x-eye.x,py-eye.y,z-eye.z);
            pose.mulPose(Axis.YP.rotationDegrees(yaw));
            mesh.draw(pose.last().pose(),color());
        } finally { pose.popPose(); }
    }

    void hud(GuiGraphics g, Font f, int w, int h) {
        if (!active()) return;
        int count=Math.min(entries.size(),Math.min(7,Math.max(2,(h-138)/15)));
        int start=Mth.clamp(selected-count/2,0,entries.size()-count);
        int sw=Mth.clamp(w/4,84,165), top=h/2-count*7-16;
        panel(g,7,top,sw,24+count*15);
        text(g,f,"载具  ↑ ↓",13,top+6,TEXT);
        right(g,f,(selected+1)+"/"+entries.size(),sw,top+6,MUTED);
        for (int i=0;i<count;i++) {
            int ty=top+19+15*i;
            boolean here=i+start==selected;
            if (here) {
                g.fill(11,ty,sw+3,ty+14,0x2e40d8ed);
                g.fill(11,ty,13,ty+14,CYAN);
            }
            text(g,f,fit(f,entries.get(start+i).getString("name"),sw-16),16,ty+3,here ? CYAN : TEXT);
        }
        String status=!loaded ? "读取蓝图" : !checked ? "正在检查位置" : reason.isEmpty() ? "可部署  ·  左键确认" : reason;
        status+="   "+yaw+"°  /  "+Math.round(distance*4)/4.+" m";
        String help="R 旋转   Shift+R 微调   滚轮调距   右键 / Esc 取消";
        int bw=Math.min(w-12,Math.max(f.width(status),f.width(help))+20);
        int y=EventLayout.hudTop(h);
        box(g,(w-bw)/2,y,bw,30,DARK,color());
        center(g,f,fit(f,status,bw-10),w/2,y+5,color());
        center(g,f,fit(f,help,bw-10),w/2,y+18,TEXT);
    }
}
