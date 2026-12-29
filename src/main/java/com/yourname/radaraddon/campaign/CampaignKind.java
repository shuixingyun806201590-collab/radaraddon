package com.yourname.radaraddon.campaign;

public enum CampaignKind {
    FIGHTER(100,12,4,15,70), BOMBER(180,24,7,25,40), SHIP(600,18,12,65,12),
    RADAR(150,6,8,8,0), PAC2(250,6,5,10,0), PAC3(250,6,5,10,0),
    COMMAND(200,5,4,5,0), SUPPLY(200,5,3,5,0),
    /** 岸舰导弹发射车（Bastion 式，双联装 P-800）。 */
    ASM(250,6,5,12,0),
    /** 武装直升机（用户 10-19：只打船、占战斗机名额）。按名字存档，加在末尾不影响旧档。 */
    HELI(120,10,5,14,35),
    /** 工兵（用户 10-20）：工兵补给点上的工程车，补给点的固定部件。 */
    ENGINEER(150,5,4,5,0),
    /** 节点近防炮（用户 10-20）：每个节点一座，只打 300 格内的 VS 船/载具和玩家。按名字存档，加在末尾。 */
    CIWS(200,3,4,3,0),
    /** 节点地面载具（用户 10-21，CampaignVehicles）：道尔中距防空、猎豹近距防空、按蓝图区分的地面装甲。固定部件；碰撞盒取方形（停放朝向不定）。 */
    TOR(260,6,5.5,6,0), GEPARD(200,6,4.5,6,0), ARMOR(150,6,3,6,0),
    /** BM-30 龙卷风火箭炮（用户 10-26，CampaignMlrs）：据点支线「摧毁敌方火箭炮」的炮兵连，定时齐射正在防守的节点。按名字存档，加在末尾。 */
    SMERCH(220,12,7,12,0),
    TRUCK(100,12,6,6,4),
    /** Old campaign_t72 block only. Slot 14 remains the armor category for kill packets. */
    T72(150,6,3,6,0);
    public final double hp,dx,dy,dz,speed;
    CampaignKind(double hp,double dx,double dy,double dz,double speed){this.hp=hp;this.dx=dx;this.dy=dy;this.dz=dz;this.speed=speed;}
    public boolean mobile(){return speed>0;}
    public String rewardKey(){return this==FIGHTER||this==HELI?"fighter":this==BOMBER?"bomber":this==SHIP?"ship":"component";}
}
