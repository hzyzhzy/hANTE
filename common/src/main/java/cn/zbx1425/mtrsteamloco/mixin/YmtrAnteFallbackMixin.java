package cn.zbx1425.mtrsteamloco.mixin;

import cn.zbx1425.mtrsteamloco.Main;
import mtr.render.RenderTrains;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = RenderTrains.class)
public class YmtrAnteFallbackMixin {
    private static boolean ante$logged = false;

    @Inject(method = "isAnteInstalled", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private static void ante$disableYmtrAnteDetection(CallbackInfoReturnable<Boolean> cir) {
        if (!ante$logged) {
            ante$logged = true;
            Main.LOGGER.info("[hANTE] 已关闭 YMTR 的 ANTE fallback 轨道渲染路径"
                    + "（该路径每帧对每根铁轨调用 Rail.getPosition 两次）");
        }
        cir.setReturnValue(false);
    }
}
