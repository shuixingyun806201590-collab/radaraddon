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
 R37M_RACK("r37m_rack",FleetRound.R37M,1,0);
 public final String id; public final FleetRound round; public final int cells,openTicks;
 FleetLauncherKind(String id,FleetRound r,int cells,int open){this.id=id;round=r;this.cells=cells;openTicks=open;}
 public boolean ejectsCap(){return this==ONIKS_TUBE||this==ONIKS_TWIN;}
 public boolean standardRack(){return round.newRackRound()||this==HARPOON_RACK||this==MK62_RACK||this==KH38MT_RACK;}
 public static FleetLauncherKind ordinaryRack(FleetRound r){for(var k:values())if(k.standardRack()&&k.round==r)return k;return null;}
 public boolean mk41(){return this==ESSM_CELL||this==ESSM_VLS||this==SM6_CELL||this==SM6_VLS;}
 public boolean vertical(){return mk41()||this==SM6_TUBE||this==VLS||this==ONIKS_TUBE||this==ONIKS_TWIN;}
}
