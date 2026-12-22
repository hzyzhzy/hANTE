package cn.zbx1425.mtrsteamloco.mixin;

import cn.zbx1425.mtrsteamloco.util.LiftRenderPrecisionCompat;
import mtr.data.LiftClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(LiftClient.class)
public class LiftClientMixin {
    @ModifyVariable(method = "tickClient", at = @At("HEAD"), argsOnly = true)
    private LiftClient.RenderLift hante$wrapPreciseLiftRender(LiftClient.RenderLift renderLift) {
        return LiftRenderPrecisionCompat.wrap((LiftClient) (Object) this, renderLift);
    }
}
