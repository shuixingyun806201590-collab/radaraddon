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
    CIWS(200,3,4,3,0);
    public final double hp,dx,dy,dz,speed;
    CampaignKind(double hp,double dx,double dy,double dz,double speed){this.hp=hp;this.dx=dx;this.dy=dy;this.dz=dz;this.speed=speed;}
    public boolean mobile(){return speed>0;}
    public String rewardKey(){return this==FIGHTER||this==HELI?"fighter":this==BOMBER?"bomber":this==SHIP?"ship":"component";}
}
