package com.moakiee.ae2lt.tiangong;

import java.util.List;

public final class OrderData {
    private OrderData() {}

    public static final String PICK = "pick", CUSTOM = "order_custom", STOCK = "order_stock", CRAFT = "order_craft",
            BLOCKED = "order_blocked", PROGRESS = "order_progress", READY = "order_ready", EXECUTE = "order";

    public static boolean needsAction(String section) {
        return STOCK.equals(section) || CRAFT.equals(section) || BLOCKED.equals(section);
    }

    enum Source { SLOT, BAG, ME }

    record Candidate(Source source, boolean core, boolean phase, String issue) {
        static Candidate choose(List<Candidate> candidates) {
            for (var candidate : candidates) if (candidate.source == Source.SLOT) return candidate;
            if (candidates.isEmpty()) return null;
            if (candidates.size() == 1) return candidates.getFirst();
            return new Candidate(null, false, false, "verify");
        }
    }

    public record Counts(int required, int installed, int bag, int network, int calculating, int submitted) {
        int available() {
            return (int) Math.min(Integer.MAX_VALUE, (long) bag + Math.max(0, network));
        }

        int pending() {
            return calculating + submitted;
        }

        public int amount() {
            return remaining(required, installed, available(), pending());
        }

        static int remaining(int required, int installed, int available, int pending) {
            return (int) Math.max(0L, (long) required - installed - available - pending);
        }

        boolean craftable(String issue) {
            return network >= 0 && pending() == 0 && amount() > 0 && issue.isEmpty();
        }

        String section(String issue) {
            if (installed >= required && pending() == 0 && issue.isEmpty()) return READY;
            if (available() > 0) return STOCK;
            if (craftable(issue)) return CRAFT;
            if (pending() > 0 && issue.isEmpty()) return PROGRESS;
            return BLOCKED;
        }
    }
}
