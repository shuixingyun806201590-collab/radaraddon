package com.yourname.radaraddon.rcws;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.entity.AirborneFcrBlockEntity;
import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import com.yourname.radaraddon.block.entity.ModernCannonScopeBlockEntity;
import com.yourname.radaraddon.contraption.weapon.ContraptionWeapons;
import com.yourname.radaraddon.contraption.weapon.WeaponAddress;
import com.yourname.radaraddon.network.NetworkGuards;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;

public class RcwsStationMenu extends AbstractContainerMenu {
    private static final double REACH=8.0;
    private final BlockPos pos,scope;
    private final Player owner;
    private final WeaponAddress mounted;
    public RcwsStationMenu(int id,Inventory inventory,FriendlyByteBuf data) {
        this(id,inventory,data.readBlockPos(),data.readBlockPos(),readAddress(data));
    }
    private static WeaponAddress readAddress(FriendlyByteBuf data) {
        return data.readableBytes()>0&&data.readBoolean()?WeaponAddress.read(data):null;
    }
    public RcwsStationMenu(int id,Inventory inventory,BlockPos station,BlockPos scope) {this(id,inventory,station,scope,null);}
    public RcwsStationMenu(int id,Inventory inventory,BlockPos station,BlockPos scope,WeaponAddress mounted) {
        super(RadarAddonMod.RCWS_MENU.get(),id);
        owner=inventory.player;pos=station==null?BlockPos.ZERO:station.immutable();
        this.scope=scope==null?BlockPos.ZERO:scope.immutable();this.mounted=mounted;
    }
    public BlockPos pos(){return pos;}
    public BlockPos scopePos(){return scope;}
    public BlockPos getBlockPos(){return pos;}
    public WeaponAddress mountedAddress(){return mounted;}
    /** An exact entity UUID/local cell distinguishes two moving stations with the same original coordinates. */
    public boolean controls(RcwsStationBlockEntity station) {
        return owner.isAlive()&&(mounted!=null||pos.equals(station.getBlockPos()))&&stationOf(owner)==station&&stillValid(owner);
    }
    public RcwsStationBlockEntity stationOf(Player player) {
        if(player==null)return null;
        if(mounted!=null) {
            var mount=ContraptionWeapons.resolve(player.level(),mounted);
            return mount!=null&&mount.original().equals(pos)&&mount.blockEntity() instanceof RcwsStationBlockEntity station?station:null;
        }
        BlockEntity raw=ExistingBlockEntities.sensorAt(player.level(),pos);
        if(raw==null&&player instanceof net.minecraft.server.level.ServerPlayer sp)raw=ExistingBlockEntities.sensorFor(sp,pos);
        return raw instanceof RcwsStationBlockEntity station?station:null;
    }
    @Override public boolean stillValid(@NotNull Player player) {
        RcwsStationBlockEntity station=stationOf(player);
        if(mounted!=null)return station!=null&&!station.isRemoved()&&player.distanceToSqr(station.worldPoint(Vec3.atCenterOf(station.getBlockPos())))<=REACH*REACH;
        if(station==null)return player.level().isClientSide()&&NetworkGuards.isPlayerNear(player,player.level(),scope,NetworkGuards.DEFAULT_BLOCK_RANGE);
        if(station.getBlockState().getBlock() instanceof LegacyMgRcwsBlock&&pos.equals(scope))
            return player.distanceToSqr(station.worldPoint(Vec3.atCenterOf(station.getBlockPos())))<=REACH*REACH;
        Level yard=station.getLevel()!=null?station.getLevel():player.level();
        BlockEntity scopeBe=ExistingBlockEntities.sensorAt(yard,scope);
        if(scopeBe instanceof ModernCannonScopeBlockEntity be&&be.rcws()&&pos.equals(be.mountPos()))
            return player.distanceToSqr(scope.getX()+.5,scope.getY()+.5,scope.getZ()+.5)<=REACH*REACH;
        return station.getBlockState().getBlock() instanceof CannonTurretBlock&&podSeat(player,yard);
    }
    private boolean podSeat(Player player,Level yard) {
        BlockEntity seat=ExistingBlockEntities.sensorAt(yard,scope);
        if(seat==null)seat=ExistingBlockEntities.sensorAt(player.level(),scope);
        if(seat==null&&player instanceof net.minecraft.server.level.ServerPlayer sp)seat=ExistingBlockEntities.sensorFor(sp,scope);
        if(!(seat instanceof AirborneRadarBlockEntity)&&!(seat instanceof AirborneFcrBlockEntity))return false;
        return NetworkGuards.isPlayerNear(player,player.level(),scope,NetworkGuards.DEFAULT_BLOCK_RANGE);
    }
    @Override public void broadcastChanges() {
        super.broadcastChanges();
        if(owner instanceof net.minecraft.server.level.ServerPlayer sp) {
            RcwsStationBlockEntity station=stationOf(sp);
            if(station!=null){station.serviceAim();station.serviceSync();}
        }
    }
    @Override public @NotNull ItemStack quickMoveStack(@NotNull Player player,int index){return ItemStack.EMPTY;}
}
