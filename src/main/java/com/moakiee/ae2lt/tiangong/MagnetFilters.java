package com.moakiee.ae2lt.tiangong;

import java.util.ArrayList;
import java.util.List;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.resources.ResourceLocation;

public record MagnetFilters(Rule pickup, Rule insert) {
    public static final int SIZE = 27;
    public static final ResourceLocation EMPTY = new ResourceLocation("minecraft", "air");
    public static final String BUTTON = "magnet_filters";
    public static final int TOGGLE_PICKUP = -1, TOGGLE_INSERT = -2, COPY_TO_PICKUP = -3, COPY_TO_INSERT = -4, SWAP = -5;

    public record Rule(boolean whitelist, List<ResourceLocation> slots) {
        static final Rule DEFAULT = new Rule(false, List.of());
        static final Codec<Rule> CODEC = RecordCodecBuilder.create(builder -> builder.group(
                Codec.BOOL.optionalFieldOf("whitelist", false).forGetter(Rule::whitelist),
                ToolSettings.boundedList(ResourceLocation.CODEC, 0, SIZE).fieldOf("slots").forGetter(Rule::slots)
        ).apply(builder, Rule::new));

        public Rule {
            if (slots.size() > SIZE) throw new IllegalArgumentException("Too many magnet slots");
            int end = slots.size();
            while (end > 0 && EMPTY.equals(slots.get(end - 1))) end--;
            slots = List.copyOf(slots.subList(0, end));
        }

        public ResourceLocation item(int slot) {
            return slot < slots.size() ? slots.get(slot) : EMPTY;
        }

        boolean allows(ResourceLocation item) {
            return whitelist == slots.contains(item);
        }

        Rule withItem(int slot, ResourceLocation item) {
            var changed = new ArrayList<>(slots);
            while (changed.size() <= slot) changed.add(EMPTY);
            changed.set(slot, item);
            return new Rule(whitelist, changed);
        }
    }

    public static final MagnetFilters DEFAULT = new MagnetFilters(Rule.DEFAULT, Rule.DEFAULT);
    public static final Codec<MagnetFilters> CODEC = RecordCodecBuilder.create(builder -> builder.group(
            Rule.CODEC.optionalFieldOf("pickup", Rule.DEFAULT).forGetter(MagnetFilters::pickup),
            Rule.CODEC.optionalFieldOf("insert", Rule.DEFAULT).forGetter(MagnetFilters::insert)
    ).apply(builder, MagnetFilters::new));

    MagnetFilters edit(int position, ResourceLocation item) {
        return switch (position) {
            case TOGGLE_PICKUP -> new MagnetFilters(new Rule(!pickup.whitelist, pickup.slots), insert);
            case TOGGLE_INSERT -> new MagnetFilters(pickup, new Rule(!insert.whitelist, insert.slots));
            case COPY_TO_PICKUP -> new MagnetFilters(new Rule(pickup.whitelist, insert.slots), insert);
            case COPY_TO_INSERT -> new MagnetFilters(pickup, new Rule(insert.whitelist, pickup.slots));
            case SWAP -> new MagnetFilters(new Rule(pickup.whitelist, insert.slots), new Rule(insert.whitelist, pickup.slots));
            default -> {
                if (position < 0 || position >= SIZE * 2) throw new IllegalArgumentException("Invalid magnet slot");
                yield position < SIZE ? new MagnetFilters(pickup.withItem(position, item), insert)
                        : new MagnetFilters(pickup, insert.withItem(position - SIZE, item));
            }
        };
    }
}
