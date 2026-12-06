package land.webgui;

import java.util.ArrayList;
import java.util.List;
import land.webgui.protocol.ItemRules;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
//? if >=1.20.5 {
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
//? } else {
/*import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;*/
//? }

/** An item as {@link ItemRules} sees it: what it is, what it is called, and its custom data. */
final class ModItemView implements ItemRules.Item {
    private final ItemStack stack;
    private CompoundTag data;

    ModItemView(ItemStack stack) {
        this.stack = stack;
    }

    @Override
    public String material() {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }

    @Override
    public String name() {
        //? if >=1.20.5 {
        Component name = stack.get(DataComponents.CUSTOM_NAME);
        return name == null ? null : name.getString();
        //? } else {
        /*return stack.hasCustomHoverName() ? stack.getHoverName().getString() : null;
        *///? }
    }

    @Override
    public List<String> lore() {
        List<String> out = new ArrayList<>();
        //? if >=1.20.5 {
        ItemLore lore = stack.get(DataComponents.LORE);
        if (lore != null) {
            for (Component line : lore.lines()) out.add(line.getString());
        }
        //? } else {
        /*CompoundTag tag = stack.getTag();
        if (tag == null) return out;
        ListTag lines = tag.getCompound("display").getList("Lore", Tag.TAG_STRING);
        for (int i = 0; i < lines.size(); i++) {
            try {
                Component line = Component.Serializer.fromJson(lines.getString(i));
                if (line != null) out.add(line.getString());
            } catch (RuntimeException ignored) {
                // A line that is not a text component reads as nothing.
            }
        }
        *///? }
        return out;
    }

    @Override
    public Integer customModelData() {
        //? if >=1.21.4 {
        var cmd = stack.get(DataComponents.CUSTOM_MODEL_DATA);
        return cmd == null || cmd.floats().isEmpty() ? null : (int) (float) cmd.floats().get(0);
        //? } else if >=1.20.5 {
        /*var cmd = stack.get(DataComponents.CUSTOM_MODEL_DATA);
        return cmd == null ? null : cmd.value();
        *///? } else {
        /*CompoundTag tag = stack.getTag();
        return tag != null && tag.contains("CustomModelData", Tag.TAG_ANY_NUMERIC) ? tag.getInt("CustomModelData") : null;
        *///? }
    }

    @Override
    public String itemModel() {
        //? if >=1.21.2 {
        var model = stack.get(DataComponents.ITEM_MODEL);
        return model == null ? null : model.toString();
        //? } else {
        /*return null;
        *///? }
    }

    @Override
    public String data(String... path) {
        if (data == null) {
            //? if >=1.20.5 {
            CustomData custom = stack.get(DataComponents.CUSTOM_DATA);
            data = custom == null ? new CompoundTag() : custom.copyTag();
            //? } else {
            /*CompoundTag tag = stack.getTag();
            data = tag == null ? new CompoundTag() : tag;
            *///? }
        }
        CompoundTag at = data;
        for (int i = 0; i < path.length - 1; i++) {
            //? if >=1.21.5 {
            at = at.getCompoundOrEmpty(path[i]);
            //? } else {
            /*at = at.getCompound(path[i]);
            *///? }
        }
        //? if >=1.21.5 {
        String v = at.getStringOr(path[path.length - 1], "");
        //? } else {
        /*String v = at.getString(path[path.length - 1]);
        *///? }
        return v.isEmpty() ? null : v;
    }
}
