package pro.erez.familyplanning;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.List;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.TagParser;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

final class ChildEquipment {
    static final String FOOD = "food";
    static final List<EquipmentSlot> ARMOR = List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
        EquipmentSlot.FEET);
    static final List<EquipmentSlot> WORN = List.of(EquipmentSlot.MAINHAND, EquipmentSlot.HEAD, EquipmentSlot.CHEST,
        EquipmentSlot.LEGS, EquipmentSlot.FEET);

    private ChildEquipment() {}

    static boolean weapon(ItemStack stack) {
        return stack.is(ItemTags.SWORDS) || stack.is(ItemTags.AXES);
    }

    static boolean food(ItemStack stack) {
        var food = stack.get(DataComponents.FOOD);
        return food != null && food.nutrition() > 0 && food.effects().isEmpty() && food.usingConvertsTo().isEmpty();
    }

    static String slot(FamilyChild child, ItemStack stack) {
        if (weapon(stack)) return EquipmentSlot.MAINHAND.getName();
        if (food(stack)) return FOOD;
        return ARMOR.stream().filter(slot -> hasArmorTag(stack, slot) && child.getEquipmentSlotForItem(stack) == slot)
            .map(EquipmentSlot::getName).findFirst().orElse(null);
    }

    private static boolean hasArmorTag(ItemStack stack, EquipmentSlot slot) {
        return switch (slot) {
            case HEAD -> stack.is(ItemTags.HEAD_ARMOR);
            case CHEST -> stack.is(ItemTags.CHEST_ARMOR);
            case LEGS -> stack.is(ItemTags.LEG_ARMOR);
            case FEET -> stack.is(ItemTags.FOOT_ARMOR);
            default -> false;
        };
    }

    static ItemStack decode(HolderLookup.Provider registries, String saved) {
        if (saved == null) return ItemStack.EMPTY;
        try {
            return ItemStack.parse(registries, TagParser.parseTag(saved))
                .orElseThrow(() -> new IllegalArgumentException("Invalid family equipment"));
        } catch (CommandSyntaxException error) {
            throw new IllegalArgumentException("Invalid family equipment", error);
        }
    }
}
