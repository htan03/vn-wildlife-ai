package org.vnwildlife.backend.whitebox.species;

import org.junit.jupiter.api.Test;
import org.vnwildlife.backend.species.entity.Species;
import org.vnwildlife.backend.species.enums.ConservationStatus;
import org.vnwildlife.backend.species.enums.LocationVisibility;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

// Đường cơ sở của Species.isSensitive (WB-15). Loài nhạy cảm không được hiện trên bản đồ thực địa (NFR-03).
class SpeciesSensitiveWhiteBoxTests {

    @Test
    void path1_threatened_returnsTrue() {
        // WB-15-01: bị đe dọa thì nhạy cảm, dù vị trí đang để công khai.
        assertTrue(species(ConservationStatus.CR, LocationVisibility.PUBLIC).isSensitive());
    }

    @Test
    void path2_adminOnly_returnsTrue() {
        // WB-15-02: ít lo ngại nhưng quản trị viên chọn không công khai vị trí.
        assertTrue(species(ConservationStatus.LC, LocationVisibility.ADMIN_ONLY).isSensitive());
    }

    @Test
    void path3_public_returnsFalse() {
        // WB-15-03
        assertFalse(species(ConservationStatus.LC, LocationVisibility.PUBLIC).isSensitive());
    }

    private Species species(ConservationStatus status, LocationVisibility visibility) {
        Species species = new Species("Loài kiểm thử");
        species.updateConservation(status, null, List.of());
        species.changeVisibility(visibility);
        return species;
    }
}
