package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.block.entity.AIArtilleryBlockEntity;
import com.yourname.radaraddon.menu.AIArtilleryMenu;
import com.yourname.radaraddon.network.AIArtilleryConfigPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.RequestSyncPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.level.block.entity.BlockEntity;

public class AIArtilleryScreen extends AbstractContainerScreen<AIArtilleryMenu> {
    private int detectRange = 200, cooldownTicks = 600, barrageDuration = 200, shellInterval = 20, lockTimeTicks = 40, dropHeight = 50, targetMode = 0;
    private double spread = 0.0;
    private String shellEntityId = "minecraft:tnt";
    private String shellNbt = "{}";

    private EditBox rangeEdit, cooldownEdit, durationEdit, intervalEdit, lockEdit, dropEdit, spreadEdit, entityEdit, nbtEdit;
    private Button targetModeBtn, saveBtn;
    private int savedFlash = 0;
    private int liveState = -1, liveCd, liveBarrage, liveLock;

    private static final String[] TARGET_MODE_NAMES = {"检测玩家", "检测舰船"};
    private static final String[] STATUS_NAMES = {"§a待机", "§e锁定中", "§c§l炮击中", "§7冷却中"};

    public AIArtilleryScreen(AIArtilleryMenu m, Inventory i, Component t) {
        super(m, i, t);
        this.imageWidth = 380;
        this.imageHeight = 300;
    }

    @Override
    protected void init() {
        super.init();
        int lx = this.leftPos + 20, rx = this.leftPos + 200, y0 = this.topPos + 30;

        // 左列：数值配置
        rangeEdit = newEditBox(lx + 90, y0, 60, String.valueOf(detectRange), 4, "[0-9]*");
        cooldownEdit = newEditBox(lx + 90, y0 + 25, 60, String.valueOf(cooldownTicks / 20), 4, "[0-9]*");
        durationEdit = newEditBox(lx + 90, y0 + 50, 60, String.valueOf(barrageDuration / 20), 4, "[0-9]*");
        intervalEdit = newEditBox(lx + 90, y0 + 75, 60, String.valueOf(shellInterval), 3, "[0-9]*");
        lockEdit = newEditBox(lx + 90, y0 + 100, 60, String.format("%.1f", lockTimeTicks / 20.0f), 4, "[0-9.]*");
        dropEdit = newEditBox(lx + 90, y0 + 125, 60, String.valueOf(dropHeight), 4, "[0-9]*");
        spreadEdit = newEditBox(lx + 90, y0 + 150, 60, String.valueOf(spread), 5, "[0-9.]*");

        this.addRenderableWidget(rangeEdit);
        this.addRenderableWidget(cooldownEdit);
        this.addRenderableWidget(durationEdit);
        this.addRenderableWidget(intervalEdit);
        this.addRenderableWidget(lockEdit);
        this.addRenderableWidget(dropEdit);
        this.addRenderableWidget(spreadEdit);

        // 右列：实体配置
        entityEdit = newEditBox(rx + 80, y0, 140, shellEntityId, 80, null);
        nbtEdit = newEditBox(rx + 80, y0 + 25, 140, shellNbt, 200, null);
        this.addRenderableWidget(entityEdit);
        this.addRenderableWidget(nbtEdit);

        targetModeBtn = Button.builder(Component.literal("目标: " + TARGET_MODE_NAMES[targetMode]), btn -> {
            targetMode = (targetMode + 1) % 2;
            btn.setMessage(Component.literal("目标: " + TARGET_MODE_NAMES[targetMode]));
        }).bounds(rx, y0 + 55, 120, 20).build();
        this.addRenderableWidget(targetModeBtn);

        saveBtn = Button.builder(Component.literal("§a保存配置"), btn -> { sendConfig(); savedFlash = 40; })
                .bounds(this.leftPos + 130, this.topPos + 230, 120, 22).build();
        this.addRenderableWidget(saveBtn);

        RadarAddonNetwork.INSTANCE.sendToServer(new RequestSyncPacket(menu.getBlockPos()));
    }

    private EditBox newEditBox(int x, int y, int width, String value, int maxLength, String filterRegex) {
        EditBox box = new EditBox(this.font, x, y, width, 18, Component.literal(""));
        box.setValue(value);
        box.setMaxLength(maxLength);
        if (filterRegex != null) box.setFilter(s -> s.matches(filterRegex) || s.isEmpty());
        return box;
    }

    private void sendConfig() {
        try {
            int range = Integer.parseInt(rangeEdit.getValue());
            int cd = Integer.parseInt(cooldownEdit.getValue()) * 20;
            int dur = Integer.parseInt(durationEdit.getValue()) * 20;
            int interval = Integer.parseInt(intervalEdit.getValue());
            int lock = (int)(Float.parseFloat(lockEdit.getValue()) * 20);
            int drop = Integer.parseInt(dropEdit.getValue());
            double sp = Double.parseDouble(spreadEdit.getValue());
            String entity = entityEdit.getValue();
            String nbt = nbtEdit.getValue();
            RadarAddonNetwork.INSTANCE.sendToServer(new AIArtilleryConfigPacket(
                    menu.getBlockPos(), range, cd, dur, interval, lock, drop, sp, entity, nbt, targetMode));
        } catch (Exception ignored) {}
    }

    public void updateConfig(int detectRange, int cooldownTicks, int barrageDuration, int shellInterval,
                             int lockTimeTicks, int dropHeight, double spread, String shellEntityId, String shellNbt, int targetMode) {
        this.detectRange = detectRange; this.cooldownTicks = cooldownTicks; this.barrageDuration = barrageDuration;
        this.shellInterval = shellInterval; this.lockTimeTicks = lockTimeTicks; this.dropHeight = dropHeight;
        this.spread = spread; this.targetMode = targetMode;
        this.shellEntityId = shellEntityId; this.shellNbt = shellNbt;
        if (rangeEdit != null) rangeEdit.setValue(String.valueOf(detectRange));
        if (cooldownEdit != null) cooldownEdit.setValue(String.valueOf(cooldownTicks / 20));
        if (durationEdit != null) durationEdit.setValue(String.valueOf(barrageDuration / 20));
        if (intervalEdit != null) intervalEdit.setValue(String.valueOf(shellInterval));
        if (lockEdit != null) lockEdit.setValue(String.format("%.1f", lockTimeTicks / 20.0f));
        if (dropEdit != null) dropEdit.setValue(String.valueOf(dropHeight));
        if (spreadEdit != null) spreadEdit.setValue(String.valueOf(spread));
        if (entityEdit != null) entityEdit.setValue(shellEntityId);
        if (nbtEdit != null) nbtEdit.setValue(shellNbt);
        if (targetModeBtn != null) targetModeBtn.setMessage(Component.literal("目标: " + TARGET_MODE_NAMES[targetMode]));
    }

    public void updateStatus(int state, int cooldownTimer, int barrageTimer, int lockTimer) {
        this.liveState = state;
        this.liveCd = cooldownTimer;
        this.liveBarrage = barrageTimer;
        this.liveLock = lockTimer;
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        this.renderBackground(g);
        g.fill(this.leftPos, this.topPos, this.leftPos + imageWidth, this.topPos + imageHeight, 0xDD111111);
        g.drawCenteredString(this.font, "§c§lAI炮击方块", this.leftPos + imageWidth / 2, this.topPos + 8, 0xFF4444);
        super.render(g, mx, my, pt);

        int lx = this.leftPos + 20, rx = this.leftPos + 200, y0 = this.topPos + 30;
        g.drawString(this.font, "检测范围", lx, y0 + 5, 0xAAAAAA);
        g.drawString(this.font, "冷却时间", lx, y0 + 30, 0xAAAAAA);
        g.drawString(this.font, "炮击时间", lx, y0 + 55, 0xAAAAAA);
        g.drawString(this.font, "炮弹间隔", lx, y0 + 80, 0xAAAAAA);
        g.drawString(this.font, "锁定时间", lx, y0 + 105, 0xAAAAAA);
        g.drawString(this.font, "下落高度", lx, y0 + 130, 0xAAAAAA);
        g.drawString(this.font, "散布半径", lx, y0 + 155, 0xAAAAAA);
        g.drawString(this.font, "实体ID", rx, y0 + 5, 0xAAAAAA);
        g.drawString(this.font, "NBT", rx, y0 + 30, 0xAAAAAA);

        BlockEntity be = Minecraft.getInstance().level.getBlockEntity(menu.getBlockPos());
        String statusText = "§7状态: 未加载";
        if (be instanceof AIArtilleryBlockEntity artillery) {
            int st = liveState >= 0 ? liveState : artillery.getState();
            int cd = liveState >= 0 ? liveCd : artillery.getCooldownTimer();
            int barrage = liveState >= 0 ? liveBarrage : artillery.getBarrageTimer();
            int lock = liveState >= 0 ? liveLock : artillery.getLockTimer();
            String extra = "";
            if (st == 1) extra = " (" + String.format("%.1f", lock / 20.0f) + "s)";
            else if (st == 2) extra = " (剩余" + String.format("%.1f", barrage / 20.0f) + "s)";
            else if (st == 3) extra = " (" + (cd / 20) + "s)";
            statusText = STATUS_NAMES[Math.min(st, 3)] + extra;
        }
        g.drawString(this.font, statusText, this.leftPos + 20, this.topPos + 270, 0xFFFFFF);

        if (savedFlash > 0) {
            savedFlash--;
            g.drawCenteredString(this.font, "§a§l配置已保存!", this.leftPos + imageWidth / 2, this.topPos + 210, 0x00FF00);
        }
    }

    @Override protected void renderBg(GuiGraphics g, float pt, int mx, int my) {}
    @Override protected void renderLabels(GuiGraphics g, int mx, int my) {}
}
