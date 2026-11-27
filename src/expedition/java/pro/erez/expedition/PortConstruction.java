package pro.erez.expedition;

import appeng.api.parts.PartHelper;
import appeng.api.util.AEColor;
import appeng.core.definitions.AEParts;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Builds in bounded batches and can resume after a load without overwriting intervening edits. */
final class PortConstruction {
    static final BlockPos PLATFORM_ORIGIN = new BlockPos(192, 35, 1280);
    private static final int BLOCKS_PER_TICK = 200;
    private final ServerLevel level;
    private final ExpeditionData data;
    private final Map<ExpeditionData.Site, Work> ongoing = new EnumMap<>(ExpeditionData.Site.class);

    PortConstruction(ServerLevel level, ExpeditionData data) {
        this.level = level;
        this.data = data;
    }

    void queue(ExpeditionData.Site site, BlockPos origin) {
        var build = data.build(site);
        if (build != null) throw new IllegalStateException("Expedition site already recorded: " + site);
        BlockPos expected = site == ExpeditionData.Site.PLATFORM ? PLATFORM_ORIGIN : TerminalArchitecture.ORIGIN;
        if (!origin.equals(expected)) throw new IllegalStateException("Surveyed anchor is " + expected.toShortString());
        Work work = makeWork(site, origin);
        if (site == ExpeditionData.Site.TERMINAL) {
            var host = PartHelper.getPartHost(level, TerminalArchitecture.ME_SOURCE);
            if (host == null || host.getPart(null) == null) throw new IllegalStateException("NS-01 ME cable is unavailable");
            for (BlockPos pos : TerminalArchitecture.cableRoute(origin)) requireClear(pos);
        }
        for (var placement : work.blocks) requireClear(placement.getKey());
        data.prepare(site, origin);
        ongoing.put(site, work);
    }

    private void requireClear(BlockPos at) {
        if (level.isOutsideBuildHeight(at) || !level.getWorldBorder().isWithinBounds(at) || !level.hasChunkAt(at)
                || !level.getBlockState(at).isAir() || level.getBlockEntity(at) != null) {
            throw new IllegalStateException("Occupied or unloaded expedition cell " + at.toShortString());
        }
    }

    void tick() {
        for (var site : ExpeditionData.Site.values()) {
            var build = data.build(site);
            if (build == null || build.complete || !level.hasChunkAt(build.origin)) continue;
            var work = ongoing.computeIfAbsent(site, key -> makeWork(site, build.origin));
            work.tick(site, build.origin);
        }
    }

    String state(ExpeditionData.Site site) {
        var build = data.build(site);
        if (build == null) return "none";
        if (build.complete) return "complete";
        var work = ongoing.get(site);
        if (work == null) return "waiting";
        return work.status == null ? "building " + work.cursor + "/" + work.blocks.size() : work.status;
    }

    boolean terminalOnline() {
        var build = data.build(ExpeditionData.Site.TERMINAL);
        if (build == null || !build.complete) return false;
        var terminal = build.origin.offset(TerminalArchitecture.ME_TERMINAL);
        if (!level.hasChunkAt(terminal)) return false;
        var host = PartHelper.getPartHost(level, terminal);
        var part = host == null ? null : host.getPart(Direction.NORTH);
        var node = part == null ? null : part.getGridNode();
        return node != null && node.isActive();
    }

    private Work makeWork(ExpeditionData.Site site, BlockPos origin) {
        var plan = site == ExpeditionData.Site.PLATFORM ? OffshoreArchitecture.layout(origin) : TerminalArchitecture.layout(origin);
        return new Work(new ArrayList<>(plan.entrySet()));
    }

    private void finishTerminal(BlockPos origin) {
        for (BlockPos pos : TerminalArchitecture.cableRoute(origin)) {
            if (!level.hasChunkAt(pos)) throw new IllegalStateException("waiting for cable chunk " + pos.toShortString());
            var host = PartHelper.getPartHost(level, pos);
            if (host == null || host.getPart(null) == null) {
                requireClear(pos);
                if (PartHelper.setPart(level, pos, null, null, AEParts.GLASS_CABLE.item(AEColor.TRANSPARENT)) == null) {
                    throw new IllegalStateException("could not place cable " + pos.toShortString());
                }
            }
        }
        BlockPos terminal = origin.offset(TerminalArchitecture.ME_TERMINAL);
        var host = PartHelper.getPartHost(level, terminal);
        if (host != null && host.getPart(Direction.NORTH) == null
                && PartHelper.setPart(level, terminal, Direction.NORTH, null, AEParts.TERMINAL.asItem()) == null) {
            throw new IllegalStateException("could not mount AE2 terminal");
        }
        if (host == null) throw new IllegalStateException("terminal cable missing");
    }

    private void writeSign(BlockPos at, List<String> words) {
        if (!(level.getBlockEntity(at) instanceof SignBlockEntity sign)) return;
        var text = sign.getFrontText();
        for (int i = 0; i < words.size(); i++) text = text.setMessage(i, Component.literal(words.get(i)));
        sign.setText(text, true);
        sign.setWaxed(true);
        level.sendBlockUpdated(at, sign.getBlockState(), sign.getBlockState(), Block.UPDATE_CLIENTS);
    }

    private final class Work {
        final List<Map.Entry<BlockPos, BlockState>> blocks;
        int cursor;
        String status;

        Work(List<Map.Entry<BlockPos, BlockState>> blocks) { this.blocks = blocks; }

        void tick(ExpeditionData.Site site, BlockPos origin) {
            status = null;
            int through = Math.min(blocks.size(), cursor + BLOCKS_PER_TICK);
            while (cursor < through) {
                var placement = blocks.get(cursor);
                BlockPos at = placement.getKey();
                if (!level.hasChunkAt(at)) {
                    status = "waiting for chunk " + at.toShortString();
                    return;
                }
                BlockState existing = level.getBlockState(at);
                if (!existing.is(placement.getValue().getBlock())) {
                    if (!existing.isAir() || level.getBlockEntity(at) != null) {
                        status = "blocked at " + at.toShortString();
                        return;
                    }
                    if (!level.setBlockAndUpdate(at, placement.getValue())) {
                        status = "placement refused at " + at.toShortString();
                        return;
                    }
                }
                cursor++;
            }
            if (cursor < blocks.size()) return;
            try {
                if (site == ExpeditionData.Site.TERMINAL) finishTerminal(origin);
                var signs = site == ExpeditionData.Site.TERMINAL ? TerminalArchitecture.signs(origin) : OffshoreArchitecture.signs(origin);
                for (var sign : signs.entrySet()) writeSign(sign.getKey(), sign.getValue());
                data.finish(site);
                ongoing.remove(site);
            } catch (IllegalStateException pending) {
                status = pending.getMessage();
            }
        }
    }
}
