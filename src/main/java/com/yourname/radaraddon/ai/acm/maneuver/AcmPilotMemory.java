package com.yourname.radaraddon.ai.acm.maneuver;

import com.yourname.radaraddon.ai.acm.AcmGenome;

/**
 * 大脑里每架机的私有记忆：性格、反应缓冲、能量账、BFM/BVR 状态。不存档（种子可复现）。
 * 顶层类，勿写内部类型。
 */
public final class AcmPilotMemory {

	public final long shipId;
	public final AcmPersona persona;
	public final AcmReaction reaction;
	/** 机体能量参数；直升机为 null（大脑原样放行）。对齐机体偏航率时由 AcmManeuverBrain.setMaxTurn 替换。 */
	public AcmEnergy energy;
	public AcmEnergyState state;
	public final AcmBfmState bfm = new AcmBfmState();
	public final AcmBvrState bvr = new AcmBvrState();
	public final AcmMotionRing motion = new AcmMotionRing();
	public final AcmHighYoyoState yoyo = new AcmHighYoyoState();
	public final AcmLagState lag = new AcmLagState();
	public final AcmScissorsState scissors = new AcmScissorsState();
	public AcmHighYoyoParams yoyoParams = new AcmHighYoyoParams();
	public AcmLagParams lagParams = new AcmLagParams();
	public AcmScissorsParams scissorsParams = new AcmScissorsParams();
	public AcmPairParams pairParams = new AcmPairParams();
	public int pairTicks;
	public long lastTick = Long.MIN_VALUE;
	public boolean wvr;
	public int decision;
	public String label = "";
	/** 上一拍目标速度（估计目标转弯圆用）。 */
	public AcmVec prevTargetVel;
	public long prevTargetId;
	public long prevTargetTick = Long.MIN_VALUE;
	/** 该机生效的参数行（基准分配或难度档 tiers.json）；null = 常量 + 按船号生成的性格（训练前行为）。 */
	public final AcmGenome genome;
	/** FIGHT 内新战术保持拍数（高悠悠 / 滞后 / 剪刀）；随记忆重建清零。 */
	public int yoyoTicks;
	public int lagTicks;
	public int scissorsTicks;

	public AcmPilotMemory(long shipId, AcmPersona persona, AcmEnergy energy) {
		this(shipId, persona, energy, null);
	}

	public AcmPilotMemory(long shipId, AcmPersona persona, AcmEnergy energy, AcmGenome genome) {
		this.shipId = shipId;
		this.persona = persona;
		this.energy = energy;
		this.reaction = new AcmReaction(persona.reactionTicks);
		this.genome = genome;
		this.yoyoParams = AcmHighYoyoParams.forEnergy(energy);
		this.lagParams = AcmLagParams.forEnergy(energy);
		this.scissorsParams = AcmScissorsParams.forEnergy(energy);
		this.pairParams = AcmPairParams.forEnergy(energy);
	}
}
