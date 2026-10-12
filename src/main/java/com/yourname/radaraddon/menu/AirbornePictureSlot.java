package com.yourname.radaraddon.menu;

import com.yourname.radaraddon.AirborneRadarTrace;
import com.yourname.radaraddon.network.AirborneRadarDataPacket;
import com.yourname.radaraddon.network.SafeClientDispatch;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.loading.FMLEnvironment;
import io.netty.buffer.Unpooled;

/** 藏在菜单里的画面槽。专服上模组通道的雷达包到不了客户端，原版槽位同步可以。 */
public class AirbornePictureSlot extends Slot {

    public AirbornePictureSlot(Container container) {
        super(container, 0, -2000, -2000);
    }

    @Override
    public boolean mayPickup(Player player) {
        return false;
    }

    @Override
    public boolean mayPlace(ItemStack stack) {
        return false;
    }

    @Override
    public boolean isActive() {
        return false;
    }

    public static void read(ItemStack stack) {
        if (FMLEnvironment.dist != Dist.CLIENT) return;
        if (stack == null || !stack.hasTag()) return;
        byte[] raw = stack.getTag().getByteArray("r");
        if (raw == null || raw.length == 0) return;
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.wrappedBuffer(raw));
        try {
            AirborneRadarDataPacket pkt = AirborneRadarDataPacket.decode(buf);
            if (pkt == null || pkt.pos == null) return;
            AirborneRadarTrace.line("slot",
                    "client slot pos=" + pkt.pos.toShortString()
                            + " bytes=" + raw.length
                            + " powered=" + pkt.powered);
            SafeClientDispatch.run("airborneRadarData", AirborneRadarDataPacket.class, pkt);
        } catch (Throwable t) {
            AirborneRadarTrace.line("slotfail", "client slot fail " + t.getClass().getSimpleName());
        } finally {
            buf.release();
        }
    }
}
