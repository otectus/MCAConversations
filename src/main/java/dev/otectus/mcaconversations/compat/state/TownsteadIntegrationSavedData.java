package dev.otectus.mcaconversations.compat.state;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * The overworld {@code SavedData} file {@value #DATA_NAME}, wrapping {@link TownsteadIntegrationState}.
 * Loads without Townstead installed and is never reset when Townstead is removed. Mutate through
 * {@link #mutate} so a meaningful change marks the file dirty in the same step.
 */
public final class TownsteadIntegrationSavedData extends SavedData {

    public static final String DATA_NAME = "mcaconversations_townstead_state";

    private final TownsteadIntegrationState state;

    private TownsteadIntegrationSavedData(TownsteadIntegrationState state) {
        this.state = state;
    }

    public TownsteadIntegrationSavedData() {
        this(new TownsteadIntegrationState());
    }

    // 1.21.1 SavedData API: computeIfAbsent takes a SavedData.Factory (constructor + loader).
    public static TownsteadIntegrationSavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(TownsteadIntegrationSavedData::new, TownsteadIntegrationSavedData::load, null),
                DATA_NAME);
    }

    private static TownsteadIntegrationSavedData load(CompoundTag tag, HolderLookup.Provider provider) {
        return load(tag);
    }

    public static TownsteadIntegrationSavedData load(CompoundTag tag) {
        return new TownsteadIntegrationSavedData(TownsteadIntegrationState.read(tag));
    }

    /** Read-only access. */
    public TownsteadIntegrationState state() {
        return state;
    }

    /** Applies a change; marks the file dirty when {@code change} reports one. */
    public <T> T mutate(java.util.function.Function<TownsteadIntegrationState, T> change,
                        java.util.function.Predicate<T> changed) {
        T result = change.apply(state);
        if (state.writable() && changed.test(result)) {
            setDirty();
        }
        return result;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider provider) {
        return state.write(tag);
    }
}
