package common.protocol;

import java.io.Serializable;

public record UpdateEquipmentRequest(
        int equipmentId,
        String newStatus,
        int newStationId,
        int expectedVersion
) implements Serializable {
    private static final long serialVersionUID = 1L;
}

