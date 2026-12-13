package dev.otectus.mcaconversations.api.v1.model;

import java.util.Map;

/**
 * Immutable 15-dimension personality profile view exposed through API v1.
 */
public record PersonalityVectorView(Map<String, Float> dimensions) {
    public PersonalityVectorView {
        dimensions = dimensions == null ? Map.of() : Map.copyOf(dimensions);
    }

    /** Returns the scalar in {@code [-1.0, 1.0]} for {@code dimensionKey}, or {@code 0.0F} when unset. */
    public float dimension(String dimensionKey) {
        if (dimensionKey == null) {
            return 0.0F;
        }
        return dimensions.getOrDefault(dimensionKey, 0.0F);
    }
}
