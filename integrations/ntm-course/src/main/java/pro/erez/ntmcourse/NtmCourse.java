package pro.erez.ntmcourse;

import com.hbm.blockentity.machine.BlockEntityMachineShredder;
import com.hbm.blockentity.machine.BlockEntityReactorZirnox;
import com.hbm.inventory.container.MenuMachineShredder;
import com.hbm.inventory.container.MenuReactorZirnox;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.fml.common.Mod;

@Mod(NtmCourse.ID)
public final class NtmCourse {
    public static final String ID = "erez_ntm";
    private static final ResourceLocation SHREDDER = id("produce_shredder");
    private static final ResourceLocation STEAM = id("produce_zirnox_steam");

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(ID, path);
    }

    public static Component label(String key, Object... arguments) {
        return Component.translatable(ID + "." + key, arguments);
    }

    public static int shredderSugar(BlockEntityMachineShredder machine) {
        int total = 0;
        for (int slot = BlockEntityMachineShredder.SLOT_OUTPUT_START; slot < BlockEntityMachineShredder.SLOT_OUTPUT_END; slot++) {
            var stack = machine.getItem(slot);
            if (stack.is(Items.SUGAR)) total += stack.getCount();
        }
        return total;
    }

    public static void producedSugar(BlockEntityMachineShredder machine) {
        award(machine, SHREDDER);
    }

    public static void producedSteam(BlockEntityReactorZirnox machine) {
        award(machine, STEAM);
    }

    private static void award(BlockEntity machine, ResourceLocation id) {
        if (!(machine.getLevel() instanceof ServerLevel level) || level.players().isEmpty()) return;
        var advancement = level.getServer().getAdvancements().get(id);
        if (advancement == null) return;
        for (var player : level.players()) {
            if (player.isSpectator() || player.isCreative() || player.distanceToSqr(
                machine.getBlockPos().getX() + 0.5, machine.getBlockPos().getY() + 0.5,
                machine.getBlockPos().getZ() + 0.5) > 64) continue;
            var menu = player.containerMenu;
            boolean observing = menu instanceof MenuReactorZirnox reactorMenu && reactorMenu.blockEntity() == machine;
            if (menu instanceof MenuMachineShredder) {
                observing = menu.slots.stream().anyMatch(slot -> slot.container == machine);
            }
            if (observing && !player.getAdvancements().getOrStartProgress(advancement).isDone()) {
                player.getAdvancements().award(advancement, "production");
            }
        }
    }
}
