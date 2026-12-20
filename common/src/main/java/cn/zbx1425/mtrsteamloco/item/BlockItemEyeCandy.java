package cn.zbx1425.mtrsteamloco.item;

import cn.zbx1425.mtrsteamloco.Main;
import cn.zbx1425.mtrsteamloco.block.BlockEyeCandy;
import cn.zbx1425.mtrsteamloco.data.EyeCandyProperties;
import cn.zbx1425.mtrsteamloco.data.EyeCandyRegistry;
import mtr.mappings.RegistryUtilities;
import mtr.mappings.Text;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

public class BlockItemEyeCandy extends BlockItem {
    public BlockItemEyeCandy(Block block) {
        super(block, RegistryUtilities.createItemProperties(() -> Main.EYE_CANDY_TAB));
    }

    @Override
    public void appendHoverText(ItemStack stack, Level level, List<Component> list, TooltipFlag flag) {
        CompoundTag tag = stack.getTagElement("BlockEntityTag");
        if (tag != null && tag.contains("prefabId")) {
            final String prefabId = tag.getString("prefabId");
            EyeCandyProperties properties = EyeCandyRegistry.getProperty(prefabId);
            if (properties != null) {
                list.add(properties.name);
            } else {
                list.add(Text.literal(prefabId));
            }
        }
    }

    #if MC_VERSION <= "11902"
    @Override
    public void fillItemCategory(CreativeModeTab category, net.minecraft.core.NonNullList<ItemStack> items) {
        if (category == Main.EYE_CANDY_TAB) {
            Client.fillItemCategory(items);
        }
    }
    #endif

    public static class Client {
        /**
         * Rebuilt whenever the creative inventory asks for this tab, so it always reflects
         * the currently installed resource packs and their reloadable eye-candy catalog.
         */
        public static void fillItemCategory(List<ItemStack> items) {
            items.add(new ItemStack(Main.ITEM_EYE_CANDY.get()));
            List<Map.Entry<String, EyeCandyProperties>> entries = new ArrayList<>(EyeCandyRegistry.elements.entrySet());
            entries.sort(Comparator.comparing(Map.Entry::getKey, String.CASE_INSENSITIVE_ORDER));
            for (Map.Entry<String, EyeCandyProperties> entry : entries) {
                EyeCandyProperties prop = entry.getValue();
                ItemStack stack = new ItemStack(Main.ITEM_EYE_CANDY.get());
                CompoundTag tag = stack.getOrCreateTagElement("BlockEntityTag");
                tag.putString("prefabId", entry.getKey());
                if (prop != null && prop.name != null) {
                    stack.setHoverName(prop.name.copy());
                }
                items.add(stack);
            }
        }
    }
}
