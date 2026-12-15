package cn.zbx1425.mtrsteamloco.data;

import cn.zbx1425.mtrsteamloco.ClientConfig;
import cn.zbx1425.mtrsteamloco.mixin.TrainAccessor;
import mtr.data.Train;
import mtr.data.TransportMode;

import java.util.List;

/**
 * MTR4-style vehicle oscillation (“列车摇晃”): the whole carriage gently rocks
 * around its longitudinal axis while the train is running.
 *
 * <p>This is the algorithm used by MTR 4's {@code org.mtr.mod.client.Oscillation} /
 * {@code VehicleExtension.simulate}: each carriage owns a damped sinusoidal roll.
 * <ul>
 *   <li>While running above 5 m/s there is a small random chance each tick to start a
 *       faint sway proportional to {@code sqrt(speed)};</li>
 *   <li>Crossing a rail joint / path segment boundary starts a noticeably stronger sway
 *       ({@code sqrt(speed) * 2 * random + 0.5});</li>
 *   <li>Amplitude ramps up toward the scheduled value at 1/5000 per ms and decays with
 *       a 2 second time constant once no new sway is scheduled. A tiny residual
 *       ({@code 0.01}) is kept to avoid popping when the oscillation dies out;</li>
 *   <li>Frequency is fixed at {@code 2π/1000 ms} (one cycle per second).</li>
 * </ul>
 *
 * <p>MTR 3 stores speed in blocks/tick while MTR 4 stores it in blocks/ms, so
 * {@code speedMs = speedTick / 50} before applying the same formulas. The rendered
 * roll is the MTR 4 {@code amount} (degrees) multiplied by
 * {@link ClientConfig#trainSwayMultiplier}. Airplanes do not sway, matching MTR 4.
 */
public final class TrainSway {

    /** MTR 4: {@code 0.006283185307179587} = 2π / 1000. */
    private static final double FREQ = 0.006283185307179587;
    /** Below this amplitude the oscillation snaps to rest, as in MTR 4. */
    private static final double MIN_AMPLITUDE = 0.01;

    private TrainSway() {
    }

    /** One carriage's oscillation state (mirrors MTR 4 {@code Oscillation}). */
    public static final class Oscillation {
        private double amount;
        private double amplitude;
        private double scheduledAmplitude;
        private double time;
        private boolean enabled = true;
        /** Car-centre rail coordinate on the previous update, for joint-crossing detection. */
        private double lastRailPosition = Double.NaN;

        void tick(double deltaMs) {
            if (!enabled) return;
            time += deltaMs;
            amount = amplitude * Math.sin(FREQ * time);
            if (amplitude < scheduledAmplitude) {
                amplitude = Math.min(scheduledAmplitude, amplitude + deltaMs / 5000.0);
            } else if (amplitude > MIN_AMPLITUDE) {
                amplitude /= Math.exp(deltaMs / 2000.0);
                scheduledAmplitude = 0;
            } else {
                amplitude = 0;
                time = 0;
            }
        }

        public void startOscillation(double scheduledAmplitude) {
            this.scheduledAmplitude = scheduledAmplitude;
            this.amplitude = Math.max(this.amplitude, MIN_AMPLITUDE);
        }

        /** Current roll in degrees (before the user multiplier). */
        public double getAmount() {
            return enabled ? amount : 0;
        }
    }

    /** Per-train sway state, stored on the train through {@link TrainExtraSupplier}. */
    public static final class State {
        Oscillation[] cars = new Oscillation[0];

        public void ensureCars(int count, boolean enabled) {
            if (count <= 0) return;
            if (cars.length != count) {
                Oscillation[] replacement = new Oscillation[count];
                for (int i = 0; i < count; i++) {
                    replacement[i] = new Oscillation();
                    replacement[i].enabled = enabled;
                }
                cars = replacement;
            } else {
                for (Oscillation car : cars) car.enabled = enabled;
            }
        }
    }

    /** Current sway roll for a rendered carriage, in radians (rail-roll compatible unit). */
    public static float getSwayRadians(Train train, int carIndex) {
        if (!ClientConfig.enableTrainSway || train == null) return 0F;
        if (train.transportMode == TransportMode.AIRPLANE) return 0F;
        State state = ((TrainExtraSupplier) train).getSwayState();
        if (state == null) return 0F;
        Oscillation[] cars = state.cars;
        if (carIndex < 0 || carIndex >= cars.length) return 0F;
        double degrees = cars[carIndex].getAmount() * ClientConfig.trainSwayMultiplier;
        return (float) Math.toRadians(degrees);
    }

    /**
     * Advance the sway simulation for one train. Called once per client simulation step
     * from {@code TrainClient.simulateTrain}, where {@code ticksElapsed} is the elapsed
     * game ticks since the previous step (fractional on high frame rates).
     */
    public static void tick(Train train, float ticksElapsed) {
        if (train == null) return;
        if (!ClientConfig.enableTrainSway) return;
        if (train.transportMode == TransportMode.AIRPLANE) return;
        if (ticksElapsed <= 0F || Float.isNaN(ticksElapsed)) return;

        double deltaMs = ticksElapsed * 50.0;
        if (deltaMs > 250.0) deltaMs = 250.0; // guard against lag spikes / paused tab

        int carCount = train.trainCars;
        if (carCount <= 0) return;

        State state = ((TrainExtraSupplier) train).getSwayState();
        if (state == null) return;
        state.ensureCars(carCount, true);

        for (int i = 0; i < carCount; i++) {
            state.cars[i].tick(deltaMs);
        }

        // MTR 3 speed is blocks/tick; MTR 4 formulas expect blocks/ms (50 ms per tick).
        double speedMs = train.getSpeed() / 50.0;
        double rootSpeed = Math.sqrt(Math.max(0.0, speedMs));
        boolean fastEnough = speedMs * 1000.0 > 5.0;

        if (fastEnough) {
            // Small random sway while cruising: 1% chance per tick per carriage.
            double chance = Math.min(1.0, 0.01 * ticksElapsed);
            for (int i = 0; i < carCount; i++) {
                if (Math.random() < chance) {
                    state.cars[i].startOscillation(rootSpeed * Math.random());
                }
            }
        }

        // Crossing a rail joint / path boundary gives the noticeable "clunk" sway.
        double railProgress = train.getRailProgress();
        boolean reversed = train.isReversed();
        double spacing = train.spacing;
        List<Double> distances = null;
        try {
            distances = ((TrainAccessor) train).getDistances();
        } catch (Throwable ignored) {
            distances = null;
        }
        for (int i = 0; i < carCount; i++) {
            Oscillation car = state.cars[i];
            // Car-centre roll progress: matches TrainExtraSupplier.getRollAngleAt's
            // front/back averaging convention (i + 0.5 for forward order).
            double offset = (reversed ? (carCount - i - 0.5) : (i + 0.5)) * spacing;
            double position = railProgress - offset;
            double previous = car.lastRailPosition;
            car.lastRailPosition = position;
            if (Double.isNaN(previous) || distances == null || distances.isEmpty()) continue;
            if (crossesBoundary(distances, previous, position)) {
                car.startOscillation(rootSpeed * 2.0 * Math.random() + 0.5);
            }
        }
    }

    /**
     * Whether the open interval between {@code from} and {@code to} contains a path end
     * distance (a rail joint / segment boundary). {@code distances} is ascending.
     */
    private static boolean crossesBoundary(List<Double> distances, double from, double to) {
        if (from == to) return false;
        double low = Math.min(from, to);
        double high = Math.max(from, to);
        int lo = 0, hi = distances.size() - 1;
        int firstAboveLow = distances.size();
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            double value = distances.get(mid);
            if (value > low) {
                firstAboveLow = mid;
                hi = mid - 1;
            } else {
                lo = mid + 1;
            }
        }
        return firstAboveLow < distances.size() && distances.get(firstAboveLow) <= high;
    }
}
