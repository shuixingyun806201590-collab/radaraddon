package com.yourname.radaraddon.cannon.client;

import com.yourname.radaraddon.cannon.CannonAmmo;
import com.yourname.radaraddon.cannon.CannonConvergence;
import com.yourname.radaraddon.cannon.CannonSettingsData;
import com.yourname.radaraddon.cannon.CannonSettingsNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.Locale;
import java.util.function.IntConsumer;

import static com.yourname.radaraddon.cannon.CannonSettingsData.*;

public final class CannonSettingsScreen extends Screen {
    private static final int[] PRESETS = {100, 200, 300, 400, 500, 600, 800};
    static final int MINT = 0xff79e6c5, WHITE = 0xfff2f6f4, MUTED = 0xffa9bfca;
    private static final int AMBER = 0xffffc572, HOT = 0xffff907b;
    private static final int PANEL_HEIGHT = 230;
    private final CannonSettingsButton[] presets = new CannonSettingsButton[PRESETS.length];
    private final Component model;
    private final String rpm;
    private CannonSettingsData data;
    private int left, top, span, meters;
    private boolean saved;
    private Component horizontal, vertical, heat, next;
    private String distanceLabel, angleLabel, rounds;
    private double side, rise;

    private CannonSettingsScreen(CannonSettingsData initial) {
        super(text("title"));
        model = Component.translatable("block.radaraddon." + initial.profile().id);
        rpm = initial.profile().rpm() + " RPM";
        meters = initial.meters();
        update(initial);
    }

    public static void show(CannonSettingsData packet) {
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        if (packet.opening()) mc.setScreen(new CannonSettingsScreen(packet));
        else if (mc.screen instanceof CannonSettingsScreen screen && screen.data.token() == packet.token())
            screen.update(packet);
    }

    private static Component text(String suffix) { return Component.translatable(KEY + suffix); }

    private void update(CannonSettingsData packet) {
        data = packet;
        rounds = packet.rounds() + " / " + packet.profile().capacity;
        next = data.next() == 0 ? text("empty") : Component.literal(CannonAmmo.decode(data.next()).label);
        heat = data.cooling() > 0 ? Component.translatable(KEY + "cooling", (data.cooling() + 19) / 20)
                : Component.translatable(KEY + "heat").append("  " + data.heat() + " / " + data.profile().threshold);
        side = data.mounted() && Math.abs(data.lateral()) > CannonConvergence.DEAD_ZONE ? data.lateral() : 0;
        rise = data.mounted() && Math.abs(data.vertical()) > CannonConvergence.DEAD_ZONE ? data.vertical() : 0;
        horizontal = side == 0 ? null : text(side < 0 ? "left" : "right");
        vertical = rise == 0 ? null : text(rise < 0 ? "below" : "above");
        if (horizontal == null && vertical == null) horizontal = text(data.mounted() ? "center" : "static");
        select(meters);
    }

    private void select(int value) {
        meters = value;
        distanceLabel = value + " m";
        double ahead = value - data.forward();
        double angle = Math.toDegrees(Math.atan2(Math.hypot(side, rise), ahead <= 0 ? value : ahead));
        angleLabel = String.format(Locale.ROOT, "%.2f°", angle);
        for (int i = 0; i < presets.length; i++) if (presets[i] != null) presets[i].selected = PRESETS[i] == value;
    }

    @Override protected void init() {
        span = Math.min(380, width - 12);
        left = (width - span) / 2;
        top = (height - PANEL_HEIGHT) / 2;
        int x = left + 12, w = span - 24;
        var slider = addRenderableWidget(new CannonSettingsSlider(x, top + 150, w, meters, this::select));
        for (int i = 0; i < PRESETS.length; i++) {
            int start = x + (w + 3) * i / PRESETS.length;
            int end = x + (w + 3) * (i + 1) / PRESETS.length;
            int value = PRESETS[i];
            presets[i] = addRenderableWidget(new CannonSettingsButton(start, top + 171, end - start - 3,
                    Component.literal(Integer.toString(value)), b -> slider.setMeters(value), false));
        }
        select(meters);
        int middle = left + span / 2;
        addRenderableWidget(new CannonSettingsButton(x, top + 200, middle - x - 3, text("cancel"), b -> onClose(), false));
        addRenderableWidget(new CannonSettingsButton(middle + 3, top + 200, x + w - middle - 3, text("save"), b -> {
            saved = true;
            CannonSettingsNetwork.finish(data.token(), meters);
            onClose();
        }, true));
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override public void removed() {
        if (!saved && minecraft != null && minecraft.getConnection() != null) CannonSettingsNetwork.finish(data.token(), 0);
        super.removed();
    }

    @Override public void render(GuiGraphics g, int mx, int my, float partial) {
        int x = left + 12, right = left + span - 12, y = top;
        g.fill(0, 0, width, height, 0x8a050909);
        g.fill(left + 3, y + 4, left + span + 3, y + PANEL_HEIGHT + 4, 0x78000000);
        g.fill(left, y, left + span, y + PANEL_HEIGHT, 0xff111e25);
        g.renderOutline(left, y, span, PANEL_HEIGHT, 0xff45636a);
        g.fill(left + 1, y + 1, left + span - 1, y + 28, 0xff20343d);
        g.fill(left + 1, y + 1, left + span - 1, y + 3, MINT);
        g.drawString(font, title, x, y + 11, WHITE, false);
        g.drawString(font, model, right - font.width(model), y + 11, MUTED, false);
        int bar = Math.min(98, span / 3 - 11);
        g.drawString(font, AMMO, x, y + 37, MUTED, false);
        g.drawString(font, rounds, x + bar - font.width(rounds), y + 37, data.rounds() == 0 ? AMBER : WHITE, false);
        g.fill(x, y + 51, x + bar, y + 54, 0xff38535d);
        g.fill(x, y + 51, x + bar * data.rounds() / data.profile().capacity, y + 54, MINT);
        int nextX = x + bar + 16;
        g.drawString(font, NEXT, nextX, y + 40, MUTED, false);
        g.drawString(font, next, nextX + font.width(NEXT) + 6, y + 40, data.next() == 0 ? AMBER : WHITE, false);
        if (data.profile().threshold > 0) {
            int color = data.cooling() > 0 ? HOT : data.heat() >= data.profile().warning ? AMBER : WHITE;
            g.drawString(font, heat, right - font.width(heat), y + 37, color, false);
            g.fill(right - bar, y + 51, right, y + 54, 0xff38535d);
            g.fill(right - bar, y + 51, right - bar + bar * data.heat() / data.profile().threshold, y + 54, color);
        } else g.drawString(font, rpm, right - font.width(rpm), y + 40, MUTED, false);
        diagram(g, x, y + 63, right);
        g.drawString(font, DISTANCE, x, y + 138, WHITE, false);
        g.drawString(font, distanceLabel, right - font.width(distanceLabel), y + 138, MINT, false);
        super.render(g, mx, my, partial);
    }

    private static final Component AMMO = text("ammo"), NEXT = text("next"), DISTANCE = text("distance"), ANGLE = text("angle");

    private void diagram(GuiGraphics g, int x, int y, int right) {
        int split = x + (right - x) * 53 / 100, mid = y + 32;
        g.fill(x, y, right, y + 64, 0xff0b161c);
        for (int i = x + 10; i < split; i += 12) g.vLine(i, y, y + 63, 0xff182e36);
        for (int j = mid - 24; j <= mid + 24; j += 12) g.hLine(x, split - 1, j, 0xff182e36);
        g.vLine(split, y, y + 63, 0xff334a52);
        int a = x + 13, b = a + 26 + (split - a - 40) * (meters - MIN) / (MAX - MIN);
        for (int i = a; i < split - 6; i += 6) g.hLine(i, i + 2, mid, 0xff50727a);
        if (side == 0 && rise == 0) g.hLine(a, b, mid, MINT);
        else {
            for (int dx = 0; dx <= b - a; dx++) {
                int dy = 17 - Math.round(17f * dx / (b - a));
                g.fill(a + dx, mid - dy, a + dx + 1, mid - dy + 1, MINT);
                g.fill(a + dx, mid + dy, a + dx + 1, mid + dy + 1, 0xff4e9f98);
            }
        }
        g.fill(a - 5, mid - 1, a + 7, mid + 2, WHITE);
        g.fill(a - 2, mid - 5, a + 1, mid + 6, WHITE);
        g.renderOutline(b - 4, mid - 4, 9, 9, MINT);
        g.vLine(b, mid - 9, mid + 9, MINT);
        g.hLine(b - 8, b + 8, mid, MINT);
        g.drawCenteredString(font, distanceLabel, Math.min(split - 20, b), y + 6, MINT);
        int dx = split + 10;
        if (horizontal != null) g.drawString(font, horizontal, dx, y + (vertical == null ? 17 : 9), WHITE, false);
        if (vertical != null) g.drawString(font, vertical, dx, y + (horizontal == null ? 17 : 24), WHITE, false);
        g.drawString(font, ANGLE, dx, y + 44, MUTED, false);
        g.drawString(font, angleLabel, right - 9 - font.width(angleLabel), y + 44, MINT, false);
    }
}

final class CannonSettingsButton extends Button {
    private final boolean primary;
    boolean selected;

    CannonSettingsButton(int x, int y, int width, Component label, OnPress press, boolean primary) {
        super(x, y, width, 19, label, press, DEFAULT_NARRATION);
        this.primary = primary;
    }

    @Override public void renderWidget(GuiGraphics g, int mx, int my, float frame) {
        boolean hot = isHoveredOrFocused();
        int x = getX(), y = getY();
        int bg = primary ? (hot ? 0xffa3f3dc : CannonSettingsScreen.MINT)
                : selected ? 0xff204e4b : hot ? 0xff38505c : 0xff22343e;
        g.fill(x, y, x + width, y + height, bg);
        if (hot || selected) g.renderOutline(x, y, width, height, hot ? CannonSettingsScreen.WHITE : CannonSettingsScreen.MINT);
        var font = Minecraft.getInstance().font;
        g.drawString(font, getMessage(), x + (width - font.width(getMessage())) / 2, y + 5,
                primary ? 0xff102420 : selected ? CannonSettingsScreen.MINT : CannonSettingsScreen.WHITE, false);
    }
}

final class CannonSettingsSlider extends AbstractSliderButton {
    private final IntConsumer changed;

    CannonSettingsSlider(int x, int y, int width, int meters, IntConsumer changed) {
        super(x, y, width, 18, Component.empty(), 0);
        this.changed = changed;
        setMeters(meters);
    }

    private int meters() { return MIN + STEP * (int)Math.round(value * ((MAX - MIN) / STEP)); }
    void setMeters(int meters) {
        value = (Math.max(MIN, Math.min(MAX, meters)) - MIN) / (double)(MAX - MIN);
        updateMessage();
        changed.accept(meters());
    }

    @Override protected void updateMessage() {
        setMessage(Component.translatable(KEY + "distance").append("  " + meters() + " m"));
    }
    @Override protected void applyValue() { setMeters(meters()); }

    @Override public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_LEFT || key == GLFW.GLFW_KEY_RIGHT) {
            setMeters(meters() + (key == GLFW.GLFW_KEY_LEFT ? -STEP : STEP));
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override public void renderWidget(GuiGraphics g, int mx, int my, float frame) {
        int x = getX() + 4, y = getY() + 9, w = width - 8;
        int pos = x + (int)Math.round(value * w);
        g.fill(x, y - 1, x + w, y + 1, 0xff46616d);
        g.fill(x, y - 1, pos, y + 1, CannonSettingsScreen.MINT);
        for (int i = MIN; i <= MAX; i += STEP) {
            int tick = x + Math.round((i - MIN) * (float)w / (MAX - MIN));
            int h = i % 100 == 0 ? 4 : 2;
            g.fill(tick, y - h, tick + 1, y + h, tick <= pos ? CannonSettingsScreen.MINT : 0xff66828b);
        }
        g.fill(pos - 4, y - 7, pos + 4, y + 7, isHoveredOrFocused() ? CannonSettingsScreen.WHITE : CannonSettingsScreen.MINT);
        g.fill(pos - 1, y - 4, pos + 1, y + 4, 0xff20564e);
    }
}
