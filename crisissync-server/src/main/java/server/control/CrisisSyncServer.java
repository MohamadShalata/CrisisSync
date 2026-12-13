package server.control;


import il.ac.braude.ocsfplus.server.EnhancedServer;

import java.time.format.DateTimeFormatter;

import common.entity.Equipment;
import common.entity.EquipmentDTO;
import common.entity.EquipmentStatus;
import common.protocol.CrisisAction;
import common.protocol.UpdateEquipmentRequest;
import server.dao.IResourceDAO;
import server.dao.JdbcResourceDAO;

import il.ac.braude.ocsfplus.protocol.MessageEnvelope;
import ocsf.server.ConnectionToClient;

import java.sql.SQLException;
import java.util.List;
import java.util.ArrayList;
import java.util.Optional;

public class CrisisSyncServer extends EnhancedServer {

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss");

    private final IResourceDAO resourceDAO;

    // I should add here DAO field and receive it in the constructor

    public CrisisSyncServer(int port) {
        this(port, new JdbcResourceDAO());
    }

    public CrisisSyncServer(int port, IResourceDAO resourceDAO) {
        super(port);

        this.resourceDAO = resourceDAO;

        registerHandler(
                CrisisAction.GET_ALL_EQUIPMENT,
                // :: passes a method reference without executing it.
                // The dispatcher calls it when a GET_ALL_EQUIPMENT request arrives.
                this::handleGetAllEquipment
        );

        registerHandler(
                CrisisAction.UPDATE_EQUIPMENT,
                // :: passes a method reference without executing it.
                // The dispatcher calls it when an UPDATE_EQUIPMENT request arrives.
                this::handleUpdateEquipment
        );
    }

    private EquipmentDTO toDTO(Equipment equipment) {

        return new EquipmentDTO(
                equipment.getResourceId(),
                equipment.getEquipmentType().getDbValue(),
                equipment.getStatus().getDbValue(),
                equipment.getCurrentStationId(),
                equipment.getEngineHours(),
                equipment.getLastStatusUpdate(),
                equipment.getVersion()
        );
    }

    private void broadcastEquipmentUpdate(int equipmentId)
            throws SQLException {

        // Retrieve the updated equipment from the database
        Optional<Equipment> equipment =
                resourceDAO.findEquipmentById(equipmentId);

        // Verify that the equipment still exists
        if (equipment.isEmpty()) {
            System.err.println(
                    "[BROADCAST] Equipment not found: " + equipmentId
            );
            return;
        }

        // Convert the updated equipment into a DTO
        EquipmentDTO updatedEquipment = toDTO(equipment.get());

        // Create a server-initiated push notification
        MessageEnvelope notification = MessageEnvelope.push(
                CrisisAction.EQUIPMENT_UPDATED,
                updatedEquipment
        );

        // Broadcast the notification to all connected clients
        int delivered = getSessionManager().broadcast(notification);

        // Log the number of successful sends
        System.out.println(
                "[BROADCAST] Equipment " + equipmentId +
                        " update sent to " + delivered + " clients."
        );
    }

    private MessageEnvelope handleGetAllEquipment(
            MessageEnvelope request,
            ConnectionToClient client) throws SQLException {

        // Retrieve all equipment from the database
        List<Equipment> equipmentList =
                resourceDAO.findAllEquipment();

        // Convert domain entities into DTOs
        ArrayList<EquipmentDTO> equipmentDTOs =
                new ArrayList<>();

        for (Equipment equipment : equipmentList) {
            equipmentDTOs.add(toDTO(equipment));
        }

        // Log the successful retrieval
        System.out.println(
                "[SELECT] Retrieved " + equipmentDTOs.size()
                        + " equipment records."
        );

        // Return the equipment list to the requesting client
        return MessageEnvelope.ok(request, equipmentDTOs);
    }

    private MessageEnvelope handleUpdateEquipment(
            MessageEnvelope request,
            ConnectionToClient client) throws SQLException {

        // Validate the received request payload
        if (!(request.getPayload() instanceof UpdateEquipmentRequest updateRequest)) {
            return MessageEnvelope.badRequest(
                    request, "Invalid equipment update request."
            );
        }

        // Validate the received values
        if (updateRequest.equipmentId() <= 0 ||
                updateRequest.newStationId() <= 0 ||
                updateRequest.expectedVersion() <= 0) {

            return MessageEnvelope.badRequest(
                    request, "Invalid equipment ID, station ID or version."
            );
        }

        // Convert the requested status into an EquipmentStatus enum
        EquipmentStatus newStatus;

        try {
            newStatus = EquipmentStatus.fromDbValue(
                    updateRequest.newStatus()
            );
        } catch (IllegalArgumentException e) {
            return MessageEnvelope.badRequest(
                    request, "Invalid equipment status."
            );
        }

        // Identify the requesting client
        String clientId = getSessionManager().getClientId(client);

        // Log the incoming update request
        System.out.println(
                "[REQUEST] Client " + clientId +
                        " requested an update for equipment " +
                        updateRequest.equipmentId()
        );

        // Attempt an atomic update using optimistic locking
        int updatedRows = resourceDAO.updateEquipmentWithLock(
                updateRequest.equipmentId(),
                newStatus,
                updateRequest.newStationId(),
                updateRequest.expectedVersion()
        );

        // Handle an unsuccessful update
        if (updatedRows == 0) {
            System.out.println(
                    "[CONFLICT] Client " + clientId +
                            " failed to update equipment " +
                            updateRequest.equipmentId()
            );

            return MessageEnvelope.conflict(
                    request,
                    "Equipment is no longer available or has been modified."
            );
        }

        // Log the successful database update
        System.out.println(
                "[UPDATE] Client " + clientId +
                        " successfully updated equipment " +
                        updateRequest.equipmentId()
        );

        // Notify all connected clients about the updated equipment
        try {
            broadcastEquipmentUpdate(updateRequest.equipmentId());
        } catch (SQLException e) {
            System.err.println(
                    "[BROADCAST] Failed to retrieve updated equipment: " +
                            e.getMessage()
            );
        }

        // Return a successful response to the requesting client
        return MessageEnvelope.ok(request, null);
    }
}
