package common.entity;

public enum EquipmentType {
    AMBULANCE("Ambulance"),
    FIRE_TRUCK("FireTruck"),
    BULLDOZER("Bulldozer"),
    DECONTAMINATION_TENT("Decontamination Tent"),
    GENERATOR("Generator");

    private final String dbValue;

    EquipmentType(String dbValue) {
        this.dbValue = dbValue;
    }

    public String getDbValue() {
        return dbValue;
    }

    public static EquipmentType fromDbValue(String value) {
        if (value == null) {
            throw new IllegalArgumentException("EquipmentType value cannot be null");
        }
        String trimmed = value.trim();
        String compact = compactToken(trimmed);
        for (EquipmentType type : values()) {
            if (type.dbValue.equalsIgnoreCase(trimmed)
                    || type.name().equalsIgnoreCase(trimmed)
                    || compactToken(type.dbValue).equalsIgnoreCase(compact)
                    || compactToken(type.name()).equalsIgnoreCase(compact)) {
                return type;
            }
        }
        throw new IllegalArgumentException("Unknown EquipmentType from database: " + value);
    }

    private static String compactToken(String token) {
        return token.replaceAll("[\\s_]+", "");
    }
}