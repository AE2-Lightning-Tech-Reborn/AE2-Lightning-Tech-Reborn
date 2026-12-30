package com.moakiee.ae2lt.tiangong;

import static com.moakiee.ae2lt.tiangong.PhaseSession.tr;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.network.chat.Component;

final class OrderText {
    private OrderText() {}

    private static Component join(List<Component> parts) {
        var result = Component.empty();
        for (int index = 0; index < parts.size(); index++) {
            if (index > 0) result.append(" · ");
            result.append(parts.get(index));
        }
        return result;
    }

    static Component links(OrderDemand.Links links) {
        var gear = links.gear.stream().map(slot -> slot.item().getDescription()).toList();
        var presets = links.presets.stream().map(name -> name.isEmpty() ? tr("custom") : (Component) Component.literal(name)).toList();
        return tr("todo.links", join(gear), join(presets));
    }

    private static Component committed(PhaseOrders.Line line) {
        var counts = line.counts();
        return tr(PhaseOrders.personal(line.item(), line.gearBody()) ? "todo.installed" : "todo.stored",
                counts.installed(), counts.required());
    }

    private static boolean knownGap(PhaseOrders.Line line) {
        return line.counts().network() >= 0 && switch (line.issue()) {
            case "foreign", "incompatible", "conflict", "verify", "remove_store" -> false;
            default -> true;
        };
    }

    private static Component next(PhaseOrders.Line line) {
        if (line.counts().bag() == 0) {
            if (line.gearBody() || line.attached() > 0) return tr("todo.withdraw");
            return tr(PhaseOrders.personal(line.item(), false) ? "todo.fetch_install" : "todo.fetch_store");
        }
        if (line.gearBody() || line.attached() > 0) return tr("todo.place");
        return tr(PhaseOrders.personal(line.item(), false) ? "todo.install" : "todo.store");
    }

    static Component summary(PhaseOrders.Line line) {
        if (OrderData.READY.equals(line.section())) return committed(line);
        var counts = line.counts();
        var parts = new ArrayList<Component>();
        if (counts.bag() > 0) parts.add(tr("todo.bag", counts.bag()));
        if (counts.network() > 0) parts.add(tr("todo.me", counts.network()));
        if (counts.calculating() > 0) parts.add(tr("todo.calculating", counts.calculating()));
        if (counts.submitted() > 0) parts.add(tr("todo.running", counts.submitted()));
        if (counts.amount() > 0 && knownGap(line))
            parts.add(tr(counts.pending() > 0 ? "todo.later" : "todo.short", counts.amount()));
        if (!line.issue().isEmpty()) parts.add(tr("todo." + line.issue()));
        else if (line.craftable()) parts.add(tr("todo.craft"));
        else if (counts.available() > 0 && counts.pending() == 0) parts.add(next(line));
        return join(parts);
    }

    static Component details(PhaseOrders.Line line, OrderDemand.Links links) {
        var counts = line.counts();
        var network = counts.network() < 0 ? tr("todo.unknown") : tr("todo.me", counts.network());
        var result = committed(line).copy().append(" · ").append(tr("todo.bag", counts.bag())).append(" · ").append(network);
        if (line.attached() > 0) result.append("\n").append(tr("todo.attached", line.attached()));
        result.append("\n").append(tr("todo.pipeline", counts.calculating(), counts.submitted()));
        if (knownGap(line)) result.append(" · ").append(tr("todo.short", line.amount()));
        if (counts.available() > 0 && counts.installed() < counts.required() && line.issue().isEmpty())
            result.append("\n").append(next(line));
        if (line.gearBody() && line.craftable()) result.append("\n").append(tr("gear_order_hint"));
        if (!line.issue().isEmpty()) result.append("\n").append(tr("todo." + line.issue()));
        return result.append("\n").append(links(links));
    }
}
