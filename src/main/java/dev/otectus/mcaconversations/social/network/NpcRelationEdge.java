package dev.otectus.mcaconversations.social.network;

import dev.otectus.mcaconversations.api.v1.model.NpcBondBaseline;
import dev.otectus.mcaconversations.api.v1.model.NpcRelationView;
import dev.otectus.mcaconversations.api.v1.model.SubjectStanceConflict;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/**
 * Sparse NPC-to-NPC relationship edge storing normalized endpoints {@code villagerA <= villagerB},
 * baseline affection ({@link NpcBondBaseline}), {@code epistemicTrust}, and up to 4 bounded
 * {@link SubjectStanceConflict} overlays.
 */
public final class NpcRelationEdge {

    public static final int SCHEMA_VERSION = 200;
    public static final int MAX_SUBJECT_CONFLICTS = 4;

    private final UUID villagerA;
    private final UUID villagerB;
    private final Set<String> roles = new LinkedHashSet<>();
    private float familiarity;
    private float trust;
    private float respect;
    private float rivalry;
    private float gratitude;
    private long lastUpdatedDay;
    private boolean dormant;
    private int schemaVersion = SCHEMA_VERSION;
    private NpcBondBaseline baselineTone = NpcBondBaseline.POLITE_NEUTRAL;
    private int epistemicTrust;
    private final List<SubjectStanceConflict> subjectConflicts = new ArrayList<>();

    public NpcRelationEdge(UUID first, UUID second, long day) {
        if (first.compareTo(second) <= 0) {
            this.villagerA = first;
            this.villagerB = second;
        } else {
            this.villagerA = second;
            this.villagerB = first;
        }
        this.lastUpdatedDay = day;
    }

    public UUID villagerA() {
        return villagerA;
    }

    public UUID villagerB() {
        return villagerB;
    }

    public UUID other(UUID self) {
        return villagerA.equals(self) ? villagerB : villagerA;
    }

    public Set<String> roles() {
        return Collections.unmodifiableSet(roles);
    }

    public void addRole(String role) {
        if (role != null && !role.isBlank()) {
            roles.add(role.trim().toLowerCase(Locale.ROOT));
            if (baselineTone == NpcBondBaseline.POLITE_NEUTRAL) {
                baselineTone = deriveBaselineTone(this);
            }
        }
    }

    public float familiarity() {
        return familiarity;
    }

    public float trust() {
        return trust;
    }

    public float respect() {
        return respect;
    }

    public float rivalry() {
        return rivalry;
    }

    public float gratitude() {
        return gratitude;
    }

    public long lastUpdatedDay() {
        return lastUpdatedDay;
    }

    public boolean dormant() {
        return dormant;
    }

    public void setDormant(boolean dormant) {
        this.dormant = dormant;
    }

    public int schemaVersion() {
        return schemaVersion;
    }

    public NpcBondBaseline baselineTone() {
        return baselineTone;
    }

    public void setBaselineTone(NpcBondBaseline baselineTone) {
        if (baselineTone != null) {
            this.baselineTone = baselineTone;
        }
    }

    public int epistemicTrust() {
        return epistemicTrust;
    }

    public void setEpistemicTrust(int epistemicTrust) {
        this.epistemicTrust = Math.max(-100, Math.min(100, epistemicTrust));
    }

    public List<SubjectStanceConflict> subjectConflicts() {
        return List.copyOf(subjectConflicts);
    }

    public Optional<SubjectStanceConflict> activeConflictFor(ResourceLocation subjectTag) {
        if (subjectTag == null) {
            return Optional.empty();
        }
        for (SubjectStanceConflict conflict : subjectConflicts) {
            if (subjectTag.equals(conflict.subjectTag()) && !conflict.settledByCompromise()) {
                return Optional.of(conflict);
            }
        }
        return Optional.empty();
    }

    public void addOrUpdateConflict(SubjectStanceConflict conflict) {
        if (conflict == null || conflict.subjectTag() == null) {
            return;
        }
        for (int i = 0; i < subjectConflicts.size(); i++) {
            if (conflict.subjectTag().equals(subjectConflicts.get(i).subjectTag())) {
                subjectConflicts.set(i, conflict);
                return;
            }
        }
        if (subjectConflicts.size() >= MAX_SUBJECT_CONFLICTS) {
            int removeIdx = 0;
            for (int i = 0; i < subjectConflicts.size(); i++) {
                if (subjectConflicts.get(i).settledByCompromise()) {
                    removeIdx = i;
                    break;
                }
            }
            subjectConflicts.remove(removeIdx);
        }
        subjectConflicts.add(conflict);
    }

    public boolean settleConflict(ResourceLocation subjectTag, long day) {
        if (subjectTag == null) {
            return false;
        }
        for (int i = 0; i < subjectConflicts.size(); i++) {
            SubjectStanceConflict cur = subjectConflicts.get(i);
            if (subjectTag.equals(cur.subjectTag()) && !cur.settledByCompromise()) {
                subjectConflicts.set(i, new SubjectStanceConflict(
                        cur.subjectTag(), cur.stanceA(), cur.stanceB(),
                        Math.max(0, cur.frictionIntensity() / 4),
                        Math.max(cur.lastDiscussedDay(), day),
                        true));
                return true;
            }
        }
        return false;
    }

    public boolean softenConflict(ResourceLocation subjectTag, int deltaReduction, long day) {
        if (subjectTag == null) {
            return false;
        }
        for (int i = 0; i < subjectConflicts.size(); i++) {
            SubjectStanceConflict cur = subjectConflicts.get(i);
            if (subjectTag.equals(cur.subjectTag()) && !cur.settledByCompromise()) {
                int nextFriction = Math.max(0, cur.frictionIntensity() - Math.max(1, deltaReduction));
                subjectConflicts.set(i, new SubjectStanceConflict(
                        cur.subjectTag(), cur.stanceA(), cur.stanceB(),
                        nextFriction, Math.max(cur.lastDiscussedDay(), day), false));
                return true;
            }
        }
        return false;
    }

    /**
     * Resolves conversational tone for a topic subject tag. Checks active subject disagreements first
     * so one civic dispute never erodes an underlying {@link NpcBondBaseline#WARM_FRIEND} bond.
     */
    public String resolveToneForSubject(Optional<ResourceLocation> subjectTag) {
        if (subjectTag != null && subjectTag.isPresent()) {
            Optional<SubjectStanceConflict> conflict = activeConflictFor(subjectTag.get());
            if (conflict.isPresent() && conflict.get().frictionIntensity() > 0) {
                return "subject_debate:" + subjectTag.get().getPath();
            }
        }
        if (baselineTone == NpcBondBaseline.TENSE_RIVAL || rivalry >= 0.45F || roles.contains("rival")) {
            return "tense_rival";
        }
        if (baselineTone == NpcBondBaseline.FAMILIAL_LOVE) {
            return "familial_love";
        }
        if (baselineTone == NpcBondBaseline.WARM_FRIEND || (familiarity >= 0.55F && trust >= 0.35F)) {
            return "warm_friend";
        }
        if (baselineTone == NpcBondBaseline.COLLEGIAL || roles.contains("colleague")) {
            return "collegial";
        }
        return "polite_neutral";
    }

    public void bump(String role, float famDelta, float trustDelta, float respectDelta,
                     float rivalryDelta, float gratDelta, long day) {
        addRole(role);
        this.familiarity = clamp01(this.familiarity + famDelta);
        this.trust = clamp11(this.trust + trustDelta);
        this.respect = clamp11(this.respect + respectDelta);
        this.rivalry = clamp01(this.rivalry + rivalryDelta);
        this.gratitude = clamp01(this.gratitude + gratDelta);
        this.lastUpdatedDay = Math.max(this.lastUpdatedDay, day);
        this.dormant = false;
        this.baselineTone = deriveBaselineTone(this);
    }

    /** Importance metric used for bounded eviction when a villager hits hard degree cap 24. */
    public float significanceScore() {
        return familiarity + Math.abs(trust) + Math.abs(respect) + rivalry + gratitude
                + (roles.contains("friend") || roles.contains("mentor") ? 0.5F : 0.0F)
                + (baselineTone == NpcBondBaseline.FAMILIAL_LOVE ? 0.6F : 0.0F)
                - (dormant ? 0.6F : 0.0F);
    }

    public NpcRelationView toApiView() {
        return new NpcRelationView(
                villagerA, villagerB, roles, familiarity, trust, respect,
                rivalry, gratitude, lastUpdatedDay, dormant,
                baselineTone, epistemicTrust, subjectConflicts);
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("v", SCHEMA_VERSION);
        tag.putUUID("a", villagerA);
        tag.putUUID("b", villagerB);
        ListTag roleList = new ListTag();
        for (String role : new TreeSet<>(roles)) {
            roleList.add(StringTag.valueOf(role));
        }
        tag.put("roles", roleList);
        tag.putFloat("fam", familiarity);
        tag.putFloat("trust", trust);
        tag.putFloat("resp", respect);
        tag.putFloat("riv", rivalry);
        tag.putFloat("grat", gratitude);
        tag.putLong("day", lastUpdatedDay);
        tag.putBoolean("dormant", dormant);
        tag.putString("baseline_tone", baselineTone.name());
        tag.putInt("epistemic_trust", epistemicTrust);
        ListTag conflicts = new ListTag();
        for (SubjectStanceConflict sc : subjectConflicts) {
            CompoundTag cTag = new CompoundTag();
            cTag.putString("subject", sc.subjectTag().toString());
            cTag.putString("stance_a", sc.stanceA());
            cTag.putString("stance_b", sc.stanceB());
            cTag.putInt("friction", sc.frictionIntensity());
            cTag.putLong("day", sc.lastDiscussedDay());
            cTag.putBoolean("settled", sc.settledByCompromise());
            conflicts.add(cTag);
        }
        tag.put("subject_conflicts", conflicts);
        return tag;
    }

    public static NpcRelationEdge load(CompoundTag tag) {
        if (tag == null || !tag.hasUUID("a") || !tag.hasUUID("b")) {
            return null;
        }
        NpcRelationEdge edge = new NpcRelationEdge(tag.getUUID("a"), tag.getUUID("b"), tag.getLong("day"));
        edge.schemaVersion = tag.contains("v", Tag.TAG_INT) ? tag.getInt("v") : 1;
        if (tag.contains("roles", Tag.TAG_LIST)) {
            ListTag roleList = tag.getList("roles", Tag.TAG_STRING);
            for (int i = 0; i < roleList.size(); i++) {
                edge.roles.add(roleList.getString(i).trim().toLowerCase(Locale.ROOT));
            }
        }
        edge.familiarity = clamp01(tag.getFloat("fam"));
        edge.trust = clamp11(tag.getFloat("trust"));
        edge.respect = clamp11(tag.getFloat("resp"));
        edge.rivalry = clamp01(tag.getFloat("riv"));
        edge.gratitude = clamp01(tag.getFloat("grat"));
        edge.dormant = tag.getBoolean("dormant");
        if (tag.contains("baseline_tone", Tag.TAG_STRING)) {
            edge.baselineTone = NpcBondBaseline.fromKey(tag.getString("baseline_tone"));
        } else {
            // Lossless promotion of flat 1.8/2.0 edges
            edge.baselineTone = deriveBaselineTone(edge);
        }
        edge.epistemicTrust = tag.contains("epistemic_trust", Tag.TAG_INT)
                ? Math.max(-100, Math.min(100, tag.getInt("epistemic_trust")))
                : 0;
        if (tag.contains("subject_conflicts", Tag.TAG_LIST)) {
            ListTag list = tag.getList("subject_conflicts", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size() && edge.subjectConflicts.size() < MAX_SUBJECT_CONFLICTS; i++) {
                CompoundTag cTag = list.getCompound(i);
                ResourceLocation subj = ResourceLocation.tryParse(cTag.getString("subject"));
                if (subj != null) {
                    edge.subjectConflicts.add(new SubjectStanceConflict(
                            subj,
                            cTag.getString("stance_a"),
                            cTag.getString("stance_b"),
                            cTag.getInt("friction"),
                            cTag.getLong("day"),
                            cTag.getBoolean("settled")));
                }
            }
        }
        return edge;
    }

    public static NpcBondBaseline deriveBaselineTone(NpcRelationEdge edge) {
        if (edge.roles.contains("family") || edge.roles.contains("parent")
                || edge.roles.contains("child") || edge.roles.contains("sibling")) {
            return NpcBondBaseline.FAMILIAL_LOVE;
        }
        if (edge.rivalry >= 0.45F || edge.roles.contains("rival")) {
            return NpcBondBaseline.TENSE_RIVAL;
        }
        if (edge.familiarity >= 0.55F && edge.trust >= 0.35F || edge.roles.contains("friend")) {
            return NpcBondBaseline.WARM_FRIEND;
        }
        if (edge.roles.contains("colleague")) {
            return NpcBondBaseline.COLLEGIAL;
        }
        return NpcBondBaseline.POLITE_NEUTRAL;
    }

    private static float clamp01(float v) {
        return Math.max(0.0F, Math.min(1.0F, Float.isFinite(v) ? v : 0.0F));
    }

    private static float clamp11(float v) {
        return Math.max(-1.0F, Math.min(1.0F, Float.isFinite(v) ? v : 0.0F));
    }
}
