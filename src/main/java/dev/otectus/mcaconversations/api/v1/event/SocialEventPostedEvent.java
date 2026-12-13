package dev.otectus.mcaconversations.api.v1.event;

import net.minecraft.server.MinecraftServer;
import net.neoforged.bus.api.Event;

/**
 * Posted on {@code NeoForge.EVENT_BUS} during budgeted server-tick event drains so optional
 * companion mods can subscribe without linking internal MCA: Conversations packages.
 */
public final class SocialEventPostedEvent extends Event {

    private final MinecraftServer server;
    private final SocialEventView socialEvent;

    public SocialEventPostedEvent(MinecraftServer server, SocialEventView socialEvent) {
        this.server = server;
        this.socialEvent = socialEvent;
    }

    public MinecraftServer server() {
        return server;
    }

    public SocialEventView socialEvent() {
        return socialEvent;
    }
}
