package cn.zbx1425.mtrsteamloco.network;

import cn.zbx1425.mtrsteamloco.Main;
import cn.zbx1425.mtrsteamloco.data.RailExtraSupplier;
import cn.zbx1425.mtrsteamloco.data.RailMoveControlPoint;
import cn.zbx1425.mtrsteamloco.mixin.RailwayDataAccessor;
import io.netty.buffer.Unpooled;
import mtr.Registry;
import mtr.RegistryClient;
import mtr.data.Rail;
import mtr.packet.PacketTrainDataGuiServer;
import mtr.data.RailwayData;
import mtr.packet.IPacket;
import net.minecraft.client.Minecraft;
import mtr.data.TransportMode;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import mtr.data.RailType;

import java.util.Map;
import java.util.ArrayList;
import java.util.List;

public class PacketUpdateRail {
    public static ResourceLocation PACKET_UPDATE_RAIL = new ResourceLocation(Main.MOD_ID, "update_rail");

    public static void sendUpdateC2S(Rail newState, BlockPos posStart, BlockPos posEnd) {
        final FriendlyByteBuf packet = new FriendlyByteBuf(Unpooled.buffer());
        packet.writeResourceLocation(Minecraft.getInstance().level.dimension().location());
        packet.writeBlockPos(posStart);
        packet.writeBlockPos(posEnd);
        newState.writePacket(packet);

        RegistryClient.sendToServer(PACKET_UPDATE_RAIL, packet);
    }

    public static void receiveUpdateC2S(MinecraftServer server, ServerPlayer player, FriendlyByteBuf packet) {
#if MC_VERSION >= "11903"
        ResourceKey<Level> levelKey = packet.readResourceKey(net.minecraft.core.registries.Registries.DIMENSION);
#else
        ResourceKey<Level> levelKey = ResourceKey.create(net.minecraft.core.Registry.DIMENSION_REGISTRY, packet.readResourceLocation());
#endif
        BlockPos posStart = packet.readBlockPos();
        BlockPos posEnd = packet.readBlockPos();
        Rail target = new Rail(packet);
        RailExtraSupplier extraTarget = (RailExtraSupplier)(target);
        server.execute(() -> {
            ServerLevel level = server.getLevel(levelKey);
            if (level == null) return;

            RailwayData railwayData = RailwayData.getInstance(level);
            Map<BlockPos, Map<BlockPos, Rail>> rails = ((RailwayDataAccessor) railwayData).getRails();
            Rail railForward = rails.get(posStart).get(posEnd);
            Rail railBackward = rails.get(posEnd).get(posStart);
            if (railForward == null || railBackward == null) return;
            RailExtraSupplier extraForward = (RailExtraSupplier) railForward;
            RailExtraSupplier extraBackward = (RailExtraSupplier) railBackward;

            extraForward.partialCopyFrom(target);
            extraBackward.partialCopyFrom(target);
            // Custom control polygons are directional: the return rail uses
            // the reversed control points of the forward rail.
            if (extraTarget.getPathMode() == 1 && extraTarget.getBezier() != null) {
                extraForward.setBezier(extraTarget.getBezier());
                extraBackward.setBezier(extraTarget.getBezier().getTransposition());
            }
            // The two stored Rail objects run in opposite directions. Endpoint
            // displacements are world-space vectors at raw position 0 / length,
            // so the backward rail receives the forward rail's endpoints swapped.
            extraForward.setMoveStart(extraTarget.getMoveStart());
            extraForward.setMoveEnd(extraTarget.getMoveEnd());
            extraBackward.setMoveStart(extraTarget.getMoveEnd());
            extraBackward.setMoveEnd(extraTarget.getMoveStart());
            extraForward.setRigidTransform(extraTarget.getRotation(), extraTarget.getRotationTranslation());
            extraBackward.setRigidTransform(extraTarget.getRotation(), extraTarget.getRotationTranslation());
            extraForward.setMoveControls(extraTarget.getMoveControls());
            List<RailMoveControlPoint> mirroredControls = new ArrayList<>();
            for (RailMoveControlPoint c : extraTarget.getMoveControls()) {
                mirroredControls.add(new RailMoveControlPoint(1.0 - c.position(), c.offset(), c.rotation()));
            }
            extraBackward.setMoveControls(mirroredControls);
            extraForward.setEndpointRotationStart(extraTarget.getEndpointRotationStart());
            extraForward.setEndpointRotationEnd(extraTarget.getEndpointRotationEnd());
            extraBackward.setEndpointRotationStart(extraTarget.getEndpointRotationEnd());
            extraBackward.setEndpointRotationEnd(extraTarget.getEndpointRotationStart());
            extraForward.setRenderReversed(extraTarget.getRenderReversed());
            extraBackward.setRenderReversed(!extraTarget.getRenderReversed());
            extraForward.setRailType(target.railType);
            if (railBackward.railType != RailType.NONE) extraBackward.setRailType(target.railType);

            final FriendlyByteBuf outboundPacket = new FriendlyByteBuf(Unpooled.buffer());
            outboundPacket.writeUtf(railForward.transportMode.toString());
            outboundPacket.writeBlockPos(posStart);
            outboundPacket.writeBlockPos(posEnd);
            railForward.writePacket(outboundPacket);
            railBackward.writePacket(outboundPacket);
            outboundPacket.writeLong(0);

            for (ServerPlayer levelPlayer : level.players()) {
                Registry.sendToPlayer(levelPlayer, IPacket.PACKET_CREATE_RAIL, outboundPacket);
            }
        });
    }
}
