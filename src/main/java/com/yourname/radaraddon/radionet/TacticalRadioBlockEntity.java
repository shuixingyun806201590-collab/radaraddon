package com.yourname.radaraddon.radionet;

import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

public class TacticalRadioBlockEntity extends BlockEntity {

    private int iffCode;
    private String callsign = "";
    private int tick;

    public TacticalRadioBlockEntity(BlockPos pos, BlockState state) {
        super(RadarAddonMod.TACTICAL_RADIO_BE.get(), pos, state);
    }

    public int getIffCode() {
        return iffCode;
    }

    public String getCallsign() {
        return callsign == null ? "" : callsign;
    }

    public void setIffCode(int code) {
        setIffCode(code, null);
    }

    public void setIffCode(int code, @Nullable ServerPlayer player) {
        this.iffCode = IffRegistry.clamp(code);
        setChanged();
        if (level instanceof ServerLevel sl && VS2ReflectionHelper.isVS2Present()) {
            Object ship = VS2ReflectionHelper.getShipManagingPos(sl, worldPosition);
            if (ship != null) {
                long id = VS2ReflectionHelper.getShipId(ship);
                if (id != 0L) {
                    IffRegistry.setByPlayer(sl, id, iffCode, "tacticalradio@ship=" + id, player);
                }
            }
        }
        publish();
    }

    public void setCallsign(String name) {
        this.callsign = name == null ? "" : name;
        setChanged();
        publish();
    }

    public void serverTick() {
        if (!(level instanceof ServerLevel sl) || !VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return;
        tick++;
        if (tick == 1 || tick % 20 == 0) {
            rebindShipIff();
            publish();
        }
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel sl && VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
            publish();
        }
    }

    @Override
    public void setRemoved() {
        if (level != null) RadioNetIndex.remove(level, worldPosition);
        super.setRemoved();
    }

    private void rebindShipIff() {
        if (!(level instanceof ServerLevel sl)) return;
        if (!VS2ReflectionHelper.isVS2Present()) return;
        Object ship = VS2ReflectionHelper.getShipManagingPos(sl, worldPosition);
        if (ship == null) return;
        long id = VS2ReflectionHelper.getShipId(ship);
        if (id == 0L) return;
        int adopted = IffRegistry.adopt(sl, id, iffCode, "tacticalradio@ship=" + id);
        if (adopted != iffCode) {
            iffCode = adopted;
            setChanged();
        }
    }

    private void publish() {
        if (!(level instanceof ServerLevel sl) || !VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return;
        RadioStationSnap s = new RadioStationSnap();
        s.pos = worldPosition.immutable();
        s.iff = iffCode;
        s.callsign = callsign == null ? "" : callsign;
        Vec3 w = VsShipCache.getBlockWorldPos(sl, worldPosition);
        s.wx = w.x;
        s.wy = w.y;
        s.wz = w.z;
        if (VS2ReflectionHelper.isVS2Present()) {
            Object ship = VS2ReflectionHelper.getShipManagingPos(sl, worldPosition);
            if (ship != null) {
                s.shipId = VS2ReflectionHelper.getShipId(ship);
                s.shipSlug = VS2ReflectionHelper.getShipSlug(ship);
            }
        }
        RadioNetIndex.put(sl, s);
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putInt("IffCode", iffCode);
        tag.putString("Callsign", callsign == null ? "" : callsign);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        iffCode = IffRegistry.clamp(tag.getInt("IffCode"));
        callsign = tag.getString("Callsign");
        if (callsign == null) callsign = "";
    }
}
