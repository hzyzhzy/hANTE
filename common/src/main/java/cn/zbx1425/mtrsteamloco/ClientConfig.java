package cn.zbx1425.mtrsteamloco;

import cn.zbx1425.mtrsteamloco.render.ShadersModHandler;
import cn.zbx1425.mtrsteamloco.data.ConfigResponder;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonArray;
import net.minecraft.client.Minecraft;
import me.shedaniel.clothconfig2.gui.entries.StringListEntry;
import me.shedaniel.clothconfig2.impl.builders.StringFieldBuilder;
import me.shedaniel.clothconfig2.api.AbstractConfigListEntry;
import me.shedaniel.clothconfig2.impl.builders.TextDescriptionBuilder;
import net.minecraft.network.chat.Component;
import net.minecraft.client.gui.screens.Screen;
import mtr.mappings.Text;
import me.shedaniel.clothconfig2.api.ConfigEntryBuilder;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Function;
import java.util.*;
import java.util.function.Consumer;
import java.util.function.Supplier;

public class ClientConfig {
    private static Path path;

    public static boolean enableOptimization = true;
    /** Enables normal maps and shader-free PBR shading when no shader pack is active. */
    /** Enables the procedural shader-free PBR/normal layer on standard block core shaders. */

    public static boolean precisionFix = true;

    public static boolean enableBbModelPreload = false;
    public static boolean experimentalLazyTrainModels = false;
    public static boolean experimentalLazyEyeCandyModels = false;
    public static boolean experimentalLazyRailModels = false;
    public static boolean enableBogieRotation = true;
    public static boolean translucentSort = true;

    public static boolean enableScriptDebugOverlay = false;

    public static boolean enableRailDeform = true;
    public static boolean enableRail3D = true;
    public static boolean enableRailRender = true;
    public static boolean enableTrainRender = true;
    /** Client-only suspension/snaking presentation adapted from CRH-HeXie. */
    public static boolean enableTrainHunting = true;
    /** 0 disables, 1 standard amplitudes, up to 2 for exaggerated display. */
    public static float trainHuntingIntensity = 1.0F;
      /** User-editable sampled speed-response curve for random hunting and event shocks, knots in km/h. */
      public static final float[] TRAIN_HUNTING_SPEED_KNOTS_KMH = {0F, 20F, 40F, 60F, 80F, 100F, 120F, 160F, 200F};
      public static final float[] DEFAULT_TRAIN_HUNTING_SPEED_CURVE =
              {0.00F, 0.00F, 0.03F, 0.08F, 0.18F, 0.36F, 0.58F, 0.86F, 1.00F};
    public static float[] trainHuntingSpeedCurve = DEFAULT_TRAIN_HUNTING_SPEED_CURVE.clone();
      /** Display-only directional gains; dynamics and virtual coupling stay intact. */
    public static float trainHuntingLateralScale = 1.0F;
    public static float trainHuntingLongitudinalScale = 1.0F;
    public static float trainHuntingVerticalScale = 1.0F;
    /** Multipliers on the equivalent secondary-suspension stiffness and damping. */
    public static float trainHuntingStiffnessScale = 1.0F;
    public static float trainHuntingDampingScale = 1.0F;
    /** Random lateral alignment excitation; peak speed in km/h and proportional falloff after the peak. */
    public static float trainHuntingRandomScale = 1.0F;
    public static float trainHuntingRandomPeakSpeed = 150.0F;
    public static float trainHuntingRandomFalloff = 0.65F;
    /** First-person camera follows hANTE carbody hunting; independent of MTR4 rail-roll camera. */
    public static boolean enableHuntingCamera = true;
    public static boolean enableTrainSound = true;
    public static boolean enableSmoke = true;
    public static boolean enableRolling = true;

    public static boolean enableSway = true;

    public static boolean enableTrainSway = false;

    public static float trainSwayMultiplier = 0.6f;

    public static boolean enableBoatSway = false;

    public static float boatSwayMultiplier = 0.5f;

    public static boolean enableCableCarSway = true;

    public static float cableCarSwayMultiplier = 0.7f;

    public static boolean enableAirplaneSway = false;

    public static float airplaneSwayMultiplier = 0.1f;

    public static boolean trainSwayRailNodes = true;

    public static boolean trainSwayRandom = true;

    public static boolean enableBoardingSway = true;

    public static float boardingSwayAmount = 0.3f;

    public static boolean skipAnteRailRenderInShadowPass = true;
    public static int railDistanceRendererInterval = 5;
    public static int railDistanceRendererMaxDistanceSqr = 16 * 16;

    public static boolean useEditBoxSetRailRolling = true;

    public static boolean hideRidingTrain = false;

    public static final EyecandyScreenGroup eyecandyScreenGroup = new EyecandyScreenGroup();
    public static final RollAnglesListEntryGroup rollAnglesListEntryGroup = new RollAnglesListEntryGroup();
    public static final RailHeightsListEntryGroup railHeightsListEntryGroup = new RailHeightsListEntryGroup();
    public static final Entry directNodeScreenGroup = new Entry("direct_node_screen", "rotation", 0, 180F, 180, 1, 1);

    private static Map<String, String> customConfigs = new HashMap<>();
    private static Map<String, ConfigResponder> customResponders = new HashMap<>();

    public static void load(Path path) {
        ClientConfig.path = path;
        if (!Files.exists(path)) {
            save();
        }
        try {
            JsonObject configObject = Main.JSON_PARSER.parse(Files.readString(path)).getAsJsonObject();
            enableOptimization = !getOrDefault(configObject, "shaderCompatMode", JsonElement::getAsBoolean, false);
            precisionFix = getOrDefault(configObject, "precisionFix", JsonElement::getAsBoolean, true);
            enableBbModelPreload = getOrDefault(configObject, "enableBbModelPreload", JsonElement::getAsBoolean, false);
            experimentalLazyTrainModels = getOrDefault(configObject, "experimentalLazyTrainModels", JsonElement::getAsBoolean, false);
            experimentalLazyEyeCandyModels = getOrDefault(configObject, "experimentalLazyEyeCandyModels", JsonElement::getAsBoolean, false);
            experimentalLazyRailModels = getOrDefault(configObject, "experimentalLazyRailModels", JsonElement::getAsBoolean, false);
            enableBogieRotation = getOrDefault(configObject, "enableBogieRotation", JsonElement::getAsBoolean, true);
            translucentSort = getOrDefault(configObject, "translucentSort", JsonElement::getAsBoolean, false);
            enableScriptDebugOverlay = getOrDefault(configObject, "enableScriptDebugOverlay", JsonElement::getAsBoolean, false);
            enableRailDeform = getOrDefault(configObject, "enableRailDeform", JsonElement::getAsBoolean, true);
            enableRail3D = getOrDefault(configObject, "enableRail3D", JsonElement::getAsBoolean, true);
            enableRailRender = getOrDefault(configObject, "enableRailRender", JsonElement::getAsBoolean, true);
            enableTrainRender = getOrDefault(configObject, "enableTrainRender", JsonElement::getAsBoolean, true);
            enableTrainSound = getOrDefault(configObject, "enableTrainSound", JsonElement::getAsBoolean, true);
            enableSmoke = getOrDefault(configObject, "enableSmoke", JsonElement::getAsBoolean, true);
            hideRidingTrain = getOrDefault(configObject, "hideRidingTrain", JsonElement::getAsBoolean, false);
            enableRolling = getOrDefault(configObject, "enableRolling", JsonElement::getAsBoolean, true);
            enableSway = getOrDefault(configObject, "enableSway", JsonElement::getAsBoolean, true);
            enableTrainSway = getOrDefault(configObject, "enableTrainSway", JsonElement::getAsBoolean, false);
            trainSwayMultiplier = clampSwayMultiplier(getOrDefault(configObject, "trainSwayMultiplier", JsonElement::getAsFloat, 0.6f));
            enableBoatSway = getOrDefault(configObject, "enableBoatSway", JsonElement::getAsBoolean, false);
            boatSwayMultiplier = clampSwayMultiplier(getOrDefault(configObject, "boatSwayMultiplier", JsonElement::getAsFloat, 0.5f));
            enableCableCarSway = getOrDefault(configObject, "enableCableCarSway", JsonElement::getAsBoolean, true);
            cableCarSwayMultiplier = clampSwayMultiplier(getOrDefault(configObject, "cableCarSwayMultiplier", JsonElement::getAsFloat, 0.7f));
            enableAirplaneSway = getOrDefault(configObject, "enableAirplaneSway", JsonElement::getAsBoolean, false);
            enableTrainHunting = getOrDefault(configObject, "enableTrainHunting", JsonElement::getAsBoolean, true);
            trainHuntingIntensity = clampSwayMultiplier(getOrDefault(configObject, "trainHuntingIntensity", JsonElement::getAsFloat, 1.0f));
            trainHuntingLateralScale = clampSwayMultiplier(getOrDefault(configObject, "trainHuntingLateralScale", JsonElement::getAsFloat, 1.0f));
            trainHuntingLongitudinalScale = clampSwayMultiplier(getOrDefault(configObject, "trainHuntingLongitudinalScale", JsonElement::getAsFloat, 1.0f));
            trainHuntingVerticalScale = clampSwayMultiplier(getOrDefault(configObject, "trainHuntingVerticalScale", JsonElement::getAsFloat, 1.0f));
            trainHuntingStiffnessScale = clampHuntingRange(getOrDefault(configObject, "trainHuntingStiffnessScale", JsonElement::getAsFloat, 1.0f), 0.5f, 2.0f);
            trainHuntingDampingScale = clampHuntingRange(getOrDefault(configObject, "trainHuntingDampingScale", JsonElement::getAsFloat, 1.0f), 0.5f, 2.0f);
            trainHuntingRandomScale = clampHuntingRange(getOrDefault(configObject, "trainHuntingRandomScale", JsonElement::getAsFloat, 1.0f), 0.0f, 2.0f);
            trainHuntingRandomPeakSpeed = clampHuntingRange(getOrDefault(configObject, "trainHuntingRandomPeakSpeed", JsonElement::getAsFloat, 150.0f), 60.0f, 300.0f);
            trainHuntingRandomFalloff = clampHuntingRange(getOrDefault(configObject, "trainHuntingRandomFalloff", JsonElement::getAsFloat, 0.65f), 0.0f, 1.0f);
            trainHuntingSpeedCurve = DEFAULT_TRAIN_HUNTING_SPEED_CURVE.clone();
            if (configObject.has("trainHuntingSpeedCurve") && configObject.get("trainHuntingSpeedCurve").isJsonArray()) {
                JsonArray curve = configObject.getAsJsonArray("trainHuntingSpeedCurve");
                for (int i = 0; i < trainHuntingSpeedCurve.length; i++) {
                    trainHuntingSpeedCurve[i] = clampHuntingCurve(getOrDefault(curve, i,
                            JsonElement::getAsFloat, DEFAULT_TRAIN_HUNTING_SPEED_CURVE[i]));
                }
            }
            enableHuntingCamera = getOrDefault(configObject, "enableHuntingCamera", JsonElement::getAsBoolean, true);
            int configRevision = getOrDefault(configObject, "configRevision", JsonElement::getAsInt, 0);
              if (configRevision < 1) {
                // Requested 1.2.4 defaults: legacy MTR4-style sway only for cable cars.
                enableSway = true;
                enableTrainSway = false;
                enableBoatSway = false;
                enableCableCarSway = true;
                enableAirplaneSway = false;
                enableTrainHunting = true;
                  enableHuntingCamera = true;
              }
              if (configRevision < 2) {
                  // The lateral model was rebuilt around independent noise, events and
                  // curve centrifugal response; old fixed-wavelength curve defaults no longer apply.
                  trainHuntingSpeedCurve = DEFAULT_TRAIN_HUNTING_SPEED_CURVE.clone();
              }
            airplaneSwayMultiplier = clampSwayMultiplier(getOrDefault(configObject, "airplaneSwayMultiplier", JsonElement::getAsFloat, 0.1f));
            trainSwayRailNodes = getOrDefault(configObject, "trainSwayRailNodes", JsonElement::getAsBoolean, true);
            trainSwayRandom = getOrDefault(configObject, "trainSwayRandom", JsonElement::getAsBoolean, true);
            enableBoardingSway = getOrDefault(configObject, "enableBoardingSway", JsonElement::getAsBoolean, true);
            boardingSwayAmount = clampSwayMultiplier(getOrDefault(configObject, "boardingSwayAmount", JsonElement::getAsFloat, 0.3f));
            skipAnteRailRenderInShadowPass = getOrDefault(configObject, "skipAnteRailRenderInShadowPass", JsonElement::getAsBoolean, true);
            useEditBoxSetRailRolling = getOrDefault(configObject, "useEditBoxSetRailRolling", JsonElement::getAsBoolean, true);
            railDistanceRendererInterval = getOrDefault(configObject, "railDistanceRendererInterval", JsonElement::getAsInt, 5);
            railDistanceRendererMaxDistanceSqr = getOrDefault(configObject, "railDistanceRendererMaxDistanceSqr", JsonElement::getAsInt, 16 * 16);

            eyecandyScreenGroup.init(configObject);
            directNodeScreenGroup.init(configObject);
            rollAnglesListEntryGroup.init(configObject);
            railHeightsListEntryGroup.init(configObject);

            customConfigs.clear();
            if (configObject.has("custom")) {
                JsonObject customObject = configObject.getAsJsonObject("custom");
                Set<Map.Entry<String, JsonElement>> entries = customObject.entrySet();
                for (Map.Entry<String, JsonElement> entry : entries) {
                    customConfigs.put(entry.getKey(), entry.getValue().getAsString());
                }
            }
        } catch (Exception ex) {
            Main.LOGGER.warn("Failed loading client config:", ex);
            save();
        }
    }

    private static <T> T getOrDefault(JsonObject jsonObject, String key, Function<JsonElement, T> getter, T defaultValue) {
        if (jsonObject == null) return defaultValue;
        if (jsonObject.has(key)) {
            return getter.apply(jsonObject.get(key));
        } else {
            return defaultValue;
        }
    }

    private static <T> T getOrDefault(JsonArray jsonArray, int index, Function<JsonElement, T> getter, T defaultValue) {
        if (jsonArray == null) return defaultValue;
        if (jsonArray.size() > index) {
            return getter.apply(jsonArray.get(index));
        } else {
            return defaultValue;
        }
    }

    public static int getRailRenderLevel() {
        if (!useRenderOptimization()) {
            return enableRailRender ? 1 : 0;
        } else {
            return enableRailRender
                    ? (enableRail3D ? (ShadersModHandler.canInstance() && !enableRailDeform ? 3 : 2) : 1)
                    : 0;
        }
    }

    public static boolean useRenderOptimization() {
        return enableOptimization && ShadersModHandler.canDrawWithBuffer();
    }

    private static float clampSwayMultiplier(float value) {
        if (Float.isNaN(value) || value < 0f) return 0f;
        return Math.min(value, 2.0f);
    }

    private static float clampHuntingCurve(float value) {
        if (Float.isNaN(value) || value < 0F) return 0F;
        return Math.min(value, 3.0F);
    }

    private static float clampHuntingRange(float value, float min, float max) {
        if (!Float.isFinite(value)) return min;
        return Math.max(min, Math.min(max, value));
    }

    public static void save() {
        try {
            if (path == null) return;
            JsonObject configObject = new JsonObject();
            configObject.addProperty("shaderCompatMode", !enableOptimization);
            configObject.addProperty("precisionFix", precisionFix);
            configObject.addProperty("enableBbModelPreload", enableBbModelPreload);
            configObject.addProperty("experimentalLazyTrainModels", experimentalLazyTrainModels);
            configObject.addProperty("experimentalLazyEyeCandyModels", experimentalLazyEyeCandyModels);
            configObject.addProperty("experimentalLazyRailModels", experimentalLazyRailModels);
            configObject.addProperty("enableBogieRotation", enableBogieRotation);
            configObject.addProperty("translucentSort", translucentSort);
            configObject.addProperty("enableScriptDebugOverlay", enableScriptDebugOverlay);
            configObject.addProperty("enableRailDeform", enableRailDeform);
            configObject.addProperty("enableRail3D", enableRail3D);
            configObject.addProperty("enableRailRender", enableRailRender);
            configObject.addProperty("enableTrainRender", enableTrainRender);
            configObject.addProperty("enableTrainSound", enableTrainSound);
            configObject.addProperty("enableSmoke", enableSmoke);
            configObject.addProperty("hideRidingTrain", hideRidingTrain);
            configObject.addProperty("useEditBoxSetRailRolling", useEditBoxSetRailRolling);
            configObject.addProperty("railDistanceRendererInterval", railDistanceRendererInterval);
            configObject.addProperty("railDistanceRendererMaxDistanceSqr", railDistanceRendererMaxDistanceSqr);
            configObject.addProperty("enableRolling", enableRolling);
            configObject.addProperty("enableSway", enableSway);
            configObject.addProperty("enableTrainSway", enableTrainSway);
            configObject.addProperty("enableTrainHunting", enableTrainHunting);
            configObject.addProperty("trainHuntingIntensity", trainHuntingIntensity);
            configObject.addProperty("trainHuntingLateralScale", trainHuntingLateralScale);
            configObject.addProperty("trainHuntingLongitudinalScale", trainHuntingLongitudinalScale);
              configObject.addProperty("trainHuntingVerticalScale", trainHuntingVerticalScale);
            configObject.addProperty("trainHuntingStiffnessScale", trainHuntingStiffnessScale);
            configObject.addProperty("trainHuntingDampingScale", trainHuntingDampingScale);
            configObject.addProperty("trainHuntingRandomScale", trainHuntingRandomScale);
            configObject.addProperty("trainHuntingRandomPeakSpeed", trainHuntingRandomPeakSpeed);
            configObject.addProperty("trainHuntingRandomFalloff", trainHuntingRandomFalloff);
            JsonArray huntingCurveJson = new JsonArray();
            for (float value : trainHuntingSpeedCurve) huntingCurveJson.add(clampHuntingCurve(value));
            configObject.add("trainHuntingSpeedCurve", huntingCurveJson);
            configObject.addProperty("enableHuntingCamera", enableHuntingCamera);
              configObject.addProperty("configRevision", 2);
            configObject.addProperty("trainSwayMultiplier", trainSwayMultiplier);
            configObject.addProperty("enableBoatSway", enableBoatSway);
            configObject.addProperty("boatSwayMultiplier", boatSwayMultiplier);
            configObject.addProperty("enableCableCarSway", enableCableCarSway);
            configObject.addProperty("cableCarSwayMultiplier", cableCarSwayMultiplier);
            configObject.addProperty("enableAirplaneSway", enableAirplaneSway);
            configObject.addProperty("airplaneSwayMultiplier", airplaneSwayMultiplier);
            configObject.addProperty("trainSwayRailNodes", trainSwayRailNodes);
            configObject.addProperty("trainSwayRandom", trainSwayRandom);
            configObject.addProperty("enableBoardingSway", enableBoardingSway);
            configObject.addProperty("boardingSwayAmount", boardingSwayAmount);
            configObject.addProperty("skipAnteRailRenderInShadowPass", skipAnteRailRenderInShadowPass);
            eyecandyScreenGroup.save(configObject);
            directNodeScreenGroup.save(configObject);
            rollAnglesListEntryGroup.save(configObject);
            railHeightsListEntryGroup.save(configObject);

            JsonObject customObject = new JsonObject();
            for (Map.Entry<String, String> entry : customConfigs.entrySet()) {
                customObject.addProperty(entry.getKey(), entry.getValue());
            }

            configObject.add("custom", customObject);

            Files.writeString(path, new GsonBuilder().setPrettyPrinting().create().toJson(configObject));
        } catch (Exception ex) {
            Main.LOGGER.warn("Failed loading client config:", ex);
        }
    }

    public static void load() {
        load(Minecraft.getInstance().gameDirectory.toPath().resolve("config").resolve("mtrsteamloco.json"));
    }

    public static void register(ConfigResponder responder) {
        responder.init(customConfigs);
        customResponders.put(responder.key(), responder);
    }

    public static String get(String key) {
        return customConfigs.get(key);
    }

    public static Map<String, String> getCustomConfigs() {
        return customConfigs;
    }

    public static void clearCustomResponders() {
        customResponders.clear();
    }

    public static List<AbstractConfigListEntry> getCustomConfigEntrys(ConfigEntryBuilder builder, Supplier<Screen> screenSupplier) {
        Set<String> keys = customConfigs.keySet();
        List<String> usedKeys = new ArrayList<>();
        List<String> unusedKeys = new ArrayList<>();
        for (String key : keys) {
            if (customResponders.containsKey(key)) {
                usedKeys.add(key);
            } else {
                unusedKeys.add(key);
            }
        }
        List<AbstractConfigListEntry> entries = new ArrayList<>();
        if (!usedKeys.isEmpty()) {
            entries.add(builder.startTextDescription(Text.translatable("gui.mtrsteamloco.config.client.custom_config.engaged")).build());
            for (String key : usedKeys) {
                entries.addAll(customResponders.get(key).getListEntries(customConfigs, builder, screenSupplier));
            }
        }

        if (false) {
            entries.add(builder.startTextDescription(Text.translatable("gui.mtrsteamloco.config.client.custom_config.untapped")).build());
            for (String key : unusedKeys) {
                entries.add(builder.startTextDescription(Text.literal(key + " : " + customConfigs.get(key))).build());
            };
        }
        return entries;
    }

    public static interface ConfigGroup {
        String key();
        void init(JsonObject configObject);
        void save(JsonObject configObject);
        void getListEntries(List<AbstractConfigListEntry> entries, ConfigEntryBuilder builder, Supplier<Screen> screenSupplier);
    }

    public static abstract class EntryGroup implements ConfigGroup {
        public final String key;
        public final Entry[] entries;

        public EntryGroup(String key, Entry... entries) {
            this.key = key;
            this.entries = entries;
        }

        @Override
        public String key() {
            return key;
        }

        @Override
        public void init(JsonObject configObject) {
            JsonObject entryObject = configObject.getAsJsonObject(key());
            if (entryObject == null) return;
            for (Entry entry : entries) {
                entry.init(entryObject);
            }
        }

        @Override
        public void save(JsonObject configObject) {
            JsonObject entryObject = new JsonObject();
            for (Entry entry : entries) {
                entry.save(entryObject);
            }
            configObject.add(key(), entryObject);
        }

        @Override
        public void getListEntries(List<AbstractConfigListEntry> entries, ConfigEntryBuilder builder, Supplier<Screen> screenSupplier) {
            for (Entry entry : this.entries) {
                entry.getListEntries(entries, builder, screenSupplier);
            }
        }
    }

    public static class RollAnglesListEntryGroup extends EntryGroup {
        public RollAnglesListEntryGroup() {
            super(
                "roll_angles_list_entry",
                new Entry("rotation", -20F, 20F, 80, 1, 2),
                new Entry("offset", 0F, 1F, 10000, 1, 2)
            );
        }
    }

    public static class RailHeightsListEntryGroup extends EntryGroup {
        public RailHeightsListEntryGroup() {
            super(
                "rail_heights_list_entry",
                new Entry("height", -8F, 8F, 16000, 1, 2)
            );
        }
    }

    public static class EyecandyScreenGroup extends EntryGroup {
        public EyecandyScreenGroup() {
            super(
                "eyecandy_screen",
                new Entry("translation", -1.0F, 1.0F, 40, 1, 3),
                new Entry("rotation", -180F, 180F, 36, 1, 3),
                new Entry("scale", -2.0F, 2.0F, 40, 1, 3)
            );
        }
    }

    public static class Entry implements ConfigGroup {
        public float defaultMin, defaultMax;
        public int defaultStep, defaultMode, quantity;

        public float min, max;
        public int step;
        public int[] modes;
        public String key, tooltipKey;

        public Entry(String key, float defaultMin, float defaultMax, int defaultStep, int defaultMode, int quantity) {
            this(key, key, defaultMin, defaultMax, defaultStep, defaultMode, quantity);
        }

        public Entry(String key, String tooltipKey, float defaultMin, float defaultMax, int defaultStep, int defaultMode, int quantity) {
            this.defaultMin = defaultMin;
            this.defaultMax = defaultMax;
            this.defaultStep = defaultStep;
            this.defaultMode = defaultMode;
            this.quantity = quantity;

            min = defaultMin;
            max = defaultMax;
            step = defaultStep;
            modes = new int[quantity];
            Arrays.fill(modes, defaultMode);
            this.key = key;
            this.tooltipKey = tooltipKey;
        }

        @Override
        public String key() {
            return key;
        }

        @Override
        public void init(JsonObject configObject) {
            JsonObject entryObject = configObject.getAsJsonObject(key);
            if (entryObject == null) return;
            min = getOrDefault(entryObject, "min", JsonElement::getAsFloat, min);
            max = getOrDefault(entryObject, "max", JsonElement::getAsFloat, max);
            step = getOrDefault(entryObject, "step", JsonElement::getAsInt, step);
            JsonArray modesArray = entryObject.getAsJsonArray("modes");
            if (modesArray == null) return;
            int [] modes = new int[quantity];
            for (int i = 0; i < quantity; i++) {
                modes[i] = getOrDefault(modesArray, i, JsonElement::getAsInt, defaultMode);
            }
            this.modes = modes;
        }

        @Override
        public void save(JsonObject configObject) {
            JsonObject entryObject = new JsonObject();
            entryObject.addProperty("min", min);
            entryObject.addProperty("max", max);
            entryObject.addProperty("step", step);
            JsonArray modesArray = new JsonArray();
            for (int i = 0; i < quantity; i++) {
                modesArray.add(modes[i]);
            }
            entryObject.add("modes", modesArray);
            configObject.add(key, entryObject);
        }

        @Override
        public void getListEntries(List<AbstractConfigListEntry> entries, ConfigEntryBuilder builder, Supplier<Screen> screenSupplier) {
            entries.add(
                builder.startFloatField(Text.translatable("gui.mtrsteamloco." + tooltipKey + ".min"), min)
                .setDefaultValue(defaultMin)
                .setSaveConsumer(value -> min = value)
                .build()
            );

            entries.add(
                builder.startFloatField(Text.translatable("gui.mtrsteamloco." + tooltipKey + ".max"), max)
                .setDefaultValue(defaultMax)
                .setSaveConsumer(value -> max = value)
                .build()
            );

            entries.add(
                builder.startIntField(Text.translatable("gui.mtrsteamloco." + tooltipKey + ".step"), step)
                .setDefaultValue(defaultStep)
                .setSaveConsumer(value -> step = value)
                .build()
            );
        }
    }
}
