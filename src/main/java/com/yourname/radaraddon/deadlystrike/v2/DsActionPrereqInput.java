package com.yourname.radaraddon.deadlystrike.v2;

public record DsActionPrereqInput(
		DsActionKind kind,
		DsWeaponStock stock,
		DsGuidanceHint guidanceHint,
		boolean hasFixPoint,
		boolean hasLaserSource,
		boolean hasOpticalLock,
		boolean emitterCueInCone,
		boolean envelopeOk,
		boolean selfDefenseActive) {}
