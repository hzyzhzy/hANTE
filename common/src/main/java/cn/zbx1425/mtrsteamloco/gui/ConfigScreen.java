package cn.zbx1425.mtrsteamloco.gui;

import cn.zbx1425.mtrsteamloco.ClientConfig;
import cn.zbx1425.mtrsteamloco.CustomResources;
import cn.zbx1425.mtrsteamloco.render.ShadersModHandler;
import me.shedaniel.clothconfig2.api.ConfigBuilder;
import me.shedaniel.clothconfig2.api.ConfigCategory;
import me.shedaniel.clothconfig2.api.ConfigEntryBuilder;
import me.shedaniel.clothconfig2.gui.entries.StringListEntry;
import me.shedaniel.clothconfig2.api.AbstractConfigListEntry;
import mtr.mappings.Text;
import net.minecraft.client.Minecraft;
#if MC_VERSION >= "12000"
#endif
import net.minecraft.client.gui.screens.Screen;

import java.util.List;

public final class ConfigScreen {

    public static Screen createScreen(Screen parent) {
        ConfigBuilder builder = ConfigBuilder.create()
                .setParentScreen(parent)
                .setTitle(Text.translatable("gui.mtrsteamloco.config.client.title"))
                .setDoesConfirmSave(false)
                .transparentBackground();
        ConfigEntryBuilder entryBuilder = builder.entryBuilder();
        ConfigCategory common = builder.getOrCreateCategory(
                Text.translatable("gui.mtrsteamloco.config.client.category.common")
        );

        ConfigCategory view = builder.getOrCreateCategory(
                Text.translatable("gui.mtrsteamloco.config.client.category.view")
        );

        ConfigCategory experimental = builder.getOrCreateCategory(
                Text.translatable("gui.mtrsteamloco.config.client.category.experimental")
        );
        experimental.addEntry(entryBuilder
                .startBooleanToggle(
                        Text.translatable("gui.mtrsteamloco.config.client.scriptdebugoverlay"),
                        ClientConfig.enableScriptDebugOverlay
                ).setSaveConsumer(checked -> ClientConfig.enableScriptDebugOverlay = checked).setDefaultValue(false).build()
        );


        experimental.addEntry(entryBuilder.startTextDescription(
                        Text.translatable("gui.mtrsteamloco.config.client.experimental_features")
                ).build()
        );
        experimental.addEntry(entryBuilder.startTextDescription(
                Text.translatable("gui.mtrsteamloco.config.client.category.experimental.memory")
        ).build());
        experimental.addEntry(entryBuilder
                .startBooleanToggle(
                        Text.translatable("gui.mtrsteamloco.config.client.lazy_train_models"),
                        ClientConfig.experimentalLazyTrainModels
                ).setTooltip(
                        Text.translatable("gui.mtrsteamloco.config.client.lazy_train_models.description")
                ).setSaveConsumer(checked -> {
                    boolean needReload = ClientConfig.experimentalLazyTrainModels != checked;
                    ClientConfig.experimentalLazyTrainModels = checked;
                    if (needReload) {
                        Minecraft.getInstance().execute(() -> Minecraft.getInstance().reloadResourcePacks());
                    }
                }).setDefaultValue(false).build()
        );
        experimental.addEntry(entryBuilder
                .startBooleanToggle(
                        Text.translatable("gui.mtrsteamloco.config.client.lazy_eyecandy_models"),
                        ClientConfig.experimentalLazyEyeCandyModels
                ).setTooltip(
                        Text.translatable("gui.mtrsteamloco.config.client.lazy_eyecandy_models.description")
                ).setSaveConsumer(checked -> {
                    boolean needReload = ClientConfig.experimentalLazyEyeCandyModels != checked;
                    ClientConfig.experimentalLazyEyeCandyModels = checked;
                    if (needReload) {
                        Minecraft.getInstance().execute(() -> Minecraft.getInstance().reloadResourcePacks());
                    }
                }).setDefaultValue(false).build()
        );
        experimental.addEntry(entryBuilder
                .startBooleanToggle(
                        Text.translatable("gui.mtrsteamloco.config.client.lazy_rail_models"),
                        ClientConfig.experimentalLazyRailModels
                ).setTooltip(
                        Text.translatable("gui.mtrsteamloco.config.client.lazy_rail_models.description")
                ).setSaveConsumer(checked -> {
                    boolean needReload = ClientConfig.experimentalLazyRailModels != checked;
                    ClientConfig.experimentalLazyRailModels = checked;
                    if (needReload) {
                        Minecraft.getInstance().execute(() -> Minecraft.getInstance().reloadResourcePacks());
                    }
                }).setDefaultValue(false).build()
        );

        view.addEntry(entryBuilder
                .startBooleanToggle(
                        Text.translatable("gui.mtrsteamloco.config.client.rolling"),
                        ClientConfig.enableRolling
                ).setSaveConsumer(checked -> ClientConfig.enableRolling = checked).setDefaultValue(true).build()
        );
        // ---- 列车视角惯性（弹簧-阻尼）----
        view.addEntry(entryBuilder
                .startBooleanToggle(
                        Text.translatable("gui.mtrsteamloco.config.client.camera_inertia"),
                        ClientConfig.enableCameraInertia
                ).setSaveConsumer(checked -> ClientConfig.enableCameraInertia = checked).setDefaultValue(true).build()
        );
        view.addEntry(entryBuilder
                .startIntSlider(
                        Text.translatable("gui.mtrsteamloco.config.client.camera_inertia_strength"),
                        Math.round(ClientConfig.cameraInertiaStrength * 10.0f), 0, 50
                ).setSaveConsumer(value -> ClientConfig.cameraInertiaStrength = value / 10.0f).setDefaultValue(2).build()
        );
        view.addEntry(entryBuilder
                .startIntSlider(
                        Text.translatable("gui.mtrsteamloco.config.client.camera_inertia_stiffness"),
                        Math.round(ClientConfig.cameraInertiaStiffness), 5, 100
                ).setSaveConsumer(value -> ClientConfig.cameraInertiaStiffness = value).setDefaultValue(70).build()
        );
        view.addEntry(entryBuilder
                .startIntSlider(
                        Text.translatable("gui.mtrsteamloco.config.client.camera_inertia_damping"),
                        Math.round(ClientConfig.cameraInertiaDamping * 100.0f), 5, 95
                ).setSaveConsumer(value -> ClientConfig.cameraInertiaDamping = value / 100.0f).setDefaultValue(20).build()
        );
        // ---- 列车摇晃（MTR4 同款车辆振荡）----
        view.addEntry(entryBuilder
                .startBooleanToggle(
                        Text.translatable("gui.mtrsteamloco.config.client.train_sway"),
                        ClientConfig.enableTrainSway
                ).setTooltip(Text.translatable("gui.mtrsteamloco.config.client.train_sway.tooltip"))
                .setSaveConsumer(checked -> ClientConfig.enableTrainSway = checked).setDefaultValue(true).build()
        );
        view.addEntry(entryBuilder
                .startIntSlider(
                        Text.translatable("gui.mtrsteamloco.config.client.train_sway_amplitude"),
                        Math.round(ClientConfig.trainSwayMultiplier * 100.0f), 0, 200
                ).setTooltip(Text.translatable("gui.mtrsteamloco.config.client.train_sway_amplitude.tooltip"))
                .setSaveConsumer(value -> ClientConfig.trainSwayMultiplier = value / 100.0f)
                .setDefaultValue(70).build()
        );
        view.addEntry(entryBuilder
                .startBooleanToggle(
                        Text.translatable("gui.mtrsteamloco.config.client.train_sway_rail_nodes"),
                        ClientConfig.trainSwayRailNodes
                ).setTooltip(Text.translatable("gui.mtrsteamloco.config.client.train_sway_rail_nodes.tooltip"))
                .setSaveConsumer(checked -> ClientConfig.trainSwayRailNodes = checked).setDefaultValue(true).build()
        );
        view.addEntry(entryBuilder
                .startBooleanToggle(
                        Text.translatable("gui.mtrsteamloco.config.client.train_sway_random"),
                        ClientConfig.trainSwayRandom
                ).setTooltip(Text.translatable("gui.mtrsteamloco.config.client.train_sway_random.tooltip"))
                .setSaveConsumer(checked -> ClientConfig.trainSwayRandom = checked).setDefaultValue(true).build()
        );
        view.addEntry(entryBuilder
                .startBooleanToggle(
                        Text.translatable("gui.mtrsteamloco.config.client.train_sway_boarding"),
                        ClientConfig.trainSwayBoardingBoost
                ).setTooltip(Text.translatable("gui.mtrsteamloco.config.client.train_sway_boarding.tooltip"))
                .setSaveConsumer(checked -> ClientConfig.trainSwayBoardingBoost = checked).setDefaultValue(true).build()
        );
        view.addEntry(entryBuilder
                .startIntSlider(
                        Text.translatable("gui.mtrsteamloco.config.client.train_sway_boarding_amount"),
                        Math.round(ClientConfig.trainSwayBoardingBoostAmount * 100.0f), 0, 200
                ).setTooltip(Text.translatable("gui.mtrsteamloco.config.client.train_sway_boarding_amount.tooltip"))
                .setSaveConsumer(value -> ClientConfig.trainSwayBoardingBoostAmount = value / 100.0f)
                .setDefaultValue(50).build()
        );
        experimental.addEntry(entryBuilder.startTextDescription(
                Text.translatable("gui.mtrsteamloco.config.client.category.experimental.distance")
        ).build());
        experimental.addEntry(entryBuilder
                .startBooleanToggle(
                        Text.translatable("gui.mtrsteamloco.config.client.precisionfix"),
                        ClientConfig.precisionFix
                ).setTooltip(Text.translatable("gui.mtrsteamloco.config.client.precisionfix.tooltip"))
                .setSaveConsumer(checked -> {
                    boolean needReload = ClientConfig.precisionFix != checked;
                    ClientConfig.precisionFix = checked;
                    if (needReload) {
                        // 轨道几何的烘焙坐标系变了，必须整批重建
                        ClientConfig.save();
                        cn.zbx1425.mtrsteamloco.MainClient.railRenderDispatcher.clearRail();
                        Minecraft.getInstance().levelRenderer.allChanged();
                    }
                }).setDefaultValue(true).build()
        );
        experimental.addEntry(entryBuilder
                .startBooleanToggle(
                        Text.translatable("gui.mtrsteamloco.config.client.mixinmtrprecision"),
                        ClientConfig.mixinMtrPrecision
                ).setTooltip(Text.translatable("gui.mtrsteamloco.config.client.mixinmtrprecision.tooltip"))
                .setSaveConsumer(checked -> {
                    ClientConfig.mixinMtrPrecision = checked;
                    ClientConfig.save();
                }).setDefaultValue(false).build()
        );
        common.addEntry(entryBuilder
                .startBooleanToggle(
                        Text.translatable("gui.mtrsteamloco.config.client.hideridingtrain"),
                        ClientConfig.hideRidingTrain
                ).setSaveConsumer(checked -> ClientConfig.hideRidingTrain = checked).setDefaultValue(false).build()
        );
        if (!ShadersModHandler.canDrawWithBuffer()) {
            common.addEntry(entryBuilder.startTextDescription(
                    Text.literal("gui.mtrsteamloco.config.client.shaderactive")
            ).build());
        }
        common.addEntry(entryBuilder
                .startBooleanToggle(
                        Text.translatable("gui.mtrsteamloco.config.client.rail3d"),
                        ClientConfig.enableRail3D
                ).setSaveConsumer(checked -> {
                    boolean needReload = ClientConfig.enableRail3D != checked;
                    ClientConfig.enableRail3D = checked;
                    if (needReload) {
                        Minecraft.getInstance().levelRenderer.allChanged();
                    }
                }).setDefaultValue(true).build()
        );
        common.addEntry(entryBuilder.startTextDescription(
                        Text.translatable("gui.mtrsteamloco.config.client.rail3d.description")
                ).build()
        );
        common.addEntry(entryBuilder
                .startBooleanToggle(
                        Text.translatable("gui.mtrsteamloco.config.client.preloadbbmodel"),
                        ClientConfig.enableBbModelPreload
                ).setSaveConsumer(checked -> {
                    boolean needReload = ClientConfig.enableBbModelPreload != checked;
                    ClientConfig.enableBbModelPreload = checked;
                    if (needReload) {
                        Minecraft.getInstance().execute(() -> Minecraft.getInstance().reloadResourcePacks());
                    }
                }).setDefaultValue(false).build()
        );
        common.addEntry(entryBuilder.startTextDescription(
                        Text.translatable("gui.mtrsteamloco.config.client.preloadbbmodel.description")
                ).build()
        );


        common.addEntry(entryBuilder.startTextDescription(
                        Text.translatable("gui.mtrsteamloco.config.client.category.misc")
                ).build()
        );
        common.addEntry(entryBuilder
                .startBooleanToggle(
                        Text.translatable("gui.mtrsteamloco.config.client.translucentsort"),
                        ClientConfig.translucentSort
                ).setTooltip(
                        Text.translatable("gui.mtrsteamloco.config.client.translucentsort.description")
                ).setSaveConsumer(checked -> ClientConfig.translucentSort = checked).setDefaultValue(true).build()
        );
        common.addEntry(entryBuilder
                .startBooleanToggle(
                        Text.translatable("gui.mtrsteamloco.config.client.shadercompat"),
                        ClientConfig.enableOptimization
                ).setSaveConsumer(checked -> ClientConfig.enableOptimization = checked).setDefaultValue(true).build()
        );
        common.addEntry(entryBuilder
                .startBooleanToggle(
                        Text.translatable("gui.mtrsteamloco.config.client.trainrender"),
                        ClientConfig.enableTrainRender
                ).setSaveConsumer(checked -> {
                    ClientConfig.enableTrainRender = checked;
                    CustomResources.resetComponents();
                }).setDefaultValue(true).build()
        );
        common.addEntry(entryBuilder
                .startBooleanToggle(
                        Text.translatable("gui.mtrsteamloco.config.client.trainsound"),
                        ClientConfig.enableTrainSound
                ).setSaveConsumer(checked -> {
                    ClientConfig.enableTrainSound = checked;
                    CustomResources.resetComponents();
                }).setDefaultValue(true).build()
        );
        common.addEntry(entryBuilder
                .startBooleanToggle(
                        Text.translatable("gui.mtrsteamloco.config.client.railrender"),
                        ClientConfig.enableRailRender
                ).setSaveConsumer(checked -> ClientConfig.enableRailRender = checked).setDefaultValue(true).build()
        );
        common.addEntry(entryBuilder
                .startBooleanToggle(
                        Text.translatable("gui.mtrsteamloco.config.client.slsmoke"),
                        ClientConfig.enableSmoke
                ).setSaveConsumer(checked -> ClientConfig.enableSmoke = checked).setDefaultValue(true).build()
        );


        common.addEntry(entryBuilder
                .startIntField(
                        Text.translatable("gui.mtrsteamloco.config.client.rail_distance_renderer_interval"),
                        ClientConfig.railDistanceRendererInterval
                ).setSaveConsumer(value -> ClientConfig.railDistanceRendererInterval = value).setDefaultValue(5).build()
        );
        common.addEntry(entryBuilder
                .startIntField(
                        Text.translatable("gui.mtrsteamloco.config.client.rail_distance_renderer_max_distance_sqr"),
                        (int) Math.round(Math.sqrt(ClientConfig.railDistanceRendererMaxDistanceSqr))
                ).setSaveConsumer(value -> ClientConfig.railDistanceRendererMaxDistanceSqr = value * value).setDefaultValue(16).build()
        );

        List<AbstractConfigListEntry> customConfigs = ClientConfig.getCustomConfigEntrys(entryBuilder, () -> ConfigScreen.createScreen(parent));
        if (!customConfigs.isEmpty()) {
            
            for (AbstractConfigListEntry entry : customConfigs) {
                common.addEntry(entry);
            }
        }

        builder.setSavingRunnable(ClientConfig::save);
        return builder.build();
    }
}