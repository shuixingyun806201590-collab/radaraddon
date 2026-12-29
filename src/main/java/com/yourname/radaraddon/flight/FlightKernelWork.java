package com.yourname.radaraddon.flight;

/**
 * Pure flight formulas, sealed at packaging. Default rigid profiles keep their original path.
 * Legacy aero integration keeps speed while turning and converts structural G with /400.
 */
public final class FlightKernelWork {

    private FlightKernelWork() {}

    private static final double TICK_SECONDS = 0.05;
    private static final int RIGID_SUBSTEPS = 4;
    private static final double RIGID_DT = TICK_SECONDS / RIGID_SUBSTEPS;

    /** Coaxial parallel-axis sums; separate dry/fuel centers preserve inertia during fuel consumption. */
    public static MunitionProfile assemble(MunitionProfile template,FlightAssemblyInput input) {
        double dry=0,fuel=0,dryFirst=0,fuelFirst=0;
        for(FlightAssemblyModule m:input.modules()) {
            dry+=m.dryKg(); fuel+=m.fuelKg(); dryFirst+=m.dryKg()*m.centerZ(); fuelFirst+=m.fuelKg()*m.centerZ();
        }
        double dryZ=dryFirst/dry,fuelZ=fuel>0?fuelFirst/fuel:dryZ;
        double dix=0,diz=0,fix=0,fiz=0;
        for(FlightAssemblyModule m:input.modules()) {
            double axial=.5*m.radius()*m.radius(),transverse=(3*m.radius()*m.radius()+m.length()*m.length())/12;
            dix+=m.dryKg()*(transverse+(m.centerZ()-dryZ)*(m.centerZ()-dryZ)); diz+=m.dryKg()*axial;
            fix+=m.fuelKg()*(transverse+(m.centerZ()-fuelZ)*(m.centerZ()-fuelZ)); fiz+=m.fuelKg()*axial;
        }
        double[] durations=new double[0],thrust=new double[0],flow=new double[0];
        if(input.engine()!=null) {
            if(fuel<=0)throw new IllegalArgumentException("Powered assembly needs actual fuel");
            FlightAssemblyEngine e=input.engine();
            durations=new double[]{e.boostSeconds(),e.sustainSeconds()};
            thrust=new double[]{(dry+fuel)*e.boostAcceleration(),(dry+fuel)*e.sustainAcceleration()};
            flow=new double[]{fuel*e.boostFuelFraction()/e.boostSeconds(),fuel*(1-e.boostFuelFraction())/e.sustainSeconds()};
        }
        return template.withAssembly(dry,fuel,dix,dix,diz,fix,fix,fiz,new FlightMassCenters(dryZ,fuelZ),durations,thrust,flow);
    }

    /** No world access, shared mutable state, per-stage allocation or speed floor/cap. */
    public static void step(MunitionProfile profile, MunitionState input, FlightCommand command,
                            EnvironmentSnapshot environment, FlightStepResult output, FlightScratch scratch) {
        if (output == null || scratch == null) throw new IllegalArgumentException("output and scratch are required");
        output.valid = false;
        output.statusCode = FlightStepResult.INVALID_INPUT;
        if (profile == null || input == null || command == null || environment == null
                || !input.isFinite() || !command.isFinite() || !environment.isFinite()
                || !profile.controls.accepts(input)
                || input.fuelMassKg > profile.initialFuelMassKg + 1.0e-9
                || Math.abs(input.massKg - profile.dryMassKg - input.fuelMassKg) > 1.0e-8 * input.massKg) return;
        double[] state = scratch.state;
        state[0] = input.positionX; state[1] = input.positionY; state[2] = input.positionZ;
        state[3] = input.velocityX; state[4] = input.velocityY; state[5] = input.velocityZ;
        state[6] = input.quaternionX; state[7] = input.quaternionY; state[8] = input.quaternionZ; state[9] = input.quaternionW;
        state[10] = input.angularVelocityX; state[11] = input.angularVelocityY; state[12] = input.angularVelocityZ;
        if (!normalizeRigidQuaternion(state)) { output.statusCode = FlightStepResult.NUMERIC_FAILURE; return; }
        double fuel = input.fuelMassKg;
        double engineClock = input.engineElapsedSeconds;
        boolean ignited = input.enginePhase != MunitionState.ENGINE_UNIGNITED || command.ignitionRequested;
        boolean coasting = input.enginePhase == MunitionState.ENGINE_COAST;
        double throttle = clamp(command.throttle, 0, 1);
        scratch.surfaceX=input.surfaceX; scratch.surfaceY=input.surfaceY; scratch.surfaceZ=input.surfaceZ;
        output.pathX[0] = state[0]; output.pathY[0] = state[1]; output.pathZ[0] = state[2];
        for (int substep = 0; substep < RIGID_SUBSTEPS; substep++) {
            FlightCommand applied=command;
            if(profile.controls.axes()!=0) {
                autopilot(profile,command.guidance,state,input.elapsedSeconds+substep*RIGID_DT,scratch);
                applied=scratch.actuatorCommand;
            }
            engineInterval(profile, engineClock, fuel, ignited && !coasting ? throttle : 0, RIGID_DT, scratch);
            rigidDerivative(profile, applied, environment, state, 0, scratch, scratch.k1);
            rigidStage(state, scratch.k1, RIGID_DT * .5, scratch.temporary);
            rigidDerivative(profile, applied, environment, scratch.temporary, RIGID_DT * .5, scratch, scratch.k2);
            rigidStage(state, scratch.k2, RIGID_DT * .5, scratch.temporary);
            rigidDerivative(profile, applied, environment, scratch.temporary, RIGID_DT * .5, scratch, scratch.k3);
            rigidStage(state, scratch.k3, RIGID_DT, scratch.temporary);
            rigidDerivative(profile, applied, environment, scratch.temporary, RIGID_DT, scratch, scratch.k4);
            for (int j = 0; j < state.length; j++) {
                state[j] += RIGID_DT / 6 * (scratch.k1[j] + 2 * scratch.k2[j] + 2 * scratch.k3[j] + scratch.k4[j]);
            }
            if (!normalizeRigidQuaternion(state) || !finiteRigidState(state)) {
                output.statusCode = FlightStepResult.NUMERIC_FAILURE;
                return;
            }
            fuel = Math.max(0, fuel - scratch.fuelUsed);
            if (ignited) engineClock += RIGID_DT;
            output.pathX[substep + 1] = state[0];
            output.pathY[substep + 1] = state[1];
            output.pathZ[substep + 1] = state[2];
        }
        MunitionState next = output.nextState;
        next.copyFrom(input);
        next.surfaceX=scratch.surfaceX; next.surfaceY=scratch.surfaceY; next.surfaceZ=scratch.surfaceZ;
        next.positionX = state[0]; next.positionY = state[1]; next.positionZ = state[2];
        next.velocityX = state[3]; next.velocityY = state[4]; next.velocityZ = state[5];
        next.quaternionX = state[6]; next.quaternionY = state[7]; next.quaternionZ = state[8]; next.quaternionW = state[9];
        next.angularVelocityX = state[10]; next.angularVelocityY = state[11]; next.angularVelocityZ = state[12];
        next.elapsedSeconds = input.elapsedSeconds + TICK_SECONDS;
        next.engineElapsedSeconds = engineClock;
        next.fuelMassKg = fuel;
        next.massKg = profile.dryMassKg + fuel;
        next.enginePhase = coasting ? MunitionState.ENGINE_COAST
                : ignited ? enginePhase(profile, engineClock, fuel) : MunitionState.ENGINE_UNIGNITED;
        output.valid = next.isFinite();
        output.statusCode = output.valid ? FlightStepResult.OK : FlightStepResult.NUMERIC_FAILURE;
    }

    /** Fixed-substep attitude controller. Actuators request moments, never overwrite velocity. */
    private static void autopilot(MunitionProfile p, FlightGuidance g, double[] y, double elapsed, FlightScratch s) {
        ControlSurfaceProfile limits=p.controls;
        double requestX=0,requestY=0,requestZ=0;
        if(g.active && elapsed>=limits.deploymentSeconds() && elapsed<=g.expiresAtSeconds) {
            double dx=g.directionOnly?g.x:g.x-y[0], dy=g.directionOnly?g.y:g.y-y[1], dz=g.directionOnly?g.z:g.z-y[2];
            double distance=Math.sqrt(dx*dx+dy*dy+dz*dz);
            if(distance>1e-8) {
                dx/=distance; dy/=distance; dz/=distance;
                double qx=y[6],qy=y[7],qz=y[8],qw=y[9];
                double m00=1-2*(qy*qy+qz*qz),m10=2*(qx*qy+qz*qw),m20=2*(qx*qz-qy*qw);
                double m01=2*(qx*qy-qz*qw),m11=1-2*(qx*qx+qz*qz),m21=2*(qy*qz+qx*qw);
                double m02=2*(qx*qz+qy*qw),m12=2*(qy*qz-qx*qw),m22=1-2*(qx*qx+qy*qy);
                double speed=Math.sqrt(y[3]*y[3]+y[4]*y[4]+y[5]*y[5]);
                double view=speed>1e-8?(dx*y[3]+dy*y[4]+dz*y[5])/speed:dx*m02+dy*m12+dz*m22;
                if(view+1e-12>=Math.cos(g.fieldOfViewRad)) {
                    double bx=dx*m00+dy*m10+dz*m20,by=dx*m01+dy*m11+dz*m21,bz=dx*m02+dy*m12+dz*m22;
                    double cross=Math.hypot(bx,by),angle=Math.atan2(cross,bz);
                    double errorX=cross>1e-10?-by*angle/cross:0;
                    double errorY=cross>1e-10?bx*angle/cross:(bz<0?Math.PI:0);
                    requestX=limits.attitudeGain()*errorX-limits.rateDamping()*y[10];
                    requestY=limits.attitudeGain()*errorY-limits.rateDamping()*y[11];
                    requestZ=-limits.rateDamping()*y[12];
                }
            }
        }
        double max=limits.maxDeflectionRad(),slew=limits.slewRadPerSecond()*RIGID_DT;
        s.surfaceX=surface(s.surfaceX,requestX,max,slew,(limits.axes()&ControlSurfaceProfile.X)!=0);
        s.surfaceY=surface(s.surfaceY,requestY,max,slew,(limits.axes()&ControlSurfaceProfile.Y)!=0);
        s.surfaceZ=surface(s.surfaceZ,requestZ,max,slew,(limits.axes()&ControlSurfaceProfile.Z)!=0);
        // The derivative applies dynamic-pressure and total-moment limits at every RK stage.
        s.actuatorCommand.bodyTorqueX=p.maxControlTorque*s.surfaceX/max;
        s.actuatorCommand.bodyTorqueY=p.maxControlTorque*s.surfaceY/max;
        s.actuatorCommand.bodyTorqueZ=p.maxControlTorque*s.surfaceZ/max;
    }

    private static double surface(double current,double requested,double max,double slew,boolean allowed) {
        return allowed?clamp(current+clamp(clamp(requested,-max,max)-current,-slew,slew),-max,max):0;
    }

    /** Gameplay atmosphere; deterministic for time/altitude/seed and independent of population/order. */
    public static void sampleEnvironment(long seed, long gameTick, double altitude, EnvironmentSnapshot out) {
        if (out == null || !Double.isFinite(altitude) || !Double.isFinite(out.seaLevelDensity) || out.seaLevelDensity < 0
                || !Double.isFinite(out.gustAmplitude) || out.gustAmplitude < 0
                || !Double.isFinite(out.meanWindX) || !Double.isFinite(out.meanWindY) || !Double.isFinite(out.meanWindZ)) {
            throw new IllegalArgumentException("invalid atmosphere inputs");
        }
        long mixed = seed;
        mixed = (mixed ^ (mixed >>> 30)) * 0xbf58476d1ce4e5b9L;
        mixed = (mixed ^ (mixed >>> 27)) * 0x94d049bb133111ebL;
        mixed ^= mixed >>> 31;
        double phase = (mixed >>> 11) * 0x1.0p-53 * Math.PI * 2;
        double time = gameTick * TICK_SECONDS;
        double amplitude = out.gustAmplitude;
        out.windX = out.meanWindX + amplitude * (.65 * Math.sin(time * .21 + phase) + .35 * Math.sin(time * .67 + phase * 1.7));
        out.windY = out.meanWindY + amplitude * .15 * Math.sin(time * .37 + phase * .5 + altitude * .002);
        out.windZ = out.meanWindZ + amplitude * (.65 * Math.cos(time * .17 + phase) + .35 * Math.cos(time * .53 - phase * .8));
        out.densityKgPerBlock3 = out.seaLevelDensity * Math.max(.05, Math.exp(-Math.max(0, altitude - 63) / 2300));
    }

    /** Integrate piecewise engine schedules exactly over this substep, including fuel exhaustion. */
    private static void engineInterval(MunitionProfile p, double clock, double fuel, double throttle, double dt, FlightScratch s) {
        double cursor = 0, impulse = 0, remaining = fuel;
        for (int stage = 0; stage < p.stageCount(); stage++) {
            double end = cursor + p.stageDurationSeconds(stage);
            double overlap = Math.max(0, Math.min(clock + dt, end) - Math.max(clock, cursor));
            double flow = p.stageMassFlowKgPerSecond(stage) * throttle;
            if (overlap > 0 && flow > 0 && remaining > 0) {
                double duration = Math.min(overlap, remaining / flow);
                remaining = Math.max(0, remaining - duration * flow);
                impulse += p.stageThrustNewtons(stage) * throttle * duration;
            }
            cursor = end;
        }
        s.thrust = impulse / dt;
        s.fuelStart = fuel;
        s.fuelUsed = fuel - remaining;
        s.fuelRate = s.fuelUsed / dt;
    }

    private static int enginePhase(MunitionProfile p, double clock, double fuel) {
        if (fuel <= 1.0e-12) return MunitionState.ENGINE_COAST;
        double end = 0;
        for (int stage = 0; stage < p.stageCount(); stage++) {
            end += p.stageDurationSeconds(stage);
            if (clock + 1.0e-12 < end) return stage + 1;
        }
        return MunitionState.ENGINE_COAST;
    }

    private static void rigidStage(double[] state, double[] derivative, double dt, double[] target) {
        for (int j = 0; j < state.length; j++) target[j] = state[j] + derivative[j] * dt;
    }

    private static boolean normalizeRigidQuaternion(double[] state) {
        double n2 = state[6] * state[6] + state[7] * state[7] + state[8] * state[8] + state[9] * state[9];
        if (!Double.isFinite(n2) || n2 < 1.0e-20) return false;
        double inverse = 1 / Math.sqrt(n2);
        for (int j = 6; j <= 9; j++) state[j] *= inverse;
        return true;
    }

    private static boolean finiteRigidState(double[] state) {
        for (double value : state) if (!Double.isFinite(value)) return false;
        return true;
    }

    private static void rigidDerivative(MunitionProfile p, FlightCommand c, EnvironmentSnapshot e,
                                        double[] y, double time, FlightScratch s, double[] d) {
        double qx = y[6], qy = y[7], qz = y[8], qw = y[9];
        double inverse = 1 / Math.sqrt(qx * qx + qy * qy + qz * qz + qw * qw);
        qx *= inverse; qy *= inverse; qz *= inverse; qw *= inverse;
        double m00 = 1 - 2 * (qy * qy + qz * qz), m01 = 2 * (qx * qy - qz * qw), m02 = 2 * (qx * qz + qy * qw);
        double m10 = 2 * (qx * qy + qz * qw), m11 = 1 - 2 * (qx * qx + qz * qz), m12 = 2 * (qy * qz - qx * qw);
        double m20 = 2 * (qx * qz - qy * qw), m21 = 2 * (qy * qz + qx * qw), m22 = 1 - 2 * (qx * qx + qy * qy);
        double wx = y[10], wy = y[11], wz = y[12];
        double ax = y[3] - e.windX, ay = y[4] - e.windY, az = y[5] - e.windZ;
        double speed2 = ax * ax + ay * ay + az * az, speed = Math.sqrt(speed2);
        double unitX = 0, unitY = 0, unitZ = 0;
        if (speed > 1.0e-12) { unitX = ax / speed; unitY = ay / speed; unitZ = az / speed; }
        double pressure = .5 * e.densityKgPerBlock3 * speed2;
        double pressureArea = pressure * p.referenceArea;
        double alignment = clamp(m02 * unitX + m12 * unitY + m22 * unitZ, -1, 1);
        double liftX = m02 - alignment * unitX, liftY = m12 - alignment * unitY, liftZ = m22 - alignment * unitZ;
        double liftNorm = Math.sqrt(liftX * liftX + liftY * liftY + liftZ * liftZ);
        double cl = Math.min(p.maxLiftCoefficient, p.liftSlopePerRad * Math.max(0, alignment) * liftNorm);
        double liftScale = speed > 1.0e-12 && liftNorm > 1.0e-12 ? pressureArea * cl / liftNorm : 0;
        double drag = pressureArea * (p.zeroLiftDragCoefficient + p.inducedDragFactor * cl * cl);
        // Live 16x -> 0.1x retuning must brake, not overflow RK4's fixed substep.
        // A positive passive damping bound; inactive near equilibrium and for all default profiles.
        double dragKeep = p.flightTuned && drag > 0
                ? Math.min(1, .5 * p.dryMassKg * speed / (RIGID_DT * drag)) : 1;
        drag *= dragKeep;
        double forceX = -unitX * drag + liftX * liftScale + m02 * s.thrust;
        double forceY = -unitY * drag + liftY * liftScale + m12 * s.thrust;
        double forceZ = -unitZ * drag + liftZ * liftScale + m22 * s.thrust;

        // A passive fin force at r=(0,0,-arm) includes local rotational airflow.
        // Its translational + angular air-relative work is -k*(localX^2+localY^2).
        double bodyAirX = m00 * ax + m10 * ay + m20 * az;
        double bodyAirY = m01 * ax + m11 * ay + m21 * az;
        double bodyAirZ = m02 * ax + m12 * ay + m22 * az;
        double localX = bodyAirX - wy * p.stabilityArmBlocks;
        double localY = bodyAirY + wx * p.stabilityArmBlocks;
        double localSpeed = Math.sqrt(localX * localX + localY * localY + bodyAirZ * bodyAirZ);
        double finCoefficient = .5 * e.densityKgPerBlock3 * p.referenceArea * p.crossflowDragCoefficient * localSpeed;
        double finX = -finCoefficient * localX, finY = -finCoefficient * localY;
        s.diagLiftN = pressureArea * cl;
        s.diagInducedN = pressureArea * p.inducedDragFactor * cl * cl * dragKeep;
        s.diagZeroDragN = pressureArea * p.zeroLiftDragCoefficient * dragKeep;
        s.diagCrossflowN = Math.hypot(finX, finY);
        s.diagThrustN = s.thrust;
        forceX += m00 * finX + m01 * finY;
        forceY += m10 * finX + m11 * finY;
        forceZ += m20 * finX + m21 * finY;
        double damping = p.angularDamping * e.densityKgPerBlock3;
        double torqueX = p.stabilityArmBlocks * finY - damping * wx;
        double torqueY = -p.stabilityArmBlocks * finX - damping * wy;
        double torqueZ = -damping * wz;
        double authority = Math.min(1, pressure / p.controlReferencePressure);
        double controlX = m00 * c.bodyForceX + m01 * c.bodyForceY + m02 * c.bodyForceZ;
        double controlY = m10 * c.bodyForceX + m11 * c.bodyForceY + m12 * c.bodyForceZ;
        double controlZ = m20 * c.bodyForceX + m21 * c.bodyForceY + m22 * c.bodyForceZ;
        double axialControl = controlX * unitX + controlY * unitY + controlZ * unitZ;
        controlX -= axialControl * unitX; controlY -= axialControl * unitY; controlZ -= axialControl * unitZ;
        double requestedForce = Math.sqrt(controlX * controlX + controlY * controlY + controlZ * controlZ);
        double forceScale = requestedForce > 0 ? Math.min(1, p.maxControlForce * authority / requestedForce) : 0;
        forceX += controlX * forceScale; forceY += controlY * forceScale; forceZ += controlZ * forceScale;
        double requestedTorque = Math.sqrt(c.bodyTorqueX * c.bodyTorqueX + c.bodyTorqueY * c.bodyTorqueY + c.bodyTorqueZ * c.bodyTorqueZ);
        double torqueScale = requestedTorque > 0 ? Math.min(1, p.maxControlTorque * authority / requestedTorque) : 0;
        torqueX += c.bodyTorqueX * torqueScale; torqueY += c.bodyTorqueY * torqueScale; torqueZ += c.bodyTorqueZ * torqueScale;

        double fuel = Math.max(0, s.fuelStart - s.fuelRate * time);
        double mass = p.dryMassKg + fuel;
        double fuelFraction = p.initialFuelMassKg > 0 ? fuel / p.initialFuelMassKg : 0;
        double ix = p.dryInertiaX + p.fuelInertiaX * fuelFraction;
        double iy = p.dryInertiaY + p.fuelInertiaY * fuelFraction;
        double iz = p.dryInertiaZ + p.fuelInertiaZ * fuelFraction;
        double centerDelta=p.massCenters.dryZ()-p.massCenters.fuelZ();
        double parallelAxis=p.dryMassKg*fuel/mass*centerDelta*centerDelta;
        ix+=parallelAxis; iy+=parallelAxis;
        d[0] = y[3]; d[1] = y[4]; d[2] = y[5];
        d[3] = forceX / mass + e.gravityX; d[4] = forceY / mass + e.gravityY; d[5] = forceZ / mass + e.gravityZ;
        d[6] = .5 * (qw * wx + qy * wz - qz * wy);
        d[7] = .5 * (qw * wy + qz * wx - qx * wz);
        d[8] = .5 * (qw * wz + qx * wy - qy * wx);
        d[9] = -.5 * (qx * wx + qy * wy + qz * wz);
        // Symmetric exhaust carries away its local angular momentum; no artificial fuel-loss spin-up.
        d[10] = (torqueX + (iy - iz) * wy * wz) / ix;
        d[11] = (torqueY + (iz - ix) * wz * wx) / iy;
        d[12] = (torqueZ + (ix - iy) * wx * wy) / iz;
    }

    public static FlightWrite integrate(FlightSample sample, int substeps) {
        FlightWrite out = new FlightWrite();
        if (sample == null) return out;
        out.entityId = sample.entityId;
        out.uuidMost = sample.uuidMost;
        out.uuidLeast = sample.uuidLeast;
        out.gameTime = sample.gameTime;
        out.gravity = sample.gravity;
        if (sample.aero) {
            return integrateAero(sample, out, 4);
        }
        int steps = Math.max(1, substeps);
        double px = sample.px;
        double py = sample.py;
        double pz = sample.pz;
        double vx = sample.vx;
        double vy = sample.vy;
        double vz = sample.vz;
        double speed = Math.sqrt(vx * vx + vy * vy + vz * vz);
        if (!Double.isFinite(speed) || speed < 0.001) {
            if (!sample.powered) {
                out.px = px;
                out.py = py;
                out.pz = pz;
                return out;
            }
            speed = sample.minSpeed;
            double dx = sample.desiredX;
            double dy = sample.desiredY;
            double dz = sample.desiredZ;
            double dl = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (dl < 1.0e-8) {
                dx = 0;
                dy = -1;
                dz = 0;
                dl = 1;
            }
            vx = dx / dl * speed;
            vy = dy / dl * speed;
            vz = dz / dl * speed;
        }
        double[] want = diveClamp(sample.desiredX, sample.desiredY, sample.desiredZ, sample.maxDiveAngleDeg);
        double cx = vx / speed;
        double cy = vy / speed;
        double cz = vz / speed;
        double dot = clamp(cx * want[0] + cy * want[1] + cz * want[2], -1.0, 1.0);
        double angle = Math.acos(dot);
        if (!Double.isFinite(angle)) angle = 0.0;
        double turnDeg = sample.maxTurnDegPerTick * Math.max(0.0, sample.turnScale);
        turnDeg = Math.min(turnDeg, turnDegCap(sample, py, speed));
        double maxAngle = Math.toRadians(Math.max(0.0, turnDeg)) / steps;
        double nx;
        double ny;
        double nz;
        if (angle < 0.001) {
            nx = want[0];
            ny = want[1];
            nz = want[2];
        } else if (angle > Math.PI - 0.001) {
            double pxu = Math.abs(cy) < 0.9 ? 0 : 1;
            double pyu = Math.abs(cy) < 0.9 ? 1 : 0;
            double pzu = 0;
            double rx = cy * pzu - cz * pyu;
            double ry = cz * pxu - cx * pzu;
            double rz = cx * pyu - cy * pxu;
            double rl = Math.sqrt(rx * rx + ry * ry + rz * rz);
            if (rl < 1.0e-8) {
                rx = 1;
                ry = 0;
                rz = 0;
                rl = 1;
            }
            rx /= rl;
            ry /= rl;
            rz /= rl;
            double c = Math.cos(maxAngle);
            double s = Math.sin(maxAngle);
            nx = cx * c + rx * s;
            ny = cy * c + ry * s;
            nz = cz * c + rz * s;
        } else {
            double t = Math.min(1.0, maxAngle / Math.max(angle, 1.0e-6));
            nx = cx + (want[0] - cx) * t;
            ny = cy + (want[1] - cy) * t;
            nz = cz + (want[2] - cz) * t;
        }
        double nl = Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (nl < 1.0e-8) {
            nx = want[0];
            ny = want[1];
            nz = want[2];
            nl = 1;
        }
        nx /= nl;
        ny /= nl;
        nz /= nl;
        double used = maxAngle < 1.0e-6 ? 0.0 : Math.min(1.0, angle / maxAngle);
        speed = thrustSpeed(sample, py, speed);
        if (!sample.powered) {
            double drag = effectiveDrag(py, sample.coastDrag);
            double capped = sample.coastCap > 0.0 ? sample.coastCap : speed;
            speed = Math.min(speed * drag, capped);
        }
        double cap = sample.maxSpeed + (sample.aam ? sample.speedStack : 0.0);
        if (sample.powered) speed = Math.min(speed, Math.max(sample.minSpeed, cap));
        if (used > 0.02) {
            double loss = sample.turnEnergyLoss * used * used;
            if (sample.aam) loss *= 1.35;
            speed *= 1.0 - Math.min(0.22, loss);
        }
        if (!Double.isFinite(speed)) speed = Math.max(0.03, sample.minSpeed * 0.25);
        speed = Math.max(0.03, speed);
        if (sample.aam && sample.engineTicks >= 20 && speed < sample.minControlSpeed * 0.9) {
            out.gravity = true;
        }
        out.steered = true;
        out.vx = nx * speed;
        out.vy = ny * speed;
        out.vz = nz * speed;
        out.bodyX = nx;
        out.bodyY = ny;
        out.bodyZ = nz;
        out.px = px + out.vx;
        out.py = py + out.vy;
        out.pz = pz + out.vz;
        return out;
    }

    /** 内核独占的垂直速度增量（格/tick）。sample.gravity 为真时改由实体重力负责，这里不再加。 */
    private static final double KERNEL_GRAVITY_BPT = 0.025;
    private static final int AERO_STEPS = 4;

    /**
     * 弹轴与速度分开。固定四子步。
     * 结构过载是格/秒²，加到格/tick 速度须除以 400，再按子步均分。
     * 纯转向只旋转速度方向；推力、二次阻力、诱导阻力和重力分开积分。
     */
    private static FlightWrite integrateAero(FlightSample sample, FlightWrite out, int steps) {
        steps = AERO_STEPS;
        double px = sample.px;
        double py = sample.py;
        double pz = sample.pz;
        double vx = sample.vx;
        double vy = sample.vy;
        double vz = sample.vz;
        double bx = sample.bodyX;
        double by = sample.bodyY;
        double bz = sample.bodyZ;
        double bl = Math.sqrt(bx * bx + by * by + bz * bz);
        if (bl < 1.0e-8) {
            double sl = Math.sqrt(vx * vx + vy * vy + vz * vz);
            if (sl > 1.0e-8) {
                bx = vx / sl;
                by = vy / sl;
                bz = vz / sl;
            } else {
                bx = sample.desiredX;
                by = sample.desiredY;
                bz = sample.desiredZ;
            }
        } else {
            bx /= bl;
            by /= bl;
            bz /= bl;
        }
        double[] want = diveClamp(sample.desiredX, sample.desiredY, sample.desiredZ, sample.maxDiveAngleDeg);
        double maxAoA = Math.toRadians(sample.maxAoADeg > 1.0 ? sample.maxAoADeg : 20.0);
        double dt = TICK_SECONDS / steps;
        double peakFrac = 0.0;
        double speedIn = Math.sqrt(vx * vx + vy * vy + vz * vz);
        for (int i = 0; i < steps; i++) {
            double speed = Math.sqrt(vx * vx + vy * vy + vz * vz);
            if (!Double.isFinite(speed)) break;
            double aMax = availableG(sample, py, speed);
            double airTurn = speed > 1.0e-4 ? (aMax / (speed * 20.0)) * dt : 0.0;
            double actuator = Math.toRadians(Math.max(0.0, sample.maxTurnDegPerTick)
                    * Math.max(0.0, sample.turnScale)) / steps;
            if (airTurn > actuator) airTurn = actuator;
            double[] body = rotateToward(bx, by, bz, want[0], want[1], want[2], airTurn);
            bx = body[0];
            by = body[1];
            bz = body[2];
            double hx = 1.0;
            double hy = 0.0;
            double hz = 0.0;
            double aoa = 0.0;
            if (speed > 1.0e-6) {
                hx = vx / speed;
                hy = vy / speed;
                hz = vz / speed;
                double facing = clamp(bx * hx + by * hy + bz * hz, -1.0, 1.0);
                aoa = Math.acos(facing);
                if (!Double.isFinite(aoa)) aoa = 0.0;
                if (aoa > maxAoA) {
                    double[] pulled = rotateToward(bx, by, bz, hx, hy, hz, aoa - maxAoA);
                    bx = pulled[0];
                    by = pulled[1];
                    bz = pulled[2];
                    facing = clamp(bx * hx + by * hy + bz * hz, -1.0, 1.0);
                    aoa = Math.acos(facing);
                    if (!Double.isFinite(aoa)) aoa = maxAoA;
                }
            }
            double frac = maxAoA > 1.0e-6 ? clamp(aoa / maxAoA, 0.0, 1.0) : 0.0;
            if (frac > peakFrac) peakFrac = frac;
            if (speed > 1.0e-6 && frac > 0.0 && aMax > 0.0) {
                double turn = Math.min(aoa, (aMax * frac / (speed * 20.0)) * dt);
                double[] dir = rotateToward(hx, hy, hz, bx, by, bz, turn);
                vx = dir[0] * speed;
                vy = dir[1] * speed;
                vz = dir[2] * speed;
            }
            if (sample.powered) {
                double thrust = sample.thrustAt() / steps;
                vx += bx * thrust;
                vy += by * thrust;
                vz += bz * thrust;
            }
            speed = Math.sqrt(vx * vx + vy * vy + vz * vz);
            if (speed > 1.0e-8 && sample.dragCoeff > 0.0) {
                double vBps = speed * 20.0;
                double q = density(py) * vBps * vBps;
                double aDrag = sample.dragCoeff * q + sample.inducedCoeff * q * frac * frac;
                double dv = aDrag * dt / 20.0;
                double next = speed - dv;
                if (next < 0.0) next = 0.0;
                double scale = next / speed;
                vx *= scale;
                vy *= scale;
                vz *= scale;
                speed = next;
            }
            if (!sample.gravity && !sample.rackClearance) {
                vy -= KERNEL_GRAVITY_BPT / steps;
                speed = Math.sqrt(vx * vx + vy * vy + vz * vz);
            }
            double cap = sample.maxSpeed + (sample.aam ? sample.speedStack : 0.0);
            double limited = speed;
            if (sample.powered && cap > 0.0 && speed > cap) limited = cap;
            else if (!sample.powered && sample.coastCap > 0.0 && speed > sample.coastCap) limited = sample.coastCap;
            if (speed > 1.0e-8 && limited < speed) {
                double scale = limited / speed;
                vx *= scale;
                vy *= scale;
                vz *= scale;
            }
        }
        double speed = Math.sqrt(vx * vx + vy * vy + vz * vz);
        if (peakFrac > 0.02 && speed > 1.0e-8) {
            double loss = sample.turnEnergyLoss * peakFrac * peakFrac;
            if (sample.aam) loss *= 1.35;
            loss = Math.min(0.22, loss);
            double keep = 1.0 - loss;
            vx *= keep;
            vy *= keep;
            vz *= keep;
            speed *= keep;
        }
        if (sample.aam && sample.engineTicks >= 20 && speed < sample.minControlSpeed * 0.9) {
            out.gravity = true;
        }
        // #region agent log
        if (sample.aam && peakFrac > 0.08 && (sample.gameTime % 10L) == 0L) {
            com.yourname.radaraddon.deadlystrike.FoxGuideLog.emit("H8", "FlightKernelWork.integrateAero",
                    out.gravity ? "stall" : "bleed",
                    "{\"eid\":" + sample.entityId + ",\"frac\":"
                            + String.format(java.util.Locale.ROOT, "%.2f", peakFrac)
                            + ",\"in\":" + String.format(java.util.Locale.ROOT, "%.2f", speedIn)
                            + ",\"out\":" + String.format(java.util.Locale.ROOT, "%.2f", speed)
                            + ",\"g\":" + out.gravity + "}");
        }
        // #endregion
        if (!Double.isFinite(vx) || !Double.isFinite(vy) || !Double.isFinite(vz)) {
            vx = 0.0;
            vy = 0.0;
            vz = 0.0;
        }
        out.steered = true;
        out.vx = vx;
        out.vy = vy;
        out.vz = vz;
        out.bodyX = bx;
        out.bodyY = by;
        out.bodyZ = bz;
        out.px = px + vx;
        out.py = py + vy;
        out.pz = pz + vz;
        return out;
    }

    /** 动压连续降到 0，不再用 10% 舵效或 12 格/秒²托底。 */
    static double availableG(FlightSample sample, double y, double speedBpt) {
        double ref = Math.max(1.0e-3, sample.minControlSpeed);
        double speedRatio = Math.max(0.0, speedBpt) / ref;
        double dynamic = density(y) * speedRatio * speedRatio;
        double authority = clamp(dynamic, 0.0, 1.0);
        double g = sample.structG * authority;
        if (sample.ai && sample.aam) g *= com.yourname.radaraddon.guidance.SeekerGLimit.AI_G_MUL;
        g = g > 0.0 ? g : 0.0;
        // #region agent log
        if (sample.ai && sample.aam && (sample.gameTime % 20L) == 0L) {
            com.yourname.radaraddon.deadlystrike.FoxGuideLog.emit("H1", "FlightKernelWork.availableG", "g",
                    "{\"eid\":" + sample.entityId + ",\"g\":" + (int) g
                            + ",\"spd\":" + String.format(java.util.Locale.ROOT, "%.2f", speedBpt)
                            + ",\"sg\":" + (int) sample.structG + "}");
        }
        // #endregion
        return g;
    }

    /** 绕稳定转轴旋转，反向向量不会归一化回原方向或一步翻过去。 */
    private static double[] rotateToward(double x, double y, double z, double tx, double ty, double tz, double maxRad) {
        double fl = Math.sqrt(x * x + y * y + z * z);
        if (fl < 1.0e-8) return new double[] {tx, ty, tz};
        x /= fl;
        y /= fl;
        z /= fl;
        if (maxRad <= 0.0) return new double[] {x, y, z};
        double tl = Math.sqrt(tx * tx + ty * ty + tz * tz);
        if (tl < 1.0e-8) return new double[] {x, y, z};
        tx /= tl;
        ty /= tl;
        tz /= tl;
        double dot = clamp(x * tx + y * ty + z * tz, -1.0, 1.0);
        double ang = Math.acos(dot);
        if (!Double.isFinite(ang) || ang < 1.0e-8) return new double[] {tx, ty, tz};
        double step = Math.min(maxRad, ang);
        double kx = y * tz - z * ty;
        double ky = z * tx - x * tz;
        double kz = x * ty - y * tx;
        double kl = Math.sqrt(kx * kx + ky * ky + kz * kz);
        if (kl < 1.0e-8) {
            double ux = Math.abs(y) < 0.9 ? 0.0 : 1.0;
            double uy = Math.abs(y) < 0.9 ? 1.0 : 0.0;
            kx = y * 0.0 - z * uy;
            ky = z * ux - x * 0.0;
            kz = x * uy - y * ux;
            kl = Math.sqrt(kx * kx + ky * ky + kz * kz);
            if (kl < 1.0e-8) return new double[] {x, y, z};
        }
        kx /= kl;
        ky /= kl;
        kz /= kl;
        double cx = ky * z - kz * y;
        double cy = kz * x - kx * z;
        double cz = kx * y - ky * x;
        double cos = Math.cos(step);
        double sin = Math.sin(step);
        double along = kx * x + ky * y + kz * z;
        double nx = x * cos + cx * sin + kx * along * (1.0 - cos);
        double ny = y * cos + cy * sin + ky * along * (1.0 - cos);
        double nz = z * cos + cz * sin + kz * along * (1.0 - cos);
        double nl = Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (nl < 1.0e-8 || !Double.isFinite(nl)) return new double[] {x, y, z};
        return new double[] {nx / nl, ny / nl, nz / nl};
    }

    private static double thrustSpeed(FlightSample sample, double y, double speed) {
        if (!sample.powered) return speed;
        double drag = effectiveDrag(y, sample.poweredDrag);
        double next = speed * drag + sample.thrustAt();
        double cap = sample.maxSpeed + sample.speedStack;
        return Math.max(sample.minSpeed, Math.min(Math.max(sample.minSpeed, cap), next));
    }

    static double density(double y) {
        double above = Math.max(0.0, y - 63.0);
        return clamp(1.0 - above / 2300.0, 0.58, 1.0);
    }

    static double effectiveDrag(double y, double seaLevelDrag) {
        double base = clamp(seaLevelDrag, 0.75, 1.0);
        return 1.0 - (1.0 - base) * density(y);
    }

    /**
     * Minimum turn radius in blocks (user 10-21: trails folded into a sharp V). Our rounds fly 40-130 m/s with a
     * 60-190 G envelope, i.e. a ~20-block radius: a full reversal in under two seconds. AAMs keep a dogfight radius,
     * everything else turns on a visible arc and gets a tighter one only in the terminal phase.
     */
    static final double MIN_TURN_RADIUS = 70.0, MIN_TURN_RADIUS_TERMINAL = 40.0, MIN_TURN_RADIUS_AAM = 25.0;

    private static double turnDegCap(FlightSample sample, double y, double speedBpt) {
        double g = availableG(sample, y, speedBpt);
        double vBps = Math.max(0.0, speedBpt) * 20.0;
        if (vBps < 1.0e-3 || g <= 0.0) return 0.0;
        double fromG = Math.toDegrees(g / vBps) / 20.0;
        double radius = sample.aam ? MIN_TURN_RADIUS_AAM : sample.terminal ? MIN_TURN_RADIUS_TERMINAL : MIN_TURN_RADIUS;
        double fromRadius = Math.toDegrees(vBps / radius) / 20.0;
        return Math.min(Math.max(0.0, sample.maxTurnDegPerTick), Math.max(0.0, Math.min(fromG, fromRadius)));
    }

    private static double[] diveClamp(double x, double y, double z, double maxDiveDeg) {
        double l = Math.sqrt(x * x + y * y + z * z);
        if (l < 1.0e-8) return new double[] {0, -1, 0};
        x /= l;
        y /= l;
        z /= l;
        double minY = -Math.sin(Math.toRadians(maxDiveDeg));
        if (y < minY) {
            double horizontal = Math.hypot(x, z);
            if (horizontal > 0.001) {
                double scale = Math.sqrt(Math.max(0.0, 1.0 - minY * minY)) / horizontal;
                x *= scale;
                z *= scale;
                y = minY;
                double nl = Math.sqrt(x * x + y * y + z * z);
                if (nl > 1.0e-8) {
                    x /= nl;
                    y /= nl;
                    z /= nl;
                }
            }
        }
        return new double[] {x, y, z};
    }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
