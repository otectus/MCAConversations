package dev.otectus.mcaconversations.social.ambition;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Separates narrative aspirations ({@link Stage#ASPIRING}, {@link Stage#PURSUING}) from
 * {@link Stage#WORLD_CONFIRMED_REALIZED}, tracking practical obstacles, autonomous steps, and
 * active commitments for commitment-conflict refusal (Runecraft Ch. 06).
 */
public record AmbitionRecord(
        AmbitionKind kind,
        Stage stage,
        long startedDay,
        long updatedDay,
        Optional<String> confirmedEvidenceKey,
        Optional<String> practicalObstacle,
        Optional<String> autonomousStep,
        Optional<String> playerContactTopic,
        List<String> activeCommitments) {

    public enum Stage {
        ASPIRING,
        PURSUING,
        WORLD_CONFIRMED_REALIZED
    }

    public AmbitionRecord {
        confirmedEvidenceKey = confirmedEvidenceKey == null ? Optional.empty() : confirmedEvidenceKey;
        practicalObstacle = practicalObstacle == null ? Optional.empty() : practicalObstacle;
        autonomousStep = autonomousStep == null ? Optional.empty() : autonomousStep;
        playerContactTopic = playerContactTopic == null ? Optional.empty() : playerContactTopic;
        activeCommitments = activeCommitments == null ? List.of() : List.copyOf(activeCommitments);
    }

    /** Backwards-compatible 5-argument constructor. */
    public AmbitionRecord(
            AmbitionKind kind,
            Stage stage,
            long startedDay,
            long updatedDay,
            Optional<String> confirmedEvidenceKey) {
        this(kind, stage, startedDay, updatedDay, confirmedEvidenceKey,
                Optional.empty(), Optional.empty(), Optional.empty(), List.of());
    }

    public AmbitionRecord withProgress(
            Stage nextStage,
            String obstacle,
            String step,
            String contactTopic,
            long day) {
        return new AmbitionRecord(
                kind,
                nextStage == null ? stage : nextStage,
                startedDay,
                Math.max(updatedDay, day),
                confirmedEvidenceKey,
                obstacle == null ? practicalObstacle : Optional.of(obstacle),
                step == null ? autonomousStep : Optional.of(step),
                contactTopic == null ? playerContactTopic : Optional.of(contactTopic),
                activeCommitments);
    }

    public AmbitionRecord withCommitment(String commitmentKey, long day) {
        if (commitmentKey == null || commitmentKey.isBlank() || activeCommitments.contains(commitmentKey.trim())) {
            return this;
        }
        List<String> next = new ArrayList<>(activeCommitments);
        next.add(commitmentKey.trim());
        return new AmbitionRecord(
                kind, stage, startedDay, Math.max(updatedDay, day), confirmedEvidenceKey,
                practicalObstacle, autonomousStep, playerContactTopic, next);
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putString("kind", kind.key());
        tag.putString("stage", stage.name());
        tag.putLong("started", startedDay);
        tag.putLong("updated", updatedDay);
        confirmedEvidenceKey.ifPresent(ev -> tag.putString("evidence", ev));
        practicalObstacle.ifPresent(ob -> tag.putString("obstacle", ob));
        autonomousStep.ifPresent(st -> tag.putString("autonomous_step", st));
        playerContactTopic.ifPresent(ct -> tag.putString("contact_topic", ct));
        if (!activeCommitments.isEmpty()) {
            ListTag commits = new ListTag();
            for (String c : activeCommitments) {
                commits.add(StringTag.valueOf(c));
            }
            tag.put("commitments", commits);
        }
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
        Optional<String> obstacle = tag.contains("obstacle", Tag.TAG_STRING)
                ? Optional.of(tag.getString("obstacle")) : Optional.empty();
        Optional<String> step = tag.contains("autonomous_step", Tag.TAG_STRING)
                ? Optional.of(tag.getString("autonomous_step")) : Optional.empty();
        Optional<String> topic = tag.contains("contact_topic", Tag.TAG_STRING)
                ? Optional.of(tag.getString("contact_topic")) : Optional.empty();
        List<String> commits = new ArrayList<>();
        if (tag.contains("commitments", Tag.TAG_LIST)) {
            ListTag list = tag.getList("commitments", Tag.TAG_STRING);
            for (int i = 0; i < list.size(); i++) {
                String val = list.getString(i);
                if (!val.isBlank()) {
                    commits.add(val);
                }
            }
        }
        return new AmbitionRecord(
                kind.get(), stage, tag.getLong("started"), tag.getLong("updated"),
                ev, obstacle, step, topic, commits);
    }
}
