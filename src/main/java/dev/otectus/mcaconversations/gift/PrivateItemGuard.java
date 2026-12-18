package dev.otectus.mcaconversations.gift;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.Locale;
import java.util.Set;

/**
 * Identifies private or third-party romantic/social items (love letters, concealed letters on
 * arbitrary stacks, wrapped gift boxes, player-to-player rings/bouquets, and Social Expansion
 * communication devices) so Conversations never indexes private letter text or hijacks native flows.
 */
public final class PrivateItemGuard {

    private static final String ROMANTIC_NAMESPACE = "mcaromanticexpansion";
    private static final String SOCIAL_NAMESPACE = "mcasocial";

    private static final Set<String> ROMANTIC_PRIVATE_PATHS = Set.of(
            "love_letter",
            "gift_box",
            "player_bouquet",
            "player_engagement_ring",
            "player_wedding_ring"
    );

    private static final Set<String> SOCIAL_DEVICE_PATHS = Set.of(
            "smartphone",
            "carta",
            "crystal",
            "magic_mirror",
            "grimoire"
    );

    private PrivateItemGuard() {
    }

    public static boolean shouldSkipGiftTracking(@Nullable ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return true;
        }
        return isLoveLetterOrConcealed(stack)
                || isWrappedGiftBox(stack)
                || isThirdPartyRomanticFlowItem(stack)
                || isSocialDeviceItem(stack);
    }

    public static boolean isLoveLetterOrConcealed(@Nullable ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        if (id != null && ROMANTIC_NAMESPACE.equals(id.getNamespace()) && "love_letter".equals(id.getPath())) {
            return true;
        }
        return hasLoveLetterTag(stack.getTag());
    }

    public static boolean isWrappedGiftBox(@Nullable ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        if (id != null && ROMANTIC_NAMESPACE.equals(id.getNamespace()) && "gift_box".equals(id.getPath())) {
            return true;
        }
        return hasGiftBoxTag(stack.getTag());
    }

    public static boolean isThirdPartyRomanticFlowItem(@Nullable ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        return id != null && ROMANTIC_NAMESPACE.equals(id.getNamespace())
                && ROMANTIC_PRIVATE_PATHS.contains(id.getPath());
    }

    public static boolean isSocialDeviceItem(@Nullable ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        return id != null && SOCIAL_NAMESPACE.equals(id.getNamespace())
                && SOCIAL_DEVICE_PATHS.contains(id.getPath());
    }

    /** Pure NBT detector usable in unit tests without live registry items. */
    public static boolean hasLoveLetterTag(@Nullable CompoundTag tag) {
        if (tag == null) {
            return false;
        }
        if (tag.contains("ConcealedLoveLetter") || tag.contains("ReplyMessage")) {
            return true;
        }
        return tag.getBoolean("Written")
                && (tag.contains("Message") || tag.contains("SenderUUID") || tag.contains("RecipientUUID"));
    }

    /** Pure NBT detector for Romantic Expansion GiftBox payloads. */
    public static boolean hasGiftBoxTag(@Nullable CompoundTag tag) {
        if (tag == null) {
            return false;
        }
        return tag.getBoolean("HasGift") || tag.contains("GiftMessage") || tag.contains("GiftItemId");
    }

    /** True if a string/translation key denotes private third-party letter/inbox/giftbox content. */
    public static boolean containsPrivatePayloadKey(@Nullable String value) {
        if (value == null || value.isEmpty()) {
            return false;
        }
        String lower = value.toLowerCase(Locale.ROOT);
        return lower.contains("love_letter")
                || lower.contains("concealedloveletter")
                || lower.contains("gift_box")
                || lower.contains("mcasocial.spontaneous")
                || lower.contains("chat.mcasocial.");
    }
}
