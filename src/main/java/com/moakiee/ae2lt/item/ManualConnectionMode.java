package com.moakiee.ae2lt.item;

/** A click changes only missing links, or removes all selected links when complete. */
public enum ManualConnectionMode {
    ME, FE, BOTH;

    public enum State { UNSUPPORTED, MISSING, LINKED }
    public record Plan(boolean changeMe, boolean changeFe) {}

    public static ManualConnectionMode fromTag(String value) {
        return switch (value) {
            case "ME" -> ME;
            case "FE" -> FE;
            default -> BOTH;
        };
    }

    public boolean includesMe() {
        return this != FE;
    }

    public boolean includesFe() {
        return this != ME;
    }

    public boolean canCycle(boolean energyAvailable) {
        // A saved FE-only card can return to ME after Applied Flux is removed.
        return energyAvailable || this == FE;
    }

    public ManualConnectionMode cycle(boolean forward) {
        return switch (this) {
            case ME -> forward ? FE : BOTH;
            case FE -> forward ? BOTH : ME;
            case BOTH -> forward ? ME : FE;
        };
    }

    public Plan plan(State me, State fe) {
        if (!includesMe()) me = State.UNSUPPORTED;
        if (!includesFe()) fe = State.UNSUPPORTED;
        var change = me == State.MISSING || fe == State.MISSING ? State.MISSING : State.LINKED;
        return new Plan(me == change, fe == change);
    }
}
