package pro.erez.metro;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.api.behaviour.interaction.MovingInteractionBehaviour;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import com.simibubi.create.content.contraptions.elevator.ElevatorColumn;
import com.simibubi.create.content.contraptions.elevator.ElevatorContactBlock;
import com.simibubi.create.content.contraptions.elevator.ElevatorContraption;
import com.simibubi.create.content.contraptions.elevator.ElevatorPulleyBlockEntity;
import com.simibubi.create.content.trains.bogey.AbstractBogeyBlock;
import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.station.StationBlockEntity;
import com.simibubi.create.content.trains.track.TrackBlock;
import com.simibubi.create.content.trains.track.TrackShape;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.ArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.DirectionalBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

@Mod(Stand.ID)
@EventBusSubscriber(modid = Stand.ID)
public final class Stand {
    static final String ID = "erez_metro_stand";
    static final String WORLD = "m2-prototype";
    static final int RAIL_Y = 64;
    static final MetroTrain.Stop START = new MetroTrain.Stop(p(-5, 64, 10), p(0, 64, 10), false, "М2 · Платформа");
    static final MetroTrain.Stop END = new MetroTrain.Stop(p(27, 64, -94), p(32, 64, -94), true, "М2 · Оборот");
    static final BlockPos PULLEY = p(-14, 86, 12);
    static final int[] FLOORS = {78, 72, 66};
    static final String[] LABELS = {"0 · Улица", "−1 · Вестибюль", "−2 · К поездам"};
    static final List<Block> BUTTONS = List.of(Blocks.OAK_BUTTON, Blocks.STONE_BUTTON, Blocks.POLISHED_BLACKSTONE_BUTTON);
    static Lift lift;

    public Stand() {
        for (int i = 0; i < BUTTONS.size(); i++) {
            int floor = i;
            MovingInteractionBehaviour.REGISTRY.register(BUTTONS.get(i), new MovingInteractionBehaviour() {
                @Override
                public boolean handlePlayerInteraction(Player player, InteractionHand hand, BlockPos localPos,
                                                       AbstractContraptionEntity entity) {
                    if (!(entity.getContraption() instanceof ElevatorContraption)) return false;
                    if (player.level().isClientSide()) return true;
                    if (!(player instanceof ServerPlayer serverPlayer) || lift == null || lift.entity() != entity
                            || hand != InteractionHand.MAIN_HAND || player.isSpectator()) return false;
                    Vec3 at = entity.toGlobalVector(Vec3.atCenterOf(localPos), 1);
                    if (player.getX() < -15 || player.getX() >= -12 || player.getZ() < 11 || player.getZ() >= 14
                            || Math.abs(player.getY() + 1 - at.y) > 1.5 || player.getEyePosition().distanceToSqr(at) > 9) {
                        return false;
                    }
                    lift.request(serverPlayer, floor, "кабина");
                    return true;
                }
            });
        }
    }

    static BlockPos p(int x, int y, int z) {
        return new BlockPos(x, y, z);
    }

    static void place(ServerLevel level, BlockPos pos, BlockState state) {
        level.setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }

    static void box(ServerLevel level, Block block, int x1, int y1, int z1, int x2, int y2, int z2) {
        for (BlockPos pos : BlockPos.betweenClosed(p(x1, y1, z1), p(x2, y2, z2))) {
            place(level, pos, block.defaultBlockState());
        }
    }

    static void initialize(ServerLevel level) {
        initializeWorld(level);
        platform(level, -12, -3, -13, 35, -3);
        platform(level, 13, 21, -13, 35, 13);
        platform(level, 21, 29, -103, -82, 29);
        stationHall(level, -11, 34);
        tracks(level, -104, 40);
        stop(level, START);
        stop(level, END);
        buildLift(level);
    }

    static void initializeWorld(ServerLevel level) {
        level.getServer().setDifficulty(net.minecraft.world.Difficulty.PEACEFUL, true);
        level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DAYLIGHT).set(false, level.getServer());
        level.setDayTime(11800);
        level.setDefaultSpawnPos(p(-8, 67, 0), 0);
    }

    static void tracks(ServerLevel level, int north, int south) {
        tracks(level, north, south, 10);
    }

    static void tracks(ServerLevel level, int north, int south, int spacing) {
        for (int shift : new int[]{0, spacing}) {
            for (int z = north; z <= south; z++) {
                int x = shift + roadbedX(z);
                box(level, Blocks.GRAY_CONCRETE, x - 2, 62, z, x + 2, 62, z);
                box(level, Blocks.GRAVEL, x - 2, 63, z, x + 2, 63, z);
            }
            for (int z = -16; z <= south; z++) track(level, shift, z, TrackShape.ZO);
            for (int i = 0; i <= 16; i++) track(level, 8 + i + shift, -36 - i, TrackShape.ND);
            for (int z = north; z <= -72; z++) track(level, 32 + shift, z, TrackShape.ZO);
            FamilyTrackCurves.join(level, p(shift, 64, -16), p(8 + shift, 64, -36));
            FamilyTrackCurves.join(level, p(24 + shift, 64, -52), p(32 + shift, 64, -72));
        }
    }

    static int roadbedX(int z) {
        if (z >= -16) return 0;
        if (z >= -27) return Math.max(0, (-z - 24) / 2);
        if (z >= -57) return -z - 28;
        if (z >= -67) return Math.min(32, 29 + (-z - 57) / 2);
        return 32;
    }

    static void stop(ServerLevel level, MetroTrain.Stop stop) {
        place(level, stop.station(), AllBlocks.TRACK_STATION.getDefaultState());
        MetroTrain.align(level, stop);
    }

    static void buildLift(ServerLevel level) {
        lift = new Lift(level);
        lift.build();
    }

    static void track(ServerLevel level, int x, int z, TrackShape shape) {
        // The native curve builder will fill the appropriate rail between these straight anchors.
        level.setBlock(p(x, RAIL_Y, z), AllBlocks.TRACK.getDefaultState().setValue(TrackBlock.SHAPE, shape), Block.UPDATE_ALL);
    }

    static void platform(ServerLevel level, int west, int east, int north, int south, int edge) {
        box(level, Blocks.POLISHED_DEEPSLATE, west, 63, north, east, 65, south);
        for (int z = north; z <= south; z++) {
            for (int x = west; x <= east; x++) {
                Block material = x == edge ? z % 4 == 0 ? Blocks.SMOOTH_STONE : Blocks.YELLOW_CONCRETE
                        : z % 5 == 0 ? Blocks.POLISHED_ANDESITE : Blocks.SMOOTH_STONE;
                place(level, p(x, 66, z), material.defaultBlockState());
            }
        }
        int support = edge == east ? west : east;
        int inner = edge == east ? east - 2 : west + 2;
        for (int z = north + 2; z < south; z += 8) {
            box(level, Blocks.POLISHED_TUFF, support, 67, z, support, 71, z);
            place(level, p(support, 70, z), AllBlocks.RAILWAY_CASING.getDefaultState());
        }
        box(level, Blocks.TUFF_BRICKS, Math.min(support, inner), 72, north + 1,
                Math.max(support, inner), 72, south - 1);
        int light = edge == east ? inner - 1 : inner + 1;
        for (int z = north + 1; z < south; z++) {
            place(level, p(light, 71, z), (z % 3 == 0 ? Blocks.PEARLESCENT_FROGLIGHT : Blocks.SMOOTH_QUARTZ).defaultBlockState());
        }
    }

    static void stationHall(ServerLevel level, int north, int south) {
        stationHall(level, north, south, 21);
    }

    static void stationHall(ServerLevel level, int north, int south, int east) {
        box(level, Blocks.POLISHED_TUFF, east, 67, north, east, 73, south);
        box(level, Blocks.CYAN_TERRACOTTA, east - 1, 69, north, east - 1, 69, south);
        box(level, Blocks.TUFF_BRICKS, -12, 74, north, east, 74, south);
        for (int z = north + 1; z <= south; z += 6) {
            box(level, Blocks.POLISHED_DEEPSLATE, -12, 73, z, east, 73, z);
            for (int x : new int[]{-7, 3, 7, east - 4}) {
                place(level, p(x, 73, z), Blocks.PEARLESCENT_FROGLIGHT.defaultBlockState());
            }
            for (int x : new int[]{-11, east - 1}) {
                box(level, Blocks.POLISHED_ANDESITE, x, 67, z, x, 72, z);
                place(level, p(x, 69, z), AllBlocks.RAILWAY_CASING.getDefaultState());
                place(level, p(x, 71, z), Blocks.VERDANT_FROGLIGHT.defaultBlockState());
            }
        }
    }

    static Train assemble(ServerLevel level, ServerPlayer owner) {
        var station = (StationBlockEntity) level.getBlockEntity(START.station());
        if (station == null || station.getStation() == null || !station.enterAssemblyMode(owner)) {
            throw new IllegalStateException("Starting station is not ready for assembly");
        }
        buildCar(level, 0, 0, true, true, Blocks.CYAN_CONCRETE, DyeColor.CYAN);
        Train train = MetroTrain.assemble(level, START, END, owner.getUUID(), "М2 · 01");
        train.throttle = .4;
        return train;
    }

    static void buildCar(ServerLevel level, int center, int origin, boolean northCab, boolean southCab,
                         Block stripe, DyeColor seatColor) {
        BlockState shell = Blocks.SMOOTH_QUARTZ.defaultBlockState();
        BlockState skirt = AllBlocks.RAILWAY_CASING.getDefaultState();
        BlockState window = Blocks.GRAY_STAINED_GLASS.defaultBlockState();
        BlockState windscreen = Blocks.LIGHT_GRAY_STAINED_GLASS.defaultBlockState();
        BlockState upperRoof = Blocks.SMOOTH_QUARTZ_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM);
        BlockState roofEdge = Blocks.POLISHED_ANDESITE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM);
        BlockState bogey = AllBlocks.SMALL_BOGEY.getDefaultState().setValue(AbstractBogeyBlock.AXIS, Direction.Axis.Z);
        place(level, p(center, 65, origin + 1), bogey);
        place(level, p(center, 65, origin + 9), bogey);
        for (int z = -2; z <= 12; z++) {
            boolean end = z == -2 || z == 12;
            boolean nose = z == -2 && northCab || z == 12 && southCab;
            int halfWidth = nose ? 1 : 2;
            for (int x = -halfWidth; x <= halfWidth; x++) {
                boolean edge = Math.abs(x) == halfWidth;
                place(level, p(center + x, 66, origin + z), edge ? skirt : Blocks.POLISHED_ANDESITE.defaultBlockState());
                place(level, p(center + x, 69, origin + z), edge ? roofEdge : x == 0 && (z == 2 || z == 6 || z == 10)
                        ? Blocks.PEARLESCENT_FROGLIGHT.defaultBlockState() : upperRoof);
            }
            if (end) {
                for (int x = -halfWidth; x <= halfWidth; x++) {
                    place(level, p(center + x, 67, origin + z), nose
                            ? (x == 0 ? stripe : Blocks.PEARLESCENT_FROGLIGHT).defaultBlockState() : skirt);
                    place(level, p(center + x, 68, origin + z), nose || x == 0 ? windscreen : skirt);
                }
                continue;
            }
            for (int x : new int[]{-2, 2}) {
                Direction outward = x < 0 ? Direction.WEST : Direction.EAST;
                boolean doors = z == 3 || z == 4 || z == 9 || z == 10;
                if (doors) {
                    boolean northLeaf = z == 3 || z == 9;
                    // Each leaf slides behind its adjacent wall, away from the center of the doorway.
                    door(level, p(center + x, 67, origin + z), AllBlocks.TRAIN_DOOR.get(), outward, northLeaf == (x > 0));
                } else {
                    BlockState sidePaint = z == -1 || z == 11 ? shell : stripe.defaultBlockState();
                    place(level, p(center + x, 67, origin + z), sidePaint);
                    place(level, p(center + x, 68, origin + z), z == -1 || z == 11 ? shell : window);
                }
            }
        }
        for (int z : new int[]{0, 11}) {
            if (z == 0 && !northCab || z == 11 && !southCab) continue;
            Direction facing = z == 0 ? Direction.NORTH : Direction.SOUTH;
            if (northCab != southCab) facing = facing.getOpposite();
            place(level, p(center, 67, origin + z), AllBlocks.TRAIN_CONTROLS.getDefaultState()
                    .setValue(HorizontalDirectionalBlock.FACING, facing));
            if (northCab != southCab) {
                place(level, p(center, 67, origin + (z == 0 ? 1 : 10)),
                        AllBlocks.SEATS.get(DyeColor.GRAY).getDefaultState());
            }
        }
        int[] rows = northCab || southCab ? new int[]{5, 6, 7} : new int[]{1, 5, 6, 7};
        for (int z : rows) {
            for (int x : new int[]{-1, 1}) {
                place(level, p(center + x, 67, origin + z), AllBlocks.SEATS.get(seatColor).getDefaultState());
            }
        }
        level.addFreshEntity(new SuperGlueEntity(level, SuperGlueEntity.span(
                p(center - 2, 65, origin - 2), p(center + 2, 69, origin + 12))));
    }

    static void door(ServerLevel level, BlockPos lower, DoorBlock block, Direction side, boolean left) {
        BlockState state = block.defaultBlockState().setValue(DoorBlock.FACING, side)
                .setValue(DoorBlock.HINGE, left ? DoorHingeSide.LEFT : DoorHingeSide.RIGHT);
        place(level, lower, state.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
        place(level, lower.above(), state.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
    }

    @SubscribeEvent
    public static void callButton(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || lift == null || player.level() != lift.level
                || player.isSpectator() || event.getHand() != InteractionHand.MAIN_HAND) return;
        for (int i = 0; i < FLOORS.length; i++) {
            BlockPos at = Lift.button(i);
            if (!at.equals(event.getPos()) || !player.canInteractWithBlock(at, 0)
                    || !(lift.level.getBlockState(at).getBlock() instanceof ButtonBlock button)) continue;
            button.press(lift.level.getBlockState(at), lift.level, at, player);
            lift.request(player, i, "этаж");
            event.setCancellationResult(InteractionResult.SUCCESS);
            event.setCanceled(true);
            return;
        }
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) {
        var level = event.getServer().overworld();
        String name = event.getServer().getWorldData().getLevelName();
        if ((lift == null || lift.level != level) && ("М2 · Стенд".equals(name) || "М2 · Поездка".equals(name))
                && level.hasChunkAt(PULLEY) && level.getBlockEntity(PULLEY) instanceof ElevatorPulleyBlockEntity) {
            lift = new Lift(level);
        }
        if (lift != null && lift.level.getServer() == event.getServer()) lift.tick();
    }

    static final class Lift {
        final ServerLevel level;
        final LinkedHashSet<Integer> waiting = new LinkedHashSet<>();
        final List<String> requests = new ArrayList<>();
        final List<Integer> arrivals = new ArrayList<>();
        int target = -1;
        int here = -1;
        int dwell;

        Lift(ServerLevel level) {
            this.level = level;
        }

        static BlockPos contact(int floor) {
            return p(-16, FLOORS[floor], 12);
        }

        static BlockPos button(int floor) {
            return p(-16, FLOORS[floor] + 1, 9);
        }

        static BlockPos gate(int floor) {
            return p(-14, FLOORS[floor] + 1, 10);
        }

        void build() {
            for (int i = 0; i < FLOORS.length; i++) {
                int y = FLOORS[i];
                box(level, Blocks.POLISHED_ANDESITE, -21, y, 5, -12, y, 10);
                box(level, Blocks.POLISHED_TUFF, -18, y + 1, 10, -15, y + 2, 10);
                box(level, Blocks.POLISHED_TUFF, -13, y + 1, 10, -12, y + 2, 10);
                for (int x = -18; x <= -12; x++) {
                    place(level, p(x, y + 3, 10), Blocks.TUFF_BRICKS.defaultBlockState());
                }
                place(level, p(-14, y + 3, 9), Blocks.PEARLESCENT_FROGLIGHT.defaultBlockState());
                door(level, gate(i), AllBlocks.FRAMED_GLASS_DOOR.get(), Direction.NORTH, true);
                place(level, button(i), wallButton(Blocks.STONE_BUTTON));
                sign(button(i).east(), LABELS[i], "Вызов лифта");
                place(level, contact(i), AllBlocks.REDSTONE_CONTACT.getDefaultState()
                        .setValue(DirectionalBlock.FACING, Direction.EAST));
                place(level, button(i).above(), Blocks.GRAY_CONCRETE.defaultBlockState());
            }
            int top = FLOORS[0];
            box(level, Blocks.POLISHED_ANDESITE, -15, top, 11, -13, top, 13);
            box(level, Blocks.SMOOTH_QUARTZ, -15, top + 3, 11, -13, top + 3, 13);
            box(level, Blocks.CYAN_TERRACOTTA, -15, top + 1, 13, -13, top + 2, 13);
            for (int x : new int[]{-15, -13}) {
                box(level, Blocks.GRAY_STAINED_GLASS, x, top + 1, 11, x, top + 2, 11);
            }
            for (int i = 0; i < BUTTONS.size(); i++) {
                place(level, p(-15 + i, top + 2, 12), wallButton(BUTTONS.get(i)));
                String[] signs = {"Улица", "Вестибюль", "К поездам"};
                sign(p(-15 + i, top + 1, 12), Integer.toString(-i), signs[i]);
            }
            place(level, p(-15, top, 12), AllBlocks.REDSTONE_CONTACT.getDefaultState()
                    .setValue(DirectionalBlock.FACING, Direction.WEST));
            level.addFreshEntity(new SuperGlueEntity(level, SuperGlueEntity.span(p(-15, top, 11), p(-13, top + 3, 13))));
            place(level, PULLEY, AllBlocks.ELEVATOR_PULLEY.getDefaultState()
                    .setValue(HorizontalDirectionalBlock.FACING, Direction.NORTH));
            place(level, PULLEY.west(), AllBlocks.CREATIVE_MOTOR.getDefaultState().setValue(DirectionalBlock.FACING, Direction.EAST));
        }

        private static BlockState wallButton(Block button) {
            return button.defaultBlockState().setValue(ButtonBlock.FACE, AttachFace.WALL)
                    .setValue(ButtonBlock.FACING, Direction.NORTH);
        }

        private void sign(BlockPos at, String label, String detail) {
            var state = Blocks.SPRUCE_WALL_SIGN.defaultBlockState().setValue(WallSignBlock.FACING, Direction.NORTH);
            place(level, at, state);
            if (level.getBlockEntity(at) instanceof SignBlockEntity sign) {
                sign.setText(sign.getFrontText().setMessage(1, Component.literal(label))
                        .setMessage(2, Component.literal(detail)).setHasGlowingText(true), true);
                sign.setChanged();
                level.sendBlockUpdated(at, state, state, Block.UPDATE_CLIENTS);
            }
        }

        ElevatorPulleyBlockEntity pulley() {
            return (ElevatorPulleyBlockEntity) level.getBlockEntity(PULLEY);
        }

        AbstractContraptionEntity entity() {
            return pulley() == null ? null : pulley().getAttachedContraption();
        }

        void request(ServerPlayer player, int floor, String input) {
            requests.add(input + " " + LABELS[floor]);
            System.out.println("M2 lift input " + requests.getLast());
            player.displayClientMessage(Component.literal("Лифт · " + LABELS[floor]), true);
            if (floor == here && target < 0) dwell = 20;
            else if (floor != target) waiting.add(floor);
        }

        void tick() {
            var entity = entity();
            if (entity == null || !(entity.getContraption() instanceof ElevatorContraption cabin)) return;
            for (int i = 0; i < FLOORS.length; i++) {
                if (target >= 0 && target != i) continue;
                if (Math.abs(entity.getY() + cabin.getContactYOffset() - FLOORS[i]) > .05 || !cabin.arrived) continue;
                if (here != i) {
                    here = i;
                    dwell = 22;
                    arrivals.add(i);
                    updateLanding(i);
                }
                if (target == i) target = -1;
                break;
            }
            if (target >= 0 || waiting.isEmpty() || dwell-- > 0) return;
            int next = waiting.removeFirst();
            if (next == here) return;
            BlockPos at = contact(next);
            var column = ElevatorColumn.get(level, cabin.getGlobalColumn());
            BlockState state = level.getBlockState(at);
            if (column == null || !(state.getBlock() instanceof ElevatorContactBlock landing)
                    || cabin.isTargetUnreachable(at.getY())) {
                throw new IllegalStateException("Lift floor is unavailable: " + LABELS[next]);
            }
            here = -1;
            target = next;
            updateLanding(-1);
            landing.callToContactAndUpdate(column, state, level, at, false);
        }

        private void updateLanding(int at) {
            for (int i = 0; i < FLOORS.length; i++) {
                BlockPos gate = gate(i);
                BlockState state = level.getBlockState(gate);
                if (state.getBlock() instanceof DoorBlock door) door.setOpen(null, level, state, gate, i == at);
                place(level, button(i).above(), (i == at ? Blocks.VERDANT_FROGLIGHT : Blocks.GRAY_CONCRETE).defaultBlockState());
            }
        }
    }
}
