package com.yourname.radaraddon.menu;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ordnance.OrdinanceTelBlockEntity;
import com.yourname.radaraddon.ordnance.OrdinanceTelNestOps;
import com.yourname.radaraddon.vs2.ShipBlockAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

/**
 * 转台设定走原版 clickMenuButton，不 bump 协议。
 */
public class OrdinanceTelMenu extends AbstractContainerMenu {

	public static final int BTN_ASSEMBLE = 1;
	public static final int BTN_DISASSEMBLE = 2;
	public static final int BTN_FIRE = 3;
	public static final int PACK_TARGET = 100000;
	public static final int PACK_SLEW = 200000;
	public static final int PACK_MIN = 300000;
	public static final int PACK_MAX = 400000;

	private final BlockPos pos;
	@Nullable
	private final BlockPos nestLocal;
	private final ContainerData data;

	public OrdinanceTelMenu(int id, Inventory inv, BlockPos pos) {
		this(id, inv, pos, null);
	}

	public OrdinanceTelMenu(int id, Inventory inv, BlockPos pos, @Nullable BlockPos nestLocal) {
		super(RadarAddonMod.ORDINANCE_TEL_MENU.get(), id);
		this.pos = pos;
		this.nestLocal = nestLocal;
		BlockEntity be = inv.player.level().getBlockEntity(pos);
		if (be instanceof OrdinanceTelBlockEntity tel && nestLocal != null) {
			this.data = new OrdinanceTelNestData(tel, nestLocal);
		} else if (be instanceof OrdinanceTelBlockEntity tel) {
			this.data = new OrdinanceTelData(tel);
		} else {
			this.data = new SimpleContainerData(OrdinanceTelData.COUNT);
		}
		addDataSlots(this.data);
	}

	public BlockPos getBlockPos() {
		return pos;
	}

	public float currentAngle() {
		return OrdinanceTelData.dec(data.get(OrdinanceTelData.CURRENT));
	}

	public float targetAngle() {
		return OrdinanceTelData.dec(data.get(OrdinanceTelData.TARGET));
	}

	public float slewDps() {
		return data.get(OrdinanceTelData.SLEW) / 10.0F;
	}

	public float minAngle() {
		return OrdinanceTelData.dec(data.get(OrdinanceTelData.MIN));
	}

	public float maxAngle() {
		return OrdinanceTelData.dec(data.get(OrdinanceTelData.MAX));
	}

	public boolean assembled() {
		return data.get(OrdinanceTelData.ASSEMBLED) != 0;
	}

	public boolean yawAxis() {
		return data.get(OrdinanceTelData.YAW_AXIS) == 1;
	}

	/** A telescopic boom level (PL-011): target / limits in blocks, speed in blocks per second. */
	public boolean boom() {
		return data.get(OrdinanceTelData.YAW_AXIS) == 2;
	}

	/** A boom luff hinge level (PL-011): degrees, shown as luffing. */
	/** KD-1: a shaft drives this (root) turret. */
	public boolean kinetic() {
		return data.get(OrdinanceTelData.KINETIC) == 1;
	}

	/** KD-1: shaft speed, RPM (signed). */
	public float rpm() {
		return data.get(OrdinanceTelData.RPM) / 10.0F;
	}

	public boolean luff() {
		return data.get(OrdinanceTelData.YAW_AXIS) == 3;
	}

	public static int packAngle(int base, float deg) {
		int raw = Math.round(Mth.clamp(deg, -180.0F, 180.0F) * 10.0F) + 1800;
		return base + Mth.clamp(raw, 0, 3600);
	}

	public static int packSlew(float dps) {
		// down to 0.1: a boom runs 0.25..8 blocks/s (the turret clamps to its own 1..180 on the server)
		int raw = Math.round(Mth.clamp(dps, 0.1F, 180.0F) * 10.0F);
		return PACK_SLEW + Mth.clamp(raw, 0, 2000);
	}

	@Override
	public boolean clickMenuButton(Player player, int id) {
		if (player == null || player.level().isClientSide()) {
			return false;
		}
		if (com.yourname.radaraddon.turret.TurretFrames.ringAt(player.level(), pos) != null) return false;
		if (!(player.level().getBlockEntity(pos) instanceof OrdinanceTelBlockEntity tel)) {
			return false;
		}
		if (nestLocal != null) {
			return clickNest(tel, id);
		}
		if (id == BTN_ASSEMBLE) {
			tel.taov$assemble();
			return true;
		}
		if (id == BTN_DISASSEMBLE) {
			tel.taov$disassemble();
			return true;
		}
		if (id == BTN_FIRE) {
			tel.taov$fire(15, true);
			tel.taov$fire(0, true);
			return true;
		}
		if (id >= PACK_TARGET && id < PACK_SLEW) {
			tel.setTargetAngle((id - PACK_TARGET - 1800) / 10.0F);
			return true;
		}
		if (id >= PACK_SLEW && id < PACK_MIN) {
			tel.setSlewDegPerSec((id - PACK_SLEW) / 10.0F);
			return true;
		}
		if (id >= PACK_MIN && id < PACK_MAX) {
			float min = (id - PACK_MIN - 1800) / 10.0F;
			tel.setServo(tel.targetAngle(), tel.slewDegPerSec(), min, tel.maxAngle());
			return true;
		}
		if (id >= PACK_MAX && id < PACK_MAX + 4000) {
			float max = (id - PACK_MAX - 1800) / 10.0F;
			tel.setServo(tel.targetAngle(), tel.slewDegPerSec(), tel.minAngle(), max);
			return true;
		}
		return false;
	}

	private boolean clickNest(OrdinanceTelBlockEntity tel, int id) {
		if (id == BTN_ASSEMBLE) {
			return OrdinanceTelNestOps.nestAssemble(tel, nestLocal);
		}
		if (id == BTN_DISASSEMBLE) {
			return OrdinanceTelNestOps.nestDisassemble(tel, nestLocal);
		}
		if (id == BTN_FIRE) {
			tel.taov$fire(15, true);
			tel.taov$fire(0, true);
			return true;
		}
		if (id >= PACK_TARGET && id < PACK_SLEW) {
			OrdinanceTelNestOps.nestSetTarget(tel, nestLocal, (id - PACK_TARGET - 1800) / 10.0F);
			return true;
		}
		if (id >= PACK_SLEW && id < PACK_MIN) {
			OrdinanceTelNestOps.nestSetSlew(tel, nestLocal, (id - PACK_SLEW) / 10.0F);
			return true;
		}
		if (id >= PACK_MIN && id < PACK_MAX) {
			float min = (id - PACK_MIN - 1800) / 10.0F;
			OrdinanceTelNestOps.nestSetLimits(tel, nestLocal, min, OrdinanceTelNestOps.nestMax(tel, nestLocal));
			return true;
		}
		if (id >= PACK_MAX && id < PACK_MAX + 4000) {
			float max = (id - PACK_MAX - 1800) / 10.0F;
			OrdinanceTelNestOps.nestSetLimits(tel, nestLocal, OrdinanceTelNestOps.nestMin(tel, nestLocal), max);
			return true;
		}
		return false;
	}

	@Override
	public ItemStack quickMoveStack(Player player, int index) {
		return ItemStack.EMPTY;
	}

	@Override
	public boolean stillValid(Player player) {
		if (player == null || player.level() == null) {
			return false;
		}
		if (com.yourname.radaraddon.turret.TurretFrames.ringAt(player.level(), pos) != null) return false;
		return ShipBlockAccess.isPlayerNear(player, player.level(), pos, 12.0);
	}
}
