package common.entity;

public enum EquipmentStatus {
    AVAILABLE("Available"),
    RESERVED("Reserved"),
    OUT_OF_SERVICE("OutOfService");

    private final String dbValue;

    EquipmentStatus(String dbValue) {
        this.dbValue = dbValue;
    }

    public String getDbValue() {
        return dbValue;
    }

    public static EquipmentStatus fromDbValue(String value) {
        if (value == null) {
            throw new IllegalArgumentException("EquipmentStatus value cannot be null");
        }
        String normalized = value.trim();
        for (EquipmentStatus status : values()) {
            if (status.dbValue.equalsIgnoreCase(normalized) || status.name().equalsIgnoreCase(normalized)) {
                return status;
            }
        }
        throw new IllegalArgumentException("Unknown EquipmentStatus from database: " + value);
    }
}