package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.aam.AamRackSettings;
import com.yourname.radaraddon.aam.RackTune;
import com.yourname.radaraddon.minefield.GhostMineServer;
import com.yourname.radaraddon.minefield.MineDispenserBombItem;
import com.yourname.radaraddon.minefield.MineDispenserRackBlock;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.RackTuneSavePacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.lwjgl.glfw.GLFW;

/**
 * 挂架冷发射：导弹=点火延迟，炸弹/火箭=引信安全时间，布雷=再加抛洒高度，红外=缩圈。松开右键保存。
 */
@OnlyIn(Dist.CLIENT)
public class AamRackConfigScreen extends Screen {

    private final InteractionHand hand;
    private final BlockPos blockPos;
    private final boolean bomb;
    private final boolean rocket;
    private final boolean mine;
    private final boolean ir;
    private int igniteTicks;
    private int fuseTicks;
    private float pitchDeg;
    private int scatterAgl;
    private int uncageTicks;
    private float finalFovDeg;
    private String call = "";
    private net.minecraft.client.gui.components.EditBox nameBox;
    private boolean saved;
    private int openTicks;

    private int barIgniteX, barIgniteY, barIgniteW, barIgniteH;
    private int barPitchX, barPitchY, barPitchW, barPitchH;
    private int barAglX, barAglY, barAglW, barAglH;
    private int barUncageX, barUncageY, barUncageW, barUncageH;
    private int barFovX, barFovY, barFovW, barFovH;

    public AamRackConfigScreen(InteractionHand hand) {
        this(hand, false);
    }

    public AamRackConfigScreen(InteractionHand hand, boolean bomb) {
        this(hand, bomb, false);
    }

    public AamRackConfigScreen(InteractionHand hand, boolean bomb, boolean rocket) {
        super(Component.literal(RackTune.title(bomb, rocket, irFromHand(hand, bomb, rocket))));
        this.hand = hand;
        this.blockPos = null;
        this.bomb = bomb;
        this.rocket = rocket;
        ItemStack stack = Minecraft.getInstance().player != null
                ? Minecraft.getInstance().player.getItemInHand(hand) : ItemStack.EMPTY;
        this.mine = isMineStack(stack);
        this.ir = irFromHand(hand, bomb, rocket);
        AamRackSettings.Data d = rocket ? AamRackSettings.readRocket(stack) : AamRackSettings.read(stack);
        this.igniteTicks = d.igniteTicks();
        this.fuseTicks = d.fuseTicks();
        this.pitchDeg = d.pitchDeg();
        this.scatterAgl = d.scatterAgl();
        this.uncageTicks = d.uncageTicks();
        this.finalFovDeg = d.finalFovDeg();
        this.call = AamRackSettings.readCall(stack);
    }

    public AamRackConfigScreen(BlockPos pos, boolean bomb, boolean mine, int igniteTicks, int fuseTicks,
                               float pitchDeg, int scatterAgl, int uncageTicks, float finalFovDeg, String call) {
        super(Component.literal(RackTune.title(bomb, rocketAt(pos), irAt(pos))));
        this.hand = InteractionHand.MAIN_HAND;
        this.blockPos = pos;
        this.bomb = bomb;
        this.rocket = rocketAt(pos);
        this.mine = mine;
        this.ir = irAt(pos);
        this.igniteTicks = igniteTicks;
        this.fuseTicks = fuseTicks;
        this.pitchDeg = pitchDeg;
        this.scatterAgl = GhostMineServer.clampAgl(scatterAgl);
        this.uncageTicks = Mth.clamp(uncageTicks, AamRackSettings.UNCAGE_MIN, AamRackSettings.UNCAGE_MAX);
        this.finalFovDeg = Mth.clamp(finalFovDeg, AamRackSettings.FINAL_FOV_MIN, AamRackSettings.FINAL_FOV_MAX);
        this.call = AamRackSettings.sanitizeCall(call);
    }

    private static boolean rocketAt(BlockPos pos) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || pos == null) return false;
        return RackTune.isPodRocketBlock(mc.level.getBlockState(pos));
    }

    private static boolean irAt(BlockPos pos) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || pos == null) return false;
        return RackTune.isIrCloseBlock(mc.level.getBlockState(pos));
    }

    private static boolean irFromHand(InteractionHand hand, boolean bomb, boolean rocket) {
        if (bomb || rocket) return false;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return false;
        ItemStack stack = mc.player.getItemInHand(hand);
        if (stack.getItem() instanceof BlockItem bi) {
            return RackTune.isIrCloseBlock(bi.getBlock().defaultBlockState());
        }
        return false;
    }

    private static boolean isMineStack(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        if (stack.getItem() instanceof MineDispenserBombItem) return true;
        if (stack.getItem() instanceof BlockItem bi && bi.getBlock() instanceof MineDispenserRackBlock) {
            return true;
        }
        return false;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void init() {
        int cx = width / 2;
        int cy = height / 2;
        barIgniteW = 220;
        barIgniteH = 14;
        barIgniteX = cx - barIgniteW / 2;
        barPitchW = 220;
        barPitchH = 14;
        barPitchX = cx - barPitchW / 2;
        barAglW = 220;
        barAglH = 14;
        barAglX = cx - barAglW / 2;
        barUncageW = 220;
        barUncageH = 14;
        barUncageX = cx - barUncageW / 2;
        barFovW = 220;
        barFovH = 14;
        barFovX = cx - barFovW / 2;
        if (ir) {
            barIgniteY = cy - 72;
            barPitchY = cy - 32;
            barUncageY = cy + 8;
            barFovY = cy + 48;
            barAglY = cy + 88;
        } else {
            barIgniteY = mine ? cy - 52 : cy - 36;
            barPitchY = mine ? cy - 12 : cy + 8;
            barAglY = cy + 28;
            barUncageY = cy + 68;
            barFovY = cy + 108;
        }
        nameBox = new net.minecraft.client.gui.components.EditBox(this.font, cx - 110, cy - topPad(), 220, 16,
                Component.literal("挂架名称"));
        nameBox.setMaxLength(AamRackSettings.CALL_MAX);
        nameBox.setValue(call == null ? "" : call);
        nameBox.setHint(Component.literal("自定义名称，相同名称合并"));
        addRenderableWidget(nameBox);
        if (blockPos != null && minecraft != null && minecraft.level != null) {
            byte kind = com.yourname.radaraddon.LaserPodRackScan.kindOf(minecraft.level.getBlockState(blockPos));
            if (com.yourname.radaraddon.LaserPodRackScan.isOpticalSeekerKind(kind)) {
                addRenderableWidget(net.minecraft.client.gui.components.Button.builder(Component.literal("导引头视角"), b -> {
                    saveAndClose();
                    com.yourname.radaraddon.client.LaserPodClientController.armEnterFromGui();
                    com.yourname.radaraddon.eo.net.EoNetwork.send(new com.yourname.radaraddon.eo.net.EoIntentPacket(
                            blockPos, java.util.UUID.randomUUID(), 0, com.yourname.radaraddon.eo.net.EoAction.BEGIN,
                            0, 0, .28f, 0, 1688, 0, null));
                }).bounds(cx - 110, Math.min(height - 26, cy + (ir ? 102 : mine ? 86 : 70)), 220, 20).build());
            }
        }
    }

    private boolean physicalRmbDown() {
        long win = Minecraft.getInstance().getWindow().getWindow();
        return GLFW.glfwGetMouseButton(win, GLFW.GLFW_MOUSE_BUTTON_RIGHT) == GLFW.GLFW_PRESS;
    }

    @Override
    public void tick() {
        openTicks++;
        if (blockPos != null) {
            return;
        }
        if (openTicks < 3) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !physicalRmbDown()) {
            saveAndClose();
        }
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button != 0) return super.mouseClicked(mx, my, button);
        if (hitBar(mx, my, barIgniteX, barIgniteY, barIgniteW, barIgniteH)) {
            applyPrimary(mx);
            return true;
        }
        if (hitBar(mx, my, barPitchX, barPitchY, barPitchW, barPitchH)) {
            pitchDeg = pitchFromBar(mx);
            return true;
        }
        if (mine && hitBar(mx, my, barAglX, barAglY, barAglW, barAglH)) {
            scatterAgl = aglFromBar(mx);
            return true;
        }
        if (ir && hitBar(mx, my, barUncageX, barUncageY, barUncageW, barUncageH)) {
            uncageTicks = uncageFromBar(mx);
            return true;
        }
        if (ir && hitBar(mx, my, barFovX, barFovY, barFovW, barFovH)) {
            finalFovDeg = fovFromBar(mx);
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (button == 0) {
            if (my >= barIgniteY - 4 && my <= barIgniteY + barIgniteH + 4
                    && mx >= barIgniteX && mx <= barIgniteX + barIgniteW) {
                applyPrimary(mx);
                return true;
            }
            if (my >= barPitchY - 4 && my <= barPitchY + barPitchH + 4
                    && mx >= barPitchX && mx <= barPitchX + barPitchW) {
                pitchDeg = pitchFromBar(mx);
                return true;
            }
            if (mine && my >= barAglY - 4 && my <= barAglY + barAglH + 4
                    && mx >= barAglX && mx <= barAglX + barAglW) {
                scatterAgl = aglFromBar(mx);
                return true;
            }
            if (ir && my >= barUncageY - 4 && my <= barUncageY + barUncageH + 4
                    && mx >= barUncageX && mx <= barUncageX + barUncageW) {
                uncageTicks = uncageFromBar(mx);
                return true;
            }
            if (ir && my >= barFovY - 4 && my <= barFovY + barFovH + 4
                    && mx >= barFovX && mx <= barFovX + barFovW) {
                finalFovDeg = fovFromBar(mx);
                return true;
            }
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        int top = ir ? 128 : (mine ? 108 : 92);
        int bot = ir ? 96 : (mine ? 80 : 64);
        g.fill(width / 2 - 140, height / 2 - top, width / 2 + 140, height / 2 + bot, 0xC0101018);
        g.drawCenteredString(font, RackTune.title(bomb, rocket, ir), width / 2, height / 2 - top + 6, 0xE8D090);
        g.drawString(font, "挂架名称", width / 2 - 110, nameBox.getY() - 10, 0xFFD0C8A0, false);
        g.drawCenteredString(font, blockPos != null
                ? "Esc 保存退出 · 空手右键打开"
                : rocket
                ? "松开右键保存 · 未到时间不炸（含船体）"
                : "松开右键保存 · Esc 退出",
                width / 2, height / 2 + bot - 16, 0x88998870);

        if (bomb || rocket) {
            String fuseLabel = rocket && fuseTicks <= 0
                    ? "引信安全时间  出膛即着发"
                    : String.format("引信安全时间  %.2fs (%d tick)", fuseTicks / 20.0, fuseTicks);
            drawBar(g, fuseLabel,
                    (float) (fuseTicks - AamRackSettings.FUSE_MIN)
                            / (AamRackSettings.FUSE_MAX - AamRackSettings.FUSE_MIN),
                    barIgniteX, barIgniteY, barIgniteW, barIgniteH, rocket ? 0xFFC07040 : 0xFF70C090);
        } else {
            drawBar(g, String.format("发动机点火延迟  %.2fs (%d tick)", igniteTicks / 20.0, igniteTicks),
                    (float) (igniteTicks - AamRackSettings.IGNITE_MIN)
                            / (AamRackSettings.IGNITE_MAX - AamRackSettings.IGNITE_MIN),
                    barIgniteX, barIgniteY, barIgniteW, barIgniteH, 0xFF70A0C0);
        }

        drawBar(g, String.format("抛射俯仰角  %.0f°（负=下抛）", pitchDeg),
                (pitchDeg - AamRackSettings.PITCH_MIN)
                        / (AamRackSettings.PITCH_MAX - AamRackSettings.PITCH_MIN),
                barPitchX, barPitchY, barPitchW, barPitchH, 0xFFC0A050);

        if (mine) {
            int r = (int) Math.round(GhostMineServer.fieldRadius(scatterAgl));
            drawBar(g, String.format("抛洒高度  %dm AGL（雷场半径约 %dm）", scatterAgl, r),
                    (float) (scatterAgl - GhostMineServer.AGL_MIN)
                            / (GhostMineServer.AGL_MAX - GhostMineServer.AGL_MIN),
                    barAglX, barAglY, barAglW, barAglH, 0xFFC07050);
        }

        if (ir) {
            drawBar(g, String.format("开始缩圈  %.1fs 后", uncageTicks / 20.0),
                    (float) (uncageTicks - AamRackSettings.UNCAGE_MIN)
                            / (AamRackSettings.UNCAGE_MAX - AamRackSettings.UNCAGE_MIN),
                    barUncageX, barUncageY, barUncageW, barUncageH, 0xFF70C0C0);
            drawBar(g, String.format("最终全视场  %.0f°（半锥 %.0f°）", finalFovDeg, finalFovDeg * 0.5f),
                    (finalFovDeg - AamRackSettings.FINAL_FOV_MIN)
                            / (AamRackSettings.FINAL_FOV_MAX - AamRackSettings.FINAL_FOV_MIN),
                    barFovX, barFovY, barFovW, barFovH, 0xFFE09060);
        }

        super.render(g, mx, my, pt);
    }

    private void drawBar(GuiGraphics g, String label, float t, int x, int y, int w, int h, int fill) {
        g.drawString(font, label, x, y - 12, 0xFFD0C8A0, false);
        g.fill(x, y, x + w, y + h, 0xFF1A1A22);
        int fw = Math.max(2, Math.round(w * Mth.clamp(t, 0f, 1f)));
        g.fill(x, y, x + fw, y + h, fill);
        g.fill(x, y, x + w, y + 1, 0xFF404048);
        g.fill(x, y + h - 1, x + w, y + h, 0xFF404048);
    }

    private boolean hitBar(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }

    private void applyPrimary(double mx) {
        if (bomb || rocket) fuseTicks = fuseFromBar(mx);
        else igniteTicks = igniteFromBar(mx);
    }

    private int igniteFromBar(double mx) {
        float t = (float) ((mx - barIgniteX) / (double) barIgniteW);
        int v = Math.round(Mth.lerp(Mth.clamp(t, 0f, 1f),
                AamRackSettings.IGNITE_MIN, AamRackSettings.IGNITE_MAX));
        return Mth.clamp(v, AamRackSettings.IGNITE_MIN, AamRackSettings.IGNITE_MAX);
    }

    private int fuseFromBar(double mx) {
        float t = (float) ((mx - barIgniteX) / (double) barIgniteW);
        int v = Math.round(Mth.lerp(Mth.clamp(t, 0f, 1f),
                AamRackSettings.FUSE_MIN, AamRackSettings.FUSE_MAX));
        return Mth.clamp(v, AamRackSettings.FUSE_MIN, AamRackSettings.FUSE_MAX);
    }

    private float pitchFromBar(double mx) {
        float t = (float) ((mx - barPitchX) / (double) barPitchW);
        float v = Mth.lerp(Mth.clamp(t, 0f, 1f),
                AamRackSettings.PITCH_MIN, AamRackSettings.PITCH_MAX);
        return AamRackSettings.snapPitch(v);
    }

    private int aglFromBar(double mx) {
        float t = (float) ((mx - barAglX) / (double) barAglW);
        int v = Math.round(Mth.lerp(Mth.clamp(t, 0f, 1f),
                GhostMineServer.AGL_MIN, GhostMineServer.AGL_MAX));
        return GhostMineServer.clampAgl(v);
    }

    private int uncageFromBar(double mx) {
        float t = (float) ((mx - barUncageX) / (double) barUncageW);
        int v = Math.round(Mth.lerp(Mth.clamp(t, 0f, 1f),
                AamRackSettings.UNCAGE_MIN, AamRackSettings.UNCAGE_MAX));
        return Mth.clamp(v, AamRackSettings.UNCAGE_MIN, AamRackSettings.UNCAGE_MAX);
    }

    private float fovFromBar(double mx) {
        float t = (float) ((mx - barFovX) / (double) barFovW);
        float v = Mth.lerp(Mth.clamp(t, 0f, 1f),
                AamRackSettings.FINAL_FOV_MIN, AamRackSettings.FINAL_FOV_MAX);
        return Math.round(v);
    }

    private int topPad() {
        return ir ? 106 : (mine ? 86 : 70);
    }

    private String typedCall() {
        return AamRackSettings.sanitizeCall(nameBox == null ? call : nameBox.getValue());
    }

    private void persist() {
        AamRackSettings.Data data = new AamRackSettings.Data(igniteTicks, pitchDeg, fuseTicks, scatterAgl,
                uncageTicks, finalFovDeg).sanitized();
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        if (blockPos != null) {
            RadarAddonNetwork.INSTANCE.sendToServer(
                    new RackTuneSavePacket(blockPos, data.igniteTicks(), data.fuseTicks(), data.pitchDeg(),
                            data.scatterAgl(), data.uncageTicks(), data.finalFovDeg(), typedCall()));
            return;
        }
        ItemStack stack = mc.player.getItemInHand(hand);
        AamRackSettings.write(stack, data);
        AamRackSettings.writeCall(stack, typedCall());
        RadarAddonNetwork.INSTANCE.sendToServer(
                new RackTuneSavePacket(hand, data.igniteTicks(), data.fuseTicks(), data.pitchDeg(),
                        data.scatterAgl(), data.uncageTicks(), data.finalFovDeg(), typedCall()));
    }

    private void saveAndClose() {
        if (saved) return;
        saved = true;
        persist();
        onClose();
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            saveAndClose();
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    @Override
    public void onClose() {
        if (!saved) {
            saved = true;
            persist();
        }
        super.onClose();
    }
}
