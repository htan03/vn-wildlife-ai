package org.vnwildlife.backend.species.enums;

public enum ConservationStatus {
    UNKNOWN, NE, DD, LC, NT, VU, EN, CR, EW, EX;

    // Các mức cần bảo vệ theo SRS: VU, EN, CR, EW, EX
    public boolean isThreatened() {
        return switch (this) {
            case VU, EN, CR, EW, EX -> true;
            case UNKNOWN, NE, DD, LC, NT -> false;
        };
    }
}
