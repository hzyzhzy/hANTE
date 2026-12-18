package cn.zbx1425.mtrsteamloco.data;

import cn.zbx1425.mtrsteamloco.ClientConfig;
import cn.zbx1425.mtrsteamloco.mixin.TrainAccessor;
import mtr.data.Train;
import mtr.data.TransportMode;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public final class TrainSway {
    private static final double FREQ = 0.006283185307179587;
    private static final double MIN_AMPLITUDE = 0.01;
    private static final double PERIOD_MS = 1000.0;
    private static final double BOARDING_DECAY_MS = 350.0;
    private static final double BOARDING_CUTOFF = 0.001;

    private TrainSway() {
    }

    public static final class Oscillation {
        private double amount;
        private double amplitude;
        private double scheduledAmplitude;
        private double time;
        private double lastRailPosition = Double.NaN;
        private double phaseOffsetMs = Math.random() * PERIOD_MS;

        void tick(double deltaMs) {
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

        public double getAmount() {
            return amount;
        }

        void reset() {
            amount = 0;
            amplitude = 0;
            scheduledAmplitude = 0;
            time = 0;
            lastRailPosition = Double.NaN;
        }
    }

    public static final class BoardingSway {
        private double amplitude;
        private double time;

        void trigger() {
            amplitude = 1.0;
            time = 0.0;
        }

        void tick(double deltaMs) {
            if (amplitude <= BOARDING_CUTOFF) {
                amplitude = 0;
                return;
            }
            time += deltaMs;
            amplitude *= Math.exp(-deltaMs / BOARDING_DECAY_MS);
        }

        double getAmount() {
            return amplitude == 0 ? 0 : amplitude * Math.sin(FREQ * time);
        }

        void reset() {
            amplitude = 0;
            time = 0;
        }
    }

    public static final class State {
        Oscillation[] cars = new Oscillation[0];
        BoardingSway[] boardingCars = new BoardingSway[0];
        final Set<UUID> lastRiders = new HashSet<>();
        boolean ridersInitialised = false;

        void ensureCars(int count) {
            if (cars.length == count) return;
            cars = new Oscillation[count];
            boardingCars = new BoardingSway[count];
            for (int i = 0; i < count; i++) {
                cars[i] = new Oscillation();
                boardingCars[i] = new BoardingSway();
            }
        }

        void reset() {
            for (Oscillation car : cars) car.reset();
            for (BoardingSway rock : boardingCars) rock.reset();
            ridersInitialised = false;
        }
    }

    private static boolean isSwayEnabled(TransportMode mode) {
        if (!ClientConfig.enableSway) return false;
        switch (mode) {
            case BOAT:
                return ClientConfig.enableBoatSway;
            case CABLE_CAR:
                return ClientConfig.enableCableCarSway;
            case AIRPLANE:
                return ClientConfig.enableAirplaneSway;
            case TRAIN:
            default:
                return ClientConfig.enableTrainSway;
        }
    }

    private static double getSwayMultiplier(TransportMode mode) {
        switch (mode) {
            case BOAT:
                return ClientConfig.boatSwayMultiplier;
            case CABLE_CAR:
                return ClientConfig.cableCarSwayMultiplier;
            case AIRPLANE:
                return ClientConfig.airplaneSwayMultiplier;
            case TRAIN:
            default:
                return ClientConfig.trainSwayMultiplier;
        }
    }

    public static float getSwayRadians(Train train, int carIndex) {
        if (train == null) return 0F;
        TransportMode mode = train.transportMode;
        if (!isSwayEnabled(mode)) return 0F;
        State state = ((TrainExtraSupplier) train).getSwayState();
        if (state == null) return 0F;
        if (carIndex < 0 || carIndex >= state.cars.length || carIndex >= state.boardingCars.length) return 0F;
        double degrees = state.cars[carIndex].getAmount() * getSwayMultiplier(mode);
        if (ClientConfig.enableBoardingSway) {
            degrees += state.boardingCars[carIndex].getAmount() * ClientConfig.boardingSwayAmount;
        }
        return (float) Math.toRadians(degrees);
    }

    public static void tick(Train train, float ticksElapsed) {
        if (train == null || ticksElapsed <= 0F || Float.isNaN(ticksElapsed)) return;
        int carCount = train.trainCars;
        if (carCount <= 0) return;
        State state = ((TrainExtraSupplier) train).getSwayState();
        if (state == null) return;
        TransportMode mode = train.transportMode;
        if (!isSwayEnabled(mode)) {
            state.reset();
            return;
        }
        state.ensureCars(carCount);
        double deltaMs = Math.min(ticksElapsed * 50.0, 250.0);

        try {
            Set<UUID> riders = ((TrainAccessor) train).getRidingEntities();
            if (riders != null) {
                if (!state.ridersInitialised) {
                    state.lastRiders.clear();
                    state.lastRiders.addAll(riders);
                    state.ridersInitialised = true;
                } else if (!riders.equals(state.lastRiders)) {
                    // MTR3 exposes riding players here; any set change is an actual board or alight event.
                    state.lastRiders.clear();
                    state.lastRiders.addAll(riders);
                    if (ClientConfig.enableBoardingSway) {
                        for (BoardingSway rock : state.boardingCars) rock.trigger();
                    }
                }
            }
        } catch (Throwable ignored) {
        }

        for (int i = 0; i < carCount; i++) {
            state.cars[i].tick(deltaMs);
            state.boardingCars[i].tick(deltaMs);
        }

        // MTR3 speed is blocks/tick; the MTR4 sway formulas expect blocks/ms.
        double speedMs = train.getSpeed() / 50.0;
        double rootSpeed = Math.sqrt(Math.max(0.0, speedMs));
        boolean fastEnough = speedMs * 1000.0 > 5.0;

        if (ClientConfig.trainSwayRandom && fastEnough) {
            double chance = Math.min(1.0, 0.01 * ticksElapsed);
            for (int i = 0; i < carCount; i++) {
                if (Math.random() < chance) {
                    state.cars[i].startOscillation(rootSpeed * Math.random());
                }
            }
        }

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
    }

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
