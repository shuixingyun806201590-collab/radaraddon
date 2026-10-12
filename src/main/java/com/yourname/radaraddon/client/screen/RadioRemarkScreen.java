package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.client.RadioNetClient;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.RadioNetActionPacket;
import com.yourname.radaraddon.radionet.RadioNetOps;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

/** 呼叫自由备注，≤40 字。 */
public class RadioRemarkScreen extends Screen {

    private final BlockPos from;
    private final BlockPos to;
    private final int mission;
    private final String phrases;
    private EditBox box;

    public RadioRemarkScreen(BlockPos from, BlockPos to, int mission, String phrases) {
        super(Component.literal("备注"));
        this.from = from == null ? BlockPos.ZERO : from.immutable();
        this.to = to == null ? BlockPos.ZERO : to.immutable();
        this.mission = mission;
        this.phrases = phrases == null ? "" : phrases;
    }

    @Override
    protected void init() {
        box = new EditBox(this.font, width / 2 - 100, height / 2 - 10, 200, 18, Component.literal("备注"));
        box.setMaxLength(RadioNetOps.REMARK_MAX);
        addRenderableWidget(box);
        addRenderableWidget(Button.builder(Component.literal("发送"), b -> send())
                .bounds(width / 2 - 50, height / 2 + 16, 44, 18).build());
        addRenderableWidget(Button.builder(Component.literal("取消"), b -> onClose())
                .bounds(width / 2 + 6, height / 2 + 16, 44, 18).build());
        setInitialFocus(box);
    }

    private void send() {
        String remark = box == null ? "" : box.getValue();
        RadarAddonNetwork.sendToServer(RadioNetActionPacket.call(from, to, mission, phrases, remark));
        onClose();
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fill(width / 2 - 120, height / 2 - 40, width / 2 + 120, height / 2 + 48, 0xEE050A10);
        g.drawCenteredString(this.font, "自由备注（可空）", width / 2, height / 2 - 32, 0xFFB8E8C0);
        super.render(g, mouseX, mouseY, partialTick);
        g.drawString(this.font, RadioNetClient.self == null ? "" : RadioNetClient.self.label(),
                width / 2 - 100, height / 2 - 24, 0xFF4A7058, false);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
