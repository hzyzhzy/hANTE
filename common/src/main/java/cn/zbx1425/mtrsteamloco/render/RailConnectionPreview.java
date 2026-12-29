package cn.zbx1425.mtrsteamloco.render;

import cn.zbx1425.mtrsteamloco.ClientConfig;
import cn.zbx1425.mtrsteamloco.MainClient;
import cn.zbx1425.mtrsteamloco.block.BlockDirectNode.BlockEntityDirectNode;
import cn.zbx1425.mtrsteamloco.data.RailAngleExtra;
import cn.zbx1425.mtrsteamloco.data.RailCalculator;
import cn.zbx1425.mtrsteamloco.data.RailExtraSupplier;
import cn.zbx1425.mtrsteamloco.data.RailModifierAccess;
import cn.zbx1425.mtrsteamloco.gui.RailMoveToolScreen;
import cn.zbx1425.mtrsteamloco.mixin.RailAccessor;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import mtr.client.IDrawing;
import mtr.data.Rail;
import mtr.data.RailAngle;
import mtr.data.RailType;
import mtr.data.TransportMode;
import mtr.item.ItemRailModifier;
import mtr.render.RenderTrains;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.Locale;

/**
 * MTR 4 style live rail preview while the second node of a rail connection is
 * being chosen. The preview is client-only: it is not added to ClientData or
 * the server's railway data and disappears when the cursor leaves a valid node,
 * the item tag is cleared, or the player changes the held item.
 */
public final class RailConnectionPreview {
    private static final ResourceLocation PREVIEW_TEXTURE =
            new ResourceLocation("mtr:textures/block/rail_preview.png");
    private static final ResourceLocation ONE_WAY_TEXTURE =
            new ResourceLocation("mtr:textures/block/one_way_rail_arrow.png");

    private static final float PREVIEW_Y_OFFSET = 0.065625F;
    private static final float PREVIEW_THICKNESS = 0.003125F;
    // Pixel (2.5, 8.5) is a guaranteed opaque texel of MTR3's rail_preview.png.
    private static final float SOLID_U = 2.5F / 16.0F;
    private static final float SOLID_V = 8.5F / 16.0F;
    private static final int PREVIEW_LIGHT = LightTexture.FULL_BRIGHT;
    // MTR4 keeps using the crosshair endpoint when the ray hits only air/water.
    private static final double OPEN_AIR_REACH = 5.0D;

    private static PreviewInfo activeInfo = null;
    private static String cachedRailKey = null;
    private static Rail cachedRail = null;

    private RailConnectionPreview() {
    }

    /**
     * Called at the head of MTR's train/rail render pass. MTR flushes queued
     * rail callbacks later in this same pass, so the coloured preview ribbon is
     * registered here rather than after the flush. The transient 3D rail is
     * registered in hANTE's dispatcher before drawRails consumes the frame.
     */
    public static void beforeTrainsRender() {
        activeInfo = null;
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        Level level = minecraft.level;
        if (player == null || level == null || minecraft.screen != null || RailMoveToolScreen.isCameraActive()) {
            return;
        }

        ItemStack stack = findPendingConnector(player);
        if (stack == null) return;
        ItemRailModifier modifier = (ItemRailModifier) stack.getItem();
        CompoundTag tag = stack.getTag();
        if (tag == null || !tag.contains("pos")) return;
        RailModifierAccess modifierAccess = (RailModifierAccess) (Object) modifier;
        RailType selectedRailType = modifierAccess.getPreviewRailType();
        if (selectedRailType == null) return;

        BlockPos storedPos = BlockPos.of(tag.getLong("pos"));
        BlockState storedState = level.getBlockState(storedPos);
        if (!(storedState.getBlock() instanceof mtr.block.BlockNode storedNode)) return;
        TransportMode transportMode = storedNode.transportMode;
        if (!transportMode.toString().equals(tag.getString("transport_mode"))) return;

        HitResult hitResult = minecraft.hitResult;
        final Vec3 targetLocation;
        if (hitResult == null || hitResult.getType() == HitResult.Type.MISS) {
            // Vanilla reports a miss for air and water. MTR4 still previews at the end of
            // its five-block reach instead of hiding the rail until a solid block is hit.
            targetLocation = player.getEyePosition(1.0F)
                    .add(player.getViewVector(1.0F).scale(OPEN_AIR_REACH));
        } else {
            targetLocation = hitResult.getLocation();
        }
        // Ordinary blocks use MTR 4's hit-vector floor: on a full block's top
        // face that is the cell above the surface. A rail node is different:
        // its preview must stay in the node cell itself and inherit the node's
        // facing, even when the crosshair hits the node's top/upper surface.
        #if MC_VERSION >= "12000"
        BlockPos hitVectorPos = BlockPos.containing(targetLocation);
        #else
        BlockPos hitVectorPos = new BlockPos(targetLocation);
        #endif
        BlockPos pointedPos = hitResult instanceof BlockHitResult blockHit ? blockHit.getBlockPos() : hitVectorPos;
        boolean pointedNode = level.getBlockState(pointedPos).getBlock() instanceof mtr.block.BlockNode;
        BlockPos hoverPos = pointedNode ? pointedPos : hitVectorPos;
        if (hoverPos.equals(storedPos)) return;
        BlockState hoverState = level.getBlockState(hoverPos);
        mtr.block.BlockNode hoverNode = hoverState.getBlock() instanceof mtr.block.BlockNode node ? node : null;

        // Match the server's hANTE onEndClick angle resolution, including
        // direct-node bound angles and the derived angle when only one endpoint
        // is bound. For a non-node cursor target, use MTR 4's placement angle:
        // the stored node's facing for a cable node, otherwise player yaw + 90.
        float startAngle;
        if (hoverNode != null) {
            startAngle = mtr.block.BlockNode.getAngle(hoverState);
        } else if (storedNode instanceof mtr.block.BlockNode.BlockContinuousMovementNode) {
            startAngle = mtr.block.BlockNode.getAngle(storedState);
        } else {
            startAngle = player.getYRot() + 90.0F;
        }
        RailAngle facingStart = RailAngle.fromAngle(startAngle);
        RailAngle facingEnd = RailAngle.fromAngle(mtr.block.BlockNode.getAngle(storedState));
        boolean startResolved = true;
        boolean endResolved = true;
        BlockEntity startEntity = hoverNode == null ? null : level.getBlockEntity(hoverPos);
        if (hoverNode != null && startEntity instanceof BlockEntityDirectNode directStart) {
            RailAngle bound = directStart.getRailAngle();
            if (bound == null) startResolved = false;
            else facingStart = bound;
        }
        BlockEntity endEntity = level.getBlockEntity(storedPos);
        if (endEntity instanceof BlockEntityDirectNode directEnd) {
            RailAngle bound = directEnd.getRailAngle();
            if (bound == null) endResolved = false;
            else facingEnd = bound;
        }
        if (startResolved && !endResolved) {
            Double derived = RailCalculator.calculateMaxRadiusAngle(
                    hoverPos.getX(), hoverPos.getZ(), storedPos.getX(), storedPos.getZ(), facingStart.angleRadians);
            if (derived == null) return;
            facingEnd = RailAngleExtra.fromDegrees(derived);
            endResolved = true;
        } else if (endResolved && !startResolved) {
            Double derived = RailCalculator.calculateMaxRadiusAngle(
                    storedPos.getX(), storedPos.getZ(), hoverPos.getX(), hoverPos.getZ(), facingEnd.angleRadians);
            if (derived == null) return;
            facingStart = RailAngleExtra.fromDegrees(derived);
            startResolved = true;
        }
        if (!startResolved || !endResolved) return;

        float angleDifference = (float) Math.toDegrees(Math.atan2(
                storedPos.getZ() - hoverPos.getZ(), storedPos.getX() - hoverPos.getX()));
        if (!RailAngle.similarFacing(angleDifference, facingStart.angleDegrees)) {
            facingStart = facingStart.getOpposite();
        }
        if (RailAngle.similarFacing(angleDifference, facingEnd.angleDegrees)) {
            facingEnd = facingEnd.getOpposite();
        }

        RailType effectiveType = selectedRailType;
        if (transportMode.continuousMovement) {
            if (hoverState.getBlock() instanceof mtr.block.BlockNode.BlockContinuousMovementNode startStation
                    && storedState.getBlock() instanceof mtr.block.BlockNode.BlockContinuousMovementNode endStation) {
                if (startStation.isStation && endStation.isStation) {
                    effectiveType = selectedRailType.hasSavedRail ? selectedRailType : RailType.CABLE_CAR_STATION;
                } else if (!selectedRailType.hasSavedRail && facingStart.isParallel(facingEnd)) {
                    facingStart = RailAngle.fromAngle(facingStart.angleDegrees);
                    facingEnd = RailAngle.fromAngle(facingEnd.angleDegrees);
                    effectiveType = RailType.CABLE_CAR;
                } else {
                    return;
                }
            } else if (hoverNode == null && !selectedRailType.hasSavedRail && facingStart.isParallel(facingEnd)) {
                // MTR 4 also previews a cable-car span when aiming at a normal
                // block; the cursor block is merely a proposed new node site.
                facingStart = RailAngle.fromAngle(facingStart.angleDegrees);
                facingEnd = RailAngle.fromAngle(facingEnd.angleDegrees);
                effectiveType = RailType.CABLE_CAR;
            } else {
                return;
            }
        }

        int pathMode = tag.getInt("path_mode");
        String railKey = hoverPos.asLong() + ":" + storedPos.asLong() + ":"
                + facingStart.angleDegrees + ":" + facingEnd.angleDegrees + ":"
                + effectiveType.ordinal() + ":" + transportMode.ordinal() + ":" + pathMode;
        if (!railKey.equals(cachedRailKey) || cachedRail == null) {
            Rail rail = new Rail(hoverPos, facingStart, storedPos, facingEnd, effectiveType, transportMode);
            if (pathMode != 0) {
                ((RailExtraSupplier) (Object) rail).changePathMode(pathMode);
            }
            cachedRail = rail;
            cachedRailKey = railKey;
        }
        Rail rail = cachedRail;
        boolean oneWay = modifierAccess.isPreviewOneWay();
        PreviewInfo info = new PreviewInfo(rail, hoverPos, storedPos, oneWay, pathMode);
        activeInfo = info;

        // MTR 4 draws coloured, pulsing preview strips even when a custom rail
        // model exists. Keep that overlay for clear feedback in every rail
        // render mode, and also show hANTE's actual 3D rail model when enabled.
        schedulePreviewRibbon(info);
        if (ClientConfig.getRailRenderLevel() >= 2) {
            MainClient.railRenderDispatcher.registerRail(rail);
        }
    }

    private static ItemStack findPendingConnector(LocalPlayer player) {
        ItemStack active = player.getItemInHand(player.getUsedItemHand());
        if (isPendingConnector(active)) return active;
        InteractionHand other = player.getUsedItemHand() == InteractionHand.MAIN_HAND
                ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        ItemStack alternate = player.getItemInHand(other);
        return isPendingConnector(alternate) ? alternate : null;
    }

    private static boolean isPendingConnector(ItemStack stack) {
        return stack.getItem() instanceof ItemRailModifier && stack.hasTag()
                && stack.getTag().contains("pos");
    }

    private static void schedulePreviewRibbon(PreviewInfo info) {
        Rail rail = info.rail;
        float width = previewWidth(rail.transportMode);
        int baseColor = previewBaseColor(rail.railType.color);
        int patternColor = previewPatternColor(rail.railType.color);
        rail.render((x1, z1, x2, z2, x3, z3, x4, z4, y1, y2) -> {
            float textureOffset = (float) ((int) (x1 + z1) % 4) * 0.25F;
            RenderTrains.scheduleRender(PREVIEW_TEXTURE, false, RenderTrains.QueuedRenderLayer.EXTERIOR,
                    (matrices, vertexConsumer) -> {
                        // MTR3's preview texture has only four narrow opaque
                        // columns. Give it a solid, nearly opaque material-
                        // coloured backing so it stays visible on dark terrain.
                        drawPreviewQuad(matrices, vertexConsumer, 0.0F,
                                x1, y1, z1, x2, z2, x3, y2, z3, x4, z4,
                                SOLID_U, SOLID_V, SOLID_U, SOLID_V, baseColor);
                        // Bright rail/sleeper pattern over the darker ribbon.
                        drawPreviewQuad(matrices, vertexConsumer, 0.0005F,
                                x1, y1, z1, x2, z2, x3, y2, z3, x4, z4,
                                0.0F, 0.1875F + textureOffset, 1.0F, 0.3125F + textureOffset, patternColor);
                    });
        }, -width, width);
        if (info.oneWay) {
            rail.render((x1, z1, x2, z2, x3, z3, x4, z4, y1, y2) -> {
                RenderTrains.scheduleRender(ONE_WAY_TEXTURE, false, RenderTrains.QueuedRenderLayer.EXTERIOR,
                        (matrices, vertexConsumer) -> drawPreviewQuad(matrices, vertexConsumer,
                                PREVIEW_THICKNESS + 0.0015F,
                                x1, y1, z1, x2, z2, x3, y2, z3, x4, z4,
                                0.0F, 0.25F, 1.0F, 0.75F, 0xFFFFFFFF));
            }, -width, width);
        }
    }

    private static float previewWidth(TransportMode mode) {
        return switch (mode) {
            case TRAIN -> 1.0F;
            case BOAT -> 0.5F;
            case CABLE_CAR, AIRPLANE -> 0.25F;
        };
    }

    /** Material-tinted opaque backing; never pulses all the way to invisible. */
    private static int previewBaseColor(int color) {
        long millis = System.currentTimeMillis() % 1000L;
        double phase = (Math.sin(Math.PI * 2.0 * millis / 1000.0) + 1.0) / 2.0;
        double factor = 0.58D + 0.16D * phase;
        int red = (int) (((color >> 16) & 0xFF) * factor);
        int green = (int) (((color >> 8) & 0xFF) * factor);
        int blue = (int) ((color & 0xFF) * factor);
        return (245 << 24) | (red << 16) | (green << 8) | blue;
    }

    /** Bright material-coloured pattern blended towards white. */
    private static int previewPatternColor(int color) {
        long millis = System.currentTimeMillis() % 1000L;
        double phase = (Math.sin(Math.PI * 2.0 * millis / 1000.0) + 1.0) / 2.0;
        double factor = 0.82D + 0.18D * phase;
        double tint = 0.62D;
        int red = (int) ((((color >> 16) & 0xFF) * (1.0D - tint) + 255.0D * tint) * factor);
        int green = (int) ((((color >> 8) & 0xFF) * (1.0D - tint) + 255.0D * tint) * factor);
        int blue = (int) (((color & 0xFF) * (1.0D - tint) + 255.0D * tint) * factor);
        return 0xFF000000 | (red << 16) | (green << 8) | blue;
    }

    /**
     * @param raise vertical lift above the base offset; keeps the bright
     *              pattern and one-way overlay above the backing without z-fighting.
     */
    private static void drawPreviewQuad(PoseStack matrices, VertexConsumer vertexConsumer, float raise,
                                        double x1, double y1, double z1, double x2, double z2,
                                        double x3, double y2, double z3, double x4, double z4,
                                        float u1, float v1, float u2, float v2, int color) {
        float yOffset = PREVIEW_Y_OFFSET + raise;
        double ox = 0.0D;
        double oy = 0.0D;
        double oz = 0.0D;
        if (ClientConfig.precisionFix) {
            Vec3 camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
            ox = camera.x;
            oy = camera.y;
            oz = camera.z;
        }
        IDrawing.drawTexture(matrices, vertexConsumer,
                (float) (x1 - ox), (float) (y1 + yOffset - oy), (float) (z1 - oz),
                (float) (x2 - ox), (float) (y1 + yOffset + PREVIEW_THICKNESS - oy), (float) (z2 - oz),
                (float) (x3 - ox), (float) (y2 + yOffset - oy), (float) (z3 - oz),
                (float) (x4 - ox), (float) (y2 + yOffset + PREVIEW_THICKNESS - oy), (float) (z4 - oz),
                u1, v1, u2, v2, Direction.UP, color, PREVIEW_LIGHT);
        IDrawing.drawTexture(matrices, vertexConsumer,
                (float) (x2 - ox), (float) (y1 + yOffset + PREVIEW_THICKNESS - oy), (float) (z2 - oz),
                (float) (x1 - ox), (float) (y1 + yOffset - oy), (float) (z1 - oz),
                (float) (x4 - ox), (float) (y2 + yOffset + PREVIEW_THICKNESS - oy), (float) (z4 - oz),
                (float) (x3 - ox), (float) (y2 + yOffset - oy), (float) (z3 - oz),
                u1, v1, u2, v2, Direction.UP, color, PREVIEW_LIGHT);
    }

    /** Called after MTR/hANTE geometry; draws the two cam-facing stat cards. */
    public static void renderOverlay(PoseStack matrices, MultiBufferSource vertexConsumers) {
        PreviewInfo info = activeInfo;
        if (info == null) return;
        Rail rail = info.rail;
        double length = rail.getLength();
        if (!(length > 0.0D) || !Double.isFinite(length)) return;

        double radiusStart = 0.0D;
        double radiusEnd = 0.0D;
        if (info.pathMode == 0) {
            RailAccessor access = (RailAccessor) rail;
            if (!access.getIsStraight1()) radiusStart = Math.abs(access.getR1());
            if (!access.getIsStraight2()) radiusEnd = Math.abs(access.getR2());
        }
        double gradientPercent = gradientPercent(rail, length);
        // Direction is cursor -> previously selected node. The radius nearest
        // each endpoint is shown first, then the other one when asymmetric.
        renderStatsCard(matrices, vertexConsumers, info.hoverPos, info.storedPos,
                length, radiusStart, radiusEnd, gradientPercent);
        renderStatsCard(matrices, vertexConsumers, info.storedPos, info.hoverPos,
                length, radiusEnd, radiusStart, gradientPercent);
    }

    /** Local vertical gradient at the middle of the preview, in percent. */
    private static double gradientPercent(Rail rail, double length) {
        double probe = Math.min(0.5D, length / 4.0D);
        if (probe <= 1.0E-7D) return 0.0D;
        Vec3 before = rail.getPosition(length / 2.0D - probe);
        Vec3 after = rail.getPosition(length / 2.0D + probe);
        double horizontalRun = Math.hypot(after.x - before.x, after.z - before.z);
        if (horizontalRun <= 1.0E-9D) return 0.0D;
        double percent = (after.y - before.y) / horizontalRun * 100.0D;
        return Math.abs(percent) < 0.05D ? 0.0D : percent;
    }

    private static void renderStatsCard(PoseStack matrices, MultiBufferSource vertexConsumers, BlockPos renderPos,
                                        BlockPos otherPos, double length, double nearRadius, double farRadius,
                                        double gradientPercent) {
        double roundedNear = round3(nearRadius);
        double roundedFar = round3(farRadius);
        String near = formatNumber(roundedNear);
        String far = formatNumber(roundedFar);
        boolean hasNear = roundedNear != 0.0D;
        boolean hasFar = roundedFar != 0.0D;
        String radiusTitle = null;
        String radiusValue = null;
        if (hasNear || hasFar) {
            if (!hasNear || !hasFar || near.equals(far)) {
                radiusTitle = Component.translatable("gui.mtrsteamloco.rail_preview.horizontal_radius").getString();
                radiusValue = hasNear ? near : far;
            } else {
                radiusTitle = Component.translatable("gui.mtrsteamloco.rail_preview.horizontal_radii").getString();
                radiusValue = near + ", " + far;
            }
        }
        String offset = String.format(Locale.ROOT, "(%d, %d, %d)",
                renderPos.getX() - otherPos.getX(), renderPos.getY() - otherPos.getY(), renderPos.getZ() - otherPos.getZ());
        String gradient = String.format(Locale.ROOT, "%.1f%%", gradientPercent);

        matrices.pushPose();
        Vec3 shift = RenderSpace.worldShift();
        matrices.translate(renderPos.getX() + 0.5D + shift.x, renderPos.getY() + 1.0D + shift.y,
                renderPos.getZ() + 0.5D + shift.z);
        matrices.mulPose(Minecraft.getInstance().gameRenderer.getMainCamera().rotation());
        matrices.scale(-0.025F, -0.025F, 0.025F);
        int cursorY = 0;
        cursorY = drawStat(matrices, vertexConsumers,
                Component.translatable("gui.mtrsteamloco.rail_preview.gradient").getString(), gradient, cursorY);
        cursorY = drawStat(matrices, vertexConsumers,
                Component.translatable("gui.mtrsteamloco.rail_preview.horizontal_length").getString(),
                formatNumber(length), cursorY);
        if (radiusValue != null) {
            cursorY = drawStat(matrices, vertexConsumers, radiusTitle, radiusValue, cursorY);
        }
        drawStat(matrices, vertexConsumers,
                Component.translatable("gui.mtrsteamloco.rail_preview.xyz_offset").getString(), offset, cursorY);
        matrices.popPose();
    }

    /** Small caption above a normal-sized value, matching the MTR 4 preview card. */
    private static int drawStat(PoseStack matrices, MultiBufferSource vertexConsumers,
                                String title, String value, int cursorY) {
        Font font = Minecraft.getInstance().font;
        int background = (int) (Minecraft.getInstance().options.getBackgroundOpacity(0.35F) * 255.0F) << 24;
        matrices.pushPose();
        matrices.scale(0.5F, 0.5F, 0.5F);
        drawText(font, matrices, vertexConsumers, title, cursorY * 2, 0xFFFFFFFF, background);
        matrices.popPose();
        cursorY += (font.lineHeight + 1) / 2;
        drawText(font, matrices, vertexConsumers, value, cursorY, 0xFFFFFFFF, background);
        return cursorY + font.lineHeight + 3;
    }

    private static void drawText(Font font, PoseStack matrices, MultiBufferSource vertexConsumers,
                                 String text, int y, int color, int backgroundColor) {
        float x = -font.width(text) / 2.0F;
#if MC_VERSION >= "11904"
        font.drawInBatch(text, x, y, color, false, matrices.last().pose(), vertexConsumers,
                Font.DisplayMode.SEE_THROUGH, backgroundColor, PREVIEW_LIGHT, false);
#else
        font.drawInBatch(text, x, y, color, false, matrices.last().pose(), vertexConsumers,
                false, backgroundColor, PREVIEW_LIGHT);
#endif
    }

    private static double round3(double value) {
        double rounded = Math.round(value * 1000.0D) / 1000.0D;
        return Math.abs(rounded) < 0.0005D ? 0.0D : rounded;
    }

    private static String formatNumber(double value) {
        String text = String.format(Locale.ROOT, "%.3f", round3(value));
        while (text.endsWith("0") && !text.endsWith(".0")) {
            text = text.substring(0, text.length() - 1);
        }
        return text;
    }

    private record PreviewInfo(Rail rail, BlockPos hoverPos, BlockPos storedPos, boolean oneWay, int pathMode) {
    }
}
