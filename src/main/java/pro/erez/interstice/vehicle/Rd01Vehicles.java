package pro.erez.interstice.vehicle;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.*;
import pro.erez.interstice.Interstice;

public final class Rd01Vehicles {
    private static final DeferredRegister<Block> BLOCKS=DeferredRegister.create(BuiltInRegistries.BLOCK,Interstice.ID);
    private static final DeferredRegister<Item> ITEMS=DeferredRegister.create(BuiltInRegistries.ITEM,Interstice.ID);
    private static final DeferredRegister<BlockEntityType<?>> ENTITIES=DeferredRegister.create(BuiltInRegistries.BLOCK_ENTITY_TYPE,Interstice.ID);
    private static final DeferredRegister<EntityType<?>> ACTORS=DeferredRegister.create(BuiltInRegistries.ENTITY_TYPE,Interstice.ID);
    private static final DeferredRegister<net.minecraft.world.inventory.MenuType<?>> MENUS=DeferredRegister.create(BuiltInRegistries.MENU,Interstice.ID);
    public static final DeferredHolder<Block,Rd01Block> PART=BLOCKS.register("rd01_part",Rd01Block::new);
    public static final DeferredHolder<Block,Rd01Block.Control> CONTROL=BLOCKS.register("rd01_controller",Rd01Block.Control::new);
    public static final DeferredHolder<Block,Rd01WheelBlock> WHEEL=BLOCKS.register("rd01_wheel_mount",Rd01WheelBlock::new);
    public static final DeferredHolder<Item,Item> TIRE=ITEMS.register("rd01_tire",()->new Item(new Item.Properties().stacksTo(1)));
    public static final DeferredHolder<Item,Rd01BlueprintItem> BLUEPRINT=ITEMS.register("rd01_blueprint",Rd01BlueprintItem::new);
    public static final DeferredHolder<Item,Item> MIX=ITEMS.register("road_mix",()->new Item(new Item.Properties()));
    public static final DeferredHolder<Item,Item> BRIDGE_MODULE=ITEMS.register("road_bridge_module",()->new Item(new Item.Properties()));
    public static final DeferredHolder<Block,RoadSurfaceBlock> ASPHALT=BLOCKS.register("asphalt_road",RoadSurfaceBlock::new);
    public static final DeferredHolder<Block,RoadSurfaceBlock> FOUNDATION=BLOCKS.register("road_foundation",RoadSurfaceBlock::new);
    public static final DeferredHolder<Block,RoadSurfaceBlock> DECK=BLOCKS.register("bridge_road_deck",RoadSurfaceBlock::new);
    public static final DeferredHolder<Block,Block> PIER=BLOCKS.register("road_bridge_support",()->new Block(Block.Properties.ofFullCopy(net.minecraft.world.level.block.Blocks.IRON_BLOCK).strength(4,30)));
    public static final DeferredHolder<Block,Block> FILL_BLOCK=BLOCKS.register("road_fill",()->new Block(Block.Properties.ofFullCopy(net.minecraft.world.level.block.Blocks.STONE).strength(2,8)));
    public static final DeferredHolder<net.minecraft.world.inventory.MenuType<?>,net.minecraft.world.inventory.MenuType<RoadInventoryMenu>> INVENTORY_MENU=MENUS.register("rd01_inventory",()->net.neoforged.neoforge.common.extensions.IMenuTypeExtension.create(RoadInventoryMenu::new));
    public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<Rd01Controller>> CONTROL_ENTITY=ENTITIES.register("rd01_controller",()->BlockEntityType.Builder.of(Rd01Controller::new,CONTROL.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<Rd01WheelEntity>> WHEEL_ENTITY=ENTITIES.register("rd01_wheel",()->BlockEntityType.Builder.of(Rd01WheelEntity::new,WHEEL.get()).build(null));
    public static final DeferredHolder<EntityType<?>,EntityType<Rd01SeatEntity>> SEAT_ENTITY=ACTORS.register("rd01_seat",()->EntityType.Builder.<Rd01SeatEntity>of(Rd01SeatEntity::new,MobCategory.MISC).sized(.5f,.5f).clientTrackingRange(10).updateInterval(1).build("rd01_seat"));
    public static void register(IEventBus bus){BLOCKS.register(bus);ITEMS.register(bus);ENTITIES.register(bus);ACTORS.register(bus);MENUS.register(bus);bus.addListener((net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent e)->{if(e.getTabKey().location().equals(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(Interstice.ID,"fluids"))){e.accept(BLUEPRINT.get());e.accept(MIX.get());e.accept(BRIDGE_MODULE.get());}});bus.addListener((net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent e)->e.registerBlockEntity(net.neoforged.neoforge.capabilities.Capabilities.ItemHandler.BLOCK,CONTROL_ENTITY.get(),(entity,side)->entity.inventory.automation()));bus.addListener(Rd01Network::register);if(net.neoforged.fml.loading.FMLEnvironment.dist.isClient())pro.erez.interstice.client.Rd01Client.register(bus);}
    public static net.minecraft.world.level.block.state.BlockState state(Rd01Data.Cell c){if(c.pos().equals(Rd01Data.CONTROL))return CONTROL.get().defaultBlockState();for(var m:Rd01Data.MOUNTS)if(c.pos().equals(m.pos()))return WHEEL.get().defaultBlockState().setValue(Rd01WheelBlock.SLOT,m.slot()).setValue(dev.ryanhcode.offroad.content.blocks.wheel_mount.WheelMountBlock.HORIZONTAL_FACING,m.side()<0?net.minecraft.core.Direction.WEST:net.minecraft.core.Direction.EAST);return PART.get().defaultBlockState().setValue(Rd01Block.CELL,c.id());}
    private Rd01Vehicles(){}
}
