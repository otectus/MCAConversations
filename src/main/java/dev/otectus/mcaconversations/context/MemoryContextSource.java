package dev.otectus.mcaconversations.context;

import dev.otectus.mcaconversations.api.v1.McaConversationsApi;
import dev.otectus.mcaconversations.api.v1.model.MemoryCategory;
import dev.otectus.mcaconversations.api.v1.model.MemoryView;
import net.minecraft.server.level.ServerLevel;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * Exposes persistent personal memory summaries through {@link McaConversationsApi}.
 */
public final class MemoryContextSource implements ConversationContextSource {

    public static final String ID = "social_memory";

    private static final List<ContextKey<?>> DECLARES = List.of(
            ContextKeys.MEMORY_HAS_SHARED_PAST,
            ContextKeys.MEMORY_COUNT,
            ContextKeys.MEMORY_RECENT_CATEGORIES,
            ContextKeys.MEMORY_HAS_LONG_ABSENCE);

    @Override
    public String id() {
        return ID;
    }

    @Override
    public List<ContextKey<?>> declares() {
        return DECLARES;
    }

    @Override
    public boolean isAvailable(ContextRequest request) {
        return request.villager() != null && request.player() != null;
    }

    @Override
    public void contribute(ContextSnapshotBuilder builder, ContextRequest request) {
        if (request.villager() == null || request.player() == null) {
            builder.allUnavailable(DECLARES);
            builder.reportCapability(ContextCapabilities.Status.ABSENT, "missing actor");
            return;
        }
        if (request.volatileOnly()) {
            builder.reportCapability(ContextCapabilities.Status.READY, "");
            return;
        }
        ServerLevel level = request.player().serverLevel();
        List<MemoryView> memories = McaConversationsApi.queryMemories(
                level, request.villager().getUUID(), Optional.of(request.player().getUUID()), 32);
        builder.put(ContextKeys.MEMORY_HAS_SHARED_PAST, !memories.isEmpty());
        builder.put(ContextKeys.MEMORY_COUNT, memories.size());
        Set<String> categories = new LinkedHashSet<>();
        boolean longAbsence = false;
        for (MemoryView memory : memories) {
            if (memory.category() != null) {
                categories.add(memory.category().name().toLowerCase(Locale.ROOT));
                if (memory.category() == MemoryCategory.LONG_ABSENCE) {
                    longAbsence = true;
                }
            }
        }
        builder.put(ContextKeys.MEMORY_RECENT_CATEGORIES, Set.copyOf(categories));
        builder.put(ContextKeys.MEMORY_HAS_LONG_ABSENCE, longAbsence);
        builder.reportCapability(ContextCapabilities.Status.READY, "");
    }
}
