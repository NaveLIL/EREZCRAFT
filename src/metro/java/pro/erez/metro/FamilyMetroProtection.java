package pro.erez.metro;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.level.PistonEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

@EventBusSubscriber(modid = Metro.ID)
public final class FamilyMetroProtection {
    private static final ResourceLocation WRENCH = ResourceLocation.parse("create:wrench");
    private FamilyMetroProtection() {}

    @SubscribeEvent
    public static void breakBlock(BlockEvent.BreakEvent event) {
        if (event.getLevel() instanceof ServerLevel level && FamilyMetro.protectedCell(level, event.getPos())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void placeBlock(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        if (FamilyMetro.protectedCell(level, event.getPos()) || event instanceof BlockEvent.EntityMultiPlaceEvent multi
                && multi.getReplacedBlockSnapshots().stream().anyMatch(snapshot ->
                        FamilyMetro.protectedCell(level, snapshot.getPos()))) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void useTool(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        var item = event.getItemStack().getItem();
        var at = event.getPos();
        boolean bucket = item instanceof BucketItem;
        if (!bucket && !WRENCH.equals(BuiltInRegistries.ITEM.getKey(item))) return;
        if (FamilyMetro.protectedCell(level, at)
                || (bucket && FamilyMetro.protectedCell(level, at.relative(event.getFace())))) {
            event.setCancellationResult(InteractionResult.FAIL);
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void explosion(ExplosionEvent.Detonate event) {
        if (event.getLevel() instanceof ServerLevel level && Level.OVERWORLD.equals(level.dimension())) {
            event.getAffectedBlocks().removeIf(pos -> FamilyMetro.protectedCell(level, pos));
        }
    }

    @SubscribeEvent
    public static void piston(PistonEvent.Pre event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !FamilyMetro.protectedNear(level, event.getPos())) return;
        if (FamilyMetro.protectedCell(level, event.getPos()) || FamilyMetro.protectedCell(level, event.getFaceOffsetPos())) {
            event.setCanceled(true);
            return;
        }
        var movement = event.getStructureHelper();
        if (movement == null || !movement.resolve()) return;
        for (BlockPos pos : movement.getToDestroy()) {
            if (FamilyMetro.protectedCell(level, pos)) {
                event.setCanceled(true);
                return;
            }
        }
        for (BlockPos source : movement.getToPush()) {
            if (FamilyMetro.protectedCell(level, source)
                    || FamilyMetro.protectedCell(level, source.relative(movement.getPushDirection()))) {
                event.setCanceled(true);
                return;
            }
        }
    }
}
