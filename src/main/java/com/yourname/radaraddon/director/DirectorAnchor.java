package com.yourname.radaraddon.director;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.Comparator;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** One in-process host lease. The client publishes only the newest point. All game mutations run on the server. */
@Mod.EventBusSubscriber(modid=RadarAddonMod.MOD_ID)
public final class DirectorAnchor implements DirectorTicketOps {
    public static final int DEFAULT_RADIUS=DirectorWindow.DEFAULT_RADIUS;
    private static final TicketType<ChunkPos> TYPE=TicketType.create("radaraddon_director",
            Comparator.comparingLong(ChunkPos::toLong),120);
    private static volatile DirectorAnchor active;
    private final DirectorWindow window=new DirectorWindow(this);
    private final MinecraftServer server;
    private final ResourceKey<Level> dimension;
    private final UUID owner;
    private volatile DirectorAim desired, ready;
    private volatile long heartbeat=System.nanoTime();
    private volatile String failure;
    private volatile String closing;
    private volatile boolean moved;
    private volatile int tickets, coverage;
    private ServerLevel level;
    private ServerPlayer player;
    private DirectorReturn origin;
    private int age;

    public DirectorAnchor(MinecraftServer server,UUID owner,ResourceKey<Level> dimension) {
        if(server==null || server.isDedicatedServer()) throw new IllegalArgumentException("仅限本地集成服");
        this.server=server;
        this.owner=owner;
        this.dimension=dimension;
    }

    public static int clamp(int r) { return DirectorWindow.clamp(r); }
    public static int activeChunks() { var a=active; return a==null ? 0 : a.tickets; }
    public static boolean following() { var a=active; return a!=null && a.moved; }
    public int coverage() { return coverage; }
    public String failure() { return failure; }
    public void heartbeat() { heartbeat=System.nanoTime(); }

    public void start() { server.execute(this::install); }
    public void close(String reason) {
        if(closing!=null) return;
        closing=reason;
        server.execute(()->release(reason));
    }

    /** A bounded mailbox, never a queue of camera frames. A tracking move requires a server acknowledgement. */
    public boolean focus(Vec3 p,int radius,boolean follow) {
        heartbeat();
        if(closing!=null) throw new IllegalStateException(failure==null ? "保活已结束" : failure);
        int r=clamp(radius);
        if(p==null || !Double.isFinite(p.x+p.y+p.z) || Math.abs(p.x)>29_999_000 ||
                Math.abs(p.z)>29_999_000 || Math.abs(p.y)>30_000_000)
            throw new IllegalArgumentException("保活焦点坐标无效");
        int cx=(int)Math.floor(p.x)>>4, cz=(int)Math.floor(p.z)>>4;
        var a=desired;
        if(a==null || a.follow()!=follow || a.cx()!=cx || a.cz()!=cz || a.radius()!=r ||
                follow && a.point().distanceToSqr(p)>36) {
            desired=a=new DirectorAim(p,cx,cz,r,follow);
        }
        return ready==a;
    }

    private void install() {
        if(closing!=null) return;
        player=server.getPlayerList().getPlayer(owner);
        if(player==null || !server.isSingleplayerOwner(player.getGameProfile()) ||
                player.serverLevel().dimension()!=dimension) {
            reject("仅允许本地世界所有者保活");
            return;
        }
        level=player.serverLevel();
        if(active!=null) active.release("replaced");
        active=this;
        update();
    }

    @Override public void put(int x,int z) {
        var chunk=new ChunkPos(x,z);
        level.getChunkSource().addRegionTicket(TYPE,chunk,DirectorWindow.DISTANCE,chunk,true);
    }
    @Override public void drop(int x,int z) {
        var chunk=new ChunkPos(x,z);
        level.getChunkSource().removeRegionTicket(TYPE,chunk,DirectorWindow.DISTANCE,chunk,true);
    }

    private void reject(String reason) {
        failure=reason;
        release(reason);
    }

    private void update() {
        try {
            if(closing!=null) { release(closing); return; }
            if(player.isRemoved() || !player.isAlive() || player.serverLevel()!=level ||
                    server.getPlayerList().getPlayer(owner)!=player) { reject("玩家已离开"); return; }
            if(System.nanoTime()-heartbeat>30_000_000_000L) { reject("导演保活心跳超时"); return; }
            if(moved && (!player.isSpectator() || player.getCamera()!=player || player.isPassenger())) {
                reject("旁观状态已变更"); return;
            }
            var a=desired;
            if(a==null) return;
            if(a!=ready) {
                var center=new ChunkPos(a.cx(),a.cz());
                int r=a.radius();
                if(!level.getWorldBorder().isWithinBounds(center) ||
                        VsPhysics.inShipyard(level,a.point())) {
                    reject("保活点位于世界边界外或 VS 船坞"); return;
                }
                int before=window.size();
                window.move(a.cx(),a.cz(),r);
                tickets=window.size();
                coverage=window.coverage();
                if(before==0 || ready!=null && (a.cx()!=ready.cx() || a.cz()!=ready.cz() || r!=ready.radius()))
                    RadarAddonMod.LOGGER.info("[DirectorAnchor] center={} radius={} tickets={} full={} follow={}",
                            center,r,tickets,coverage,a.follow());
                if(!a.follow() || follow(a)) ready=a;
            }
            if(++age%40==0) window.renew();
        } catch(RuntimeException ex) {
            RadarAddonMod.LOGGER.error("[DirectorAnchor] update failed",ex);
            reject("临时保活失败");
        }
    }

    private boolean follow(DirectorAim a) {
        var at=a.point();
        var chunks=level.getChunkSource();
        if(chunks.getChunkNow(a.cx(),a.cz())==null || !level.isPositionEntityTicking(BlockPos.containing(at))) return false;
        if(origin==null) {
            if(player.isPassenger() || player.isSleeping() || player.getCamera()!=player ||
                    !player.getShoulderEntityLeft().isEmpty() || !player.getShoulderEntityRight().isEmpty()) {
                reject("请先离开坐骑、床或观战视角，并放下肩宠"); return false;
            }
            origin=new DirectorReturn(player.position(),player.getDeltaMovement(),player.getYRot(),player.getXRot(),
                    player.gameMode.getGameModeForPlayer(),player.getAbilities().flying,player.fallDistance);
            if(!player.isSpectator()) player.setGameMode(GameType.SPECTATOR);
            if(!player.isSpectator()) { reject("未获准进入临时旁观模式"); return false; }
        }
        double y=Math.max(level.getMinBuildHeight()+2,Math.min(level.getMaxBuildHeight()-1,at.y+8));
        player.setDeltaMovement(Vec3.ZERO);
        player.fallDistance=0;
        // Use the existing connection. No dimension changes, post-teleport tickets or synchronous chunk creation.
        player.connection.teleport(at.x,y,at.z,player.getYRot(),player.getXRot());
        chunks.move(player);
        if(!moved) RadarAddonMod.LOGGER.info("[DirectorAnchor] following from={} mode={} to={} entityTicking=true",
                origin.position(),origin.mode(),player.position());
        moved=true;
        return true;
    }

    private void release(String reason) {
        closing=reason;
        if(active!=this) return;
        active=null;
        try {
            window.clear();
        } finally {
            tickets=window.size();
            coverage=window.coverage();
            moved=false;
            ready=null;
            if(origin!=null) restore();
            RadarAddonMod.LOGGER.info("[DirectorAnchor] released reason={} tickets={} full={} pos={} mode={}",
                    reason,tickets,coverage,player.position(),player.gameMode.getGameModeForPlayer());
            origin=null; player=null; level=null;
        }
    }

    private void restore() {
        Vec3 p=origin.position();
        try {
            if(player.isRemoved() || !player.isAlive()) return;
            if(player.serverLevel()==level) {
                player.connection.teleport(p.x,p.y,p.z,origin.yaw(),origin.pitch());
                level.getChunkSource().move(player);
            } else if(server.getLevel(dimension)==level && !player.isRemoved()) {
                player.teleportTo(level,p.x,p.y,p.z,origin.yaw(),origin.pitch());
            }
        } finally {
            if(player.gameMode.getGameModeForPlayer()!=origin.mode()) player.setGameMode(origin.mode());
            if(player.gameMode.getGameModeForPlayer()==origin.mode()) player.getAbilities().flying=origin.flying();
            else RadarAddonMod.LOGGER.error("[DirectorAnchor] game mode restore denied for {} expected={}",owner,origin.mode());
            player.onUpdateAbilities();
            player.setDeltaMovement(origin.velocity());
            if(!player.isRemoved() && player.connection.connection.isConnected())
                player.connection.send(new ClientboundSetEntityMotionPacket(player));
            player.fallDistance=origin.fallDistance();
        }
    }

    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent e) {
        var a=active;
        if(a!=null && e.phase==TickEvent.Phase.END && e.getServer()==a.server) a.update();
    }
    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent e) {
        var a=active;
        if(a!=null && e.getEntity()==a.player) a.release("logout");
    }
    @SubscribeEvent public static void clonePlayer(PlayerEvent.Clone e) {
        var a=active;
        if(a==null || e.getOriginal()!=a.player || !(e.getEntity() instanceof ServerPlayer copy)) return;
        // The replacement is not in the level yet. Restore its mode before vanilla sends respawn state.
        a.player=copy;
        if(a.origin!=null) {
            var o=a.origin;
            if(copy.serverLevel()==a.level)
                copy.moveTo(o.position().x,o.position().y,o.position().z,o.yaw(),o.pitch());
            copy.gameMode.changeGameModeForPlayer(o.mode());
            a.origin=null;
        }
        a.reject("玩家实体已替换");
    }
    @SubscribeEvent public static void dimension(PlayerEvent.PlayerChangedDimensionEvent e) {
        var a=active;
        if(a!=null && e.getEntity()==a.player) a.reject("维度变更");
    }
    @SubscribeEvent public static void unload(LevelEvent.Unload e) {
        var a=active;
        if(a!=null && e.getLevel()==a.level) a.release("unload");
    }
    @SubscribeEvent public static void stopping(ServerStoppingEvent e) {
        var a=active;
        if(a!=null && e.getServer()==a.server) a.release("server stop");
    }
}

record DirectorAim(Vec3 point,int cx,int cz,int radius,boolean follow) {}
record DirectorReturn(Vec3 position,Vec3 velocity,float yaw,float pitch,GameType mode,boolean flying,float fallDistance) {}
