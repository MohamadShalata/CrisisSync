package server.control;


import il.ac.braude.ocsfplus.server.EnhancedServer;

import java.time.format.DateTimeFormatter;

import common.entity.Equipment;
import common.entity.EquipmentDTO;
import common.protocol.CrisisAction;
import server.dao.IResourceDAO;
import server.dao.JdbcResourceDAO;

import il.ac.braude.ocsfplus.protocol.MessageEnvelope;
import ocsf.server.ConnectionToClient;

import java.sql.SQLException;
import java.util.List;
import java.util.ArrayList;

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
                // The dispatcher calls this method when a GET_ALL_EQUIPMENT request arrives.
                this::handleGetAllEquipment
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
}
