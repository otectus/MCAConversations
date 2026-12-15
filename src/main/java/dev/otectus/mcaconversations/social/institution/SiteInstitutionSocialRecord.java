package dev.otectus.mcaconversations.social.institution;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;

/**
 * Decoupled institutional state for a persistent site (e.g., {@code cinderbank:lantern_inn}) so
 * leases, signature menus, consenting contracts, and handover books transfer cleanly without
 * copying or erasing a retired proprietor's private {@code RelationshipRecord} or memories
 * (Runecraft Ch. 06 &amp; Ch. 13: II-04, IV-03).
 */
public record SiteInstitutionSocialRecord(
        String siteId,
        Optional<String> settlementId,
        String buildingRole,
        Optional<UUID> activeProprietorUuid,
        Optional<UUID> deputyUuid,
        List<UUID> formerProprietors,
        String signatureMenuVariant,
        Set<UUID> recordedRegulars,
        Map<String, String> handoverNotes,
        Set<String> consentingContractIds,
        int schemaVersion) {

    public static final int SCHEMA_VERSION = 200;

    public SiteInstitutionSocialRecord {
        siteId = siteId == null ? "" : siteId.trim();
        settlementId = settlementId == null ? Optional.empty() : settlementId;
        buildingRole = buildingRole == null ? "" : buildingRole.trim();
        activeProprietorUuid = activeProprietorUuid == null ? Optional.empty() : activeProprietorUuid;
        deputyUuid = deputyUuid == null ? Optional.empty() : deputyUuid;
        formerProprietors = formerProprietors == null ? List.of() : List.copyOf(formerProprietors);
        signatureMenuVariant = signatureMenuVariant == null ? "standard_fare" : signatureMenuVariant.trim();
        recordedRegulars = recordedRegulars == null ? Set.of() : Set.copyOf(recordedRegulars);
        handoverNotes = handoverNotes == null ? Map.of() : Map.copyOf(handoverNotes);
        consentingContractIds = consentingContractIds == null ? Set.of() : Set.copyOf(consentingContractIds);
        schemaVersion = schemaVersion <= 0 ? SCHEMA_VERSION : schemaVersion;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("v", schemaVersion);
        tag.putString("site_id", siteId);
        settlementId.ifPresent(s -> tag.putString("settlement", s));
        tag.putString("role", buildingRole);
        activeProprietorUuid.ifPresent(u -> tag.putUUID("proprietor", u));
        deputyUuid.ifPresent(u -> tag.putUUID("deputy", u));

        ListTag formers = new ListTag();
        for (UUID u : formerProprietors) {
            formers.add(StringTag.valueOf(u.toString()));
        }
        tag.put("former_proprietors", formers);

        tag.putString("menu", signatureMenuVariant);

        ListTag regulars = new ListTag();
        TreeSet<String> sortedReg = new TreeSet<>();
        recordedRegulars.forEach(u -> sortedReg.add(u.toString()));
        sortedReg.forEach(s -> regulars.add(StringTag.valueOf(s)));
        tag.put("regulars", regulars);

        CompoundTag notes = new CompoundTag();
        for (Map.Entry<String, String> e : new TreeMap<>(handoverNotes).entrySet()) {
            notes.putString(e.getKey(), e.getValue());
        }
        tag.put("handover_notes", notes);

        ListTag contracts = new ListTag();
        for (String c : new TreeSet<>(consentingContractIds)) {
            contracts.add(StringTag.valueOf(c));
        }
        tag.put("contracts", contracts);
        return tag;
    }

    public static SiteInstitutionSocialRecord load(CompoundTag tag) {
        if (tag == null || tag.getString("site_id").isBlank()) {
            return null;
        }
        List<UUID> formers = new ArrayList<>();
        if (tag.contains("former_proprietors", Tag.TAG_LIST)) {
            ListTag list = tag.getList("former_proprietors", Tag.TAG_STRING);
            for (int i = 0; i < list.size(); i++) {
                try {
                    formers.add(UUID.fromString(list.getString(i)));
                } catch (IllegalArgumentException ignored) {
                }
            }
        }
        Set<UUID> regulars = new LinkedHashSet<>();
        if (tag.contains("regulars", Tag.TAG_LIST)) {
            ListTag list = tag.getList("regulars", Tag.TAG_STRING);
            for (int i = 0; i < list.size(); i++) {
                try {
                    regulars.add(UUID.fromString(list.getString(i)));
                } catch (IllegalArgumentException ignored) {
                }
            }
        }
        Map<String, String> notes = new LinkedHashMap<>();
        if (tag.contains("handover_notes", Tag.TAG_COMPOUND)) {
            CompoundTag nTag = tag.getCompound("handover_notes");
            for (String k : nTag.getAllKeys()) {
                notes.put(k, nTag.getString(k));
            }
        }
        Set<String> contracts = new LinkedHashSet<>();
        if (tag.contains("contracts", Tag.TAG_LIST)) {
            ListTag list = tag.getList("contracts", Tag.TAG_STRING);
            for (int i = 0; i < list.size(); i++) {
                String c = list.getString(i);
                if (!c.isBlank()) {
                    contracts.add(c);
                }
            }
        }
        return new SiteInstitutionSocialRecord(
                tag.getString("site_id"),
                tag.contains("settlement", Tag.TAG_STRING) ? Optional.of(tag.getString("settlement")) : Optional.empty(),
                tag.getString("role"),
                tag.hasUUID("proprietor") ? Optional.of(tag.getUUID("proprietor")) : Optional.empty(),
                tag.hasUUID("deputy") ? Optional.of(tag.getUUID("deputy")) : Optional.empty(),
                formers,
                tag.getString("menu"),
                regulars,
                notes,
                contracts,
                tag.contains("v", Tag.TAG_INT) ? tag.getInt("v") : SCHEMA_VERSION);
    }
}
