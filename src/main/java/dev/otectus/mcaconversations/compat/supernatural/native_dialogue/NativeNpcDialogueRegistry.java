package dev.otectus.mcaconversations.compat.supernatural.native_dialogue;

import dev.otectus.mcaconversations.conversation.ContentOperation;
import java.util.Map;
import java.util.Optional;

/** Native and social dialogue share one transactional publication boundary. */
public final class NativeNpcDialogueRegistry {
    private NativeNpcDialogueRegistry() {}

    public static Optional<NativeNpcDialoguePack> get(String npcType) {
        return npcType == null ? Optional.empty() : Optional.ofNullable(all().get(npcType));
    }

    public static Map<String, NativeNpcDialoguePack> all() {
        return ContentOperation.bundle().nativeDialogues();
    }
}
