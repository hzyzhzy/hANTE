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
    /**
     * 修复浮点精度问题导致的抖动（远坐标下轨道/列车抖动、乃至消失）。
     * <p>
     * 开启后 ANTE 自己的渲染改用「区块相对几何 + 相机相对矩阵」：顶点与矩阵里只保存
     * 小块数值，世界坐标的大数值始终留在 double 侧。同时兼容 YMTR 上游「距离现象修复」
     * （提交 80395926）那种把相机平移从 pose stack 里去掉的宿主。
     * <p>
     * 默认开启。若遇到个别光影/渲染异常可关闭，关闭后行为与 1.1.5 完全一致。
     */
    public static boolean precisionFix = true;
    /**
     * 是否用 Mixin 直接改写 MTR 自己列车渲染器里的 {@code matrices.translate(x, y, z)}。
     * <p>
     * 开启后远处列车不再抖动，但「坐在车上」时 MTR 给的 pose stack 与平时不同，
     * 改写平移列会把车厢推到错误位置（表现为上车后车厢模型消失）。
     * 因此默认关闭；若宿主本身已修好距离现象（YMTR 3.6.4），也不需要它。
     */
    public static boolean mixinMtrPrecision = false;
    public static boolean enableBbModelPreload = false;
    public static boolean experimentalLazyTrainModels = false;
    public static boolean experimentalLazyEyeCandyModels = false;
    public static boolean experimentalLazyRailModels = false;
    public static boolean translucentSort = true;

    public static boolean enableScriptDebugOverlay = false;

    public static boolean enableRail3D = true;
    public static boolean enableRailRender = true;
    public static boolean enableTrainRender = true;
    public static boolean enableTrainSound = true;
    public static boolean enableSmoke = true;
    public static boolean enableRolling = true;
    /** 列车视角惯性（弹簧-阻尼）：列车加减速/过弯时相机滞后晃动，类似真人头部。 */
    public static boolean enableCameraInertia = true;
    /** 惯性强度：稳态偏移 ≈ 加速度 × 本值 / 弹簧刚度。越大晃得越远。 */
    public static float cameraInertiaStrength = 0.2f;
    /** 弹簧刚度：越大回正越快、越"硬"（同时会压缩稳态偏移）。 */
    // 保持 70（用户确定不再改刚度）。CameraInertia 里的横向/纵向增益是按这个值配的 ——
    // 两者是倒数关系（稳态偏移 ∝ 增益 / 刚度），改这里就必须同步改那两个增益。
    public static float cameraInertiaStiffness = 70.0f;
    /** 阻尼：每秒速度保留比例。越大余晃越久，越小越快停住。 */
    public static float cameraInertiaDamping = 0.2f;
    /**
     * MTR4 同款列车摇晃（车辆振荡）：运行时车厢绕自身纵轴左右轻摇。
     * 默认开启，默认幅度 70%。
     */
    public static boolean enableTrainSway = true;
    /**
     * 摇晃幅度倍率：0.0 关闭摇晃效果，0.7 为默认幅度，最大 2.0。
     */
    public static float trainSwayMultiplier = 0.7f;
    /** 经过轨道节点（轨道分段边界）时是否产生一次明显的摇晃。 */
    public static boolean trainSwayRailNodes = true;
    /** 以随机时间间隔产生轻微摇晃的开关。 */
    public static boolean trainSwayRandom = true;
    /** 检测到有乘客上下车（车门开启）时加大摇晃幅度的开关。 */
    public static boolean trainSwayBoardingBoost = true;
    /** 上下车时额外增加的摇晃幅度（倍率，0.5 = 额外 +50%），与 trainSwayMultiplier 相加。 */
    public static float trainSwayBoardingBoostAmount = 0.5f;
    /**
     * 阴影贴图 pass 中跳过 ANTE 自己的轨道渲染与几何提交（GlStateTracker/drawRails/drawScheduler）。
     * RenderTrains.render 每帧会被主 pass 与 Iris 阴影 pass 各调用一次，这段开销大且在阴影 pass 里
     * 没有意义（阴影贴图只需 MTR 的列车几何）。**不影响 MTR 列车自身的渲染**，所以列车影子仍在。
     */
    public static boolean skipAnteRailRenderInShadowPass = true;
    public static int railDistanceRendererInterval = 5;
    public static int railDistanceRendererMaxDistanceSqr = 16 * 16;

    public static boolean useEditBoxSetRailRolling = true;

    public static boolean hideRidingTrain = false;

    public static final EyecandyScreenGroup eyecandyScreenGroup = new EyecandyScreenGroup();
    public static final RollAnglesListEntryGroup rollAnglesListEntryGroup = new RollAnglesListEntryGroup();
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
            mixinMtrPrecision = getOrDefault(configObject, "mixinMtrPrecision", JsonElement::getAsBoolean, false);
            enableBbModelPreload = getOrDefault(configObject, "enableBbModelPreload", JsonElement::getAsBoolean, false);
            experimentalLazyTrainModels = getOrDefault(configObject, "experimentalLazyTrainModels", JsonElement::getAsBoolean, false);
            experimentalLazyEyeCandyModels = getOrDefault(configObject, "experimentalLazyEyeCandyModels", JsonElement::getAsBoolean, false);
            experimentalLazyRailModels = getOrDefault(configObject, "experimentalLazyRailModels", JsonElement::getAsBoolean, false);
            translucentSort = getOrDefault(configObject, "translucentSort", JsonElement::getAsBoolean, false);
            enableScriptDebugOverlay = getOrDefault(configObject, "enableScriptDebugOverlay", JsonElement::getAsBoolean, false);
            enableRail3D = getOrDefault(configObject, "enableRail3D", JsonElement::getAsBoolean, true);
            enableRailRender = getOrDefault(configObject, "enableRailRender", JsonElement::getAsBoolean, true);
            enableTrainRender = getOrDefault(configObject, "enableTrainRender", JsonElement::getAsBoolean, true);
            enableTrainSound = getOrDefault(configObject, "enableTrainSound", JsonElement::getAsBoolean, true);
            enableSmoke = getOrDefault(configObject, "enableSmoke", JsonElement::getAsBoolean, true);
            hideRidingTrain = getOrDefault(configObject, "hideRidingTrain", JsonElement::getAsBoolean, false);
            enableRolling = getOrDefault(configObject, "enableRolling", JsonElement::getAsBoolean, true);
            enableCameraInertia = getOrDefault(configObject, "enableCameraInertia", JsonElement::getAsBoolean, true);
            cameraInertiaStrength = getOrDefault(configObject, "cameraInertiaStrength", JsonElement::getAsFloat, 0.2f);
            cameraInertiaStiffness = getOrDefault(configObject, "cameraInertiaStiffness", JsonElement::getAsFloat, 70.0f);
            cameraInertiaDamping = getOrDefault(configObject, "cameraInertiaDamping", JsonElement::getAsFloat, 0.2f);
            enableTrainSway = getOrDefault(configObject, "enableTrainSway", JsonElement::getAsBoolean, true);
            trainSwayMultiplier = getOrDefault(configObject, "trainSwayMultiplier", JsonElement::getAsFloat, 0.7f);
            if (Float.isNaN(trainSwayMultiplier) || trainSwayMultiplier < 0f) trainSwayMultiplier = 0f;
            if (trainSwayMultiplier > 2.0f) trainSwayMultiplier = 2.0f;
            trainSwayRailNodes = getOrDefault(configObject, "trainSwayRailNodes", JsonElement::getAsBoolean, true);
            trainSwayRandom = getOrDefault(configObject, "trainSwayRandom", JsonElement::getAsBoolean, true);
            trainSwayBoardingBoost = getOrDefault(configObject, "trainSwayBoardingBoost", JsonElement::getAsBoolean, true);
            trainSwayBoardingBoostAmount = getOrDefault(configObject, "trainSwayBoardingBoostAmount", JsonElement::getAsFloat, 0.5f);
            if (Float.isNaN(trainSwayBoardingBoostAmount) || trainSwayBoardingBoostAmount < 0f) trainSwayBoardingBoostAmount = 0f;
            if (trainSwayBoardingBoostAmount > 2.0f) trainSwayBoardingBoostAmount = 2.0f;
            skipAnteRailRenderInShadowPass = getOrDefault(configObject, "skipAnteRailRenderInShadowPass", JsonElement::getAsBoolean, true);
            useEditBoxSetRailRolling = getOrDefault(configObject, "useEditBoxSetRailRolling", JsonElement::getAsBoolean, true);
            railDistanceRendererInterval = getOrDefault(configObject, "railDistanceRendererInterval", JsonElement::getAsInt, 5);
            railDistanceRendererMaxDistanceSqr = getOrDefault(configObject, "railDistanceRendererMaxDistanceSqr", JsonElement::getAsInt, 16 * 16);

            eyecandyScreenGroup.init(configObject);
            directNodeScreenGroup.init(configObject);
            rollAnglesListEntryGroup.init(configObject);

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
                    ? (enableRail3D ? (ShadersModHandler.canInstance() ? 3 : 2) : 1)
                    : 0;
        }
    }

    public static boolean useRenderOptimization() {
        return enableOptimization && ShadersModHandler.canDrawWithBuffer();
    }

    public static void save() {
        try {
            if (path == null) return;
            JsonObject configObject = new JsonObject();
            configObject.addProperty("shaderCompatMode", !enableOptimization);
            configObject.addProperty("precisionFix", precisionFix);
            configObject.addProperty("mixinMtrPrecision", mixinMtrPrecision);
            configObject.addProperty("enableBbModelPreload", enableBbModelPreload);
            configObject.addProperty("experimentalLazyTrainModels", experimentalLazyTrainModels);
            configObject.addProperty("experimentalLazyEyeCandyModels", experimentalLazyEyeCandyModels);
            configObject.addProperty("experimentalLazyRailModels", experimentalLazyRailModels);
            configObject.addProperty("translucentSort", translucentSort);
            configObject.addProperty("enableScriptDebugOverlay", enableScriptDebugOverlay);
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
            configObject.addProperty("enableCameraInertia", enableCameraInertia);
            configObject.addProperty("cameraInertiaStrength", cameraInertiaStrength);
            configObject.addProperty("cameraInertiaStiffness", cameraInertiaStiffness);
            configObject.addProperty("cameraInertiaDamping", cameraInertiaDamping);
            configObject.addProperty("enableTrainSway", enableTrainSway);
            configObject.addProperty("trainSwayMultiplier", trainSwayMultiplier);
            configObject.addProperty("trainSwayRailNodes", trainSwayRailNodes);
            configObject.addProperty("trainSwayRandom", trainSwayRandom);
            configObject.addProperty("trainSwayBoardingBoost", trainSwayBoardingBoost);
            configObject.addProperty("trainSwayBoardingBoostAmount", trainSwayBoardingBoostAmount);
            configObject.addProperty("skipAnteRailRenderInShadowPass", skipAnteRailRenderInShadowPass);
            eyecandyScreenGroup.save(configObject);
            directNodeScreenGroup.save(configObject);
            rollAnglesListEntryGroup.save(configObject);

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
        // if (!unusedKeys.isEmpty()) {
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
            min = getOrDefault(configObject, "min", JsonElement::getAsFloat, min);
            max = getOrDefault(configObject, "max", JsonElement::getAsFloat, max);
            step = getOrDefault(configObject, "step", JsonElement::getAsInt, step);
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
