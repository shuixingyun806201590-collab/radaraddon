package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.client.ReconPhotoDraw;
import com.yourname.radaraddon.company.strike.StrikeConfig;
import com.yourname.radaraddon.company.strike.StrikeHit;
import com.yourname.radaraddon.company.strike.StrikeTarget;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.UUID;

/** STRIKE-1：手持侦察照片右键打开的查看界面（只渲染，数据全部来自物品 NBT / 合同快照）。 */
public class ReconPhotoScreen extends Screen {

    private final Screen parent;
    private final UUID key;
    private final StrikeTarget target;
    private final byte[] packed;
    private final String film, date;
    private final List<StrikeHit> hits;

    public ReconPhotoScreen(Screen parent, UUID key, StrikeTarget target, byte[] packed, String film, String date, List<StrikeHit> hits) {
        super(Component.literal("侦察照片"));
        this.parent = parent;
        this.key = key;
        this.target = target;
        this.packed = packed == null ? new byte[0] : packed;
        this.film = film == null ? "" : film;
        this.date = date == null ? "" : date;
        this.hits = hits == null ? List.of() : hits;
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g);
        g.fillGradient(0, 0, width, height, 0xD0100C08, 0xF0050403);
        int size = target.frameSize;
        int avail = Math.min(width - 40, height - 64);
        int side = avail >= size * 2 ? (avail / size) * size : Math.max(64, avail);
        int x = (width - side) / 2, y = Math.max(14, (height - side - 40) / 2);
        ReconPhotoDraw.draw(g, font, key, target, packed, x, y, side, hits);
        int ty = y + side + 4;
        g.drawString(font, "侦察照片 · " + target.label() + "   目标 " + target.code, x, ty, ReconPhotoDraw.INK, false);
        g.drawString(font, String.format("%s  %s   框心 %.0f, %.0f   需当量 %.0f", film, date, target.cx, target.cz,
                StrikeConfig.REQUIRED_YIELD), x, ty + 11, ReconPhotoDraw.INK, false);
        super.render(g, mx, my, pt);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
