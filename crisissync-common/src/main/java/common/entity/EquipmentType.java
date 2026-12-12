package common.entity;

public enum EquipmentType {
    AMBULANCE("Ambulance"),
    FIRE_TRUCK("FireTruck"),
    BULLDOZER("Bulldozer"),
    DECONTAMINATION_TENT("DecontaminationTent"),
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
        String normalized = value.trim();
        for (EquipmentType type : values()) {
            if (type.dbValue.equalsIgnoreCase(normalized) || type.name().equalsIgnoreCase(normalized)) {
                return type;
            }
        }
        throw new IllegalArgumentException("Unknown EquipmentType from database: " + value);
    }
}