package cn.zbx1425.mtrsteamloco.data;

import cn.zbx1425.mtrsteamloco.ClientConfig;
import cn.zbx1425.mtrsteamloco.mixin.TrainAccessor;
import mtr.data.Train;
import mtr.data.TransportMode;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * MTR4-style vehicle oscillation (“列车摇晃”): the whole carriage gently rocks
 * around its longitudinal axis while the train is running.
 *
 * <p>The base algorithm is ported from MTR 4's {@code org.mtr.mod.client.Oscillation} /
 * {@code VehicleExtension.simulate}:
 * <ul>
 *   <li>random sway at random intervals while running above 5 m/s;</li>
 *   <li>a stronger sway when crossing a rail joint / path boundary (rail node);</li>
 *   <li>amplitude ramps at 1/5000 per ms, decays with a 2 s time constant below 0.01;</li>
 *   <li>1 s period ({@code 2π/1000 ms}); airplanes do not sway.</li>
 * </ul>
 *
 * <p>hANTE additions:
 * <ul>
 *   <li>each carriage gets a random phase offset so cars do not rock in lockstep;</li>
 *   <li>a separate “boarding / alighting” boost triggered by actual passenger changes:
 *       MTR 3 tracks riding players in {@code Train.ridingEntities}; a UUID appearing
 *       (boarding) or disappearing (alighting) pushes the oscillation to a visible level
 *       and adds {@link ClientConfig#trainSwayBoardingBoostAmount} to the multiplier for
 *       a short decay period. Doors merely opening does not trigger it;</li>
 *   <li>the rail-node sway and the random-interval sway can each be switched off.</li>
 * </ul>
 *
 * <p>MTR 3 stores speed in blocks/tick while MTR 4 stores it in blocks/ms, so
 * {@code speedMs = speedTick / 50} before applying the same formulas.
 */
public final class TrainSway {

    /** MTR 4: {@code 0.006283185307179587} = 2π / 1000. */
    private static final double FREQ = 0.006283185307179587;
    /** Below this amplitude the oscillation snaps to rest, as in MTR 4. */
    private static final double MIN_AMPLITUDE = 0.01;
    /** One sway period in milliseconds (2π / FREQ). */
    private static final double PERIOD_MS = 1000.0;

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
        /** Random phase in milliseconds so adjacent carriages never sway in lockstep. */
        private double phaseOffsetMs = Math.random() * PERIOD_MS;

        void tick(double deltaMs) {
            if (!enabled) return;
            time += deltaMs;
            amount = amplitude * Math.sin(FREQ * (time + phaseOffsetMs));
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

        /**
         * Push the carriage into a visible sway while passengers board or alight.
         * Ramps the target amplitude up and gives the amplitude an immediate floor so the
         * rocking is noticeable quickly; afterwards the normal decay takes over.
         */
        public void startBoardingSway(double scheduled, double initialAmplitude) {
            if (scheduled > scheduledAmplitude) scheduledAmplitude = scheduled;
            double floor = Math.max(MIN_AMPLITUDE, initialAmplitude);
            if (amplitude < floor) amplitude = floor;
            if (time == 0 && amplitude <= floor) {
                // fresh from rest: randomise the phase so cars start out of sync
                phaseOffsetMs = Math.random() * PERIOD_MS;
            }
        }

        /** Current roll in degrees (before the user multiplier). */
        public double getAmount() {
            return enabled ? amount : 0;
        }
    }

    /** Per-train sway state, stored on the train through {@link TrainExtraSupplier}. */
    public static final class State {
        Oscillation[] cars = new Oscillation[0];
        /** 0..1 envelope triggered by actual boarding / alighting events and then decaying. */
        double boardingActivity = 0.0;
        /** Snapshot of {@code Train.ridingEntities} on the previous update. */
        final Set<UUID> lastRiders = new HashSet<>();
        boolean ridersInitialised = false;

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
        double multiplier = ClientConfig.trainSwayMultiplier;
        if (ClientConfig.trainSwayBoardingBoost) {
            multiplier += ClientConfig.trainSwayBoardingBoostAmount * state.boardingActivity;
        }
        double degrees = cars[carIndex].getAmount() * multiplier;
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

        // ---- actual boarding / alighting detection ----
        // MTR 3 stores the riding players' UUIDs in Train.ridingEntities (the same set that
        // VehicleRidingClient updates). A UUID appearing = a passenger boarded; a UUID
        // disappearing = a passenger alighted. Merely opening the doors does not trigger this.
        state.boardingActivity *= Math.exp(-deltaMs / 1800.0);
        try {
            Set<UUID> riders = ((TrainAccessor) train).getRidingEntities();
            if (riders != null) {
                if (!state.ridersInitialised) {
                    state.lastRiders.clear();
                    state.lastRiders.addAll(riders);
                    state.ridersInitialised = true;
                } else if (!riders.equals(state.lastRiders)) {
                    boolean changed = false;
                    for (UUID id : riders) {
                        if (!state.lastRiders.contains(id)) {
                            changed = true; // boarded
                            break;
                        }
                    }
                    if (!changed) {
                        for (UUID id : state.lastRiders) {
                            if (!riders.contains(id)) {
                                changed = true; // alighted
                                break;
                            }
                        }
                    }
                    state.lastRiders.clear();
                    state.lastRiders.addAll(riders);
                    if (changed && ClientConfig.trainSwayBoardingBoost) {
                        state.boardingActivity = 1.0;
                    }
                }
            }
        } catch (Throwable ignored) {
            // ridingEntities is optional: keep the previous activity state if unavailable.
        }
        if (state.boardingActivity < 0.002) state.boardingActivity = 0.0;

        for (int i = 0; i < carCount; i++) {
            state.cars[i].tick(deltaMs);
        }

        // MTR 3 speed is blocks/tick; MTR 4 formulas expect blocks/ms (50 ms per tick).
        double speedMs = train.getSpeed() / 50.0;
        double rootSpeed = Math.sqrt(Math.max(0.0, speedMs));
        boolean fastEnough = speedMs * 1000.0 > 5.0;

        // ---- random-interval sway while cruising ----
        if (ClientConfig.trainSwayRandom && fastEnough) {
            // 1% chance per tick per carriage (MTR 4); scaled for fractional ticks.
            double chance = Math.min(1.0, 0.01 * ticksElapsed);
            for (int i = 0; i < carCount; i++) {
                if (Math.random() < chance) {
                    state.cars[i].startOscillation(rootSpeed * Math.random());
                }
            }
        }

        // ---- rail-node / run-off sway when crossing a path boundary ----
        if (ClientConfig.trainSwayRailNodes) {
            double railProgress = train.getRailProgress();
            boolean reversed = train.isReversed();
            double spacing = train.spacing;
            List<Double> distances;
            try {
                distances = ((TrainAccessor) train).getDistances();
            } catch (Throwable ignored) {
                distances = null;
            }
            for (int i = 0; i < carCount; i++) {
                Oscillation car = state.cars[i];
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

        // ---- extra sway while passengers board / alight ----
        if (ClientConfig.trainSwayBoardingBoost && state.boardingActivity > 0.02) {
            double activity = state.boardingActivity;
            double scheduled = 0.55 + 0.45 * activity;
            double initial = 0.25 + 0.35 * activity;
            for (int i = 0; i < carCount; i++) {
                state.cars[i].startBoardingSway(scheduled, initial);
            }
        }
    }

    /**
     * Whether the interval between {@code from} and {@code to} contains a path end
     * distance (a rail node / segment boundary). {@code distances} is ascending.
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
