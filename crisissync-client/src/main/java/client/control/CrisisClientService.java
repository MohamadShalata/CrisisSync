package client.control;

import java.util.function.Consumer;
import il.ac.braude.ocsfplus.client.EnhancedClient;
import il.ac.braude.ocsfplus.protocol.MessageEnvelope;
import java.io.IOException;
import common.entity.EquipmentDTO;
import common.protocol.CrisisAction;
import common.protocol.UpdateEquipmentRequest;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;



public class CrisisClientService {

    private final EnhancedClient client;

    // Callback used to notify the controller about equipment updates.
    private volatile Consumer<EquipmentDTO> onEquipmentUpdated;

    public CrisisClientService(String host, int port) {
        client = new EnhancedClient(host, port);

        // Register a listener for equipment update notifications.
        client.onPush(
                CrisisAction.EQUIPMENT_UPDATED,
                // :: passes a method reference without executing it.
                // The method runs when an EQUIPMENT_UPDATED push arrives.
                this::handleEquipmentUpdated
        );
    }

    public void connect() throws IOException {
        client.connect();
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

    public void setOnEquipmentUpdated(
            Consumer<EquipmentDTO> callback) {

        this.onEquipmentUpdated = callback;
    }

    public CompletableFuture<List<EquipmentDTO>> getAllEquipment() {

        // Send a request to retrieve all equipment from the server
        return client.sendRequest(CrisisAction.GET_ALL_EQUIPMENT, null).thenApply(response -> {
                    // Check whether the server processed the request successfully
                    if (!response.isOk()) {
                        throw new IllegalStateException(
                                response.getErrorMessage()
                        );
                    }
                    // Validate that the response contains a list
                    if (!(response.getPayload() instanceof List<?> items)) {
                        throw new IllegalStateException(
                                "Invalid equipment response."
                        );
                    }

                    List<EquipmentDTO> equipmentList = new ArrayList<>();

                    // Convert the received items into a typed equipment list
                    for (Object item : items) {
                        if (item instanceof EquipmentDTO equipment) {
                            equipmentList.add(equipment);
                        } else {
                            throw new IllegalStateException(
                                    "Invalid equipment data."
                            );
                        }
                    }

                    return equipmentList;
                });
    }
    public CompletableFuture<MessageEnvelope> updateEquipment(
            int equipmentId,
            String newStatus,
            int newStationId,
            int expectedVersion) {

        // Create an equipment update request
        UpdateEquipmentRequest request = new UpdateEquipmentRequest(
                equipmentId,
                newStatus,
                newStationId,
                expectedVersion
        );

        // Send the update request asynchronously to the server
        return client.sendRequest(CrisisAction.UPDATE_EQUIPMENT,request);

    }

    private void handleEquipmentUpdated(MessageEnvelope notification) {

        // Validate the received notification payload.
        if (!(notification.getPayload() instanceof EquipmentDTO equipment)) {
            System.err.println("[PUSH] Invalid equipment update payload.");
            return;
        }

        // Log the received equipment update.
        System.out.println(
                "[PUSH] Received update for equipment " +
                        equipment.equipmentId() +
                        ", version: " + equipment.version()
        );

        // Retrieve the currently registered callback.
        Consumer<EquipmentDTO> callback = onEquipmentUpdated;

        // Notify the controller if a callback is registered.
        if (callback != null) {
            callback.accept(equipment);
        }
    }
}