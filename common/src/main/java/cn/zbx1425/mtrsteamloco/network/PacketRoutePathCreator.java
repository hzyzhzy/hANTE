package cn.zbx1425.mtrsteamloco.network;

import net.minecraft.resources.ResourceLocation;
import cn.zbx1425.mtrsteamloco.Main;
import mtr.data.RailwayData;
import mtr.data.Route;
import io.netty.buffer.Unpooled;
import mtr.RegistryClient;
import mtr.mappings.BlockEntityMapper;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntityType;
import cn.zbx1425.mtrsteamloco.block.BlockEyeCandy;
import net.minecraft.world.level.block.state.BlockState;
import mtr.client.ClientData;
import mtr.Registry;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import java.util.Map;
import java.util.List;

public class PacketRoutePathCreator {

    public static ResourceLocation ROUTE_C2S = new ResourceLocation(Main.MOD_ID, "route_path_creator/route_c2s");
    public static ResourceLocation ROUTE_S2C = new ResourceLocation(Main.MOD_ID, "route_path_creator/route_s2c");

    public static void sendRouteC2S(Route route) {
        final FriendlyByteBuf packet = new FriendlyByteBuf(Unpooled.buffer());
        route.writePacket(packet);
        RegistryClient.sendToServer(ROUTE_C2S, packet);
    }

    public static void receiveRouteC2S(MinecraftServer server, ServerPlayer player, FriendlyByteBuf packet) {
#if MC_VERSION >= "12000"
        Level level = player.level();
#else
        Level level = player.level;
#endif
        RailwayData rd = RailwayData.getInstance(level);
        if (rd != null) {
            Route route = new Route(packet);
            populateRoutePlatforms(route);
            FriendlyByteBuf np = new FriendlyByteBuf(Unpooled.buffer());
            route.writePacket(np);
            server.execute(() -> {
                rd.routes.add(route);
                rd.dataCache.sync();
                for (Player p : level.players()) {
                    if (p instanceof ServerPlayer sp) Registry.sendToPlayer(sp, ROUTE_S2C, np);
                }
            });
        }
    }

    /**
     * Upstream experimental creator stored platform ids only inside PathData;
     * Route.platformIds stayed empty. Depot route lookup, announcements and
     * dashboard editing expect the route's platform list, so rebuild it from
     * the selected platform-bearing path segments before syncing.
     */
    private static void populateRoutePlatforms(Route route) {
        List<mtr.path.PathData> path = ((cn.zbx1425.mtrsteamloco.data.IRoute) (Object) route).getPathData();
        route.platformIds.clear();
        if (path == null) return;
        for (mtr.path.PathData pd : path) {
            if (pd == null || pd.savedRailBaseId == 0L) continue;
            Route.RoutePlatform entry = new Route.RoutePlatform(pd.savedRailBaseId);
            route.platformIds.add(entry);
        }
    }

    public static void receiveRouteS2C(FriendlyByteBuf packet) {
        Client.addRoute(packet);
    }

    private static class Client {
        public static void addRoute(FriendlyByteBuf packet) {
            Route route = new Route(packet);
            Minecraft.getInstance().execute(() -> {
                ClientData.ROUTES.add(route);
                registerIvrRouteCacheIfPresent(route);
                ClientData.DATA_CACHE.sync();
            });
        }

        /**
         * IVR's DashboardScreen mixin keeps a parallel KSDRoute cache and
         * dereferences it when editing any MTR route. Routes created by the
         * experimental path creator bypass IVR's own creation hook, so seed
         * its public client-side cache when IVR is installed. Reflection keeps
         * this optional: hANTE has no compile/runtime dependency on IVR.
         */
        private static void registerIvrRouteCacheIfPresent(Route route) {
            try {
                Class<?> routeClass = Class.forName("net.hulan.ksd.data.KSDRoute");
                Class<?> modeClass = Class.forName("mtr.data.TransportMode");
                Object ksdRoute = routeClass.getConstructor(long.class, modeClass)
                        .newInstance(route.id, route.transportMode);
                Class<?> clientData = Class.forName("net.hulan.ksd.client.KSDClientData");
                Object cache = clientData.getField("DATA_CACHE").get(null);
                @SuppressWarnings("unchecked")
                Map<Long, Object> routeMap = (Map<Long, Object>) cache.getClass()
                        .getField("routeIdMap").get(cache);
                if (routeMap != null) routeMap.put(route.id, ksdRoute);
                @SuppressWarnings("unchecked")
                java.util.Set<Object> routes = (java.util.Set<Object>) clientData.getField("ROUTES").get(null);
                if (routes != null) routes.add(ksdRoute);
            } catch (Throwable ignored) {
                // IVR absent or changed its internals: ordinary MTR route path.
            }
        }
    }

}
