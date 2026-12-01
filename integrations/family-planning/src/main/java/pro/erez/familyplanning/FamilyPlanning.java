package pro.erez.familyplanning;

import com.mojang.authlib.GameProfile;
import com.linceros.couplesmod.attachment.RelationshipData;
import com.linceros.couplesmod.init.CouplesAttachments;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.arguments.UuidArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import pro.erez.familyplanning.FamilyLedger.Child;
import pro.erez.familyplanning.FamilyLedger.Gear;
import pro.erez.familyplanning.FamilyLedger.Home;
import pro.erez.familyplanning.FamilyLedger.Milestone;
import pro.erez.familyplanning.FamilyLedger.Plan;
import pro.erez.familyplanning.FamilyOffers.Mode;
import pro.erez.familyplanning.FamilyStatusView.Entry;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;
import static com.mojang.brigadier.arguments.StringArgumentType.word;

@Mod(FamilyPlanning.ID)
public final class FamilyPlanning {
    public static final String ID = "erez_family_planning";
    private static final Logger LOGGER = LoggerFactory.getLogger(ID);
    private static final String COMMAND = "familyplanning";
    private static final long DAY = FamilyTimeline.DAY_TICKS;
    private static final long ACTION_WINDOW = 1200;
    private static final int CARE_BONUS_DURATION = 120 * 20;
    private static final int CHILD_RECOVERY_DURATION = 90 * 20;
    private static FamilyPlanning instance;

    /** Read only for importing saves made with the local 0.1.0 test build. */
    private record Legacy(boolean cycle, boolean invitations, boolean appearance, long cycleStart,
                          long pregnancyEnd, long nextAttempt) {
        static final Codec<Legacy> CODEC = RecordCodecBuilder.create(codec -> codec.group(
            Codec.BOOL.fieldOf("cycle").forGetter(Legacy::cycle),
            Codec.BOOL.fieldOf("invitations").forGetter(Legacy::invitations),
            Codec.BOOL.fieldOf("appearance").forGetter(Legacy::appearance),
            Codec.LONG.fieldOf("cycle_start").forGetter(Legacy::cycleStart),
            Codec.LONG.fieldOf("pregnancy_end").forGetter(Legacy::pregnancyEnd),
            Codec.LONG.fieldOf("next_attempt").forGetter(Legacy::nextAttempt)
        ).apply(codec, Legacy::new));

        Plan importFor(UUID owner, long now) {
            Pregnancy pregnancy = Pregnancy.EMPTY;
            if (cycle && pregnancyEnd > 0) {
                long remaining = Math.clamp(pregnancyEnd - now, 0L, 9 * DAY);
                long converted = remaining * Pregnancy.GESTATION_TICKS / (9 * DAY);
                pregnancy = new Pregnancy(UUID.randomUUID(), owner,
                    converted == 0 ? Pregnancy.Phase.READY : Pregnancy.Phase.PREGNANT, converted, true);
            }
            return new Plan(cycle, invitations, appearance, false, FamilyTimeline.migrateLegacyCycleTicks(Math.max(0, now - cycleStart)),
                Math.clamp(nextAttempt - now, 0L, DAY), pregnancy, null, 0, false,
                pregnancy.active() ? FamilyLedger.LastResult.SUCCESS : FamilyLedger.LastResult.NONE);
        }
    }

    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
        DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, ID);
    private static final DeferredHolder<AttachmentType<?>, AttachmentType<Legacy>> LEGACY =
        ATTACHMENTS.register("status", () -> AttachmentType.builder(() -> new Legacy(false, false, false, 0, 0, 0))
            .serialize(Legacy.CODEC).copyOnDeath().build());

    private record Visit(Home home, long expires) {}
    private record GuardianInvite(UUID child, UUID owner, UUID recipient, long expires) {}
    private record SharedStage(UUID viewer, int stage) {}
    private record StopConfirmation(UUID token, UUID attempt, long expires) {}
    private record StatusNotice(Component text, long expires) {}

    private final FamilyOffers offers = new FamilyOffers();
    private final FamilyChildren children = new FamilyChildren();
    private final FamilyChildErrands errands = new FamilyChildErrands();
    private final FamilyBallGame ballGame = new FamilyBallGame();
    private final Map<UUID, Long> lastActive = new HashMap<>();
    private final Map<UUID, Integer> sentStages = new HashMap<>();
    private final Map<UUID, SharedStage> sharedStages = new HashMap<>();
    private final Map<UUID, FamilyPlanningNetwork.PartnerName> sentPartnerNames = new HashMap<>();
    private final Map<UUID, Visit> visits = new HashMap<>();
    private final Map<UUID, GuardianInvite> guardianInvites = new HashMap<>();
    private final Map<UUID, StopConfirmation> stopConfirmations = new HashMap<>();
    private final Map<UUID, FamilyStatusView> familyScreens = new HashMap<>();
    private final Map<UUID, StatusNotice> statusNotices = new HashMap<>();
    private final Map<UUID, UUID> childPanels = new HashMap<>();
    private FamilyLedger ledger;

    public FamilyPlanning(IEventBus bus) {
        instance = this;
        ATTACHMENTS.register(bus);
        FamilyCradle.register(bus);
        FamilyChildren.register(bus);
        bus.addListener(FamilyPlanningNetwork::register);
        NeoForge.EVENT_BUS.addListener(this::registerCommands);
        NeoForge.EVENT_BUS.addListener(this::playerTick);
        NeoForge.EVENT_BUS.addListener(this::playerLoggedIn);
        NeoForge.EVENT_BUS.addListener(this::playerRespawned);
        NeoForge.EVENT_BUS.addListener(this::playerLoggedOut);
        NeoForge.EVENT_BUS.addListener(this::playerStartsTracking);
        NeoForge.EVENT_BUS.addListener(this::serverStarted);
        NeoForge.EVENT_BUS.addListener(this::serverTick);
        NeoForge.EVENT_BUS.addListener(this::serverStopping);
        NeoForge.EVENT_BUS.addListener(ballGame::impact);
    }

    private void registerCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(literal(COMMAND)
            .requires(source -> source.getEntity() instanceof ServerPlayer player && !player.isFakePlayer())
            .executes(ctx -> use(ctx.getSource().getPlayerOrException(), this::openStatus))
            .then(literal("status").executes(ctx -> use(ctx.getSource().getPlayerOrException(), this::describe)))
            .then(literal("screen_close").executes(ctx -> {
                familyScreens.remove(ctx.getSource().getPlayerOrException().getUUID());
                return 1;
            }))
            .then(literal("cycle").then(argument("enabled", BoolArgumentType.bool())
                .executes(ctx -> use(ctx.getSource().getPlayerOrException(), p -> setCycle(p, BoolArgumentType.getBool(ctx, "enabled"))))))
            .then(literal("pause").then(argument("enabled", BoolArgumentType.bool())
                .executes(ctx -> use(ctx.getSource().getPlayerOrException(), p -> setPaused(p, BoolArgumentType.getBool(ctx, "enabled"))))))
            .then(literal("stop")
                .executes(ctx -> use(ctx.getSource().getPlayerOrException(), this::prepareStop))
                .then(literal("confirm").then(argument("token", UuidArgument.uuid())
                    .executes(ctx -> use(ctx.getSource().getPlayerOrException(), p -> confirmStop(p, UuidArgument.getUuid(ctx, "token"))))))
                .then(literal("cancel").executes(ctx -> use(ctx.getSource().getPlayerOrException(), p -> {
                    stopConfirmations.remove(p.getUUID());
                    return describe(p);
                }))))
            .then(literal("invitations").then(argument("enabled", BoolArgumentType.bool())
                .executes(ctx -> use(ctx.getSource().getPlayerOrException(), p -> setInvitations(p, BoolArgumentType.getBool(ctx, "enabled"))))))
            .then(literal("appearance").then(argument("enabled", BoolArgumentType.bool())
                .executes(ctx -> use(ctx.getSource().getPlayerOrException(), p -> {
                    save(p, advance(p).withAppearance(BoolArgumentType.getBool(ctx, "enabled")));
                    return describe(p);
                }))))
            .then(literal("shareappearance").then(argument("enabled", BoolArgumentType.bool())
                .executes(ctx -> use(ctx.getSource().getPlayerOrException(),
                    p -> setAppearanceAudience(p, BoolArgumentType.getBool(ctx, "enabled"))))))
            .then(literal("effects").then(argument("enabled", BoolArgumentType.bool())
                .executes(ctx -> use(ctx.getSource().getPlayerOrException(), p -> {
                    save(p, advance(p).withSymptoms(BoolArgumentType.getBool(ctx, "enabled")));
                    return describe(p);
                }))))
            .then(literal("request").executes(ctx -> use(ctx.getSource().getPlayerOrException(), p -> request(p, Mode.CYCLE))))
            .then(literal("plan").executes(ctx -> use(ctx.getSource().getPlayerOrException(), p -> request(p, Mode.PLANNED))))
            .then(literal("share_result").executes(ctx -> use(ctx.getSource().getPlayerOrException(), this::shareResult)))
            .then(literal("cancel").then(argument("request", UuidArgument.uuid())
                .executes(ctx -> use(ctx.getSource().getPlayerOrException(), p -> cancel(p, UuidArgument.getUuid(ctx, "request"))))))
            .then(literal("accept").then(argument("request", UuidArgument.uuid())
                .executes(ctx -> use(ctx.getSource().getPlayerOrException(), p -> respond(p, UuidArgument.getUuid(ctx, "request"), true)))))
            .then(literal("decline").then(argument("request", UuidArgument.uuid())
                .executes(ctx -> use(ctx.getSource().getPlayerOrException(), p -> respond(p, UuidArgument.getUuid(ctx, "request"), false)))))
            .then(literal("birth").executes(ctx -> use(ctx.getSource().getPlayerOrException(), this::birth)))
            .then(literal("child").then(argument("child", UuidArgument.uuid())
                .executes(ctx -> use(ctx.getSource().getPlayerOrException(), p -> showChild(p, UuidArgument.getUuid(ctx, "child"))))))
            .then(literal("panel").then(argument("child", UuidArgument.uuid())
                .executes(ctx -> use(ctx.getSource().getPlayerOrException(), p -> openPanel(p, UuidArgument.getUuid(ctx, "child"))))))
            .then(literal("bind").then(argument("child", UuidArgument.uuid())
                .executes(ctx -> use(ctx.getSource().getPlayerOrException(), p -> bind(p, UuidArgument.getUuid(ctx, "child"))))))
            .then(literal("rock").then(argument("child", UuidArgument.uuid())
                .executes(ctx -> use(ctx.getSource().getPlayerOrException(), p -> rock(p, UuidArgument.getUuid(ctx, "child"))))))
            .then(literal("play").then(argument("child", UuidArgument.uuid())
                .executes(ctx -> use(ctx.getSource().getPlayerOrException(), p -> play(p, UuidArgument.getUuid(ctx, "child"))))))
            .then(literal("walk").then(argument("child", UuidArgument.uuid())
                .executes(ctx -> use(ctx.getSource().getPlayerOrException(), p -> walk(p, UuidArgument.getUuid(ctx, "child"))))))
            .then(literal("call").then(argument("child", UuidArgument.uuid())
                .executes(ctx -> use(ctx.getSource().getPlayerOrException(), p -> callChild(p, UuidArgument.getUuid(ctx, "child"))))))
            .then(literal("home").then(argument("child", UuidArgument.uuid())
                .executes(ctx -> use(ctx.getSource().getPlayerOrException(), p -> sendHome(p, UuidArgument.getUuid(ctx, "child"))))))
            .then(literal("wait").then(argument("child", UuidArgument.uuid())
                .executes(ctx -> use(ctx.getSource().getPlayerOrException(), p -> sendHome(p, UuidArgument.getUuid(ctx, "child"))))))
            .then(literal("child_return").then(argument("child", UuidArgument.uuid())
                .executes(ctx -> use(ctx.getSource().getPlayerOrException(), p -> returnChildSafely(p, UuidArgument.getUuid(ctx, "child"))))))
            .then(literal("garden").then(argument("child", UuidArgument.uuid())
                .executes(ctx -> use(ctx.getSource().getPlayerOrException(), p -> garden(p, UuidArgument.getUuid(ctx, "child"))))))
            .then(literal("board").then(argument("child", UuidArgument.uuid())
                .executes(ctx -> use(ctx.getSource().getPlayerOrException(), p -> voyage(p, UuidArgument.getUuid(ctx, "child"), true)))))
            .then(literal("land").then(argument("child", UuidArgument.uuid())
                .executes(ctx -> use(ctx.getSource().getPlayerOrException(), p -> voyage(p, UuidArgument.getUuid(ctx, "child"), false)))))
            .then(literal("room").then(argument("child", UuidArgument.uuid()).then(argument("place", word())
                .suggests((ctx, suggestions) -> net.minecraft.commands.SharedSuggestionProvider.suggest(
                    java.util.Arrays.stream(FamilyHome.Place.values()).map(place -> place.name().toLowerCase(Locale.ROOT)), suggestions))
                .executes(ctx -> use(ctx.getSource().getPlayerOrException(), p -> room(p, UuidArgument.getUuid(ctx, "child"),
                    StringArgumentType.getString(ctx, "place")))))))
            .then(literal("equip").then(argument("child", UuidArgument.uuid())
                .executes(ctx -> use(ctx.getSource().getPlayerOrException(), p -> equip(p, UuidArgument.getUuid(ctx, "child"))))))
            .then(literal("take").then(argument("child", UuidArgument.uuid()).then(argument("slot", word())
                .executes(ctx -> use(ctx.getSource().getPlayerOrException(),
                    p -> take(p, UuidArgument.getUuid(ctx, "child"), StringArgumentType.getString(ctx, "slot")))))))
            .then(literal("guard").then(argument("child", UuidArgument.uuid()).then(argument("enabled", BoolArgumentType.bool())
                .executes(ctx -> use(ctx.getSource().getPlayerOrException(),
                    p -> setGuard(p, UuidArgument.getUuid(ctx, "child"), BoolArgumentType.getBool(ctx, "enabled")))))))
            .then(literal("name").then(argument("child", UuidArgument.uuid()).then(argument("name", StringArgumentType.greedyString())
                .executes(ctx -> use(ctx.getSource().getPlayerOrException(),
                    p -> rename(p, UuidArgument.getUuid(ctx, "child"), StringArgumentType.getString(ctx, "name")))))))
            .then(literal("guardian")
                .then(literal("offer").then(argument("child", UuidArgument.uuid()).executes(ctx ->
                    use(ctx.getSource().getPlayerOrException(), p -> inviteGuardian(p, UuidArgument.getUuid(ctx, "child"))))))
                .then(literal("accept").then(argument("invite", UuidArgument.uuid()).executes(ctx ->
                    use(ctx.getSource().getPlayerOrException(), p -> acceptGuardian(p, UuidArgument.getUuid(ctx, "invite"))))))
                .then(literal("revoke").then(argument("child", UuidArgument.uuid()).executes(ctx ->
                    use(ctx.getSource().getPlayerOrException(), p -> revokeGuardian(p, UuidArgument.getUuid(ctx, "child"))))))));
    }

    public static void atCradle(ServerPlayer player, BlockPos pos) {
        if (instance == null || player.isFakePlayer()) return;
        instance.use(player, current -> instance.inspectCradle(current, pos));
    }

    static boolean canCare(ServerPlayer player, UUID child) {
        if (instance == null || instance.ledger == null || player.isFakePlayer()) return false;
        Child record = instance.ledger.child(child);
        return record != null && record.canCare(player.getUUID());
    }

    static void atChild(ServerPlayer player, FamilyChild child) {
        if (instance == null || !canCare(player, child.getUUID()) || player.distanceToSqr(child) > 36) return;
        instance.use(player, current -> instance.openPanel(current, child.getUUID()));
    }

    static boolean inviteToPlay(ServerPlayer player, FamilyChild child) {
        if (!canCare(player, child.getUUID())) return false;
        Child profile = instance.ledger.child(child.getUUID());
        var moments = profile.moments();
        if (!moments.isEmpty() && now(player) - moments.getLast().tick() < 2400) return false;
        player.sendSystemMessage(msg("child.invite", childName(profile)).append(" ")
            .append(button("child.open_panel", "panel " + profile.id(), ChatFormatting.AQUA)));
        return true;
    }

    private int openPanel(ServerPlayer player, UUID id) {
        if (!canCare(player, id) || player.isSpectator()) return denied(player, "child.unavailable");
        if (!FamilyPlanningNetwork.hasChildPanel(player)) return showChild(player, id);
        childPanels.put(player.getUUID(), id);
        FamilyPlanningNetwork.sendChildPanel(player, panelView(player, ledger.child(id), true));
        return 1;
    }

    static void panelInput(ServerPlayer player, ChildPanel.Input input) {
        if (instance == null || !input.child().equals(instance.childPanels.get(player.getUUID()))) return;
        if (input.action() == ChildPanel.Action.CLOSE) {
            instance.childPanels.remove(player.getUUID());
            return;
        }
        instance.use(player, current -> instance.applyPanelInput(current, input));
    }

    private int applyPanelInput(ServerPlayer player, ChildPanel.Input input) throws IOException {
        UUID id = input.child();
        if (!canCare(player, id) || player.isSpectator()) {
            childPanels.remove(player.getUUID());
            FamilyPlanningNetwork.sendChildPanel(player, ChildPanel.closed(id));
            return 0;
        }
        FamilyChild child = interactiveChild(player, id);
        int result = switch (input.action()) {
            case EQUIP -> equip(player, id, input.slot().key());
            case TAKE -> take(player, id, input.slot().key());
            case PLAY -> play(player, id);
            case SKIN -> child == null ? denied(player, "child.unavailable") : changeChildSkin(child, input.skin());
            case HOME -> sendHome(player, id);
            case GUARD -> setGuard(player, id, !ledger.child(id).gear().guard());
            case FOLLOW -> walk(player, id, true);
            case SAFE_RETURN -> returnChildSafely(player, id);
            case SET_BED -> room(player, id, FamilyHome.Place.BED);
            case SET_PLAY -> room(player, id, FamilyHome.Place.PLAY);
            case SET_YARD -> room(player, id, FamilyHome.Place.YARD);
            case SET_GARDEN -> room(player, id, FamilyHome.Place.GARDEN);
            case GARDEN -> garden(player, id);
            case BOARD -> voyage(player, id, true);
            case LAND -> voyage(player, id, false);
            case ROAM -> settleChild(player, id, true);
            case CLOSE -> 0;
        };
        FamilyPlanningNetwork.sendChildPanel(player, panelView(player, ledger.child(id), false));
        return result;
    }

    private ChildPanel.View panelView(ServerPlayer player, Child record, boolean open) {
        FamilyChild child = children.live(record.id());
        Home home = record.home();
        var travel = ledger.travel(record.id());
        boolean riding = travel != null && travel.ride() != null;
        boolean nearby = child != null && child.level() == player.serverLevel() && player.distanceToSqr(child) <= 36;
        boolean aboard = child != null && FamilyChildVoyage.aboard(child);
        UUID leader = travel != null ? travel.leader() : child != null ? child.follows() : null;
        ServerPlayer following = leader == null ? null : player.server.getPlayerList().getPlayer(leader);
        int locations = 0;
        for (var place : FamilyHome.Place.values()) {
            if (record.places().get(place) != null) locations |= 1 << place.ordinal();
        }
        if (travel != null && travel.garden() != null) locations |= 1 << FamilyHome.Place.GARDEN.ordinal();
        if (travel != null && travel.shelter() != null) locations |= 1 << FamilyHome.Place.PLAY.ordinal();
        int milestones = 0;
        for (var milestone : Milestone.values()) {
            if (record.reached(milestone)) milestones |= 1 << milestone.ordinal();
        }
        ChildPanel.Age age = !record.canWalk() ? ChildPanel.Age.INFANT
            : record.canHelp() ? ChildPanel.Age.HELPER : ChildPanel.Age.WALKING;
        StatusNotice notice = statusNotices.get(player.getUUID());
        Component travelNotice = notice != null && notice.expires() > now(player) ? notice.text() : null;
        if (travelNotice == null && record.recoverUntil() > now(player)) {
            travelNotice = msg("child.travel.recovery", (record.recoverUntil() - now(player) + 19) / 20);
        } else if (travelNotice == null && riding) {
            travelNotice = msg(travel.ride().carriage() == FamilyTransit.LIFT ? "child.travel.lift" : "child.travel.train");
        } else if (travelNotice == null && travel != null && travel.stop() != null) {
            travelNotice = msg(travel.leader() == null ? "child.travel.platform" : "child.travel.boarding", travel.stop());
        } else if (travelNotice == null && child == null && travel != null) {
            travelNotice = msg(travel.leader() == null || following == null ? "child.travel.waiting" : "child.travel.landing");
        }
        var life = new ChildPanel.Life(age, child != null ? child.blockPosition()
                : travel != null ? BlockPos.of(travel.position()) : home == null ? null : BlockPos.of(home.position()),
            child != null ? child.level().dimension().location().toString()
                : travel != null ? travel.dimension() : home == null ? "" : home.dimension(),
            following == null ? "" : following.getGameProfile().getName(), nearby, locations, milestones,
            home != null, record.parcel() != null, FamilyChildVoyage.available(), aboard, record.gear().guard(), riding,
            travelNotice);
        if (child != null) {
            var view = child.panelView(record, open);
            ChildPanel.Activity activity = aboard || riding ? ChildPanel.Activity.ABOARD
                : errands.active(record.id()) ? ChildPanel.Activity.ERRAND : view.activity();
            return view.withLife(activity, life);
        }
        var stored = new ArrayList<ItemStack>(ChildPanel.Slot.values().length);
        for (var slot : ChildPanel.Slot.values()) {
            String saved = record.gear().slots().get(slot.key());
            stored.add(saved == null ? ItemStack.EMPTY : readPanelGear(player, saved));
        }
        ChildPanel.Activity activity = record.recoverUntil() > now(player) ? ChildPanel.Activity.RECOVERING
            : home != null && (record.recoverUntil() != 0 || !record.canWalk()) ? ChildPanel.Activity.CRADLE : ChildPanel.Activity.AWAY;
        return new ChildPanel.View(record.id(), open, true, record.name(), record.gear().health(), Gear.MAX_HEALTH,
            activity, ChildPanel.Mode.HOME, record.skin(), stored, List.of(), life);
    }

    private static ItemStack readPanelGear(ServerPlayer player, String saved) {
        try {
            return ChildEquipment.decode(player.registryAccess(), saved);
        } catch (IllegalArgumentException ignored) {
            return ItemStack.EMPTY;
        }
    }

    private int changeChildSkin(FamilyChild child, ChildPanel.Skin skin) throws IOException {
        Child profile = ledger.child(child.getUUID());
        if (profile.skin() != skin) {
            ledger.commitChild(profile.withSkin(skin));
            child.setSkin(skin);
            if (child.level() instanceof ServerLevel level) {
                for (ServerPlayer viewer : level.getChunkSource().chunkMap.getPlayers(child.chunkPosition(), false)) {
                    FamilyPlanningNetwork.sendChildSkin(viewer, child);
                }
            }
        }
        return 1;
    }

    private void playerStartsTracking(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer viewer && event.getTarget() instanceof FamilyChild child && child.skin().custom()) {
            FamilyPlanningNetwork.sendChildSkin(viewer, child);
        }
    }

    static void saveChildGear(FamilyChild child) {
        if (instance != null && instance.ledger != null && child.isAlive()) {
            instance.ledger.progressGear(child.getUUID(), child.saveGear());
        }
    }

    static void warnGuardians(FamilyChild child) {
        if (instance == null || instance.ledger == null || !(child.level() instanceof ServerLevel level)) return;
        Child profile = instance.ledger.child(child.getUUID());
        if (profile == null) return;
        BlockPos pos = child.blockPosition();
        var warning = msg("child.danger", childName(profile), pos.getX(), pos.getY(), pos.getZ(), level.dimension().location().toString())
            .withStyle(ChatFormatting.RED);
        for (ServerPlayer player : level.getServer().getPlayerList().getPlayers()) {
            if (profile.canCare(player.getUUID())) player.sendSystemMessage(warning);
        }
    }

    static void childDefeated(FamilyChild child, ServerLevel level) {
        if (instance == null || instance.ledger == null) return;
        Child profile = instance.ledger.child(child.getUUID());
        MinecraftServer server = level.getServer();
        long now = server.overworld().getGameTime();
        if (profile == null || profile.recoverUntil() > now) return;
        Child recovering = profile.defeated(now + CHILD_RECOVERY_DURATION, child.saveGear());
        instance.ledger.progressDefeat(recovering);
        instance.flush();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (recovering.canCare(player.getUUID())) instance.notifyRecovery(player, recovering, now);
        }
    }

    private void notifyRecovery(ServerPlayer player, Child child, long now) {
        int ticks = (int) Math.min(CHILD_RECOVERY_DURATION, child.recoverUntil() - now);
        player.sendSystemMessage(msg("child.recovery", childName(child), Math.ceilDiv(ticks, 20)).withStyle(ChatFormatting.RED));
        player.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, ticks));
        player.addEffect(new MobEffectInstance(MobEffects.DIG_SLOWDOWN, ticks));
    }

    private void syncRecovery(ServerPlayer player) {
        if (ledger == null) return;
        long now = now(player);
        for (Child child : ledger.childrenFor(player.getUUID())) {
            if (child.canCare(player.getUUID()) && child.recoverUntil() > now) notifyRecovery(player, child, now);
        }
    }

    static void reportInvalidGear(UUID child) {
        LOGGER.error("Family child {} has equipment that cannot be loaded", child);
    }

    private int inspectCradle(ServerPlayer player, BlockPos pos) throws IOException {
        Home home = checkCradle(player, pos);
        if (home == null) return denied(player, "cradle.unavailable");
        visits.put(player.getUUID(), new Visit(home, now(player) + ACTION_WINDOW));
        Child child = ledger.occupant(home);
        if (child != null && child.canCare(player.getUUID())) return showChild(player, child.id());
        player.sendSystemMessage(msg("cradle.here"));
        if (advance(player).pregnancy().phase() == Pregnancy.Phase.READY) {
            player.sendSystemMessage(button("birth.button", "birth", ChatFormatting.AQUA));
        }
        for (Child candidate : ledger.childrenFor(player.getUUID())) {
            if (candidate.canCare(player.getUUID())) {
                player.sendSystemMessage(childName(candidate).copy().append(" ")
                    .append(button("cradle.bind", "bind " + candidate.id(), ChatFormatting.AQUA)));
            }
        }
        return 1;
    }

    private int openStatus(ServerPlayer player) throws IOException {
        if (!FamilyPlanningNetwork.hasFamilyStatus(player)) return describe(player);
        FamilyStatusView view = statusView(player, advance(player), true);
        familyScreens.put(player.getUUID(), view.update());
        FamilyPlanningNetwork.sendFamilyStatus(player, view);
        return 1;
    }

    private int describe(ServerPlayer player) throws IOException {
        Plan plan = advance(player);
        if (familyScreens.containsKey(player.getUUID())) {
            refreshStatus(player, plan);
            return 1;
        }
        FamilyStatusView view = statusView(player, plan, false);
        player.sendSystemMessage(msg("status.title").withStyle(ChatFormatting.GOLD));
        view.overview().forEach(player::sendSystemMessage);
        view.actions().stream().filter(Entry::enabled).forEach(entry -> player.sendSystemMessage(click(entry)));
        view.settings().forEach(entry -> player.sendSystemMessage(click(entry)));
        return 1;
    }

    private void refreshStatus(ServerPlayer player, Plan plan) {
        UUID id = player.getUUID();
        if (!familyScreens.containsKey(id)) return;
        FamilyStatusView view = statusView(player, plan, false);
        if (!view.equals(familyScreens.put(id, view))) FamilyPlanningNetwork.sendFamilyStatus(player, view);
    }

    private FamilyStatusView statusView(ServerPlayer player, Plan plan, boolean open) {
        Pregnancy pregnancy = plan.pregnancy();
        List<Component> overview = new ArrayList<>();
        List<Entry> actions = new ArrayList<>();
        List<Entry> settings = new ArrayList<>();
        UUID id = player.getUUID();
        long now = now(player);
        StatusNotice notice = statusNotices.get(id);
        if (notice != null && now < notice.expires()) overview.add(notice.text());
        switch (pregnancy.phase()) {
            case EMPTY -> {
                if (!plan.cycle()) overview.add(msg("cycle.disabled"));
                else {
                    var phase = phase(plan);
                    overview.add(msg("phase", msg("phase." + phase.name().toLowerCase(Locale.ROOT)), phase.chancePercent()));
                    overview.add(msg("status.next_phase", duration(FamilyTimeline.ticksUntilNextPhase(plan.cycleTicks()))));
                }
                if (plan.retryTicks() > 0) overview.add(msg("status.retry", duration(plan.retryTicks())));
            }
            case PENDING -> {
                String key = pregnancy.condensed() ? "status.result_real" : "status.result_online";
                overview.add(msg(key, duration(pregnancy.remainingTicks(System.currentTimeMillis()))));
            }
            case PREGNANT -> {
                overview.add(msg(plan.paused() ? "status.paused" : "status.stage",
                    pregnancy.stage(), duration(pregnancy.remainingTicks())));
                if (!plan.paused()) overview.add(msg("status.stage." + pregnancy.stage()));
                actions.add(entry(plan.paused() ? "status.resume" : "status.pause", "pause " + !plan.paused()));
            }
            case READY -> {
                overview.add(msg("birth.ready"));
                if (pregnancy.condensed()) overview.add(msg("birth.cradle_required"));
                actions.add(entry("birth.button", "birth"));
            }
            case RECOVERY -> overview.add(msg("status.recovering", duration(pregnancy.remainingTicks())));
        }
        if (plan.lastResult() != FamilyLedger.LastResult.NONE) {
            overview.add(resultLine(plan));
            if (availableResultRecipient(player) != null) actions.add(entry("status.share_result", "share_result"));
        }
        var offer = offers.current(id, now);
        if (offer != null) {
            if (offer.recipient().equals(id)) {
                var sender = player.server.getPlayerList().getPlayer(offer.initiator());
                if (sender != null) {
                    overview.add(msg(offer.mode() == Mode.PLANNED ? "plan.received" : "request.received", sender.getDisplayName()));
                    actions.add(entry("request.accept", "accept " + offer.id()));
                    actions.add(entry("request.decline", "decline " + offer.id()));
                }
            } else {
                overview.add(msg("status.awaiting_partner"));
                actions.add(entry("request.cancel", "cancel " + offer.id()));
            }
        } else if (pregnancy.phase() == Pregnancy.Phase.EMPTY) {
            boolean free = plan.retryTicks() == 0 && !ledger.hasActivePlanFor(id);
            var other = onlinePartner(player);
            boolean available = free && availablePartner(player, other);
            if (available) available = !ledger.hasActivePlanFor(other.getUUID());
            if (!available && plan.retryTicks() == 0) {
                overview.add(msg(!free || availablePartner(player, other) ? "status.busy" : "partner.unavailable"));
            }
            actions.add(new Entry(msg("status.try_cycle"), "request", available && plan.cycle(), false));
            actions.add(new Entry(msg("plan.button"), "plan", available, false));
        }
        if (pregnancy.active()) {
            var confirmation = stopConfirmations.get(id);
            if (confirmation != null && now < confirmation.expires() && confirmation.attempt().equals(pregnancy.birthId())) {
                overview.add(msg("pregnancy.stop.warning").withStyle(ChatFormatting.YELLOW));
                actions.add(new Entry(msg("pregnancy.stop.confirm"), "stop confirm " + confirmation.token(), true, true));
                actions.add(entry("pregnancy.stop.cancel", "stop cancel"));
            } else {
                actions.add(new Entry(msg("pregnancy.stop"), "stop", true, true));
            }
        }
        settings.add(settingEntry("cycle", plan.cycle()));
        settings.add(settingEntry("invitations", plan.invitations()));
        settings.add(settingEntry("appearance", plan.appearance()));
        settings.add(settingEntry("effects", plan.symptoms()));
        if (appearanceStage(plan) > 0 || plan.appearanceAudience() != null) {
            settings.add(settingEntry("shareappearance", plan.appearanceAudience() != null));
        }
        ledger.childrenFor(id).stream().filter(child -> child.canCare(id)).limit(52).forEach(child ->
            actions.add(new Entry(msg("status.open_child", childName(child)), "panel " + child.id(), true, false)));
        return new FamilyStatusView(open, overview, actions, settings);
    }

    private int shareResult(ServerPlayer player) throws IOException {
        Plan plan = advance(player);
        ServerPlayer recipient = availableResultRecipient(player);
        if (recipient == null || plan.lastResult() == FamilyLedger.LastResult.NONE) return denied(player, "status.share_unavailable");
        recipient.sendSystemMessage(msg("status.shared_result", player.getDisplayName(), resultLine(plan)));
        postStatus(player, "status.share_sent");
        return 1;
    }

    private int setCycle(ServerPlayer player, boolean enabled) throws IOException {
        Plan before = advance(player);
        if (before.cycle() != enabled) {
            var offer = offers.current(player.getUUID(), now(player));
            if (!enabled && offer != null && offer.initiator().equals(player.getUUID()) && offer.mode() == Mode.CYCLE) {
                offers.cancel(player.getUUID(), offer.id(), now(player));
            }
            save(player, before.withCycle(enabled));
        }
        return describe(player);
    }

    private int setPaused(ServerPlayer player, boolean paused) throws IOException {
        Plan plan = advance(player);
        if (plan.pregnancy().phase() != Pregnancy.Phase.PREGNANT) return denied(player, "status.pause_unavailable");
        if (plan.paused() != paused) {
            stopConfirmations.remove(player.getUUID());
            save(player, plan.withPaused(paused));
        }
        return describe(player);
    }

    private int prepareStop(ServerPlayer player) throws IOException {
        Plan plan = advance(player);
        if (!plan.pregnancy().active()) return denied(player, "pregnancy.stop.expired");
        UUID token = UUID.randomUUID();
        stopConfirmations.put(player.getUUID(),
            new StopConfirmation(token, plan.pregnancy().birthId(), now(player) + ACTION_WINDOW));
        if (familyScreens.containsKey(player.getUUID())) {
            refreshStatus(player, plan);
        } else {
            player.sendSystemMessage(msg("pregnancy.stop.warning").withStyle(ChatFormatting.YELLOW));
            player.sendSystemMessage(button("pregnancy.stop.confirm", "stop confirm " + token, ChatFormatting.RED)
                .append("  ").append(button("pregnancy.stop.cancel", "stop cancel", ChatFormatting.AQUA)));
        }
        return 1;
    }

    private int confirmStop(ServerPlayer player, UUID token) throws IOException {
        UUID playerId = player.getUUID();
        Plan plan = advance(player);
        StopConfirmation confirmation = stopConfirmations.get(playerId);
        if (confirmation == null || !confirmation.token().equals(token) || now(player) >= confirmation.expires()
            || !plan.pregnancy().active() || !confirmation.attempt().equals(plan.pregnancy().birthId())) {
            return denied(player, "pregnancy.stop.expired");
        }
        save(player, plan.stopPregnancy());
        stopConfirmations.remove(playerId);
        offers.cancelFor(playerId);
        postStatus(player, "pregnancy.stopped");
        return describe(player);
    }

    private int setInvitations(ServerPlayer player, boolean enabled) throws IOException {
        Plan plan = advance(player);
        if (plan.invitations() != enabled) {
            var offer = offers.current(player.getUUID(), now(player));
            if (!enabled && offer != null && offer.recipient().equals(player.getUUID())) offers.cancelFor(player.getUUID());
            save(player, plan.withInvitations(enabled));
        }
        return describe(player);
    }

    private int setAppearanceAudience(ServerPlayer player, boolean enabled) throws IOException {
        Plan plan = advance(player);
        UUID audience = plan.pregnancy().partnerId();
        if (enabled && (appearanceStage(plan) == 0 || audience == null || !audience.equals(partner(player)))) {
            return denied(player, "shareappearance.unavailable");
        }
        save(player, plan.withAppearanceAudience(enabled ? audience : null));
        return describe(player);
    }

    private int request(ServerPlayer player, Mode mode) throws IOException {
        Plan plan = advance(player);
        if (!eligible(plan, mode)) return denied(player, "unavailable");
        UUID actor = player.getUUID();
        ServerPlayer other = onlinePartner(player);
        if (!availablePartner(player, other)) return denied(player, "partner.unavailable");
        advance(other);
        if (ledger.hasActivePlanFor(actor) || ledger.hasActivePlanFor(other.getUUID())) return denied(player, "status.busy");
        var offer = offers.create(actor, other.getUUID(), now(player), mode);
        if (offer == null) return denied(player, "request.cooldown");
        player.sendSystemMessage(msg(mode == Mode.PLANNED ? "plan.sent" : "request.sent", other.getDisplayName()).append(" ")
            .append(button("request.cancel", "cancel " + offer.id(), ChatFormatting.YELLOW)));
        other.sendSystemMessage(msg(mode == Mode.PLANNED ? "plan.received" : "request.received", player.getDisplayName()).append(" ")
            .append(button("request.accept", "accept " + offer.id(), ChatFormatting.GREEN)).append("  ")
            .append(button("request.decline", "decline " + offer.id(), ChatFormatting.RED)));
        return 1;
    }

    private int respond(ServerPlayer recipient, UUID id, boolean accept) throws IOException {
        var offer = offers.take(recipient.getUUID(), id, now(recipient));
        if (offer == null) return denied(recipient, "request.expired");
        ServerPlayer initiator = recipient.server.getPlayerList().getPlayer(offer.initiator());
        if (initiator == null) return denied(recipient, "request.expired");
        if (!accept) {
            postStatus(initiator, "request.closed");
            postStatus(recipient, "request.closed");
            return 1;
        }
        Plan plan = advance(initiator);
        advance(recipient);
        if (!availablePartner(initiator, recipient) || !eligible(plan, offer.mode())
            || ledger.hasActivePlanFor(initiator.getUUID()) || ledger.hasActivePlanFor(recipient.getUUID())) {
            postStatus(initiator, "request.closed");
            return denied(recipient, "request.expired");
        }
        Pregnancy attempt = offer.mode() == Mode.PLANNED
            ? Pregnancy.plan(offer.id(), recipient.getUUID())
            : Pregnancy.accept(offer.id(), recipient.getUUID(),
                FamilyTimeline.succeeds(phase(plan), initiator.getRandom().nextInt(100)), System.currentTimeMillis());
        save(initiator, plan.afterAttempt(attempt));
        postStatus(recipient, offer.mode() == Mode.PLANNED ? "plan.accepted" : "request.accepted");
        postStatus(initiator, offer.mode() == Mode.PLANNED ? "attempt.success" : "attempt.pending");
        return 1;
    }

    private int cancel(ServerPlayer player, UUID id) {
        if (!offers.cancel(player.getUUID(), id, now(player))) return denied(player, "request.expired");
        postStatus(player, "request.closed");
        return 1;
    }

    private int birth(ServerPlayer player) throws IOException {
        Pregnancy pregnancy = advance(player).pregnancy();
        if (pregnancy.phase() != Pregnancy.Phase.READY) return denied(player, "birth.unavailable");
        if (!player.onGround() || player.isPassenger() || player.isInWaterOrBubble() || player.isInLava()
                || !CradleAccess.allowed(player, player.blockPosition())) return denied(player, "birth.place");
        Home home = visitedHome(player);
        if (home != null && ledger.occupant(home) != null) home = null;
        if (pregnancy.condensed() && home == null) return denied(player, "birth.cradle_required");
        Child child = ledger.birth(player.getUUID(), home);
        if (child == null) return denied(player, "birth.unavailable");
        visits.remove(player.getUUID());
        syncAppearance(player, ledger.get(player.getUUID()));
        player.sendSystemMessage(msg("birth.complete"));
        return showChild(player, child.id());
    }

    private int showChild(ServerPlayer player, UUID id) {
        Child child = ledger.child(id);
        if (child == null || !child.canCare(player.getUUID())) return denied(player, "child.unavailable");
        var line = msg("child.record", childName(child), child.careActions());
        if (child.home() == null) line.append(" ").append(msg("cradle.unbound"));
        player.sendSystemMessage(line);
        if (child.recoverUntil() > now(player)) {
            player.sendSystemMessage(msg("child.recovery", childName(child), Math.ceilDiv(child.recoverUntil() - now(player), 20)));
        }
        if (!child.canWalk() && child.home() != null && child.home().equals(visitedHome(player))) {
            player.sendSystemMessage(button("cradle.rock", "rock " + id, ChatFormatting.AQUA));
        }
        if (FamilyPlanningNetwork.hasChildPanel(player)) {
            player.sendSystemMessage(button("child.open_panel", "panel " + id, ChatFormatting.AQUA));
        }
        if (child.canWalk() && children.nearby(id, player) != null) {
            player.sendSystemMessage(button("child.play", "play " + id, ChatFormatting.AQUA).append("  ")
                .append(button("child.walk", "walk " + id, ChatFormatting.AQUA)).append("  ")
                .append(button("child.home", "home " + id, ChatFormatting.AQUA)));
            Gear gear = child.gear();
            player.sendSystemMessage(button("child.equip", "equip " + id, ChatFormatting.AQUA).append("  ")
                .append(button(gear.guard() ? "child.guard.off" : "child.guard.on",
                    "guard " + id + " " + !gear.guard(), ChatFormatting.AQUA)));
            gear.slots().keySet().stream().sorted().forEach(slot -> player.sendSystemMessage(
                button("child.take." + slot, "take " + id + " " + slot, ChatFormatting.AQUA)));
        } else if (!child.canWalk() && child.home() != null) {
            player.sendSystemMessage(msg("child.growth", Math.min(3, child.careActions()), child.activeAge() / 1200));
        }
        if (child.canWalk() && child.home() != null && child.recoverUntil() <= now(player) && children.live(id) == null) {
            player.sendSystemMessage(button("child.call", "call " + id, ChatFormatting.AQUA));
        }
        if (child.owner().equals(player.getUUID())) {
            player.sendSystemMessage(msg("child.name.hint").withStyle(style -> style.withColor(ChatFormatting.AQUA)
                .withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, "/" + COMMAND + " name " + id + " "))));
            if (!child.proposedGuardian().equals(child.owner())) {
                player.sendSystemMessage(child.shared()
                    ? button("guardian.revoke", "guardian revoke " + id, ChatFormatting.YELLOW)
                    : button("guardian.offer", "guardian offer " + id, ChatFormatting.AQUA));
            }
        }
        return 1;
    }

    private int bind(ServerPlayer player, UUID id) throws IOException {
        Child child = ledger.child(id);
        Home home = visitedHome(player);
        if (home == null || child == null || !child.canCare(player.getUUID())) return denied(player, "cradle.unavailable");
        Child current = ledger.occupant(home);
        if (current != null && !current.id().equals(id)) return denied(player, "cradle.unavailable");
        ledger.commitChild(child.withHome(home));
        player.sendSystemMessage(msg("cradle.bound"));
        return showChild(player, id);
    }

    private int rock(ServerPlayer player, UUID id) throws IOException {
        Child child = ledger.child(id);
        Home home = visitedHome(player);
        if (home == null || child == null || child.canWalk() || !child.canCare(player.getUUID()) || !home.equals(child.home())) {
            return denied(player, "cradle.unavailable");
        }
        long now = now(player);
        if (child.careActions() > 0 && now - child.lastCareAt() < 100) return denied(player, "cradle.rest");
        ledger.commitChild(child.caredFor(now));
        player.sendSystemMessage(msg("cradle.rocked", childName(child)));
        return 1;
    }

    private FamilyChild interactiveChild(ServerPlayer player, UUID id) {
        FamilyChild child = children.nearby(id, player);
        return child != null && !player.isSpectator() && canCare(player, id) && !child.isPassenger() ? child : null;
    }

    private int walk(ServerPlayer player, UUID id) throws IOException {
        return walk(player, id, false);
    }

    private int walk(ServerPlayer player, UUID id, boolean fromPanel) throws IOException {
        if (!canCare(player, id) || player.isSpectator()) return denied(player, "child.unavailable");
        Child profile = ledger.child(id);
        if (profile.home() == null) return denied(player, "child.follow.home_missing");
        if (!profile.canWalk()) return denied(player, "child.follow.infant");
        if (profile.recoverUntil() > now(player)) return denied(player, "child.follow.recovering");
        FamilyChild child = children.live(id);
        if (child == null) return denied(player, "child.follow.not_present");
        var travel = ledger.travel(id);
        if (travel != null && travel.ride() != null && child.level() == player.level()
                && child.distanceToSqr(player) <= 36 && CradleAccess.allowed(player, player.blockPosition())) {
            var vehicle = FamilyTransit.locate(player.serverLevel(), travel.ride());
            if (vehicle == null || !FamilyTransit.withLeader(vehicle, player)
                    && FamilyTransit.stop(vehicle, id, child.position()) == null) return denied(player, "child.follow.aboard");
            ledger.commitTravel(profile.withGear(child.saveGear()), travel.leader(player.getUUID()));
            return 1;
        }
        var result = child.requestWalk(player);
        if (result != FamilyChild.FollowResult.ACCEPTED) {
            return denied(player, "child.follow." + result.name().toLowerCase(Locale.ROOT));
        }
        rememberWalk(player, id, child);
        statusNotices.remove(player.getUUID());
        if (!fromPanel) player.sendSystemMessage(msg("child.walking"));
        return 1;
    }

    private void rememberWalk(ServerPlayer player, UUID id, FamilyChild child) throws IOException {
        Child record = ledger.child(id);
        var previous = ledger.travel(id);
        var travel = previous == null ? FamilyChildren.travelAt(child, player.getUUID())
            : previous.leader(player.getUUID()).at(child.level().dimension().location().toString(), child.blockPosition());
        if (!FamilyChild.safeFamilyGround(player.serverLevel(), child.blockPosition())) {
            if (previous != null) travel = previous.leader(player.getUUID());
            else travel = new FamilyLedger.Travel(record.home().dimension(), record.home().position(), player.getUUID());
        }
        ledger.commitTravel(record.withGear(child.saveGear()).withMilestone(Milestone.FIRST_WALK), travel);
    }

    private int room(ServerPlayer player, UUID id, String raw) throws IOException {
        for (var place : FamilyHome.Place.values()) {
            if (place.name().equalsIgnoreCase(raw)) return room(player, id, place);
        }
        return denied(player, "room.unavailable");
    }

    private int room(ServerPlayer player, UUID id, FamilyHome.Place place) throws IOException {
        Child record = ledger.child(id);
        if (record == null || !canCare(player, id) || player.isSpectator()
                || !(player.pick(5, 0, false) instanceof BlockHitResult hit)
                || hit.getType() != net.minecraft.world.phys.HitResult.Type.BLOCK) return denied(player, "room.unavailable");
        FamilyChild live = children.live(id);
        if (live != null && live.isPassenger()) return denied(player, "room.unavailable");
        BlockPos position = switch (place) {
            case PLAY, YARD -> hit.getBlockPos().above();
            case BED, GARDEN -> hit.getBlockPos();
        };
        if (FamilyHome.canAssign(player, record, place, position)) {
            ledger.commitChild(record.withPlaces(record.places().with(place, position)));
        } else {
            var travel = ledger.travel(id);
            if (live == null || travel == null || !player.serverLevel().dimension().location().toString().equals(travel.dimension())
                    || live.level() != player.level() || live.distanceToSqr(player) > 36
                    || (place != FamilyHome.Place.GARDEN && place != FamilyHome.Place.PLAY)
                    || FamilyHome.usable(player, BlockPos.of(travel.position()), place, position) == null) {
                return denied(player, "room.unavailable");
            }
            ledger.commitTravel(record, travel.place(place, position));
        }
        postStatus(player, "room.saved");
        return 1;
    }

    private int returnChildSafely(ServerPlayer player, UUID id) {
        Child record = ledger.child(id);
        if (record == null || !canCare(player, id) || player.isSpectator() || !children.recoverToHome(record, player)) {
            return denied(player, "room.return_unavailable");
        }
        errands.cancel(id, children);
        postStatus(player, "room.returned");
        return 1;
    }

    private int callChild(ServerPlayer player, UUID id) throws IOException {
        if (!canCare(player, id) || player.isSpectator()) return denied(player, "child.unavailable");
        Child profile = ledger.child(id);
        if (!profile.canWalk()) return denied(player, "child.follow.infant");
        if (profile.recoverUntil() > now(player)) return denied(player, "child.follow.recovering");
        if (profile.recoverUntil() != 0) return denied(player, "child.follow.at_cradle");
        var travel = ledger.travel(id);
        if (travel != null && (travel.ride() != null || travel.stop() != null
                && (!player.serverLevel().dimension().location().toString().equals(travel.dimension())
                    || player.distanceToSqr(BlockPos.of(travel.position()).getCenter()) > 16 * 16))) {
            return denied(player, "child.travel.collect_at_stop");
        }
        var result = children.callToGuardian(profile, player, true);
        if (result != FamilyChild.FollowResult.ACCEPTED) {
            return denied(player, "child.follow." + result.name().toLowerCase(Locale.ROOT));
        }
        rememberWalk(player, id, children.live(id));
        errands.cancel(id, children);
        postStatus(player, "child.called");
        return 1;
    }

    private int voyage(ServerPlayer player, UUID id, boolean board) {
        if (!canCare(player, id) || player.isSpectator()) return denied(player, "child.unavailable");
        FamilyChild child = board ? interactiveChild(player, id) : children.live(id);
        if (child == null) return denied(player, "voyage.unavailable");
        FamilyChildVoyage.Result result = board ? FamilyChildVoyage.board(player, child) : FamilyChildVoyage.land(player, child);
        String key = "voyage." + result.name().toLowerCase(Locale.ROOT);
        if (result != FamilyChildVoyage.Result.BOARDED && result != FamilyChildVoyage.Result.LANDED) return denied(player, key);
        errands.cancel(id, children);
        postStatus(player, key);
        return 1;
    }

    private int garden(ServerPlayer player, UUID id) throws IOException {
        FamilyChild child = interactiveChild(player, id);
        if (child == null) return denied(player, "garden.unavailable");
        var result = errands.start(player, child, ledger);
        String key = "garden." + result.name().toLowerCase(Locale.ROOT);
        if (result != FamilyChildErrands.Result.STARTED && result != FamilyChildErrands.Result.DELIVERED) return denied(player, key);
        postStatus(player, key);
        return 1;
    }

    private int sendHome(ServerPlayer player, UUID id) throws IOException {
        return settleChild(player, id, false);
    }

    private int settleChild(ServerPlayer player, UUID id, boolean roam) throws IOException {
        FamilyChild child = interactiveChild(player, id);
        if (child == null) return denied(player, "child.unavailable");
        if (!FamilyChild.safeFamilyGround(player.serverLevel(), child.blockPosition())
                || !CradleAccess.allowed(player, child.blockPosition())) return denied(player, "child.wait.unsafe");
        var previous = ledger.travel(id);
        var travel = previous == null ? FamilyChildren.travelAt(child, null)
            : previous.waiting().at(player.serverLevel().dimension().location().toString(), child.blockPosition());
        ledger.commitTravel(ledger.child(id).withGear(child.saveGear()), roam ? travel.roam() : travel);
        errands.cancel(id, children);
        child.setHome(child.blockPosition());
        if (roam) child.roamHere();
        else child.requestReturn();
        postStatus(player, roam ? "child.roam.ready" : "child.wait.ready");
        return 1;
    }

    private int play(ServerPlayer player, UUID id) throws IOException {
        FamilyChild child = interactiveChild(player, id);
        if (child == null) return denied(player, "child.unavailable");
        Plan plan = advance(player);
        long now = now(player);
        Child profile = ledger.child(id);
        String name = player.getGameProfile().getName();
        boolean bonus = now >= plan.nextCareBonus();
        if (profile.moments().stream().anyMatch(moment -> name.equals(moment.caregiver()) && now - moment.tick() < 200)) {
            return denied(player, "child.play.wait");
        }
        Child played = profile.playedWith(name, now);
        if (bonus) {
            ledger.commitCareBonus(player.getUUID(), plan.withCareBonus(now + DAY), played);
            player.addEffect(new MobEffectInstance(MobEffects.DIG_SPEED, CARE_BONUS_DURATION, 0, true, false, true));
            player.sendSystemMessage(msg("child.bonus"));
        } else {
            ledger.commitChild(played);
            player.sendSystemMessage(msg("child.played", childName(profile)));
        }
        child.playWith(player);
        ballGame.start(child, player);
        return 1;
    }

    private int equip(ServerPlayer player, UUID id) throws IOException {
        return equip(player, id, null);
    }

    private int equip(ServerPlayer player, UUID id, String requiredSlot) throws IOException {
        FamilyChild child = interactiveChild(player, id);
        if (child == null || player.isSpectator()) return denied(player, "child.unavailable");
        ItemStack held = player.getMainHandItem();
        String slot = ChildEquipment.slot(child, held);
        if (slot == null || requiredSlot != null && !requiredSlot.equals(slot)) return denied(player, "child.equip.invalid");
        Gear gear = child.saveGear();
        int count = slot.equals(ChildEquipment.FOOD) ? held.getCount() : 1;
        String previous = gear.slots().get(slot);
        if (previous != null && (requiredSlot == null || count != held.getCount())) {
            return denied(player, "child.equip.occupied");
        }
        ItemStack returned = ChildEquipment.decode(player.registryAccess(), previous);
        var slots = new HashMap<>(gear.slots());
        slots.put(slot, held.copyWithCount(count).save(player.registryAccess()).getAsString());
        storeGear(child, new Gear(gear.health(), gear.guard(), slots));
        if (returned.isEmpty()) held.shrink(count);
        else player.setItemInHand(InteractionHand.MAIN_HAND, returned);
        player.sendSystemMessage(msg("child.equip.ready"));
        return 1;
    }

    private int take(ServerPlayer player, UUID id, String slot) throws IOException {
        FamilyChild child = interactiveChild(player, id);
        if (child == null || player.isSpectator()) return denied(player, "child.unavailable");
        if (!player.getMainHandItem().isEmpty()) return denied(player, "child.take.hand");
        Gear gear = child.saveGear();
        var slots = new HashMap<>(gear.slots());
        String saved = slots.remove(slot);
        if (saved == null) return denied(player, "child.take.empty");
        ItemStack returned = ChildEquipment.decode(player.registryAccess(), saved);
        storeGear(child, new Gear(gear.health(), gear.guard(), slots));
        player.setItemInHand(InteractionHand.MAIN_HAND, returned);
        player.sendSystemMessage(msg("child.take.ready"));
        return 1;
    }

    private int setGuard(ServerPlayer player, UUID id, boolean enabled) throws IOException {
        FamilyChild child = interactiveChild(player, id);
        if (child == null || player.isSpectator()) return denied(player, "child.unavailable");
        Gear gear = child.saveGear();
        storeGear(child, new Gear(gear.health(), enabled, gear.slots()));
        player.sendSystemMessage(msg(enabled ? "child.guard.enabled" : "child.guard.disabled"));
        return 1;
    }

    private void storeGear(FamilyChild child, Gear gear) throws IOException {
        ledger.commitChild(ledger.child(child.getUUID()).withGear(gear));
        child.loadGear(gear);
    }

    private int rename(ServerPlayer player, UUID id, String value) throws IOException {
        Child child = ledger.child(id);
        if (child == null || !child.owner().equals(player.getUUID())) return denied(player, "child.unavailable");
        String name = value.strip();
        if (name.isEmpty() || name.codePointCount(0, name.length()) > 32 ||
                name.codePoints().anyMatch(code -> Character.isISOControl(code) || code == 0xA7
                    || Character.getType(code) == Character.FORMAT)) return denied(player, "child.name.invalid");
        ledger.commitChild(child.withName(name));
        return showChild(player, id);
    }

    private int inviteGuardian(ServerPlayer player, UUID id) {
        Child child = ledger.child(id);
        if (child == null || child.shared() || !child.owner().equals(player.getUUID())
                || child.proposedGuardian().equals(child.owner())) return denied(player, "child.unavailable");
        ServerPlayer recipient = player.server.getPlayerList().getPlayer(child.proposedGuardian());
        if (recipient == null || recipient.isFakePlayer()) return denied(player, "partner.unavailable");
        long now = now(player);
        guardianInvites.values().removeIf(offer -> now >= offer.expires());
        if (guardianInvites.values().stream().anyMatch(offer -> offer.child().equals(id))) return denied(player, "request.cooldown");
        UUID invite = UUID.randomUUID();
        guardianInvites.put(invite, new GuardianInvite(id, child.owner(), child.proposedGuardian(), now + ACTION_WINDOW));
        player.sendSystemMessage(msg("guardian.sent"));
        recipient.sendSystemMessage(msg("guardian.received", player.getDisplayName()).append(" ")
            .append(button("request.accept", "guardian accept " + invite, ChatFormatting.GREEN)));
        return 1;
    }

    private int acceptGuardian(ServerPlayer player, UUID id) throws IOException {
        GuardianInvite offer = guardianInvites.get(id);
        if (offer == null || !offer.recipient().equals(player.getUUID())) return denied(player, "request.expired");
        guardianInvites.remove(id);
        Child child = ledger.child(offer.child());
        if (now(player) >= offer.expires() || child == null || child.shared() || !child.owner().equals(offer.owner())
                || !child.proposedGuardian().equals(player.getUUID())) return denied(player, "request.expired");
        ledger.commitChild(child.withGuardian(true));
        children.refresh(child.id());
        return showChild(player, child.id());
    }

    private int revokeGuardian(ServerPlayer player, UUID id) throws IOException {
        Child child = ledger.child(id);
        if (child == null || !child.owner().equals(player.getUUID())) return denied(player, "child.unavailable");
        guardianInvites.values().removeIf(offer -> offer.child().equals(id));
        ledger.commitChild(child.withGuardian(false));
        children.refresh(child.id());
        Home home = child.home();
        ServerPlayer formerGuardian = player.server.getPlayerList().getPlayer(child.proposedGuardian());
        if (home != null && formerGuardian != null
                && home.dimension().equals(formerGuardian.serverLevel().dimension().location().toString())) {
            FamilyPlanningNetwork.sendCradle(formerGuardian, home.position(), false);
        }
        return showChild(player, id);
    }

    private Home visitedHome(ServerPlayer player) {
        Visit visit = visits.get(player.getUUID());
        if (visit == null || now(player) >= visit.expires()) return null;
        Home checked = checkCradle(player, BlockPos.of(visit.home().position()));
        return visit.home().equals(checked) ? checked : null;
    }

    private static Home checkCradle(ServerPlayer player, BlockPos pos) {
        if (player.distanceToSqr(pos.getCenter()) > 36 || !CradleAccess.allowed(player, pos)) return null;
        UUID nonce = FamilyCradle.nonce(player.serverLevel(), pos);
        return nonce == null ? null : new Home(player.serverLevel().dimension().location().toString(), pos.asLong(), nonce);
    }

    private static ServerPlayer onlinePartner(ServerPlayer player) {
        UUID partnerId = partner(player);
        return partnerId == null || partnerId.equals(player.getUUID()) ? null
            : player.server.getPlayerList().getPlayer(partnerId);
    }

    private static boolean mutualPartners(ServerPlayer player, ServerPlayer other) {
        return other != null && !other.isFakePlayer() && !player.getUUID().equals(other.getUUID())
            && other.getUUID().equals(partner(player)) && player.getUUID().equals(partner(other));
    }

    private boolean availablePartner(ServerPlayer player, ServerPlayer other) {
        return mutualPartners(player, other) && ledger.get(other.getUUID()).invitations();
    }

    private static ServerPlayer availableResultRecipient(ServerPlayer player) {
        var other = onlinePartner(player);
        return mutualPartners(player, other) ? other : null;
    }

    private static UUID partner(ServerPlayer player) {
        var relationship = player.getData(CouplesAttachments.RELATIONSHIP);
        return relationship.status() == RelationshipData.Status.NONE ? null : relationship.partnerUuid().orElse(null);
    }

    private static boolean eligible(Plan plan, Mode mode) {
        return (plan.cycle() || mode == Mode.PLANNED) && plan.pregnancy().phase() == Pregnancy.Phase.EMPTY && plan.retryTicks() == 0;
    }

    private static FamilyTimeline.Phase phase(Plan plan) {
        return FamilyTimeline.phaseAt(plan.cycleTicks());
    }

    private Plan advance(ServerPlayer player) throws IOException {
        UUID id = player.getUUID();
        long now = now(player);
        Legacy legacy = player.getExistingData(LEGACY).orElse(null);
        if (legacy != null && !ledger.hasPlan(id)) ledger.commitPlan(id, legacy.importFor(id, now));
        if (legacy != null) player.removeData(LEGACY);
        Long previous = lastActive.put(id, now);
        Plan before = ledger.get(id);
        Plan after = before.advance(previous == null ? 0 : Math.max(0, now - previous), System.currentTimeMillis());
        if (after.appearanceAudience() != null && !after.appearanceAudience().equals(partner(player))) {
            after = after.withAppearanceAudience(null);
        }
        boolean phaseChanged = before.pregnancy().phase() != after.pregnancy().phase();
        if (phaseChanged || !Objects.equals(before.appearanceAudience(), after.appearanceAudience())) {
            ledger.commitPlan(id, after);
        } else {
            ledger.progress(id, after);
        }
        if (phaseChanged) {
            String notice = switch (before.pregnancy().phase()) {
                case PENDING -> after.pregnancy().phase() == Pregnancy.Phase.EMPTY ? "attempt.failure" : "attempt.success";
                case PREGNANT -> "birth.ready";
                case RECOVERY -> "recovery.complete";
                default -> null;
            };
            if (notice != null) postStatus(player, notice);
        }
        return after;
    }

    private void save(ServerPlayer player, Plan plan) throws IOException {
        ledger.commitPlan(player.getUUID(), plan);
        syncAppearance(player, plan);
    }

    private static int appearanceStage(Plan plan) {
        int stage = plan.pregnancy().stage();
        if (plan.pregnancy().phase() == Pregnancy.Phase.RECOVERY && plan.pregnancy().remainingTicks() > DAY) {
            stage = plan.pregnancy().remainingTicks() > 2 * DAY ? 2 : 1;
        }
        return stage;
    }

    private void syncAppearance(ServerPlayer player, Plan plan) {
        int stage = appearanceStage(plan);
        int self = plan.appearance() ? stage : 0;
        Integer previous = sentStages.put(player.getUUID(), self);
        if (previous == null || previous != self) FamilyPlanningNetwork.send(player, self);

        UUID audience = plan.appearanceAudience();
        ServerPlayer viewer = stage == 0 || audience == null ? null : player.server.getPlayerList().getPlayer(audience);
        SharedStage next = viewer != null && viewer.serverLevel() == player.serverLevel()
                && !viewer.isFakePlayer() && player.getUUID().equals(partner(viewer))
                && viewer.distanceToSqr(player) <= 64 * 64 ? new SharedStage(audience, stage) : null;
        SharedStage last = sharedStages.get(player.getUUID());
        if (Objects.equals(last, next)) return;
        if (last != null && (next == null || !last.viewer().equals(next.viewer()))) clearSharedAppearance(player);
        if (next != null && FamilyPlanningNetwork.sendPartner(viewer, player.getUUID(), next.stage())) {
            sharedStages.put(player.getUUID(), next);
        }
    }

    private void clearSharedAppearance(ServerPlayer player) {
        SharedStage last = sharedStages.remove(player.getUUID());
        if (last == null) return;
        ServerPlayer formerViewer = player.server.getPlayerList().getPlayer(last.viewer());
        if (formerViewer != null) FamilyPlanningNetwork.sendPartner(formerViewer, player.getUUID(), 0);
    }

    private void syncPartnerName(ServerPlayer player) {
        if (!FamilyPlanningNetwork.knowsPartnerName(player)) return;
        UUID id = partner(player);
        if (id == null) {
            sentPartnerNames.remove(player.getUUID());
            return;
        }
        ServerPlayer online = player.server.getPlayerList().getPlayer(id);
        String name = online != null ? online.getGameProfile().getName()
            : player.server.getProfileCache().get(id).map(GameProfile::getName).orElse("");
        var packet = new FamilyPlanningNetwork.PartnerName(id, name);
        var previous = sentPartnerNames.put(player.getUUID(), packet);
        if (!packet.equals(previous)) FamilyPlanningNetwork.sendPartnerName(player, packet);
    }

    private void syncCradles(ServerPlayer player) {
        for (Child child : ledger.childrenFor(player.getUUID())) {
            Home home = child.home();
            if (home == null || !child.canCare(player.getUUID()) ||
                    !home.dimension().equals(player.serverLevel().dimension().location().toString())) continue;
            BlockPos pos = BlockPos.of(home.position());
            if (player.distanceToSqr(pos.getCenter()) <= 576 && CradleAccess.allowed(player, pos)
                    && home.nonce().equals(FamilyCradle.nonce(player.serverLevel(), pos))) {
                FamilyPlanningNetwork.sendCradle(player, home.position(), !child.canWalk());
            }
        }
    }

    private static long now(ServerPlayer player) {
        return player.server.overworld().getGameTime();
    }

    private static long daysLeft(long ticks) {
        return Math.ceilDiv(ticks, DAY);
    }

    private void playerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.isFakePlayer() ||
                player.tickCount % 20 != 0 || ledger == null) return;
        try {
            UUID id = player.getUUID();
            syncPartnerName(player);
            if (ledger.hasPlan(id) || player.hasData(LEGACY)) {
                Plan plan = advance(player);
                syncAppearance(player, plan);
                if (plan.symptoms() && !plan.paused()) tickSymptoms(player, plan);
            }
            refreshStatus(player, ledger.get(id));
            if (player.tickCount % 40 == 0) syncCradles(player);
        } catch (IOException error) {
            reportStorageFailure(error);
        }
    }

    private static void tickSymptoms(ServerPlayer player, Plan plan) {
        if (plan.pregnancy().stage() == 3 && player.isSprinting() && player.tickCount % 80 == 0) {
            player.causeFoodExhaustion(0.16F);
        }
        if (player.tickCount % 1200 != 0 || player.getRandom().nextInt(4) != 0) return;
        if (plan.pregnancy().stage() == 1) player.displayClientMessage(msg("symptom.nausea"), true);
        else if (plan.cycle() && plan.pregnancy().phase() == Pregnancy.Phase.EMPTY
                && phase(plan) == FamilyTimeline.Phase.MENSTRUATION) {
            player.displayClientMessage(msg("symptom.cramps"), true);
        } else if (plan.pregnancy().stage() == 2) player.displayClientMessage(msg("symptom.movement"), true);
    }

    private void playerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            lastActive.put(player.getUUID(), now(player));
            syncPartnerName(player);
            syncRecovery(player);
            if (ledger != null && (ledger.hasPlan(player.getUUID()) || player.hasData(LEGACY))) {
                use(player, current -> {
                    syncAppearance(current, advance(current));
                    return 1;
                });
            }
        }
    }

    private void playerRespawned(PlayerEvent.PlayerRespawnEvent event) {
        sentStages.remove(event.getEntity().getUUID());
        visits.remove(event.getEntity().getUUID());
        if (event.getEntity() instanceof ServerPlayer player) syncRecovery(player);
    }

    private void playerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID id = event.getEntity().getUUID();
        if (event.getEntity() instanceof ServerPlayer player && ledger != null && ledger.hasPlan(id)) {
            try {
                advance(player);
                ledger.flush();
            } catch (IOException error) {
                reportStorageFailure(error);
            }
        }
        lastActive.remove(id);
        stopConfirmations.remove(id);
        familyScreens.remove(id);
        statusNotices.remove(id);
        childPanels.remove(id);
        offers.cancelFor(id);
        visits.remove(id);
        guardianInvites.values().removeIf(offer -> offer.owner().equals(id) || offer.recipient().equals(id));
        sentStages.remove(id);
        sentPartnerNames.remove(id);
        if (event.getEntity() instanceof ServerPlayer player) clearSharedAppearance(player);
        sharedStages.values().removeIf(view -> view.viewer().equals(id));
    }

    private void serverStarted(ServerStartedEvent event) {
        try {
            ledger = FamilyLedger.open(event.getServer().getWorldPath(LevelResource.ROOT)
                .resolve("data/erez_family_planning.json"));
        } catch (IOException error) {
            ledger = null;
            reportStorageFailure(error);
        }
    }

    private void serverTick(ServerTickEvent.Post event) {
        ballGame.tick(event.getServer(), children);
        if (ledger == null) return;
        if (event.getServer().getTickCount() % FamilyChildren.UPDATE_INTERVAL == 0) {
            children.tick(event.getServer(), ledger);
            try {
                errands.tick(event.getServer(), ledger, children);
            } catch (IOException error) {
                reportStorageFailure(error);
            }
            childPanels.entrySet().removeIf(entry -> {
                ServerPlayer viewer = event.getServer().getPlayerList().getPlayer(entry.getKey());
                if (viewer == null) return true;
                UUID id = entry.getValue();
                if (!canCare(viewer, id) || viewer.isSpectator()) {
                    FamilyPlanningNetwork.sendChildPanel(viewer, ChildPanel.closed(id));
                    return true;
                }
                FamilyPlanningNetwork.sendChildPanel(viewer, panelView(viewer, ledger.child(id), false));
                return false;
            });
        }
        if (event.getServer().getTickCount() % 600 != 0) return;
        long now = event.getServer().overworld().getGameTime();
        visits.values().removeIf(visit -> now >= visit.expires());
        guardianInvites.values().removeIf(offer -> now >= offer.expires());
        stopConfirmations.values().removeIf(confirmation -> now >= confirmation.expires());
        statusNotices.values().removeIf(notice -> now >= notice.expires());
        flush();
    }

    private void serverStopping(ServerStoppingEvent event) {
        flush();
        errands.clear();
        ballGame.clear();
        children.clear();
        ledger = null;
        offers.clear();
        lastActive.clear();
        sentStages.clear();
        sharedStages.clear();
        sentPartnerNames.clear();
        visits.clear();
        guardianInvites.clear();
        stopConfirmations.clear();
        familyScreens.clear();
        statusNotices.clear();
        childPanels.clear();
    }

    private void flush() {
        if (ledger == null) return;
        try {
            ledger.flush();
        } catch (IOException error) {
            reportStorageFailure(error);
        }
    }

    private static void reportStorageFailure(IOException error) {
        // Exception messages can embed malformed document content. Log only the failure type.
        LOGGER.error("Family planning storage failed ({})", error.getClass().getSimpleName());
    }

    @FunctionalInterface
    private interface Action {
        int run(ServerPlayer player) throws IOException;
    }

    private int use(ServerPlayer player, Action action) {
        if (ledger == null) return denied(player, "storage.unavailable");
        try {
            return action.run(player);
        } catch (IOException error) {
            reportStorageFailure(error);
            return denied(player, "storage.unavailable");
        }
    }

    static Component childName(Child child) {
        return child.name().isEmpty() ? msg("child.unnamed") : Component.literal(child.name());
    }

    private int denied(ServerPlayer player, String key) {
        postStatus(player, key);
        return 0;
    }

    private void postStatus(ServerPlayer player, String key) {
        var component = msg(key);
        player.sendSystemMessage(component);
        if (familyScreens.containsKey(player.getUUID()) || childPanels.containsKey(player.getUUID())) {
            statusNotices.put(player.getUUID(), new StatusNotice(component.copy().withStyle(ChatFormatting.YELLOW), now(player) + 160));
        }
    }

    private static MutableComponent setting(String key, boolean enabled) {
        return msg("status.setting", msg("status." + key), msg(enabled ? "status.on" : "status.off")
            .withStyle(enabled ? ChatFormatting.GREEN : ChatFormatting.GRAY));
    }

    private static Entry settingEntry(String key, boolean enabled) {
        var text = setting(key, enabled).append("  ").append(msg(enabled ? "status.disable" : "status.enable"));
        return new Entry(text, key + " " + !enabled, true, false);
    }

    private static Entry entry(String key, String action) {
        return new Entry(msg(key), action, true, false);
    }

    private static Component click(Entry entry) {
        return entry.label().copy().withStyle(style -> style
            .withColor(entry.destructive() ? ChatFormatting.RED : ChatFormatting.AQUA)
            .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/" + COMMAND + " " + entry.action())));
    }

    private static Component resultLine(Plan plan) {
        return msg("status.last_result", msg("status.result." + plan.lastResult().name().toLowerCase(Locale.ROOT)));
    }

    private static Component duration(long ticks) {
        long seconds = Math.ceilDiv(ticks, 20);
        return msg("status.duration", seconds / 60, String.format(Locale.ROOT, "%02d", seconds % 60));
    }

    private static MutableComponent button(String key, String command, ChatFormatting color) {
        return msg(key).withStyle(style -> style.withColor(color)
            .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/" + COMMAND + " " + command)));
    }

    static MutableComponent msg(String key, Object... args) {
        return Component.translatable(ID + "." + key, args);
    }
}
