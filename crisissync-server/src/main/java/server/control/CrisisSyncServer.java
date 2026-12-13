package server.control;

import common.entity.Equipment;
import common.entity.EquipmentDTO;
import common.entity.EquipmentStatus;
import common.entity.Resource;
import common.protocol.CrisisAction;
import common.protocol.UpdateEquipmentRequest;
import il.ac.braude.ocsfplus.protocol.MessageEnvelope;
import il.ac.braude.ocsfplus.server.EnhancedServer;
import ocsf.server.ConnectionToClient;
import server.dao.IResourceDAO;
import server.dao.JdbcResourceDAO;
import server.dao.DBConnectionManager;

import java.net.InetAddress;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Central OCSF+ server for the CrisisSync prototype.
 * Handles equipment reads, status filtering, optimistic-locked updates,
 * live broadcast push notifications, and client monitor/audit callbacks.
 */

public class CrisisSyncServer extends EnhancedServer {
    public static final int DEFAULT_PORT = 5555;

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss");
    private final IResourceDAO resourceDAO;
    private final Map<String, ClientConnectionInfo> clientHistory = new ConcurrentHashMap<>();

    private volatile Consumer<String> onLog;
    private volatile Consumer<ClientConnectionInfo> onClientStatusChanged;

    /**
     * Convenience constructor wired to JdbcResourceDAO so server.boundary does not import server.dao.
     */
    public CrisisSyncServer(int port) {
        this(port, new JdbcResourceDAO());
    }

    /**
     * Dependency-injection constructor for custom or test IResourceDAO implementations.
     */
    public CrisisSyncServer(int port, IResourceDAO resourceDAO) {

        super(port);
        this.resourceDAO = Objects.requireNonNull(resourceDAO, "resourceDAO must not be null");
        registerHandlers();

    }

    public void setOnLog(Consumer<String> onLog) {
        this.onLog = onLog;
    }

    public void setOnClientStatusChanged(Consumer<ClientConnectionInfo> onClientStatusChanged) {
        this.onClientStatusChanged = onClientStatusChanged;
    }

    public List<ClientConnectionInfo> getClientHistory() {
        return new ArrayList<>(clientHistory.values());
    }

    private void registerHandlers() {
        registerHandler(CrisisAction.GET_ALL_EQUIPMENT,
                // :: passes a method reference without executing it.
                // The dispatcher calls it when a GET_ALL_EQUIPMENT request arrives.
                this::handleGetAll);
        registerHandler(CrisisAction.FILTER_EQUIPMENT,
                // :: passes a method reference without executing it.
                // The dispatcher calls it when a FILTER_EQUIPMENT request arrives.
                this::handleFilter);
        registerHandler(CrisisAction.UPDATE_EQUIPMENT,
                // :: passes a method reference without executing it.
                // The dispatcher calls it when an UPDATE_EQUIPMENT request arrives.
                this::handleUpdate);
    }

    private MessageEnvelope handleGetAll(MessageEnvelope req, ConnectionToClient client) {
        String clientId = getSessionManager().getClientId(client);
        try {
            List<EquipmentDTO> items = resourceDAO.findAllEquipment().stream()
                    .map(equipment -> toDto(equipment))
                    .toList();
            log("[READ] " + clientId + " -> SELECT all equipment (" + items.size() + " rows)");
            return MessageEnvelope.ok(req, MessageEnvelope.serializableList(items));
        } catch (Exception ex) {
            log("[DB ERROR] " + clientId + " -> findAllEquipment failed: " + ex.getMessage());
            return MessageEnvelope.error(req, "Database error while loading equipment");
        }
    }

    private MessageEnvelope handleFilter(MessageEnvelope req, ConnectionToClient client) {
        String clientId = getSessionManager().getClientId(client);
        if (req.getPayload() != null && !(req.getPayload() instanceof String)) {
            return MessageEnvelope.badRequest(req, "Invalid status filter payload");
        }
        String rawStatus = (String) req.getPayload();

        if (rawStatus == null || rawStatus.isBlank() || "All".equalsIgnoreCase(rawStatus.trim())) {
            return handleGetAll(req, client);
        }

        EquipmentStatus targetStatus;
        try {
            targetStatus = EquipmentStatus.fromDbValue(rawStatus);
        } catch (IllegalArgumentException ex) {
            return MessageEnvelope.badRequest(req, "Invalid status filter: " + rawStatus);
        }

        try {
            List<EquipmentDTO> items;
            if (targetStatus == EquipmentStatus.AVAILABLE) {
                items = new ArrayList<>();
                for (Resource resource : resourceDAO.findAvailableResources()) {
                    if (resource instanceof Equipment equipment) {
                        items.add(toDto(equipment));
                    }
                }
            } else {
                items = resourceDAO.findAllEquipment().stream()
                        .filter(eq -> eq.getStatus() == targetStatus)
                        .map(equipment -> toDto(equipment))
                        .toList();
            }

            log("[READ] " + clientId + " -> SELECT equipment WHERE status='"
                    + targetStatus.getDbValue() + "' (" + items.size() + " rows)");
            return MessageEnvelope.ok(req, MessageEnvelope.serializableList(items));
        } catch (Exception ex) {
            log("[DB ERROR] " + clientId + " -> filter failed: " + ex.getMessage());
            return MessageEnvelope.error(req, "Database error while filtering equipment");
        }
    }

    private MessageEnvelope handleUpdate(MessageEnvelope req, ConnectionToClient client) {

        String clientId = getSessionManager().getClientId(client);

        // Validate the request payload
        if (!(req.getPayload() instanceof UpdateEquipmentRequest body)) {

            log("[BAD REQUEST] " + clientId + " -> Invalid update payload");

            return MessageEnvelope.badRequest(req, "Update request body is required");
        }

        // Validate numerical values
        if (body.equipmentId() <= 0 || body.newStationId() <= 0 || body.expectedVersion() <= 0) {

            log("[BAD REQUEST] " + clientId + " -> Invalid equipment ID, station ID or version");

            return MessageEnvelope.badRequest(req, "Invalid equipment ID, station ID or version.");
        }

        // Validate the requested equipment status
        EquipmentStatus targetStatus;

        try {
            targetStatus = EquipmentStatus.fromDbValue(body.newStatus());

        } catch (IllegalArgumentException ex) {

            log("[BAD REQUEST] " + clientId + " -> Invalid equipment status");

            return MessageEnvelope.badRequest(req, "Invalid status: " + body.newStatus());
        }
        log("[WRITE] " + clientId + " requested UPDATE equipment #" + body.equipmentId()
                + " -> status=" + targetStatus.getDbValue()
                + ", station=" + body.newStationId()
                + " (expected v" + body.expectedVersion() + ")");

        try {
            int rowsUpdated = resourceDAO.updateEquipmentWithLock(
                    body.equipmentId(),
                    targetStatus,
                    body.newStationId(),
                    body.expectedVersion()
            );

            if (rowsUpdated == 1) {
                log("[LOCK WON] " + clientId + " successfully executed UPDATE equipment #"
                        + body.equipmentId());
                // The database update succeeded even if synchronization fails afterwards.
                try {
                    Equipment current = resourceDAO.findEquipmentById(body.equipmentId()).orElse(null);
                    if (current == null) {
                        log("[BROADCAST ERROR] Updated equipment could not be reloaded");
                        return MessageEnvelope.ok(req, null);
                    }
                    EquipmentDTO updated = toDto(current);
                    int delivered = getSessionManager().broadcast(
                            MessageEnvelope.push(CrisisAction.EQUIPMENT_UPDATED, updated));
                    log("[BROADCAST] Equipment #" + updated.equipmentId()
                            + " (v" + updated.version() + ") sent to " + delivered + " client(s).");
                    return MessageEnvelope.ok(req, updated);
                } catch (Exception ex) {
                    log("[BROADCAST ERROR] " + ex.getMessage());
                    return MessageEnvelope.ok(req, null);
                }
            }

            Equipment current;
            try {
                current = resourceDAO.findEquipmentById(body.equipmentId()).orElse(null);
            } catch (Exception ex) {
                log("[CONFLICT] " + clientId + " blocked; reload failed: " + ex.getMessage());
                return MessageEnvelope.conflict(req, "Equipment is no longer available or has been modified.");
            }

            if (current == null) {
                String reason = "Equipment not found: #" + body.equipmentId();
                log("[NOT FOUND] " + clientId + " -> " + reason);
                return MessageEnvelope.notFound(req, reason);
            }

            String currentStatus = (current.getStatus() != null) ? current.getStatus().getDbValue() : "Unknown";
            String reason;
            if (targetStatus == EquipmentStatus.RESERVED && current.getStatus() != EquipmentStatus.AVAILABLE) {
                reason = "Equipment #" + body.equipmentId() + " is already " + currentStatus
                        + " (current v" + current.getVersion() + ")";
            } else {
                reason = "Version conflict on equipment #" + body.equipmentId()
                        + " (expected v" + body.expectedVersion()
                        + ", current v" + current.getVersion() + ")";
            }

            log("[CONFLICT] " + clientId + " blocked on equipment #" + body.equipmentId() + " -> " + reason);
            return MessageEnvelope.conflict(req, reason);
        } catch (Exception ex) {
            log("[DB ERROR] " + clientId + " -> updateEquipmentWithLock failed: " + ex.getMessage());
            return MessageEnvelope.error(req, "Database error while updating equipment");
        }
    }

    private EquipmentDTO toDto(Equipment equipment) {
        String type = (equipment.getEquipmentType() != null)
                ? equipment.getEquipmentType().getDbValue()
                : "";
        String status = (equipment.getStatus() != null)
                ? equipment.getStatus().getDbValue()
                : "";
        return new EquipmentDTO(
                equipment.getResourceId(),
                type,
                status,
                equipment.getCurrentStationId(),
                equipment.getEngineHours(),
                equipment.getLastStatusUpdate(),
                equipment.getVersion()
        );
    }

    @Override
    protected void onClientConnected(String clientId, ConnectionToClient client) {
        InetAddress addr = client.getInetAddress();
        String ip = (addr != null) ? addr.getHostAddress() : "Unknown";
        String host = (addr != null) ? addr.getHostName() : "Unknown";

        ClientConnectionInfo info = new ClientConnectionInfo(clientId, ip, host, "CONNECTED");
        clientHistory.put(clientId, info);
        log("[CONNECTED] " + clientId + " | IP: " + ip + " | Host: " + host);
        notifyClientListener(info);
    }

    @Override
    protected void onClientDisconnected(String clientId, ConnectionToClient client, String reason) {
        // Use cached IP/host because ConnectionToClient clears the socket before this callback runs
        ClientConnectionInfo prev = clientHistory.get(clientId);
        String ip = (prev != null) ? prev.ipAddress() : "Unknown";
        String host = (prev != null) ? prev.hostName() : "Unknown";

        ClientConnectionInfo info = new ClientConnectionInfo(clientId, ip, host, "DISCONNECTED");
        clientHistory.put(clientId, info);
        log("[DISCONNECTED] " + clientId + " | IP: " + ip + " | Reason: " + reason);
        notifyClientListener(info);
    }

    private void log(String message) {
        String line = "[" + LocalTime.now().format(TIME_FMT) + "] " + message;
        System.out.println(line);
        Consumer<String> listener = this.onLog;
        if (listener != null) {
            listener.accept(line);
        }
    }

    private void notifyClientListener(ClientConnectionInfo info) {
        Consumer<ClientConnectionInfo> listener = this.onClientStatusChanged;
        if (listener != null) {
            listener.accept(info);
        }
    }






    @Override
    protected void serverStarted() {
        log("[SERVER] CrisisSyncServer is listening on port " + getPort());
    }

    @Override
    protected void serverStopped() {
        log("[SERVER] CrisisSyncServer stopped listening.");
    }

    public static void main(String[] args) {
        int port = args.length > 0 ? Integer.parseInt(args[0]) : DEFAULT_PORT;
        IResourceDAO dao = new JdbcResourceDAO();

        try {
            int count = dao.findAllEquipment().size();
            System.out.println("[DB] Connected to MySQL successfully (equipment rows loaded: " + count + ")");
        } catch (Exception ex) {
            System.err.println("[DB] ERROR: Could not connect to MySQL (" + DBConnectionManager.getUrl() + ")");
            System.err.println("[DB] Check that MySQL is running, the crisissync_proto schema exists, and DB credentials are correct.");
            System.err.println("[DB] Details: " + ex.getMessage());
            return;
        }

        CrisisSyncServer server = new CrisisSyncServer(port, dao);
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            try {
                server.close();
            } catch (Exception ignored) {
            }
        }));

        try {
            server.listen();
        } catch (Exception ex) {
            System.err.println("[SERVER] Failed to start on port " + port + ": " + ex.getMessage());
            System.err.println("[SERVER] Tip: If port " + port + " is already in use, click Stop on any previous server run.");
        }
    }
}
