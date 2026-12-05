package dev.otectus.mcaconversations.compat;

import java.util.Set;

/**
 * The world's effective Townstead Switchboard as Conversations last read it (plan "Respect the
 * effective Switchboard").
 *
 * <p>Three states, kept apart on purpose: {@link Source#NONE} — no settings API to ask (Townstead
 * absent, or a legacy 0.7.x build, which has no Switchboard), where every system reads as on and
 * Conversations behaves exactly as before; {@link Source#FAILED} — the API exists but the read did
 * not succeed, which also reads as on but is reported; and {@link Source#KNOWN}.
 *
 * @param systems          every system id Townstead says a world can switch off
 * @param disabled         the subset switched off in this world
 * @param npcConversations Townstead's {@code conversations.enabled} individual setting
 * @param gameTime         when this was read, for the status command
 */
public record TownsteadSettingsView(Source source, Set<String> systems, Set<String> disabled,
                                    boolean npcConversations, long gameTime) {

    public enum Source { NONE, FAILED, KNOWN }

    public static final TownsteadSettingsView NONE =
            new TownsteadSettingsView(Source.NONE, Set.of(), Set.of(), true, 0L);

    public static TownsteadSettingsView failed(long gameTime) {
        return new TownsteadSettingsView(Source.FAILED, Set.of(), Set.of(), true, gameTime);
    }

    public TownsteadSettingsView {
        systems = systems == null ? Set.of() : Set.copyOf(systems);
        disabled = disabled == null ? Set.of() : Set.copyOf(disabled);
    }

    /** True when the world published this system id, so its switch means something. */
    public boolean knows(String system) {
        return source == Source.KNOWN && systems.contains(system);
    }

    /**
     * Whether a system runs here. On whenever the answer cannot be known — no Switchboard, a failed
     * read, or an id the world did not publish — because that is how Townstead itself reads them and
     * how Conversations behaved before 1.8.2.
     */
    public boolean systemEnabled(String system) {
        return !knows(system) || !disabled.contains(system);
    }
}
