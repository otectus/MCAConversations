package dev.otectus.mcaconversations.attention;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.Optional;

/**
 * {@code data/mcaconversations_attention.dat}: the {@link NoveltyLedger}, namespaced and versioned on its
 * own so it can never corrupt the conversation history it sits beside (handoff §8.4). The first world
 * load after the 1.8.3 upgrade creates an empty ledger whose tracking starts that day, and nothing about
 * the existing history is touched.
 *
 * <p>Created lazily, and marked dirty only by a write the ledger itself considers meaningful.
 */
public final class NoveltyLedgerSavedData extends SavedData {

    static final String DATA_NAME = "mcaconversations_attention";

    private final NoveltyLedger ledger;

    private NoveltyLedgerSavedData(NoveltyLedger ledger) {
        this.ledger = ledger;
    }

    public static NoveltyLedgerSavedData get(MinecraftServer server) {
        long today = dev.otectus.mcaconversations.util.WorldClock.gameDay(server);
        return server.overworld().getDataStorage().computeIfAbsent(
                tag -> new NoveltyLedgerSavedData(NoveltyLedger.load(tag, today)),
                () -> {
                    NoveltyLedgerSavedData created = new NoveltyLedgerSavedData(new NoveltyLedger(today));
                    created.setDirty();
                    return created;
                },
                DATA_NAME);
    }

    public static Optional<NoveltyLedgerSavedData> peek(MinecraftServer server) {
        if (server == null || server.overworld() == null) {
            return Optional.empty();
        }
        long today = dev.otectus.mcaconversations.util.WorldClock.gameDay(server);
        return Optional.ofNullable(server.overworld().getDataStorage().get(
                tag -> new NoveltyLedgerSavedData(NoveltyLedger.load(tag, today)), DATA_NAME));
    }

    public NoveltyLedger ledger() {
        return ledger;
    }

    /** Callers mark dirty after a meaningful write; reads never do. */
    public void changed() {
        setDirty();
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        return ledger.save();
    }
}
