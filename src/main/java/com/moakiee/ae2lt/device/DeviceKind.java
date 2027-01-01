package com.moakiee.ae2lt.device;

// Identity for top-level overload devices. Modules declare which kinds they accept.
public enum DeviceKind {
    TIANGONG,
    RAILGUN,
    CELESTWEAVE_OCULUS,
    CELESTWEAVE_CORE,
    CELESTWEAVE_CONDUIT,
    CELESTWEAVE_STRIDE;

    public DeviceSlotType moduleSlot(DeviceSlotType handheldSlot) {
        return switch (this) {
            case TIANGONG, RAILGUN -> handheldSlot;
            case CELESTWEAVE_OCULUS -> DeviceSlotType.HEAD_MODULE;
            case CELESTWEAVE_CORE -> DeviceSlotType.CHEST_MODULE;
            case CELESTWEAVE_CONDUIT -> DeviceSlotType.LEGS_MODULE;
            case CELESTWEAVE_STRIDE -> DeviceSlotType.FEET_MODULE;
        };
    }
}
