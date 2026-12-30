package com.yourname.radaraddon.siren.client;

import com.yourname.radaraddon.siren.*;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

/** Keep the world running so the instruments remain live during setup. */
public final class DiveSirenScreen extends Screen {
    private static final int W = 306, H = 210, TEXT = 0xffe3eae8, MINT = 0xff8bdfc8;
    private final DiveSirenBlockEntity device;
    private int left, top, speed, angle, gain;
    private DiveSirenMode mode;
    private DiveSirenStyle style;

    public static void open(BlockPos pos) {
        var mc = Minecraft.getInstance();
        if (mc.level != null && mc.level.getBlockEntity(pos) instanceof DiveSirenBlockEntity device)
            mc.setScreen(new DiveSirenScreen(device));
    }

    private DiveSirenScreen(DiveSirenBlockEntity device) {
        super(Component.translatable("block.radaraddon.dive_siren"));
        this.device = device;
        var c = device.config();
        speed = c.triggerSpeedMps();
        angle = c.diveAngleDeg();
        gain = Math.round(c.volumeScale() * 100);
        mode = c.mode();
        style = c.style();
    }

    static Component label(String key, Object... args) {
        return Component.translatable("dive_siren." + key, args);
    }

    @Override protected void init() {
        left = (width - W) / 2;
        top = (height - H) / 2;
        int x = left + 12;
        addRenderableWidget(new DiveSirenSlider(x, top + 31, "speed", " m/s", 15, 200, speed, v -> speed = v));
        addRenderableWidget(new DiveSirenSlider(x, top + 54, "angle", "°", 5, 60, angle, v -> angle = v));
        addRenderableWidget(new DiveSirenSlider(x, top + 77, "volume", "%", 20, 150, gain, v -> gain = v));
        action(109, 102, 185, label(mode.name().toLowerCase(Locale.ROOT)), false, button -> {
            var modes = DiveSirenMode.values();
            mode = modes[(mode.ordinal() + 1) % modes.length];
            button.setMessage(label(mode.name().toLowerCase(Locale.ROOT)));
        });
        action(109, 125, 185, label(style.getSerializedName()), false, button -> {
            style = style == DiveSirenStyle.WING_POD ? DiveSirenStyle.COMPACT_FAIRING : DiveSirenStyle.WING_POD;
            button.setMessage(label(style.getSerializedName()));
        });
        action(12, 179, 92, Component.translatable("gui.cancel"), false, button -> onClose());
        action(109, 179, 185, label("apply"), true, button -> {
            if (minecraft.level == device.getLevel() && !device.isRemoved())
                DiveSirenNetwork.configure(new DiveSirenSetting(minecraft.level.dimension().location(), device.getBlockPos(),
                        new DiveSirenConfig(speed, angle, mode, style, gain / 100f)));
            onClose();
        });
    }

    private void action(int x, int y, int w, Component message, boolean primary, Button.OnPress callback) {
        addRenderableWidget(new Button(left + x, top + y, w, 20, message, callback, text -> text.get()) {
            @Override public void renderWidget(GuiGraphics g, int mx, int my, float partial) {
                int fill = primary ? (isHoveredOrFocused() ? 0xffa8ecd7 : MINT)
                        : (isHoveredOrFocused() ? 0xff395058 : 0xff26363e);
                g.fill(getX(), getY(), getX() + getWidth(), getY() + 20, fill);
                g.drawString(font, getMessage(), getX() + (getWidth() - font.width(getMessage())) / 2,
                        getY() + 6, primary ? 0xff102925 : TEXT, false);
            }
        });
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override public void tick() {
        if (device.isRemoved() || device.getLevel() != minecraft.level) onClose();
    }

    @Override public void render(GuiGraphics g, int mx, int my, float partial) {
        g.fill(0, 0, width, height, 0x6805090c);
        int x = left + 12, y = top, right = left + W - 12;
        g.fill(left, y, left + W, y + H, 0xfa111c22);
        g.fill(left, y, left + W, y + 2, MINT);
        g.fill(x, y + 25, right, y + 26, 0xff3c515a);
        g.drawString(font, title, x, y + 10, TEXT, false);
        Component status = label(device.inhibited() ? "inhibited" : device.spool() > .01 ? "active" : "idle");
        g.drawString(font, status, right - font.width(status), y + 10, device.inhibited() ? 0xfff0b669 : MINT, false);
        g.drawString(font, label("mode"), x, y + 108, TEXT, false);
        g.drawString(font, label("style"), x, y + 131, TEXT, false);
        g.fill(x, y + 151, right, y + 172, 0xff091418);
        Component live = device.attached() ? label("telemetry", Math.round(device.speed()), Math.round(device.diveAngle()),
                Math.round(device.spool() * 100)) : label("stationary");
        g.drawString(font, live, x + 6, y + 157, MINT, false);
        super.render(g, mx, my, partial);
    }
}
