package pro.erez.familyperimeter;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import xaero.pac.common.claims.player.api.IPlayerChunkClaimAPI;
import xaero.pac.common.server.api.OpenPACServerAPI;
import xaero.pac.common.server.claims.api.IServerClaimsManagerAPI;
import xaero.pac.common.server.claims.protection.api.IChunkProtectionAPI;
import xaero.pac.common.server.player.config.api.v2.IPlayerConfigAPI;
import xaero.pac.common.server.player.config.api.v2.PlayerConfigOptions;

/** The existing OPAC family profile remains the source of truth for this Minecraft perimeter. */
public final class FamilyClaim {
    public static final String PROFILE = "family_home";
    public static final int PROFILE_INDEX = 2;
    public static final Bounds ORIGINAL = new Bounds(-55, 185, -45, 195);
    public static final Bounds EXPANDED = new Bounds(-56, 184, -44, 196);

    private FamilyClaim() {}

    /** Returns null when the protected family profile does not exist. */
    public static Access resolve(ServerLevel level, UUID owner) {
        var api = OpenPACServerAPI.get(level.getServer());
        var config = api.getPlayerConfigManager().getLoadedConfig(owner);
        var profile = config == null ? null : config.getSubConfig(PROFILE);
        if (profile == null || profile.isBeingDeleted() || profile.getSubIndex() != PROFILE_INDEX
                || !profile.getEffective(PlayerConfigOptions.PROTECT_CLAIMED_CHUNKS)) return null;
        return new Access(owner, level.dimension().location(), api.getServerClaimsManager(), api.getChunkProtection(), profile);
    }

    static Access at(ServerLevel level, UUID owner, BlockPos origin) {
        var api = OpenPACServerAPI.get(level.getServer());
        var claims = api.getServerClaimsManager();
        var claim = claims.get(level.dimension().location(), origin);
        if (claim == null || !owner.equals(claim.getPlayerId())) return null;
        var config = api.getPlayerConfigManager().getLoadedConfig(owner);
        if (config == null) return null;
        var profile = config.getEffectiveSubConfig(claim.getSubConfigIndex());
        if (profile == null || profile.isBeingDeleted() || !profile.getEffective(PlayerConfigOptions.PROTECT_CLAIMED_CHUNKS)) return null;
        return new Access(owner, level.dimension().location(), claims, api.getChunkProtection(), profile);
    }

    /** Preflights the whole rectangle before adding anything and restores any added cells on failure. */
    public static Result claim(ServerLevel level, UUID owner, boolean apply) {
        if (!level.getServer().isSameThread()) {
            throw new IllegalStateException("Family claim changes require the Minecraft server thread");
        }
        if (level != level.getServer().overworld()) {
            throw new IllegalStateException("Family claim changes apply in the Overworld");
        }
        Access access = resolve(level, owner);
        if (access == null || !access.claims.isClaimable(access.dimension)) {
            throw new IllegalStateException("Expected the existing protected family_home subclaim #2");
        }
        var claims = access.claims;
        var info = claims.getPlayerInfo(owner);
        if (info == null) throw new IllegalStateException("Missing family owner claim data");
        var missing = new ArrayList<ChunkPos>();
        for (int x = EXPANDED.minX; x <= EXPANDED.maxX; x++) {
            for (int z = EXPANDED.minZ; z <= EXPANDED.maxZ; z++) {
                var existing = claims.get(access.dimension, x, z);
                if (access.belongs(existing)) continue;
                if (existing != null || ORIGINAL.contains(x, z)) {
                    throw new IllegalStateException("Unexpected claim at " + x + ", " + z);
                }
                missing.add(new ChunkPos(x, z));
            }
        }

        int total = info.getClaimCount();
        int limit = claims.getPlayerFullClaimLimit(owner);
        int bonusRequired = Math.max(0, total + missing.size() - limit);
        var result = new Result(EXPANDED.size() - missing.size(), missing.size(), total, limit, bonusRequired, apply);
        if (!apply || missing.isEmpty()) return result;

        var ownerConfig = OpenPACServerAPI.get(level.getServer()).getPlayerConfigManager().getLoadedConfig(owner);
        var bonus = PlayerConfigOptions.BONUS_CHUNK_CLAIMS;
        Integer priorRawBonus = ownerConfig.getRaw(bonus);
        int priorEffectiveBonus = ownerConfig.getEffective(bonus);
        List<ChunkPos> attempted = new ArrayList<>(missing.size());
        try {
            if (bonusRequired > 0) {
                ownerConfig.tryToSet(bonus, priorEffectiveBonus + bonusRequired);
                if (claims.getPlayerFullClaimLimit(owner) < total + missing.size()) {
                    throw new IllegalStateException("Cannot reserve the required OPAC claim allowance");
                }
            }
            for (ChunkPos chunk : missing) {
                attempted.add(chunk);
                var added = claims.claim(access.dimension, owner, PROFILE_INDEX, chunk.x, chunk.z, false);
                if (!access.belongs(added) || added.isForceloadable()) {
                    throw new IllegalStateException("OPAC refused to add " + chunk);
                }
            }
        } catch (RuntimeException failure) {
            for (ChunkPos chunk : attempted) {
                try {
                    if (access.belongs(claims.get(access.dimension, chunk))) {
                        claims.unclaim(access.dimension, chunk.x, chunk.z);
                    }
                } catch (RuntimeException rollback) {
                    failure.addSuppressed(rollback);
                }
            }
            if (bonusRequired > 0) {
                try {
                    if (priorRawBonus == null) ownerConfig.tryToReset(bonus);
                    else ownerConfig.tryToSet(bonus, priorRawBonus);
                    if (ownerConfig.getEffective(bonus) != priorEffectiveBonus) {
                        throw new IllegalStateException("OPAC claim allowance could not be restored");
                    }
                } catch (RuntimeException rollback) {
                    failure.addSuppressed(rollback);
                }
            }
            throw failure;
        }
        return result;
    }

    public record Access(UUID owner, ResourceLocation dimension, IServerClaimsManagerAPI claims,
                         IChunkProtectionAPI protection, IPlayerConfigAPI profile) {
        /** Checks the physical Minecraft chunk against OPAC's current ownership. */
        public boolean contains(BlockPos at) {
            return belongs(claims.get(dimension, at));
        }

        boolean contains(BlockPos at, int index) {
            var claim = claims.get(dimension, at);
            return claim != null && owner.equals(claim.getPlayerId()) && claim.getSubConfigIndex() == index;
        }

        int profileIndex() { return profile.getSubIndex(); }

        boolean unclaimed(BlockPos at) {
            return claims.get(dimension, at) == null;
        }

        /** Evaluates the active OPAC full-access group for the supplied UUID. */
        public boolean mayPass(UUID player) {
            return owner.equals(player)
                    || protection.checkPlayerGroupExceptionOption(PlayerConfigOptions.FULL_ACCESS, profile, player);
        }

        private boolean belongs(IPlayerChunkClaimAPI existing) {
            return existing != null && owner.equals(existing.getPlayerId())
                    && existing.getSubConfigIndex() == PROFILE_INDEX;
        }
    }

    public record Bounds(int minX, int minZ, int maxX, int maxZ) {
        boolean contains(int x, int z) {
            return x >= minX && x <= maxX && z >= minZ && z <= maxZ;
        }

        int size() {
            return (maxX - minX + 1) * (maxZ - minZ + 1);
        }
    }

    public record Result(int previouslyClaimed, int missing, int ownerTotalBefore, int ownerLimitBefore,
                         int addedBonus, boolean applied) {
        public String status() {
            return "claimedBefore=" + previouslyClaimed + " available=" + missing
                    + " totalBefore=" + ownerTotalBefore + " limitBefore=" + ownerLimitBefore
                    + " bonusNeeded=" + addedBonus + " applied=" + applied
                    + " claimedAfter=" + (previouslyClaimed + (applied ? missing : 0));
        }
    }
}
