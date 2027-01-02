package cn.zbx1425.mtrsteamloco.data;

import cn.zbx1425.mtrsteamloco.ClientConfig;
import cn.zbx1425.mtrsteamloco.mixin.TrainAccessor;
import cn.zbx1425.sowcer.math.Matrix4f;
import mtr.data.Train;
import mtr.data.TransportMode;
import net.minecraft.world.phys.Vec3;

import java.lang.ref.WeakReference;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.WeakHashMap;

/**
 * Client-only carbody and rider motion, using the same physical layout as
 * Train Simulator 2014's blueprints:
 *  - two bogies at +/-7 m and two axles per bogie at +/-1.3 m (Class 377);
 *  - lateral and yaw share the lateral suspension forces at the two bogies;
 *  - heave and pitch share the vertical suspension forces at the two bogies;
 *  - roll is driven by unbalanced lateral acceleration, not a free oscillator.
 *
 * Rail positions remain authoritative. Each axle samples the actual MTR rail,
 * so curves, cant ramps, grade changes and junctions excite the springs.
 * TS2014's 8e9/6e7 bogie values belong to wheel/rail contact; applying those
 * directly to a 44.2 t carbody gives ~68 Hz. The carbody therefore uses the
 * equivalent secondary-suspension stiffness and damping below.
 */
public final class TrainHunting {
    private static final double MAX_LATERAL = 0.12;
    private static final double MAX_YAW = Math.toRadians(0.5);
    private static final double MAX_ROLL = Math.toRadians(1.4);
    private static final double MAX_LONGITUDINAL = 0.045;
    private static final double MAX_PITCH = Math.toRadians(1.5);
    private static final double MAX_VERTICAL = 0.06;
    private static final double MAX_TARGET_RATE = 2.0;

    // TS2014 Class377_DMOC blueprint and its two bogie blueprints.
    private static final double BODY_MASS = 44_200.0;
    private static final double BOGIE_PIVOT = 7.0;
    private static final double AXLE_OFFSET = 1.3;
    private static final double WHEEL_RADIUS = 0.42;
    private static final double GAUGE = 1.435;
    private static final double CAR_LENGTH = 20.0;
    private static final double CAR_WIDTH = 2.8;
    private static final double CAR_BODY_HEIGHT = 3.2;
    private static final double BODY_PITCH_YAW_INERTIA = BODY_MASS * (CAR_LENGTH * CAR_LENGTH + CAR_WIDTH * CAR_WIDTH) / 12.0;
    private static final double BODY_ROLL_INERTIA = BODY_MASS * (CAR_WIDTH * CAR_WIDTH + CAR_BODY_HEIGHT * CAR_BODY_HEIGHT) / 12.0;

    // Equivalent secondary suspension at each bogie / body corner.
    private static final double BASE_BOGIE_LATERAL_STIFFNESS = 620_000.0;
    private static final double BASE_BOGIE_LATERAL_DAMPING = 85_000.0;
    private static final double BASE_BOGIE_VERTICAL_STIFFNESS = 1_250_000.0;
    private static final double BASE_BOGIE_VERTICAL_DAMPING = 100_000.0;
    private static final double BASE_ROLL_DAMPING_RATIO = 0.40;
    private static final double ROLL_CENTER_HEIGHT = 1.0;
    private static final double TRACTION_HEIGHT = 1.2;
    private static final double BASE_LONG_HZ = 1.0;
    private static final double BASE_LONG_ZETA = 0.35;

    private static final double G = 9.81;
    private static final double FRAME_SAMPLE = 1.5;
    private static final double TARGET_RATE_TAU = 0.04;
    private static final double PARKED_SPEED = 0.05;
    private static final double GEOMETRY_FADE_SPEED = 1.5;
    private static final double CANT_FADE_SPEED = 3.0;
    private static final double REST_EPS = 1.0e-4;
    private static final double REST_DECAY_TAU = 0.30;
    private static final double TRACK_LATERAL_GAIN = 0.75;
    private static final double TRACK_VERTICAL_GAIN = 0.85;
    private static final double RANDOM_BOGIE_FORCE = 20_000.0;
    private static final double RANDOM_ROLL_LEVER = 0.8;
    private static final double RANDOM_POST_SPAN_KMH = 150.0;

    public static final class Visual {
        public static final Visual ZERO = new Visual();
        public double lateral, vertical, yaw, pitch, roll, longitudinal, strength;
        public double bogeyLateral1, bogeyYaw1, bogeyLateral2, bogeyYaw2;
        public double cameraLateral, cameraVertical, cameraLongitudinal;
        public double cameraYaw, cameraPitch, cameraRoll;

        public double bogeyLateral(int index) { return index == 0 ? bogeyLateral1 : bogeyLateral2; }
        public double bogeyYaw(int index) { return index == 0 ? bogeyYaw1 : bogeyYaw2; }
        public boolean isZero() {
            return lateral == 0 && vertical == 0 && yaw == 0 && pitch == 0 && roll == 0 && longitudinal == 0
                    && cameraLateral == 0 && cameraVertical == 0 && cameraLongitudinal == 0
                    && cameraYaw == 0 && cameraPitch == 0 && cameraRoll == 0
                    && bogeyLateral1 == 0 && bogeyYaw1 == 0 && bogeyLateral2 == 0 && bogeyYaw2 == 0;
        }
    }

    private static final class Car {
        double lateral, vLateral, yaw, vYaw;
        double heave, vHeave, pitch, vPitch, roll, vRoll;
        double longitudinal, vLongitudinal;
        double acceleration, previousSpeed;
        boolean speedInitialized;
        double targetQFront, targetQRear, targetVQFront, targetVQRear;
        double targetHeaveFront, targetHeaveRear, targetVHeaveFront, targetVHeaveRear;
        double unbalancedAccel;
        boolean targetInitialized;
        boolean noiseInitialized;
        long noiseSeedFront, noiseSeedRear;
        double noiseForceFront, noiseForceRear;
    }

    private static final class MutableState {
        Car[] cars = new Car[0];
        long lastUpdateNanos = System.nanoTime();
        double distance, lastProgress;
        boolean progressInitialized;
        final Random rng = new Random();
    }

    private static final class Dynamics {
        final double kLat, cLat, kVert, cVert, kRoll, cRoll, longW, longZeta;

        Dynamics(float stiffnessScale, float dampingScale) {
            final double ks = clamp(stiffnessScale, 0.5, 2.0);
            final double cs = clamp(dampingScale, 0.5, 2.0);
            kLat = BASE_BOGIE_LATERAL_STIFFNESS * ks;
            cLat = BASE_BOGIE_LATERAL_DAMPING * cs;
            kVert = BASE_BOGIE_VERTICAL_STIFFNESS * ks;
            cVert = BASE_BOGIE_VERTICAL_DAMPING * cs;
            kRoll = 4.0 * kVert * (GAUGE * 0.5) * (GAUGE * 0.5);
            cRoll = BASE_ROLL_DAMPING_RATIO * 2.0 * Math.sqrt(kRoll * BODY_ROLL_INERTIA) * cs;
            longW = Math.PI * 2.0 * BASE_LONG_HZ * Math.sqrt(ks);
            longZeta = BASE_LONG_ZETA * cs;
        }
    }

    private static final Map<Train, MutableState> STATES = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Train, Visual[]> FRAMES = Collections.synchronizedMap(new WeakHashMap<>());
    private static volatile WeakReference<Train> riderTrain = new WeakReference<>(null);
    private static volatile int riderCar = -1;

    private TrainHunting() { }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    private static double smooth(double value) {
        final double x = clamp(value, 0.0, 1.0);
        return x * x * (3.0 - 2.0 * x);
    }

    private static double latticeNoise(long seed, long index) {
        long x = seed + index * 0x9E3779B97F4A7C15L;
        x ^= x >>> 30;
        x *= 0xBF58476D1CE4E5B9L;
        x ^= x >>> 27;
        x *= 0x94D049BB133111EBL;
        x ^= x >>> 31;
        return ((x >>> 11) * (1.0 / (1L << 53))) * 2.0 - 1.0;
    }

    private static double spatialNoise(long seed, double position) {
        final long index = (long) Math.floor(position);
        final double fraction = position - index;
        final double blend = fraction * fraction * (3.0 - 2.0 * fraction);
        final double a = latticeNoise(seed, index);
        final double b = latticeNoise(seed, index + 1);
        return a + (b - a) * blend;
    }

    /** Band-limited lateral alignment excitation; spatial so it stays tied to travelled rail. */
    private static double alignmentNoise(long seed, double distance) {
        return 0.60 * spatialNoise(seed, distance / 13.0)
                + 0.28 * spatialNoise(seed ^ 0xA5A5A5A55A5A5A5AL, distance / 5.5)
                + 0.12 * spatialNoise(seed ^ 0x3C3C3C3CC3C3C3C3L, distance / 2.6);
    }

    private static double randomSpeedResponse(double speedMetresPerSecond) {
        final double kmh = speedMetresPerSecond * 3.6;
        final double peakKmh = clamp(ClientConfig.trainHuntingRandomPeakSpeed, 60.0, 300.0);
        if (kmh <= peakKmh) {
            return Math.pow(clamp(kmh / peakKmh, 0.0, 1.0), 0.75);
        }
        final double falloff = clamp(ClientConfig.trainHuntingRandomFalloff, 0.0, 1.0);
        final double afterPeak = smooth(clamp((kmh - peakKmh) / RANDOM_POST_SPAN_KMH, 0.0, 1.0));
        return Math.max(0.0, 1.0 - falloff * afterPeak);
    }

    private static void initNoise(Car c, Random rng) {
        c.noiseSeedFront = rng.nextLong();
        c.noiseSeedRear = rng.nextLong();
        c.noiseInitialized = true;
    }

    private static Vec3 railPointAt(Train train, List<Double> distances, double progress) {
        if (distances == null || distances.isEmpty() || train.path == null || train.path.isEmpty()) return null;
        final double pathLength = distances.get(distances.size() - 1);
        final double p = clamp(progress, 0.0, Math.max(0.0, pathLength - 0.001));
        final int index = train.getIndex(p, false);
        if (index < 0 || index >= train.path.size()) return null;
        final double local = p - (index == 0 ? 0.0 : distances.get(index - 1));
        return train.path.get(index).rail.getPosition(local);
    }

    private static Vec3 railPointExact(Train train, List<Double> distances, double progress) {
        if (distances == null || distances.isEmpty() || train.path == null || train.path.isEmpty()) return null;
        final double pathLength = distances.get(distances.size() - 1);
        if (!Double.isFinite(progress) || progress < 0.0 || progress > pathLength) return null;
        return railPointAt(train, distances, progress);
    }

    private static double railRollAt(Train train, List<Double> distances, double progress) {
        if (distances == null || distances.isEmpty() || train.path == null || train.path.isEmpty()) return 0;
        final double pathLength = distances.get(distances.size() - 1);
        final double p = clamp(progress, 0.0, pathLength);
        final int index = train.getIndex(p, false);
        if (index < 0 || index >= train.path.size()) return 0;
        final double local = p - (index == 0 ? 0.0 : distances.get(index - 1));
        return RailExtraSupplier.getRollAngle(train.path.get(index).rail, local);
    }

    private static double curvatureAt(Train train, List<Double> distances, double progress) {
        final Vec3 a = railPointAt(train, distances, progress - 3.0);
        final Vec3 b = railPointAt(train, distances, progress);
        final Vec3 c = railPointAt(train, distances, progress + 3.0);
        if (a == null || b == null || c == null) return 0;
        final double ax = b.x - a.x, az = b.z - a.z;
        final double cx = c.x - b.x, cz = c.z - b.z;
        final double l1 = Math.hypot(ax, az), l2 = Math.hypot(cx, cz);
        if (l1 < 1.0e-4 || l2 < 1.0e-4) return 0;
        final double t1x = ax / l1, t1z = az / l1;
        final double t2x = cx / l2, t2z = cz / l2;
        final double cross = t1z * t2x - t1x * t2z;
        final double dot = t1x * t2x + t1z * t2z;
        final double dTheta = Math.atan2(cross, dot);
        final double ds = (l1 + l2) * 0.5;
        final double kappa = dTheta / ds;
        return Double.isFinite(kappa) ? clamp(kappa, -0.05, 0.05) : 0;
    }

    private static void updateTargets(Train train, List<Double> distances, double center, double direction,
                                      double seconds, Car c) {
        final Vec3 origin = railPointExact(train, distances, center);
        final Vec3 behind = railPointExact(train, distances, center - direction * FRAME_SAMPLE);
        final Vec3 ahead = railPointExact(train, distances, center + direction * FRAME_SAMPLE);
        if (origin == null || behind == null || ahead == null) {
            c.targetVQFront = c.targetVQRear = 0;
            c.targetVHeaveFront = c.targetVHeaveRear = 0;
            return;
        }
        final double tx = ahead.x - behind.x, tz = ahead.z - behind.z;
        final double tangent = Math.hypot(tx, tz);
        if (tangent < 1.0e-4) {
            c.targetVQFront = c.targetVQRear = 0;
            c.targetVHeaveFront = c.targetVHeaveRear = 0;
            return;
        }
        final double lx = tz / tangent, lz = -tx / tangent;
        final double slope = (ahead.y - behind.y) / (2.0 * FRAME_SAMPLE);

        final Vec3 frontInner = railPointExact(train, distances, center + direction * (BOGIE_PIVOT - AXLE_OFFSET));
        final Vec3 frontOuter = railPointExact(train, distances, center + direction * (BOGIE_PIVOT + AXLE_OFFSET));
        final Vec3 rearInner = railPointExact(train, distances, center + direction * (-BOGIE_PIVOT + AXLE_OFFSET));
        final Vec3 rearOuter = railPointExact(train, distances, center + direction * (-BOGIE_PIVOT - AXLE_OFFSET));
        if (frontInner == null || frontOuter == null || rearInner == null || rearOuter == null) {
            c.targetVQFront = c.targetVQRear = 0;
            c.targetVHeaveFront = c.targetVHeaveRear = 0;
            return;
        }

        final double qFront = clamp(0.5 * ((frontInner.x - origin.x) * lx + (frontInner.z - origin.z) * lz
                + (frontOuter.x - origin.x) * lx + (frontOuter.z - origin.z) * lz), -MAX_LATERAL, MAX_LATERAL)
                * TRACK_LATERAL_GAIN;
        final double qRear = clamp(0.5 * ((rearInner.x - origin.x) * lx + (rearInner.z - origin.z) * lz
                + (rearOuter.x - origin.x) * lx + (rearOuter.z - origin.z) * lz), -MAX_LATERAL, MAX_LATERAL)
                * TRACK_LATERAL_GAIN;
        final double hFront = clamp(0.5 * ((frontInner.y - origin.y) + (frontOuter.y - origin.y))
                - slope * BOGIE_PIVOT, -MAX_VERTICAL, MAX_VERTICAL) * TRACK_VERTICAL_GAIN;
        final double hRear = clamp(0.5 * ((rearInner.y - origin.y) + (rearOuter.y - origin.y))
                + slope * BOGIE_PIVOT, -MAX_VERTICAL, MAX_VERTICAL) * TRACK_VERTICAL_GAIN;

        if (c.targetInitialized) {
            final double smoothing = -Math.expm1(-seconds / TARGET_RATE_TAU);
            final double vqf = clamp((qFront - c.targetQFront) / seconds, -MAX_TARGET_RATE, MAX_TARGET_RATE);
            final double vqr = clamp((qRear - c.targetQRear) / seconds, -MAX_TARGET_RATE, MAX_TARGET_RATE);
            final double vhf = clamp((hFront - c.targetHeaveFront) / seconds, -MAX_TARGET_RATE, MAX_TARGET_RATE);
            final double vhr = clamp((hRear - c.targetHeaveRear) / seconds, -MAX_TARGET_RATE, MAX_TARGET_RATE);
            c.targetVQFront += (vqf - c.targetVQFront) * smoothing;
            c.targetVQRear += (vqr - c.targetVQRear) * smoothing;
            c.targetVHeaveFront += (vhf - c.targetVHeaveFront) * smoothing;
            c.targetVHeaveRear += (vhr - c.targetVHeaveRear) * smoothing;
        }
        final double speed = railSpeed(train);
        final double geometryWeight = smooth(clamp((speed - PARKED_SPEED)
                / (GEOMETRY_FADE_SPEED - PARKED_SPEED), 0.0, 1.0));
        final double cantWeight = smooth(clamp((speed - PARKED_SPEED)
                / (CANT_FADE_SPEED - PARKED_SPEED), 0.0, 1.0));
        c.targetQFront = qFront * geometryWeight;
        c.targetQRear = qRear * geometryWeight;
        c.targetHeaveFront = hFront * geometryWeight;
        c.targetHeaveRear = hRear * geometryWeight;

        final double kappa = curvatureAt(train, distances, center) * direction;
        final double cant = railRollAt(train, distances, center) * direction;
        c.unbalancedAccel = clamp(speed * speed * kappa + G * Math.sin(cant) * cantWeight, -8.0, 8.0);
        c.targetInitialized = true;
    }

    private static double railSpeed(Train train) {
        return Math.abs(train.getSpeed()) * 20.0;
    }

    /** Standstill uses zero spring targets; bleed the remaining deflection out instead of freezing it. */
    private static void holdAtRest(Car c, double speed) {
        c.acceleration = 0;
        c.previousSpeed = speed;
        c.speedInitialized = true;
        c.unbalancedAccel = 0;
        c.targetQFront = 0;
        c.targetQRear = 0;
        c.targetHeaveFront = 0;
        c.targetHeaveRear = 0;
        c.targetVQFront = 0;
        c.targetVQRear = 0;
        c.targetVHeaveFront = 0;
        c.targetVHeaveRear = 0;
        c.noiseForceFront = 0;
        c.noiseForceRear = 0;
    }

    private static void settleIfAtRest(Car c) {
        final double maxOffset = Math.max(Math.max(Math.abs(c.lateral), Math.abs(c.yaw)),
                Math.max(Math.abs(c.roll), Math.max(Math.abs(c.heave), Math.abs(c.pitch))));
        final double maxVelocity = Math.max(Math.max(Math.abs(c.vLateral), Math.abs(c.vYaw)),
                Math.max(Math.abs(c.vRoll), Math.max(Math.abs(c.vHeave), Math.abs(c.vPitch))));
        if (maxOffset < REST_EPS && maxVelocity < REST_EPS
                && Math.abs(c.longitudinal) < REST_EPS && Math.abs(c.vLongitudinal) < REST_EPS) {
            c.lateral = c.vLateral = c.yaw = c.vYaw = 0;
            c.roll = c.vRoll = c.heave = c.vHeave = c.pitch = c.vPitch = 0;
            c.longitudinal = c.vLongitudinal = 0;
        }
    }

    private static void decayAtRest(Car c, double dt) {
        final double decay = Math.exp(-dt / REST_DECAY_TAU);
        c.lateral *= decay;
        c.vLateral *= decay;
        c.yaw *= decay;
        c.vYaw *= decay;
        c.roll *= decay;
        c.vRoll *= decay;
        c.heave *= decay;
        c.vHeave *= decay;
        c.pitch *= decay;
        c.vPitch *= decay;
        c.longitudinal *= decay;
        c.vLongitudinal *= decay;
    }

    private static void applyLimits(Car c) {
        if (Math.abs(c.lateral) > MAX_LATERAL) {
            c.lateral = Math.copySign(MAX_LATERAL, c.lateral);
            if (c.lateral * c.vLateral > 0) c.vLateral = 0;
        }
        if (Math.abs(c.yaw) > MAX_YAW) {
            c.yaw = Math.copySign(MAX_YAW, c.yaw);
            if (c.yaw * c.vYaw > 0) c.vYaw = 0;
        }
        if (Math.abs(c.roll) > MAX_ROLL) {
            c.roll = Math.copySign(MAX_ROLL, c.roll);
            if (c.roll * c.vRoll > 0) c.vRoll = 0;
        }
        if (Math.abs(c.heave) > MAX_VERTICAL) {
            c.heave = Math.copySign(MAX_VERTICAL, c.heave);
            if (c.heave * c.vHeave > 0) c.vHeave = 0;
        }
        if (Math.abs(c.pitch) > MAX_PITCH) {
            c.pitch = Math.copySign(MAX_PITCH, c.pitch);
            if (c.pitch * c.vPitch > 0) c.vPitch = 0;
        }
        if (Math.abs(c.longitudinal) > MAX_LONGITUDINAL) {
            c.longitudinal = Math.copySign(MAX_LONGITUDINAL, c.longitudinal);
            if (c.longitudinal * c.vLongitudinal > 0) c.vLongitudinal = 0;
        }
    }

    private static void integrate(Car c, double dt, double noiseFront, double noiseRear, Dynamics d) {
        final double eLatFront = (c.lateral + BOGIE_PIVOT * c.yaw) - c.targetQFront;
        final double eLatRear = (c.lateral - BOGIE_PIVOT * c.yaw) - c.targetQRear;
        final double vLatFront = (c.vLateral + BOGIE_PIVOT * c.vYaw) - c.targetVQFront;
        final double vLatRear = (c.vLateral - BOGIE_PIVOT * c.vYaw) - c.targetVQRear;
        final double fLatFront = -d.kLat * eLatFront - d.cLat * vLatFront + noiseFront;
        final double fLatRear = -d.kLat * eLatRear - d.cLat * vLatRear + noiseRear;
        c.vLateral += (fLatFront + fLatRear) / BODY_MASS * dt;
        c.vYaw += BOGIE_PIVOT * (fLatFront - fLatRear) / BODY_PITCH_YAW_INERTIA * dt;

        final double eVheaveFront = (c.heave - BOGIE_PIVOT * c.pitch) - c.targetHeaveFront;
        final double eVheaveRear = (c.heave + BOGIE_PIVOT * c.pitch) - c.targetHeaveRear;
        final double vVheaveFront = (c.vHeave - BOGIE_PIVOT * c.vPitch) - c.targetVHeaveFront;
        final double vVheaveRear = (c.vHeave + BOGIE_PIVOT * c.vPitch) - c.targetVHeaveRear;
        final double fVheaveFront = -d.kVert * eVheaveFront - d.cVert * vVheaveFront;
        final double fVheaveRear = -d.kVert * eVheaveRear - d.cVert * vVheaveRear;
        c.vHeave += (fVheaveFront + fVheaveRear) / BODY_MASS * dt;
        final double pitchTorque = BOGIE_PIVOT * (fVheaveRear - fVheaveFront)
                - BODY_MASS * c.acceleration * TRACTION_HEIGHT;
        c.vPitch += pitchTorque / BODY_PITCH_YAW_INERTIA * dt;

        final double rollTorque = BODY_MASS * c.unbalancedAccel * ROLL_CENTER_HEIGHT
                - d.kRoll * c.roll - d.cRoll * c.vRoll
                - (noiseFront + noiseRear) * RANDOM_ROLL_LEVER;
        c.vRoll += rollTorque / BODY_ROLL_INERTIA * dt;

        final double longTarget = -c.acceleration / (d.longW * d.longW);
        c.vLongitudinal += (d.longW * d.longW * (longTarget - c.longitudinal)
                - 2.0 * d.longZeta * d.longW * c.vLongitudinal) * dt;

        c.lateral += c.vLateral * dt;
        c.yaw += c.vYaw * dt;
        c.heave += c.vHeave * dt;
        c.pitch += c.vPitch * dt;
        c.roll += c.vRoll * dt;
        c.longitudinal += c.vLongitudinal * dt;
        applyLimits(c);
    }

    /** Called from the existing client TrainClient.simulateTrain HEAD hook. */
    public static void tick(Train train, float ticksElapsed) {
        if (train == null || train.transportMode != TransportMode.TRAIN || train.trainCars <= 0) return;
        if (!ClientConfig.enableTrainHunting) {
            synchronized (STATES) { STATES.remove(train); }
            synchronized (FRAMES) { FRAMES.remove(train); }
            return;
        }
        final double intensity = clamp(ClientConfig.trainHuntingIntensity, 0.0, 2.0);
        if (intensity <= 0) {
            synchronized (STATES) { STATES.remove(train); }
            synchronized (FRAMES) { FRAMES.remove(train); }
            return;
        }
        final boolean noTimeAdvance = !Double.isFinite(ticksElapsed) || ticksElapsed <= 0;
        if (noTimeAdvance) {
            final boolean hasState;
            synchronized (STATES) { hasState = STATES.containsKey(train); }
            if (!hasState) return;
        }
        final double seconds = noTimeAdvance ? 0.0 : clamp(ticksElapsed * 0.05, 0.0001, 0.25);
        final double speed = railSpeed(train);
        final boolean parked = noTimeAdvance || speed < PARKED_SPEED;
        final boolean reversed = train.isReversed();
        final double direction = reversed ? -1.0 : 1.0;
        final long now = System.nanoTime();
        final Dynamics dynamics = new Dynamics(ClientConfig.trainHuntingStiffnessScale,
                ClientConfig.trainHuntingDampingScale);

        synchronized (STATES) {
            final MutableState s = STATES.computeIfAbsent(train, ignored -> new MutableState());
            if (s.cars.length != train.trainCars) {
                final Car[] old = s.cars;
                s.cars = new Car[train.trainCars];
                for (int i = 0; i < s.cars.length; i++) s.cars[i] = i < old.length ? old[i] : new Car();
            }
            final double dt;
            if (noTimeAdvance) {
                dt = clamp((now - s.lastUpdateNanos) * 1.0e-9, 0.001, 0.05);
            } else {
                dt = seconds;
            }
            s.lastUpdateNanos = now;
            List<Double> distances = null;
            try {
                distances = ((TrainAccessor) train).getDistances();
            } catch (Throwable ignored) {
            }
            final double progress = train.getRailProgress();
            final double totalLength = train.trainCars * (double) train.spacing;
            final double spacing = Math.max(1.0, train.spacing);
            final int cars = s.cars.length;
            if (!parked && s.progressInitialized && Double.isFinite(progress) && Double.isFinite(s.lastProgress)) {
                final double travel = Math.abs(progress - s.lastProgress);
                if (travel <= Math.max(8.0, speed * Math.max(seconds, dt) * 3.0)) s.distance += travel;
            }
            s.lastProgress = progress;
            s.progressInitialized = true;
            final double randomGain = clamp(ClientConfig.trainHuntingRandomScale, 0.0, 2.0)
                    * randomSpeedResponse(speed)
                    * smooth(clamp((speed - PARKED_SPEED)
                    / (GEOMETRY_FADE_SPEED - PARKED_SPEED), 0.0, 1.0));

            if (parked) {
                for (int i = 0; i < cars; i++) holdAtRest(s.cars[i], speed);
            } else {
            for (int i = 0; i < cars; i++) {
                final Car c = s.cars[i];
                final double rawAcc = c.speedInitialized ? clamp((speed - c.previousSpeed) / seconds, -3.0, 3.0) : 0.0;
                c.acceleration += (rawAcc - c.acceleration) * -Math.expm1(-seconds / 0.08);
                c.previousSpeed = speed;
                c.speedInitialized = true;
                // railProgress advances with travel; car indices run opposite to it on a
                // forward consist and with it on a reversed one. Keep this identical to the
                // native car centres used elsewhere in hANTE, or cars read track from the
                // wrong end of the train and react after that track section has passed.
                final double carStart = progress - (reversed ? totalLength : 0.0) - direction * i * spacing;
                final double center = carStart - direction * spacing * 0.5;
                try {
                    updateTargets(train, distances, center, direction, seconds, c);
                } catch (Throwable ignored) {
                    c.targetVQFront = c.targetVQRear = 0;
                    c.targetVHeaveFront = c.targetVHeaveRear = 0;
                }
                if (!c.noiseInitialized) initNoise(c, s.rng);
                final double noiseAmplitude = RANDOM_BOGIE_FORCE * randomGain;
                c.noiseForceFront = noiseAmplitude * alignmentNoise(c.noiseSeedFront, s.distance + BOGIE_PIVOT);
                c.noiseForceRear = noiseAmplitude * alignmentNoise(c.noiseSeedRear, s.distance - BOGIE_PIVOT);
            }
            }

            final int steps = Math.max(1, (int) Math.ceil(dt / 0.005));
            final double subStep = dt / steps;
            for (int step = 0; step < steps; step++) {
                for (int i = 0; i < cars; i++) {
                    if (parked) decayAtRest(s.cars[i], subStep);
                    else integrate(s.cars[i], subStep, s.cars[i].noiseForceFront, s.cars[i].noiseForceRear, dynamics);
                }
            }
            if (parked) {
                for (int i = 0; i < cars; i++) settleIfAtRest(s.cars[i]);
            }

            final Visual[] frames = new Visual[cars];
            final double lateralScale = clamp(ClientConfig.trainHuntingLateralScale, 0.0, 2.0);
            final double longitudinalScale = clamp(ClientConfig.trainHuntingLongitudinalScale, 0.0, 2.0);
            final double verticalScale = clamp(ClientConfig.trainHuntingVerticalScale, 0.0, 2.0);
            for (int i = 0; i < cars; i++) {
                final Car c = s.cars[i];
                final Visual v = new Visual();
                v.lateral = c.lateral * lateralScale * intensity;
                v.vertical = c.heave * verticalScale * intensity;
                v.yaw = c.yaw * lateralScale * intensity;
                v.roll = c.roll * lateralScale * intensity;
                v.pitch = c.pitch * longitudinalScale * intensity;
                v.longitudinal = c.longitudinal * longitudinalScale * intensity;
                v.strength = intensity;
                v.cameraYaw = v.yaw;
                v.cameraPitch = v.pitch;
                v.cameraRoll = v.roll;
                // The rider is fixed to the carbody: no extra camera spring may lag the turn.
                v.cameraLateral = v.lateral;
                v.cameraVertical = v.vertical;
                v.cameraLongitudinal = v.longitudinal;
                frames[i] = v;
            }
            synchronized (FRAMES) { FRAMES.put(train, frames); }
        }
    }

    /** Marks which carbody is currently carrying the local first-person rider. */
    public static void captureRider(Train train, int carIndex) {
        riderTrain = new WeakReference<>(train);
        riderCar = carIndex;
    }

    public static Visual getRiderView() {
        if (!ClientConfig.enableTrainHunting || !ClientConfig.enableHuntingCamera) return Visual.ZERO;
        final Train train = riderTrain.get();
        return get(train, riderCar);
    }

    /** Returns a stable snapshot for one carriage; ZERO when no simulation state exists. */
    public static Visual get(Train train, int carIndex) {
        if (train == null || carIndex < 0) return Visual.ZERO;
        Visual[] frames;
        synchronized (FRAMES) { frames = FRAMES.get(train); }
        return frames == null || carIndex >= frames.length ? Visual.ZERO : frames[carIndex];
    }

    /** Applies the same visual pose to hANTE's SoWCer matrices (script trains / attachments). */
    public static void apply(Matrix4f pose, Train train, int carIndex) {
        Visual v = get(train, carIndex);
        if (v.isZero()) return;
        float direction = train.isReversed() ? -1F : 1F;
        pose.translate((float) v.lateral * direction, (float) v.vertical,
                (float) v.longitudinal * direction);
        pose.rotateY((float) v.yaw);
        pose.rotateX((float) v.pitch * direction);
        pose.rotateZ((float) v.roll * direction);
    }

    public static void applyScripted(Matrix4f pose, Train train, int carIndex) {
        Visual v = get(train, carIndex);
        if (v.isZero()) return;
        float direction = train.isReversed() ? -1F : 1F;
        pose.translate((float) v.lateral * direction, (float) v.vertical,
                (float) v.longitudinal * direction);
        pose.rotateY((float) v.yaw);
        pose.rotateX((float) v.pitch * direction);
    }

    public static Matrix4f applyWorld(Matrix4f worldPose, Train train, int carIndex,
                                      double x, double y, double z, float yaw, float pitch,
                                      boolean hasPitch, float roll) {
        Visual v = get(train, carIndex);
        if (v.isZero()) return worldPose;
        float direction = train.isReversed() ? -1F : 1F;
        float localRoll = train.isReversed() ? -roll : roll;
        org.joml.Matrix4f car = new org.joml.Matrix4f()
                .translate((float) x, (float) y, (float) z)
                .rotateY((float) Math.PI + yaw)
                .rotateX(hasPitch ? pitch : 0F)
                .translate(0, -1, 0).rotateZ(localRoll).translate(0, 1, 0);
        org.joml.Matrix4f local = new org.joml.Matrix4f()
                .translate((float) v.lateral * direction, (float) v.vertical,
                        (float) v.longitudinal * direction)
                .rotateY((float) v.yaw)
                .rotateX((float) v.pitch * direction);
        org.joml.Matrix4f world = new org.joml.Matrix4f(worldPose.asMoj());
        world.mul(car).mul(local).mul(new org.joml.Matrix4f(car).invert());
        return new Matrix4f(world);
    }
}
