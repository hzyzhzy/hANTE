package cn.zbx1425.mtrsteamloco.mixin;

import cn.zbx1425.mtrsteamloco.MainClient;
import cn.zbx1425.mtrsteamloco.block.BlockEyeCandy;
import cn.zbx1425.mtrsteamloco.data.EyeCandyProperties;
import cn.zbx1425.mtrsteamloco.data.EyeCandyRegistry;
import cn.zbx1425.mtrsteamloco.render.ShadersModHandler;
import cn.zbx1425.sowcer.math.Matrix4f;
import cn.zbx1425.sowcerext.model.ModelCluster;
import cn.zbx1425.sowcerext.model.integration.BufferSourceProxy;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

#if MC_VERSION <= "11903"
import net.minecraft.client.renderer.block.model.ItemTransforms;
import net.minecraft.client.renderer.block.model.ItemTransforms.TransformType;
#else
import net.minecraft.world.item.ItemDisplayContext;
#endif

/**
 * Draws eye-candy variants as real 3D previews in creative tabs, the inventory, hotbar and hands.
 * The item keeps its property-based transform (GUI rotation, hand position, etc.) and then applies
 * an auto-fitted transform computed from the model bounds (MTR34-compatible itemModel handling).
 */
@Mixin(ItemRenderer.class)
public class ItemRendererMixin {

    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
#if MC_VERSION <= "11903"
    public void hante$renderEyeCandyPreview(ItemStack itemStack, TransformType transformType, boolean leftHand,
                                            PoseStack poseStack, MultiBufferSource buffer, int combinedLight,
                                            int combinedOverlay, BakedModel model, CallbackInfo ci) {
#else
    public void hante$renderEyeCandyPreview(ItemStack itemStack, ItemDisplayContext transformType, boolean leftHand,
                                            PoseStack poseStack, MultiBufferSource buffer, int combinedLight,
                                            int combinedOverlay, BakedModel model, CallbackInfo ci) {
#endif
        if (itemStack.isEmpty()) return;
        final Item item = itemStack.getItem();
        if (!(item instanceof BlockItem)) return;
        final Block block = ((BlockItem) item).getBlock();
        if (!(block instanceof BlockEyeCandy)) return;
        final CompoundTag blockEntityTag = itemStack.getTagElement("BlockEntityTag");
        if (blockEntityTag == null || !blockEntityTag.contains("prefabId")) return;
        final String prefabId = blockEntityTag.getString("prefabId");
        final EyeCandyProperties properties = EyeCandyRegistry.elements.get(prefabId);
        if (properties == null) return;

        final ModelCluster cluster = properties.getItemModel();
        final Matrix4f itemTransform = properties.itemTransform;
        if (cluster == null || itemTransform == null) return;
        properties.touch();

        poseStack.pushPose();
        if (model != null) {
            model.getTransforms().getTransform(transformType).apply(leftHand, poseStack);
        }
        Matrix4f matrix = new Matrix4f(new org.joml.Matrix4f(poseStack.last().pose()));
        matrix.translate(0f, -0.5f, 0f);
        matrix.multiply(itemTransform);

#if MC_VERSION <= "11903"
        if (transformType == TransformType.GUI) {
#else
        if (transformType == ItemDisplayContext.GUI) {
#endif
            final boolean previousBlaze = MainClient.drawContext.drawWithBlaze;
            if (ShadersModHandler.isShaderPackInUse()) {
                MainClient.drawContext.drawWithBlaze = true;
            }
            try {
                MainClient.drawScheduler.drawAlone(cluster, matrix, combinedLight, combinedOverlay,
                        new BufferSourceProxy(buffer), MainClient.drawContext);
            } finally {
                MainClient.drawContext.drawWithBlaze = previousBlaze;
            }
        } else {
            MainClient.drawScheduler.enqueue(cluster, matrix, combinedLight, combinedOverlay);
        }
        poseStack.popPose();
        ci.cancel();
    }
}
