package dev.otectus.mcaconversations.api.v1.model;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.Objects;

/**
 * Non-intrusive contextual banner notification surfaced inside the CINEMATIC GUI.
 */
public record CinematicNotificationSpec(
        ResourceLocation id,
        Component text,
        ResourceLocation iconTexture,
        int accentColor,
        int durationTicks) {

    public CinematicNotificationSpec {
        Objects.requireNonNull(id, "id");
        text = text == null ? Component.empty() : text;
        durationTicks = Math.max(20, durationTicks);
    }
}
