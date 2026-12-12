package common.entity;

import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.Set;

public record EquipmentDTO(
        int equipmentId,
        String equipmentType,
        String status,
        int currentStationId,
        int engineHours,
        LocalDateTime lastStatusUpdate,
        int version
) implements Serializable {
    private static final long serialVersionUID = 1L;

    public static final Set<String> VALID_STATUSES = Set.of("Available", "Reserved", "OutOfService");


}
