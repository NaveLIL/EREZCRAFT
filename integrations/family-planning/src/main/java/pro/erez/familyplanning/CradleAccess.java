package pro.erez.familyplanning;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.fml.ModList;

final class CradleAccess {
    private CradleAccess() {}

    static boolean allowed(ServerPlayer player, BlockPos pos) {
        return allowed(player, player.serverLevel(), pos);
    }

    static boolean allowed(ServerPlayer player, ServerLevel level, BlockPos pos) {
        if (!level.hasChunkAt(pos) || !level.getWorldBorder().isWithinBounds(pos)) return false;
        if (ModList.get().isLoaded("sable") && !SableAccess.stationary(level, pos)) return false;
        return allowedUnloadedOrigin(player, level, pos);
    }

    static boolean allowedUnloadedOrigin(ServerPlayer player, BlockPos pos) {
        return allowedUnloadedOrigin(player, player.serverLevel(), pos);
    }

    static boolean allowedUnloadedOrigin(ServerPlayer player, ServerLevel level, BlockPos pos) {
        return level.getWorldBorder().isWithinBounds(pos)
            && (!ModList.get().isLoaded("openpartiesandclaims") || ClaimsAccess.allowed(player, level, pos));
    }

    private static final class SableAccess {
        static boolean stationary(ServerLevel level, BlockPos pos) {
            return dev.ryanhcode.sable.Sable.HELPER.getContaining(level, pos) == null;
        }
    }

    private static final class ClaimsAccess {
        static boolean allowed(ServerPlayer player, ServerLevel level, BlockPos pos) {
            var api = xaero.pac.common.server.api.OpenPACServerAPI.get(player.server);
            ChunkPos chunk = new ChunkPos(pos);
            return api != null && api.getChunkProtection().hasChunkAccess(player.getUUID(),
                level.dimension().location(), chunk.x, chunk.z);
        }
    }
}
