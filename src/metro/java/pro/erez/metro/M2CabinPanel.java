package pro.erez.metro;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.api.behaviour.interaction.MovingInteractionBehaviour;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.elevator.ElevatorContraption;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;

final class M2CabinPanel {
    private static final BlockPos OLD_SELECTOR = new BlockPos(0, -1, 0);
    private static final List<BlockPos> FRONT_GLASS = List.of(new BlockPos(-1, -1, -1), new BlockPos(1, -1, -1),
            new BlockPos(-1, -2, -1), new BlockPos(1, -2, -1));
    private static final List<BlockPos> SWITCHES = List.of(new BlockPos(-1, -1, 0), new BlockPos(1, -1, 0), OLD_SELECTOR);
    private static final List<String> NUMBERS = List.of("0", "−2", "−1");
    private static final List<String> LABELS = List.of("Выход", "К поездам", "Семейный дом");

    private final M2MainlineLift lift;
    private AbstractContraptionEntity bound;
    private int switches;

    M2CabinPanel(M2MainlineLift lift) {
        this.lift = lift;
    }

    boolean installed(AbstractContraptionEntity entity, int floors) {
        if (entity == null || floors < 2) return false;
        var blocks = entity.getContraption().getBlocks();
        for (int i = 0; i < floors; i++) {
            var at = SWITCHES.get(i);
            if (!isSwitch(blocks.get(at)) || blocks.get(at.below()) == null
                    || !blocks.get(at.below()).state().is(Blocks.DARK_OAK_WALL_SIGN)) return false;
        }
        return (floors == 3 || !blocks.containsKey(OLD_SELECTOR)) && FRONT_GLASS.stream().noneMatch(blocks::containsKey);
    }

    String obstacle(AbstractContraptionEntity entity, int floors, int landing) {
        if (!(entity != null && entity.getContraption() instanceof ElevatorContraption cabin)) return "кабина не загружена";
        if (installed(entity, floors)) return null;
        if (!cabin.arrived || landing < 0 || cabin.getContactYOffset() != -3 || !entity.getPassengers().isEmpty()) {
            return "кабина должна стоять на остановке";
        }
        var blocks = cabin.getBlocks();
        var selector = blocks.get(OLD_SELECTOR);
        if (blocks.size() != 29 || selector == null || !AllBlocks.CONTRAPTION_CONTROLS.has(selector.state())
                || !FRONT_GLASS.stream().allMatch(pos -> blocks.containsKey(pos) && blocks.get(pos).state().is(Blocks.GRAY_STAINED_GLASS))) {
            return "схема кабины отличается от исходной";
        }
        for (int i = 0; i < floors; i++) {
            var at = SWITCHES.get(i);
            if ((i != 2 && blocks.containsKey(at)) || blocks.containsKey(at.below())
                    || blocks.get(at.south()) == null || !blocks.get(at.south()).state().is(Blocks.CYAN_TERRACOTTA)
                    || blocks.get(at.south().below()) == null || !blocks.get(at.south().below()).state().is(Blocks.CYAN_TERRACOTTA)) {
                return "место панели занято";
            }
        }
        return null;
    }

    /** Work on the parked contraption, with no tracking clients during the retrofit. */
    boolean retrofit(ServerLevel level, AbstractContraptionEntity entity, int floors, int landing) {
        if (installed(entity, floors)) return false;
        var signState = Blocks.DARK_OAK_WALL_SIGN.defaultBlockState().setValue(WallSignBlock.FACING, Direction.NORTH);
        var leverState = Blocks.LEVER.defaultBlockState().setValue(LeverBlock.FACE, AttachFace.WALL)
                .setValue(LeverBlock.FACING, Direction.NORTH);
        var panel = new ArrayList<StructureBlockInfo>(floors * 2);
        for (int i = 0; i < floors; i++) {
            var at = SWITCHES.get(i);
            var text = new SignText().setMessage(1, Component.literal(NUMBERS.get(i)))
                    .setMessage(2, Component.literal(LABELS.get(i))).setColor(DyeColor.WHITE).setHasGlowingText(true);
            var tag = new CompoundTag();
            tag.putString("id", "minecraft:sign");
            tag.put("front_text", SignText.DIRECT_CODEC.encodeStart(level.registryAccess().createSerializationContext(NbtOps.INSTANCE), text).getOrThrow());
            tag.putBoolean("is_waxed", true);
            panel.add(new StructureBlockInfo(at.below(), signState, tag));
            panel.add(new StructureBlockInfo(at, leverState.setValue(LeverBlock.POWERED, i == landing), null));
        }
        var cabin = entity.getContraption();
        var blocks = cabin.getBlocks();
        FRONT_GLASS.forEach(blocks::remove);
        blocks.remove(OLD_SELECTOR);
        cabin.getActors().removeIf(actor -> actor.left.pos().equals(OLD_SELECTOR));
        cabin.getInteractors().remove(OLD_SELECTOR);
        for (var piece : panel) blocks.put(piece.pos(), piece);
        cabin.invalidateColliders();
        bound = null;
        bind(entity, floors);
        return true;
    }

    void bind(AbstractContraptionEntity entity, int floors) {
        if (bound == entity) return;
        bound = entity;
        switches = installed(entity, floors) ? floors : 0;
        for (int i = 0; i < switches; i++) {
            int destination = i;
            entity.getContraption().getInteractors().put(SWITCHES.get(i), new MovingInteractionBehaviour() {
                @Override
                public boolean handlePlayerInteraction(Player player, InteractionHand hand, BlockPos at,
                                                       AbstractContraptionEntity clicked) {
                    return request(player, hand, at, clicked, destination);
                }
            });
        }
    }

    void show(int destination) {
        for (int i = 0; i < switches; i++) {
            var at = SWITCHES.get(i);
            var piece = bound.getContraption().getBlocks().get(at);
            if (isSwitch(piece) && piece.state().getValue(LeverBlock.POWERED) != (i == destination)) {
                setSwitch(bound, piece, i == destination);
            }
        }
    }

    private boolean request(Player player, InteractionHand hand, BlockPos at, AbstractContraptionEntity entity, int destination) {
        if (!(player instanceof ServerPlayer rider) || hand != InteractionHand.MAIN_HAND || entity != bound
                || !(entity.getContraption() instanceof ElevatorContraption cabin)) return false;
        var piece = cabin.getBlocks().get(at);
        if (!isSwitch(piece)) return false;
        var feet = entity.toLocalVector(rider.position(), 1);
        // The front landing is outside z = -1 even when its doors are open.
        if (rider.isSpectator() || !entity.canInteractWithBlock(rider, at, 0) || Math.abs(feet.x - .5) > 1.48
                || feet.z <= -.99 || feet.z >= .96 || feet.y < -2.12 || feet.y > -.7) {
            setSwitch(entity, piece, piece.state().getValue(LeverBlock.POWERED));
            return false;
        }
        var level = rider.serverLevel();
        int landing = lift.currentFloor();
        if (landing < 0 || !cabin.arrived || !Objects.equals(cabin.getCurrentTargetY(level), lift.site.floor(landing))) {
            setSwitch(entity, piece, piece.state().getValue(LeverBlock.POWERED));
            rider.displayClientMessage(Component.literal("Лифт едет. Дождись остановки."), true);
            return true;
        }
        if (!lift.call(level, destination)) {
            setSwitch(entity, piece, piece.state().getValue(LeverBlock.POWERED));
            rider.displayClientMessage(Component.literal("Эта остановка сейчас недоступна."), true);
            return true;
        }
        setSwitch(entity, piece, true);
        show(destination);
        rider.displayClientMessage(Component.literal((landing == destination ? "Ты уже здесь · " : "Лифт → ")
                + NUMBERS.get(destination) + " " + LABELS.get(destination)), true);
        level.playSound(null, rider.blockPosition(), SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, .45F, .9F);
        return true;
    }

    private static boolean isSwitch(StructureBlockInfo piece) {
        return piece != null && piece.state().is(Blocks.LEVER);
    }

    private static void setSwitch(AbstractContraptionEntity entity, StructureBlockInfo piece, boolean selected) {
        entity.setBlock(piece.pos(), new StructureBlockInfo(piece.pos(), piece.state().setValue(LeverBlock.POWERED, selected), null));
    }
}
