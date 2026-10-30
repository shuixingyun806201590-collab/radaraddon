package com.yourname.radaraddon.console;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * 部件物品 {@code console_part_<type>}（TK-007 §2：对面板格子右键放置；对部件 Shift+空手右键拆下，见 {@link ConsolePanelBlock#use}）。
 * 放置走 vanilla {@code useOn}，服务端自己从 {@code BlockHitResult} 算格子，不需要 C2S 包。
 * 物品自定义名（创造铁砧改名）成为部件 {@code Label}；铭牌部件的 {@code Text} 也取自它。
 */
public final class ConsolePartItem extends Item {

    public final ConsolePartType type;
    public final int w, h;

    public ConsolePartItem(ConsolePartType type, int w, int h) {
        super(new Properties());
        this.type = type;
        this.w = w;
        this.h = h;
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        Level level = ctx.getLevel();
        BlockPos pos = ctx.getClickedPos();
        if (!(level.getBlockEntity(pos) instanceof ConsolePanelBlockEntity panel)) return InteractionResult.PASS;
        Vec3 loc = ctx.getClickLocation();
        ConsoleHit hit = ConsoleHit.of(panel.frame(), ctx.getClickedFace(),
                loc.x - pos.getX(), loc.y - pos.getY(), loc.z - pos.getZ());
        if (hit == null) return InteractionResult.PASS;
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (!(level instanceof ServerLevel sl)) return InteractionResult.PASS;
        Player player = ctx.getPlayer();
        ItemStack stack = ctx.getItemInHand();

        if (!panel.parts().canPlace(type, hit.cx, hit.cy, w, h)) {
            feedback(player, "console.err.occupied");
            return InteractionResult.FAIL;
        }
        // 有核心：按核心成员表统计全台（框架桥接也算同一台）；未通电面板退回面相邻 BFS
        ConsoleCoreBlockEntity core = ConsoleWorld.core(sl, panel.corePos());
        ConsolePartCensus census = core != null && core.members().contains(pos)
                ? ConsolePartCensus.ofMembers(sl, core.members()) : ConsolePartCensus.of(sl, pos);
        if (!census.allows(type)) {
            feedback(player, type.isCrt() && census.crts + 1 > ConsolePartTypes.MAX_CRT_PER_CONSOLE
                    ? "console.err.limit_crt" : "console.err.limit");
            return InteractionResult.FAIL;
        }
        String label = stack.hasCustomHoverName() ? stack.getHoverName().getString() : null;
        ConsolePart placed = panel.parts().place(type, hit.cx, hit.cy, w, h, label);
        if (placed == null) return InteractionResult.FAIL;
        panel.partsChanged();
        if (player == null || !player.getAbilities().instabuild) stack.shrink(1);
        return InteractionResult.CONSUME;
    }

    /** A3：物品栏 / 手持显示 3D 部件模型（客户端才调用；扩展类只在客户端加载）。 */
    @Override
    public void initializeClient(java.util.function.Consumer<net.minecraftforge.client.extensions.common.IClientItemExtensions> c) {
        c.accept(new com.yourname.radaraddon.client.console.ConsolePartItemExtension());
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> out, TooltipFlag flag) {
        out.add(Component.translatable("console.radaraddon.part_size", w, h));
        out.add(Component.translatable("console.radaraddon.part_hint"));
        if (type.leased) out.add(Component.translatable("console.radaraddon.part_drag_hint"));
    }

    /** 拆下/拆面板时掉落：带回 Label；物品在面板面前方 0.5 格出现。 */
    public static void drop(ServerLevel level, BlockPos panelPos, ConsoleFaceFrame frame, ConsolePart part) {
        Item item = ConsolePartsContent.itemFor(part.type, part.w, part.h);
        if (item == null) return;
        ItemStack stack = new ItemStack(item);
        String label = part.label.isEmpty() && "label".equals(part.type.id) ? part.state.getString("Text") : part.label;
        if (!label.isEmpty()) stack.setHoverName(Component.literal(label));
        double[] c = frame.faceToLocal((part.cx() + part.w * 0.5) / ConsoleFaceFrame.CELLS,
                (part.cy() + part.h * 0.5) / ConsoleFaceFrame.CELLS, 0.5);
        ItemEntity e = new ItemEntity(level, panelPos.getX() + c[0], panelPos.getY() + c[1], panelPos.getZ() + c[2], stack);
        e.setDefaultPickUpDelay();
        level.addFreshEntity(e);
    }

    private static void feedback(@Nullable Player player, String key) {
        if (player != null) player.displayClientMessage(Component.translatable(key), true);
    }
}
