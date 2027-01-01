package com.yourname.radaraddon.client.screen;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/** Vanilla handles keyboard, focus, sounds and narration. Only the ink and paper are custom. */
final class HallDossierButton extends Button {
    static final int DESK=0, PAPER_KEY=1, SEAL=2, PAYOUT=3;

    private final int stock;
    private final Font font;
    private final float scale;
    private final int w,h;

    HallDossierButton(Font font, float scale, int x, int y, int w, int h, int stock,
                      String title, Runnable run) {
        super(Math.round(x*scale), Math.round(y*scale), Math.round(w*scale), Math.round(h*scale),
                Component.literal("[ "+title+" ]"), b -> run.run(), DEFAULT_NARRATION);
        this.w=w;
        this.h=h;
        this.scale=scale;
        this.font=font;
        this.stock=stock;
    }

    @Override public void renderWidget(GuiGraphics g,int mx,int my,float pt) {
        boolean hot=active && isHoveredOrFocused(), desk=stock==DESK, seal=stock==SEAL;
        int ink=desk ? 0xffd7ceb8 : HallDossier.INK;
        int bg=desk ? 0xff0e1714 : 0xffe0d7c2;
        int fg=active ? ink : desk ? 0xff98a29b : 0xff736e61;
        if (seal) { bg=active ? (hot ? 0xff721c18 : 0xff8f2620) : 0xff86635a; fg=0xffffffff; }
        else if (stock==PAYOUT && active) { bg=hot ? 0xff21483e : 0xff315d4f; fg=0xfffff1d4; }
        else if (hot) { fg=bg; bg=ink; }
        var pose=g.pose();
        pose.pushPose();
        try {
            pose.translate(getX(),getY(),0);
            pose.scale(scale,scale,1);
            if (!desk) g.fill(1,2,w+1,h+2,0x47362b1a);
            g.fill(0,0,w,h,bg);
            HallDossier.border(g,0,0,w,h,seal ? 0xff591d19 : active ? ink : fg);
            if (seal && hot) HallDossier.border(g,2,2,w-4,h-4,0xffedd8c6);
            var name=getMessage();
            g.drawString(font,name,(w-font.width(name))/2,(h-font.lineHeight)/2+1,fg,false);
        } finally {
            pose.popPose();
        }
    }
}
