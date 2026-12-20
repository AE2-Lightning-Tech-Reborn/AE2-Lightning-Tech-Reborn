package com.moakiee.ae2lt.item;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;

/** Bound cards from one inventory snapshot, ranked separately for each action. */
public final class FrequencyCardCandidateSelector<T> {
    public enum Source { MAIN_HAND, OFF_HAND, CURIOS, HOTBAR, BACKPACK, WIRELESS_TERMINAL }
    public record Selection<T>(Optional<T> selected, boolean ambiguous) {}
    public record AutoFrequencies(int me, int fe) {
        public static final AutoFrequencies NONE = new AutoFrequencies(-1, -1);
    }
    private record Candidate<T>(Source source, T value, OverloadedFrequencyCardData data) {}

    private final UUID player;
    private final List<Candidate<T>> candidates = new ArrayList<>();

    FrequencyCardCandidateSelector(UUID player) {
        this.player = player;
    }

    void add(Source source, T value, OverloadedFrequencyCardData data) {
        if (data.isBound() && data.canBeUsedBy(player)) candidates.add(new Candidate<>(source, value, data));
    }

    AutoFrequencies automatic(boolean energyAvailable) {
        return new AutoFrequencies(frequency(OverloadedFrequencyCardData::autoConnect),
                energyAvailable ? frequency(OverloadedFrequencyCardData::autoConnectEnergy) : -1);
    }

    private int frequency(Predicate<OverloadedFrequencyCardData> enabled) {
        return best(enabled).selected().map(card -> card.data().frequencyId()).orElse(-1);
    }

    Selection<T> select(Predicate<OverloadedFrequencyCardData> enabled) {
        var best = best(enabled);
        return new Selection<>(best.selected().map(Candidate::value), best.ambiguous());
    }

    private Selection<Candidate<T>> best(Predicate<OverloadedFrequencyCardData> enabled) {
        Candidate<T> best = null;
        boolean ambiguous = false;
        for (var card : candidates) {
            if (!enabled.test(card.data())) continue;
            if (best == null || card.source().compareTo(best.source()) < 0) {
                best = card;
                ambiguous = false;
            } else if (card.source() == best.source()) {
                ambiguous = true;
            }
        }
        return new Selection<>(ambiguous ? Optional.empty() : Optional.ofNullable(best), ambiguous);
    }
}
