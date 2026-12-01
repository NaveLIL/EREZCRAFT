package pro.erez.interstice.tide;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;

public final class TidalLanternBlock extends LanternBlock {
    public static final EnumProperty<TidePhase> PHASE = EnumProperty.create("phase", TidePhase.class);

    public TidalLanternBlock() {
        this(BlockBehaviour.Properties.ofFullCopy(Blocks.LANTERN).lightLevel(state -> 14));
    }

    private TidalLanternBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(PHASE, TidePhase.CALM));
    }

    @Override
    public MapCodec<LanternBlock> codec() {
        return simpleCodec(TidalLanternBlock::new);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(PHASE);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockState placed = super.getStateForPlacement(context);
        if (placed != null && context.getLevel() instanceof ServerLevel level) {
            return placed.setValue(PHASE, TideManager.getState(level.getServer()).phase());
        }
        return placed;
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState previous, boolean moving) {
        super.onPlace(state, level, pos, previous, moving);
        if (!level.isClientSide && !previous.is(this)) level.scheduleTick(pos, this, 1);
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        TidePhase phase = TideManager.getState(level.getServer()).phase();
        if (state.getValue(PHASE) != phase) level.setBlock(pos, state.setValue(PHASE, phase), Block.UPDATE_CLIENTS);
        level.scheduleTick(pos, this, 30 + random.nextInt(21));
    }
}
