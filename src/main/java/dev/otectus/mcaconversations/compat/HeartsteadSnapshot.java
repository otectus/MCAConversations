package dev.otectus.mcaconversations.compat;

import java.util.UUID;

/**
 * Aggregated immutable Heartstead snapshot for a single villager (and optionally a viewing player).
 */
public record HeartsteadSnapshot(
        UUID villagerUuid,
        String villagerName,
        HeartsteadNeedsView needs,
        HeartsteadScheduleView schedule,
        HeartsteadIdentityView identity,
        HeartsteadSocialView social,
        HeartsteadBusinessView business,
        HeartsteadPetZooView petZoo,
        HeartsteadSettlementView settlement,
        HeartsteadQuestView quest,
        HeartsteadRpgView rpg,
        boolean known) {

    public static final HeartsteadSnapshot EMPTY = new HeartsteadSnapshot(
            new UUID(0L, 0L),
            "",
            HeartsteadNeedsView.EMPTY,
            HeartsteadScheduleView.EMPTY,
            HeartsteadIdentityView.EMPTY,
            HeartsteadSocialView.EMPTY,
            HeartsteadBusinessView.EMPTY,
            HeartsteadPetZooView.EMPTY,
            HeartsteadSettlementView.EMPTY,
            HeartsteadQuestView.EMPTY,
            HeartsteadRpgView.EMPTY,
            false);

    public HeartsteadSnapshot {
        villagerUuid = villagerUuid == null ? new UUID(0L, 0L) : villagerUuid;
        villagerName = villagerName == null ? "" : villagerName;
        needs = needs == null ? HeartsteadNeedsView.EMPTY : needs;
        schedule = schedule == null ? HeartsteadScheduleView.EMPTY : schedule;
        identity = identity == null ? HeartsteadIdentityView.EMPTY : identity;
        social = social == null ? HeartsteadSocialView.EMPTY : social;
        business = business == null ? HeartsteadBusinessView.EMPTY : business;
        petZoo = petZoo == null ? HeartsteadPetZooView.EMPTY : petZoo;
        settlement = settlement == null ? HeartsteadSettlementView.EMPTY : settlement;
        quest = quest == null ? HeartsteadQuestView.EMPTY : quest;
        rpg = rpg == null ? HeartsteadRpgView.EMPTY : rpg;
    }
}
