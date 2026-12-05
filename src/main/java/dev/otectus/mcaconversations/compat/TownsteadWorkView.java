package dev.otectus.mcaconversations.compat;

import java.util.List;

/**
 * What a villager is producing, as far as Townstead's read-only {@code WorkApi} establishes it (plan
 * "Careers and production").
 *
 * <p>{@link #assigned()} means Townstead names this villager as the worksite's current driver. Being
 * near a worksite proves nothing, so a villager who drives none is unassigned even when standing at
 * one. The API exposes no completed quantity, recipe deficit or blocked-work reason, so nothing here
 * claims progress toward a target or a missing ingredient.
 */
public record TownsteadWorkView(boolean known, boolean assigned, long worksiteId, String worksiteName,
                                List<Order> orders) {

    /**
     * One production order, top priority first.
     *
     * @param productName     Townstead's display name for the product, possibly empty
     * @param output          the output id
     * @param restrictedHere  the order names this villager specifically
     * @param restrictedElse  the order names some other villager
     */
    public record Order(String productName, String output, String kind, String mode, int target,
                        boolean paused, String profession, int minRank, boolean restrictedHere,
                        boolean restrictedElse) {

        public Order {
            productName = productName == null ? "" : productName;
            output = output == null ? "" : output;
            kind = kind == null ? "" : kind;
            mode = mode == null ? "" : mode;
            profession = profession == null ? "" : profession;
        }
    }

    public static final TownsteadWorkView EMPTY = new TownsteadWorkView(false, false, -1L, "", List.of());
    public static final TownsteadWorkView UNASSIGNED = new TownsteadWorkView(true, false, -1L, "", List.of());

    public TownsteadWorkView {
        worksiteName = worksiteName == null ? "" : worksiteName;
        orders = orders == null ? List.of() : List.copyOf(orders);
    }

    /**
     * {@code unassigned}, {@code idle} (a worksite with no order this villager may take),
     * {@code paused} (every such order paused), {@code active}, or empty when unknown.
     */
    public String orderState() {
        if (!known) {
            return "";
        }
        if (!assigned) {
            return "unassigned";
        }
        boolean any = false;
        for (Order order : orders) {
            if (order.restrictedElse()) {
                continue;
            }
            any = true;
            if (!order.paused()) {
                return "active";
            }
        }
        return any ? "paused" : "idle";
    }

    /** The top-priority order this villager may be working on, unpaused, if any. */
    public java.util.Optional<Order> currentOrder() {
        if (!known || !assigned) {
            return java.util.Optional.empty();
        }
        return orders.stream().filter(o -> !o.paused() && !o.restrictedElse()).findFirst();
    }
}
