package cn.zbx1425.mtrsteamloco.data;

import cn.zbx1425.mtrsteamloco.ClientConfig;
import cn.zbx1425.sowcer.math.Vector3f;

public class CameraInertia {
    private static final float MAX_DT = 0.10f;

    private static final float MIN_DT = 0.004f;

    private static final float MAX_SUB_DT = 0.008f;

    private static final int MAX_SUBSTEPS = 16;

    private static final float TELEPORT_SPEED = 250.0f;

    private static final float JUMP_DV = 8.0f;

    private static final float MAX_OFFSET = 0.55f;

    private static final float VELOCITY_TAU = 0.10f;

    private static final float ACCEL_TAU = 0.15f;

    private static final float MAX_JERK = 30.0f;

    private static final float PITCH_DEG_PER_METER = 4.0f;
    private static final float ROLL_DEG_PER_METER = 4.0f;

    private static final float POSITION_TAU = 0.08f;

    private static final float OFFSET_SMOOTH_TAU = 0.06f;

    private static final float LONGITUDINAL_GAIN = 2.5f;

    private static final float LATERAL_GAIN = 26.0f;

    private static final float RAW_ACC_LIMIT = 8.0f;

    private static final float CATCHUP_DT_RATIO = 2.0f;

    private static final float AVG_DT_ALPHA = 0.08f;

    private static final float RAIL_NOISE_ACC = 5.0f;

    private static final float RAIL_NOISE_ACC_F = 1.0f;

    private static final float RAIL_NOISE_PEAK_KMH = 80.0f;

    private static final float RAIL_NOISE_DECAY_KMH = 40.0f;
    private static final float RAIL_NOISE_TAU = 0.18f;
    private static final float RAIL_NOISE_HOLD_MIN = 0.35f;
    private static final float RAIL_NOISE_HOLD_RANGE = 0.50f;

    private static final boolean DEBUG = System.getProperty("ante.inertiaDebug", "false").equalsIgnoreCase("true");

    private static float pkOffF, pkOffR, pkOffU;
    private static float pkOffDelta;
    private static float pkStepF, pkStepR, pkStepU;
    private static float pkRawV, pkAccel;
    private static float dtMin = 1.0f, dtMax = 0.0f;
    private static int rbFirst, rbDt, rbTeleport;
    private static int diagFrames;

    private static final int RB_FIRST = 0, RB_DT = 1, RB_TELEPORT = 2;

    private static float offPrevF, offPrevR, offPrevU;

    private static float offF, offR, offU;
    private static float velF, velR, velU;

    private static float worldOffX, worldOffY, worldOffZ;

    private static float smoothOffX, smoothOffY, smoothOffZ;
    private static double lastCX, lastCY, lastCZ;
    private static float lastVX, lastVY, lastVZ;

    private static float smoothVX, smoothVY, smoothVZ;
    private static float smoothAX, smoothAY, smoothAZ;

    private static float offPitchDeg, offRollDeg;

    private static double smoothCX, smoothCY, smoothCZ;
    private static boolean hasLast = false;
    private static long lastNanos = 0L;

    private static final java.util.Random RAIL_RAND = new java.util.Random();
    private static float railNoiseTargetF = 0.0f, railNoiseF = 0.0f;
    private static float railNoiseTargetR = 0.0f, railNoiseR = 0.0f;
    private static long railNoiseNextNanosF = 0L, railNoiseNextNanosR = 0L;

    private static float avgDt = 1.0f / 60.0f;

    public static void reset() {
        hasLast = false;
        offF = offR = offU = 0.0f;
        velF = velR = velU = 0.0f;
        worldOffX = worldOffY = worldOffZ = 0.0f;
        smoothOffX = smoothOffY = smoothOffZ = 0.0f;
        offPitchDeg = offRollDeg = 0.0f;
        lastVX = lastVY = lastVZ = 0.0f;
        smoothVX = smoothVY = smoothVZ = 0.0f;
        smoothAX = smoothAY = smoothAZ = 0.0f;
        smoothCX = smoothCY = smoothCZ = 0.0f;
        railNoiseF = railNoiseTargetF = 0.0f;
        railNoiseR = railNoiseTargetR = 0.0f;
        railNoiseNextNanosF = railNoiseNextNanosR = 0L;
        avgDt = 1.0f / 60.0f;
    }

    public static float currentOffset() {
        return (float) Math.sqrt(worldOffX * worldOffX + worldOffY * worldOffY + worldOffZ * worldOffZ);
    }

    public static float getSmoothOffX() { return smoothOffX; }
    public static float getSmoothOffY() { return smoothOffY; }
    public static float getSmoothOffZ() { return smoothOffZ; }

    public static float getOffsetPitchDeg() {
        return offPitchDeg;
    }

    public static float getOffsetRollDeg() {
        return offRollDeg;
    }

    private static void rebase(double cx, double cy, double cz, int cause) {
        if (cause == RB_DT) rbDt++;
        else if (cause == RB_TELEPORT) rbTeleport++;
        else rbFirst++;
        lastCX = cx; lastCY = cy; lastCZ = cz;
        smoothCX = cx; smoothCY = cy; smoothCZ = cz;
        lastVX = lastVY = lastVZ = 0.0f;
        smoothVX = smoothVY = smoothVZ = 0.0f;
        smoothAX = smoothAY = smoothAZ = 0.0f;
    }

    public static void apply() {
        if (!ClientConfig.enableCameraInertia || !Rolling.isRiding()) {
            reset();
            return;
        }

        final double cx = Rolling.getRidingCarPosX();
        final double cy = Rolling.getRidingCarPosY();
        final double cz = Rolling.getRidingCarPosZ();

        final long now = System.nanoTime();
        float dt = hasLast ? (now - lastNanos) / 1.0e9f : 0.0f;

        if (hasLast && dt < MIN_DT) return;
        lastNanos = now;

        if (DEBUG && dt > 0.0f) {
            if (dt < dtMin) dtMin = dt;
            if (dt > dtMax) dtMax = dt;
        }

        if (!hasLast || dt <= 0.0f) {
            rebase(cx, cy, cz, RB_FIRST);
            hasLast = true;
            return;
        }

        final boolean stutter = dt > MAX_DT || dt > avgDt * CATCHUP_DT_RATIO;

        avgDt += (Math.min(dt, avgDt * CATCHUP_DT_RATIO) - avgDt) * AVG_DT_ALPHA;

        if (stutter) {
            rebase(cx, cy, cz, RB_DT);

            velF = velR = velU = 0.0f;
            return;
        }

        final float aPos = 1.0f - (float) Math.exp(-dt / POSITION_TAU);
        smoothCX += aPos * (cx - smoothCX);
        smoothCY += aPos * (cy - smoothCY);
        smoothCZ += aPos * (cz - smoothCZ);

        final float rawVx = (float) ((smoothCX - lastCX) / dt);
        final float rawVy = (float) ((smoothCY - lastCY) / dt);
        final float rawVz = (float) ((smoothCZ - lastCZ) / dt);
        lastCX = smoothCX; lastCY = smoothCY; lastCZ = smoothCZ;

        if (DEBUG) {
            final float[] fwd = carAxes();
            final float stepF = fwd[0] * rawVx * dt + fwd[2] * rawVz * dt;
            final float stepR = fwd[1] * rawVx * dt + fwd[3] * rawVz * dt;
            final float stepU = rawVy * dt;
            if (Math.abs(stepF) > pkStepF) pkStepF = Math.abs(stepF);
            if (Math.abs(stepR) > pkStepR) pkStepR = Math.abs(stepR);
            if (Math.abs(stepU) > pkStepU) pkStepU = Math.abs(stepU);
            final float rawV = (float) Math.sqrt(rawVx * rawVx + rawVy * rawVy + rawVz * rawVz);
            if (rawV > pkRawV) pkRawV = rawV;
        }

        final float rawVmag = (float) Math.sqrt(rawVx * rawVx + rawVy * rawVy + rawVz * rawVz);
        final float dvx = rawVx - smoothVX, dvy = rawVy - smoothVY, dvz = rawVz - smoothVZ;
        final float dvMag = (float) Math.sqrt(dvx * dvx + dvy * dvy + dvz * dvz);
        if (rawVmag > TELEPORT_SPEED || dvMag > JUMP_DV) {
            smoothCX = cx; smoothCY = cy; smoothCZ = cz;
            lastCX = smoothCX; lastCY = smoothCY; lastCZ = smoothCZ;

            smoothVX = rawVx; smoothVY = rawVy; smoothVZ = rawVz;
            smoothAX = smoothAY = smoothAZ = 0.0f;
            rbTeleport++;
            return;
        }

        final float aVel = 1.0f - (float) Math.exp(-dt / VELOCITY_TAU);
        smoothVX += aVel * (rawVx - smoothVX);
        smoothVY += aVel * (rawVy - smoothVY);
        smoothVZ += aVel * (rawVz - smoothVZ);

        final float rawAx = (smoothVX - lastVX) / dt;
        final float rawAy = (smoothVY - lastVY) / dt;
        final float rawAz = (smoothVZ - lastVZ) / dt;
        lastVX = smoothVX; lastVY = smoothVY; lastVZ = smoothVZ;

        final float aAcc = 1.0f - (float) Math.exp(-dt / ACCEL_TAU);

        final float jerkStep = MAX_JERK * dt;
        smoothAX += clamp(aAcc * (rawAx - smoothAX), jerkStep);
        smoothAY += clamp(aAcc * (rawAy - smoothAY), jerkStep);
        smoothAZ += clamp(aAcc * (rawAz - smoothAZ), jerkStep);

        final float strength  = Math.max(0.0f, ClientConfig.cameraInertiaStrength);
        final float stiffness = Math.max(1.0f, ClientConfig.cameraInertiaStiffness);
        final float damping   = Math.min(0.98f, Math.max(0.01f, ClientConfig.cameraInertiaDamping));

        final float dampingR = Math.min(damping, (float) Math.exp(-2.0 * Math.sqrt(stiffness)));

        final float[] ax = carAxes();

        final float rawF = clamp(ax[0] * smoothAX + ax[2] * smoothAZ, RAW_ACC_LIMIT);
        final float rawR = clamp(ax[1] * smoothAX + ax[3] * smoothAZ, RAW_ACC_LIMIT);

        final float accF = rawF * LONGITUDINAL_GAIN;
        final float accR = rawR * LATERAL_GAIN;
        final float accU = clamp(smoothAY, RAW_ACC_LIMIT);

        final float speedNow = (float) Math.sqrt(smoothVX * smoothVX + smoothVY * smoothVY + smoothVZ * smoothVZ);
        final long noiseNow = System.nanoTime();
        if (noiseNow >= railNoiseNextNanosR) {
            railNoiseTargetR = RAIL_RAND.nextFloat() * 2.0f - 1.0f;
            railNoiseNextNanosR = noiseNow + (long) ((RAIL_NOISE_HOLD_MIN + RAIL_RAND.nextFloat() * RAIL_NOISE_HOLD_RANGE) * 1.0e9f);
        }
        if (noiseNow >= railNoiseNextNanosF) {
            railNoiseTargetF = RAIL_RAND.nextFloat() * 2.0f - 1.0f;
            railNoiseNextNanosF = noiseNow + (long) ((RAIL_NOISE_HOLD_MIN + RAIL_RAND.nextFloat() * RAIL_NOISE_HOLD_RANGE) * 1.0e9f);
        }
        final float aNoise = 1.0f - (float) Math.exp(-dt / RAIL_NOISE_TAU);
        railNoiseR += aNoise * (railNoiseTargetR - railNoiseR);
        railNoiseF += aNoise * (railNoiseTargetF - railNoiseF);
        final float speedKmh = speedNow * 3.6f;

        final float railEnv = speedKmh <= RAIL_NOISE_PEAK_KMH
                ? speedKmh / RAIL_NOISE_PEAK_KMH
                : (float) Math.exp(-(speedKmh - RAIL_NOISE_PEAK_KMH) / RAIL_NOISE_DECAY_KMH);
        final float accFTotal = accF + railNoiseF * (RAIL_NOISE_ACC_F * railEnv);
        final float accRTotal = accR + railNoiseR * (RAIL_NOISE_ACC * railEnv);

        final int substeps = Math.min(MAX_SUBSTEPS, Math.max(1, (int) Math.ceil(dt / MAX_SUB_DT)));
        final float sub = dt / (float) substeps;
        final float springSub = stiffness * sub;
        final float decaySub = (float) Math.pow(damping, sub);

        final float decaySubR = (float) Math.pow(dampingR, sub);
        for (int i = 0; i < substeps; i++) {
            velF = (velF - accFTotal * strength * sub - offF * springSub) * decaySub;
            velR = (velR - accRTotal * strength * sub - offR * springSub) * decaySubR;
            velU = (velU - accU * strength * sub - offU * springSub) * decaySub;

            offF += velF * sub;
            offR += velR * sub;
            offU += velU * sub;
        }

        if (offF >  MAX_OFFSET) { offF =  MAX_OFFSET; velF = 0.0f; }
        if (offF < -MAX_OFFSET) { offF = -MAX_OFFSET; velF = 0.0f; }
        if (offR >  MAX_OFFSET) { offR =  MAX_OFFSET; velR = 0.0f; }
        if (offR < -MAX_OFFSET) { offR = -MAX_OFFSET; velR = 0.0f; }
        if (offU >  MAX_OFFSET) { offU =  MAX_OFFSET; velU = 0.0f; }
        if (offU < -MAX_OFFSET) { offU = -MAX_OFFSET; velU = 0.0f; }

        if (Math.abs(offF) < 1.0e-4f && Math.abs(velF) < 1.0e-3f) { offF = 0.0f; velF = 0.0f; }
        if (Math.abs(offR) < 1.0e-4f && Math.abs(velR) < 1.0e-3f) { offR = 0.0f; velR = 0.0f; }
        if (Math.abs(offU) < 1.0e-4f && Math.abs(velU) < 1.0e-3f) { offU = 0.0f; velU = 0.0f; }

        worldOffX = ax[0] * offF + ax[1] * offR;
        worldOffY = offU;
        worldOffZ = ax[2] * offF + ax[3] * offR;

        final float aOut = 1.0f - (float) Math.exp(-dt / OFFSET_SMOOTH_TAU);
        smoothOffX += aOut * (worldOffX - smoothOffX);
        smoothOffY += aOut * (worldOffY - smoothOffY);
        smoothOffZ += aOut * (worldOffZ - smoothOffZ);

        offPitchDeg = offF * PITCH_DEG_PER_METER;
        offRollDeg = offR * ROLL_DEG_PER_METER;

        if (DEBUG) {
            if (Math.abs(offF) > pkOffF) pkOffF = Math.abs(offF);
            if (Math.abs(offR) > pkOffR) pkOffR = Math.abs(offR);
            if (Math.abs(offU) > pkOffU) pkOffU = Math.abs(offU);

            final float dF = offF - offPrevF, dR = offR - offPrevR, dU = offU - offPrevU;
            final float dOff = (float) Math.sqrt(dF * dF + dR * dR + dU * dU);
            if (dOff > pkOffDelta) pkOffDelta = dOff;
            offPrevF = offF; offPrevR = offR; offPrevU = offU;

            final float acc = (float) Math.sqrt(smoothAX * smoothAX + smoothAY * smoothAY + smoothAZ * smoothAZ);
            if (acc > pkAccel) pkAccel = acc;

            if (++diagFrames >= 40) {
                final float speed = (float) Math.sqrt(smoothVX * smoothVX + smoothVY * smoothVY + smoothVZ * smoothVZ);
                cn.zbx1425.mtrsteamloco.Main.LOGGER.info(String.format(
                        "[ANTE-Inertia] 40帧: 偏移Peak(前%.3f 右%.3f 上%.3f) 帧间跳变Peak=%.3f | 车厢位移Peak(前%.4f 右%.4f 上%.4f) | 原始vPeak=%.1f 平滑aPeak=%.1f 车速=%.1f | rebase(首次%d 卡顿%d 传送%d) dt=[%.4f,%.4f]",
                        pkOffF, pkOffR, pkOffU, pkOffDelta,
                        pkStepF, pkStepR, pkStepU,
                        pkRawV, pkAccel, speed,
                        rbFirst, rbDt, rbTeleport, dtMin, dtMax));

                pkOffF = pkOffR = pkOffU = pkOffDelta = 0.0f;
                pkStepF = pkStepR = pkStepU = 0.0f;
                pkRawV = pkAccel = 0.0f;
                dtMin = 1.0f; dtMax = 0.0f;
                rbFirst = rbDt = rbTeleport = 0;
                diagFrames = 0;
            }
        }
    }

    private static float clamp(float value, float limit) {
        if (value > limit) return limit;
        if (value < -limit) return -limit;
        return value;
    }

    private static float[] carAxes() {
        final double yawRad = Rolling.getRidingCarYaw();
        final float sinY = (float) Math.sin(yawRad);
        final float cosY = (float) Math.cos(yawRad);
        return new float[] {sinY, cosY, cosY, -sinY};
    }
}
