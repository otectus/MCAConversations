package dev.otectus.mcaconversations.context;

import dev.otectus.mcaconversations.compat.vampirism.VampirismCompat;
import dev.otectus.mcaconversations.compat.vampirism.VampirismSnapshot;
import dev.otectus.mcaconversations.compat.werewolves.WerewolvesCompat;
import dev.otectus.mcaconversations.compat.werewolves.WerewolvesSnapshot;

import java.util.List;

/**
 * Exposes optional Vampirism and Werewolves public context facts without static links or private
 * infection/disguise leakage.
 */
public final class SupernaturalContextSource implements ConversationContextSource {

    public static final String ID = "supernatural";

    private static final List<ContextKey<?>> DECLARES = List.of(
            ContextKeys.SUPERNATURAL_VAMPIRISM_LOADED,
            ContextKeys.SUPERNATURAL_WEREWOLVES_LOADED,
            ContextKeys.SUPERNATURAL_SPEAKER_FACTION,
            ContextKeys.SUPERNATURAL_SPEAKER_FORM,
            ContextKeys.SUPERNATURAL_SPEAKER_CAN_TALK,
            ContextKeys.SUPERNATURAL_VIEWER_PUBLIC_FACTION,
            ContextKeys.SUPERNATURAL_VIEWER_DISGUISED,
            ContextKeys.SUPERNATURAL_VILLAGE_FACTION,
            ContextKeys.SUPERNATURAL_VILLAGE_CONTESTED);

    @Override
    public String id() {
        return ID;
    }

    @Override
    public List<ContextKey<?>> declares() {
        return DECLARES;
    }

    @Override
    public boolean isAvailable(ContextRequest request) {
        return request.villager() != null
                && (VampirismCompat.isActive() || WerewolvesCompat.isActive());
    }

    @Override
    public boolean hasVolatileFields() {
        return true;
    }

    @Override
    public void contribute(ContextSnapshotBuilder builder, ContextRequest request) {
        if (!isAvailable(request)) {
            builder.allUnavailable(DECLARES);
            builder.reportCapability(ContextCapabilities.Status.ABSENT, "vampirism/werewolves absent or disabled");
            return;
        }
        VampirismSnapshot vamp = VampirismCompat.snapshot(request.villager(), request.player());
        WerewolvesSnapshot were = WerewolvesCompat.snapshot(request.villager(), request.player());

        if (request.volatileOnly()) {
            writeVolatile(builder, vamp, were);
            builder.reportCapability(ContextCapabilities.Status.READY, "");
            return;
        }

        builder.put(ContextKeys.SUPERNATURAL_VAMPIRISM_LOADED, vamp.loaded());
        builder.put(ContextKeys.SUPERNATURAL_WEREWOLVES_LOADED, were.loaded());
        writeVolatile(builder, vamp, were);
        builder.reportCapability(ContextCapabilities.Status.READY, "");
    }

    private static void writeVolatile(
            ContextSnapshotBuilder builder,
            VampirismSnapshot vamp,
            WerewolvesSnapshot were) {
        if (vamp.loaded()) {
            builder.put(ContextKeys.SUPERNATURAL_SPEAKER_FACTION, vamp.speakerPublicFaction());
            builder.put(ContextKeys.SUPERNATURAL_VIEWER_PUBLIC_FACTION, vamp.viewerPublicFaction());
            builder.put(ContextKeys.SUPERNATURAL_VIEWER_DISGUISED, vamp.viewerDisguised());
            if (VampirismSnapshot.FACTION_UNKNOWN.equals(vamp.villageControllingFaction())) {
                builder.unknown(ContextKeys.SUPERNATURAL_VILLAGE_FACTION);
            } else {
                builder.put(ContextKeys.SUPERNATURAL_VILLAGE_FACTION, vamp.villageControllingFaction());
            }
            builder.put(ContextKeys.SUPERNATURAL_VILLAGE_CONTESTED, vamp.villageContested());
        } else if (were.loaded()) {
            builder.put(ContextKeys.SUPERNATURAL_SPEAKER_FACTION,
                    were.speakerIsWerewolf() ? VampirismSnapshot.FACTION_WEREWOLF : VampirismSnapshot.FACTION_NONE);
            builder.put(ContextKeys.SUPERNATURAL_VIEWER_PUBLIC_FACTION,
                    were.viewerPublicWerewolf() ? VampirismSnapshot.FACTION_WEREWOLF : VampirismSnapshot.FACTION_NONE);
            builder.put(ContextKeys.SUPERNATURAL_VIEWER_DISGUISED, false);
            builder.unknown(ContextKeys.SUPERNATURAL_VILLAGE_FACTION);
            builder.put(ContextKeys.SUPERNATURAL_VILLAGE_CONTESTED, false);
        } else {
            builder.unknown(ContextKeys.SUPERNATURAL_SPEAKER_FACTION);
            builder.unknown(ContextKeys.SUPERNATURAL_VIEWER_PUBLIC_FACTION);
            builder.put(ContextKeys.SUPERNATURAL_VIEWER_DISGUISED, false);
            builder.unknown(ContextKeys.SUPERNATURAL_VILLAGE_FACTION);
            builder.put(ContextKeys.SUPERNATURAL_VILLAGE_CONTESTED, false);
        }

        if (were.loaded()) {
            builder.put(ContextKeys.SUPERNATURAL_SPEAKER_FORM, were.speakerForm());
            builder.put(ContextKeys.SUPERNATURAL_SPEAKER_CAN_TALK, were.speakerCanTalk());
        } else {
            builder.unknown(ContextKeys.SUPERNATURAL_SPEAKER_FORM);
            builder.put(ContextKeys.SUPERNATURAL_SPEAKER_CAN_TALK, true);
        }
    }
}
