package com.yourname.radaraddon;

import com.yourname.radaraddon.fleet.FleetRackKinds;
import com.yourname.radaraddon.ordnance.OrdinanceKind;
import com.yourname.radaraddon.ordnance.OrdinanceLaunch;
import com.yourname.radaraddon.bread.block.AntiairmissilelauncherblockBlock;
import com.yourname.radaraddon.bread.block.AntiairmissilelauncherleftBlock;
import com.yourname.radaraddon.bread.block.AntiairmissilelauncherrightBlock;
import com.yourname.radaraddon.bread.block.AntitankemissilelauncherBlock;
import com.yourname.radaraddon.bread.block.MixedmissilelauncherH1Block;
import com.yourname.radaraddon.bread.block.AgmMissile1rackBlock;
import com.yourname.radaraddon.bread.block.TvGuidedMissileRackBlock;
import com.yourname.radaraddon.bread.block.entity.CountermeasurelauncherBlockEntity;
import com.yourname.radaraddon.bread.cannon.AaLauncherAmmo;
import com.yourname.radaraddon.bread.cannon.AntiairLauncherTriad;
import com.yourname.radaraddon.bread.cannon.CountermeasureLauncherOps;
import com.yourname.radaraddon.bread.cannon.MountableAaLauncher;
import com.yourname.radaraddon.bread.cannon.MountedAntiairLauncherContraption;
import com.yourname.radaraddon.bread.procedures.Anti_air_missile_launcher_second_fireProcedure;
import com.yourname.radaraddon.bread.procedures.AntiairmissilelaunchergoProcedure;
import com.yourname.radaraddon.cannon.CannonScopeAim;
import com.yourname.radaraddon.cannon.FcrAaSlewBridge;
import com.yourname.radaraddon.ordnance.OrdinanceTelFcr;
import com.yourname.radaraddon.bread.block.AgmMissile2rackBlock;
import com.yourname.radaraddon.bread.block.AgmMissile3rackBlock;
import com.yourname.radaraddon.bread.block.AgmMissile4rackBlock;
import com.yourname.radaraddon.bread.block.AGMmissilemixedRACKBlock;
import com.yourname.radaraddon.bread.block.CloseMissile1rackBlock;
import com.yourname.radaraddon.bread.block.CloseMissile2rackBlock;
import com.yourname.radaraddon.bread.block.CruisemissilerackBlock;
import com.yourname.radaraddon.bread.block.EarthpenetratorbombrackBlock;
import com.yourname.radaraddon.bread.block.FarMissile1rackBlock;
import com.yourname.radaraddon.bread.block.FarMissile2rackBlock;
import com.yourname.radaraddon.bread.block.ArmMissilerackBlock;
import com.yourname.radaraddon.bread.block.Groundmissile1Block;
import com.yourname.radaraddon.bread.block.Groundmissile2Block;
import com.yourname.radaraddon.bread.block.Groundmissile3Block;
import com.yourname.radaraddon.bread.block.Jdam1rackBlock;
import com.yourname.radaraddon.bread.block.Jdam2rackBlock;
import com.yourname.radaraddon.bread.block.GlidebombrackBlock;
import com.yourname.radaraddon.bread.block.Mixedglidebomb1Block;
import com.yourname.radaraddon.bread.block.Mixedglidebomb2Block;
import com.yourname.radaraddon.bread.block.Mixedglidebomb3Block;
import com.yourname.radaraddon.bread.block.Mixedjdamrack1Block;
import com.yourname.radaraddon.bread.block.Mixedjdamrack2Block;
import com.yourname.radaraddon.bread.block.Mixedjdamrack3Block;
import com.yourname.radaraddon.bread.block.MissilerackBlock;
import com.yourname.radaraddon.bread.block.Lmur305RackBlock;
import com.yourname.radaraddon.bread.block.Missile2rackBlock;
import com.yourname.radaraddon.bread.block.MixedrackBlock;
import com.yourname.radaraddon.bread.block.Mixedracklasermissile1Block;
import com.yourname.radaraddon.bread.block.Mixedracklasermissile2Block;
import com.yourname.radaraddon.bread.block.Mixedracklasermissile3Block;
import com.yourname.radaraddon.bread.block.Mixedracklasermissile4Block;
import com.yourname.radaraddon.bread.block.BombrackBlock;
import com.yourname.radaraddon.bread.block.ClusterBombrackBlock;
import com.yourname.radaraddon.bread.block.FireBombrackBlock;
import com.yourname.radaraddon.bread.block.GasbombrackBlock;
import com.yourname.radaraddon.bread.block.FarRocketPylonBlock;
import com.yourname.radaraddon.bread.block.LittleBombRackBlock;
import com.yourname.radaraddon.bread.block.AtgmMixedLauncherBlock;
import com.yourname.radaraddon.bread.cannon.FarRocketOps;
import com.yourname.radaraddon.bread.block.HighresistancebombrackBlock;
import com.yourname.radaraddon.bread.block.MediumBombrackBlock;
import com.yourname.radaraddon.bread.block.MixedbombrackBlock;
import com.yourname.radaraddon.bread.block.Mixedmediumbombrack1Block;
import com.yourname.radaraddon.bread.block.Mixedmediumbombrack2Block;
import com.yourname.radaraddon.bread.block.Mixedmediumbombrack3Block;
import com.yourname.radaraddon.bread.block.NuclearbombrackBlock;
import com.yourname.radaraddon.bread.block.NuclearcruisemissilerackBlock;
import com.yourname.radaraddon.bread.block.RackBlock;
import com.simibubi.create.content.contraptions.Contraption;
import com.yourname.radaraddon.bread.cannon.ContraptionRackAccess;
import com.yourname.radaraddon.bread.cannon.MountedRackContraption;
import com.yourname.radaraddon.bread.cannon.RocketpodOps;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlocks;
import com.yourname.radaraddon.bread.procedures.AgmMissilerackgoProcedure;
import com.yourname.radaraddon.bread.procedures.TvGuidedMissilerackgoProcedure;
import com.yourname.radaraddon.bread.procedures.AgmmissilemixedrackgoProcedure;
import com.yourname.radaraddon.bread.procedures.CloseMissile1rackgoProcedure;
import com.yourname.radaraddon.bread.procedures.CruisemissilerackgoProcedure;
import com.yourname.radaraddon.bread.procedures.EarthpenetratorBombrackgoProcedure;
import com.yourname.radaraddon.bread.procedures.FarMissile1rackgoProcedure;
import com.yourname.radaraddon.bread.procedures.ArmMissilerackgoProcedure;
import com.yourname.radaraddon.bread.procedures.Groundmissile1goProcedure;
import com.yourname.radaraddon.bread.procedures.Groundmissile2goProcedure;
import com.yourname.radaraddon.bread.procedures.Groundmissile3goProcedure;
import com.yourname.radaraddon.bread.procedures.Jdam1rackgoProcedure;
import com.yourname.radaraddon.bread.procedures.Jdam2rackgoProcedure;
import com.yourname.radaraddon.bread.procedures.Glide_bomb_goProcedure;
import com.yourname.radaraddon.bread.procedures.Mixed_glide_bomb_rack_goProcedure;
import com.yourname.radaraddon.bread.procedures.MixedjdamrackfireProcedure;
import com.yourname.radaraddon.bread.procedures.MissilerackgoProcedure;
import com.yourname.radaraddon.bread.procedures.Missile2rackgoProcedure;
import com.yourname.radaraddon.bread.procedures.MixedmediumbombrackfireProcedure;
import com.yourname.radaraddon.bread.procedures.MixedracklasermissilefireProcedure;
import com.yourname.radaraddon.bread.procedures.BombrackgoProcedure;
import com.yourname.radaraddon.bread.procedures.ClusterBombrackgoProcedure;
import com.yourname.radaraddon.bread.procedures.FireBombrackgoProcedure;
import com.yourname.radaraddon.bread.procedures.GasbombrackgoProcedure;
import com.yourname.radaraddon.bread.procedures.HighresistancebombrackgoProcedure;
import com.yourname.radaraddon.bread.procedures.MediumBombrackgoProcedure;
import com.yourname.radaraddon.bread.procedures.Nuclear_bomb_rack_dropProcedure;
import com.yourname.radaraddon.bread.procedures.Nuclear_cruise_missile_rack_goProcedure;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VSCompat;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 同船激光制导挂架扫描 / 发射（BE 走 chunk.getBlockEntities；
 * mixedjdamrack_* / mixedracklasermissile_* 无 BE，走 paletted section）。
 * kind: 0=LGB 1=混挂 2=空架 3=JDAM1/混合JDAM 4=JDAM2 5=巡航 6=钻地
 *       7=AGM1 8=AGM2 9=AGM混 10=垂发1 11=垂发2 12=垂发3 13=格斗一型 14=远距 16=格斗二型 88=格斗三型
 *       21=舰载防空发射器（红外 / 红外+雷达）
 *       22=核航弹 23=航空炸弹 24=集束 25=燃烧 26=中型航弹 27=高阻 28=核巡航 29=空炸弹复合挂架 30=滑翔炸弹
 *       31=火箭巢 32=中型火箭巢 33=光学制导导弹（MITL） 34=热诱弹 35=模块化弹道导弹
 *       36=毒气布雷 37=高爆布雷 38=燃烧布雷
 *       60–77=舰队目录弹各自的种类（{@link com.yourname.radaraddon.fleet.FleetRackKinds}；判定一律先 base() 回旧种类）
 *       78=UR-77 排雷索
 */
public final class LaserPodRackScan {

    public static final int MAX_SLOTS = 5;
    /** 机载 FCR / GPS / 激光吊舱同船挂架清单上限（网络包用 unsigned byte）。 */
    public static final int FCR_MAX_SLOTS = 64;
    public static final byte KIND_ORDINANCE = 35;
    public static final byte KIND_AIRMINE_GAS = 36;
    public static final byte KIND_AIRMINE_HE = 37;
    public static final byte KIND_AIRMINE_FIRE = 38;
    public static final byte KIND_FAR_ROCKET_HE = 39;
    public static final byte KIND_FAR_ROCKET_FIRE = 40;
    public static final byte KIND_FAR_ROCKET_CLUSTER = 41;
    public static final byte KIND_FAR_ROCKET_GUIDED = 42;
    public static final byte KIND_FAR_ROCKET_WP = 43;
    public static final byte KIND_LITTLE_BOMB = 44;
    public static final byte KIND_GAS_BOMB = 45;
    public static final byte KIND_KH38MT = 46;
    /** Vikhr laser ATGM in the APU-6 six-tube adapter (fleet launcher, 10-21). */
    public static final byte KIND_VIKHR = 47;
    public static final byte KIND_S25O = 48;
    /**
     * UR-77 line charge bay (UR77-1). 78: after FCR-W1's fleet codes 60-77 and DsWeaponSlot 50-52; fires straight
     * ahead of the bay, no lock or target.
     */
    public static final byte KIND_LINE_CHARGE = 78;
    public static final byte KIND_CLOSE_3 = com.yourname.radaraddon.fleet.FleetRackKinds.CLOSE_3;
    /** ART-INT-1: medium anti-missile launcher (Sea Sparrow box): fires an APS interceptor at an incoming missile. */
    public static final byte KIND_ANTI_MISSILE = com.yourname.radaraddon.fleet.FleetRackKinds.ANTI_MISSILE;
    /** Keep a partially depleted quad separate from single pylons on the stores bar. */
    public static final byte KIND_LMUR = 85;
    public static final byte KIND_LMUR_QUAD = 86;

    public static boolean isLmurKind(int kind) {
        return kind == KIND_LMUR || kind == KIND_LMUR_QUAD;
    }

    /** 旧名：反步兵。现为毒气。 */
    public static final byte KIND_AIRMINE_AP = KIND_AIRMINE_GAS;
    /** 旧名：反坦克。现为高爆。 */
    public static final byte KIND_AIRMINE_AT = KIND_AIRMINE_HE;

    public static boolean isAirMineKind(byte kind) {
        kind = com.yourname.radaraddon.fleet.FleetRackKinds.base(kind);
        return kind == KIND_AIRMINE_GAS || kind == KIND_AIRMINE_HE || kind == KIND_AIRMINE_FIRE;
    }
    public static final double FALLBACK_RADIUS = 96.0;
    /** 防止船坞 AABB 异常时扫爆全图导致 tick 卡死 */
    private static final int MAX_CHUNK_RADIUS = 12;

    private static final class ScanCache {
        final List<Slot> slots;
        final long atMs;
        ScanCache(List<Slot> slots, long atMs) {
            this.slots = slots;
            this.atMs = atMs;
        }
    }
    private static final java.util.concurrent.ConcurrentHashMap<Long, ScanCache> CACHE =
            new java.util.concurrent.ConcurrentHashMap<>();
    private static final long CACHE_TTL_MS = 2500L;

    public record Slot(BlockPos pos, boolean loaded, int count, byte kind, int rails) {
        public Slot(BlockPos pos, boolean loaded, int count, byte kind) { this(pos, loaded, count, kind, 0); }
        public Slot selectedRail(int rail, byte expected) {
            byte current = railKind(rail);
            return current != 0 && current != 2 && current == expected ? new Slot(pos, true, 1, current) : null;
        }
        public byte railKind(int rail) { return rail >= 1 && rail <= 4 ? (byte)(rails >>> (8 * (rail - 1))) : 0; }
        /** 与 zh_cn 方块译名对齐的中文名称（服务端无客户端语言包时也能用） */
        public String label() {
            String base = zhName(kind, count);
            return loaded ? base : ("空 · " + base);
        }

        public String descriptionIdHint() {
            String fleet = com.yourname.radaraddon.fleet.FleetRackKinds.nameKey(kind);
            if (fleet != null) return fleet;
            return switch (kind) {
                case 0 -> "block.radaraddon.laser_guided_missile_rack";
                case 1 -> "block.radaraddon.mixedrack";
                case 2 -> "block.radaraddon.rack";
                case 3 -> "block.radaraddon.jdam_1rack";
                case 4 -> "block.radaraddon.jdam_2rack";
                case 5 -> "block.radaraddon.cruisemissilerack";
                case 6 -> "block.radaraddon.earthpenetratorbombrack";
                case 7 -> "block.radaraddon.agm_missile_1rack";
                case 8 -> "block.radaraddon.agm_missile_2rack";
                case 9 -> "block.radaraddon.ag_mmissilemixed_rack";
                case 10 -> "block.radaraddon.groundmissile_1";
                case 11 -> "block.radaraddon.groundmissile_2";
                case 12 -> "block.radaraddon.groundmissile_3";
                case 13 -> "block.radaraddon.close_missile_1rack";
                case 14 -> "block.radaraddon.far_missile_1rack";
                case 15 -> "block.radaraddon.arm_missile_rack";
                case 16 -> "block.radaraddon.close_missile_2rack";
                case KIND_CLOSE_3 -> "block.radaraddon.close_missile_3rack";
                case 17 -> "block.radaraddon.far_missile_2rack";
                case 18 -> "block.radaraddon.agm_missile_3rack";
                case 19 -> "block.radaraddon.agm_missile_4rack";
                case 20 -> "block.radaraddon.medium_missile_rack";
                case 21 -> "block.radaraddon.antiairmissilelauncherblock";
                case 22 -> "block.radaraddon.nuclearbombrack";
                case 23 -> "block.radaraddon.bombrack";
                case 24 -> "block.radaraddon.cluster_bombrack";
                case 25 -> "block.radaraddon.fire_bombrack";
                case 26 -> "block.radaraddon.medium_bombrack";
                case 27 -> "block.radaraddon.highresistancebombrack";
                case 28 -> "block.radaraddon.nuclearcruisemissilerack";
                case 29 -> "block.radaraddon.mixedbombrack";
                case 30 -> "block.radaraddon.glidebombrack";
                case 31 -> "block.radaraddon.rocketpod";
                case 32 -> "block.radaraddon.mediumrocketpod";
                case 33 -> "block.radaraddon.tv_guided_missile_rack";
                case 34 -> "block.radaraddon.countermeasurelauncher";
                case 35 -> "block.radaraddon.ordinance_core";
                case 36 -> "block.radaraddon.airmine_ap_rack";
                case 37 -> "block.radaraddon.airmine_at_rack";
                case 38 -> "block.radaraddon.airmine_fire_rack";
                case 39 -> "block.radaraddon.farrocketherack";
                case 40 -> "block.radaraddon.farrocketfirerack";
                case 41 -> "block.radaraddon.farrocketclusterrack";
                case 42 -> "block.radaraddon.farrocketlaserguidedrack";
                case 43 -> "block.radaraddon.farrocketwprack";
                case 44 -> "block.radaraddon.littilebombrack";
                case 45 -> "block.radaraddon.gasbombrack";
                case KIND_VIKHR -> "block.radaraddon.vikhr_apu6";
                case KIND_S25O -> "block.radaraddon.o25_launcher";
                case KIND_LINE_CHARGE -> "block.radaraddon.ur77_launcher";
                case KIND_ANTI_MISSILE -> "block.radaraddon.sea_sparrow_quad";
                case KIND_LMUR -> "block.radaraddon.lmur_305_rack";
                case KIND_LMUR_QUAD -> "block.radaraddon.lmur_305_quad_rack";
                default -> "block.radaraddon.rack";
            };
        }
    }

    /** 中文武器名（与 assets/.../zh_cn.json 一致） */
    public static String zhName(byte kind, int count) {
        String fleet = com.yourname.radaraddon.fleet.FleetRackKinds.zhName(kind);
        if (fleet != null) return count > 1 ? fleet + "×" + count : fleet;
        return switch (kind) {
            case 1 -> count > 0 ? "复合挂架×" + count : "复合挂架";
            case 2 -> "挂架";
            case 3 -> count > 1 ? "激光制导炸弹×" + count : "激光制导炸弹";
            case 4 -> "复合制导炸弹";
            case 5 -> "巡航导弹";
            case 6 -> "钻地弹";
            case 7 -> "空对地导弹（普通）";
            case 8 -> "空对地导弹（攻顶）";
            case 9 -> count > 1 ? "反坦克导弹×" + count : "反坦克导弹";
            case 10 -> "陆基垂发高爆导弹";
            case 11 -> "陆基垂发集束导弹";
            case 12 -> "垂发防空弹";
            case 13 -> "近距离格斗导弹";
            case 14 -> "远距离空空导弹";
            case 15 -> "反辐射导弹";
            case 16 -> "近距离格斗导弹二型";
            case KIND_CLOSE_3 -> "近距离格斗导弹三型";
            case 17 -> "远距离空空导弹二型";
            case 18 -> "空对地导弹二型";
            case 19 -> "空对地导弹攻顶二型";
            case 20 -> "中距离空空导弹";
            case 21 -> count > 0 ? "舰载防空导弹×" + count : "舰载防空导弹";
            case 22 -> "核炸弹";
            case 23 -> "航空炸弹";
            case 24 -> "集束炸弹";
            case 25 -> "燃烧炸弹";
            case 26 -> count > 1 ? "中型航弹×" + count : "中型航弹";
            case 27 -> "高阻炸弹";
            case 28 -> "核巡航导弹";
            case 29 -> "炸弹复合挂架";
            case 30 -> count > 1 ? "滑翔炸弹×" + count : "滑翔炸弹";
            case 31 -> count > 1 ? "火箭巢×" + count : "火箭巢";
            case 32 -> count > 1 ? "中型火箭巢×" + count : "中型火箭巢";
            case 33 -> "光学制导导弹";
            case 34 -> count > 0 ? "热诱弹×" + count : "热诱弹发射器";
            case 35 -> "重型防空导弹";
            case 36 -> "毒气布雷航弹";
            case 37 -> "高爆布雷航弹";
            case 38 -> "燃烧布雷航弹";
            case 39 -> "远程火箭（高爆）";
            case 40 -> "远程火箭（燃烧）";
            case 41 -> "远程火箭（集束）";
            case 42 -> "远程火箭（激光制导）";
            case 43 -> "远程火箭（白磷）";
            case 44 -> "小型炸弹";
            case 45 -> "毒气炸弹";
            case KIND_KH38MT -> "Kh-38MT 红外 AGM";
            case KIND_LMUR -> "光电数据链多用途空地弹单挂架";
            case KIND_LMUR_QUAD -> count > 0 ? "光电数据链多用途空地弹四联挂架×" + count : "光电数据链多用途空地弹四联挂架";
            case KIND_VIKHR -> "旋风 激光反坦克导弹";
            case KIND_S25O -> "S-25-O 重型火箭弹";
            case KIND_LINE_CHARGE -> "UR-77 排雷索";
            case KIND_ANTI_MISSILE -> count > 1 ? "中型反导导弹×" + count : "中型反导导弹";
            default -> "激光制导导弹";
        };
    }

    public static boolean isJdamKind(byte kind) {
        kind = com.yourname.radaraddon.fleet.FleetRackKinds.base(kind);
        return kind == 3 || kind == 4;
    }

    /** 面包 2.5.0 滑翔炸弹：默认 GPS；开激光时走 {@link #isDualModeBombKind}。 */
    public static boolean isGlideKind(byte kind) {
        kind = com.yourname.radaraddon.fleet.FleetRackKinds.base(kind);
        return kind == 30;
    }

    /** 航弹 / 核航弹 / 激光制导炸弹 / 滑翔：机载 CCRP。激光导弹是 kind 0，不算航弹。 */
    public static boolean isBombKind(byte kind) {
        kind = com.yourname.radaraddon.fleet.FleetRackKinds.base(kind);
        return kind == 3 || kind == 4 || kind == 6
                || kind == 22 || kind == 23 || kind == 24 || kind == 25 || kind == 26 || kind == 27
                || kind == 30 || kind == KIND_LITTLE_BOMB || kind == KIND_GAS_BOMB || isAirMineKind(kind);
    }

    /** 巡航导弹 / 核巡航：GPS 坐标或锁舰。 */
    public static boolean isCruiseKind(byte kind) {
        kind = com.yourname.radaraddon.fleet.FleetRackKinds.base(kind);
        return kind == 5 || kind == 28;
    }

    /** AGM 普通 / 攻顶 / 二型 / 混架。 */
    public static boolean isAgmKind(byte kind) {
        kind = com.yourname.radaraddon.fleet.FleetRackKinds.base(kind);
        return kind == KIND_KH38MT || kind == KIND_VIKHR || kind == 7 || kind == 8 || kind == 9 || kind == 18 || kind == 19;
    }

    /** 光学制导导弹：人在回路（MITL），不走雷达寻的。 */
    public static boolean isOpticalMitlKind(byte kind) {
        kind = com.yourname.radaraddon.fleet.FleetRackKinds.base(kind);
        return kind == 33 || isLmurKind(kind);
    }

    public static boolean isOpticalSeekerKind(byte kind) {
        kind = com.yourname.radaraddon.fleet.FleetRackKinds.base(kind);
        return isLmurKind(kind) || kind == KIND_KH38MT || kind == KIND_VIKHR || kind == 7 || kind == 8 || kind == 18 || kind == 19 || kind == 33 || kind == 9
                || isLaserSeekerKind(kind) || isDualModeBombKind(kind);
    }

    /** Physical seeker capability, independent from whatever target the radar currently selected. */
    public static boolean supportsOpticalMode(byte kind, com.yourname.radaraddon.eo.WeaponSeekerMode mode) {
        kind = com.yourname.radaraddon.fleet.FleetRackKinds.base(kind);
        if (mode == null) return false;
        if (isLmurKind(kind)) return mode == com.yourname.radaraddon.eo.WeaponSeekerMode.INFRARED
                || mode == com.yourname.radaraddon.eo.WeaponSeekerMode.TV;
        if (kind == KIND_KH38MT) return mode == com.yourname.radaraddon.eo.WeaponSeekerMode.INFRARED;
        if (kind == 7 || kind == 8 || kind == 18 || kind == 19) return true;
        if (kind == 33) return mode == com.yourname.radaraddon.eo.WeaponSeekerMode.TV;
        if (kind == 9) return mode == com.yourname.radaraddon.eo.WeaponSeekerMode.VISIBLE
                || mode == com.yourname.radaraddon.eo.WeaponSeekerMode.LASER;
        if (isLaserSeekerKind(kind)) return mode == com.yourname.radaraddon.eo.WeaponSeekerMode.LASER;
        if (isDualModeBombKind(kind)) return mode == com.yourname.radaraddon.eo.WeaponSeekerMode.LASER
                || mode == com.yourname.radaraddon.eo.WeaponSeekerMode.GPS;
        return false;
    }

    public static boolean isArmKind(byte kind) {
        kind = com.yourname.radaraddon.fleet.FleetRackKinds.base(kind);
        return kind == 15;
    }

    /** 面包火箭巢：无制导，机载雷达/FCR/激光吊舱可无锁定直射。 */
    public static boolean isRocketKind(byte kind) {
        kind = com.yourname.radaraddon.fleet.FleetRackKinds.base(kind);
        return kind == KIND_S25O || RocketpodOps.isRocketKind(kind)
                || kind == KIND_FAR_ROCKET_HE
                || kind == KIND_FAR_ROCKET_FIRE
                || kind == KIND_FAR_ROCKET_CLUSTER
                || kind == KIND_FAR_ROCKET_WP;
    }

    /**
     * 非制导航弹：自由落体，不要求雷达锁 / GPS。
     * 集束 / 燃烧 / 高阻 / 普通航弹 / 中型航弹。钻地弹是激光+GPS，见 {@link #isDualModeBombKind}。
     */
    public static boolean isDumbBombKind(byte kind) {
        kind = com.yourname.radaraddon.fleet.FleetRackKinds.base(kind);
        return kind == 23 || kind == 24 || kind == 25 || kind == 26 || kind == 27
                || kind == KIND_LITTLE_BOMB || kind == KIND_GAS_BOMB || isAirMineKind(kind);
    }

    /** 复合制导航弹：GPS 坐标，开激光时改追光斑。JDAM-2（4）、钻地（6）、滑翔（30）。 */
    public static boolean isDualModeBombKind(byte kind) {
        kind = com.yourname.radaraddon.fleet.FleetRackKinds.base(kind);
        return kind == 4 || kind == 6 || kind == 30;
    }

    /** 反坦克混装 / 车载发射器：光电 F 锁舰或 L 激光。 */
    public static boolean isAtgmDualKind(byte kind) {
        kind = com.yourname.radaraddon.fleet.FleetRackKinds.base(kind);
        return kind == 9;
    }

    /** UR-77 排雷索：沿发射仓朝向向前 200 m，无锁、无目标，不进 GPS/PG。 */
    public static boolean isLineChargeKind(byte kind) {
        kind = com.yourname.radaraddon.fleet.FleetRackKinds.base(kind);
        return kind == KIND_LINE_CHARGE;
    }

    /** 热诱弹发射器：无锁可喷，不进 GPS/PG。 */
    public static boolean isDecoyKind(byte kind) {
        kind = com.yourname.radaraddon.fleet.FleetRackKinds.base(kind);
        return kind == 34;
    }

    /** GPS / 精确制导任务可绑定：JDAM/复合制导/钻地、核航弹、滑翔、巡航/核巡航、AGM、反辐射。非制导航弹见 {@link #isDumbBombKind}。 */
    public static boolean isPgWeaponKind(byte kind) {
        kind = com.yourname.radaraddon.fleet.FleetRackKinds.base(kind);
        if (isDumbBombKind(kind)) return false;
        // Kh-38MT needs the pod's own infrared lock at release (FleetLauncherBlockEntity); a GPS leg can never fire it.
        if (kind == KIND_KH38MT || isLmurKind(kind)) return false;
        return isJdamKind(kind) || isAgmKind(kind) || isArmKind(kind)
                || isCruiseKind(kind)
                || isBombKind(kind)
                || isOpticalMitlKind(kind)
                || isOrdinanceKind(kind);
    }

    /** 激光导弹 / 激光混挂 / 激光制导炸弹（jdam_1）。复合制导 kind 4/6/30 开激光时另走 {@link #isDualModeBombKind}。 */
    public static boolean isLaserSeekerKind(byte kind) {
        kind = com.yourname.radaraddon.fleet.FleetRackKinds.base(kind);
        return kind == 0 || kind == 1 || kind == 3 || kind == KIND_FAR_ROCKET_GUIDED || kind == KIND_VIKHR;
    }

    /** AGM / 空空 / 垂发 / 反辐射等：雷达锁舰制导。 */
    public static boolean isRadarSeekerKind(byte kind) {
        kind = com.yourname.radaraddon.fleet.FleetRackKinds.base(kind);
        return switch (kind) {
            case 9, 10, 11, 12, 13, 14, 15, 16, 17, 20, 21, 28, 35, KIND_CLOSE_3 -> true;
            default -> false;
        };
    }

    public static boolean isOrdinanceKind(byte kind) {
        kind = com.yourname.radaraddon.fleet.FleetRackKinds.base(kind);
        return kind == KIND_ORDINANCE;
    }

    private LaserPodRackScan() {}

    public static List<Slot> scan(Level level, BlockPos podPos) {
        return scan(level, podPos, MAX_SLOTS);
    }

    /** 发射后清缓存，保证清单立刻刷新 */
    public static void invalidateCacheNear(BlockPos podPos) {
        CACHE.clear();
    }

    public static List<Slot> scan(Level level, BlockPos podPos, int maxSlots) {
        List<Slot> all = new ArrayList<>();
        if (level == null || podPos == null) return all;

        if (com.yourname.radaraddon.wingman.WingmanOps.isStationBlock(level, podPos)) {
            return com.yourname.radaraddon.wingman.WingmanOps.scanFromStation(level, podPos, maxSlots);
        }

        Object ship = VS2ReflectionHelper.getShipManagingPos(level, podPos);
        if (ship == null) ship = VSCompat.getShipAt(level, podPos);
        long shipId = ship != null ? VS2ReflectionHelper.getShipId(ship) : 0L;
        long cacheKey = shipId != 0L ? shipId : podPos.asLong();
        ScanCache cached = CACHE.get(cacheKey);
        long now = System.currentTimeMillis();
        if (cached != null && now - cached.atMs < CACHE_TTL_MS) {
            int lim = Math.max(1, maxSlots);
            return cached.slots.size() > lim
                    ? new ArrayList<>(cached.slots.subList(0, lim))
                    : new ArrayList<>(cached.slots);
        }

        AABB yard = ship != null ? VS2ReflectionHelper.getShipyardAABB(ship) : null;
        int pcx = podPos.getX() >> 4;
        int pcz = podPos.getZ() >> 4;

        if (yard != null && Double.isFinite(yard.minX) && Double.isFinite(yard.maxX)
                && Double.isFinite(yard.minZ) && Double.isFinite(yard.maxZ)) {
            int cx0 = (int) Math.floor(yard.minX) >> 4;
            int cz0 = (int) Math.floor(yard.minZ) >> 4;
            int cx1 = (int) Math.floor(yard.maxX) >> 4;
            int cz1 = (int) Math.floor(yard.maxZ) >> 4;
            // 钳到挂架附近，避免巨型船坞 / 坏 AABB 拖死 tick
            cx0 = Math.max(cx0, pcx - MAX_CHUNK_RADIUS);
            cz0 = Math.max(cz0, pcz - MAX_CHUNK_RADIUS);
            cx1 = Math.min(cx1, pcx + MAX_CHUNK_RADIUS);
            cz1 = Math.min(cz1, pcz + MAX_CHUNK_RADIUS);
            if (cx1 < cx0 || cz1 < cz0) {
                cx0 = pcx - 2; cx1 = pcx + 2; cz0 = pcz - 2; cz1 = pcz + 2;
            }
            for (int cx = cx0; cx <= cx1; cx++) {
                for (int cz = cz0; cz <= cz1; cz++) {
                    collectChunkBes(level, cx, cz, ship, shipId, true, all);
                }
            }
        } else {
            int chunkR = Math.min(MAX_CHUNK_RADIUS, (int) Math.ceil(FALLBACK_RADIUS / 16.0) + 1);
            for (int cx = pcx - chunkR; cx <= pcx + chunkR; cx++) {
                for (int cz = pcz - chunkR; cz <= pcz + chunkR; cz++) {
                    collectChunkBes(level, cx, cz, null, 0L, false, all);
                }
            }
        }

        // POCE 在世界系；船坞 AABB 会漏掉炮座上已组装的挂架（激光制导炸弹常用 CBC 俯仰投放）
        Vec3 podWorld = Vec3.atCenterOf(podPos);
        if (ship != null) {
            Vec3 w = VS2ReflectionHelper.shipyardPosToWorld(
                    ship, podPos.getX() + 0.5, podPos.getY() + 0.5, podPos.getZ() + 0.5);
            if (w != null) podWorld = w;
        }
        AABB entityBox = new AABB(podWorld, podWorld).inflate(MAX_CHUNK_RADIUS * 16.0);
        ContraptionRackAccess.collect(level, entityBox, shipId, ship != null, all);
        if (ship != null && !podWorld.equals(Vec3.atCenterOf(podPos))) {
            AABB yardBox = new AABB(Vec3.atCenterOf(podPos), Vec3.atCenterOf(podPos))
                    .inflate(MAX_CHUNK_RADIUS * 16.0);
            ContraptionRackAccess.collect(level, yardBox, shipId, true, all);
        }

        java.util.LinkedHashMap<Long, Slot> uniq = new java.util.LinkedHashMap<>();
        for (Slot s : all) {
            if (s == null || s.pos() == null) {
                continue;
            }
            Slot old = uniq.get(s.pos().asLong());
            if (old == null || (!old.loaded() && s.loaded())) {
                uniq.put(s.pos().asLong(), s);
            }
        }
        all = new ArrayList<>(uniq.values());

        all.sort(Comparator
                .comparing((Slot s) -> !s.loaded)
                .thenComparingLong(s -> s.pos.asLong()));

        CACHE.put(cacheKey, new ScanCache(new ArrayList<>(all), now));

        int lim = Math.max(1, maxSlots);
        if (all.size() > lim) {
            return new ArrayList<>(all.subList(0, lim));
        }
        return all;
    }

    /**
     * 挂架 BE 走 chunk.getBlockEntities。
     * mixedjdamrack_* / mixedracklasermissile_* 没有 BE， paletted section.maybeHas 扫。
     */
    /** AI loadout scan: same loaded-only palette reader as the pod, without its global GUI cache.
     * The chunk budget bounds one ship scan; an omitted mount is unavailable until observed.
     */
    public static void collectLoadedShipRacks(Level level, Object ship, long shipId, AABB yard,
                                              List<Slot> out, int maxSlots) {
        if (level == null || ship == null || shipId <= 0L || yard == null || out == null
                || !VS2ReflectionHelper.isLiveMinecraftLevel(level)
                || !Double.isFinite(yard.minX) || !Double.isFinite(yard.maxX)
                || !Double.isFinite(yard.minZ) || !Double.isFinite(yard.maxZ)) return;
        int cx0 = (int) Math.floor(yard.minX) >> 4;
        int cz0 = (int) Math.floor(yard.minZ) >> 4;
        int cx1 = (int) Math.floor(yard.maxX) >> 4;
        int cz1 = (int) Math.floor(yard.maxZ) >> 4;
        int budget = 64;
        for (int cx = cx0; cx <= cx1 && budget > 0; cx++) {
            for (int cz = cz0; cz <= cz1 && budget-- > 0; cz++) {
                if (out.size() >= Math.max(1, maxSlots)) return;
                collectChunkBes(level, cx, cz, ship, shipId, true, out);
            }
        }
    }

    private static void collectChunkBes(Level level, int cx, int cz, @Nullable Object ship, long shipId,
                                        boolean requireShip, List<Slot> out) {
        // 不用 Level#getChunk：武器吊舱所在船坞块一加载，方块实体初始化抛了会把机载雷达整包带走。
        net.minecraft.world.level.chunk.ChunkAccess now = level.getChunkSource().getChunkNow(cx, cz);
        if (!(now instanceof LevelChunk chunk)) return;
        Object mapped = VS2ReflectionHelper.getShipManagingChunk(level, cx, cz);
        boolean chunkOurs = requireShip && shipId != 0L && mapped != null
                && VS2ReflectionHelper.getShipId(mapped) == shipId;
        if (requireShip && shipId != 0L && !chunkOurs && mapped != null) {
            // 明确属于别的船的船坞 chunk
            return;
        }
        collectPalettedRacks(level, chunk, shipId, requireShip, chunkOurs, out);
        var bes = chunk.getBlockEntities();
        if (bes == null || bes.isEmpty()) return;
        for (var e : bes.entrySet()) {
            BlockPos pos = e.getKey();
            if (pos == null) continue;
            var be = e.getValue();
            BlockState state = be != null ? be.getBlockState()
                    : com.yourname.radaraddon.world.ExistingBlockEntities.blockState(level, pos);
            if (state == null || state.isAir()) continue;
            if (OrdinanceTelFcr.isAssembledTel(be)
                    && (chunkOurs || sameScanShip(level, pos, shipId, requireShip))) {
                OrdinanceTelFcr.collectSlots(be, out);
            }
            Slot slot = classify(state, pos, be);
            if (slot == null) continue;
            BlockPos rackPos = slot.pos() != null ? slot.pos().immutable() : pos.immutable();
            if (chunkOurs) {
                out.add(new Slot(rackPos, slot.loaded(), slot.count(), slot.kind(), slot.rails()));
                continue;
            }
            if (!requireShip && mapped != null) continue;
            if (!sameScanShip(level, rackPos, shipId, requireShip)) continue;
            out.add(new Slot(rackPos, slot.loaded(), slot.count(), slot.kind(), slot.rails()));
        }
    }

    private static boolean isMixedJdam(Block b) {
        return b instanceof Mixedjdamrack1Block
                || b instanceof Mixedjdamrack2Block
                || b instanceof Mixedjdamrack3Block;
    }

    private static boolean isMixedLaserMissile(Block b) {
        return b instanceof Mixedracklasermissile1Block
                || b instanceof Mixedracklasermissile2Block
                || b instanceof Mixedracklasermissile3Block
                || b instanceof Mixedracklasermissile4Block;
    }

    /** 无 BlockEntity、只能靠 paletted section 扫到的挂架。中段即使后来有 BE，旧世界也可能还没生成。 */
    private static boolean isPalettedRack(Block b) {
        if (OrdinanceKind.isSeekerBlock(b)) return true;
        if (b instanceof EntityBlock) return false;
        return classify(b.defaultBlockState(), BlockPos.ZERO) != null;
    }

    private static boolean sameScanShip(Level level, BlockPos pos, long shipId, boolean requireShip) {
        if (requireShip && shipId != 0L) {
            Object at = VS2ReflectionHelper.getShipManagingPos(level, pos);
            return at != null && VS2ReflectionHelper.getShipId(at) == shipId;
        }
        if (!requireShip) {
            return VS2ReflectionHelper.getShipManagingPos(level, pos) == null;
        }
        return true;
    }

    private static void collectPalettedRacks(Level level, LevelChunk chunk, long shipId, boolean requireShip,
                                             boolean chunkOurs, List<Slot> out) {
        ChunkPos cp = chunk.getPos();
        int x0 = cp.getMinBlockX();
        int z0 = cp.getMinBlockZ();
        int minSec = chunk.getMinSection();
        int maxSec = chunk.getMaxSection();
        for (int sy = minSec; sy < maxSec; sy++) {
            LevelChunkSection section = chunk.getSection(chunk.getSectionIndexFromSectionY(sy));
            if (section == null || section.hasOnlyAir()) continue;
            if (!section.maybeHas(st -> isPalettedRack(st.getBlock()))) continue;
            int y0 = sy << 4;
            for (int ly = 0; ly < 16; ly++) {
                for (int lz = 0; lz < 16; lz++) {
                    for (int lx = 0; lx < 16; lx++) {
                        BlockState st = section.getBlockState(lx, ly, lz);
                        if (!isPalettedRack(st.getBlock())) continue;
                        BlockPos pos = new BlockPos(x0 + lx, y0 + ly, z0 + lz);
                        Slot slot = classify(level, st, pos, null);
                        if (slot == null) continue;
                        if (!chunkOurs && !sameScanShip(level, pos, shipId, requireShip)) continue;
                        out.add(new Slot(pos.immutable(), slot.loaded(), slot.count(), slot.kind(), slot.rails()));
                    }
                }
            }
        }
    }

    @Nullable
    public static Slot classify(BlockState state, @Nullable BlockPos pos) {
        return classify(null, state, pos, null);
    }

    /** 给挂架调参等顶层类用：不要在那些类的签名里写 {@code LaserPodRackScan.Slot}（Forge 会 CNF）。 */
    public static byte kindOf(@Nullable BlockState state) {
        if (state == null || state.isAir()) {
            return -1;
        }
        Slot s = classify(state, BlockPos.ZERO);
        return s == null ? (byte) -1 : s.kind();
    }

    public static boolean slotLoaded(@Nullable BlockState state) {
        if (state == null || state.isAir()) {
            return false;
        }
        Slot s = classify(state, BlockPos.ZERO);
        return s != null && s.loaded();
    }

    @Nullable
    public static Slot classify(BlockState state, @Nullable BlockPos pos,
                                @Nullable net.minecraft.world.level.block.entity.BlockEntity be) {
        return classify(be != null ? be.getLevel() : null, state, pos, be);
    }

    /** Internal guns have their own radar feed. No registry lookup, regardless of ammunition or facing. */
    public static boolean internalCannon(Class<? extends Block> type) {
        return type == com.yourname.radaraddon.cannon.AircraftCannonBlock.class
                || type == com.yourname.radaraddon.cannon.BellyTurretCannonBlock.class;
    }

    @Nullable
    public static Slot classify(@Nullable Level lv, BlockState state, @Nullable BlockPos pos,
                                @Nullable net.minecraft.world.level.block.entity.BlockEntity be) {
        Block b = state.getBlock();
        if (internalCannon(b.getClass())) return null;
        BlockPos p = pos != null ? pos : BlockPos.ZERO;
        if (b instanceof Lmur305RackBlock) {
            byte kind = state.hasProperty(Lmur305RackBlock.COUNT) ? KIND_LMUR_QUAD : KIND_LMUR;
            return new Slot(p, true, Lmur305RackBlock.rounds(state), kind);
        }
        if (b instanceof com.yourname.radaraddon.bread.block.CombinedRackBlock rack) {
            int rails = 0;
            int count = 0;
            byte first = 2;
            for (int rail = 1; rail <= rack.capacity(); rail++) {
                byte kind = rack.round(state, rail).kind;
                rails |= kind << (8 * (rail - 1));
                if (kind == 2) continue;
                if (count == 0) first = kind;
                if (kind == first) count++;
            }
            return new Slot(p, count > 0, count, first, rails);
        }
        if (b instanceof com.yourname.radaraddon.fleet.FleetLauncherBlock f) {
            int count = Math.min(f.kind.cells, state.getValue(com.yourname.radaraddon.fleet.FleetLauncherBlock.AMMO));
            return new Slot(p, count > 0, count, f.kind.round.rackKind());
        }
        // ART-INT-1 KG bomb racks: the bread general bomb kind (23); the empty pylon is an empty rack (2).
        if (b instanceof com.yourname.radaraddon.munitions.kg.KgLoadedRackBlock kg) return new Slot(p, true, 1, kg.type.rackKind);
        if (b instanceof com.yourname.radaraddon.munitions.kg.KgRackBlock) return new Slot(p, false, 0, (byte) 2);
        if (b instanceof com.yourname.radaraddon.munitions.kg.KgBayBlock) {
            int n = state.getValue(com.yourname.radaraddon.munitions.kg.KgBayBlock.AMMO);
            return new Slot(p, n > 0, n, state.getValue(com.yourname.radaraddon.munitions.kg.KgBayBlock.BOMB_TYPE).rackKind);
        }
        if (b instanceof com.yourname.radaraddon.linecharge.LineChargeLauncherBlock) {
            // Root cell only, so the 2-block bay is listed once.
            if (state.getValue(com.yourname.radaraddon.linecharge.LineChargeLauncherBlock.PART) != com.yourname.radaraddon.linecharge.LineChargePart.BACK) return null;
            boolean loaded = state.getValue(com.yourname.radaraddon.linecharge.LineChargeLauncherBlock.LOADED);
            return new Slot(p, loaded, loaded ? 1 : 0, KIND_LINE_CHARGE);
        }
        if (OrdinanceKind.isSeekerBlock(b)) {
            if (lv == null && be != null) {
                lv = be.getLevel();
            }
            if (lv == null) {
                return new Slot(p, false, 0, KIND_ORDINANCE);
            }
            var layout = com.yourname.radaraddon.ordnance.OrdinanceScan.scanFrom(lv, p);
            boolean stacked = layout != null && p.equals(layout.corePos());
            return new Slot(p, stacked, stacked ? 1 : 0, KIND_ORDINANCE);
        }
        // 已组装到 CBC 炮座 / 一级 ordinance_tel：防空发射器或挂架（世界格已空气，只能从 mount BE / 嵌套乘客读）
        if (CannonScopeAim.isMount(be) || OrdinanceTelFcr.isPrimary(be)) {
            Slot aaMount = classifyAaMount(be, p);
            if (aaMount != null) return aaMount;
            Slot mountedPylon = classifyMountedPylon(be, p);
            if (mountedPylon != null) return mountedPylon;
            Slot ordMount = classifyOrdinanceMount(be, p);
            if (ordMount != null) return ordMount;
        }
        if (isAaLauncher(b)) {
            int ammo = AaLauncherAmmo.ammoCount(be);
            return new Slot(p, ammo > 0, Math.max(ammo, 0), (byte) 21);
        }
        if (b == MianbaosModernwarfareModBlocks.LASER_GUIDED_MISSILE_RACK.get()
                || b instanceof MissilerackBlock) {
            return new Slot(p, true, 1, (byte) 0);
        }
        if (b == MianbaosModernwarfareModBlocks.JDAM_1RACK.get()
                || b instanceof Jdam1rackBlock) {
            return new Slot(p, true, 1, (byte) 3);
        }
        if (b == MianbaosModernwarfareModBlocks.JDAM_2RACK.get()
                || b instanceof Jdam2rackBlock) {
            return new Slot(p, true, 1, (byte) 4);
        }
        if (b == MianbaosModernwarfareModBlocks.MIXEDJDAMRACK_3.get()
                || b instanceof Mixedjdamrack3Block) {
            return new Slot(p, true, 3, (byte) 3);
        }
        if (b == MianbaosModernwarfareModBlocks.MIXEDJDAMRACK_2.get()
                || b instanceof Mixedjdamrack2Block) {
            return new Slot(p, true, 2, (byte) 3);
        }
        if (b == MianbaosModernwarfareModBlocks.MIXEDJDAMRACK_1.get()
                || b instanceof Mixedjdamrack1Block) {
            return new Slot(p, true, 1, (byte) 3);
        }
        if (b == MianbaosModernwarfareModBlocks.GLIDEBOMBRACK.get()
                || b instanceof GlidebombrackBlock) {
            return new Slot(p, true, 1, (byte) 30);
        }
        if (b == MianbaosModernwarfareModBlocks.MIXEDGLIDEBOMB_3.get()
                || b instanceof Mixedglidebomb3Block) {
            return new Slot(p, true, 3, (byte) 30);
        }
        if (b == MianbaosModernwarfareModBlocks.MIXEDGLIDEBOMB_2.get()
                || b instanceof Mixedglidebomb2Block) {
            return new Slot(p, true, 2, (byte) 30);
        }
        if (b == MianbaosModernwarfareModBlocks.MIXEDGLIDEBOMB_1.get()
                || b instanceof Mixedglidebomb1Block) {
            return new Slot(p, true, 1, (byte) 30);
        }
        if (b == MianbaosModernwarfareModBlocks.CRUISEMISSILERACK.get()
                || b instanceof CruisemissilerackBlock) {
            return new Slot(p, true, 1, (byte) 5);
        }
        if (b == MianbaosModernwarfareModBlocks.EARTHPENETRATORBOMBRACK.get()
                || b instanceof EarthpenetratorbombrackBlock) {
            return new Slot(p, true, 1, (byte) 6);
        }
        if (b instanceof com.yourname.radaraddon.munitions.heavy.HeavyBombRackBlock hb) {
            // HB-2 (user 10-25: FAB-3000/9000 not in the airborne radar HUD). No new kind, protocol unchanged: the GBU-57 rides the
            // earth penetrator's kind 6 (GPS, or laser when lased), the FABs the free-fall bomb's 23 (no lock, CCRP).
            // Wing-kit heavy bombs use the GPS-only JDAM lane, never the dual laser/glide lane.
            if (hb.type.glide()) return new Slot(p, true, 1, (byte) 3);
            return new Slot(p, true, 1, hb.type.guided ? (byte) 6 : (byte) 23);
        }
        if (b == MianbaosModernwarfareModBlocks.AGM_MISSILE_1RACK.get()
                || b instanceof AgmMissile1rackBlock) {
            return new Slot(p, true, 1, (byte) 7);
        }
        if (b == MianbaosModernwarfareModBlocks.TV_GUIDED_MISSILE_RACK.get()
                || b instanceof TvGuidedMissileRackBlock) {
            return new Slot(p, true, 1, (byte) 33);
        }
        if (b == MianbaosModernwarfareModBlocks.AGM_MISSILE_2RACK.get()
                || b instanceof AgmMissile2rackBlock) {
            return new Slot(p, true, 1, (byte) 8);
        }
        if (b == MianbaosModernwarfareModBlocks.AGM_MISSILE_3RACK.get()
                || b instanceof AgmMissile3rackBlock) {
            return new Slot(p, true, 1, (byte) 18);
        }
        if (b == MianbaosModernwarfareModBlocks.AGM_MISSILE_4RACK.get()
                || b instanceof AgmMissile4rackBlock) {
            return new Slot(p, true, 1, (byte) 19);
        }
        if (b == MianbaosModernwarfareModBlocks.AG_MMISSILEMIXED_RACK.get()
                || b instanceof AGMmissilemixedRACKBlock
                || b instanceof AtgmMixedLauncherBlock) {
            int ammo = 1;
            boolean loaded = true;
            if (be != null) {
                CompoundTag d = be.getPersistentData();
                ammo = (int) Math.floor(d.getDouble("missile1ammo") + d.getDouble("missile2ammo"));
                loaded = ammo > 0;
            }
            return new Slot(p, loaded, Math.max(ammo, 0), (byte) 9);
        }
        if (b == MianbaosModernwarfareModBlocks.GROUNDMISSILE_1.get()
                || b instanceof Groundmissile1Block) {
            return new Slot(p, true, 1, (byte) 10);
        }
        if (b == MianbaosModernwarfareModBlocks.GROUNDMISSILE_2.get()
                || b instanceof Groundmissile2Block) {
            return new Slot(p, true, 1, (byte) 11);
        }
        if (b == MianbaosModernwarfareModBlocks.GROUNDMISSILE_3.get()
                || b instanceof Groundmissile3Block) {
            return new Slot(p, true, 1, (byte) 12);
        }
        if (b == MianbaosModernwarfareModBlocks.CLOSE_MISSILE_1RACK.get()
                || b instanceof CloseMissile1rackBlock) {
            return new Slot(p, true, 1, (byte) 13);
        }
        // Type 3 reuses the Type 2 rail class. Resolve its own slot before the instanceof fallback.
        if (b == MianbaosModernwarfareModBlocks.CLOSE_MISSILE_3RACK.get()) {
            return new Slot(p, true, 1, KIND_CLOSE_3);
        }
        if (b == MianbaosModernwarfareModBlocks.CLOSE_MISSILE_2RACK.get()
                || b instanceof CloseMissile2rackBlock) {
            return new Slot(p, true, 1, (byte) 16);
        }
        if (b == MianbaosModernwarfareModBlocks.FAR_MISSILE_1RACK.get()
                || b instanceof FarMissile1rackBlock) {
            return new Slot(p, true, 1, (byte) 14);
        }
        if (b == MianbaosModernwarfareModBlocks.FAR_MISSILE_2RACK.get()
                || b instanceof FarMissile2rackBlock) {
            return new Slot(p, true, 1, (byte) 17);
        }
        if (b == MianbaosModernwarfareModBlocks.MEDIUM_MISSILE_RACK.get()
                || b == MianbaosModernwarfareModBlocks.MEDIUM_RADAR_D_RACK.get()
                || b instanceof Missile2rackBlock) {
            if (b == MianbaosModernwarfareModBlocks.MEDIUM_RADAR_D_RACK.get())
                return new Slot(p, true, 1, FleetRackKinds.MEDIUM_RADAR_D);
            return new Slot(p, true, 1, com.yourname.radaraddon.bread.cannon.AirRoundMount.fitted(state)
                    ? FleetRackKinds.MEDIUM_RADAR_A : (byte) 20);
        }
        if (b == MianbaosModernwarfareModBlocks.ARM_MISSILE_RACK.get()
                || b instanceof ArmMissilerackBlock) {
            return new Slot(p, true, 1, (byte) 15);
        }
        if (b == MianbaosModernwarfareModBlocks.MIXEDRACKLASERMISSILE_4.get()
                || b instanceof Mixedracklasermissile4Block) {
            return new Slot(p, true, 4, (byte) 1);
        }
        if (b == MianbaosModernwarfareModBlocks.MIXEDRACKLASERMISSILE_3.get()
                || b instanceof Mixedracklasermissile3Block) {
            return new Slot(p, true, 3, (byte) 1);
        }
        if (b == MianbaosModernwarfareModBlocks.MIXEDRACKLASERMISSILE_2.get()
                || b instanceof Mixedracklasermissile2Block) {
            return new Slot(p, true, 2, (byte) 1);
        }
        if (b == MianbaosModernwarfareModBlocks.MIXEDRACKLASERMISSILE_1.get()
                || b instanceof Mixedracklasermissile1Block) {
            return new Slot(p, true, 1, (byte) 1);
        }
        if (b == MianbaosModernwarfareModBlocks.RACK.get() || b instanceof RackBlock) {
            return new Slot(p, false, 0, (byte) 2);
        }
        if (b == MianbaosModernwarfareModBlocks.MIXEDRACK.get() || b instanceof MixedrackBlock) {
            return new Slot(p, false, 0, (byte) 1);
        }
        if (b == MianbaosModernwarfareModBlocks.NUCLEARBOMBRACK.get() || b instanceof NuclearbombrackBlock) {
            return new Slot(p, true, 1, (byte) 22);
        }
        if (b == MianbaosModernwarfareModBlocks.BOMBRACK.get() || b instanceof BombrackBlock) {
            return new Slot(p, true, 1, (byte) 23);
        }
        if (b == MianbaosModernwarfareModBlocks.CLUSTER_BOMBRACK.get() || b instanceof ClusterBombrackBlock) {
            return new Slot(p, true, 1, (byte) 24);
        }
        if (b == MianbaosModernwarfareModBlocks.FIRE_BOMBRACK.get() || b instanceof FireBombrackBlock) {
            return new Slot(p, true, 1, (byte) 25);
        }
        if (b == MianbaosModernwarfareModBlocks.GASBOMBRACK.get() || b instanceof GasbombrackBlock) {
            return new Slot(p, true, 1, KIND_GAS_BOMB);
        }
        if (b instanceof FarRocketPylonBlock pylon) {
            return new Slot(p, true, 1, pylon.fcrKind());
        }
        if (b instanceof LittleBombRackBlock) {
            return new Slot(p, true, 1, KIND_LITTLE_BOMB);
        }
        if (b instanceof com.yourname.radaraddon.minefield.MineDispenserRackBlock mineRack) {
            return new Slot(p, true, 1, mineRack.kind.rackKind);
        }
        if (b == MianbaosModernwarfareModBlocks.MEDIUM_BOMBRACK.get() || b instanceof MediumBombrackBlock) {
            return new Slot(p, true, 1, (byte) 26);
        }
        if (b == MianbaosModernwarfareModBlocks.MIXEDMEDIUMBOMBRACK_3.get() || b instanceof Mixedmediumbombrack3Block) {
            return new Slot(p, true, 3, (byte) 26);
        }
        if (b == MianbaosModernwarfareModBlocks.MIXEDMEDIUMBOMBRACK_2.get() || b instanceof Mixedmediumbombrack2Block) {
            return new Slot(p, true, 2, (byte) 26);
        }
        if (b == MianbaosModernwarfareModBlocks.MIXEDMEDIUMBOMBRACK_1.get() || b instanceof Mixedmediumbombrack1Block) {
            return new Slot(p, true, 1, (byte) 26);
        }
        if (b == MianbaosModernwarfareModBlocks.HIGHRESISTANCEBOMBRACK.get() || b instanceof HighresistancebombrackBlock) {
            return new Slot(p, true, 1, (byte) 27);
        }
        if (b == MianbaosModernwarfareModBlocks.NUCLEARCRUISEMISSILERACK.get() || b instanceof NuclearcruisemissilerackBlock) {
            return new Slot(p, true, 1, (byte) 28);
        }
        if (b == MianbaosModernwarfareModBlocks.MIXEDBOMBRACK.get() || b instanceof MixedbombrackBlock) {
            return new Slot(p, false, 0, (byte) 29);
        }
        Slot rocket = RocketpodOps.classify(state, p, be);
        if (rocket != null) {
            return rocket;
        }
        if (CountermeasureLauncherOps.isLauncher(b)) {
            int ammo = 0;
            if (be instanceof CountermeasurelauncherBlockEntity cm) {
                ammo = cm.getAmmo();
            }
            return new Slot(p, ammo > 0, Math.max(ammo, 0), (byte) 34);
        }
        return null;
    }

    public static boolean fire(ServerLevel sl, BlockPos rackPos) {
        if (sl == null || rackPos == null) return false;
        if (com.yourname.radaraddon.bread.cannon.RackNativeFire.blocked(sl,rackPos)) return false;
        BlockState state = sl.getBlockState(rackPos);
        BlockEntity be = sl.getBlockEntity(rackPos);
        Block b = state.getBlock();
        if (b instanceof com.yourname.radaraddon.fleet.FleetLauncherBlock && be instanceof com.yourname.radaraddon.fleet.FleetLauncherBlockEntity fleet) return fleet.request(null, rackPos, rackPos);
        if (b instanceof com.yourname.radaraddon.linecharge.LineChargeLauncherBlock) return com.yourname.radaraddon.linecharge.LineChargeLauncherBlock.fire(sl, rackPos, null);
        if (OrdinanceKind.isSeekerBlock(b)) {
            return OrdinanceLaunch.tryFire(sl, rackPos);
        }
        if (b instanceof Lmur305RackBlock) {
            return com.yourname.radaraddon.bread.cannon.RackMunitionLaunch.fireLmur(sl, rackPos, state);
        }
        boolean mountedAa = classifyAaMount(be, rackPos) != null;
        if (!mountedAa && !OrdinanceTelFcr.isAssembledPrimary(be)
                && !com.yourname.radaraddon.munition.MunitionLoad.canFire(sl, rackPos)) {
            // 火炮装载器挂架：世界格空气，canFire 会当成空；组装件开火在末尾 tryFire。
            if (state.isAir() || ContraptionRackAccess.classifyAt(sl, rackPos) != null) {
                return ContraptionRackAccess.tryFire(sl, rackPos);
            }
            return false;
        }
        if (b instanceof com.yourname.radaraddon.bread.block.CombinedRackBlock rack) {
            for (int rail = 1; rail <= rack.capacity(); rail++) {
                byte kind = rack.round(state, rail).kind;
                if (kind != 2) return com.yourname.radaraddon.bread.cannon.RackMunitionLaunch.fireCombined(sl, rackPos, rail, kind);
            }
            return false;
        }
        if (RocketpodOps.classify(state, rackPos, be) != null) {
            return RocketpodOps.fire(sl, rackPos.getX(), rackPos.getY(), rackPos.getZ());
        }
        if (CountermeasureLauncherOps.isLauncher(b)) {
            return CountermeasureLauncherOps.tryFireCommanded(sl, rackPos);
        }
        if (b == MianbaosModernwarfareModBlocks.LASER_GUIDED_MISSILE_RACK.get()
                || b instanceof MissilerackBlock) {
            MissilerackgoProcedure.execute(sl, rackPos.getX(), rackPos.getY(), rackPos.getZ());
            return true;
        }
        if (b == MianbaosModernwarfareModBlocks.JDAM_1RACK.get()
                || b instanceof Jdam1rackBlock) {
            Jdam1rackgoProcedure.execute(sl, rackPos.getX(), rackPos.getY(), rackPos.getZ());
            return true;
        }
        if (b == MianbaosModernwarfareModBlocks.JDAM_2RACK.get()
                || b instanceof Jdam2rackBlock) {
            Jdam2rackgoProcedure.execute(sl, rackPos.getX(), rackPos.getY(), rackPos.getZ());
            return true;
        }
        if (b == MianbaosModernwarfareModBlocks.MIXEDJDAMRACK_3.get()
                || b == MianbaosModernwarfareModBlocks.MIXEDJDAMRACK_2.get()
                || b == MianbaosModernwarfareModBlocks.MIXEDJDAMRACK_1.get()
                || b instanceof Mixedjdamrack1Block
                || b instanceof Mixedjdamrack2Block
                || b instanceof Mixedjdamrack3Block) {
            MixedjdamrackfireProcedure.execute(sl, rackPos.getX(), rackPos.getY(), rackPos.getZ());
            return true;
        }
        if (b == MianbaosModernwarfareModBlocks.GLIDEBOMBRACK.get()
                || b instanceof GlidebombrackBlock) {
            Glide_bomb_goProcedure.execute(sl, rackPos.getX(), rackPos.getY(), rackPos.getZ());
            return true;
        }
        if (b == MianbaosModernwarfareModBlocks.MIXEDGLIDEBOMB_3.get()
                || b == MianbaosModernwarfareModBlocks.MIXEDGLIDEBOMB_2.get()
                || b == MianbaosModernwarfareModBlocks.MIXEDGLIDEBOMB_1.get()
                || b instanceof Mixedglidebomb1Block
                || b instanceof Mixedglidebomb2Block
                || b instanceof Mixedglidebomb3Block) {
            Mixed_glide_bomb_rack_goProcedure.execute(sl, rackPos.getX(), rackPos.getY(), rackPos.getZ());
            return true;
        }
        if (b == MianbaosModernwarfareModBlocks.CRUISEMISSILERACK.get()
                || b instanceof CruisemissilerackBlock) {
            CruisemissilerackgoProcedure.execute(sl, rackPos.getX(), rackPos.getY(), rackPos.getZ());
            return true;
        }
        if (b == MianbaosModernwarfareModBlocks.EARTHPENETRATORBOMBRACK.get()
                || b instanceof EarthpenetratorbombrackBlock) {
            EarthpenetratorBombrackgoProcedure.execute(sl, rackPos.getX(), rackPos.getY(), rackPos.getZ());
            return true;
        }
        if (b instanceof com.yourname.radaraddon.munitions.heavy.HeavyBombRackBlock hb) {
            com.yourname.radaraddon.munitions.heavy.HeavyBombDrop.execute(sl, rackPos, hb.type); // same drop as the redstone path
            return true;
        }
        if (b == MianbaosModernwarfareModBlocks.AGM_MISSILE_1RACK.get()
                || b == MianbaosModernwarfareModBlocks.AGM_MISSILE_2RACK.get()
                || b == MianbaosModernwarfareModBlocks.AGM_MISSILE_3RACK.get()
                || b == MianbaosModernwarfareModBlocks.AGM_MISSILE_4RACK.get()
                || b instanceof AgmMissile1rackBlock
                || b instanceof AgmMissile2rackBlock
                || b instanceof AgmMissile3rackBlock
                || b instanceof AgmMissile4rackBlock) {
            if (!com.yourname.radaraddon.eo.OpticalWeaponService.canLaunchAgm(sl, rackPos)) return false;
            AgmMissilerackgoProcedure.execute(sl, rackPos.getX(), rackPos.getY(), rackPos.getZ());
            return true;
        }
        if (b == MianbaosModernwarfareModBlocks.TV_GUIDED_MISSILE_RACK.get()
                || b instanceof TvGuidedMissileRackBlock) {
            TvGuidedMissilerackgoProcedure.execute(sl, rackPos.getX(), rackPos.getY(), rackPos.getZ());
            return true;
        }
        if (b == MianbaosModernwarfareModBlocks.AG_MMISSILEMIXED_RACK.get()
                || b instanceof AGMmissilemixedRACKBlock
                || b instanceof AtgmMixedLauncherBlock) {
            AgmmissilemixedrackgoProcedure.execute(sl, rackPos.getX(), rackPos.getY(), rackPos.getZ());
            return true;
        }
        if (b == MianbaosModernwarfareModBlocks.GROUNDMISSILE_1.get()
                || b instanceof Groundmissile1Block) {
            Groundmissile1goProcedure.execute(sl, rackPos.getX(), rackPos.getY(), rackPos.getZ());
            return true;
        }
        if (b == MianbaosModernwarfareModBlocks.GROUNDMISSILE_2.get()
                || b instanceof Groundmissile2Block) {
            Groundmissile2goProcedure.execute(sl, rackPos.getX(), rackPos.getY(), rackPos.getZ());
            return true;
        }
        if (b == MianbaosModernwarfareModBlocks.GROUNDMISSILE_3.get()
                || b instanceof Groundmissile3Block) {
            Groundmissile3goProcedure.execute(sl, rackPos.getX(), rackPos.getY(), rackPos.getZ());
            return true;
        }
        if (b == MianbaosModernwarfareModBlocks.CLOSE_MISSILE_1RACK.get()
                || b instanceof CloseMissile1rackBlock
                || b == MianbaosModernwarfareModBlocks.CLOSE_MISSILE_2RACK.get()
                || b instanceof CloseMissile2rackBlock) {
            return CloseMissile1rackgoProcedure.execute(sl, rackPos.getX(), rackPos.getY(), rackPos.getZ());
        }
        if (b == MianbaosModernwarfareModBlocks.FAR_MISSILE_1RACK.get()
                || b instanceof FarMissile1rackBlock
                || b == MianbaosModernwarfareModBlocks.FAR_MISSILE_2RACK.get()
                || b instanceof FarMissile2rackBlock) {
            FarMissile1rackgoProcedure.execute(sl, rackPos.getX(), rackPos.getY(), rackPos.getZ());
            return true;
        }
        if (b == MianbaosModernwarfareModBlocks.MEDIUM_MISSILE_RACK.get()
                || b == MianbaosModernwarfareModBlocks.MEDIUM_RADAR_D_RACK.get()
                || b instanceof Missile2rackBlock) {
            Missile2rackgoProcedure.execute(sl, rackPos.getX(), rackPos.getY(), rackPos.getZ());
            return true;
        }
        if (b == MianbaosModernwarfareModBlocks.ARM_MISSILE_RACK.get()
                || b instanceof ArmMissilerackBlock) {
            ArmMissilerackgoProcedure.execute(sl, rackPos.getX(), rackPos.getY(), rackPos.getZ());
            return true;
        }
        if (b == MianbaosModernwarfareModBlocks.MIXEDRACKLASERMISSILE_4.get()
                || b == MianbaosModernwarfareModBlocks.MIXEDRACKLASERMISSILE_3.get()
                || b == MianbaosModernwarfareModBlocks.MIXEDRACKLASERMISSILE_2.get()
                || b == MianbaosModernwarfareModBlocks.MIXEDRACKLASERMISSILE_1.get()
                || b instanceof Mixedracklasermissile1Block
                || b instanceof Mixedracklasermissile2Block
                || b instanceof Mixedracklasermissile3Block
                || b instanceof Mixedracklasermissile4Block) {
            MixedracklasermissilefireProcedure.execute(sl, rackPos.getX(), rackPos.getY(), rackPos.getZ());
            return true;
        }
        if (b == MianbaosModernwarfareModBlocks.NUCLEARBOMBRACK.get() || b instanceof NuclearbombrackBlock) {
            Nuclear_bomb_rack_dropProcedure.execute(sl, rackPos.getX(), rackPos.getY(), rackPos.getZ(), true);
            return true;
        }
        if (com.yourname.radaraddon.munitions.kg.KgDrop.handles(b)) {
            return com.yourname.radaraddon.munitions.kg.KgDrop.fire(sl, rackPos);
        }
        if (b == MianbaosModernwarfareModBlocks.BOMBRACK.get() || b instanceof BombrackBlock) {
            BombrackgoProcedure.execute(sl, rackPos.getX(), rackPos.getY(), rackPos.getZ(), true);
            return true;
        }
        if (b == MianbaosModernwarfareModBlocks.CLUSTER_BOMBRACK.get() || b instanceof ClusterBombrackBlock) {
            ClusterBombrackgoProcedure.execute(sl, rackPos.getX(), rackPos.getY(), rackPos.getZ(), true);
            return true;
        }
        if (b == MianbaosModernwarfareModBlocks.FIRE_BOMBRACK.get() || b instanceof FireBombrackBlock) {
            FireBombrackgoProcedure.execute(sl, rackPos.getX(), rackPos.getY(), rackPos.getZ());
            return true;
        }
        if (b == MianbaosModernwarfareModBlocks.GASBOMBRACK.get() || b instanceof GasbombrackBlock) {
            GasbombrackgoProcedure.execute(sl, rackPos.getX(), rackPos.getY(), rackPos.getZ());
            return true;
        }
        if (b instanceof FarRocketPylonBlock pylon) {
            return FarRocketOps.fireFromPylon(sl, rackPos, pylon.kind());
        }
        if (b instanceof LittleBombRackBlock) {
            return LittleBombRackBlock.drop(sl, rackPos);
        }
        if (b instanceof com.yourname.radaraddon.minefield.MineDispenserRackBlock) {
            return com.yourname.radaraddon.minefield.GhostMineServer.dropFromRack(
                    sl, rackPos.getX(), rackPos.getY(), rackPos.getZ());
        }
        if (b == MianbaosModernwarfareModBlocks.MEDIUM_BOMBRACK.get() || b instanceof MediumBombrackBlock) {
            MediumBombrackgoProcedure.execute(sl, rackPos.getX(), rackPos.getY(), rackPos.getZ(), true);
            return true;
        }
        if (b == MianbaosModernwarfareModBlocks.MIXEDMEDIUMBOMBRACK_3.get()
                || b == MianbaosModernwarfareModBlocks.MIXEDMEDIUMBOMBRACK_2.get()
                || b == MianbaosModernwarfareModBlocks.MIXEDMEDIUMBOMBRACK_1.get()
                || b instanceof Mixedmediumbombrack1Block
                || b instanceof Mixedmediumbombrack2Block
                || b instanceof Mixedmediumbombrack3Block) {
            MixedmediumbombrackfireProcedure.execute(sl, rackPos.getX(), rackPos.getY(), rackPos.getZ());
            return true;
        }
        if (b == MianbaosModernwarfareModBlocks.HIGHRESISTANCEBOMBRACK.get() || b instanceof HighresistancebombrackBlock) {
            HighresistancebombrackgoProcedure.execute(sl, rackPos.getX(), rackPos.getY(), rackPos.getZ(), true);
            return true;
        }
        if (b == MianbaosModernwarfareModBlocks.NUCLEARCRUISEMISSILERACK.get() || b instanceof NuclearcruisemissilerackBlock) {
            Nuclear_cruise_missile_rack_goProcedure.execute(sl, rackPos.getX(), rackPos.getY(), rackPos.getZ());
            return true;
        }
        if (b instanceof AntiairmissilelauncherleftBlock
                || b instanceof AntiairmissilelauncherrightBlock
                || b == MianbaosModernwarfareModBlocks.ANTIAIRMISSILELAUNCHERLEFT.get()
                || b == MianbaosModernwarfareModBlocks.ANTIAIRMISSILELAUNCHERRIGHT.get()) {
            Anti_air_missile_launcher_second_fireProcedure.execute(sl, rackPos.getX(), rackPos.getY(), rackPos.getZ());
            return true;
        }
        if (isAaLauncher(b)) {
            AntiairmissilelaunchergoProcedure.execute(sl, rackPos.getX(), rackPos.getY(), rackPos.getZ());
            return true;
        }
        // 组装在炮座上：走座姿开火（含俯仰），优先 TAOV 红石脉冲
        if (FcrAaSlewBridge.tryFireMount(sl, rackPos)) {
            return true;
        }
        BlockEntity mountBe = ExistingBlockEntities.get(sl, rackPos);
        PitchOrientedContraptionEntity poce = CannonScopeAim.contraptionOf(mountBe);
        if (poce == null) poce = OrdinanceTelFcr.firstAa(mountBe);
        if (poce == null) poce = OrdinanceTelFcr.firstOrdinance(mountBe);
        if (poce != null && poce.getContraption() instanceof MountedAntiairLauncherContraption aa) {
            aa.fireShot(sl, poce);
            return true;
        }
        if (poce != null && poce.getContraption() instanceof com.yourname.radaraddon.bread.cannon.MountedOrdinanceContraption mo) {
            return mo.tryFireShot(sl, poce, rackPos);
        }
        return ContraptionRackAccess.tryFire(sl, rackPos);
    }

    /** CBC 炮座上已组装的挂架：世界格是空气，从 POCE 读弹种。pos 用挂架原格以便开火。 */
    @Nullable
    private static Slot classifyMountedPylon(@Nullable BlockEntity be, BlockPos mountPos) {
        PitchOrientedContraptionEntity poce = CannonScopeAim.contraptionOf(be);
        if (poce == null || !poce.isAlive()) return null;
        Contraption c = poce.getContraption();
        if (!(c instanceof MountedRackContraption) || c.getBlocks() == null || c.getBlocks().isEmpty()) {
            return null;
        }
        BlockPos anchor = c.anchor != null ? c.anchor : mountPos;
        for (var e : c.getBlocks().entrySet()) {
            StructureBlockInfo info = e.getValue();
            if (info == null || info.state() == null) continue;
            BlockPos local = e.getKey() != null ? e.getKey() : info.pos();
            BlockPos original = anchor.offset(local);
            Slot slot = classify(info.state(), original, c.presentBlockEntities.get(local));
            if (slot != null && slot.kind() != 21) {
                return new Slot(original.immutable(), slot.loaded(), slot.count(), slot.kind(), slot.rails());
            }
        }
        return null;
    }

    @Nullable
    private static Slot classifyAaMount(@Nullable BlockEntity be, BlockPos p) {
        PitchOrientedContraptionEntity poce = CannonScopeAim.contraptionOf(be);
        if (poce == null) poce = OrdinanceTelFcr.firstAa(be);
        if (poce == null || !(poce.getContraption() instanceof MountedAntiairLauncherContraption aa)) {
            return null;
        }
        int ammo = 0;
        for (BlockEntity launcherBe : aa.presentBlockEntities.values()) {
            if (AntiairLauncherTriad.isLauncherBe(launcherBe)) {
                ammo += AaLauncherAmmo.ammoCount(launcherBe);
            }
        }
        return new Slot(p, ammo > 0, ammo, (byte) 21);
    }

    @Nullable
    private static Slot classifyOrdinanceMount(@Nullable BlockEntity be, BlockPos p) {
        PitchOrientedContraptionEntity poce = CannonScopeAim.contraptionOf(be);
        if (poce == null) poce = OrdinanceTelFcr.firstOrdinance(be);
        if (poce == null || !(poce.getContraption() instanceof com.yourname.radaraddon.bread.cannon.MountedOrdinanceContraption mo)) {
            return null;
        }
        var layout = com.yourname.radaraddon.ordnance.OrdinanceScan.scanContraption(mo, null);
        boolean stacked = layout != null && layout.length() >= 3;
        return new Slot(p, stacked, stacked ? 1 : 0, KIND_ORDINANCE);
    }

    public static boolean isAaLauncher(Block b) {
        return b instanceof MountableAaLauncher
                || b instanceof AntiairmissilelauncherblockBlock
                || b instanceof AntiairmissilelauncherleftBlock
                || b instanceof AntiairmissilelauncherrightBlock
                || b instanceof MixedmissilelauncherH1Block
                || b instanceof AntitankemissilelauncherBlock
                || b == MianbaosModernwarfareModBlocks.ANTIAIRMISSILELAUNCHERBLOCK.get()
                || b == MianbaosModernwarfareModBlocks.ANTIAIRMISSILELAUNCHERLEFT.get()
                || b == MianbaosModernwarfareModBlocks.ANTIAIRMISSILELAUNCHERRIGHT.get()
                || b == MianbaosModernwarfareModBlocks.MIXEDMISSILELAUNCHER_H_1.get()
                || b == MianbaosModernwarfareModBlocks.ANTITANKEMISSILELAUNCHER.get();
    }

    /** Fleet launcher rounds on the anti-ship / SAM rack kind (Harpoon, Kh-35U, Kh-32, ONIKS, Termit, ESSM, SM-6):
     *  radar / INS seekers, no EO; the targeting pod neither lists nor cues them. */
    public static boolean isFleetRadarRound(net.minecraft.server.level.ServerLevel sl, BlockPos p) {
        if (sl == null || p == null) return false;
        BlockState st = com.yourname.radaraddon.eo.EoWingmanStations.rackState(sl, p);
        if (st == null && sl.isLoaded(p)) st = sl.getBlockState(p);
        if (st == null || !(st.getBlock() instanceof com.yourname.radaraddon.fleet.FleetLauncherBlock)) {
            BlockState carried = com.yourname.radaraddon.bread.cannon.ContraptionRackAccess.stateAt(sl, p); // structure rack
            if (carried != null) st = carried;
        }
        return st != null && st.getBlock() instanceof com.yourname.radaraddon.fleet.FleetLauncherBlock f
                && com.yourname.radaraddon.fleet.FleetRackKinds.isFleetRadarKind(f.kind.round.rackKind());
    }
}
