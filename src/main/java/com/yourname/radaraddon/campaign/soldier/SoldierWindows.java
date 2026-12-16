package com.yourname.radaraddon.campaign.soldier;

import com.yourname.radaraddon.campaign.CampaignCitySiege;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.ForgeEventFactory;
import net.minecraftforge.event.entity.living.LivingDestroyBlockEvent;
import net.minecraftforge.common.MinecraftForge;

/** Scan one small portion of a squad's surroundings each tick. Only geometry is shared. */
public final class SoldierWindows {
    private static final Direction[] SIDES = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
    private SoldierWindows() {}

    static void survey(ServerLevel level, SoldierWorld world, SoldierDistrict district, Mob mob, long now) {
        if (!district.scan(mob.getBlockX(), mob.getBlockY(), mob.getBlockZ(), now)) return;
        if (district.windows.size() >= 96) return;
        int columns = SoldierPathBudget.flood(now, 144) / 12;
        if (columns == 0) return;
        int used = 0;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int n = 0; n < columns && district.cursor < 625 && district.windows.size() < 96; n++) {
            int index = (district.cursor++ * 219 + 312) % 625;
            int x = district.x + index % 25 - 12, z = district.z + index / 25 - 12;
            if (!world.loaded(x, z)) continue;
            if (level.dimension() == Level.OVERWORLD) {
                var house = CampaignCitySiege.houseAt(x,z);
                if (house != null && house.doorX == x && house.doorZ == z) {
                    Direction in = SIDES[Math.floorMod(house.facing + 2,4)];
                    int ix = x + in.getStepX(), iz = z + in.getStepZ();
                    if (CampaignCitySiege.houseAt(ix,iz) == house) {
                        for (int iy=house.doorY; iy<=house.doorY+1; iy++) {
                            if (world.standable(ix,iy,iz) && !world.open(ix,iy,iz)) {
                                district.windows.add(new int[]{ix,iy,iz,0,0});
                                break;
                            }
                        }
                    }
                }
            }
            for (int y = district.y - 3; y <= district.y + 8; y++) {
                used++;
                if (!world.solid(x, y, z)) continue;
                BlockState aperture = level.getBlockState(p.set(x, y + 1, z));
                if (!glass(aperture) && !aperture.isAir()) continue;
                if (aperture.isAir() && !world.solid(x, y + 2, z) && !world.solid(x, y + 3, z)) continue;
                for (Direction side : SIDES) {
                    int dx = side.getStepX(), dz = side.getStepZ();
                    int ix = x - dx, iz = z - dz;
                    if (!world.loaded(x + dx, z + dz) || !world.standable(ix, y, iz) || world.open(ix, y, iz)
                            || !level.getBlockState(p.set(x + dx, y + 1, z + dz)).isAir()) continue;
                    district.windows.add(new int[]{ix, y, iz, dx, dz});
                    break;
                }
            }
        }
        SoldierPathBudget.usedFlood(now, used);
    }

    private static boolean glass(BlockState s) {
        return s.is(Blocks.GLASS) || s.is(Blocks.GLASS_PANE);
    }

    // Zero direction denotes a post just inside a planned doorway. It never breaks a block.
    static boolean interior(int[] spot) { return spot[3] == 0 && spot[4] == 0; }

    static long building(int[] spot) {
        var house = CampaignCitySiege.houseAt(spot[0],spot[2]);
        return house == null ? SoldierDistrict.key(spot[0],spot[2]) : SoldierDistrict.key(house.doorX,house.doorZ);
    }

    static BlockPos pane(int[] spot) {
        return new BlockPos(spot[0]+spot[3], spot[1]+1, spot[2]+spot[4]);
    }

    static Vec3 point(int[] spot) {
        return new Vec3(spot[0]+.5, spot[1], spot[2]+.5);
    }

    static boolean valid(ServerLevel level, SoldierWorld world, int[] spot) {
        if (interior(spot)) return world.standable(spot[0],spot[1],spot[2])
                && CampaignCitySiege.houseAt(spot[0],spot[2]) != null;
        BlockPos window = pane(spot);
        if (!world.loaded(window.getX(), window.getZ()) || !world.standable(spot[0],spot[1],spot[2])
                || !world.solid(window.getX(), window.getY()-1, window.getZ())) return false;
        BlockState state = level.getBlockState(window);
        return state.isAir() || glass(state) && level.dimension() == Level.OVERWORLD && CampaignCitySiege.plannedWindow(window, state.is(Blocks.GLASS_PANE));
    }

    static int[] choose(ServerLevel level, SoldierWorld world, SoldierBody body, SoldierSquad squad, Vec3 watch,
                        int[] rejected, long now) {
        if (squad.district.windows.isEmpty() || !SoldierPathBudget.cover(now)) return null;
        int[] best = null;
        double highest = -Double.MAX_VALUE;
        for (int[] spot : squad.district.windows) {
            if (spot == rejected || !squad.claims.free(spot[0]+.5,spot[1],spot[2]+.5,body.member(),now)) continue;
            Vec3 here = point(spot);
            Vec3 delta = watch.subtract(here);
            double distance = here.distanceTo(body.mob().position());
            double alignment = (delta.x*spot[3]+delta.z*spot[4]) / Math.max(1,delta.horizontalDistance());
            if (distance > 20 || !interior(spot) && !fits(spot, watch)) continue;
            if (body.mob() instanceof FriendlySoldier ally && ally.hold != null
                    && Math.hypot(here.x-body.goalX(),here.z-body.goalZ()) > 8) continue;
            double gain = body.hasGoal() ? squad.district.priority(building(spot),body.member(), spot[0],spot[2],body.goalX(),body.goalZ(),now) : 0;
            double score = alignment*8 - distance*.42 + gain + Math.min(4, (spot[1]-body.mob().getY())*.65);
            if (score > highest && score > -10 && valid(level, world, spot)) {
                highest = score;
                best = spot;
            }
        }
        return best;
    }

    private static boolean fits(int[] spot, Vec3 watch) {
        Vec3 delta = watch.subtract(point(spot).add(0,1.4,0));
        double d = delta.x*spot[3]+delta.z*spot[4];
        if (d < 3 || Math.abs(delta.x*spot[4]-delta.z*spot[3]) * 1.51 > .49*d) return false;
        double y = 1.4 + delta.y * 1.51 / d;
        return y > 1.03 && y < 1.96;
    }

    /** The ray beyond the pane must be clear. Do not ignore another pane, sill or adjacent wall. */
    static boolean sight(ServerLevel level, int[] spot, Vec3 watch) {
        if (interior(spot)) return true;
        if (!fits(spot,watch)) return false;
        Vec3 from = point(spot).add(0,1.4,0);
        Vec3 delta = watch.subtract(from);
        double d = delta.x*spot[3]+delta.z*spot[4];
        Vec3 outside = from.add(delta.scale(1.51/d));
        if (!SoldierGrenadeWorld.loaded(level, from, watch, 1)) return false;
        var hit = SoldierGrenadeWorld.clip(level, outside, watch);
        return hit != null && (hit.miss() || hit.location() != null && hit.location().distanceToSqr(watch) < .16);
    }

    static boolean open(ServerLevel level, Mob mob, int[] spot) {
        return open(level,mob,spot,state->glass(state) && CampaignCitySiege.plannedWindow(pane(spot),state.is(Blocks.GLASS_PANE)));
    }

    public static boolean open(ServerLevel level, Mob mob, int[] spot,
                               java.util.function.Predicate<BlockState> planned) {
        return openPanels(level,mob,spot,1,1,(p,b)->planned.test(b));
    }

    /** Check both positions and both protection events before altering a two-block opening. */
    public static boolean openPanels(ServerLevel level,Mob mob,int[] spot,int bottom,int count,
                                     java.util.function.BiPredicate<BlockPos,BlockState> planned) {
        if(interior(spot))return true;
        if(bottom<0 || bottom>1 || count<1 || count>2 || Math.abs(spot[3])+Math.abs(spot[4])!=1)return false;
        BlockPos first=pane(spot).offset(0,bottom-1,0);
        if(!level.hasChunkAt(first) || mob.position().distanceToSqr(point(spot))>.8)return false;
        BlockState[] states=new BlockState[count];
        boolean changed=false;
        for(int i=0;i<count;i++){
            BlockPos at=first.above(i);
            BlockState state=states[i]=level.getBlockState(at);
            if(!level.getWorldBorder().isWithinBounds(at))return false;
            if(state.isAir())continue;
            if(level.dimension()!=Level.OVERWORLD || !(glass(state) || state.is(Blocks.GRAY_STAINED_GLASS_PANE))
                    || !planned.test(at,state) || !ForgeEventFactory.getMobGriefingEvent(level,mob)
                    || !state.canEntityDestroy(level,at,mob)
                    || MinecraftForge.EVENT_BUS.post(new LivingDestroyBlockEvent(mob,at,state)))return false;
            changed=true;
        }
        if(!changed)return true;
        if(!level.hasChunkAt(first))return false;
        for(int i=0;i<count;i++)if(!level.getBlockState(first.above(i)).equals(states[i]))return false;
        mob.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
        for(int i=count-1;i>=0;i--){
            BlockPos at=first.above(i);
            BlockState live=level.getBlockState(at);
            if(!live.isAir() && (states[i].isAir() || !live.is(states[i].getBlock()) ||
                    !planned.test(at,live) || !level.destroyBlock(at,false,mob)))return false;
        }
        return true;
    }
}
