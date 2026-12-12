package common.entity;

import java.time.LocalDateTime;

public class Equipment extends Resource {
    private static final long serialVersionUID = 1L;

    private EquipmentType equipmentType;
    private EquipmentStatus status;
    private int engineHours;
    private double hourlyOperatingCost;

    public Equipment() {
        super();
    }

    // Constructor matching the 7 columns of the MySQL Equipment table
    public Equipment(int equipmentId, EquipmentType equipmentType, EquipmentStatus status,
                     int currentStationId, int engineHours, LocalDateTime lastStatusUpdate, int version) {
        super(equipmentId, currentStationId, "", lastStatusUpdate, version);
        this.equipmentType = equipmentType;
        this.status = status;
        this.engineHours = engineHours;
        this.hourlyOperatingCost = 0.0;
    }

    // Full constructor matching all attributes in class_diagram_ecb.puml
    public Equipment(int equipmentId, EquipmentType equipmentType, EquipmentStatus status,
                     int currentStationId, String locationCoords, int engineHours,
                     double hourlyOperatingCost, LocalDateTime lastStatusUpdate, int version) {
        super(equipmentId, currentStationId, locationCoords, lastStatusUpdate, version);
        this.equipmentType = equipmentType;
        this.status = status;
        this.engineHours = engineHours;
        this.hourlyOperatingCost = hourlyOperatingCost;
    }

    @Override
    public boolean isAvailable() {
        return this.status == EquipmentStatus.AVAILABLE;
    }

    public EquipmentType getEquipmentType() {
        return equipmentType;
    }

    public void setEquipmentType(EquipmentType equipmentType) {
        this.equipmentType = equipmentType;
    }

    public EquipmentStatus getStatus() {
        return status;
    }

    public void setStatus(EquipmentStatus status) {
        this.status = status;
    }

    public int getEngineHours() {
        return engineHours;
    }

    public void setEngineHours(int engineHours) {
        this.engineHours = engineHours;
    }

    public double getHourlyOperatingCost() {
        return hourlyOperatingCost;
    }

    public void setHourlyOperatingCost(double hourlyOperatingCost) {
        this.hourlyOperatingCost = hourlyOperatingCost;
    }

    @Override
    public String toString() {
        return "Equipment{" +
                "equipmentId=" + resourceId +
                ", equipmentType=" + equipmentType +
                ", status=" + status +
                ", currentStationId=" + currentStationId +
                ", engineHours=" + engineHours +
                ", lastStatusUpdate=" + lastStatusUpdate +
                ", version=" + version +
                '}';
    }
}