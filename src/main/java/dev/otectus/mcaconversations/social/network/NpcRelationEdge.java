package dev.otectus.mcaconversations.social.network;

import dev.otectus.mcaconversations.api.v1.model.NpcRelationView;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/**
 * Sparse NPC-to-NPC relationship edge storing normalized endpoints {@code villagerA <= villagerB}.
 */
public final class NpcRelationEdge {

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
    }

    /** Importance metric used for bounded eviction when a villager hits hard degree cap 24. */
    public float significanceScore() {
        return familiarity + Math.abs(trust) + Math.abs(respect) + rivalry + gratitude
                + (roles.contains("friend") || roles.contains("mentor") ? 0.5F : 0.0F)
                - (dormant ? 0.6F : 0.0F);
    }

    public NpcRelationView toApiView() {
        return new NpcRelationView(villagerA, villagerB, roles, familiarity, trust, respect,
                rivalry, gratitude, lastUpdatedDay, dormant);
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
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
        return tag;
    }

    public static NpcRelationEdge load(CompoundTag tag) {
        if (tag == null || !tag.hasUUID("a") || !tag.hasUUID("b")) {
            return null;
        }
        NpcRelationEdge edge = new NpcRelationEdge(tag.getUUID("a"), tag.getUUID("b"), tag.getLong("day"));
        if (tag.contains("roles", Tag.TAG_LIST)) {
            ListTag roleList = tag.getList("roles", Tag.TAG_STRING);
            for (int i = 0; i < roleList.size(); i++) {
                edge.addRole(roleList.getString(i));
            }
        }
        edge.familiarity = clamp01(tag.getFloat("fam"));
        edge.trust = clamp11(tag.getFloat("trust"));
        edge.respect = clamp11(tag.getFloat("resp"));
        edge.rivalry = clamp01(tag.getFloat("riv"));
        edge.gratitude = clamp01(tag.getFloat("grat"));
        edge.dormant = tag.getBoolean("dormant");
        return edge;
    }

    private static float clamp01(float v) {
        return Math.max(0.0F, Math.min(1.0F, Float.isFinite(v) ? v : 0.0F));
    }

    private static float clamp11(float v) {
        return Math.max(-1.0F, Math.min(1.0F, Float.isFinite(v) ? v : 0.0F));
    }
}
