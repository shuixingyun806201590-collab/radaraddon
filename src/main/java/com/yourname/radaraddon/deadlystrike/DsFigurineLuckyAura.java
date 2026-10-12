package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.wreck.AiWreckLoot;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/** 摆下去的手办，150 格内给幸运儿。同一种加成只认最高级。 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class DsFigurineLuckyAura {

	public static final DeferredRegister<MobEffect> EFFECTS = DeferredRegister.create(ForgeRegistries.MOB_EFFECTS, "radaraddon");
	public static final RegistryObject<MobEffect> LUCKY_1 = EFFECTS.register("lucky_1", DsFigurineLuckyEffect::new);
	public static final RegistryObject<MobEffect> LUCKY_2 = EFFECTS.register("lucky_2", DsFigurineLuckyEffect::new);
	public static final RegistryObject<MobEffect> LUCKY_3 = EFFECTS.register("lucky_3", DsFigurineLuckyEffect::new);

	/** 挖核心区时，掷中才额外掉。不是每格必掉。 */
	public static final int PROC = 3;

	private DsFigurineLuckyAura() {}

	@SubscribeEvent
	public static void tick(TickEvent.ServerTickEvent event) {
		if (event.phase != TickEvent.Phase.END || event.getServer() == null) {
			return;
		}
		if (event.getServer().getTickCount() % 20 != 0) {
			return;
		}
		for (ServerPlayer player : event.getServer().getPlayerList().getPlayers()) {
			refresh(player);
		}
	}

	public static int level(Player player, int kind) {
		if (!(player instanceof ServerPlayer sp)) {
			return 0;
		}
		return DsFigurineLuckyIndex.level(sp, kind);
	}

	public static void coreBonus(ServerLevel level, BlockPos at, Player player) {
		if (level == null || at == null || !(player instanceof ServerPlayer)) {
			return;
		}
		RandomSource random = level.getRandom();
		int cheque = level(player, DsFigurinePlaque.CHEQUE);
		if (cheque > 0 && random.nextInt(PROC) == 0) {
			ItemStack stack = AiWreckLoot.chequeStack(DsFigurinePlaque.extraCount(cheque));
			if (stack != null && !stack.isEmpty()) {
				Block.popResource(level, at, stack);
			}
		}
		int mineral = level(player, DsFigurinePlaque.MINERAL);
		if (mineral > 0 && random.nextInt(PROC) == 0) {
			ItemStack stack = AiWreckLoot.mineralStack(random, DsFigurinePlaque.extraCount(mineral));
			if (stack != null && !stack.isEmpty()) {
				Block.popResource(level, at, stack);
			}
		}
	}

	private static void refresh(ServerPlayer player) {
		int show = DsFigurineLuckyIndex.best(player);
		MobEffect keep = effect(show);
		drop(player, LUCKY_1.get(), keep);
		drop(player, LUCKY_2.get(), keep);
		drop(player, LUCKY_3.get(), keep);
		if (keep == null) {
			return;
		}
		MobEffectInstance cur = player.getEffect(keep);
		if (cur == null || cur.getDuration() < 30) {
			player.addEffect(new MobEffectInstance(keep, 60, 0, false, false, true));
		}
	}

	private static void drop(ServerPlayer player, MobEffect effect, MobEffect keep) {
		if (effect != null && effect != keep && player.hasEffect(effect)) {
			player.removeEffect(effect);
		}
	}

	private static MobEffect effect(int rare) {
		if (rare == 1) {
			return LUCKY_1.get();
		}
		if (rare == 2) {
			return LUCKY_2.get();
		}
		if (rare >= 3) {
			return LUCKY_3.get();
		}
		return null;
	}
}
