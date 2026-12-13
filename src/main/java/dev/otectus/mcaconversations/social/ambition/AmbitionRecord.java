package dev.otectus.mcaconversations.social.ambition;

import net.minecraft.nbt.CompoundTag;

import java.util.Optional;

/**
 * Separates narrative aspirations ({@link Stage#ASPIRING}, {@link Stage#PURSUING}) from
 * {@link Stage#WORLD_CONFIRMED_REALIZED}, which requires verified evidence from an authoritative system.
 */
public record AmbitionRecord(
        AmbitionKind kind,
        Stage stage,
        long startedDay,
        long updatedDay,
        Optional<String> confirmedEvidenceKey) {

    public enum Stage {
        ASPIRING,
        PURSUING,
        WORLD_CONFIRMED_REALIZED
    }

    public AmbitionRecord {
        confirmedEvidenceKey = confirmedEvidenceKey == null ? Optional.empty() : confirmedEvidenceKey;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putString("kind", kind.key());
        tag.putString("stage", stage.name());
        tag.putLong("started", startedDay);
        tag.putLong("updated", updatedDay);
        confirmedEvidenceKey.ifPresent(ev -> tag.putString("evidence", ev));
        return tag;
    }

    public static AmbitionRecord load(CompoundTag tag) {
        if (tag == null) {
            return null;
        }
        Optional<AmbitionKind> kind = AmbitionKind.byKey(tag.getString("kind"));
        if (kind.isEmpty()) {
            return null;
        }
        Stage stage;
        try {
            stage = Stage.valueOf(tag.getString("stage"));
        } catch (IllegalArgumentException ignored) {
            stage = Stage.ASPIRING;
        }
        Optional<String> ev = tag.contains("evidence") ? Optional.of(tag.getString("evidence")) : Optional.empty();
        if (stage == Stage.WORLD_CONFIRMED_REALIZED && ev.filter(s -> !s.isBlank()).isEmpty()) {
            // Never allow deserialization to invent an unverified realization claim
            stage = Stage.PURSUING;
        }
        return new AmbitionRecord(kind.get(), stage, tag.getLong("started"), tag.getLong("updated"), ev);
    }
}
