package pro.erez.interstice.gear;

import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import pro.erez.interstice.Interstice;
import pro.erez.interstice.tide.TidalLanternBlock;

public final class ShoreEquipment {
    private static final String LINING = "interstice_rimacaris_lining";
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(BuiltInRegistries.BLOCK, Interstice.ID);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(BuiltInRegistries.ITEM, Interstice.ID);
    public static final DeferredHolder<Item, Item> SCALE = ITEMS.register("lumenella_scale", () -> new Item(new Item.Properties()));
    public static final DeferredHolder<Block, TidalLanternBlock> LANTERN = BLOCKS.register("tidal_lantern", TidalLanternBlock::new);
    public static final DeferredHolder<Item, Item> LANTERN_ITEM = ITEMS.register("tidal_lantern",
            () -> new BlockItem(LANTERN.get(), new Item.Properties()));
    public static final DeferredHolder<Item, Item> BOOT_LINING = ITEMS.register("rimacaris_boot_lining", BootLining::new);

    private ShoreEquipment() {}

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        NeoForge.EVENT_BUS.addListener(ShoreEquipment::tooltip);
    }

    public static void displayItems(CreativeModeTab.Output output) {
        output.accept(SCALE.get());
        output.accept(LANTERN_ITEM.get());
        output.accept(BOOT_LINING.get());
    }

    private static boolean boots(ItemStack stack) {
        return stack.getCount() == 1 && stack.getItem() instanceof ArmorItem armor
                && armor.getEquipmentSlot() == EquipmentSlot.FEET;
    }

    private static boolean applyLining(ItemStack stack) {
        if (!boots(stack) || hasLining(stack)) return false;
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putBoolean(LINING, true));
        return true;
    }

    public static boolean hasLining(ItemStack stack) {
        return boots(stack) && stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getBoolean(LINING);
    }

    static void spendLining(ServerPlayer player, ItemStack stack) {
        var tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        tag.remove(LINING);
        if (tag.isEmpty()) stack.remove(DataComponents.CUSTOM_DATA);
        else stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        player.getInventory().setChanged();
        player.displayClientMessage(Component.translatable("message.interstice.rimacaris_lining_spent"), true);
    }

    private static void tooltip(ItemTooltipEvent event) {
        if (hasLining(event.getItemStack())) {
            event.getToolTip().add(Component.translatable("tooltip.interstice.rimacaris_lining_ready"));
        }
    }

    private static final class BootLining extends Item {
        private BootLining() {
            super(new Item.Properties());
        }

        @Override
        public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
            ItemStack consumed = player.getItemInHand(hand);
            ItemStack target = player.getItemInHand(hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
            if (!boots(target)) target = player.getItemBySlot(EquipmentSlot.FEET);
            if (!boots(target) || hasLining(target)) {
                if (!level.isClientSide) player.displayClientMessage(Component.translatable("message.interstice.rimacaris_lining_target"), true);
                return InteractionResultHolder.fail(consumed);
            }
            if (!level.isClientSide && applyLining(target)) {
                if (!player.isCreative()) consumed.shrink(1);
                player.getInventory().setChanged();
                player.inventoryMenu.broadcastChanges();
                player.displayClientMessage(Component.translatable("message.interstice.rimacaris_lining_applied"), true);
            }
            return InteractionResultHolder.sidedSuccess(consumed, level.isClientSide);
        }

        @Override
        public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> text, TooltipFlag flags) {
            text.add(Component.translatable("tooltip.interstice.rimacaris_boot_lining"));
        }
    }
}
