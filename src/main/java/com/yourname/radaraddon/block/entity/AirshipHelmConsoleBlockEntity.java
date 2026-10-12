package com.yourname.radaraddon.block.entity;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.compat.create.CreateKineticPower;
import com.yourname.radaraddon.menu.AirshipHelmMenu;
import com.yourname.radaraddon.ship.AirshipForceBus;
import com.yourname.radaraddon.ship.AirshipFormationBus;
import com.yourname.radaraddon.ship.AirshipRotorScan;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VSCompat;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

public class AirshipHelmConsoleBlockEntity extends BlockEntity implements MenuProvider {

    public static final float POWER_WARN_THRESH = 0.35f;

    private final SimpleContainerData data = new SimpleContainerData(AirshipHelmMenu.DATA_COUNT);
    private long cachedShipId;
    private int refresh;
    private double targetAltitude = 80.0;
    private boolean altitudeAuto = false;
    private int lastAllAutoCount;
    private int formationChannel;
    /** 红石边沿（不存盘） */
    public boolean wasTopPowered;
    public boolean wasBottomPowered;

    public AirshipHelmConsoleBlockEntity(BlockPos pos, BlockState state) {
        super(RadarAddonMod.AIRSHIP_HELM_CONSOLE_ENTITY.get(), pos, state);
    }

    public static void tick(Level level, BlockPos pos, BlockState state, AirshipHelmConsoleBlockEntity be) {
        if (level.isClientSide) return;
        be.refresh++;
        Object ship = null;
        if (be.refresh >= 5) {
            be.refresh = 0;
            ship = VsPhysics.shipAt(level, pos);
            be.cachedShipId = ship == null ? 0L : VS2ReflectionHelper.getShipId(ship);
        } else if (be.cachedShipId > 0L) {
            ship = VsPhysics.shipAt(level, pos);
        }
        if (be.cachedShipId > 0L) {
            AirshipForceBus.setAltitudeTarget(be.cachedShipId, ship, be.targetAltitude);
            AirshipForceBus.setAltitudeAuto(be.cachedShipId, ship, be.altitudeAuto);
            AirshipFormationBus.join(be.cachedShipId, be.formationChannel);
            AirshipFormationBus.tickFollower(be.cachedShipId, ship);
            // 航向保持 → 写入总线 + TAOV 战舰舵；对准返回 0 清舵，NaN 表示未启用
            double hdgPivot = AirshipForceBus.tickHeadingHold(be.cachedShipId, ship);
            if (!Double.isNaN(hdgPivot) && level instanceof ServerLevel sl) {
                com.yourname.radaraddon.ship.ShipBridgeControls.applyPivot(sl, pos, hdgPivot);
            }
        }
        be.syncData();
    }

    private void syncData() {
        float[] cmd = AirshipForceBus.peekCommands(cachedShipId);
        float[] alt = AirshipForceBus.peekAltitude(cachedShipId);
        AirshipForceBus.Snapshot snap = AirshipForceBus.serverPeek(cachedShipId);
        float power = snap == null ? 0f : snap.power;
        boolean over = CreateKineticPower.overStressedAt(level, worldPosition);
        boolean powerWarn = cachedShipId > 0L && (over || (snap != null && snap.rotors > 0 && power < POWER_WARN_THRESH));

        data.set(AirshipHelmMenu.DATA_THRUST, Math.round(cmd[0] * 1000f));
        data.set(AirshipHelmMenu.DATA_PIVOT, Math.round(cmd[1] * 1000f));
        data.set(AirshipHelmMenu.DATA_POWER, Math.round(power * 1000f));
        data.set(AirshipHelmMenu.DATA_LIFT_KN, snap == null ? 0 : Math.round(snap.liftKN));
        data.set(AirshipHelmMenu.DATA_THRUST_KN, snap == null ? 0 : Math.round(snap.thrustKN));
        data.set(AirshipHelmMenu.DATA_ROTORS, snap == null ? 0 : snap.rotors);
        data.set(AirshipHelmMenu.DATA_CONNECTED, cachedShipId > 0L ? 1 : 0);
        data.set(AirshipHelmMenu.DATA_TARGET_ALT, (int) Math.round(targetAltitude * 10));
        double cur = alt[1];
        if (snap != null && snap.currentAlt != 0f) cur = snap.currentAlt;
        data.set(AirshipHelmMenu.DATA_CURRENT_ALT, (int) Math.round(cur * 10));
        data.set(AirshipHelmMenu.DATA_ALT_AUTO, altitudeAuto ? 1 : 0);
        data.set(AirshipHelmMenu.DATA_ALT_FORCE_KN, Math.round(alt[3]));
        float col = AirshipForceBus.peekCollective(cachedShipId);
        boolean driving = col >= 0f;
        data.set(AirshipHelmMenu.DATA_COLLECTIVE, driving ? Math.round(col * 1000f)
                : (snap != null && snap.collective >= 0f ? Math.round(snap.collective * 1000f) : 0));
        data.set(AirshipHelmMenu.DATA_AUTO_ROTORS, snap == null ? 0 : snap.autoRotors);
        data.set(AirshipHelmMenu.DATA_COLLECTIVE_ON, driving || (snap != null && snap.collective >= 0f) ? 1 : 0);
        data.set(AirshipHelmMenu.DATA_POWER_WARN, powerWarn ? 1 : 0);
        data.set(AirshipHelmMenu.DATA_OVERSTRESS, over ? 1 : 0);
        data.set(AirshipHelmMenu.DATA_LIFT_MARGIN, snap == null ? 0 : Math.round(snap.liftMargin * 100f));
        data.set(AirshipHelmMenu.DATA_ECCENTRICITY, snap == null ? 0 : Math.round(snap.eccentricity * 10f));
        data.set(AirshipHelmMenu.DATA_STRESS_SU, snap == null ? 0 : Math.round(snap.stressSU));
        data.set(AirshipHelmMenu.DATA_STABILIZE, snap == null || snap.stabilize ? 1 : 0);
        data.set(AirshipHelmMenu.DATA_BOOST, snap != null && snap.boost ? 1 : 0);
        data.set(AirshipHelmMenu.DATA_INTEGRITY, snap == null ? 1000 : Math.round(snap.integrityAvg * 1000f));
        data.set(AirshipHelmMenu.DATA_MANUAL_COLL, AirshipForceBus.hasManualCollective(cachedShipId) ? 1 : 0);
        data.set(AirshipHelmMenu.DATA_FORM_CH, formationChannel);
        data.set(AirshipHelmMenu.DATA_PITCH_CMD, Math.round(cmd.length > 2 ? cmd[2] * 1000f : 0));
        data.set(AirshipHelmMenu.DATA_ROLL_CMD, Math.round(cmd.length > 3 ? cmd[3] * 1000f : 0));
        Object shipObj = level != null ? VsPhysics.shipAt(level, worldPosition) : null;
        float[] att = AirshipForceBus.peekAttitudeDeg(shipObj);
        data.set(AirshipHelmMenu.DATA_ATT_PITCH, Math.round(att[0] * 10f));
        data.set(AirshipHelmMenu.DATA_ATT_ROLL, Math.round(att[1] * 10f));
        data.set(AirshipHelmMenu.DATA_ATT_HEADING, Math.round(att[2] * 10f));
        double hdgTgt = AirshipForceBus.peekHeadingTarget(cachedShipId);
        data.set(AirshipHelmMenu.DATA_HDG_TGT,
                Double.isNaN(hdgTgt) ? -1 : Math.round((float) hdgTgt * 10f));
        data.set(AirshipHelmMenu.DATA_GYRO_ON, AirshipForceBus.hasActiveGyro(cachedShipId) ? 1 : 0);
    }

    public void setAltitudeTarget(double y) {
        targetAltitude = Mth.clamp(y, AirshipForceBus.ALT_MIN, AirshipForceBus.ALT_MAX);
        if (cachedShipId > 0L && level != null) {
            Object ship = VsPhysics.shipAt(level, worldPosition);
            AirshipForceBus.setAltitudeTarget(cachedShipId, ship, targetAltitude);
            if (formationChannel > 0) {
                AirshipFormationBus.publishAltitude(formationChannel, targetAltitude, ship);
            }
        }
        setChanged();
    }

    public void adjustAltitude(double delta) {
        setAltitudeTarget(targetAltitude + delta);
    }

    public void setAltitudeAuto(boolean on) {
        altitudeAuto = on;
        setChanged();
    }

    public void toggleAltitudeAuto() {
        setAltitudeAuto(!altitudeAuto);
    }

    public void holdAltitudeHere() {
        Object ship = level != null ? VsPhysics.shipAt(level, worldPosition) : null;
        if (ship != null) {
            double y = VSCompat.getShipCenterY(ship);
            if (Double.isFinite(y)) targetAltitude = y;
        }
        altitudeAuto = true;
        setChanged();
    }

    public void setFormationChannel(int ch) {
        formationChannel = Mth.clamp(ch, 0, 15);
        if (cachedShipId > 0L) {
            AirshipFormationBus.join(cachedShipId, formationChannel);
        }
        setChanged();
    }

    public int getFormationChannel() {
        return formationChannel;
    }

    public int enableAllRotorsAuto() {
        if (!(level instanceof ServerLevel sl)) return 0;
        lastAllAutoCount = AirshipRotorScan.enableAllAuto(sl, worldPosition);
        setChanged();
        return lastAllAutoCount;
    }

    public int lastAllAutoCount() {
        return lastAllAutoCount;
    }

    public long shipId() {
        return cachedShipId;
    }

    public double getTargetAltitude() {
        return targetAltitude;
    }

    public double getCurrentAltitude() {
        float[] alt = AirshipForceBus.peekAltitude(cachedShipId);
        AirshipForceBus.Snapshot snap = AirshipForceBus.serverPeek(cachedShipId);
        if (snap != null && snap.currentAlt != 0f) return snap.currentAlt;
        return alt[1];
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putDouble("TargetAlt", targetAltitude);
        tag.putBoolean("AltAuto", altitudeAuto);
        tag.putInt("FormCh", formationChannel);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        targetAltitude = tag.contains("TargetAlt") ? tag.getDouble("TargetAlt") : 80.0;
        targetAltitude = Mth.clamp(targetAltitude, AirshipForceBus.ALT_MIN, AirshipForceBus.ALT_MAX);
        altitudeAuto = tag.getBoolean("AltAuto");
        formationChannel = tag.contains("FormCh") ? Mth.clamp(tag.getInt("FormCh"), 0, 15) : 0;
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.radaraddon.airship_helm_console");
    }

    @Nullable
    @Override
    public AbstractContainerMenu createMenu(int id, Inventory inv, Player player) {
        syncData();
        return new AirshipHelmMenu(id, worldPosition, data);
    }
}
