package pro.erez.familyplanning;

import com.mojang.serialization.MapCodec;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class FamilyCradle extends HorizontalDirectionalBlock implements EntityBlock {
    private static final MapCodec<FamilyCradle> CODEC = simpleCodec(FamilyCradle::new);
    private static final DeferredRegister<Block> BLOCKS =
            DeferredRegister.create(BuiltInRegistries.BLOCK, FamilyPlanning.ID);
    private static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(BuiltInRegistries.ITEM, FamilyPlanning.ID);
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(BuiltInRegistries.BLOCK_ENTITY_TYPE, FamilyPlanning.ID);
    private static final DeferredHolder<Block, FamilyCradle> CRADLE = BLOCKS.register("cradle", () ->
            new FamilyCradle(Properties.ofFullCopy(Blocks.SPRUCE_PLANKS).noOcclusion().pushReaction(PushReaction.BLOCK)));
    private static final DeferredHolder<Item, BlockItem> CRADLE_ITEM = ITEMS.register("cradle",
            () -> new BlockItem(CRADLE.get(), new Item.Properties()));
    private static final DeferredHolder<BlockEntityType<?>, BlockEntityType<CradleIdentity>> CRADLE_ENTITY =
            BLOCK_ENTITIES.register("cradle", () -> BlockEntityType.Builder.of(CradleIdentity::new, CRADLE.get()).build(null));

    private static final VoxelShape LONG_X_SHAPE = shape(false);
    private static final VoxelShape LONG_Z_SHAPE = shape(true);

    private FamilyCradle(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        BLOCK_ENTITIES.register(bus);
        bus.addListener(FamilyCradle::addCreativeItem);
    }

    private static void addCreativeItem(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey().equals(CreativeModeTabs.FUNCTIONAL_BLOCKS)) {
            event.accept(CRADLE_ITEM.get());
        }
    }

    public static boolean isCradle(BlockState state) {
        return state.is(CRADLE.get());
    }

    public static BlockEntityType<CradleIdentity> entityType() {
        return CRADLE_ENTITY.get();
    }

    /** Returns the installation ID, or null when there is no cradle block entity at this position. */
    public static UUID nonce(ServerLevel level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof CradleIdentity identity ? identity.nonce() : null;
    }

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        BlockPos floor = pos.below();
        return level.getBlockState(floor).isFaceSturdy(level, floor, Direction.UP);
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighborState,
                                     LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        if (direction == Direction.DOWN && !state.canSurvive(level, pos)) {
            return Blocks.AIR.defaultBlockState();
        }
        return super.updateShape(state, direction, neighborState, level, pos, neighborPos);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(FACING).getAxis() == Direction.Axis.X ? LONG_Z_SHAPE : LONG_X_SHAPE;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer serverPlayer) {
            FamilyPlanning.atCradle(serverPlayer, pos);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new CradleIdentity(pos, state);
    }

    private static VoxelShape shape(boolean rotated) {
        return Shapes.or(
                box(rotated, 1, 3, 2, 15, 6, 14),
                box(rotated, 1, 6, 2, 2, 10, 14),
                box(rotated, 14, 6, 2, 15, 10, 14),
                box(rotated, 2, 6, 2, 14, 8, 3),
                box(rotated, 2, 6, 13, 14, 8, 14),
                box(rotated, 2, 0, 3, 14, 3, 5),
                box(rotated, 2, 0, 11, 14, 3, 13));
    }

    private static VoxelShape box(boolean rotated, double minX, double minY, double minZ,
                                  double maxX, double maxY, double maxZ) {
        return rotated
                ? Block.box(16 - maxZ, minY, minX, 16 - minZ, maxY, maxX)
                : Block.box(minX, minY, minZ, maxX, maxY, maxZ);
    }

    public static final class CradleIdentity extends BlockEntity {
        private UUID installId;

        private CradleIdentity(BlockPos pos, BlockState state) {
            super(CRADLE_ENTITY.get(), pos, state);
        }

        private UUID nonce() {
            if (installId == null) {
                installId = UUID.randomUUID();
                setChanged();
            }
            return installId;
        }

        @Override
        protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.saveAdditional(tag, registries);
            if (installId == null) {
                installId = UUID.randomUUID();
            }
            tag.putUUID("CradleId", installId);
        }

        @Override
        protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.loadAdditional(tag, registries);
            installId = tag.hasUUID("CradleId") ? tag.getUUID("CradleId") : null;
        }
    }
}
