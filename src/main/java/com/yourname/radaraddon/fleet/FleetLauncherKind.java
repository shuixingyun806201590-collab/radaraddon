package com.yourname.radaraddon.fleet;

/** Display geometry and capacity; independent from missile flight profile. */
public enum FleetLauncherKind {
 HARPOON_RACK("rgm84_rack",FleetRound.HARPOON,1,0),
 SPIKE_BOX("spike_nlos_box",FleetRound.SPIKE,1,12),
 SPIKE_TWIN("spike_nlos_twin",FleetRound.SPIKE,2,12),
 ONIKS_TUBE("p800_canister",FleetRound.ONIKS,1,24),
 ONIKS_TWIN("p800_twin_launcher",FleetRound.ONIKS,2,24),
 VLS("3s14_vls",FleetRound.ONIKS,8,36),
 TERMIT_RACK("p15_rack",FleetRound.TERMIT,1,0),
 TERMIT_BOX("p15_launcher",FleetRound.TERMIT,1,24),
 ESSM_CELL("mk41_essm_cell",FleetRound.ESSM,1,24),
 ESSM_VLS("mk41_essm_vls",FleetRound.ESSM,8,24),
 SM6_CELL("mk41_sm6_cell",FleetRound.SM6,1,30),
 SM6_VLS("mk41_sm6_vls",FleetRound.SM6,8,30),
 SM6_TUBE("sm6_canister",FleetRound.SM6,1,30),
 MK62_RACK("mk62_rack",FleetRound.MK62,1,0),
 KH38MT_RACK("kh38mt_rack",FleetRound.KH38MT,1,0),
 LD10_RACK("ld10_rack",FleetRound.LD10,1,0),
 KH58_RACK("kh58_rack",FleetRound.KH58,1,0),
 KH31P_RACK("kh31p_rack",FleetRound.KH31P,1,0),
 AIM54_RACK("aim54c_rack",FleetRound.AIM54,1,0),
 AIM260_RACK("aim260a_rack",FleetRound.AIM260,1,0),
 R37M_RACK("r37m_rack",FleetRound.R37M,1,0),
 S400_QUAD_40N6("s400_quad_40n6",FleetRound.S400_40N6,4,38),
 S400_QUAD_48N6("s400_quad_48n6",FleetRound.S400_48N6,4,38),
 S400_SINGLE_40N6("s400_single_40n6",FleetRound.S400_40N6,1,38),
 S400_SINGLE_48N6("s400_single_48n6",FleetRound.S400_48N6,1,38),
 S400_SINGLE_9M96E2("s400_single_9m96e2",FleetRound.S400_9M96E2,1,38),
 PATRIOT_PAC2("patriot_launcher_pac2",FleetRound.PAC2,4,29),
 PATRIOT_PAC3_MSE("patriot_launcher_pac3_mse",FleetRound.PAC3_MSE,12,29),
 PATRIOT_SINGLE_PAC2("patriot_single_pac2",FleetRound.PAC2,1,29),
 PATRIOT_SINGLE_PAC3_MSE("patriot_single_pac3_mse",FleetRound.PAC3_MSE,1,29),
 KH35U_RACK("kh35u_rack",FleetRound.KH35U,1,0),
 KH32_RACK("kh32_rack",FleetRound.KH32,1,0),
 /** APU-6: six Vikhr tubes under the ordinary rack (art/vikhr, upper 2 / lower 4). */
 VIKHR_APU6("vikhr_apu6",FleetRound.VIKHR,6,0),
 O25("o25_launcher",FleetRound.S25O,1,0),
 /**
  * ART-INT-1 (art/sea-sparrow-quad-20261105): RIM-7 four-cell box, no base. User 11-05: Sea Sparrow is a medium
  * anti-missile, so it fires FleetRound.SEA_SPARROW (APS interceptor, rack kind 79), lid delay 24 as the MK41 cell.
  * Horizontal, along the facing; CBC-mountable like every fleet launcher (MountedRackContraption / ContraptionRackAccess).
  */
 SEA_SPARROW_QUAD("sea_sparrow_quad",FleetRound.SEA_SPARROW,4,24),
 AIR_MEDIUM_ANTISHIP_RACK("air_medium_antiship_rack",FleetRound.AIR_MEDIUM_ANTISHIP,1,0);
 public final String id; public final FleetRound round; public final int cells,openTicks;
 FleetLauncherKind(String id,FleetRound r,int cells,int open){this.id=id;round=r;this.cells=cells;openTicks=open;}
 public boolean sam(){return round.sam();}
 public boolean coldSam(){return sam()&&!id.startsWith("patriot");}
 /** Delayed launch handed to the FCR by the exact projectile (SamRadarLink), never by searching near the rack: land SAMs and SM-6 (FCR-W1). */
 public boolean exactHandoff(){return sam()||round==FleetRound.SM6;}
 public boolean ejectsCap(){return this==ONIKS_TUBE||this==ONIKS_TWIN;}
 public boolean standardRack(){return round.newRackRound()||round.meshModel()||this==HARPOON_RACK||this==MK62_RACK||this==KH38MT_RACK;}
 public static FleetLauncherKind ordinaryRack(FleetRound r){if(r==FleetRound.S25O)return null;for(var k:values())if(k.standardRack()&&k.round==r)return k;return null;}
 public boolean mk41(){return this==ESSM_CELL||this==ESSM_VLS||this==SM6_CELL||this==SM6_VLS;}
 public boolean vertical(){return coldSam()||mk41()||this==SM6_TUBE||this==VLS||this==ONIKS_TUBE||this==ONIKS_TWIN;}
}
