package pro.erez.metro;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.elevator.ElevatorColumn;
import com.simibubi.create.content.contraptions.elevator.ElevatorContactBlock;
import com.simibubi.create.content.contraptions.elevator.ElevatorContactBlockEntity;
import com.simibubi.create.content.contraptions.elevator.ElevatorContraption;
import com.simibubi.create.content.contraptions.elevator.ElevatorPulleyBlockEntity;
import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import com.simibubi.create.content.kinetics.motor.CreativeMotorBlockEntity;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.DirectionalBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

final class M2MainlineLift {
    record Site(String name, int x, int z, int surface, int underground, int approachSteps) {
        Site {
            if (surface - underground < 12 || surface - underground > 140 || approachSteps < 0 || approachSteps > 16) {
                throw new IllegalArgumentException("M2 lift exceeds the intended shaft height");
            }
        }

        int floor(int i) {
            return switch (i) {
                case 0 -> surface;
                case 1 -> underground;
                case 2 -> 55;
                default -> throw new IllegalArgumentException("Unknown metro landing " + i);
            };
        }

        BlockPos pulley() {
            return new BlockPos(x, surface + 8, z + 1);
        }

        BlockPos call(int i) {
            return new BlockPos(x - 2, floor(i) + 1, z - 2);
        }

        BlockPos indicator(int i) {
            return call(i).above().south();
        }

        BlockPos gate(int i) {
            return new BlockPos(x, floor(i) + 1, z - 1);
        }

        BlockPos contact(int i) {
            return new BlockPos(x - 2, floor(i), z + 1);
        }

        void plan(Map<BlockPos, BlockState> plan) {
            for (int y = underground; y <= surface + 8; y++) {
                for (int px = x - 2; px <= x + 2; px++) {
                    for (int pz = z - 1; pz <= z + 3; pz++) {
                        boolean edge = Math.abs(px - x) == 2 || pz == z - 1 || pz == z + 3;
                        Block block = edge || y == surface + 8 ? Blocks.POLISHED_TUFF : Blocks.AIR;
                        if (edge && y % 11 == 0 && pz == z + 3) block = Blocks.VERDANT_FROGLIGHT;
                        M2MainlineLayout.put(plan, px, y, pz, block);
                    }
                }
            }
            // Landing floor, call-button backplate and two-wide approach on the surface.
            for (int i = 0; i < 2; i++) {
                int y = floor(i);
                for (int px = x - 2; px <= x + 2; px++) {
                    for (int pz = z - (i == 0 ? 5 : 3); pz < z; pz++) {
                        M2MainlineLayout.put(plan, px, y, pz, Blocks.POLISHED_ANDESITE);
                    }
                }
                var anchor = call(i);
                var sign = anchor.east();
                plan.put(anchor.south(), Blocks.POLISHED_TUFF.defaultBlockState());
                plan.put(sign.south(), Blocks.POLISHED_TUFF.defaultBlockState());
                plan.put(anchor, Blocks.STONE_BUTTON.defaultBlockState()
                        .setValue(ButtonBlock.FACE, AttachFace.WALL).setValue(ButtonBlock.FACING, Direction.NORTH));
                plan.put(sign, Blocks.SPRUCE_WALL_SIGN.defaultBlockState().setValue(WallSignBlock.FACING, Direction.NORTH));
                plan.put(indicator(i), Blocks.POLISHED_TUFF.defaultBlockState());
                plan.put(contact(i), AllBlocks.REDSTONE_CONTACT.getDefaultState()
                        .setValue(DirectionalBlock.FACING, Direction.EAST));
                var door = AllBlocks.FRAMED_GLASS_DOOR.getDefaultState().setValue(DoorBlock.FACING, Direction.NORTH)
                        .setValue(DoorBlock.HINGE, DoorHingeSide.LEFT);
                plan.put(gate(i), door.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
                plan.put(gate(i).above(), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
            }
            approach(plan);
            for (int px = x - 1; px <= x + 1; px++) {
                for (int pz = z; pz <= z + 2; pz++) {
                    M2MainlineLayout.put(plan, px, surface, pz, Blocks.POLISHED_ANDESITE);
                    M2MainlineLayout.put(plan, px, surface + 3, pz, Blocks.SMOOTH_QUARTZ);
                }
            }
            for (int y = surface + 1; y <= surface + 2; y++) {
                for (int px = x - 1; px <= x + 1; px++) {
                    M2MainlineLayout.put(plan, px, y, z + 2, Blocks.CYAN_TERRACOTTA);
                }
                for (int side : new int[]{-1, 1})
                    M2MainlineLayout.put(plan, x + side, y, z, Blocks.GRAY_STAINED_GLASS);
            }
            plan.put(new BlockPos(x, surface + 2, z + 1), AllBlocks.CONTRAPTION_CONTROLS.getDefaultState()
                    .setValue(HorizontalDirectionalBlock.FACING, Direction.NORTH));
            plan.put(new BlockPos(x - 1, surface, z + 1), AllBlocks.REDSTONE_CONTACT.getDefaultState()
                    .setValue(DirectionalBlock.FACING, Direction.WEST));
            plan.put(pulley(), AllBlocks.ELEVATOR_PULLEY.getDefaultState()
                    .setValue(HorizontalDirectionalBlock.FACING, Direction.NORTH));
            plan.put(pulley().west(), AllBlocks.CREATIVE_MOTOR.getDefaultState()
                    .setValue(DirectionalBlock.FACING, Direction.EAST));
        }

        private void approach(Map<BlockPos, BlockState> plan) {
            var tread = Blocks.POLISHED_ANDESITE_STAIRS.defaultBlockState()
                    .setValue(StairBlock.FACING, Direction.SOUTH);
            for (int step = 0; step < approachSteps; step++) {
                int y = surface - step;
                int pz = z - 6 - step;
                for (int px = x - 1; px <= x + 1; px++) {
                    M2MainlineLayout.put(plan, px, y - 2, pz, Blocks.DEEPSLATE_BRICKS);
                    M2MainlineLayout.put(plan, px, y - 1, pz, Blocks.POLISHED_DEEPSLATE);
                    plan.put(new BlockPos(px, y, pz), tread);
                    M2MainlineLayout.put(plan, px, y + 1, pz, Blocks.AIR);
                    M2MainlineLayout.put(plan, px, y + 2, pz, Blocks.AIR);
                }
            }
        }
    }

    final Site site;
    final M2CabinPanel panel;
    private int floor = -2;
    private int knownStops;

    M2MainlineLift(Site site) {
        this.site = site;
        panel = new M2CabinPanel(this);
    }

    AbstractContraptionEntity entity(ServerLevel level) {
        var pulley = pulley(level);
        return pulley == null ? null : pulley.getAttachedContraption();
    }

    int currentFloor() {
        return floor;
    }

    void assemble(ServerLevel level) {
        if (pulley(level) == null) throw new IllegalStateException("Missing lift pulley at " + site.pulley());
        if (pulley(level).getAttachedContraption() != null) return;
        int x = site.x(), y = site.surface(), z = site.z();
        if (!level.addFreshEntity(new SuperGlueEntity(level, SuperGlueEntity.span(
                new BlockPos(x - 1, y, z), new BlockPos(x + 1, y + 3, z + 2))))) {
            throw new IllegalStateException("Lift cabin could not be glued");
        }
        for (int i = 0; i < 2; i++) {
            if (level.getBlockEntity(site.call(i).east()) instanceof SignBlockEntity sign) {
                sign.setText(sign.getFrontText().setMessage(0, Component.literal("М2"))
                        .setMessage(1, Component.literal(site.name()))
                        .setMessage(2, Component.literal("Вызов лифта")).setHasGlowingText(true), true);
                sign.setChanged();
            }
        }
        if (level.getBlockEntity(site.pulley().west()) instanceof CreativeMotorBlockEntity motor) {
            motor.generatedSpeed.setValue(64);
        }
        pulley(level).clicked();
    }

    private ElevatorPulleyBlockEntity pulley(ServerLevel level) {
        return level.getBlockEntity(site.pulley()) instanceof ElevatorPulleyBlockEntity pulley ? pulley : null;
    }

    private ElevatorContraption cabin(ServerLevel level) {
        var pulley = pulley(level);
        return pulley != null && pulley.getAttachedContraption() != null
                && pulley.getAttachedContraption().getContraption() instanceof ElevatorContraption lift ? lift : null;
    }

    boolean call(ServerLevel level, int index) {
        if (index < 0 || index >= levels(level)) return false;
        var cabin = cabin(level);
        var at = site.contact(index);
        var state = level.getBlockState(at);
        if (cabin == null || cabin.isTargetUnreachable(at.getY())
                || !(state.getBlock() instanceof ElevatorContactBlock contact)) return false;
        if (floor == index) return true;
        var column = ElevatorColumn.get(level, cabin.getGlobalColumn());
        if (column == null) return false;
        contact.callToContactAndUpdate(column, state, level, at, false);
        return true;
    }

    void tick(ServerLevel level) {
        var cabin = cabin(level);
        if (cabin == null) {
            panel.bind(null, 0);
            return;
        }
        int next = -1;
        var entity = pulley(level).getAttachedContraption();
        int floors = levels(level);
        panel.bind(entity, floors);
        for (int i = 0; i < floors; i++) {
            if (cabin.arrived && Math.abs(entity.getY() + cabin.getContactYOffset() - site.floor(i)) < .1) {
                next = i;
            }
        }
        if (knownStops != floors) {
            for (int i = 0; i < floors; i++) {
                if (level.getBlockEntity(site.contact(i)) instanceof ElevatorContactBlockEntity contact) {
                    contact.updateName(i == 0 ? "0" : i == 1 ? "-2" : "-1",
                            i == 0 ? "Выход" : i == 1 ? "К поездам" : "Семейный дом");
                    contact.setChanged();
                }
            }
            knownStops = floors;
        }
        if (next == floor) return;
        floor = next;
        if (floor >= 0) panel.show(floor);
        for (int i = 0; i < floors; i++) {
            var gate = site.gate(i);
            var state = level.getBlockState(gate);
            if (state.getBlock() instanceof DoorBlock door) {
                door.setOpen(null, level, state, gate, i == floor);
                updateIndicator(level, i, i == floor);
            }
        }
    }

    private void updateIndicator(ServerLevel level, int landing, boolean arrived) {
        var indicator = site.indicator(landing);
        var current = level.getBlockState(indicator);
        if (!current.isAir() && !current.is(Blocks.POLISHED_TUFF) && !current.is(Blocks.VERDANT_FROGLIGHT)) return;
        M2RollingStock.place(level, indicator, (arrived ? Blocks.VERDANT_FROGLIGHT : Blocks.POLISHED_TUFF).defaultBlockState());

        var formerIndicator = site.call(landing).above();
        var formerState = level.getBlockState(formerIndicator);
        if (formerState.is(Blocks.GRAY_CONCRETE) || formerState.is(Blocks.VERDANT_FROGLIGHT)) {
            M2RollingStock.place(level, formerIndicator, Blocks.AIR.defaultBlockState());
        }
    }

    int levels(ServerLevel level) {
        if (site.x() == -788 && site.z() == 3019 && site.surface() == 72
                && AllBlocks.ELEVATOR_CONTACT.has(level.getBlockState(site.contact(2)))
                && level.getBlockState(site.gate(2)).getBlock() instanceof DoorBlock) return 3;
        return 2;
    }

    String status(ServerLevel level) {
        var pulley = pulley(level);
        var entity = pulley == null ? null : pulley.getAttachedContraption();
        return entity == null ? "unavailable" : "floor=" + floor + " y=" + Math.round(entity.getY() * 10) / 10.0;
    }
}
