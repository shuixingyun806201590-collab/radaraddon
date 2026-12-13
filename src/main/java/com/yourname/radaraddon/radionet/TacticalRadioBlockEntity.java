package com.yourname.radaraddon.radionet;

import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

public class TacticalRadioBlockEntity extends BlockEntity {

    private int iffCode;
    private String callsign = "";
    private int tick;

    public TacticalRadioBlockEntity(BlockPos pos, BlockState state) {
        this(RadarAddonMod.TACTICAL_RADIO_BE.get(), pos, state);
    }

    /** BP-1：放在地上的背负电台沿用同一套电台站逻辑，只是方块实体类型不同。 */
    protected TacticalRadioBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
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

    /**
     * BP-1：背负电台放成方块时带上物品里的 IFF / 代号。不经 {@code setByPlayer} 改船 IFF：在船上按船现有 IFF 采纳（同读档）；
     * 新网里代号已被占用就不带代号。
     */
    public void restore(int iff, String cs) {
        this.iffCode = IffRegistry.clamp(iff);
        this.callsign = cs == null ? "" : cs;
        setChanged();
        rebindShipIff();
        if (level instanceof ServerLevel sl && !this.callsign.isEmpty()
                && RadioNetOps.callsignTaken(sl, iffCode, this.callsign, worldPosition)) {
            this.callsign = "";
        }
        publish();
    }

    private java.util.UUID builder;
    private long began,lastPulse,shownAt;
    private int step,shown;
    public double campProgress(){
        return level!=null && level.getGameTime()-shownAt<=10?shown/600d:0;
    }
    @Override public boolean triggerEvent(int id,int value){
        if(id==93 && level!=null){shown=value*4;shownAt=level.getGameTime();return true;}
        return super.triggerEvent(id,value);
    }
    public void buildCamp(ServerPlayer p){
        com.yourname.radaraddon.campaign.soldier.SquadCamp.build(this,p);
    }
    public void pulse(ServerPlayer p,ServerLevel l){
        long now=l.getGameTime();
        if(builder!=null&&now-lastPulse<=8){
            if(!builder.equals(p.getUUID())||now==lastPulse)return;
        }else{
            builder=p.getUUID();began=now;step=0;
            com.yourname.radaraddon.vehicle.wheel.TrackDamageFx.repairStart(l,net.minecraft.world.phys.Vec3.atCenterOf(worldPosition));
        }
        lastPulse=now;
        int elapsed=(int)(now-began);
        l.blockEvent(worldPosition,getBlockState().getBlock(),93,Math.min(600,elapsed)/4);
        if(elapsed>=600){
            builder=null;
            com.yourname.radaraddon.campaign.soldier.SquadCamp.complete(this,p,l);
        }else if(elapsed>=step*8){
            com.yourname.radaraddon.vehicle.wheel.TrackDamageFx.repairTick(l,worldPosition,net.minecraft.world.phys.Vec3.atCenterOf(worldPosition),step++);
        }
    }

    public void serverTick() {
        if (!(level instanceof ServerLevel sl) || !VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return;
        tick++;
        if(getBlockState().getBlock() instanceof com.yourname.radaraddon.block.TacticalRadioBlock
                && getBlockState().getValue(com.yourname.radaraddon.block.TacticalRadioBlock.PACK)){
            if(tick%20==0)com.yourname.radaraddon.campaign.soldier.SquadCamp.tick(this,sl);
            return;
        }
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
        if(getBlockState().getBlock() instanceof com.yourname.radaraddon.block.TacticalRadioBlock
                && getBlockState().getValue(com.yourname.radaraddon.block.TacticalRadioBlock.PACK))return;
        RadioStationPublish.put(sl, worldPosition, iffCode, callsign);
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
