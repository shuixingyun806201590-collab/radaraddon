package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.client.lesson.GalLessonClient;
import com.yourname.radaraddon.client.lesson.LessonPlayer;
import com.yourname.radaraddon.client.lesson.LessonRenderer;
import com.yourname.radaraddon.gal.GalOps;
import com.yourname.radaraddon.gal.GalPortraits;
import com.yourname.radaraddon.gal.GalRuntime;
import com.yourname.radaraddon.gal.GalScript;
import com.yourname.radaraddon.gal.GalTutorialToc;
import com.yourname.radaraddon.network.GalActionPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Gal 播放：磷光 GUI、下上滑入、立绘交叉淡入。 */
public class GalPlayScreen extends Screen {

    private static final int ENTER_MS = 420;
    private static final int FADE_MS = 280;
    private static final int TYPE_MS = 16;
    private static final int TOC_ROW = 56;
    private static final int TOC_SLANT = 14;

    private final Screen parent;
    private final GalScript script;
    private final boolean live;
    private final Set<String> localFlags = new LinkedHashSet<>();
    private GalScript.GalNode node;
    private long openAt;
    private long nodeAt;
    private long portraitSwapAt;
    private String prevPortrait;
    private String curPortrait = "idle";
    private int typed;
    private int waitAcc;
    private boolean choicesBuilt;
    private final List<Button> choiceBtns = new ArrayList<>();
    private int dialogX, dialogY, dialogW, dialogH;
    private int portraitX, portraitY, portraitW, portraitH;
    private int mediaX, mediaY, mediaW, mediaH;
    private int tocX, tocY, tocW, tocH, tocScroll;
    private int tocHover = -1;

    public GalPlayScreen(Screen parent, GalScript script, String startNode) {
        this(parent, script, startNode, false, null);
    }

    public GalPlayScreen(Screen parent, GalScript script, String startNode, boolean live) {
        this(parent, script, startNode, live, null);
    }

    public GalPlayScreen(Screen parent, GalScript script, String startNode, boolean live,
                         Set<String> carryFlags) {
        super(Component.literal(script == null || script.title == null ? "对话" : script.title));
        this.parent = parent;
        this.script = script == null ? new GalScript() : script;
        this.live = live;
        this.localFlags.addAll(this.script.playerFlags);
        if (carryFlags != null) this.localFlags.addAll(carryFlags);
        this.node = this.script.find(startNode);
        if (this.node != null) this.curPortrait = GalPortraits.sanitize(this.node.portrait);
        if (!live && this.node != null) {
            GalRuntime.applyFlagCmds(this.node.cmd, localFlags);
        }
    }

    @Override
    protected void init() {
        openAt = System.currentTimeMillis();
        nodeAt = openAt;
        portraitSwapAt = openAt;
        typed = 0;
        waitAcc = 0;
        choicesBuilt = false;
        layout();
        scrollTocToCurrent();
        playNodeCue();
        rebuildChoices();
    }

    private boolean tocRail() {
        return script != null && GalTutorialToc.applies(script.id);
    }

    private void layout() {
        int lb = RadarGuiTheme.letterboxH(height);
        if (tocRail()) {
            tocW = 200;
            tocH = Math.max(168, height - lb * 2 - 16);
            tocX = width - 8 - tocW;
            tocY = lb + 8;
            int vis = node == null ? 0 : node.visibleChoices(viewer(), localFlags).size();
            int rows = vis <= 0 ? 0 : Math.max(1, (vis + 2) / 3);
            dialogH = vis <= 0 ? 86 : 104 + rows * 26;
            dialogW = Math.min(Math.max(268, tocX - 24), 500);
            dialogX = 12;
            dialogY = height - lb - 8 - dialogH;
            portraitH = Math.min((int) (height * 0.62f), 340);
            portraitW = portraitH * GalPortraits.TEX_W / GalPortraits.TEX_H;
            portraitX = 4;
            portraitY = dialogY - portraitH + 48;
            mediaW = Math.max(200, tocX - Math.max(120, portraitX + portraitW / 3) - 14);
            mediaH = Math.max(132, dialogY - lb - 16);
            mediaX = tocX - 8 - mediaW;
            mediaY = lb + 10;
            return;
        }
        tocW = 0;
        tocH = 0;
        dialogW = Math.min(width - 24, 620);
        int vis = 0;
        if (node != null) vis = node.visibleChoices(viewer(), localFlags).size();
        int rows = Math.max(1, (vis + 2) / 3);
        dialogH = 112 + rows * 26;
        dialogX = (width - dialogW) / 2;
        dialogY = height - lb - 10 - dialogH;
        portraitH = Math.min((int) (height * 0.78f), 420);
        portraitW = portraitH * GalPortraits.TEX_W / GalPortraits.TEX_H;
        portraitX = Math.max(8, dialogX - portraitW / 5);
        portraitY = dialogY - portraitH + 56;
    }

    public Screen parentScreen() {
        return parent;
    }

    public boolean sameLive(String scriptId, String nodeId) {
        return live && script != null && scriptId != null && scriptId.equals(script.id)
                && node != null && nodeId != null && nodeId.equals(node.id);
    }

    private Player viewer() {
        return minecraft == null ? null : minecraft.player;
    }

    private void sendStep(String action) {
        if (!live || script == null || node == null) return;
        RadarAddonNetwork.sendToServer(new GalActionPacket(
                GalActionPacket.Op.STEP, script.id, action == null ? "click" : action, node.id));
    }

    private void setNode(GalScript.GalNode next) {
        if (next == null) {
            onClose();
            return;
        }
        GalRuntime.applyFlagCmds(next.cmd, localFlags);
        String np = GalPortraits.sanitize(next.portrait);
        if (!np.equals(curPortrait)) {
            prevPortrait = curPortrait;
            curPortrait = np;
            portraitSwapAt = System.currentTimeMillis();
        }
        node = next;
        nodeAt = System.currentTimeMillis();
        typed = 0;
        waitAcc = 0;
        choicesBuilt = false;
        playNodeCue();
        layout();
        rebuildChoices();
    }

    private void playNodeCue() {
        if (node == null) return;
        playSound(node.sound);
    }

    private void playSound(String id) {
        if (id == null || id.isBlank() || minecraft == null || minecraft.player == null) return;
        ResourceLocation rl = ResourceLocation.tryParse(id.trim());
        if (rl == null) return;
        SoundEvent ev = ForgeRegistries.SOUND_EVENTS.getValue(rl);
        if (ev != null) minecraft.player.playSound(ev, 1f, 1f);
    }

    private boolean hasFx(String token) {
        if (node == null || node.fx == null || node.fx.isBlank()) return false;
        return node.fx.toLowerCase().contains(token);
    }

    private void rebuildChoices() {
        layout();
        for (Button b : choiceBtns) removeWidget(b);
        choiceBtns.clear();
        if (node == null || !typewriterDone()) return;
        List<GalScript.GalChoice> vis = node.visibleChoices(viewer(), localFlags);
        if (vis.isEmpty()) return;
        int total = vis.size();
        int pad = 8;
        int bh = 20;
        int gap = 5;
        int per = Math.min(3, total);
        int available = dialogW - pad * 2;
        int bw = Math.max(70, Math.min(150, (available - gap * (per - 1)) / per));
        int rows = (total + per - 1) / per;
        int y0 = dialogY + dialogH - pad - rows * (bh + gap) + gap;
        for (int i = 0; i < total; i++) {
            GalScript.GalChoice c = vis.get(i);
            final int idx = i;
            final String next = c.next;
            final String cmd = c.cmd;
            int col = i % per;
            int row = i / per;
            int x = dialogX + pad + col * (bw + gap);
            int y = y0 + row * (bh + gap);
            Button b = addRenderableWidget(new RadarGuiTheme.PrimaryButton(
                    x, y, bw, bh,
                    Component.literal(c.label),
                    btn -> pickChoice(idx, next, cmd)));
            choiceBtns.add(b);
        }
        choicesBuilt = true;
    }

    private void pickChoice(int visibleIndex, String next, String cmd) {
        sendStep(Integer.toString(visibleIndex));
        GalRuntime.applyFlagCmds(cmd, localFlags);
        if (GalScript.isScriptJump(next)) {
            openBuiltinScript(GalScript.scriptJumpId(next));
            return;
        }
        if (next == null || next.isBlank()) {
            onClose();
            return;
        }
        setNode(script.findOrNull(next));
    }

    private void openBuiltinScript(String id) {
        GalScript jump = GalOps.builtin(id);
        if (jump == null || minecraft == null) return;
        minecraft.setScreen(new GalPlayScreen(parent, jump, "", live, localFlags));
    }

    private boolean typewriterDone() {
        if (node == null || node.text == null) return true;
        return typed >= node.text.length();
    }

    private void advance() {
        if (node == null) {
            onClose();
            return;
        }
        if (!typewriterDone()) {
            typed = node.text.length();
            return;
        }
        if (!node.visibleChoices(viewer(), localFlags).isEmpty()) return;
        sendStep("click");
        GalRuntime.applyFlagCmds(node.clickCmd, localFlags);
        if (GalScript.isScriptJump(node.next)) {
            openBuiltinScript(GalScript.scriptJumpId(node.next));
            return;
        }
        if (node.next == null || node.next.isBlank()) {
            if (tocRail()) return;
            onClose();
            return;
        }
        GalScript.GalNode n = script.findOrNull(node.next);
        setNode(n);
    }

    @Override
    public void tick() {
        super.tick();
        if (GalLessonClient.isLessonMedia(resolvedMedia())) {
            GalLessonClient.tickPreview(resolvedMedia());
        }
        if (node != null && node.text != null) {
            long elapsed = System.currentTimeMillis() - nodeAt;
            typed = Math.min(node.text.length(), (int) (elapsed / TYPE_MS));
        }
        if (!choicesBuilt && typewriterDone() && node != null
                && !node.visibleChoices(viewer(), localFlags).isEmpty() && enterT() >= 1f) {
            rebuildChoices();
        }
        for (Button b : choiceBtns) {
            b.visible = enterT() >= 1f && typewriterDone();
        }
        if (node != null && node.wait > 0 && typewriterDone()
                && node.visibleChoices(viewer(), localFlags).isEmpty()) {
            waitAcc++;
            if (waitAcc >= node.wait) {
                waitAcc = 0;
                advance();
            }
        }
    }

    private float enterT() {
        return easeOut((System.currentTimeMillis() - openAt) / (float) ENTER_MS);
    }

    private static float easeOut(float t) {
        t = Mth.clamp(t, 0f, 1f);
        float i = 1f - t;
        return 1f - i * i * i;
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        layout();
        updateTocHover(mx, my);
        float enter = enterT();
        float slide = (1f - enter) * 150f;

        g.fill(0, 0, width, height, 0xC0020604);
        g.fillGradient(0, height / 3, width, height, 0x00000000, 0xE0030806);
        g.fillGradient(0, height - 160, width, height, 0x00000000, 0xAA0A2818);
        RadarGuiTheme.drawHexWash(g, 0, 0, width, height);
        RadarGuiTheme.drawScanlines(g, 0, 0, width, height);
        RadarGuiTheme.drawLetterbox(g, width, height);
        RadarGuiTheme.drawCinematicFrame(g, width, height);

        float shakeX = 0;
        float shakeY = 0;
        if (hasFx("shake") && System.currentTimeMillis() - nodeAt < 420) {
            float t = (System.currentTimeMillis() - nodeAt) / 40f;
            shakeX = (float) Math.sin(t * 7.1) * 3.2f;
            shakeY = (float) Math.cos(t * 9.3) * 2.4f;
        }

        g.pose().pushPose();
        g.pose().translate(shakeX, slide + shakeY, 0);

        drawPortraits(g, enter);
        drawMediaSlot(g);
        drawDialog(g);

        g.pose().popPose();
        drawToc(g, mx, my);

        if (hasFx("fade")) {
            float f = Mth.clamp((System.currentTimeMillis() - nodeAt) / 280f, 0f, 1f);
            int a = (int) ((1f - f) * 180);
            if (a > 0) g.fill(0, 0, width, height, (a << 24));
        }
        if (hasFx("flash") && System.currentTimeMillis() - nodeAt < 180) {
            float f = 1f - (System.currentTimeMillis() - nodeAt) / 180f;
            int a = (int) (f * 120);
            g.fill(0, 0, width, height, (a << 24) | 0x3CFF6A);
        }

        super.render(g, mx, my, pt);
        boolean tocHold = tocRail() && node != null
                && (node.next == null || node.next.isBlank())
                && node.visibleChoices(viewer(), localFlags).isEmpty();
        if (enter >= 1f && typewriterDone() && !tocHold
                && (node == null || node.visibleChoices(viewer(), localFlags).isEmpty())) {
            int a = 0x66 + (int) (0x44 * (0.5 + 0.5 * Math.sin(System.currentTimeMillis() / 280.0)));
            g.drawString(font, "▼", dialogX + dialogW - 16, dialogY + dialogH - 14, (a << 24) | 0x3CFF6A, false);
        }
        if (!live) {
            g.drawString(font, "预览 · 指令不执行", 8, 8, RadarGuiTheme.C_MUTED, false);
        }
    }

    private void drawPortraits(GuiGraphics g, float enter) {
        RadarGuiTheme.drawPortraitBloom(g, portraitX, portraitY, portraitW, portraitH);
        float fade = Mth.clamp((System.currentTimeMillis() - portraitSwapAt) / (float) FADE_MS, 0f, 1f);
        float appear = enter;
        if (prevPortrait != null && fade < 1f) {
            blitPortrait(g, prevPortrait, portraitX, portraitY, portraitW, portraitH, (1f - fade) * appear);
            blitPortrait(g, curPortrait, portraitX, portraitY, portraitW, portraitH, fade * appear);
        } else {
            blitPortrait(g, curPortrait, portraitX, portraitY, portraitW, portraitH, appear);
        }
        int gx = portraitX + 8;
        int gy = portraitY + portraitH - 28;
        g.fillGradient(gx, gy, gx + portraitW - 16, gy + 24, 0x00000000, 0x553CFF6A);
    }

    private void blitPortrait(GuiGraphics g, String id, int x, int y, int w, int h, float a) {
        RadarGuiTheme.blitBroker(g, id, x, y, w, h, a);
    }

    private String resolvedMedia() {
        if (script != null && "tutorial_hub".equals(script.id)
                && tocHover >= 0 && !GalTutorialToc.locked(tocHover)) {
            String hover = GalTutorialToc.media(tocHover);
            if (!hover.isBlank()) return hover;
        }
        if (node != null && node.media != null && !node.media.isBlank()) return node.media;
        if (tocRail() && script != null) {
            int idx = GalTutorialToc.indexOf(script.id);
            if (idx >= 0) return GalTutorialToc.media(idx);
        }
        return "";
    }

    private void drawMediaSlot(GuiGraphics g) {
        String media = resolvedMedia();
        if (!tocRail()) mediaW = 0;
        if (media == null || media.isBlank()) {
            if (!tocRail()) return;
        }
        boolean ponder = GalLessonClient.isLessonMedia(media);
        if (!tocRail()) {
            int lb = RadarGuiTheme.letterboxH(height);
            int availH = Math.max(140, dialogY - lb - 16);
            mediaW = Math.min((int) (width * 0.46f), Math.max(280, width / 2 - 24));
            mediaH = Math.min(availH, Math.max(168, (int) (mediaW * 0.62f)));
            mediaX = width - mediaW - 14;
            mediaY = lb + 12;
            int leftClear = portraitX + portraitW + 8;
            if (mediaX < leftClear) {
                mediaW = Math.max(220, width - 14 - leftClear);
                mediaX = width - mediaW - 14;
            }
        }
        if (mediaW <= 0 || mediaH <= 0) return;
        g.fillGradient(mediaX, mediaY, mediaX + mediaW, mediaY + mediaH, 0xDD04100A, 0xF0020806);
        RadarGuiTheme.drawBorder(g, mediaX, mediaY, mediaW, mediaH, RadarGuiTheme.C_ACCENT);
        RadarGuiTheme.drawCornerBrackets(g, mediaX, mediaY, mediaW, mediaH, RadarGuiTheme.C_ACCENT, 10);
        RadarGuiTheme.drawScanlines(g, mediaX + 2, mediaY + 2, mediaW - 4, mediaH - 4);
        if (ponder) {
            LessonPlayer preview = GalLessonClient.previewPlayer(media);
            if (preview != null) {
                int inset = 8;
                g.enableScissor(mediaX + 2, mediaY + 16, mediaX + mediaW - 2, mediaY + mediaH - 16);
                LessonRenderer.render(g, preview,
                        mediaX + inset, mediaY + 18, mediaW - inset * 2, mediaH - 36);
                g.disableScissor();
            }
            RadarGuiTheme.drawChip(g, font, "思索", mediaX + 8, mediaY + 5, RadarGuiTheme.C_AMBER);
            String title = previewTitle(media);
            g.drawString(font, title, mediaX + 48, mediaY + 6, RadarGuiTheme.C_TEXT, false);
            g.drawString(font, "点击进入全屏 · GUI / 假鼠标 / 演习", mediaX + 8, mediaY + mediaH - 12,
                    RadarGuiTheme.C_MUTED, false);
        } else if (!media.isBlank()) {
            g.drawCenteredString(font, "教学影像", mediaX + mediaW / 2, mediaY + mediaH / 2 - 8, RadarGuiTheme.C_ACCENT);
            g.drawCenteredString(font, media, mediaX + mediaW / 2, mediaY + mediaH / 2 + 6, RadarGuiTheme.C_MUTED);
        }
    }

    private String previewTitle(String media) {
        LessonPlayer p = GalLessonClient.previewPlayer(media);
        if (p != null && p.spec != null && p.spec.title != null && !p.spec.title.isBlank()) {
            return p.spec.title;
        }
        return GalLessonClient.lessonId(media);
    }

    private int tocListTop() {
        return tocY + 28;
    }

    private int tocListBot() {
        return tocY + tocH - 30;
    }

    private int tocRowY(int i) {
        return tocListTop() + 4 + i * TOC_ROW - tocScroll;
    }

    private int tocMaxScroll() {
        int content = 8 + GalTutorialToc.SIZE * TOC_ROW;
        return Math.max(0, content - Math.max(1, tocListBot() - tocListTop()));
    }

    /** 目录有 14 行，05 以后的章节一打开就滚到本章（本章在第二行位置，上一章露出来）。 */
    private void scrollTocToCurrent() {
        if (!tocRail() || script == null) return;
        int idx = GalTutorialToc.indexOf(script.id);
        if (idx <= 0) return;
        tocScroll = Mth.clamp((idx - 1) * TOC_ROW, 0, tocMaxScroll());
    }

    private void updateTocHover(int mx, int my) {
        tocHover = -1;
        if (!tocRail() || tocW <= 0) return;
        int listTop = tocListTop();
        int listBot = tocListBot();
        if (my < listTop || my >= listBot) return;
        int body = tocW - 22;
        for (int i = 0; i < GalTutorialToc.SIZE; i++) {
            int ey = tocRowY(i);
            if (RadarGuiTheme.hitParallelogram(mx, my, tocX + 6, ey, body, 50, TOC_SLANT)) {
                tocHover = i;
                return;
            }
        }
    }

    private void drawToc(GuiGraphics g, int mx, int my) {
        if (!tocRail() || tocW <= 0) return;
        tocScroll = Mth.clamp(tocScroll, 0, tocMaxScroll());
        g.fillGradient(tocX, tocY, tocX + tocW, tocY + tocH, 0xF0081410, 0xF0020806);
        RadarGuiTheme.drawBorder(g, tocX, tocY, tocW, tocH, RadarGuiTheme.C_ACCENT);
        RadarGuiTheme.drawCornerBrackets(g, tocX, tocY, tocW, tocH, RadarGuiTheme.C_ACCENT, 10);
        RadarGuiTheme.drawScanlines(g, tocX + 2, tocY + 2, tocW - 4, tocH - 4);
        RadarGuiTheme.drawChip(g, font, "INDEX", tocX + 8, tocY + 8, RadarGuiTheme.C_AMBER);
        g.drawString(font, "滚轮", tocX + tocW - 10 - font.width("滚轮"), tocY + 10, RadarGuiTheme.C_MUTED, false);

        int listTop = tocListTop();
        int listBot = tocListBot();
        g.enableScissor(tocX + 2, listTop, tocX + tocW - 2, listBot);
        int cur = script == null ? -1 : GalTutorialToc.indexOf(script.id);
        if (cur < 0 && script != null && "tutorial_hub".equals(script.id)) cur = -1;
        int body = tocW - 22;
        for (int i = 0; i < GalTutorialToc.SIZE; i++) {
            int ey = tocRowY(i);
            if (ey + 50 < listTop || ey > listBot) continue;
            boolean locked = GalTutorialToc.locked(i);
            boolean on = i == cur;
            boolean hover = tocHover == i;
            int fill;
            int edge;
            int titleCol;
            if (locked) {
                fill = 0xAA101410;
                edge = 0xFF3A3A44;
                titleCol = 0xFF666666;
            } else if (on || hover) {
                fill = on ? 0xF022A040 : 0xE0183020;
                edge = on ? RadarGuiTheme.C_AMBER : RadarGuiTheme.C_ACCENT;
                titleCol = 0xFFFFFFFF;
            } else {
                fill = 0xC006120C;
                edge = RadarGuiTheme.C_BORDER;
                titleCol = RadarGuiTheme.C_TEXT;
            }
            RadarGuiTheme.fillParallelogram(g, tocX + 10, ey + 3, body, 50, TOC_SLANT, 0x99000000);
            RadarGuiTheme.fillParallelogram(g, tocX + 6, ey, body, 50, TOC_SLANT, fill);
            RadarGuiTheme.outlineParallelogram(g, tocX + 6, ey, body, 50, TOC_SLANT, edge);
            if (on || (hover && !locked)) {
                RadarGuiTheme.fillParallelogram(g, tocX + 6, ey, 8, 50, TOC_SLANT,
                        on ? RadarGuiTheme.C_AMBER : RadarGuiTheme.C_ACCENT);
            }
            int textLeft = tocX + 18 + TOC_SLANT / 2;
            g.drawString(font, GalTutorialToc.num(i), textLeft, ey + 8,
                    locked ? RadarGuiTheme.C_MUTED : RadarGuiTheme.C_AMBER, false);
            g.drawString(font, GalTutorialToc.title(i), textLeft + 22, ey + 8, titleCol, false);
            g.drawString(font, GalTutorialToc.sub(i), textLeft, ey + 22, RadarGuiTheme.C_MUTED, false);
            String tag = locked ? "未写" : (on ? "本章" : "进入");
            g.drawString(font, tag, textLeft, ey + 36,
                    on ? RadarGuiTheme.C_AMBER : RadarGuiTheme.C_MUTED, false);
        }
        g.disableScissor();

        int max = tocMaxScroll();
        if (max > 0) {
            int trackX = tocX + tocW - 5;
            int trackH = Math.max(8, listBot - listTop);
            int thumbH = Math.max(12, trackH * trackH / (trackH + max));
            int thumbY = listTop + (int) ((tocScroll / (float) max) * (trackH - thumbH));
            g.fill(trackX, listTop, trackX + 2, listBot, 0x553CFF6A);
            g.fill(trackX, thumbY, trackX + 2, thumbY + thumbH, RadarGuiTheme.C_AMBER);
        }

        int bx = tocX + 8;
        int by = tocY + tocH - 26;
        int bw = tocW - 20;
        boolean backHover = RadarGuiTheme.hitParallelogram(mx, my, bx, by, bw, 18, 8);
        RadarGuiTheme.fillParallelogram(g, bx, by, bw, 18, 8, backHover ? 0xF0185828 : 0xC006120C);
        RadarGuiTheme.outlineParallelogram(g, bx, by, bw, 18, 8,
                backHover ? RadarGuiTheme.C_AMBER : RadarGuiTheme.C_BORDER);
        g.drawCenteredString(font, "返回对话", tocX + tocW / 2, by + 5, RadarGuiTheme.C_TEXT);
    }

    private boolean clickToc(double mx, double my) {
        if (!tocRail() || tocW <= 0) return false;
        int bx = tocX + 8;
        int by = tocY + tocH - 26;
        int bw = tocW - 20;
        if (RadarGuiTheme.hitParallelogram(mx, my, bx, by, bw, 18, 8)) {
            openBuiltinScript("welcome");
            return true;
        }
        int listTop = tocListTop();
        int listBot = tocListBot();
        if (my < listTop || my >= listBot) return false;
        int body = tocW - 22;
        for (int i = 0; i < GalTutorialToc.SIZE; i++) {
            int ey = tocRowY(i);
            if (!RadarGuiTheme.hitParallelogram(mx, my, tocX + 6, ey, body, 50, TOC_SLANT)) continue;
            if (GalTutorialToc.locked(i)) return true;
            String jump = GalTutorialToc.script(i);
            if (jump.isBlank()) return true;
            if (script != null && jump.equals(script.id)) {
                GalScript.GalNode first = script.nodes.isEmpty() ? node : script.nodes.get(0);
                setNode(first);
                return true;
            }
            openBuiltinScript(jump);
            return true;
        }
        return false;
    }

    private void drawDialog(GuiGraphics g) {
        int x = dialogX;
        int y = dialogY;
        int w = dialogW;
        int h = dialogH;
        g.fillGradient(x, y, x + w, y + h, 0xF005100C, 0xF0030806);
        g.fillGradient(x, y, x + w, y + 18, 0x553CFF6A, 0x00000000);
        RadarGuiTheme.drawBorder(g, x, y, w, h, RadarGuiTheme.C_ACCENT);
        RadarGuiTheme.drawCornerBrackets(g, x, y, w, h, RadarGuiTheme.C_ACCENT, 12);
        RadarGuiTheme.drawScanlines(g, x + 2, y + 2, w - 4, h - 4);
        int glowA = 0x18 + (int) (0x28 * (0.5f + 0.5f * (float) Math.sin(System.currentTimeMillis() / 420.0)));
        RadarGuiTheme.drawBorder(g, x + 1, y + 1, w - 2, h - 2, (glowA << 24) | 0x3CFF6A);

        String speaker = node == null || node.speaker == null || node.speaker.isBlank() ? "米露" : node.speaker;
        int chipX = x + 8;
        chipX += RadarGuiTheme.drawChip(g, font, speaker, chipX, y + 6, RadarGuiTheme.C_ACCENT) + 6;
        if (script != null && script.id != null && script.id.startsWith("tutorial")) {
            RadarGuiTheme.drawChip(g, font, "教程", chipX, y + 6, RadarGuiTheme.C_AMBER);
        }

        String full = node == null || node.text == null ? "" : node.text;
        int show = Math.min(typed, full.length());
        String shown = full.substring(0, show);
        if (!typewriterDone()) {
            if (((System.currentTimeMillis() / 400) & 1) == 0) shown = shown + "▌";
        }
        int innerX = x + 12;
        int innerW = w - 24;
        List<FormattedCharSequence> lines = font.split(Component.literal(shown), innerW);
        int ty = y + 24;
        boolean hasChoices = node != null && !node.visibleChoices(viewer(), localFlags).isEmpty();
        int maxLines = hasChoices ? (dialogH >= 164 ? 4 : 3) : 5;
        for (int i = 0; i < lines.size() && i < maxLines; i++) {
            g.drawString(font, lines.get(i), innerX, ty, RadarGuiTheme.C_TEXT, false);
            ty += 11;
        }
        if (script != null && script.title != null && !script.title.isBlank()) {
            int tw = font.width(script.title);
            g.drawString(font, script.title, x + w - 10 - tw, y + 8, RadarGuiTheme.C_MUTED, false);
        }
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        layout();
        if (button == 0 && node != null && !choiceBtns.isEmpty()) {
            List<GalScript.GalChoice> vis = node.visibleChoices(viewer(), localFlags);
            for (int i = 0; i < choiceBtns.size() && i < vis.size(); i++) {
                Button b = choiceBtns.get(i);
                if (!b.visible) continue;
                if (mx >= b.getX() && mx < b.getX() + b.getWidth()
                        && my >= b.getY() && my < b.getY() + b.getHeight()) {
                    GalScript.GalChoice c = vis.get(i);
                    pickChoice(i, c.next, c.cmd);
                    return true;
                }
            }
        }
        if (button == 0 && clickToc(mx, my)) return true;
        if (super.mouseClicked(mx, my, button)) return true;
        if (button == 0 && mediaW > 0
                && mx >= mediaX && mx < mediaX + mediaW && my >= mediaY && my < mediaY + mediaH) {
            if (GalLessonClient.open(resolvedMedia())) return true;
            return true;
        }
        if (button == 0) {
            advance();
            return true;
        }
        return false;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == 32 || key == 257 || key == 335) {
            advance();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        if (tocRail() && tocW > 0 && mx >= tocX && mx < tocX + tocW && my >= tocY && my < tocY + tocH) {
            tocScroll = Mth.clamp(tocScroll - (int) (delta * 22), 0, tocMaxScroll());
            return true;
        }
        return super.mouseScrolled(mx, my, delta);
    }

    @Override
    public void onClose() {
        if (live) {
            RadarAddonNetwork.sendToServer(new GalActionPacket(
                    GalActionPacket.Op.CLOSE, script == null ? "" : script.id, "", ""));
        }
        if (minecraft != null) minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return true;
    }
}
