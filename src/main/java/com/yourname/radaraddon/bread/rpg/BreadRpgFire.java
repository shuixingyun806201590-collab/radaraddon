package com.yourname.radaraddon.bread.rpg;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.bread.entity.Portableantitankrockettanshe2Entity;
import com.yourname.radaraddon.bread.entity.PortableantitankrockettansheEntity;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems;
import com.yourname.radaraddon.bread.procedures.RackVsLaunch;
import com.yourname.radaraddon.item.LaserPointerOps;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;

/**
 * Left-click fire for the handheld RPG (BREAD-B2A 3.1). No packet: the vanilla swing reaches the server, and the rising
 * edge of {@code player.swinging} is taken in the server player tick, as ManpadsLauncherOps does, with its own marker.
 */
@Mod.EventBusSubscriber(modid = "radaraddon")
public final class BreadRpgFire {
	/** Last tick's swing state; deliberately not ManpadsLauncherOps.PD_SWING. */
	public static final String PD_SWING = "radaraddon_rpg_swing";

	private BreadRpgFire() {}

	@SubscribeEvent
	public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
		if (event.phase != TickEvent.Phase.END) {
			return;
		}
		Player player = event.player;
		if (player == null || player.level().isClientSide) {
			return;
		}
		CompoundTag pd = player.getPersistentData();
		if (!player.swinging) {
			if (pd.getBoolean(PD_SWING)) {
				pd.remove(PD_SWING);
			}
			return;
		}
		if (pd.getBoolean(PD_SWING)) {
			return;
		}
		if (!(player.getMainHandItem().getItem() instanceof BreadRpgItem rpg)) {
			return;
		}
		pd.putBoolean(PD_SWING, true);
		onTrigger(player, rpg.load());
	}

	static void onTrigger(Player player, BreadRpgLoad load) {
		if (!load.loaded()) {
			player.displayClientMessage(Component.translatable("message.radaraddon.portable_rpg.empty"), true);
			return;
		}
		if (onCooldown(player)) {
			return;
		}
		if (fire(player, load)) {
			player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(MianbaosModernwarfareModItems.PORTABLE_RPG_ITEM.get()));
			startCooldown(player);
		}
	}

	public static boolean onCooldown(Player player) {
		for (Item item : rpgItems()) {
			if (player.getCooldowns().isOnCooldown(item)) {
				return true;
			}
		}
		return false;
	}

	public static void startCooldown(Player player) {
		for (Item item : rpgItems()) {
			player.getCooldowns().addCooldown(item, BreadRpgRules.COOLDOWN_TICKS);
		}
	}

	private static Item[] rpgItems() {
		return new Item[] {MianbaosModernwarfareModItems.PORTABLE_RPG_ITEM.get(), MianbaosModernwarfareModItems.PORTABLE_RPG_ITEM_2.get(),
				MianbaosModernwarfareModItems.PORTABLE_RPG_ITEM_3.get()};
	}

	/** Spawns one rocket; false (nothing spent) when the muzzle is blocked or the spawn fails. */
	public static boolean fire(Player player, BreadRpgLoad load) {
		if (!(player.level() instanceof ServerLevel server) || !VS2ReflectionHelper.isLiveMinecraftLevel(server) || !load.loaded()) {
			return false;
		}
		Vec3 look = player.getLookAngle();
		Vec3 eye = player.getEyePosition();
		Vec3 muzzleEnd = eye.add(look.scale(BreadRpgRules.MUZZLE_CLEAR));
		if (server.clip(new ClipContext(eye, muzzleEnd, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player)).getType() != HitResult.Type.MISS) {
			player.displayClientMessage(Component.translatable("message.radaraddon.portable_rpg.too_close"), true);
			return false;
		}
		AbstractArrow rocket = load == BreadRpgLoad.HEAT
				? new PortableantitankrockettansheEntity(MianbaosModernwarfareModEntities.PORTABLEANTITANKROCKETTANSHE.get(), player, server)
				: new Portableantitankrockettanshe2Entity(MianbaosModernwarfareModEntities.PORTABLEANTITANKROCKETTANSHE_2.get(), player, server);
		Vec3 from = eye.add(0, -0.25, 0).add(look.scale(BreadRpgRules.MUZZLE_CLEAR));
		rocket.setPos(from.x, from.y, from.z);
		rocket.setOwner(player);
		rocket.shoot(look.x, look.y, look.z, BreadRpgRules.SPEED, server.random.nextFloat() * BreadRpgRules.MAX_SPREAD);
		rocket.setNoGravity(true);
		rocket.setSilent(true);
		rocket.setCritArrow(false);
		rocket.pickup = AbstractArrow.Pickup.DISALLOWED;
		BlockPos feet = player.blockPosition();
		RackVsLaunch.stampShipVelocityBeforeSpawn(rocket, server, feet);
		Object ship = VS2ReflectionHelper.getShipManagingPos(server, feet);
		if (ship != null) {
			long sid = VS2ReflectionHelper.getShipId(ship);
			if (sid != 0L) {
				rocket.getPersistentData().putLong("launch_ship", sid);
				int iff = IffRegistry.get(server, sid);
				if (iff != 0) {
					rocket.getPersistentData().putInt(LaserPointerOps.NBT_LAUNCH_IFF, iff);
				}
			}
		}
		if (!server.addFreshEntity(rocket)) {
			player.displayClientMessage(Component.translatable("message.radaraddon.portable_rpg.spawn_failed"), true);
			return false;
		}
		player.push(look.x * -BreadRpgRules.RECOIL, look.y * -BreadRpgRules.RECOIL, look.z * -BreadRpgRules.RECOIL);
		if (player instanceof ServerPlayer sp) {
			sp.hurtMarked = true;
		}
		server.sendParticles(ParticleTypes.POOF, from.x, from.y, from.z, 5, 0.1, 0.1, 0.1, 0.02);
		play(server, player.blockPosition(), "rocket_pod_fire", 4.0F);
		play(server, player.blockPosition(), "rocket_pod_fire_far", 16.0F);
		BreadRpgBackblastFx.apply(server, player, eye, look);
		return true;
	}

	static void play(ServerLevel level, BlockPos pos, String id, float volume) {
		SoundEvent sound = ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon", id));
		if (sound != null) {
			level.playSound(null, pos, sound, SoundSource.PLAYERS, volume, 0.9F + level.random.nextFloat() * 0.2F);
		}
	}
}
