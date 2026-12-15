package client.control;

import common.entity.EquipmentDTO;
import common.protocol.CrisisAction;
import common.protocol.UpdateEquipmentRequest;
import il.ac.braude.ocsfplus.client.EnhancedClient;
import il.ac.braude.ocsfplus.protocol.MessageEnvelope;
import il.ac.braude.ocsfplus.protocol.ResponseStatus;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Client-side ECB controller managing OCSF communication and real-time Server Push callbacks.
 */
public class CrisisClientService {

    private final String host;
    private final int port;
    private final EnhancedClient client;

    private volatile Consumer<EquipmentDTO> onEquipmentUpdated;

    public CrisisClientService(String host, int port) {
        this.host = host;
        this.port = port;
        this.client = new EnhancedClient(host, port);

        this.client.onPush(CrisisAction.EQUIPMENT_UPDATED, this::handleEquipmentUpdated);
    }

    public String getHost() {
        return host;
    }

    public int getPort() {
        return port;
    }

    public void connect() throws IOException {
        client.connect();
    }

    public CompletableFuture<Void> connectAsync(long timeoutSeconds) {

        CompletableFuture<Void> connectionFuture =
                new CompletableFuture<>();

        Thread connectionThread = new Thread(() -> {
            try {
                connect();

                // If the attempt has already expired,
                // close the late connection.
                if (!connectionFuture.complete(null)) {
                    disconnect();
                }

            } catch (IOException | RuntimeException e) {
                disconnect();
                connectionFuture.completeExceptionally(e);
            }
        }, "CrisisSync-Connection");

        connectionFuture.orTimeout(timeoutSeconds, TimeUnit.SECONDS);

        connectionThread.setDaemon(true);
        connectionThread.start();

        return connectionFuture;
    }

    public void disconnect() {
        client.disconnect();
    }

    public boolean isConnected() {
        return client.isConnected();
    }

    public void setOnDisconnected(Consumer<String> callback) {
        client.setOnDisconnected(callback);
    }

    public void setOnEquipmentUpdated(Consumer<EquipmentDTO> callback) {
        this.onEquipmentUpdated = callback;
    }

    public CompletableFuture<List<EquipmentDTO>> getAllEquipment() {
        return client.sendRequest(CrisisAction.GET_ALL_EQUIPMENT, null)
                .thenApply(this::extractEquipmentList);
    }

    public CompletableFuture<List<EquipmentDTO>> filterEquipment(String statusFilter) {
        String filterPayload = (statusFilter == null || statusFilter.isBlank()) ? "All" : statusFilter.trim();
        if ("All".equalsIgnoreCase(filterPayload)) {
            return getAllEquipment();
        }
        return client.sendRequest(CrisisAction.FILTER_EQUIPMENT, filterPayload)
                .thenApply(this::extractEquipmentList);
    }

    public CompletableFuture<EquipmentUpdateResult> updateEquipment(
            int equipmentId,
            String newStatus,
            int newStationId,
            int expectedVersion) {

        UpdateEquipmentRequest request = new UpdateEquipmentRequest(
                equipmentId,
                newStatus,
                newStationId,
                expectedVersion
        );

        return client.sendRequest(CrisisAction.UPDATE_EQUIPMENT, request)
                .thenApply(response -> {
                    EquipmentDTO dto = (response.getPayload() instanceof EquipmentDTO eq) ? eq : null;
                    if (response.isOk()) {
                        return new EquipmentUpdateResult(
                                true,
                                false,
                                "Equipment #" + equipmentId + " updated successfully.",
                                dto
                        );
                    }
                    if (response.getStatus() == ResponseStatus.CONFLICT) {
                        String reason = response.getErrorMessage() != null
                                ? response.getErrorMessage()
                                : "Equipment was modified or reserved by another workstation.";
                        return new EquipmentUpdateResult(false, true, reason, dto);
                    }
                    String err = response.getErrorMessage() != null
                            ? response.getErrorMessage()
                            : "Unexpected server error (" + response.getStatus() + ").";
                    return new EquipmentUpdateResult(false, false, err, dto);
                });
    }

    private List<EquipmentDTO> extractEquipmentList(MessageEnvelope response) {
        if (!response.isOk()) {
            throw new IllegalStateException(
                    response.getErrorMessage() != null ? response.getErrorMessage() : "Server request failed."
            );
        }
        if (!(response.getPayload() instanceof List<?> items)) {
            throw new IllegalStateException("Invalid equipment list payload from server.");
        }

        List<EquipmentDTO> equipmentList = new ArrayList<>(items.size());
        for (Object item : items) {
            if (item instanceof EquipmentDTO equipment) {
                equipmentList.add(equipment);
            } else {
                throw new IllegalStateException("Unexpected item type in equipment payload.");
            }
        }
        return equipmentList;
    }

    private void handleEquipmentUpdated(MessageEnvelope notification) {
        if (!(notification.getPayload() instanceof EquipmentDTO equipment)) {
            System.err.println("[PUSH] Ignored invalid equipment update payload.");
            return;
        }

        System.out.println("[PUSH] Received live update for Equipment #"
                + equipment.equipmentId() + " (Version " + equipment.version() + ")");

        Consumer<EquipmentDTO> callback = onEquipmentUpdated;
        if (callback != null) {
            callback.accept(equipment);
        }
    }
}
