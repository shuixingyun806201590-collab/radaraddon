package com.yourname.radaraddon.logistics;

import com.yourname.radaraddon.campaign.LandingRules;
import com.yourname.radaraddon.campaign.CampaignBeach;
import com.yourname.radaraddon.campaign.LogisticsRoster;
import com.yourname.radaraddon.compat.taov.TaovAllyIff;
import com.yourname.radaraddon.vs2.FarCoordEntityGuard;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import static com.yourname.radaraddon.campaign.LandingRules.WAVE_TICKS;

/** One server-owned deployment per carrier wave. The supply pool remains the only ledger. */
public final class SeaLanding {
    private SeaLanding() {}
    private static final String PICKUP = "seaPickup";
    private static final int[][] PADS = {{0,0},{12,0},{-12,0},{0,12},{0,-12},
            {12,12},{-12,12},{12,-12},{-12,-12},{24,0},{-24,0},{0,24},{0,-24}};

    public static boolean tick(ServerLevel level, UUID sponsor, int x, int z, int radius, int sx, int sz) {
        return scan(level, sponsor, x, z, radius, sx, sz, true);
    }

    /** Also covers a carrier cooling down with its last squad still fighting on this beach. */
    public static boolean participating(ServerLevel level, UUID sponsor, int x, int z, int radius, int sx, int sz) {
        return scan(level, sponsor, x, z, radius, sx, sz, false);
    }

    private static boolean friendly(ServerLevel level, SupplyPost post, UUID sponsor) {
        if (post.owner.equals(sponsor)) return true;
        if (!(level.getPlayerByUUID(sponsor) instanceof ServerPlayer commander)
                || !commander.isAlive() || commander.isSpectator() || FarCoordEntityGuard.isForgeFakePlayer(commander)) return false;
        return level.getPlayerByUUID(post.owner) instanceof ServerPlayer owner && commander.isAlliedTo(owner)
                || TaovAllyIff.isFriendlyPlayer(level, post.ship, commander);
    }

    static boolean available(SupplyPost p, SupplyUnit u) {
        return u.parked() && (u.type() == 0 || u.type() == 1) && SupplyRules.carrierAllows(u.model, true)
                && !u.roster.hasUUID("lease") && !u.roster.getBoolean("lost")
                && (!u.roster.hasUUID("unit") || (u.id.equals(u.roster.getUUID("unit"))
                && u.roster.hasUUID("owner") && p.owner.equals(u.roster.getUUID("owner"))
                && u.model.equals(u.roster.getString("model"))));
    }

    static String readiness(ServerLevel l, SupplyPost post) {
        if(!post.sea() || !post.online())return "航母未就绪";
        if(!PostSites.groundReady(l,post))return "缺同舰军营核心";
        long remain=FastCd.deadline(l,post.nextLanding,WAVE_TICKS)-l.getGameTime();
        if(remain>0)return "波次冷却 "+((remain+19)/20)+" 秒";
        for(var u:post.pool.values())if(available(post,u))return "";
        return "驻留池无可投送陆军";
    }

    /** Run only on explicit orders. Reject stale unit IDs, untrusted city radii and cross-owner requests. */
    static String manual(ServerPlayer player, SupplyBook book, SupplyPost post, String key) {
        var l=player.serverLevel();
        if(!PostSites.live(l)||!l.getServer().isSameThread()||book.locked()||!post.owner.equals(player.getUUID())
                ||book.posts.get(post.id)!=post || !player.isAlive() || player.isSpectator()
                ||FarCoordEntityGuard.isForgeFakePlayer(player))return "无权下达登陆指令";
        String reason=readiness(l,post);
        if(!reason.isEmpty())return reason;
        String[] parts=key.split("\\|",-1);
        var unit=Supplies.find(post,parts[0]);
        if(unit==null||!available(post,unit))return "编制状态已变，请重新选择驻留陆军";
        Vec3 ship=post.world(l);
        if(ship==null)return "船体位置暂不可用";
        boolean picked=parts.length==3;
        int x=0,z=0;
        if(picked){
            try { x=Integer.parseInt(parts[1]);z=Integer.parseInt(parts[2]); }
            catch(NumberFormatException e){return "无效的岸线坐标";}
            if(Math.abs((long)x)>30_000_000 || Math.abs((long)z)>30_000_000)return "岸线超出世界范围";
        }else if(parts.length!=1)return "无效的登陆命令";
        var beach=CampaignBeach.current(l);
        boolean town=beach!=null && (!picked || beach.contains(x,z)) && friendly(l,post,beach.sponsor());
        int sx,sz;
        Vec3 from;
        if(town && LandingRules.inRange(ship.x,ship.z,beach.x(),beach.z(),beach.radius(),beach.shoreX(),beach.shoreZ())){
            sx=beach.shoreX();sz=beach.shoreZ();
            x=beach.x();z=beach.z();
            from=pad(l,sx,sz,post.landingAttempt);
        }else{
            if(picked&&!LandingRules.inRange(ship.x,ship.z,x,z,0,x,z))return "距岸超过 300 格";
            // Outside an operation require a real nearby shoreline. No chunk creation on a click.
            from=coast(l,ship,picked,x,z);
            if(from==null)return picked?"所选岸边无已加载的干地落脚点":"300 格内未找到已加载的干燥海岸，请靠岸或标点";
            sx=(int)Math.floor(from.x);sz=(int)Math.floor(from.z);
            x=sx;z=sz;
        }
        if(from==null)return "登陆区无已加载的干地落脚点";
        if(!Supplies.launch(l,post,unit,from,new Vec3(x+.5,from.y,z+.5))){
            post.landingAttempt++;
            return "落点被占或编制无法展开，未扣波次";
        }
        launched(book,post,unit,from,sx,sz,l.getGameTime());
        return "";
    }

    private static Vec3 coast(ServerLevel l,Vec3 at,boolean picked,int x,int z) {
        int count=picked?PADS.length:24*19;
        for(int i=0;i<count;i++){
            double angle=(i%24)*Math.PI/12;
            int radius=Math.min(300,16*(i/24+1));
            int tx=picked?x+PADS[i][0]:(int)Math.floor(at.x+radius*Math.cos(angle));
            int tz=picked?z+PADS[i][1]:(int)Math.floor(at.z+radius*Math.sin(angle));
            if(!LandingRules.inRange(at.x,at.z,tx,tz,0,tx,tz))continue;
            Vec3 pos=dry(l,tx,tz);
            if(pos==null || Math.abs(pos.y-l.getSeaLevel())>12)continue;
            for(int dir=0;dir<4;dir++){
                int wx=tx+(dir==0?16:dir==1?-16:0),wz=tz+(dir==2?16:dir==3?-16:0);
                var water=l.getChunkSource().getChunkNow(wx>>4,wz>>4);
                if(water!=null && water.getFluidState(new BlockPos(wx,l.getSeaLevel()-1,wz))
                        .is(net.minecraft.tags.FluidTags.WATER))return pos;
            }
        }
        return null;
    }

    private static boolean scan(ServerLevel level, UUID sponsor, int x, int z, int radius, int sx, int sz, boolean launch) {
        if (sponsor == null || !PostSites.live(level) || !level.getServer().isSameThread()) return false;
        var book = SupplyBook.get(level);
        if (book.locked()) return false;
        long now = level.getGameTime();
        for (var post : book.posts.values()) {
            if (!post.sea() || post.pool.isEmpty() || !PostSites.groundReady(level,post)) continue;
            Vec3 at = post.world(level);
            if (at == null || !LandingRules.inRange(at.x, at.z, x, z, radius, sx, sz) || !friendly(level, post, sponsor)) continue;
            if (launch && now < FastCd.deadline(level, post.nextLanding, WAVE_TICKS)) continue;
            int count = 0;
            for (var u : post.pool.values()) {
                if (u.type() != 0) continue;
                if (available(post,u)) count++;
                if (!launch && (count > 0 || onBeach(u, sx, sz))) return true;
            }
            if (!launch || count == 0) continue;
            // Rotate failed candidates and pads. Never retry a whole stockpile of blueprints in one tick.
            int attempt = post.landingAttempt++;
            int index = Math.floorMod(attempt, count);
            for (var u : post.pool.values()) {
                if (u.type() != 0 || !available(post,u) || index-- != 0) continue;
                Vec3 from = pad(level, sx, sz, attempt / count);
                if (from == null || !Supplies.launch(level, post, u, from, new Vec3(x + .5, from.y, z + .5))) break;
                launched(book, post, u, from, sx, sz, now);
                return true;
            }
        }
        return false;
    }

    static void launched(SupplyBook book, SupplyPost post, SupplyUnit u, Vec3 from, int sx, int sz, long now) {
        bind(u, from);
        var pickup = u.roster.getCompound(PICKUP);
        pickup.putInt("shoreX", sx);
        pickup.putInt("shoreZ", sz);
        // Several pairs of terminals may share one hull.
        for (var same : book.posts.values()) if (same.ship == post.ship) same.nextLanding = now + WAVE_TICKS;
        post.landingAttempt = 0;
        book.setDirty();
    }

    private static Vec3 pad(ServerLevel level, int sx, int sz, int attempt) {
        // Armor's exact footprint is checked by FriendlyArmorPad, foot squads by RemoteSquads.
        for (int i = 0; i < PADS.length; i++) {
            int[] offset = PADS[Math.floorMod(attempt + i, PADS.length)];
            int x = sx + offset[0], z = sz + offset[1];
            Vec3 pos=dry(level,x,z);
            if(pos!=null)return pos;
        }
        return null;
    }

    private static Vec3 dry(ServerLevel level,int x,int z) {
        var chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
        if (chunk == null) return null;
        int y = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, x & 15, z & 15);
        if (y < level.getMinBuildHeight() || y + 2 >= level.getMaxBuildHeight()) return null;
        BlockPos ground = new BlockPos(x, y, z);
        if (!level.getWorldBorder().isWithinBounds(ground) || !chunk.getFluidState(ground).isEmpty()
                || chunk.getBlockState(ground).is(BlockTags.LEAVES) || !chunk.getBlockState(ground.above()).isAir()
                || !chunk.getBlockState(ground.above(2)).isAir()) return null;
        return Vec3.atBottomCenterOf(ground.above());
    }

    // A pickup belongs to one sortie, never to a recycled slot or a subsequent radio order.
    static void bind(SupplyUnit u, Vec3 from) {
        var tag = new CompoundTag();
        tag.putUUID("lease", u.roster.getUUID("lease"));
        LogisticsRoster.position(tag, from);
        u.roster.put(PICKUP, tag);
        u.stay = true;
    }

    public static boolean deployed(CompoundTag state) {
        if (!state.hasUUID("lease")) return false;
        var tag = state.getCompound(PICKUP);
        return tag.hasUUID("lease") && state.getUUID("lease").equals(tag.getUUID("lease"));
    }

    static boolean onBeach(SupplyUnit u, int sx, int sz) {
        if (!deployed(u.roster) || !("ACTIVE".equals(u.state) || "RECALL".equals(u.state))) return false;
        var tag = u.roster.getCompound(PICKUP);
        return tag.contains("shoreX") && tag.contains("shoreZ") && tag.getInt("shoreX") == sx && tag.getInt("shoreZ") == sz;
    }

    static Vec3 pickup(SupplyPost p, SupplyUnit u) {
        var state = u.roster;
        if (!p.sea() || !deployed(state) || !state.hasUUID("owner") || !p.owner.equals(state.getUUID("owner"))
                || !state.hasUUID("unit") || !u.id.equals(state.getUUID("unit"))) return null;
        return LogisticsRoster.position(state.getCompound(PICKUP));
    }
}
