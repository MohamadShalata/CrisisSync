package client.control;

import common.entity.EquipmentDTO;

/**
 * Encapsulates the outcome of an equipment update request for client boundaries,
 * keeping OCSF protocol classes strictly inside client.control (ECB separation).
 */
public record EquipmentUpdateResult(
        boolean success,
        boolean conflict,
        String message,
        EquipmentDTO updatedEquipment
) {
}
