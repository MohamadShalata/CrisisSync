package server.control;

import common.entity.Equipment;
import common.entity.EquipmentDTO;
import common.entity.EquipmentStatus;
import common.protocol.CrisisAction;
import common.protocol.UpdateEquipmentRequest;
import il.ac.braude.ocsfplus.protocol.MessageEnvelope;
import il.ac.braude.ocsfplus.server.EnhancedServer;
import ocsf.server.ConnectionToClient;

import java.net.InetAddress;
import java.sql.SQLException;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Central OCSF Server Controller for CrisisSync.
 * Routes client requests to domain controllers, coordinates Optimistic Locking conflict responses,
 * broadcasts live Server Push updates, and publishes live telemetry to the Server Monitor UI.
 */
public class CrisisSyncServer extends EnhancedServer {

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss.SSS");

    private final LogisticsController logisticsController;
    private final Map<String, ClientConnectionInfo> activeClients = new ConcurrentHashMap<>();

    private volatile Consumer<String> onAuditLog;
    private volatile Consumer<ClientConnectionInfo> onClientStateChanged;
    private volatile Consumer<String> onServerStatusChanged;
    private volatile Consumer<Boolean> onPersistenceStatusChanged;

    public CrisisSyncServer(int port) {
        this(port, new LogisticsController());
    }

    public CrisisSyncServer(int port, LogisticsController logisticsController) {
        super(port);
        this.logisticsController = logisticsController;

        registerHandler(CrisisAction.GET_ALL_EQUIPMENT, this::handleGetAllEquipment);
        registerHandler(CrisisAction.FILTER_EQUIPMENT, this::handleFilterEquipment);
        registerHandler(CrisisAction.UPDATE_EQUIPMENT, this::handleUpdateEquipment);
    }

    public void setOnAuditLog(Consumer<String> onAuditLog) {
        this.onAuditLog = onAuditLog;
    }

    public void setOnClientStateChanged(Consumer<ClientConnectionInfo> onClientStateChanged) {
        this.onClientStateChanged = onClientStateChanged;
    }

    public void setOnServerStatusChanged(Consumer<String> onServerStatusChanged) {
        this.onServerStatusChanged = onServerStatusChanged;
    }

    public void setOnPersistenceStatusChanged(Consumer<Boolean> onPersistenceStatusChanged) {
        this.onPersistenceStatusChanged = onPersistenceStatusChanged;
    }

    public void logConcurrencyEvent(String entry) {
        String formatted = "[" + LocalTime.now().format(TIME_FMT) + "] " + entry;
        System.out.println(formatted);
        Consumer<String> listener = this.onAuditLog;
        if (listener != null) {
            listener.accept(formatted);
        }
    }

    @Override
    protected void serverStarted() {
        logConcurrencyEvent("[SERVER] CrisisSync OCSF Server started and listening on TCP port " + getPort() + ".");
        notifyServerStatus("RUNNING (Port " + getPort() + ")");
        try {
            logisticsController.verifyPersistence();
            notifyPersistenceStatus(true);
            logConcurrencyEvent("[SERVER] Persistence layer verified and ready.");
        } catch (SQLException ex) {
            notifyPersistenceStatus(false);
            logConcurrencyEvent("[SERVER WARNING] Persistence layer unreachable (" + ex.getMessage()
                    + "). Verify external db.properties or backend storage service.");
        }
    }

    @Override
    protected void serverStopped() {
        logConcurrencyEvent("[SERVER] Server stopped accepting new connections on port " + getPort() + ".");
        notifyServerStatus("STOPPED");
    }

    @Override
    protected void serverClosed() {
        logConcurrencyEvent("[SERVER] Server socket closed.");
        notifyServerStatus("STOPPED");
    }

    @Override
    protected void listeningException(Throwable exception) {
        String msg = exception != null ? exception.getMessage() : "Unknown socket error";
        logConcurrencyEvent("[SERVER ERROR] Listening error on port " + getPort() + ": " + msg);
        notifyServerStatus("ERROR: " + msg);
    }

    @Override
    protected void onClientConnected(String clientId, ConnectionToClient client) {
        InetAddress addr = client != null ? client.getInetAddress() : null;
        String ipAddress = (addr != null) ? addr.getHostAddress() : "Unknown";
        String hostName = (addr != null) ? addr.getHostName() : "Unknown";

        ClientConnectionInfo info = new ClientConnectionInfo(clientId, ipAddress, hostName, "CONNECTED");
        activeClients.put(clientId, info);

        notifyClientState(info);
        logConcurrencyEvent(String.format(
                "[CONNECT] %s connected from IP %s (Host: %s). Active clients: %d",
                clientId, ipAddress, hostName, getSessionManager().getConnectedCount()
        ));
    }

    @Override
    protected void onClientDisconnected(String clientId, ConnectionToClient client, String reason) {
        ClientConnectionInfo previous = (clientId != null) ? activeClients.remove(clientId) : null;
        String ipAddress = (previous != null) ? previous.ipAddress() : "Unknown";
        String hostName = (previous != null) ? previous.hostName() : "Unknown";

        ClientConnectionInfo disconnectedInfo = new ClientConnectionInfo(
                clientId != null ? clientId : "UNKNOWN",
                ipAddress,
                hostName,
                "DISCONNECTED"
        );

        notifyClientState(disconnectedInfo);
        logConcurrencyEvent(String.format(
                "[DISCONNECT] %s (IP: %s, Host: %s) -> DISCONNECTED (%s). Active clients: %d",
                disconnectedInfo.clientId(), ipAddress, hostName, reason, getSessionManager().getConnectedCount()
        ));
    }

    private void notifyClientState(ClientConnectionInfo info) {
        Consumer<ClientConnectionInfo> listener = this.onClientStateChanged;
        if (listener != null) {
            listener.accept(info);
        }
    }

    private void notifyServerStatus(String status) {
        Consumer<String> listener = this.onServerStatusChanged;
        if (listener != null) {
            listener.accept(status);
        }
    }

    private void notifyPersistenceStatus(boolean ready) {
        Consumer<Boolean> listener = this.onPersistenceStatusChanged;
        if (listener != null) {
            listener.accept(ready);
        }
    }

    private String describeClient(ConnectionToClient client) {
        String clientId = getSessionManager().getClientId(client);
        ClientConnectionInfo info = activeClients.get(clientId);
        if (info != null) {
            return clientId + " (" + info.ipAddress() + ")";
        }
        return clientId;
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

    private void broadcastEquipmentUpdate(EquipmentDTO updatedEquipment) {
        MessageEnvelope notification = MessageEnvelope.push(
                CrisisAction.EQUIPMENT_UPDATED,
                updatedEquipment
        );

        int delivered = getSessionManager().broadcast(notification);

        logConcurrencyEvent(String.format(
                "[BROADCAST] Server Push sent for Equipment #%d (Status='%s', Station=%d, Version=%d) to %d client(s).",
                updatedEquipment.equipmentId(),
                updatedEquipment.status(),
                updatedEquipment.currentStationId(),
                updatedEquipment.version(),
                delivered
        ));
    }

    private MessageEnvelope handleGetAllEquipment(
            MessageEnvelope request,
            ConnectionToClient client) throws SQLException {

        String clientLabel = describeClient(client);
        List<Equipment> equipmentList = logisticsController.getAllEquipment();

        ArrayList<EquipmentDTO> equipmentDTOs = new ArrayList<>(equipmentList.size());
        for (Equipment equipment : equipmentList) {
            equipmentDTOs.add(toDTO(equipment));
        }

        logConcurrencyEvent(String.format(
                "[SELECT] %s queried all Equipment records (%d row(s) returned).",
                clientLabel, equipmentDTOs.size()
        ));

        return MessageEnvelope.ok(request, equipmentDTOs);
    }

    private MessageEnvelope handleFilterEquipment(
            MessageEnvelope request,
            ConnectionToClient client) throws SQLException {

        String clientLabel = describeClient(client);
        Object payload = request.getPayload();

        // Reject invalid filter payload types.
        if (payload != null && !(payload instanceof String)) {
            return MessageEnvelope.badRequest(
                    request, "Invalid status filter payload");
        }

        EquipmentStatus filterStatus = null;
        if (payload instanceof String statusStr && !statusStr.isBlank() && !"All".equalsIgnoreCase(statusStr.trim())) {
            try {
                filterStatus = EquipmentStatus.fromDbValue(statusStr);
            } catch (IllegalArgumentException ex) {
                return MessageEnvelope.badRequest(request, "Invalid status filter: " + statusStr);
            }
        }

        List<Equipment> equipmentList = (filterStatus == null)
                ? logisticsController.getAllEquipment()
                : logisticsController.filterEquipmentByStatus(filterStatus);

        ArrayList<EquipmentDTO> equipmentDTOs = new ArrayList<>(equipmentList.size());
        for (Equipment equipment : equipmentList) {
            equipmentDTOs.add(toDTO(equipment));
        }

        String filterDesc = (filterStatus == null) ? "ALL" : filterStatus.getDbValue();
        logConcurrencyEvent(String.format(
                "[SELECT/FILTER] %s filtered Equipment by status='%s' (%d row(s) returned).",
                clientLabel, filterDesc, equipmentDTOs.size()
        ));

        return MessageEnvelope.ok(request, equipmentDTOs);
    }

    private MessageEnvelope handleUpdateEquipment(
            MessageEnvelope request,
            ConnectionToClient client) throws SQLException {

        if (!(request.getPayload() instanceof UpdateEquipmentRequest updateRequest)) {
            return MessageEnvelope.badRequest(request, "Invalid equipment update request.");
        }

        if (updateRequest.equipmentId() <= 0
                || updateRequest.newStationId() <= 0
                || updateRequest.expectedVersion() <= 0) {
            return MessageEnvelope.badRequest(request, "Invalid equipment ID, station ID, or version.");
        }

        EquipmentStatus newStatus;
        try {
            newStatus = EquipmentStatus.fromDbValue(updateRequest.newStatus());
        } catch (IllegalArgumentException e) {
            return MessageEnvelope.badRequest(request, "Invalid equipment status: " + updateRequest.newStatus());
        }

        String clientLabel = describeClient(client);
        int equipmentId = updateRequest.equipmentId();

        logConcurrencyEvent(String.format(
                "[UPDATE REQUEST] %s requested Equipment #%d -> Status='%s', Station=%d (expectedVersion=%d).",
                clientLabel, equipmentId, newStatus.getDbValue(),
                updateRequest.newStationId(), updateRequest.expectedVersion()
        ));

        boolean updated = logisticsController.updateEquipmentWithLock(
                equipmentId,
                newStatus,
                updateRequest.newStationId(),
                updateRequest.expectedVersion(),
                0
        );

        Optional<Equipment> latestOpt;

        try {
            latestOpt = logisticsController.findEquipmentById(equipmentId);

        } catch (SQLException ex) {
            logConcurrencyEvent(
                    "[RELOAD ERROR] Equipment #" + equipmentId
                            + " could not be reloaded: " + ex.getMessage()
            );
            // The database update succeeded, even though the reload failed.
            if (updated) {
                return MessageEnvelope.ok(request, null);
            }
            // The update was rejected, even though the current state
            // could not be retrieved.
            return MessageEnvelope.conflict(
                    request,
                    "Equipment is no longer available or has been modified."
            );
        }

        if (!updated) {
            String conflictReason;
            if (latestOpt.isEmpty()) {
                conflictReason = "Equipment #" + equipmentId + " no longer exists in the database.";
                logConcurrencyEvent(String.format(
                        "[CONFLICT BLOCKED] %s rejected on Equipment #%d: record not found.",
                        clientLabel, equipmentId
                ));
            } else {
                Equipment latest = latestOpt.get();
                EquipmentDTO latestDto = toDTO(latest);

                // Push the authoritative DB row immediately so the blocked client auto-syncs
                getSessionManager().sendToClient(
                        client,
                        MessageEnvelope.push(CrisisAction.EQUIPMENT_UPDATED, latestDto)
                );

                if (newStatus == EquipmentStatus.RESERVED
                        && latest.getVersion() == updateRequest.expectedVersion()
                        && latest.getStatus() == EquipmentStatus.OUT_OF_SERVICE) {
                    conflictReason = String.format(
                            "Cannot reserve Equipment #%d (%s): item is currently OutOfService.",
                            equipmentId, latestDto.equipmentType()
                    );
                } else if (newStatus == EquipmentStatus.RESERVED
                        && latest.getStatus() != EquipmentStatus.AVAILABLE) {
                    conflictReason = String.format(
                            "Race Condition / Reservation Conflict: Equipment #%d (%s) is already %s at Station %d (Version %d).",
                            equipmentId, latestDto.equipmentType(), latestDto.status(),
                            latestDto.currentStationId(), latestDto.version()
                    );
                } else {
                    conflictReason = String.format(
                            "Race Condition Conflict: Equipment #%d (%s) was concurrently modified (now Status: %s, Station: %d, Version: %d).",
                            equipmentId, latestDto.equipmentType(), latestDto.status(),
                            latestDto.currentStationId(), latestDto.version()
                    );
                }

                logConcurrencyEvent(String.format(
                        "[CONFLICT BLOCKED] %s blocked on Equipment #%d (sent expectedVersion=%d; current DB state: Status='%s', Station=%d, Version=%d).",
                        clientLabel, equipmentId, updateRequest.expectedVersion(),
                        latestDto.status(), latestDto.currentStationId(), latestDto.version()
                ));
            }

            return MessageEnvelope.conflict(request, conflictReason);
        }

        EquipmentDTO updatedDto = latestOpt.map(this::toDTO).orElse(null);

        logConcurrencyEvent(String.format(
                "[LOCK WINNER] %s won lock & committed Equipment #%d -> Status='%s', Station=%d, Version=%d.",
                clientLabel, equipmentId, newStatus.getDbValue(),
                updateRequest.newStationId(),
                updatedDto != null ? updatedDto.version() : (updateRequest.expectedVersion() + 1)
        ));

        if (updatedDto != null) {
            broadcastEquipmentUpdate(updatedDto);
        }

        return MessageEnvelope.ok(request, updatedDto);
    }
}