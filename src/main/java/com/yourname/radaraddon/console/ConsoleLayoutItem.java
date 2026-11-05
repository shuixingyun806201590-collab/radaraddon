package com.yourname.radaraddon.console;

import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jetbrains.annotations.Nullable;

/**
 * 布局记录 {@code console_layout_record}（PL-008 D6，D0 三问①-2）：
 * <ul>
 *   <li>空记录右键核心 / Shift 右键核心：存下整台当前布局（面板相对位置与朝向、部件与参数、线缆、席位椅），格式同核心 {@code Layout}。</li>
 *   <li>有记录右键另一个核心：按记录在它周围摆出（随核心朝向旋转；只摆可放置处、不覆盖已有方块与部件、守全部上限）。</li>
 *   <li>有记录右键普通方块：在点击面放一个新核心（朝向放置者，同普通放置），再摆出。</li>
 *   <li>Shift 右键空气：清空记录。</li>
 * </ul>
 * 第一期只限创造模式，无配方；全部在服务端 {@code useOn} 里做，不需要包。物品 NBT 键 {@value #TAG}。
 */
public final class ConsoleLayoutItem extends Item {

    public static final String TAG = "ConsoleLayout";

    public ConsoleLayoutItem() {
        super(new Properties().stacksTo(1));
    }

    @Nullable
    public static CompoundTag record(ItemStack stack) {
        CompoundTag t = stack.getTagElement(TAG);
        return t == null || t.isEmpty() ? null : t;
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        Level level = ctx.getLevel();
        Player player = ctx.getPlayer();
        if (player == null) return InteractionResult.PASS;
        ItemStack stack = ctx.getItemInHand();
        BlockPos pos = ctx.getClickedPos();
        boolean onCore = ConsoleWorld.core(level, pos) != null;
        CompoundTag rec = record(stack);
        if (!onCore && rec == null) return InteractionResult.PASS;
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (!(level instanceof ServerLevel sl) || !(player instanceof ServerPlayer sp) || !VsPhysics.isLiveLevel(sl)) {
            return InteractionResult.PASS;
        }
        if (onCore && (rec == null || sp.isShiftKeyDown())) {
            recordFrom(sl, sp, stack, pos);
        } else if (onCore) {
            pasteOnto(sl, sp, rec, pos);
        } else {
            BlockState clicked = sl.getBlockState(pos);
            BlockPos target = clicked.canBeReplaced() ? pos : pos.relative(ctx.getClickedFace());
            pasteWithNewCore(sl, sp, rec, target, ctx.getHorizontalDirection().getOpposite());
        }
        return InteractionResult.CONSUME;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!player.isShiftKeyDown() || record(stack) == null) return InteractionResultHolder.pass(stack);
        if (!level.isClientSide && player instanceof ServerPlayer sp) {
            stack.removeTagKey(TAG);
            ConsoleNetwork.feedback(sp, ConsoleFeedbackPacket.RECORD_CLEARED, "");
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    private static void recordFrom(ServerLevel sl, ServerPlayer sp, ItemStack stack, BlockPos corePos) {
        int gate = ConsoleTemplateServer.gate(sl, sp, corePos);
        if (gate != ConsoleFeedbackPacket.CONNECTED) {
            if (gate > 0) ConsoleNetwork.feedback(sp, gate, "");
            return;
        }
        ConsoleCoreBlockEntity core = ConsoleWorld.core(sl, corePos);
        CompoundTag lay = core == null ? null : core.buildLayout(sl);
        if (lay == null || (lay.getList("Blocks", Tag.TAG_COMPOUND).isEmpty() && lay.getList("Cables", Tag.TAG_COMPOUND).isEmpty())) {
            ConsoleNetwork.feedback(sp, ConsoleFeedbackPacket.NO_LAYOUT, "");
            return;
        }
        stack.getOrCreateTag().put(TAG, lay);
        ConsoleNetwork.feedback(sp, ConsoleFeedbackPacket.RECORDED, summary(lay));
    }

    private static void pasteOnto(ServerLevel sl, ServerPlayer sp, CompoundTag rec, BlockPos corePos) {
        int gate = ConsoleTemplateServer.gate(sl, sp, corePos);
        if (gate != ConsoleFeedbackPacket.CONNECTED) {
            if (gate > 0) ConsoleNetwork.feedback(sp, gate, "");
            return;
        }
        paste(sl, sp, rec, ConsoleWorld.core(sl, corePos));
    }

    private static void pasteWithNewCore(ServerLevel sl, ServerPlayer sp, CompoundTag rec, BlockPos target,
                                         net.minecraft.core.Direction facing) {
        if (!sp.getAbilities().instabuild) {
            ConsoleNetwork.feedback(sp, ConsoleFeedbackPacket.CREATIVE_ONLY, "");
            return;
        }
        if (!ConsoleTemplateServer.near(sl, sp, target)) {
            ConsoleNetwork.feedback(sp, ConsoleFeedbackPacket.RANGE, "");
            return;
        }
        BlockState now = ConsoleWorld.stateIfLoaded(sl, target);
        BlockState coreState = ConsoleContent.CORE.defaultBlockState().setValue(ConsoleCoreBlock.FACING, facing);
        if (now == null || sl.isOutsideBuildHeight(target) || !now.canBeReplaced()
                || !sl.isUnobstructed(coreState, target, CollisionContext.empty())) {
            ConsoleNetwork.feedback(sp, ConsoleFeedbackPacket.TEMPLATE_SPACE, "1");
            return;
        }
        ConsolePlaceVerdict v = ConsoleMembers.judge(target, ConsoleNodeKind.CORE, ConsoleWorld.probe(sl));
        if (v != ConsolePlaceVerdict.OK) {
            sp.displayClientMessage(Component.translatable(v.langKey()), true);
            return;
        }
        if (!ConsoleTemplateServer.rate(sl, sp)) return;
        if (!sl.setBlock(target, coreState, Block.UPDATE_ALL)) return;
        paste(sl, sp, rec, ConsoleWorld.core(sl, target));
    }

    private static void paste(ServerLevel sl, ServerPlayer sp, CompoundTag rec, @Nullable ConsoleCoreBlockEntity core) {
        if (core == null) {
            ConsoleNetwork.feedback(sp, ConsoleFeedbackPacket.NO_CORE, "");
            return;
        }
        ConsoleBlueprint bp = ConsoleBlueprint.fromLayout(rec, null);
        ConsoleBuild.Result r = ConsoleBuild.apply(sl, core, new ConsoleBuildWorld(sl, core), bp, ConsoleBuild.Mode.PASTE);
        ConsoleNetwork.feedback(sp, r.ok() ? ConsoleFeedbackPacket.PASTED : r.code(), r.arg());
    }

    /** {@code 方块,部件,线,椅子}。 */
    static String summary(CompoundTag lay) {
        ListTag blocks = lay.getList("Blocks", Tag.TAG_COMPOUND);
        int parts = 0;
        for (int i = 0; i < blocks.size(); i++) parts += blocks.getCompound(i).getList("Parts", Tag.TAG_COMPOUND).size();
        return blocks.size() + "," + parts + "," + lay.getList("Cables", Tag.TAG_COMPOUND).size() + ","
                + lay.getList("Seats", Tag.TAG_COMPOUND).size();
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> out, TooltipFlag flag) {
        CompoundTag rec = record(stack);
        if (rec == null) {
            out.add(Component.translatable("console.radaraddon.layout_empty"));
        } else {
            String[] n = summary(rec).split(",");
            out.add(Component.translatable("console.radaraddon.layout_full", n[0], n[1], n[2], n[3]));
        }
        out.add(Component.translatable("console.radaraddon.layout_hint"));
        out.add(Component.translatable("console.radaraddon.creative_only"));
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return record(stack) != null;
    }
}
