package cn.zbx1425.mtrsteamloco.gui;

import cn.zbx1425.mtrsteamloco.ClientConfig;
import cn.zbx1425.mtrsteamloco.CustomResources;
import cn.zbx1425.mtrsteamloco.render.ShadersModHandler;
import me.shedaniel.clothconfig2.api.ConfigBuilder;
import me.shedaniel.clothconfig2.api.ConfigCategory;
import me.shedaniel.clothconfig2.api.ConfigEntryBuilder;
import me.shedaniel.clothconfig2.api.Requirement;
import me.shedaniel.clothconfig2.gui.entries.BooleanListEntry;
import me.shedaniel.clothconfig2.gui.entries.StringListEntry;
import me.shedaniel.clothconfig2.api.AbstractConfigListEntry;
import mtr.mappings.Text;
import net.minecraft.ChatFormatting;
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
        ConfigCategory debug = builder.getOrCreateCategory(
                Text.translatable("gui.mtrsteamloco.config.client.category.debug")
        );
        debug.addEntry(entryBuilder
                .startBooleanToggle(
                        Text.translatable("gui.mtrsteamloco.config.client.scriptdebugoverlay"),
                        ClientConfig.enableScriptDebugOverlay
                ).setSaveConsumer(checked -> ClientConfig.enableScriptDebugOverlay = checked).setDefaultValue(false).build()
        );

        experimental.addEntry(entryBuilder.startTextDescription(
                Text.translatable("gui.mtrsteamloco.config.client.bogie_section")
                        .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD)
        ).build());
        experimental.addEntry(entryBuilder
                .startBooleanToggle(
                        Text.translatable("gui.mtrsteamloco.config.client.bogie_rotation"),
                        ClientConfig.enableBogieRotation
                ).setTooltip(
                        Text.translatable("gui.mtrsteamloco.config.client.bogie_rotation.tooltip")
                ).setSaveConsumer(checked -> ClientConfig.enableBogieRotation = checked)
                .setDefaultValue(true).build()
        );
        experimental.addEntry(entryBuilder.startTextDescription(
                Text.translatable("gui.mtrsteamloco.config.client.category.experimental.memory")
                        .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD)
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

        view.addEntry(entryBuilder.startTextDescription(
                Text.translatable("gui.mtrsteamloco.config.client.rolling_section")
                        .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD)
        ).build());
        view.addEntry(entryBuilder
                .startBooleanToggle(
                        Text.translatable("gui.mtrsteamloco.config.client.rolling"),
                        ClientConfig.enableRolling
                ).setSaveConsumer(checked -> ClientConfig.enableRolling = checked).setDefaultValue(true).build()
        );

        view.addEntry(entryBuilder.startTextDescription(
                Text.translatable("gui.mtrsteamloco.config.client.hunting_section")
                        .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD)
        ).build());
        BooleanListEntry huntingToggle = entryBuilder
                .startBooleanToggle(Text.translatable("gui.mtrsteamloco.config.client.train_hunting"),
                        ClientConfig.enableTrainHunting)
                .setTooltip(Text.translatable("gui.mtrsteamloco.config.client.train_hunting.tooltip"))
                .setSaveConsumer(checked -> ClientConfig.enableTrainHunting = checked)
                .setDefaultValue(true).build();
        view.addEntry(huntingToggle);
        view.addEntry(entryBuilder
                .startIntSlider(Text.translatable("gui.mtrsteamloco.config.client.train_hunting_amplitude"),
                        Math.round(ClientConfig.trainHuntingIntensity * 100.0f), 0, 200)
                .setTooltip(Text.translatable("gui.mtrsteamloco.config.client.train_hunting_amplitude.tooltip"))
                .setSaveConsumer(value -> ClientConfig.trainHuntingIntensity = value / 100.0f)
                .setDisplayRequirement(Requirement.isTrue(huntingToggle))
                .setDefaultValue(100).build());
        view.addEntry(entryBuilder
                .startIntSlider(Text.translatable("gui.mtrsteamloco.config.client.train_hunting_lateral"),
                        Math.round(ClientConfig.trainHuntingLateralScale * 100.0f), 0, 200)
                .setTooltip(Text.translatable("gui.mtrsteamloco.config.client.train_hunting_lateral.tooltip"))
                .setSaveConsumer(value -> ClientConfig.trainHuntingLateralScale = value / 100.0f)
                .setDisplayRequirement(Requirement.isTrue(huntingToggle))
                .setDefaultValue(100).build());
        view.addEntry(entryBuilder
                .startIntSlider(Text.translatable("gui.mtrsteamloco.config.client.train_hunting_longitudinal"),
                        Math.round(ClientConfig.trainHuntingLongitudinalScale * 100.0f), 0, 200)
                .setTooltip(Text.translatable("gui.mtrsteamloco.config.client.train_hunting_longitudinal.tooltip"))
                  .setSaveConsumer(value -> ClientConfig.trainHuntingLongitudinalScale = value / 100.0f)
                  .setDisplayRequirement(Requirement.isTrue(huntingToggle))
                  .setDefaultValue(100).build());
          view.addEntry(entryBuilder
                  .startIntSlider(Text.translatable("gui.mtrsteamloco.config.client.train_hunting_vertical"),
                          Math.round(ClientConfig.trainHuntingVerticalScale * 100.0f), 0, 200)
                  .setTooltip(Text.translatable("gui.mtrsteamloco.config.client.train_hunting_vertical.tooltip"))
                  .setSaveConsumer(value -> ClientConfig.trainHuntingVerticalScale = value / 100.0f)
                  .setDisplayRequirement(Requirement.isTrue(huntingToggle))
                  .setDefaultValue(100).build());
        view.addEntry(entryBuilder
                .startIntSlider(Text.translatable("gui.mtrsteamloco.config.client.train_hunting_stiffness"),
                        Math.round(ClientConfig.trainHuntingStiffnessScale * 100.0f), 50, 200)
                .setTooltip(Text.translatable("gui.mtrsteamloco.config.client.train_hunting_stiffness.tooltip"))
                .setSaveConsumer(value -> ClientConfig.trainHuntingStiffnessScale = value / 100.0f)
                .setDisplayRequirement(Requirement.isTrue(huntingToggle))
                .setDefaultValue(100).build());
        view.addEntry(entryBuilder
                .startIntSlider(Text.translatable("gui.mtrsteamloco.config.client.train_hunting_damping"),
                        Math.round(ClientConfig.trainHuntingDampingScale * 100.0f), 50, 200)
                .setTooltip(Text.translatable("gui.mtrsteamloco.config.client.train_hunting_damping.tooltip"))
                .setSaveConsumer(value -> ClientConfig.trainHuntingDampingScale = value / 100.0f)
                .setDisplayRequirement(Requirement.isTrue(huntingToggle))
                .setDefaultValue(100).build());
        view.addEntry(entryBuilder
                .startIntSlider(Text.translatable("gui.mtrsteamloco.config.client.train_hunting_random"),
                        Math.round(ClientConfig.trainHuntingRandomScale * 100.0f), 0, 200)
                .setTooltip(Text.translatable("gui.mtrsteamloco.config.client.train_hunting_random.tooltip"))
                .setSaveConsumer(value -> ClientConfig.trainHuntingRandomScale = value / 100.0f)
                .setDisplayRequirement(Requirement.isTrue(huntingToggle))
                .setDefaultValue(100).build());
        view.addEntry(entryBuilder
                .startIntSlider(Text.translatable("gui.mtrsteamloco.config.client.train_hunting_random_peak_speed",
                                Math.round(ClientConfig.trainHuntingRandomPeakSpeed)),
                        Math.round(ClientConfig.trainHuntingRandomPeakSpeed), 60, 300)
                .setTooltip(Text.translatable("gui.mtrsteamloco.config.client.train_hunting_random_peak_speed.tooltip"))
                .setSaveConsumer(value -> ClientConfig.trainHuntingRandomPeakSpeed = value)
                .setDisplayRequirement(Requirement.isTrue(huntingToggle))
                .setDefaultValue(150).build());
        view.addEntry(entryBuilder
                .startIntSlider(Text.translatable("gui.mtrsteamloco.config.client.train_hunting_random_falloff",
                                Math.round(ClientConfig.trainHuntingRandomFalloff * 100.0f)),
                        Math.round(ClientConfig.trainHuntingRandomFalloff * 100.0f), 0, 100)
                .setTooltip(Text.translatable("gui.mtrsteamloco.config.client.train_hunting_random_falloff.tooltip"))
                .setSaveConsumer(value -> ClientConfig.trainHuntingRandomFalloff = value / 100.0f)
                .setDisplayRequirement(Requirement.isTrue(huntingToggle))
                .setDefaultValue(65).build());
        view.addEntry(entryBuilder
                .startBooleanToggle(Text.translatable("gui.mtrsteamloco.config.client.hunting_camera"),
                        ClientConfig.enableHuntingCamera)
                .setTooltip(Text.translatable("gui.mtrsteamloco.config.client.hunting_camera.tooltip"))
                .setSaveConsumer(checked -> ClientConfig.enableHuntingCamera = checked)
                .setDisplayRequirement(Requirement.isTrue(huntingToggle))
                .setDefaultValue(true).build());

        BooleanListEntry swayMasterToggle = entryBuilder
                .startBooleanToggle(
                        Text.translatable("gui.mtrsteamloco.config.client.sway_master"),
                        ClientConfig.enableSway
                ).setTooltip(Text.translatable("gui.mtrsteamloco.config.client.sway_master.tooltip"))
                .setSaveConsumer(checked -> ClientConfig.enableSway = checked).setDefaultValue(true).build();
        BooleanListEntry trainSwayToggle = entryBuilder
                .startBooleanToggle(
                        Text.translatable("gui.mtrsteamloco.config.client.train_sway"),
                        ClientConfig.enableTrainSway
                ).setTooltip(Text.translatable("gui.mtrsteamloco.config.client.train_sway.tooltip"))
                .setSaveConsumer(checked -> ClientConfig.enableTrainSway = checked)
                .setDisplayRequirement(Requirement.isTrue(swayMasterToggle))
                .setDefaultValue(false).build();
        BooleanListEntry boatSwayToggle = entryBuilder
                .startBooleanToggle(
                        Text.translatable("gui.mtrsteamloco.config.client.boat_sway"),
                        ClientConfig.enableBoatSway
                ).setTooltip(Text.translatable("gui.mtrsteamloco.config.client.boat_sway.tooltip"))
                .setSaveConsumer(checked -> ClientConfig.enableBoatSway = checked)
                .setDisplayRequirement(Requirement.isTrue(swayMasterToggle))
                .setDefaultValue(false).build();
        BooleanListEntry cableCarSwayToggle = entryBuilder
                .startBooleanToggle(
                        Text.translatable("gui.mtrsteamloco.config.client.cable_car_sway"),
                        ClientConfig.enableCableCarSway
                ).setTooltip(Text.translatable("gui.mtrsteamloco.config.client.cable_car_sway.tooltip"))
                .setSaveConsumer(checked -> ClientConfig.enableCableCarSway = checked)
                .setDisplayRequirement(Requirement.isTrue(swayMasterToggle))
                .setDefaultValue(true).build();
        BooleanListEntry airplaneSwayToggle = entryBuilder
                .startBooleanToggle(
                        Text.translatable("gui.mtrsteamloco.config.client.airplane_sway"),
                        ClientConfig.enableAirplaneSway
                ).setTooltip(Text.translatable("gui.mtrsteamloco.config.client.airplane_sway.tooltip"))
                .setSaveConsumer(checked -> ClientConfig.enableAirplaneSway = checked)
                .setDisplayRequirement(Requirement.isTrue(swayMasterToggle))
                .setDefaultValue(false).build();
        BooleanListEntry boardingSwayToggle = entryBuilder
                .startBooleanToggle(
                        Text.translatable("gui.mtrsteamloco.config.client.boarding_sway"),
                        ClientConfig.enableBoardingSway
                ).setTooltip(Text.translatable("gui.mtrsteamloco.config.client.boarding_sway.tooltip"))
                .setSaveConsumer(checked -> ClientConfig.enableBoardingSway = checked)
                .setDisplayRequirement(Requirement.isTrue(swayMasterToggle))
                .setDefaultValue(true).build();
        Requirement anyVehicleSway = Requirement.all(
                Requirement.isTrue(swayMasterToggle),
                Requirement.any(
                        Requirement.isTrue(trainSwayToggle),
                        Requirement.isTrue(boatSwayToggle),
                        Requirement.isTrue(cableCarSwayToggle),
                        Requirement.isTrue(airplaneSwayToggle)
                )
        );

        view.addEntry(entryBuilder.startTextDescription(
                Text.translatable("gui.mtrsteamloco.config.client.sway_section")
                        .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD)
        ).build());
        view.addEntry(swayMasterToggle);

        view.addEntry(entryBuilder
                .startBooleanToggle(
                        Text.translatable("gui.mtrsteamloco.config.client.train_sway_rail_nodes"),
                        ClientConfig.trainSwayRailNodes
                ).setTooltip(Text.translatable("gui.mtrsteamloco.config.client.train_sway_rail_nodes.tooltip"))
                .setSaveConsumer(checked -> ClientConfig.trainSwayRailNodes = checked)
                .setDisplayRequirement(anyVehicleSway)
                .setDefaultValue(true).build()
        );
        view.addEntry(entryBuilder
                .startBooleanToggle(
                        Text.translatable("gui.mtrsteamloco.config.client.train_sway_random"),
                        ClientConfig.trainSwayRandom
                ).setTooltip(Text.translatable("gui.mtrsteamloco.config.client.train_sway_random.tooltip"))
                .setSaveConsumer(checked -> ClientConfig.trainSwayRandom = checked)
                .setDisplayRequirement(anyVehicleSway)
                .setDefaultValue(true).build()
        );

        view.addEntry(trainSwayToggle);
        view.addEntry(entryBuilder
                .startIntSlider(
                        Text.translatable("gui.mtrsteamloco.config.client.train_sway_amplitude"),
                        Math.round(ClientConfig.trainSwayMultiplier * 100.0f), 0, 200
                ).setTooltip(Text.translatable("gui.mtrsteamloco.config.client.train_sway_amplitude.tooltip"))
                .setSaveConsumer(value -> ClientConfig.trainSwayMultiplier = value / 100.0f)
                .setDisplayRequirement(Requirement.all(Requirement.isTrue(swayMasterToggle), Requirement.isTrue(trainSwayToggle)))
                .setDefaultValue(60).build()
        );

        view.addEntry(boatSwayToggle);
        view.addEntry(entryBuilder
                .startIntSlider(
                        Text.translatable("gui.mtrsteamloco.config.client.boat_sway_amplitude"),
                        Math.round(ClientConfig.boatSwayMultiplier * 100.0f), 0, 200
                ).setTooltip(Text.translatable("gui.mtrsteamloco.config.client.boat_sway_amplitude.tooltip"))
                .setSaveConsumer(value -> ClientConfig.boatSwayMultiplier = value / 100.0f)
                .setDisplayRequirement(Requirement.all(Requirement.isTrue(swayMasterToggle), Requirement.isTrue(boatSwayToggle)))
                .setDefaultValue(50).build()
        );

        view.addEntry(cableCarSwayToggle);
        view.addEntry(entryBuilder
                .startIntSlider(
                        Text.translatable("gui.mtrsteamloco.config.client.cable_car_sway_amplitude"),
                        Math.round(ClientConfig.cableCarSwayMultiplier * 100.0f), 0, 200
                ).setTooltip(Text.translatable("gui.mtrsteamloco.config.client.cable_car_sway_amplitude.tooltip"))
                .setSaveConsumer(value -> ClientConfig.cableCarSwayMultiplier = value / 100.0f)
                .setDisplayRequirement(Requirement.all(Requirement.isTrue(swayMasterToggle), Requirement.isTrue(cableCarSwayToggle)))
                .setDefaultValue(70).build()
        );

        view.addEntry(airplaneSwayToggle);
        view.addEntry(entryBuilder
                .startIntSlider(
                        Text.translatable("gui.mtrsteamloco.config.client.airplane_sway_amplitude"),
                        Math.round(ClientConfig.airplaneSwayMultiplier * 100.0f), 0, 200
                ).setTooltip(Text.translatable("gui.mtrsteamloco.config.client.airplane_sway_amplitude.tooltip"))
                .setSaveConsumer(value -> ClientConfig.airplaneSwayMultiplier = value / 100.0f)
                .setDisplayRequirement(Requirement.all(Requirement.isTrue(swayMasterToggle), Requirement.isTrue(airplaneSwayToggle)))
                .setDefaultValue(10).build()
        );

        view.addEntry(boardingSwayToggle);
        view.addEntry(entryBuilder
                .startIntSlider(
                        Text.translatable("gui.mtrsteamloco.config.client.boarding_sway_amplitude"),
                        Math.round(ClientConfig.boardingSwayAmount * 100.0f), 0, 200
                ).setTooltip(Text.translatable("gui.mtrsteamloco.config.client.boarding_sway_amplitude.tooltip"))
                .setSaveConsumer(value -> ClientConfig.boardingSwayAmount = value / 100.0f)
                .setDisplayRequirement(Requirement.all(Requirement.isTrue(swayMasterToggle), Requirement.isTrue(boardingSwayToggle)))
                .setDefaultValue(30).build()
        );

        experimental.addEntry(entryBuilder.startTextDescription(
                Text.translatable("gui.mtrsteamloco.config.client.category.experimental.distance")
                        .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD)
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
                        ClientConfig.save();
                        cn.zbx1425.mtrsteamloco.MainClient.railRenderDispatcher.clearRail();
                        Minecraft.getInstance().levelRenderer.allChanged();
                    }
                }).setDefaultValue(true).build()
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
                        Text.translatable("gui.mtrsteamloco.config.client.rail_deform"),
                        ClientConfig.enableRailDeform
                ).setSaveConsumer(checked -> {
                    boolean needReload = ClientConfig.enableRailDeform != checked;
                    ClientConfig.enableRailDeform = checked;
                    if (ClientConfig.enableRail3D && needReload) {
                        Minecraft.getInstance().levelRenderer.allChanged();
                    }
                }).setDefaultValue(true)
                .setTooltip(Text.translatable("gui.mtrsteamloco.config.client.rail_deform.description")).build()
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
