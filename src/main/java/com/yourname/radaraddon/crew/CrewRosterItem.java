package com.yourname.radaraddon.crew;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * CREW-P1 card 3.1: the crew roster item ({@code radaraddon:crew_roster}). Right click in the air = recruit one crew member
 * (cooldown, cap: {@link CrewRules}; free in P1, assumption recorded on the card). Right click a crew seat = "all aboard" for the
 * vehicle, or "all off" when some of your crew already sit on it. Shift + right click your own crew member = dismiss it.
 * Server side decides; the client only reports SUCCESS. Top-level.
 */
public class CrewRosterItem extends Item {
    public CrewRosterItem(Properties p) {
        super(p);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide) return InteractionResultHolder.success(stack);
        if (level instanceof ServerLevel sl && player instanceof ServerPlayer sp) CrewRecruit.recruit(sl, sp);
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        Level level = ctx.getLevel();
        if (!(level.getBlockState(ctx.getClickedPos()).getBlock() instanceof CrewSeatBlock)) return InteractionResult.PASS;
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (level instanceof ServerLevel sl && ctx.getPlayer() instanceof ServerPlayer sp) {
            if (CrewBoarding.hasOwnSeated(sl, ctx.getClickedPos(), sp)) {
                int n = CrewBoarding.allOff(sl, ctx.getClickedPos(), sp);
                sp.displayClientMessage(Component.translatable("crew.radaraddon.all_off", n), true);
            } else {
                Vec3 at = CrewSeats.blockWorld(sl, ctx.getClickedPos());
                int n = CrewBoarding.board(sl, ctx.getClickedPos(), CrewBoarding.callable(sl, sp, at), sp);
                sp.displayClientMessage(Component.translatable("crew.radaraddon.all_aboard", n), true);
            }
        }
        return InteractionResult.CONSUME;
    }

    @Override
    public InteractionResult interactLivingEntity(ItemStack stack, Player player, LivingEntity target, InteractionHand hand) {
        if (!(target instanceof CrewMember m) || !player.isShiftKeyDown()) return InteractionResult.PASS;
        if (player.level().isClientSide) return InteractionResult.SUCCESS;
        if (player instanceof ServerPlayer sp && player.getUUID().equals(m.owner())) CrewRecruit.dismiss(sp, m);
        return InteractionResult.CONSUME;
    }
}
