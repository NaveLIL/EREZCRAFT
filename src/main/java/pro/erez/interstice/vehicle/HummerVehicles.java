package pro.erez.interstice.vehicle;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.*;
import pro.erez.interstice.Interstice;

public final class HummerVehicles {
    private static final DeferredRegister<Block> BLOCKS=DeferredRegister.create(BuiltInRegistries.BLOCK,Interstice.ID);
    private static final DeferredRegister<Item> ITEMS=DeferredRegister.create(BuiltInRegistries.ITEM,Interstice.ID);
    private static final DeferredRegister<BlockEntityType<?>> ENTITIES=DeferredRegister.create(BuiltInRegistries.BLOCK_ENTITY_TYPE,Interstice.ID);
    private static final DeferredRegister<EntityType<?>> ACTORS=DeferredRegister.create(BuiltInRegistries.ENTITY_TYPE,Interstice.ID);
    public static final DeferredHolder<Block,HummerBlock> PART=BLOCKS.register("hummer_part",HummerBlock::new);
    public static final DeferredHolder<Block,HummerBlock.Control> CONTROL=BLOCKS.register("hummer_controller",HummerBlock.Control::new);
    public static final DeferredHolder<Block,HummerWheelBlock> WHEEL=BLOCKS.register("hummer_wheel_mount",HummerWheelBlock::new);
    public static final DeferredHolder<Item,Item> TIRE=ITEMS.register("hummer_tire",()->new Item(new Item.Properties().stacksTo(1)));
    public static final DeferredHolder<Item,HummerBlueprintItem> BLUEPRINT=ITEMS.register("hummer_blueprint",HummerBlueprintItem::new);
    public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<HummerController>> CONTROL_ENTITY=ENTITIES.register("hummer_controller",()->BlockEntityType.Builder.of(HummerController::new,CONTROL.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<HummerWheelEntity>> WHEEL_ENTITY=ENTITIES.register("hummer_wheel",()->BlockEntityType.Builder.of(HummerWheelEntity::new,WHEEL.get()).build(null));
    public static final DeferredHolder<EntityType<?>,EntityType<HummerSeatEntity>> SEAT_ENTITY=ACTORS.register("hummer_seat",()->EntityType.Builder.<HummerSeatEntity>of(HummerSeatEntity::new,MobCategory.MISC).sized(.5f,.5f).clientTrackingRange(10).updateInterval(1).build("hummer_seat"));
    public static void register(IEventBus bus){BLOCKS.register(bus);ITEMS.register(bus);ENTITIES.register(bus);ACTORS.register(bus);bus.addListener((net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent e)->{if(e.getTabKey().location().equals(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(Interstice.ID,"fluids")))e.accept(BLUEPRINT.get());});bus.addListener(HummerNetwork::register);if(net.neoforged.fml.loading.FMLEnvironment.dist.isClient())pro.erez.interstice.client.HummerClient.register(bus);}
    public static net.minecraft.world.level.block.state.BlockState state(HummerData.Cell c){if(c.pos().equals(HummerData.CONTROL))return CONTROL.get().defaultBlockState();for(var m:HummerData.MOUNTS)if(c.pos().equals(m.pos()))return WHEEL.get().defaultBlockState().setValue(HummerWheelBlock.SLOT,m.slot()).setValue(dev.ryanhcode.offroad.content.blocks.wheel_mount.WheelMountBlock.HORIZONTAL_FACING,m.side()<0?net.minecraft.core.Direction.WEST:net.minecraft.core.Direction.EAST);return PART.get().defaultBlockState().setValue(HummerBlock.CELL,c.id());}
    private HummerVehicles(){}
}
