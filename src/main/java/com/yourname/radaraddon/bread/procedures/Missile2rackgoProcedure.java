package com.yourname.radaraddon.bread.procedures;

import net.minecraftforge.registries.ForgeRegistries;

import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.Level;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.Entity;
import net.minecraft.sounds.SoundSource;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.chat.Component;
import net.minecraft.core.Direction;
import net.minecraft.core.BlockPos;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.CommandSource;

import com.yourname.radaraddon.aam.AamRackSettings;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlocks;
import com.yourname.radaraddon.bread.entity.Missile2tansheEntity;

import java.util.Map;
import java.util.List;
import java.util.Comparator;
import com.yourname.radaraddon.bread.procedures.BlockPersistentNbt;
import com.yourname.radaraddon.bread.cannon.AirRoundMount;
import com.yourname.radaraddon.bread.procedures.McreatorArrow;

public class Missile2rackgoProcedure {
	public static void execute(LevelAccessor world, double x, double y, double z) {
        if (com.yourname.radaraddon.bread.cannon.RackNativeFire.blocked(world, BlockPos.containing(x, y, z))) return;
        if (!(world instanceof ServerLevel live) || !com.yourname.radaraddon.vs2.VS2ReflectionHelper.isLiveMinecraftLevel(live)) return;
		double fromZ = 0;
		double fromX = 0;
		double fromY = 0;
		// 导弹实体生成后由 WeaponFlightChunkSupport 挂临时票。
		AamRackSettings.Data cfg = com.yourname.radaraddon.aam.RackTune.read(world, BlockPos.containing(x, y, z));
		RackLaunchSpawn launch = RackVsLaunch.resolveSeat(world, x, y, z,
				AamRackSettings.pitchBiasFromDeg(cfg.pitchDeg()));
		Vec3 seeker = RackVsLaunch.seekerBoresight(world, x, y, z);
		fromX = launch.x();
		fromY = launch.y();
		fromZ = launch.z();
		if (world instanceof ServerLevel projectileLevel) {
			var loadedRack = world.getBlockState(BlockPos.containing(x, y, z));
			var round = AirRoundMount.fitted(loadedRack) ? AirRoundMount.create(loadedRack, projectileLevel)
					: (new Missile2tansheEntity(MianbaosModernwarfareModEntities.MISSILE_2TANSHE.get(), projectileLevel));
			if (round == null) return;
			Projectile _entityToSpawn = McreatorArrow.of(round, 20, 5);
			_entityToSpawn.setPos(fromX, fromY, fromZ);
			_entityToSpawn.shoot(launch.dx(), launch.dy(), launch.dz(), 2, 0);
			com.yourname.radaraddon.AamDropSafe.setLaunchDir(_entityToSpawn, seeker);
			com.yourname.radaraddon.AamDropSafe.markFromRackSeat(_entityToSpawn, (Level) world, BlockPos.containing(x, y, z), seeker);
			if (!com.yourname.radaraddon.bread.cannon.RackNativeFire.add(projectileLevel, BlockPos.containing(x, y, z), _entityToSpawn)) return;
			com.yourname.radaraddon.AamDropSafe.flushLaunchDirSync(_entityToSpawn);
			com.yourname.radaraddon.network.RackFlightSoundPacket.play(projectileLevel, _entityToSpawn);
		}
		{
			final Vec3 _center = new Vec3(fromX, fromY, fromZ);
			List<Entity> _entfound = world.getEntitiesOfClass(Entity.class, new AABB(_center, _center).inflate(1 / 2d), e -> true).stream().sorted(Comparator.comparingDouble(_entcnd -> _entcnd.distanceToSqr(_center))).toList();
			for (Entity entityiterator : _entfound) {
				if (entityiterator instanceof Missile2tansheEntity) {
					// 中距 = 半主动 SARH only（火控持续锁才制导）
					com.yourname.radaraddon.guidance.aam.AamKind.SARH_FOX1.tag(entityiterator);
					entityiterator.getPersistentData().putBoolean("\u9501\u5B9A\u6A21\u5F0F", (BlockPersistentNbt.getBoolean(world, BlockPos.containing(x, y, z), "\u9501\u5B9A\u6A21\u5F0F")));
					entityiterator.getPersistentData().putString("\u9891\u9053", (BlockPersistentNbt.getString(world, BlockPos.containing(x, y, z), "\u9891\u9053")));
				}
			}
		}
		{
			BlockPos _bp = BlockPos.containing(x, y, z);
			BlockState _bs = MianbaosModernwarfareModBlocks.RACK.get().defaultBlockState();
			BlockState _bso = world.getBlockState(_bp);
			for (Map.Entry<Property<?>, Comparable<?>> entry : _bso.getValues().entrySet()) {
				Property _property = _bs.getBlock().getStateDefinition().getProperty(entry.getKey().getName());
				if (_property != null && _bs.getValue(_property) != null)
					try {
						_bs = _bs.setValue(_property, (Comparable) entry.getValue());
					} catch (Exception e) {
					}
			}
			world.setBlock(_bp, _bs, 3);
		}
	}
}
