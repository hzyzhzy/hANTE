package cn.zbx1425.mtrsteamloco.mixin;

import cn.zbx1425.mtrsteamloco.path.DepotPathGen;
import mtr.data.DataCache;
import mtr.data.Depot;
import mtr.data.Rail;
import mtr.data.Siding;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/** Replace MTR's auto-only route builder with the MTR34 custom-path-aware one. */
@Mixin(Depot.class)
public abstract class DepotMixin {
    @Inject(method = "generateMainRoute", at = @At("HEAD"), remap = false, cancellable = true)
    private void hante$generateMainRouteWithCustomPaths(MinecraftServer server, Level world, DataCache dataCache,
                    Map<BlockPos, Map<BlockPos, Rail>> rails, Set<Siding> sidings,
                    Consumer<Thread> callback, CallbackInfo ci) {
        DepotPathGen.generateMainRoute(server, world, dataCache, rails, sidings, callback, (Depot) (Object) this);
        ci.cancel();
    }
}
