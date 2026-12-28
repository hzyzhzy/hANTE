package cn.zbx1425.mtrsteamloco.path;

import cn.zbx1425.mtrsteamloco.data.IRoute;
import cn.zbx1425.mtrsteamloco.mixin.PathDataAccessor;
import mtr.data.DataCache;
import mtr.data.Depot;
import mtr.data.Platform;
import mtr.data.Rail;
import mtr.data.RailType;
import mtr.data.Route;
import mtr.data.SavedRailBase;
import mtr.data.Siding;
import mtr.packet.PacketTrainDataGuiServer;
import mtr.path.PathData;
import mtr.path.PathFinder;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Ported from MTR34 2.2.1-DEV-106 DepotPathGen. Unlike the older alpha item,
 * MTR34 actually consumes Route.ante_path here when a depot generates routes.
 * The selected path is spliced between curb-to-first-platform and
 * last-platform-to-curb auto-found legs. Dwell/stop indexes are rebuilt for
 * the combined path before normal Siding.generateRoute assigns trains.
 */
public final class DepotPathGen {
    private DepotPathGen() { }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static void generateMainRoute(MinecraftServer minecraftServer, Level world, DataCache dataCache,
                                         Map<BlockPos, Map<BlockPos, Rail>> rails, Set<Siding> sidings,
                                         Consumer<Thread> callback, Depot depot) {
        final ArrayList platformsMerged = new ArrayList();
        final ArrayList platformsInRoute = new ArrayList();
        final ArrayList pathsInRoute = new ArrayList();
        depot.routeIds.forEach(routeId -> {
            Route route = dataCache.routeIdMap.get(routeId);
            if (route == null) return;
            final ArrayList routePath = new ArrayList(((IRoute) (Object) route).getPathData());
            final ArrayList<Platform> routePlatforms = new ArrayList<>();
            if (routePath.isEmpty()) {
                route.platformIds.forEach(routePlatform -> {
                    Platform platform = dataCache.platformIdMap.get(routePlatform.platformId);
                    routePlatforms.add(platform);
                    if (platform != null && (platformsMerged.isEmpty()
                            || platform.id != ((SavedRailBase) platformsMerged.get(platformsMerged.size() - 1)).id)) {
                        platformsMerged.add(platform);
                    }
                });
            } else {
                for (int i = 0; i < route.platformIds.size(); i++) {
                    Platform platform = dataCache.platformIdMap.get(route.platformIds.get(i).platformId);
                    if (platform == null) continue;
                    routePlatforms.add(platform);
                    if (i == 0 && !platformsMerged.isEmpty()
                            && platform.id == ((SavedRailBase) platformsMerged.get(platformsMerged.size() - 1)).id) continue;
                    platformsMerged.add(platform);
                }
            }
            platformsInRoute.add(routePlatforms);
            pathsInRoute.add(routePath);
        });
        for (Object listObject : pathsInRoute) {
            List path = (List) listObject;
            for (int i = 0; i < path.size(); i++) path.set(i, copy((PathData) path.get(i)));
        }
        final int cruisingAltitude = depot.cruisingAltitude;
        final boolean useFastSpeed = cruisingAltitude >= world.getMaxBuildHeight() + 64;
        final long id = depot.id;
        final String name = depot.name;
        Thread thread = new Thread(() -> {
            try {
                final ArrayList tempPath = new ArrayList();
                SavedRailBase lastPlatform = null;
                for (int i = 0; i < pathsInRoute.size(); i++) {
                    final List platforms = (List) platformsInRoute.get(i);
                    if (lastPlatform != null && !platforms.isEmpty() && platforms.get(0) != lastPlatform) {
                        final ArrayList connection = new ArrayList();
                        PathFinder.findPath(connection, rails, Arrays.asList(lastPlatform, (SavedRailBase) platforms.get(0)),
                                1, cruisingAltitude, useFastSpeed);
                        tempPath.addAll(connection);
                    }
                    if (!platforms.isEmpty()) lastPlatform = (SavedRailBase) platforms.get(platforms.size() - 1);
                    final List routePath = (List) pathsInRoute.get(i);
                    if (routePath.isEmpty()) {
                        PathFinder.findPath(routePath, rails, platforms, 1, cruisingAltitude, useFastSpeed);
                    }
                    if (routePath.size() <= 2) continue;
                    final PathData first = (PathData) routePath.get(0);
                    final PathData last = tempPath.isEmpty() ? null : (PathData) tempPath.get(tempPath.size() - 1);
                    if (last != null) {
                        if (first.isOppositeRail(last)) {
                            ((PathDataAccessor) (Object) first).setDwellTime(0);
                            ((PathDataAccessor) (Object) first).setSavedRailBaseId(0L);
                        } else if (first.isSameRail(last)) {
                            routePath.remove(0);
                        }
                    }
                    tempPath.addAll(routePath);
                }
                int stopIndex = 1;
                for (int i = 1; i < tempPath.size(); i++) {
                    PathData current = (PathData) tempPath.get(i);
                    if (current.dwellTime != 0 && current.rail.railType == RailType.PLATFORM
                            && current.savedRailBaseId != 0L
                            && ((PathData) tempPath.get(i - 1)).rail.railType != RailType.PLATFORM) ++stopIndex;
                    ((PathDataAccessor) (Object) current).setStopIndex(stopIndex);
                }
                final int[] successfulSegments = {Integer.MAX_VALUE};
                final int successfulSegmentsMain = platformsMerged.size();
                sidings.forEach(siding -> {
                    BlockPos mid = siding.getMidPos();
                    if (siding.isTransportMode(depot.transportMode) && depot.inArea(mid.getX(), mid.getZ())) {
                        SavedRailBase first = platformsMerged.isEmpty() ? null : (SavedRailBase) platformsMerged.get(0);
                        SavedRailBase last = platformsMerged.isEmpty() ? null
                                : (SavedRailBase) platformsMerged.get(platformsMerged.size() - 1);
                        int result = siding.generateRoute(minecraftServer, tempPath, successfulSegmentsMain, rails,
                                first, last, depot.repeatInfinitely, cruisingAltitude, useFastSpeed);
                        if (result < successfulSegments[0]) successfulSegments[0] = result;
                    }
                });
                PacketTrainDataGuiServer.generatePathS2C(world, id, successfulSegments[0]);
            } catch (Throwable error) {
                error.printStackTrace();
                PacketTrainDataGuiServer.generatePathS2C(world, id, 0);
            }
        });
        callback.accept(thread);
        thread.start();
    }

    private static PathData copy(PathData data) {
        return new PathData(data.rail, data.savedRailBaseId, data.dwellTime, data.startingPos,
                ((PathDataAccessor) (Object) data).getEndingPos(), data.stopIndex);
    }
}
