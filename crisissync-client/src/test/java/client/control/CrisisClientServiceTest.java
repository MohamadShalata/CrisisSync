package client.control;

import common.entity.EquipmentDTO;
import common.protocol.CrisisAction;
import common.protocol.UpdateEquipmentRequest;
import il.ac.braude.ocsfplus.protocol.MessageEnvelope;
import il.ac.braude.ocsfplus.server.EnhancedServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Isolated Layer 3 tests for CrisisClientService using an in-memory EnhancedServer stub.
 * No MySQL database and no running CrisisSyncServer instance are required.
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class CrisisClientServiceTest {

    private static final LocalDateTime SAMPLE_TIME = LocalDateTime.of(2026, 12, 14, 12, 0);
    private static final EquipmentDTO AMBULANCE_V1 =
            new EquipmentDTO(101, "Ambulance", "Available", 1, 420, SAMPLE_TIME, 1);
    private static final EquipmentDTO BULLDOZER_V1 =
            new EquipmentDTO(103, "Bulldozer", "OutOfService", 2, 1540, SAMPLE_TIME, 1);

    private EnhancedServer stubServer;
    private CrisisClientService service;

    /**
     * Starts the in-memory stub server and connects a fresh CrisisClientService to it.
     */
    private void startAndConnect(int port, EnhancedServer server) throws Exception {
        this.stubServer = server;
        this.stubServer.listen();
        Thread.sleep(100);
        this.service = new CrisisClientService("localhost", port);
        this.service.connect();
    }

    @AfterEach
    void tearDown() {
        if (service != null) {
            service.disconnect();
            service = null;
        }
        if (stubServer != null) {
            try {
                stubServer.close();
            } catch (Exception ignored) {
            }
            stubServer = null;
        }
    }

    /**
     * Unpacks EquipmentUpdateResult by position (Java 25 record pattern)
     * so this test compiles regardless of the record's exact accessor method names.
     */
    private record ParsedResult(boolean success, boolean conflict, String message, EquipmentDTO equipment) {
    }

    private static ParsedResult unpack(EquipmentUpdateResult result) {
        assertNotNull(result, "EquipmentUpdateResult must not be null");
        return switch (result) {
            case EquipmentUpdateResult(var success, var conflict, var message, var equipment) ->
                    new ParsedResult(success, conflict, message, equipment);
        };
    }

    @Test
    @Order(1)
    void test01_getAllPushListenerAndCleanDisconnectWork() throws Exception {
        int port = 5581;
        EnhancedServer server = new EnhancedServer(port) {
            {
                registerHandler(CrisisAction.GET_ALL_EQUIPMENT, (req, client) ->
                        MessageEnvelope.ok(req, MessageEnvelope.serializableList(List.of(AMBULANCE_V1)))
                );
                registerHandler(CrisisAction.UPDATE_EQUIPMENT, (req, client) -> {
                    UpdateEquipmentRequest r = req.payloadAs(UpdateEquipmentRequest.class);
                    EquipmentDTO updated = new EquipmentDTO(
                            r.equipmentId(), "Ambulance", r.newStatus(),
                            r.newStationId(), 420, SAMPLE_TIME, r.expectedVersion() + 1
                    );
                    getSessionManager().broadcast(MessageEnvelope.push(CrisisAction.EQUIPMENT_UPDATED, updated));
                    return MessageEnvelope.ok(req, updated);
                });
            }
        };

        startAndConnect(port, server);

        CompletableFuture<EquipmentDTO> pushReceived = new CompletableFuture<>();
        service.setOnEquipmentUpdated(pushReceived::complete);

        // 1. Read all equipment
        List<EquipmentDTO> items = service.getAllEquipment().get(3, TimeUnit.SECONDS);
        assertEquals(1, items.size());
        assertEquals(101, items.get(0).equipmentId());
        assertEquals("Available", items.get(0).status());

        // 2. Update equipment and verify both the direct reply and the broadcast push
        ParsedResult res = unpack(service.updateEquipment(101, "Reserved", 2, 1).get(3, TimeUnit.SECONDS));
        assertTrue(res.success(), "Expected update to succeed");
        assertFalse(res.conflict(), "Successful update must not be marked as conflict");
        assertNotNull(res.equipment());
        assertEquals(2, res.equipment().version());

        EquipmentDTO pushed = pushReceived.get(3, TimeUnit.SECONDS);
        assertEquals(101, pushed.equipmentId());
        assertEquals("Reserved", pushed.status());
        assertEquals(2, pushed.currentStationId());
        assertEquals(2, pushed.version());

        // 3. Clean disconnect
        service.disconnect();
        assertFalse(service.isConnected(), "disconnect() must close the client connection cleanly");
    }

    @Test
    @Order(2)
    void test02_asyncGatewayMethodsDoNotBlockCallerThread() throws Exception {
        int port = 5582;
        EnhancedServer slowServer = new EnhancedServer(port) {
            {
                registerHandler(CrisisAction.GET_ALL_EQUIPMENT, (req, client) -> {
                    Thread.sleep(250); // Simulates network / DB latency
                    return MessageEnvelope.ok(req, MessageEnvelope.serializableList(List.of(AMBULANCE_V1)));
                });
                registerHandler(CrisisAction.FILTER_EQUIPMENT, (req, client) -> {
                    Thread.sleep(250); // Simulates network / DB latency
                    return MessageEnvelope.ok(req, MessageEnvelope.serializableList(List.of(AMBULANCE_V1)));
                });
                registerHandler(CrisisAction.UPDATE_EQUIPMENT, (req, client) -> {
                    Thread.sleep(250); // Simulates network / DB latency
                    UpdateEquipmentRequest r = req.payloadAs(UpdateEquipmentRequest.class);
                    EquipmentDTO updated = new EquipmentDTO(
                            r.equipmentId(), "Ambulance", r.newStatus(),
                            r.newStationId(), 420, SAMPLE_TIME, r.expectedVersion() + 1
                    );
                    return MessageEnvelope.ok(req, updated);
                });
            }
        };

        startAndConnect(port, slowServer);

        long startAll = System.currentTimeMillis();
        CompletableFuture<List<EquipmentDTO>> allFuture = service.getAllEquipment();
        long allElapsed = System.currentTimeMillis() - startAll;
        assertTrue(allElapsed < 120,
                "UI FREEZE DETECTED! getAllEquipment blocked caller thread for " + allElapsed + " ms.");
        assertEquals(1, allFuture.get(3, TimeUnit.SECONDS).size());

        long startFilter = System.currentTimeMillis();
        CompletableFuture<List<EquipmentDTO>> filterFuture = service.filterEquipment("Available");
        long filterElapsed = System.currentTimeMillis() - startFilter;
        assertTrue(filterElapsed < 120,
                "UI FREEZE DETECTED! filterEquipment blocked caller thread for " + filterElapsed + " ms.");
        assertEquals("Available", filterFuture.get(3, TimeUnit.SECONDS).get(0).status());

        long startUpdate = System.currentTimeMillis();
        CompletableFuture<EquipmentUpdateResult> updateFuture = service.updateEquipment(101, "Reserved", 2, 1);
        long updateElapsed = System.currentTimeMillis() - startUpdate;
        assertTrue(updateElapsed < 120,
                "UI FREEZE DETECTED! updateEquipment blocked caller thread for " + updateElapsed + " ms.");
        ParsedResult updated = unpack(updateFuture.get(3, TimeUnit.SECONDS));
        assertTrue(updated.success());
        assertEquals("Reserved", updated.equipment().status());
    }

    @Test
    @Order(3)
    void test03_filterEquipmentRoutesAllAndTrimsStatus() throws Exception {
        int port = 5583;
        AtomicInteger getAllCalls = new AtomicInteger(0);
        AtomicReference<String> receivedFilter = new AtomicReference<>();

        EnhancedServer server = new EnhancedServer(port) {
            {
                registerHandler(CrisisAction.GET_ALL_EQUIPMENT, (req, client) -> {
                    getAllCalls.incrementAndGet();
                    return MessageEnvelope.ok(req, MessageEnvelope.serializableList(List.of(AMBULANCE_V1, BULLDOZER_V1)));
                });
                registerHandler(CrisisAction.FILTER_EQUIPMENT, (req, client) -> {
                    receivedFilter.set(req.payloadAs(String.class));
                    return MessageEnvelope.ok(req, MessageEnvelope.serializableList(List.of(AMBULANCE_V1)));
                });
            }
        };

        startAndConnect(port, server);

        // "All", blank, and null route to GET_ALL_EQUIPMENT
        assertEquals(2, service.filterEquipment("All").get(3, TimeUnit.SECONDS).size());
        assertEquals(2, service.filterEquipment("   ").get(3, TimeUnit.SECONDS).size());
        assertEquals(2, service.filterEquipment(null).get(3, TimeUnit.SECONDS).size());
        assertEquals(3, getAllCalls.get());

        // Specific status is trimmed and sent via FILTER_EQUIPMENT
        List<EquipmentDTO> available = service.filterEquipment("  Available  ").get(3, TimeUnit.SECONDS);
        assertEquals("Available", receivedFilter.get());
        assertEquals(1, available.size());
        assertEquals(101, available.get(0).equipmentId());
    }

    @Test
    @Order(4)
    void test04_handlesConflictBadRequestAndServerDisconnect() throws Exception {
        int port = 5584;
        EnhancedServer server = new EnhancedServer(port) {
            {
                registerHandler(CrisisAction.UPDATE_EQUIPMENT, (req, client) -> {
                    UpdateEquipmentRequest r = req.payloadAs(UpdateEquipmentRequest.class);
                    if (r.newStationId() <= 0) {
                        return MessageEnvelope.badRequest(req, "Invalid station ID");
                    }
                    return MessageEnvelope.conflict(req, "Equipment #101 is already Reserved (Version 2)");
                });
            }
        };

        startAndConnect(port, server);

        // 1. Optimistic locking CONFLICT response
        ParsedResult conflictRes = unpack(service.updateEquipment(101, "Reserved", 3, 1).get(3, TimeUnit.SECONDS));
        assertFalse(conflictRes.success());
        assertTrue(conflictRes.conflict(), "CONFLICT response must set conflict flag to true");
        assertTrue(conflictRes.message().contains("already Reserved"));

        // 2. Non-conflict server error (BAD_REQUEST)
        ParsedResult badReqRes = unpack(service.updateEquipment(101, "Reserved", -1, 1).get(3, TimeUnit.SECONDS));
        assertFalse(badReqRes.success());
        assertFalse(badReqRes.conflict(), "BAD_REQUEST must not be flagged as conflict");
        assertTrue(badReqRes.message().contains("Invalid station ID"));

        // 3. Unexpected server shutdown notifies disconnect listener
        CountDownLatch disconnectedLatch = new CountDownLatch(1);
        service.setOnDisconnected(reason -> disconnectedLatch.countDown());
        server.close();
        assertTrue(disconnectedLatch.await(3, TimeUnit.SECONDS),
                "Disconnect callback must fire when the server closes");
    }
}