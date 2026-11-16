package org.vnwildlife.backend.species.enums;
public enum AnimalGroup {
    MAMMAL("Thú"),
    BIRD("Chim"),
    REPTILE("Bò sát"),
    AMPHIBIAN("Lưỡng cư"),
    FISH("Cá"),
    INSECT("Côn trùng"),
    OTHER("Nhóm khác"),
    UNKNOWN("Chưa phân loại");

    private final String label;

    AnimalGroup(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
