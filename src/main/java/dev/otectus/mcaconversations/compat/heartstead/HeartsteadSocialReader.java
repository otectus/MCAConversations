package dev.otectus.mcaconversations.compat.heartstead;

import dev.otectus.mcaconversations.compat.HeartsteadCapability;
import dev.otectus.mcaconversations.compat.HeartsteadSocialView;
import dev.otectus.mcaconversations.compat.McaCompat;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Modular reader for Heartstead interpersonal social bonds, crushes, rivalries,
 * villager-side memories, active item requests, and nearby gossip.
 */
final class HeartsteadSocialReader {

    private HeartsteadSocialReader() {
    }

    static HeartsteadSocialView readSocial(Entity villager) {
        if (!(villager != null && villager.level() instanceof ServerLevel level) || !McaCompat.isMcaVillager(villager)) {
            return HeartsteadSocialView.EMPTY;
        }
        boolean canMem = HeartsteadHandles.has(HeartsteadCapability.READ_MEMORIES);
        boolean canRel = HeartsteadHandles.has(HeartsteadCapability.READ_RELATIONSHIPS);
        if (!canMem && !canRel) {
            return HeartsteadSocialView.EMPTY;
        }
        try {
            Object social = HeartsteadHandles.H_LIFE_SOCIAL.invoke(level);
            if (social == null) {
                return HeartsteadSocialView.EMPTY;
            }

            String reqItem = "";
            String reqName = "";
            boolean reqActive = false;
            long reqUntil = 0L;
            boolean flowersForCrush = false;
            List<String> memories = new ArrayList<>();

            if (canMem) {
                Object mind = HeartsteadHandles.H_SOCIAL_PEEK_MIND.invoke(social, villager.getUUID());
                if (mind != null) {
                    reqItem = asString(HeartsteadHandles.H_MIND_REQUEST.invoke(mind));
                    reqUntil = (long) HeartsteadHandles.H_MIND_REQUEST_UNTIL.invoke(mind);
                    reqActive = !reqItem.isEmpty() && level.getGameTime() < reqUntil;
                    if (reqActive) {
                        reqName = resolveItemName(reqItem);
                    }
                    flowersForCrush = (boolean) HeartsteadHandles.H_MIND_FLOWERS.invoke(mind);
                    if (HeartsteadHandles.H_MIND_MEMORIES.invoke(mind) instanceof Iterable<?> it) {
                        for (Object entry : it) {
                            if (entry instanceof String s && !s.isBlank()) {
                                String decoded = HeartsteadHandles.decode(s);
                                if (!decoded.isBlank()) {
                                    memories.add(decoded);
                                }
                            }
                        }
                    }
                }
            }

            List<HeartsteadSocialView.NpcTie> ties = new ArrayList<>();
            boolean hasPartner = false;
            boolean hasCrush = false;
            boolean hasRival = false;
            String bestFriendName = "";
            float bestFriendScore = Float.NEGATIVE_INFINITY;
            String rivalName = "";
            float worstRivalScore = Float.POSITIVE_INFINITY;
            String crushName = "";
            String partnerName = "";
            int totalFights = 0;

            if (canRel) {
                AABB box = villager.getBoundingBox().inflate(64.0D, 16.0D, 64.0D);
                List<Entity> neighbors = level.getEntities(villager, box,
                        e -> e != villager && e.isAlive() && McaCompat.isMcaVillager(e));
                neighbors.sort(Comparator.comparingDouble(e -> e.distanceToSqr(villager)));
                int limit = Math.min(24, neighbors.size());

                for (int i = 0; i < limit; i++) {
                    Entity other = neighbors.get(i);
                    Object bond = HeartsteadHandles.H_SOCIAL_PEEK_BOND.invoke(social, villager.getUUID(), other.getUUID());
                    Object relObj = HeartsteadHandles.H_RELATIONS_CLASSIFY.invoke(villager, other, bond);
                    String relId = relObj instanceof Enum<?> e ? e.name().toLowerCase(Locale.ROOT) : "conocidos";
                    String relLabel = relObj == null ? "" : asString(HeartsteadHandles.H_REL_LABEL.invoke(relObj));
                    int color = relObj == null ? 0xFFFFFF : (int) HeartsteadHandles.H_REL_COLOR.invoke(relObj);
                    boolean romantic = relObj != null && (boolean) HeartsteadHandles.H_REL_ROMANTIC.invoke(relObj);
                    boolean friendly = relObj != null && (boolean) HeartsteadHandles.H_REL_FRIENDLY.invoke(relObj);
                    boolean hostile = relObj != null && (boolean) HeartsteadHandles.H_REL_HOSTILE.invoke(relObj);

                    float aff = bond == null ? 0.0F : (float) HeartsteadHandles.H_BOND_AFFINITY.invoke(bond);
                    float fam = bond == null ? 0.0F : (float) HeartsteadHandles.H_BOND_FAMILIARITY.invoke(bond);
                    int fights = bond == null ? 0 : (int) HeartsteadHandles.H_BOND_FIGHTS.invoke(bond);
                    long lastFight = bond == null ? -1L : (long) HeartsteadHandles.H_BOND_LAST_FIGHT.invoke(bond);
                    boolean crush = "enamorado".equals(relId) || (bond != null
                            && (boolean) HeartsteadHandles.H_RELATIONS_CRUSH_ON.invoke(bond, villager.getUUID(), other.getUUID()));
                    boolean isPartner = romantic && !"enamorado".equals(relId);

                    if (bond == null && !romantic && !"familia".equals(relId)) {
                        continue;
                    }
                    totalFights += fights;
                    String otherName = other.getName().getString();
                    ties.add(new HeartsteadSocialView.NpcTie(
                            other.getUUID(), otherName, relId, relLabel,
                            aff, fam, color, fights, lastFight, romantic, friendly, hostile));

                    if (isPartner && partnerName.isEmpty()) {
                        hasPartner = true;
                        partnerName = otherName;
                    }
                    if (crush && crushName.isEmpty()) {
                        hasCrush = true;
                        crushName = otherName;
                    }
                    if (!romantic && (friendly || aff >= 15.0F) && aff > bestFriendScore) {
                        bestFriendScore = aff;
                        bestFriendName = otherName;
                    }
                    if (hostile || aff <= -15.0F) {
                        hasRival = true;
                        if (aff < worstRivalScore) {
                            worstRivalScore = aff;
                            rivalName = otherName;
                        }
                    }
                }
                ties.sort((a, b) -> Float.compare(Math.abs(b.affinity()), Math.abs(a.affinity())));
                if (ties.size() > 8) {
                    ties = new ArrayList<>(ties.subList(0, 8));
                }
            }

            return new HeartsteadSocialView(
                    reqItem, reqName, reqActive, reqUntil, flowersForCrush,
                    memories, ties, hasPartner, hasCrush, hasRival,
                    bestFriendName, rivalName, crushName, partnerName, totalFights, true);
        } catch (Throwable t) {
            HeartsteadHandles.reportOnce("social", t);
            return HeartsteadSocialView.EMPTY;
        }
    }

    static List<String> readVillageGossip(ServerLevel level, double x, double y, double z, double radius, int limit) {
        if (!HeartsteadHandles.has(HeartsteadCapability.READ_RELATIONSHIPS) || level == null) {
            return List.of();
        }
        try {
            Object raw = HeartsteadHandles.H_API_GOSSIP.invoke(level, x, y, z, radius, limit);
            if (!(raw instanceof List<?> list)) {
                return List.of();
            }
            List<String> out = new ArrayList<>(list.size());
            for (Object entry : list) {
                if (!(entry instanceof String line) || line.isBlank()) {
                    continue;
                }
                String[] parts = line.split("\\|", 4);
                if (parts.length >= 2) {
                    String decoded = HeartsteadHandles.decode(parts[1]);
                    if (!decoded.isBlank()) {
                        out.add(decoded);
                    }
                } else {
                    String decoded = HeartsteadHandles.decode(line);
                    if (!decoded.isBlank()) {
                        out.add(decoded);
                    }
                }
            }
            return out;
        } catch (Throwable t) {
            HeartsteadHandles.reportOnce("gossip", t);
            return List.of();
        }
    }

    private static String resolveItemName(String id) {
        if (id == null || id.isBlank()) {
            return "";
        }
        try {
            ResourceLocation rl = ResourceLocation.tryParse(id);
            Item item = rl == null ? Items.AIR : BuiltInRegistries.ITEM.get(rl);
            if (item != Items.AIR) {
                return item.getDescription().getString();
            }
        } catch (Throwable ignored) {
        }
        return id.contains(":") ? id.substring(id.indexOf(':') + 1).replace('_', ' ') : id;
    }

    private static String asString(Object o) {
        return o instanceof String s ? s : "";
    }
}
