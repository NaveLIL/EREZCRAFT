package pro.erez.ntmcompat;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.entity.Entity;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import com.hbm.backport.SubLevelSpace;
import xaero.pac.common.server.api.OpenPACServerAPI;
import xaero.pac.common.server.player.config.api.v2.PlayerConfigOptions;

/** Read the current effective claim/subclaim settings on the server thread only. */
public final class ClaimGuard {
    private ClaimGuard() {}
    /** A rigid build cannot be pushed partly: protect it if any physical chunk is protected. */
    public static boolean blocksPhysicsBlast(ServerLevel level,dev.ryanhcode.sable.companion.SubLevelAccess sub) {
        if(!level.getServer().isSameThread())throw new IllegalStateException("Physics claim check off server thread");
        var api=OpenPACServerAPI.get(level.getServer());var bounds=sub.boundingBox();
        for(int x=Mth.floor(bounds.minX())>>4;x<=Mth.floor(Math.nextDown(bounds.maxX()))>>4;x++)
            for(int z=Mth.floor(bounds.minZ())>>4;z<=Mth.floor(Math.nextDown(bounds.maxZ()))>>4;z++){
                var claim=api.getServerClaimsManager().get(level.dimension().location(),x,z);
                if(claim==null)continue;
                var config=api.getChunkProtection().getConfig(claim,level.dimension().location());
                if(Boolean.TRUE.equals(config.getEffective(PlayerConfigOptions.PROTECT_CLAIMED_CHUNKS))
                        && !Boolean.TRUE.equals(config.getEffective(PlayerConfigOptions.CLAIM_EXCEPTION_BLOCKS_BY_EXPLOSIONS)))return true;
            }
        return false;
    }
    /** OPAC owns physical chunks, never the distant Sable storage plot coordinates. */
    public static boolean blocksAt(ServerLevel level,BlockPos plotPosition) {
        if(!level.getServer().isSameThread())throw new IllegalStateException("Physical claim check off server thread");
        var world=SubLevelSpace.toWorld(level,plotPosition.getX()+.5,plotPosition.getY()+.5,plotPosition.getZ()+.5);
        var api=OpenPACServerAPI.get(level.getServer());
        var claim=api.getServerClaimsManager().get(level.dimension().location(),Mth.floor(world.x)>>4,Mth.floor(world.z)>>4);
        if(claim==null)return false;
        var config=api.getChunkProtection().getConfig(claim,level.dimension().location());
        return Boolean.TRUE.equals(config.getEffective(PlayerConfigOptions.PROTECT_CLAIMED_CHUNKS))
                && !Boolean.TRUE.equals(config.getEffective(PlayerConfigOptions.CLAIM_EXCEPTION_BLOCKS_BY_EXPLOSIONS));
    }
    public static boolean blocksExplosion(LevelChunk chunk) {
        if(!(chunk.getLevel() instanceof ServerLevel level))return false;
        if(!level.getServer().isSameThread())throw new IllegalStateException("Claim check off server thread");
        var api=OpenPACServerAPI.get(level.getServer());
        var claim=api.getServerClaimsManager().get(level.dimension().location(),chunk.getPos().x,chunk.getPos().z);
        if(claim==null)return false;
        var config=api.getChunkProtection().getConfig(claim,level.dimension().location());
        return Boolean.TRUE.equals(config.getEffective(PlayerConfigOptions.PROTECT_CLAIMED_CHUNKS))
                && !Boolean.TRUE.equals(config.getEffective(PlayerConfigOptions.CLAIM_EXCEPTION_BLOCKS_BY_EXPLOSIONS));
    }
    public static boolean blocksEntityExplosion(Entity entity) {
        if(!(entity.level() instanceof ServerLevel level))return false;
        if(!level.getServer().isSameThread())throw new IllegalStateException("Entity claim check off server thread");
        var api=OpenPACServerAPI.get(level.getServer());
        var claim=api.getServerClaimsManager().get(level.dimension().location(),entity.chunkPosition().x,entity.chunkPosition().z);
        if(claim==null)return false;
        var config=api.getChunkProtection().getConfig(claim,level.dimension().location());
        return Boolean.TRUE.equals(config.getEffective(PlayerConfigOptions.PROTECT_CLAIMED_CHUNKS))
                && !Boolean.TRUE.equals(config.getEffective(PlayerConfigOptions.CLAIM_EXCEPTION_ENTITIES_BY_EXPLOSIONS));
    }
}
