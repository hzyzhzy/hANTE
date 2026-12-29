package cn.zbx1425.mtrsteamloco.data;

import cn.zbx1425.mtrsteamloco.ClientConfig;
import cn.zbx1425.sowcer.math.Matrix4f;
import mtr.data.Train;
import mtr.data.TransportMode;

import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Client-only carbody suspension / bogie hunting, adapted from CRH-HeXie's
 * VehicleHuntingMotion (MIT, WillowKoishi / Team WillowServer). hANTE keeps
 * authoritative MTR rail positions untouched: this is a final visual layer
 * driven by actual client train speed and travelled rail distance.
 */
public final class TrainHunting {
    private static final double MAX_LATERAL = 0.08;
    private static final double MAX_YAW = Math.toRadians(0.15);
    private static final double MAX_ROLL = Math.toRadians(1.0);
    private static final double MAX_LONGITUDINAL = 0.05;
    private static final double MAX_PITCH = Math.toRadians(0.35);
    private static final double BODY_OMEGA = 2.0 * Math.PI;
    private static final double BODY_HZ = 0.9;
    private static final double BOGEY_HZ = 3.4;
    private static final double BASE_WAVELENGTH = 36.0;
    private static final double FALLBACK_REFERENCE_MPS = 160.0 / 3.6;
    private static final double MASS = 30_000.0;
    private static final double LEVER = 1.25;
    private static final double MOUNT_HEIGHT = -0.35;
    /** Start/stop nod and fore-aft lurch are deliberately half the first-port strength. */
    private static final double ACCELERATION_RESPONSE = 0.5;
    /** Virtual (invisible) inter-car coupling. These points have no geometry. */
    private static final double COUPLER_HEIGHT = 0.55;
    private static final double PITCH_HEIGHT = 1.50;
    /**
     * Last-version coordinated suspension with its default strength scaled to
     * 40%. The UI amplitude stays at 100%; users can still raise it to 200%.
     */
    private static final double VISUAL_GAIN = 0.40D;

    public static final class Visual {
        public static final Visual ZERO = new Visual();
        public double lateral, yaw, pitch, roll, longitudinal, strength;
        public double bogeyLateral1, bogeyYaw1, bogeyLateral2, bogeyYaw2;

        public double bogeyLateral(int index) { return index == 0 ? bogeyLateral1 : bogeyLateral2; }
        public double bogeyYaw(int index) { return index == 0 ? bogeyYaw1 : bogeyYaw2; }
        public boolean isZero() {
            return lateral == 0 && yaw == 0 && pitch == 0 && roll == 0 && longitudinal == 0
                    && bogeyLateral1 == 0 && bogeyYaw1 == 0 && bogeyLateral2 == 0 && bogeyYaw2 == 0;
        }
    }

    private static final class Bogey {
        double lateral, yaw;
    }

    private static final class Car {
        double y, vy, yaw, vyaw, roll, vroll, longitudinal, vlongitudinal, pitch, vpitch;
        double fy, tyaw, troll, flong, tpitch;
        double strength, baseStrength, previousSpeed, acceleration;
        boolean speedInitialized;
        final Bogey[] bogeys = {new Bogey(), new Bogey()};
    }

    private static final class MutableState {
        Car[] cars = new Car[0];
        double distance, previousRailProgress;
        boolean railInitialized;
    }

    private static final Map<Train, MutableState> STATES =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Train, Visual[]> FRAMES =
            Collections.synchronizedMap(new WeakHashMap<>());

    private TrainHunting() { }

    private static double smooth(double x) {
        x = Math.max(0, Math.min(1, x));
        return x * x * (3 - 2 * x);
    }

    /** User-editable response curve: linear between configured km/h stations. */
    private static double speedCurve(double speedMetresPerSecond) {
        final float[] knots = ClientConfig.TRAIN_HUNTING_SPEED_KNOTS_KMH;
        final float[] curve = ClientConfig.trainHuntingSpeedCurve;
        if (curve == null || curve.length == 0 || knots.length == 0) return 0;
        final double kmh = Math.abs(speedMetresPerSecond) * 3.6;
        if (kmh <= knots[0]) return curve[0];
        final int n = Math.min(knots.length, curve.length);
        for (int i = 1; i < n; i++) {
            if (kmh <= knots[i]) {
                final double t = (kmh - knots[i - 1]) / (knots[i] - knots[i - 1]);
                return curve[i - 1] + (curve[i] - curve[i - 1]) * t;
            }
        }
        return curve[n - 1];
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    /** Called from the existing client TrainClient.simulateTrain HEAD hook. */
    public static void tick(Train train, float ticksElapsed) {
        if (train == null || train.transportMode != TransportMode.TRAIN || train.trainCars <= 0) return;
        if (!ClientConfig.enableTrainHunting) {
            STATES.remove(train);
            FRAMES.remove(train);
            return;
        }
        double intensity = clamp(ClientConfig.trainHuntingIntensity, 0.0, 2.0);
        if (intensity <= 0 || !Double.isFinite(ticksElapsed) || ticksElapsed <= 0) return;
        double seconds = clamp(ticksElapsed * 0.05, 0.0001, 0.25);
        double speed = Math.abs(train.getSpeed()) * 20.0;
        boolean reversed = train.isReversed();

        synchronized (STATES) {
            MutableState s = STATES.computeIfAbsent(train, ignored -> new MutableState());
            if (s.cars.length != train.trainCars) {
                Car[] old = s.cars;
                s.cars = new Car[train.trainCars];
                for (int i = 0; i < s.cars.length; i++) s.cars[i] = i < old.length ? old[i] : new Car();
            }
            double progress = train.getRailProgress();
            double travel = 0;
            if (s.railInitialized && Double.isFinite(progress) && Double.isFinite(s.previousRailProgress)) {
                travel = progress - s.previousRailProgress;
                if (reversed) travel = -travel;
                if (Math.abs(travel) > Math.max(8.0, speed * seconds * 3.0)) travel = 0;
            }
            s.distance += travel;
            s.previousRailProgress = progress;
            s.railInitialized = true;
            double reference = FALLBACK_REFERENCE_MPS;
            double spacing = Math.max(6.0, train.spacing);

            // Coefficients are evaluated once per tick; all forces use the same old state.
            for (int i = 0; i < s.cars.length; i++) {
                Car c = s.cars[i];
                double ratio = speed / reference;
                double strengthTarget = speedCurve(speed) * intensity * VISUAL_GAIN;
                c.strength += (strengthTarget - c.strength) * -Math.expm1(-seconds / 0.18);
                double baseTarget = smooth(speed / 1.2) * intensity * VISUAL_GAIN;
                c.baseStrength += (baseTarget - c.baseStrength) * -Math.expm1(-seconds / 0.3);
                double acc = c.speedInitialized ? clamp((speed - c.previousSpeed) / seconds, -3, 3) : 0;
                c.acceleration += (acc - c.acceleration) * -Math.expm1(-seconds / 0.08);
                c.previousSpeed = speed;
                c.speedInitialized = true;
            }

            int steps = Math.max(1, (int) Math.ceil(seconds / 0.01));
            double dt = seconds / steps;
            double omega = BODY_OMEGA;
            double stiffnessPerMount = MASS * omega * omega / 2.0;
            double dampingPerMount = MASS * 2.0 * 0.55 * omega / 2.0;
            for (int step = 0; step < steps; step++) {
                double fraction = (step + 1.0) / steps;
                for (int i = 0; i < s.cars.length; i++) {
                    Car c = s.cars[i];
                    c.fy = c.tyaw = c.troll = c.flong = c.tpitch = 0;
                    double centre = s.distance - i * spacing;
                    // No coupler solver is used. Cap the wave phase advance between
                    // adjacent carbodies so high speed cannot put two gangway ends
                    // on opposite sides of the articulation (which clips BBModel
                    // buffer beams). The train still visibly snakes, but neighbouring
                    // rigid bodies never develop the large relative offsets that
                    // HeXie's physical coupler constraints were required to absorb.
                    double direction = reversed ? -1.0 : 1.0;
                    double bodyLagPerCar = Math.min(2 * Math.PI * BODY_HZ * spacing / reference, 0.22);
                    double baseLagPerCar = Math.min(2 * Math.PI * spacing / BASE_WAVELENGTH, 0.10);
                    double bodyPhase = (2 * Math.PI * BODY_HZ * s.distance / reference - i * bodyLagPerCar) * direction;
                    double basePhase = (2 * Math.PI * s.distance / BASE_WAVELENGTH - i * baseLagPerCar) * direction;
                    double drive = 0.10 * c.strength * Math.sin(bodyPhase)
                            + 0.006 * c.baseStrength * Math.sin(basePhase);
                    double response = -Math.expm1(-dt / 0.12);
                    for (int b = 0; b < 2; b++) {
                        Bogey bg = c.bogeys[b];
                        double z = b == 0 ? -LEVER : LEVER;
                        double h = MOUNT_HEIGHT;
                        double secondary = 2 * Math.PI * BOGEY_HZ * (centre + z) / reference
                                * (reversed ? -1 : 1);
                        double track = bg.lateral + 0.007 * c.strength * Math.sin(secondary)
                                + 0.0025 * c.baseStrength * Math.sin(basePhase + z * 0.2);
                        double mountY = c.y + z * c.yaw - h * c.roll;
                        double force = stiffnessPerMount * (track + drive - mountY)
                                - dampingPerMount * (c.vy + z * c.vyaw - h * c.vroll);
                        c.fy += force;
                        c.tyaw += z * force;
                        c.troll -= h * force;
                        double reaction = clamp(-force / (MASS * 300.0), -0.003, 0.003);
                        bg.lateral += (reaction - bg.lateral) * response;
                        bg.yaw += (clamp(c.yaw * 0.12, -0.001, 0.001) - bg.yaw) * response;
                    }
                    c.tyaw -= MASS * omega * omega * 0.08 * c.yaw + MASS * omega * 0.5 * c.vyaw;
                    double rollTarget = -MAX_ROLL * 0.8 * c.y / (MAX_LATERAL * intensity);
                    c.troll += MASS * 1.5 * (omega * omega * (rollTarget - c.roll)
                            - 2 * 0.7 * omega * c.vroll);
                    double longOmega = 2 * Math.PI * BODY_HZ;
                    c.flong = MASS * (longOmega * longOmega * (-0.025 * ACCELERATION_RESPONSE * c.acceleration * intensity - c.longitudinal)
                            - 2 * 0.28 * longOmega * c.vlongitudinal);
                    c.tpitch = MASS * 1.5 * (longOmega * longOmega
                            * (-Math.toRadians(0.22) * ACCELERATION_RESPONSE * c.acceleration * intensity - c.pitch)
                            - 2 * 0.24 * longOmega * c.vpitch);
                }
                // Invisible virtual couplers tie the carbody motion together;
                // they are force-only constraints and render no model.
                applyVirtualCouplers(s, spacing);
                for (int i = 0; i < s.cars.length; i++) {
                    Car c = s.cars[i];
                    c.vy += c.fy / MASS * dt;
                    c.vyaw += c.tyaw / (MASS * Math.max(1.0, spacing * spacing / 12.0)) * dt;
                    c.vroll += c.troll / (MASS * 1.5) * dt;
                    c.vlongitudinal += c.flong / MASS * dt;
                    c.vpitch += c.tpitch / (MASS * 2.0) * dt;
                    c.y += c.vy * dt; c.yaw += c.vyaw * dt; c.roll += c.vroll * dt;
                    c.longitudinal += c.vlongitudinal * dt; c.pitch += c.vpitch * dt;
                    double limit = MAX_LATERAL * intensity;
                    if (Math.abs(c.y) > limit) { c.y = Math.copySign(limit, c.y); if (c.y * c.vy > 0) c.vy = 0; }
                    limit = MAX_YAW * intensity;
                    if (Math.abs(c.yaw) > limit) { c.yaw = Math.copySign(limit, c.yaw); if (c.yaw * c.vyaw > 0) c.vyaw = 0; }
                    limit = MAX_ROLL * intensity;
                    if (Math.abs(c.roll) > limit) { c.roll = Math.copySign(limit, c.roll); if (c.roll * c.vroll > 0) c.vroll = 0; }
                    limit = MAX_LONGITUDINAL * intensity;
                    if (Math.abs(c.longitudinal) > limit) { c.longitudinal = Math.copySign(limit, c.longitudinal); if (c.longitudinal * c.vlongitudinal > 0) c.vlongitudinal = 0; }
                    limit = MAX_PITCH * intensity;
                    if (Math.abs(c.pitch) > limit) { c.pitch = Math.copySign(limit, c.pitch); if (c.pitch * c.vpitch > 0) c.vpitch = 0; }
                }
            }
            Visual[] frames = new Visual[s.cars.length];
            final double lateralScale = clamp(ClientConfig.trainHuntingLateralScale, 0.0, 2.0);
            final double longitudinalScale = clamp(ClientConfig.trainHuntingLongitudinalScale, 0.0, 2.0);
            for (int i = 0; i < frames.length; i++) {
                Car c = s.cars[i];
                Visual v = new Visual();
                // Directional gains are applied only to the rendered snapshot.
                // Internal forces, limits and virtual couplers stay unchanged.
                v.lateral = c.y * lateralScale; v.yaw = c.yaw * lateralScale; v.roll = c.roll * lateralScale;
                v.pitch = c.pitch * longitudinalScale;
                v.longitudinal = c.longitudinal * longitudinalScale; v.strength = c.strength;
                v.bogeyLateral1 = c.bogeys[0].lateral * lateralScale;
                v.bogeyYaw1 = c.bogeys[0].yaw * lateralScale;
                v.bogeyLateral2 = c.bogeys[1].lateral * lateralScale;
                v.bogeyYaw2 = c.bogeys[1].yaw * lateralScale;
                frames[i] = v;
            }
            FRAMES.put(train, frames);
        }
    }

    /**
     * Five-DOF virtual articulation between adjacent cars (HeXie coupleAxis
     * springs and dampers). Force-only: no geometry, renderer or packet change.
     */
    private static void applyVirtualCouplers(MutableState s, double spacing) {
        if (s.cars.length < 2) return;
        double half = Math.max(0.5, spacing * 0.5);
        double h = COUPLER_HEIGHT;
        double pitchLever = COUPLER_HEIGHT - PITCH_HEIGHT;
        double lateralK = BODY_OMEGA * BODY_OMEGA * 0.12;
        double lateralC = BODY_OMEGA * 0.3;
        for (int i = 0; i + 1 < s.cars.length; i++) {
            Car a = s.cars[i];
            Car b = s.cars[i + 1];
            double latErrorA = a.y + half * a.yaw - h * a.roll;
            double latErrorB = b.y - half * b.yaw - h * b.roll;
            double latVelA = a.vy + half * a.vyaw - h * a.vroll;
            double latVelB = b.vy - half * b.vyaw - h * b.vroll;
            double latForce = -MASS * (lateralK * (latErrorA - latErrorB)
                    + lateralC * (latVelA - latVelB));
            a.fy += latForce;
            a.tyaw += half * latForce;
            a.troll -= h * latForce;
            b.fy -= latForce;
            b.tyaw += half * latForce;
            b.troll += h * latForce;

            double longErrorA = a.longitudinal + pitchLever * a.pitch;
            double longErrorB = b.longitudinal + pitchLever * b.pitch;
            double longVelA = a.vlongitudinal + pitchLever * a.vpitch;
            double longVelB = b.vlongitudinal + pitchLever * b.vpitch;
            double longForce = -MASS * (85.0 * (longErrorA - longErrorB)
                    + 3.0 * (longVelA - longVelB));
            a.flong += longForce;
            a.tpitch += pitchLever * longForce;
            b.flong -= longForce;
            b.tpitch -= pitchLever * longForce;
        }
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
        pose.translate((float) v.lateral * direction, 0,
                (float) v.longitudinal * direction);
        pose.rotateY((float) v.yaw);
        pose.rotateX((float) v.pitch * direction);
        pose.rotateZ((float) v.roll * direction);
    }

    /**
     * Scripted trains receive roll through the long-standing
     * TrainExtraSupplier.getRenderRollAngleAt path (the same path that keeps
     * MTR4 sway and scripted LCDs aligned). Apply only the remaining local
     * degrees of freedom here so roll is not counted twice.
     */
    public static void applyScripted(Matrix4f pose, Train train, int carIndex) {
        Visual v = get(train, carIndex);
        if (v.isZero()) return;
        float direction = train.isReversed() ? -1F : 1F;
        pose.translate((float) v.lateral * direction, 0,
                (float) v.longitudinal * direction);
        pose.rotateY((float) v.yaw);
        pose.rotateX((float) v.pitch * direction);
    }

    /**
     * Conjugates the local hunting transform into normalized world space for
     * script WorldDrawCall LCDs/custom callbacks. ClusterDrawCall draws already
     * use the hunted basePose, so callers must not apply this to them twice.
     */
    #if MC_VERSION >= "12000"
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
                .translate((float) v.lateral * direction, 0, (float) v.longitudinal * direction)
                .rotateY((float) v.yaw)
                .rotateX((float) v.pitch * direction);
        org.joml.Matrix4f world = new org.joml.Matrix4f(worldPose.asMoj());
        world.mul(car).mul(local).mul(new org.joml.Matrix4f(car).invert());
        return new Matrix4f(world);
    }
    #endif
}
