package dev.otectus.mcaconversations.compat;

import java.util.List;

/**
 * One page of a Townstead paged read, in Conversations' own vocabulary.
 *
 * <p>{@link #next()} is Townstead's own cursor object, held opaquely and passed back unchanged: the
 * v1 contract makes a cursor opaque and a record constructor non-contractual, so Conversations never
 * builds one. {@code null} asks for the first page ({@code Cursor.START}); {@link #hasMore()} false
 * means nothing follows.
 */
public record TownsteadPage<T>(List<T> items, boolean hasMore, Object next) {

    public TownsteadPage {
        items = items == null ? List.of() : List.copyOf(items);
    }

    public static <T> TownsteadPage<T> empty() {
        return new TownsteadPage<>(List.of(), false, null);
    }
}
