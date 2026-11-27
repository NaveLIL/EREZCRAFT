package pro.erez.expedition;

import appeng.api.config.Actionable;
import appeng.api.config.PowerMultiplier;
import appeng.api.networking.IGridNode;
import appeng.api.networking.security.IActionSource;
import appeng.api.parts.PartHelper;
import appeng.api.stacks.AEItemKey;
import appeng.api.storage.MEStorage;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import com.simibubi.create.Create;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import io.netty.channel.embedded.EmbeddedChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import pro.erez.interstice.ship.SkatData;
import pro.erez.interstice.ship.SkatHelmEntity;
import pro.erez.interstice.vehicle.VehicleAccess;

/** Added to a fixture copy of the shipping JAR. Only the owned r3 freight world may be modified. */
@EventBusSubscriber(modid = ExpeditionPort.ID)
public final class ExpeditionFreightBridgeCheck {
    private static final Path EXTRA = Path.of(".owned-erez-expedition-freight-bridge");
    private static final Path FREIGHT = Path.of(".owned-erez-freight-check");
    private static final Path RESULT = Path.of("expedition-freight-bridge.json");
    private static final Path WARM = Path.of("freight-warm.json");
    private static final Path COLD = Path.of("freight-cold.json");
    private static final String PLAYER = "FreightProbe";
    private static final UUID PLAYER_ID = UUID.fromString("0fb2977e-4766-3e68-8f06-bd8c0fad61b0");
    private static final BlockPos HALL = TerminalArchitecture.ORIGIN;
    private static final BlockPos OLD_ME = TerminalArchitecture.ME_SOURCE;
    private static final BlockPos NEW_ME = HALL.offset(TerminalArchitecture.ME_TERMINAL);
    private static final BlockPos DOCK_CONTROL = new BlockPos(39, 37, 15);
    private static final BlockPos FACTORY_CONTROL = new BlockPos(11, 146, 19);
    private static final BlockPos OLD_LAVA = new BlockPos(11, 146, 18);
    private static final BlockPos NORTH_LAVA = new BlockPos(10, 146, 17);
    private static final BlockPos CRANE_CONTROL = new BlockPos(36, 37, 14);
    private static final BlockPos LOAD_STATION = new BlockPos(32, 146, 12);
    private static final BlockPos FACTORY_STATION = new BlockPos(6, 146, 12);
    private static final Path FREIGHT_SAVE = Path.of("dimensions/interstice/islands_v6/data/erez_freight.dat");
    private static final Set<String> NATURAL = Set.of("riftstone", "weathered_vaultstone", "abyssal_turf", "abyssal_dirt",
            "vitriolite", "pyrolith", "aerolite", "phosphorite", "toxic_sand", "heavy_toxin", "light_toxin", "light_sea",
            "mineral_frost", "mineral_dust", "rift_cobweb", "tide_sprout", "gloomcrown_log", "gloomcrown_leaves");
    private static final ItemStack COPPER = new ItemStack(Items.RAW_COPPER, 24);
    private static final ItemStack GOLD = named(new ItemStack(Items.RAW_GOLD, 8), "Партия нижнего моря");
    private static final ItemStack COAL = named(new ItemStack(Items.COAL, 16), "НС-01 · обратное топливо");
    private static final JsonObject REPORT = new JsonObject();

    private enum Phase { LOAD, BUILD, WAIT_NETWORK, INBOUND, OUTBOUND, DONE }
    private static Phase phase;
    private static ServerLevel level;
    private static Path savedFreight;
    private static Iterator<ChunkPos> loads;
    private static ServerPlayer actor;
    private static ServerSubLevel ship;
    private static UUID expectedShip;
    private static UUID expectedTrain;
    private static int ticks;
    private static boolean sawInboundTrain;
    private static boolean sawOutboundTrain;
    private static double drawnGridPower;
    private static final Map<BlockPos, BlockState> protectedStates = new LinkedHashMap<>();

    @SubscribeEvent
    public static void boot(ServerStartedEvent event) throws Exception {
        var server = event.getServer();
        if (!server.isDedicatedServer() || !Files.isRegularFile(FREIGHT) || !Files.isRegularFile(EXTRA)) return;
        Path world = server.getWorldPath(LevelResource.ROOT).normalize();
        if (!"freight-fixture".equals(world.getFileName().toString()) || Files.exists(RESULT)) return;
        try {
            JsonObject oldWarm = JsonParser.parseString(Files.readString(WARM)).getAsJsonObject();
            JsonObject oldCold = JsonParser.parseString(Files.readString(COLD)).getAsJsonObject();
            require(oldWarm.get("passed").getAsBoolean() && oldCold.get("passed").getAsBoolean(), "Commissioned freight proof required");
            expectedShip = UUID.fromString(oldWarm.get("skat").getAsString());
            expectedTrain = UUID.fromString(oldWarm.get("train").getAsString());
            savedFreight = world.resolve(FREIGHT_SAVE);
            checkSavedFreight();
            level = server.getLevel(ExpeditionPort.REGION);
            require(level != null && ExpeditionData.get(level).build(ExpeditionData.Site.TERMINAL) == null, "Unused terminal region required");
            require(ExpeditionData.get(level).build(ExpeditionData.Site.PLATFORM) == null, "Bridge test must never commission the offshore platform");
            var chunks = new LinkedHashSet<ChunkPos>();
            for (int z = -1; z <= 1; z++) for (int x = -1; x <= 3; x++) chunks.add(new ChunkPos(x,z));
            TerminalArchitecture.layout(HALL).keySet().forEach(p -> chunks.add(new ChunkPos(p)));
            TerminalArchitecture.cableRoute(HALL).forEach(p -> chunks.add(new ChunkPos(p)));
            loads = chunks.iterator();
            REPORT.addProperty("original_skat_uuid", expectedShip.toString());
            REPORT.addProperty("original_train_uuid", expectedTrain.toString());
            REPORT.addProperty("previous_freight_fixture_passed", true);
            phase = Phase.LOAD;
        } catch (Exception | AssertionError failure) {
            fail(server, failure);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void tick(ServerTickEvent.Post event) throws Exception {
        if (phase == null || phase == Phase.DONE) return;
        try {
            require(++ticks <= 2500, "Fixture timed out: " + phase);
            switch (phase) {
                case LOAD -> loadChunk();
                case BUILD -> queueTerminal(event.getServer());
                case WAIT_NETWORK -> dispatchInbound(event.getServer());
                case INBOUND -> awaitInbound();
                case OUTBOUND -> awaitOutbound(event.getServer());
                case DONE -> { }
            }
        } catch (Exception | AssertionError failure) {
            fail(event.getServer(), failure);
        }
    }

    private static void loadChunk() {
        if (!loads.hasNext()) {
            phase = Phase.BUILD;
            return;
        }
        ChunkPos chunk = loads.next();
        level.setChunkForced(chunk.x,chunk.z,true);
        level.getChunk(chunk.x,chunk.z);
    }

    private static void queueTerminal(MinecraftServer server) throws Exception {
        require(level.getBlockState(DOCK_CONTROL).is(Blocks.LEVER),"Old freight dock lever missing");
        require(terminal(OLD_ME,Direction.SOUTH) != null, "Old freight ME terminal missing");
        restoreFixtureUpperControl();
        for (BlockPos pos : BlockPos.betweenClosed(0,145,7,50,151,23)) {
            BlockState state = level.getBlockState(pos);
            if (!state.isAir() && !isNatural(state)) protectedStates.put(pos.immutable(),state);
        }
        for (BlockPos pos : new BlockPos[]{DOCK_CONTROL,FACTORY_CONTROL,OLD_ME,CRANE_CONTROL,LOAD_STATION,FACTORY_STATION}) {
            protectedStates.put(pos,level.getBlockState(pos));
        }
        var sites = new LinkedHashSet<>(TerminalArchitecture.layout(HALL).keySet());
        TerminalArchitecture.cableRoute(HALL).forEach(sites::add);
        int cleared = 0;
        for (BlockPos pos : sites) {
            BlockState state = level.getBlockState(pos);
            if (state.isAir()) continue;
            var block = BuiltInRegistries.BLOCK.getKey(state.getBlock());
            require(!protectedStates.containsKey(pos) && level.getBlockEntity(pos) == null
                            && isNatural(state),
                    "Foreign or existing freight block in the terminal plan: " + block + " at " + pos);
            level.setBlock(pos,Blocks.AIR.defaultBlockState(),Block.UPDATE_CLIENTS);
            cleared++;
        }
        REPORT.addProperty("fixture_natural_cells_cleared",cleared);
        require(server.getCommands().getDispatcher().execute("erezexpedition build terminal -4 146 26",
                server.createCommandSourceStack().withLevel(level)) == 1,"Terminal command failed against existing freight network");
        phase = Phase.WAIT_NETWORK;
        System.out.println("ExpeditionFreightBridge: terminal queued with intact original freight line");
    }

    private static void restoreFixtureUpperControl() {
        var previous=level.getBlockState(FACTORY_CONTROL);
        if (previous.is(Blocks.LEVER)) {
            require(!level.getBlockState(OLD_LAVA).is(Blocks.LAVA),"Upper control already touches the old lava source");
            return;
        }
        require(Files.isRegularFile(FREIGHT) && Files.isRegularFile(EXTRA)
                && previous.is(Blocks.POLISHED_DEEPSLATE) && level.getBlockEntity(FACTORY_CONTROL)==null
                && level.getBlockState(FACTORY_CONTROL.below()).is(Blocks.POLISHED_DEEPSLATE)
                && level.getBlockState(OLD_LAVA).is(Blocks.LAVA) && level.getFluidState(OLD_LAVA).isSource()
                && BuiltInRegistries.BLOCK.getKey(level.getBlockState(NORTH_LAVA.south()).getBlock()).toString()
                        .equals("mekanismgenerators:heat_generator")
                && level.getBlockState(NORTH_LAVA.east()).is(Blocks.POLISHED_DEEPSLATE)
                && level.getBlockState(NORTH_LAVA.below()).is(Blocks.POLISHED_DEEPSLATE),
                "Unexpected inherited lava enclosure, heat generator or upper fixture control");
        var seals=new BlockPos[]{NORTH_LAVA.west(),NORTH_LAVA.north(),NORTH_LAVA.above()};
        for (BlockPos pos : seals) {
            require(level.getBlockState(pos).isAir() && level.getBlockEntity(pos)==null,"North lava enclosure is obstructed: " + pos);
        }
        require(level.getBlockState(NORTH_LAVA).isAir() && level.getBlockEntity(NORTH_LAVA)==null,
                "North lava source cell is obstructed");
        for (BlockPos pos : seals) {
            require(level.setBlockAndUpdate(pos,Blocks.POLISHED_DEEPSLATE.defaultBlockState()),"Could not seal new lava cell: " + pos);
        }
        require(level.setBlockAndUpdate(NORTH_LAVA,Blocks.LAVA.defaultBlockState())
                && level.getFluidState(NORTH_LAVA).isSource(),"Could not feed generator from the contained north side");
        require(level.setBlockAndUpdate(OLD_LAVA,Blocks.POLISHED_DEEPSLATE.defaultBlockState()),"Could not seal the old lava cell");
        var lever=Blocks.LEVER.defaultBlockState().setValue(BlockStateProperties.ATTACH_FACE,AttachFace.FLOOR);
        require(level.setBlockAndUpdate(FACTORY_CONTROL,lever),"Could not restore canonical upper control on the old fixture");
        REPORT.addProperty("historical_fixture_upper_lever_restored_at_canonical_position",true);
        REPORT.addProperty("historical_fixture_lava_moved_to_sealed_north_cell",true);
    }

    private static void dispatchInbound(MinecraftServer server) throws Exception {
        var terminal = ExpeditionData.get(level).build(ExpeditionData.Site.TERMINAL);
        if (terminal == null || !terminal.complete || linkedStorage() == null) return;
        verifyProtected();
        if (!observeGeneratorProduction()) return;
        REPORT.addProperty("old_and_new_terminal_share_active_grid",true);
        REPORT.addProperty("original_me_active_with_restored_upper_control",true);
        if (actor == null) actor = login(server);
        var sublevels = SubLevelContainer.getContainer(level);
        if (sublevels == null || !(sublevels.getSubLevel(expectedShip) instanceof ServerSubLevel body)) return;
        ship = body;
        var helm = helm();
        if (helm == null || ship.latestLinearVelocity.lengthSquared() >= .45 * .45) return;
        require(VehicleAccess.allowed(actor,helm),"Existing freight actor cannot access the commissioned Skat");
        require(Create.RAILWAYS.trains.get(expectedTrain) != null,"Commissioned freight train missing");
        ChestMenu cargo = openHold();
        require(cargo.getContainer().isEmpty(),"Expected empty old hold before fixture transfers");
        deposit(cargo,COPPER);
        deposit(cargo,GOLD);
        require(count(cargo,COPPER)==24 && count(cargo,GOLD)==8,"Ordinary chest menu did not seed exact tagged cargo");
        actor.closeContainer();
        var me=linkedStorage();
        require(simulate(me,COPPER)==0 && simulate(me,GOLD)==0 && simulate(me,COAL)==0,"Expected empty linked freight inventory before dispatch");
        clickControl(DOCK_CONTROL);
        REPORT.addProperty("ordinary_cargo_menu_copper_inserted",24);
        REPORT.addProperty("ordinary_cargo_menu_named_gold_inserted",8);
        phase = Phase.INBOUND;
        System.out.println("ExpeditionFreightBridge: named cargo sent from commissioned Skat");
    }

    private static boolean observeGeneratorProduction() throws ReflectiveOperationException {
        if (REPORT.has("real_heat_generator_energy_per_tick"))return true;
        var generator=level.getBlockEntity(NORTH_LAVA.south());
        require(generator!=null && level.getFluidState(NORTH_LAVA).isSource()
                && level.getBlockState(NORTH_LAVA).is(Blocks.LAVA),"Restored generator has no contained source lava");
        long produced=((Number)generator.getClass().getMethod("getProductionRate").invoke(generator)).longValue();
        if (produced>0) {
            REPORT.addProperty("real_heat_generator_energy_per_tick",produced);
            REPORT.addProperty("isolated_me_test_demand",drawnGridPower);
            return true;
        }
        // A full idle battery can suppress the measurement. Draw through the actual ME grid.
        if (ticks%8==0) {
            var source=terminal(OLD_ME,Direction.SOUTH);
            drawnGridPower+=source.getGrid().getEnergyService().extractAEPower(32,Actionable.MODULATE,PowerMultiplier.ONE);
        }
        return false;
    }

    private static void awaitInbound() {
        var train=Create.RAILWAYS.trains.get(expectedTrain);
        if (train != null && Math.abs(train.speed) > .04) sawInboundTrain=true;
        var me=linkedStorage();
        if (me == null || simulate(me,COPPER)<24 || simulate(me,GOLD)<8) return;
        require(sawInboundTrain,"Original Create train did not move on the factory leg");
        require(simulate(me,COPPER)==24 && simulate(me,GOLD)==8,"Linked provider duplicated inbound cargo");
        require(extract(me,COPPER,Actionable.MODULATE)==24 && extract(me,GOLD,Actionable.MODULATE)==8
                && simulate(me,COPPER)==0 && simulate(me,GOLD)==0,"Linked provider did not extract exact tagged freight once");
        require(me.insert(AEItemKey.of(COAL),COAL.getCount(),Actionable.MODULATE,IActionSource.empty())==COAL.getCount()
                && simulate(me,COAL)==COAL.getCount(),"Expanded ME terminal did not accept named coal into the old Freight provider");
        clickControl(FACTORY_CONTROL);
        REPORT.addProperty("new_north_me_read_and_extracted_raw_copper",24);
        REPORT.addProperty("new_north_me_read_and_extracted_named_gold",8);
        REPORT.addProperty("new_north_me_inserted_named_return_coal",16);
        REPORT.addProperty("real_upper_freight_lever_clicked",true);
        phase = Phase.OUTBOUND;
        System.out.println("ExpeditionFreightBridge: old upper freight lever sent new terminal coal to Skat");
    }

    private static void awaitOutbound(MinecraftServer server) throws Exception {
        var train=Create.RAILWAYS.trains.get(expectedTrain);
        if (train != null && Math.abs(train.speed)>.04)sawOutboundTrain=true;
        if (ticks%32!=0)return;
        ChestMenu hold=openHold();
        int found=count(hold,COAL);
        actor.closeContainer();
        if (found<COAL.getCount())return;
        require(found==COAL.getCount() && sawOutboundTrain,"Wrong named quantity or no train motion on return");
        require(SubLevelContainer.getContainer(level).getSubLevel(expectedShip)==ship,"Return cargo was read from a different real ship");
        var me=linkedStorage();
        require(me!=null && simulate(me,COAL)==0,"Returned fuel remained in the expanded ME provider");
        verifyProtected();
        require(ExpeditionData.get(level).build(ExpeditionData.Site.PLATFORM)==null,"Bridge test illegally built the offshore platform");
        server.saveEverything(false,true,true);
        checkSavedFreight();
        REPORT.addProperty("same_original_skat_hold_received_named_coal",found);
        REPORT.addProperty("real_create_train_moved_both_directions",true);
        REPORT.addProperty("original_freight_controls_tracks_and_me_preserved",true);
        REPORT.addProperty("no_sailing_or_mining_claimed_by_bridge_probe",true);
        finish(server,true);
    }

    private static void checkSavedFreight() throws Exception {
        CompoundTag record=NbtIo.readCompressed(savedFreight,NbtAccounter.unlimitedHeap()).getCompound("data");
        require(record.hasUUID("Ship") && expectedShip.equals(record.getUUID("Ship"))
                && record.hasUUID("Train") && expectedTrain.equals(record.getUUID("Train"))
                && record.contains("Route") && !record.contains("Shipment"),"Saved freight route changed or was already busy");
    }

    private static void verifyProtected() {
        for (var entry : protectedStates.entrySet()) {
            require(level.getBlockState(entry.getKey()).is(entry.getValue().getBlock()),
                    "Original freight block replaced at " + entry.getKey());
        }
    }

    private static boolean isNatural(BlockState state) {
        var id=BuiltInRegistries.BLOCK.getKey(state.getBlock());
        return id.getNamespace().equals("interstice") && NATURAL.contains(id.getPath())
                || state.is(Blocks.WATER) || state.is(Blocks.STONE);
    }

    private static ServerPlayer login(MinecraftServer server) {
        var profile=new GameProfile(PLAYER_ID,PLAYER);
        var cookie=CommonListenerCookie.createInitial(profile,false);
        var player=new ServerPlayer(server,level,profile,cookie.clientInformation());
        var connection=new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        NetworkRegistry.configureMockConnection(connection);
        server.getPlayerList().placeNewPlayer(connection,player,cookie);
        player.setGameMode(GameType.SURVIVAL);
        player.setInvulnerable(true);
        require(player.hasPermissions(4),"Existing fixture OP did not authorize FreightProbe");
        return player;
    }

    private static SkatHelmEntity helm() {
        if (ship == null || ship.isRemoved())return null;
        if (VehicleAccess.anchor(level,ship.getPlot().getCenterBlock()) instanceof SkatHelmEntity helm)return helm;
        return null;
    }

    private static ChestMenu openHold() throws Exception {
        var helm=helm();
        require(helm!=null,"Original freight Skat helm disappeared");
        var deck=SkatData.CARGO.getLast();
        var origin=helm.origin();
        Vec3 deckWorld=ship.logicalPose().transformPosition(new Vec3(origin.getX()+deck.x(),
                origin.getY()+deck.y()+.5,origin.getZ()+deck.z()));
        actor.teleportTo(level,deckWorld.x,deckWorld.y+1,deckWorld.z,0,0);
        require(level.getServer().getCommands().getDispatcher().execute("erezfreight cargo",actor.createCommandSourceStack()) == 1
                && actor.containerMenu instanceof ChestMenu,"Real old Freight cargo menu did not open beside authorized Skat");
        ChestMenu menu=(ChestMenu)actor.containerMenu;
        require(menu.getRowCount()==1 && menu.stillValid(actor),"Expected authorized nine-slot Freight hold menu");
        return menu;
    }

    private static void deposit(ChestMenu menu,ItemStack input) {
        int slot=0;
        while (slot<9 && !actor.getInventory().getItem(slot).isEmpty())slot++;
        require(slot<9,"Fixture hotbar lacks a vacant input slot");
        actor.getInventory().setItem(slot,input.copy());
        menu.clicked(36+slot,0,ClickType.QUICK_MOVE,actor);
        require(actor.getInventory().getItem(slot).isEmpty(),"Vanilla QUICK_MOVE did not deposit all cargo");
    }

    private static int count(ChestMenu menu,ItemStack wanted) {
        int found=0;
        for (int i=0;i<9;i++) {
            var stack=menu.getContainer().getItem(i);
            if (ItemStack.isSameItemSameComponents(stack,wanted))found+=stack.getCount();
        }
        return found;
    }

    private static void clickControl(BlockPos pos) {
        require(level.getBlockState(pos).is(Blocks.LEVER),"Original Freight lever disappeared: " + pos);
        actor.teleportTo(level,pos.getX()+.5,pos.getY(),pos.getZ()+1.5,180,0);
        actor.setShiftKeyDown(false);
        ItemStack previous=actor.getMainHandItem();
        actor.setItemInHand(InteractionHand.MAIN_HAND,ItemStack.EMPTY);
        try {
            var hit=new BlockHitResult(Vec3.atCenterOf(pos),Direction.SOUTH,pos,false);
            var result=actor.gameMode.useItemOn(actor,level,ItemStack.EMPTY,InteractionHand.MAIN_HAND,hit);
            require(result.consumesAction(),"Original Freight lever did not consume click: " + pos);
        } finally {
            actor.setItemInHand(InteractionHand.MAIN_HAND,previous);
        }
    }

    private static IGridNode terminal(BlockPos pos,Direction face) {
        var host=PartHelper.getPartHost(level,pos);
        var part=host==null?null:host.getPart(face);
        return part==null?null:part.getGridNode();
    }

    private static MEStorage linkedStorage() {
        var original=terminal(OLD_ME,Direction.SOUTH);
        var newNorth=terminal(NEW_ME,Direction.NORTH);
        if (original==null || newNorth==null || !original.isActive() || !newNorth.isActive()
                || original.getGrid()==null || original.getGrid()!=newNorth.getGrid())return null;
        return newNorth.getGrid().getStorageService().getInventory();
    }

    private static long extract(MEStorage me,ItemStack stack,Actionable mode) {
        return me.extract(AEItemKey.of(stack),128,mode,IActionSource.empty());
    }

    private static long simulate(MEStorage me,ItemStack stack) { return extract(me,stack,Actionable.SIMULATE); }

    private static ItemStack named(ItemStack stack,String name) {
        stack.set(DataComponents.CUSTOM_NAME,Component.literal(name));
        return stack;
    }

    private static void require(boolean yes,String reason) {
        if (!yes)throw new AssertionError(reason);
    }

    private static void fail(MinecraftServer server,Throwable failure) throws Exception {
        failure.printStackTrace();
        REPORT.addProperty("error",failure.toString());
        REPORT.addProperty("failed_phase",String.valueOf(phase));
        finish(server,false);
    }

    private static void finish(MinecraftServer server,boolean passed) throws Exception {
        phase=Phase.DONE;
        REPORT.addProperty("passed",passed);
        REPORT.addProperty("ticks",ticks);
        Path temp=RESULT.resolveSibling(RESULT.getFileName()+".pending");
        Files.writeString(temp,REPORT.toString());
        Files.move(temp,RESULT,StandardCopyOption.ATOMIC_MOVE);
        server.halt(false);
    }
}
