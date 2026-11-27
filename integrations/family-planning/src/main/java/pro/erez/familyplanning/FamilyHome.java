package pro.erez.familyplanning;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BedPart;

/** Optional stations in the child's stationary home area. Coordinates are in the cradle's dimension. */
record FamilyHome(Long bed, Long play, Long yard, Long garden) {
    static final FamilyHome EMPTY = new FamilyHome(null, null, null, null);
    static final long GROWN_TICKS = 3 * FamilyTimeline.DAY_TICKS;

    enum Place { BED, PLAY, YARD, GARDEN }

    FamilyHome with(Place place, BlockPos pos) {
        Long packed = pos == null ? null : pos.asLong();
        return switch (place) {
            case BED -> new FamilyHome(packed, play, yard, garden);
            case PLAY -> new FamilyHome(bed, packed, yard, garden);
            case YARD -> new FamilyHome(bed, play, packed, garden);
            case GARDEN -> new FamilyHome(bed, play, yard, packed);
        };
    }

    BlockPos get(Place place) {
        Long packed = switch (place) {
            case BED -> bed;
            case PLAY -> play;
            case YARD -> yard;
            case GARDEN -> garden;
        };
        return packed == null ? null : BlockPos.of(packed);
    }

    static boolean canAssign(ServerPlayer player, FamilyLedger.Child child, Place place, BlockPos pos) {
        var home = child.home();
        if (!child.canCare(player.getUUID()) || home == null || pos == null
                || !player.serverLevel().dimension().location().toString().equals(home.dimension())
                || player.distanceToSqr(pos.getCenter()) > 36) return false;
        BlockPos cradle = BlockPos.of(home.position());
        return CradleAccess.allowed(player, cradle) && home.nonce().equals(FamilyCradle.nonce(player.serverLevel(), cradle))
            && usable(player, cradle, place, pos) != null;
    }

    static BlockPos usable(ServerPlayer player, BlockPos cradle, Place place, BlockPos pos) {
        if (pos == null || !within(cradle, pos, FamilyChild.WALK_RADIUS) || !CradleAccess.allowed(player, pos)) return null;
        return switch (place) {
            case BED -> bedHead(player, cradle, pos);
            case PLAY, YARD -> FamilyChild.safeFamilyGround(player.serverLevel(), pos) ? pos : null;
            case GARDEN -> {
                var state = player.serverLevel().getBlockState(pos);
                yield state.is(Blocks.CARROTS) || state.is(Blocks.POTATOES) ? pos : null;
            }
        };
    }

    static boolean within(BlockPos cradle, BlockPos position, int radius) {
        return cradle.distSqr(position) <= radius * radius && Math.abs(position.getY() - cradle.getY()) <= 3;
    }

    private static BlockPos bedHead(ServerPlayer player, BlockPos cradle, BlockPos pos) {
        var level = player.serverLevel();
        var state = level.getBlockState(pos);
        if (!state.is(BlockTags.BEDS) || !state.hasProperty(BedBlock.PART) || !state.hasProperty(BedBlock.FACING)) return null;
        var direction = state.getValue(BedBlock.FACING);
        BlockPos head = state.getValue(BedBlock.PART) == BedPart.HEAD ? pos : pos.relative(direction);
        BlockPos foot = head.relative(direction.getOpposite());
        if (!within(cradle, head, FamilyChild.WALK_RADIUS) || !within(cradle, foot, FamilyChild.WALK_RADIUS)
                || !CradleAccess.allowed(player, head) || !CradleAccess.allowed(player, foot)) return null;
        var headState = level.getBlockState(head);
        var footState = level.getBlockState(foot);
        return headState.is(state.getBlock()) && headState.getValue(BedBlock.PART) == BedPart.HEAD
                && headState.getValue(BedBlock.FACING) == direction && footState.is(state.getBlock())
                && footState.getValue(BedBlock.PART) == BedPart.FOOT && footState.getValue(BedBlock.FACING) == direction
                && level.getBlockState(head.above()).getCollisionShape(level, head.above()).isEmpty() ? head : null;
    }
}
