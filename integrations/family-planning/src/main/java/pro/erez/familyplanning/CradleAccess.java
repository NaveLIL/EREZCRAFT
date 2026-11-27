package pro.erez.familyplanning;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.fml.ModList;

final class CradleAccess {
    private CradleAccess() {}

    static boolean allowed(ServerPlayer player, BlockPos pos) {
        var level = player.serverLevel();
        if (!level.hasChunkAt(pos) || !level.getWorldBorder().isWithinBounds(pos)) return false;
        if (ModList.get().isLoaded("sable") && !SableAccess.stationary(player, pos)) return false;
        return !ModList.get().isLoaded("openpartiesandclaims") || ClaimsAccess.allowed(player, pos);
    }

    private static final class SableAccess {
        static boolean stationary(ServerPlayer player, BlockPos pos) {
            return dev.ryanhcode.sable.Sable.HELPER.getContaining(player.serverLevel(), pos) == null;
        }
    }

    private static final class ClaimsAccess {
        static boolean allowed(ServerPlayer player, BlockPos pos) {
            var api = xaero.pac.common.server.api.OpenPACServerAPI.get(player.server);
            ChunkPos chunk = new ChunkPos(pos);
            return api != null && api.getChunkProtection().hasChunkAccess(player.getUUID(),
                player.serverLevel().dimension().location(), chunk.x, chunk.z);
        }
    }
}
