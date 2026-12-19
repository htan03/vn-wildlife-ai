package org.vnwildlife.backend.species.dto;


import org.vnwildlife.backend.species.entity.Species;

import java.util.UUID;

// Một lựa chọn trong ô Species Option trên trang duyệt đóng góp (web admin).
// Khuôn dữ liệu cho ô chọn duyệt/từ chối.
public record SpeciesOption(
        UUID id,            // value của <option>, gửi về server khi bấm Duyệt
        String displayName  // chữ admin nhìn thấy
) {
    public static SpeciesOption from(Species species) {
        return new SpeciesOption(species.getId(), species.getDisplayName());
    }
}
