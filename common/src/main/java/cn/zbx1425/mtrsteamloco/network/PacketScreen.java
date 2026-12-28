package cn.zbx1425.mtrsteamloco.network;

import cn.zbx1425.mtrsteamloco.Main;
import cn.zbx1425.mtrsteamloco.gui.BrushEditRailScreen;
import cn.zbx1425.mtrsteamloco.gui.EyeCandyScreen;
import cn.zbx1425.mtrsteamloco.gui.CompoundCreatorScreen;
import cn.zbx1425.mtrsteamloco.gui.DirectNodeScreen;
import cn.zbx1425.mtrsteamloco.gui.RoutePathCreatorScreen;
import cn.zbx1425.mtrsteamloco.gui.RailMoveToolScreen;
import mtr.data.Rail;
import io.netty.buffer.Unpooled;
import mtr.Registry;
import mtr.mappings.UtilitiesClient;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

public class PacketScreen {
    public static ResourceLocation PACKET_SHOW_SCREEN = new ResourceLocation(Main.MOD_ID, "show_screen");

    public static void sendScreenBlockS2C(ServerPlayer player, String screenName, BlockPos pos) {
        final FriendlyByteBuf packet = new FriendlyByteBuf(Unpooled.buffer());
        packet.writeUtf(screenName);
        packet.writeBlockPos(pos);
        Registry.sendToPlayer(player, PACKET_SHOW_SCREEN, packet);
    }

    public static void sendScreenS2C(ServerPlayer player, String screenName) {
        sendScreenBlockS2C(player, screenName, BlockPos.ZERO);
    }

    /** Upstream alpha rail path editor payload: screen name, both node positions, full Rail. */
    public static void sendScreenRailPathEditorS2C(ServerPlayer player, Rail rail, BlockPos posStart, BlockPos posEnd) {
        final FriendlyByteBuf packet = new FriendlyByteBuf(Unpooled.buffer());
        packet.writeUtf("rail_path_editor");
        packet.writeBlockPos(posStart);
        packet.writeBlockPos(posEnd);
        rail.writePacket(packet);
        Registry.sendToPlayer(player, PACKET_SHOW_SCREEN, packet);
    }

    public static void receiveScreenS2C(FriendlyByteBuf packet) {
        MakeClassLoaderHappy.receiveScreenS2C(packet);
    }

    private static class MakeClassLoaderHappy {
        public static void receiveScreenS2C(FriendlyByteBuf packet) {
            Minecraft minecraftClient = Minecraft.getInstance();
            String screenName = packet.readUtf();
            BlockPos pos = packet.readBlockPos();
            final Rail editorRail;
            final BlockPos editorPosEnd;
            if (screenName.equals("rail_path_editor")) {
                editorPosEnd = packet.readBlockPos();
                editorRail = new Rail(packet);
            } else {
                editorRail = null;
                editorPosEnd = pos;
            }
            minecraftClient.execute(() -> {
                switch (screenName) {
                    case "eye_candy":
                        minecraftClient.setScreen(EyeCandyScreen.createScreen(pos, null));
                        break;
                    case "brush_edit_rail":
                        minecraftClient.setScreen(BrushEditRailScreen.createScreen(null));
                        break;
                    case "compound_creator":
                        minecraftClient.setScreen(CompoundCreatorScreen.createScreen(null));
                        break;
                    case "direct_node":
                        minecraftClient.setScreen(DirectNodeScreen.createScreen(minecraftClient.level, pos, null));
                        break;
                    case "rail_path_editor":
                        // The upstream alpha screen was only a mode-toggle stub.
                        // The standalone item now opens hANTE's complete editor
                        // for the rail selected on the server, using the synced
                        // snapshot as a fallback until ClientData catches up.
                        minecraftClient.setScreen(new RailMoveToolScreen(editorRail, pos, editorPosEnd, () -> null));
                        break;
                    case "route_path_creator":
                        minecraftClient.setScreen(RoutePathCreatorScreen.createScreen(null));
                }
            });
        }
    }
}
