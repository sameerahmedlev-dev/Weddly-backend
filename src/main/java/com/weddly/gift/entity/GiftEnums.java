package com.weddly.gift.entity;

public final class GiftEnums {
    private GiftEnums() {}

    public enum GiftCategory {
        HOME_DECOR,
        KITCHEN,
        APPLIANCES,
        HONEYMOON,
        EXPERIENCES,
        HEIRLOOMS
    }

    public enum GiftPriority {
        MUST_HAVE,
        PREFERRED,
        NICE_TO_HAVE
    }

    public enum GiftingMethod {
        NONE,
        INDIVIDUAL_RESERVATION,
        GROUP_POOL
    }

    public enum GiftStatus {
        AVAILABLE,
        RESERVED,
        POOL_OPEN,
        FULLY_FUNDED,
        PURCHASED,
        UNAVAILABLE
    }
}
