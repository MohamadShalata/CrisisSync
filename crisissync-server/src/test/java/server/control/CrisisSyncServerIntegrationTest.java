package server.control;

import common.entity.Equipment;
import common.entity.EquipmentDTO;
import common.entity.EquipmentStatus;
import common.protocol.CrisisAction;
import common.protocol.UpdateEquipmentRequest;
import il.ac.braude.ocsfplus.client.EnhancedClient;
import il.ac.braude.ocsfplus.protocol.MessageEnvelope;
import il.ac.braude.ocsfplus.protocol.ResponseStatus;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import server.dao.DBConnectionManager;
import server.dao.IResourceDAO;
import server.dao.JdbcResourceDAO;

import java.sql.Connection;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * End-to-End Integration & Concurrency Test Suite (crisissync-server).
 * Tests the real CrisisSyncServer, LogisticsController, JdbcResourceDAO, and MySQL database.
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class CrisisSyncServerIntegrationTest {

    private static final int TEST_PORT = 5566;
    private static IResourceDAO resourceDAO;
    private static CrisisSyncServer server;

    @BeforeAll
    static void startServer() throws Exception {
        resourceDAO = new JdbcResourceDAO();
        LogisticsController logisticsController = new LogisticsController(resourceDAO);
        server = new CrisisSyncServer(TEST_PORT, logisticsController);
        server.listen();
        Thread.sleep(150);
    }

    @BeforeEach
    void resetDatabase() throws Exception {
        try (Connection conn = DBConnectionManager.getConnection();
             Statement stmt = conn.createStatement()) {
            stmt.executeUpdate("DELETE FROM Equipment");
            stmt.executeUpdate("""
                    INSERT INTO Equipment
                        (equipment_id, equipment_type, status, current_station_id, engine_hours, last_status_update, version)
                    VALUES
                        (101, 'Ambulance', 'Available', 1, 420, NOW(), 1),
                        (102, 'FireTruck', 'Available', 1, 890, NOW(), 1),
                        (103, 'Bulldozer', 'OutOfService', 2, 1540, NOW(), 1),
                        (104, 'Decontamination Tent', 'Available', 3, 110, NOW(), 1),
                        (105, 'Generator', 'Reserved', 2, 630, NOW(), 1)
                    """);
        }
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @Test
    @Order(1)
    @SuppressWarnings("unchecked")
    void test01_getAllAndFilterEquipmentWork() throws Exception {
        EnhancedClient client = new EnhancedClient("localhost", TEST_PORT);
        try {
            client.connect();

            MessageEnvelope allResp = client.sendRequestSync(CrisisAction.GET_ALL_EQUIPMENT, null, 5);
            assertEquals(ResponseStatus.OK, allResp.getStatus(), "GET_ALL_EQUIPMENT should succeed");
            ArrayList<EquipmentDTO> allItems = allResp.payloadAs(ArrayList.class);
            assertNotNull(allItems);
            assertEquals(5, allItems.size(), "Equipment table should contain 5 seed items");
            assertEquals(101, allItems.get(0).equipmentId());
            assertEquals(1, allItems.get(0).version());

            MessageEnvelope filterResp = client.sendRequestSync(CrisisAction.FILTER_EQUIPMENT, "Available", 5);
            assertEquals(ResponseStatus.OK, filterResp.getStatus(), "FILTER_EQUIPMENT should succeed");
            ArrayList<EquipmentDTO> availableItems = filterResp.payloadAs(ArrayList.class);
            assertNotNull(availableItems);
            assertEquals(3, availableItems.size(), "Expected 3 Available items (101, 102, 104)");
        } finally {
            client.disconnect();
        }
    }

    @Test
    @Order(2)
    void test02_reserveAndReleaseEquipmentFlow() throws Exception {
        EnhancedClient client = new EnhancedClient("localhost", TEST_PORT);
        try {
            client.connect();

            MessageEnvelope reserveResp = client.sendRequestSync(
                    CrisisAction.UPDATE_EQUIPMENT,
                    new UpdateEquipmentRequest(101, "Reserved", 2, 1),
                    5
            );
            assertEquals(ResponseStatus.OK, reserveResp.getStatus(),
                    "Reserving #101 should return OK. Actual error: " + reserveResp.getErrorMessage());
            EquipmentDTO reserved = reserveResp.payloadAs(EquipmentDTO.class);
            assertEquals("Reserved", reserved.status());
            assertEquals(2, reserved.currentStationId());
            assertEquals(2, reserved.version(), "Version must increment from 1 to 2");

            MessageEnvelope releaseResp = client.sendRequestSync(
                    CrisisAction.UPDATE_EQUIPMENT,
                    new UpdateEquipmentRequest(101, "Available", 1, 2),
                    5
            );
            assertEquals(ResponseStatus.OK, releaseResp.getStatus(),
                    "Releasing #101 should return OK. Actual error: " + releaseResp.getErrorMessage());
            EquipmentDTO released = releaseResp.payloadAs(EquipmentDTO.class);
            assertEquals("Available", released.status());
            assertEquals(1, released.currentStationId());
            assertEquals(3, released.version(), "Version must increment from 2 to 3");
        } finally {
            client.disconnect();
        }
    }

    @Test
    @Order(3)
    void test03_serverPushBroadcastAndDisconnectCleanup() throws Exception {
        EnhancedClient client1 = new EnhancedClient("localhost", TEST_PORT);
        EnhancedClient client2 = new EnhancedClient("localhost", TEST_PORT);

        CompletableFuture<EquipmentDTO> client2Push = new CompletableFuture<>();
        client2.onPush(CrisisAction.EQUIPMENT_UPDATED, env ->
                client2Push.complete(env.payloadAs(EquipmentDTO.class)));

        try {
            client1.connect();
            client2.connect();

            long connectDeadline = System.currentTimeMillis() + 2000;
            while (System.currentTimeMillis() < connectDeadline
                    && server.getSessionManager().getConnectedCount() != 2) {
                Thread.sleep(50);
            }
            assertEquals(2, server.getSessionManager().getConnectedCount(),
                    "Server should track 2 connected clients");

            MessageEnvelope updateResp = client1.sendRequestSync(
                    CrisisAction.UPDATE_EQUIPMENT,
                    new UpdateEquipmentRequest(101, "Reserved", 4, 1),
                    5
            );
            assertEquals(ResponseStatus.OK, updateResp.getStatus());

            EquipmentDTO pushedItem = client2Push.get(3, TimeUnit.SECONDS);
            assertEquals(101, pushedItem.equipmentId());
            assertEquals("Reserved", pushedItem.status());
            assertEquals(4, pushedItem.currentStationId());
            assertEquals(2, pushedItem.version());

            client2.disconnect();
            assertFalse(client2.isConnected(), "Client 2 must be disconnected after disconnect()");

            long disconnectDeadline = System.currentTimeMillis() + 2000;
            while (System.currentTimeMillis() < disconnectDeadline
                    && server.getSessionManager().getConnectedCount() != 1) {
                Thread.sleep(50);
            }
            assertEquals(1, server.getSessionManager().getConnectedCount(),
                    "Disconnected client must be removed automatically from active sessions");
        } finally {
            client1.disconnect();
            client2.disconnect();
        }
    }

    @Test
    @Order(4)
    void test04_transactionalLockingPreventsRaceCondition() throws Exception {
        int concurrentClients = 10;
        List<EnhancedClient> clients = new ArrayList<>();
        ExecutorService pool = Executors.newFixedThreadPool(concurrentClients);
        CountDownLatch readyLatch = new CountDownLatch(concurrentClients);
        CountDownLatch startGate = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(concurrentClients);

        AtomicInteger okCount = new AtomicInteger(0);
        AtomicInteger conflictCount = new AtomicInteger(0);
        AtomicInteger errorCount = new AtomicInteger(0);

        try {
            for (int i = 0; i < concurrentClients; i++) {
                EnhancedClient c = new EnhancedClient("localhost", TEST_PORT);
                c.connect();
                clients.add(c);
            }

            for (int i = 0; i < concurrentClients; i++) {
                final int targetStation = i + 2;
                final EnhancedClient c = clients.get(i);
                pool.submit(() -> {
                    try {
                        readyLatch.countDown();
                        startGate.await();
                        MessageEnvelope resp = c.sendRequestSync(
                                CrisisAction.UPDATE_EQUIPMENT,
                                new UpdateEquipmentRequest(101, "Reserved", targetStation, 1),
                                5
                        );
                        if (resp.getStatus() == ResponseStatus.OK) {
                            okCount.incrementAndGet();
                        } else if (resp.getStatus() == ResponseStatus.CONFLICT) {
                            conflictCount.incrementAndGet();
                        } else {
                            errorCount.incrementAndGet();
                        }
                    } catch (Exception ex) {
                        errorCount.incrementAndGet();
                    } finally {
                        doneLatch.countDown();
                    }
                });
            }

            assertTrue(readyLatch.await(5, TimeUnit.SECONDS), "All clients should be ready");
            startGate.countDown();
            assertTrue(doneLatch.await(15, TimeUnit.SECONDS), "All concurrent requests should finish");

            assertEquals(0, errorCount.get(), "No unexpected errors should occur");
            assertEquals(1, okCount.get(),
                    "RACE CONDITION DETECTED! Expected exactly 1 winner, but " + okCount.get() + " clients succeeded!");
            assertEquals(concurrentClients - 1, conflictCount.get(),
                    "All remaining 9 clients must receive ResponseStatus.CONFLICT");

            Optional<Equipment> finalEquipment = resourceDAO.findEquipmentById(101);
            assertTrue(finalEquipment.isPresent());
            assertEquals(EquipmentStatus.RESERVED, finalEquipment.get().getStatus());
            assertEquals(2, finalEquipment.get().getVersion(),
                    "Equipment version in MySQL must be incremented exactly once (1 -> 2)");
        } finally {
            pool.shutdownNow();
            for (EnhancedClient c : clients) {
                c.disconnect();
            }
        }
    }

    @Test
    @Order(5)
    void test05_outOfServiceAndStaleVersionRequestsAreBlocked() throws Exception {
        EnhancedClient client1 = new EnhancedClient("localhost", TEST_PORT);
        EnhancedClient client2 = new EnhancedClient("localhost", TEST_PORT);
        try {
            client1.connect();
            client2.connect();

            // 1. OutOfService item (#103) cannot be reserved
            MessageEnvelope brokenResp = client1.sendRequestSync(
                    CrisisAction.UPDATE_EQUIPMENT,
                    new UpdateEquipmentRequest(103, "Reserved", 4, 1),
                    5
            );
            assertEquals(ResponseStatus.CONFLICT, brokenResp.getStatus(),
                    "OutOfService equipment must NOT be reservable");

            Optional<Equipment> brokenItem = resourceDAO.findEquipmentById(103);
            assertTrue(brokenItem.isPresent());
            assertEquals(EquipmentStatus.OUT_OF_SERVICE, brokenItem.get().getStatus());
            assertEquals(1, brokenItem.get().getVersion());

            // 2. Stale version update on #101 must be rejected with CONFLICT
            MessageEnvelope winnerResp = client1.sendRequestSync(
                    CrisisAction.UPDATE_EQUIPMENT,
                    new UpdateEquipmentRequest(101, "Reserved", 2, 1),
                    5
            );
            assertEquals(ResponseStatus.OK, winnerResp.getStatus());

            MessageEnvelope staleResp = client2.sendRequestSync(
                    CrisisAction.UPDATE_EQUIPMENT,
                    new UpdateEquipmentRequest(101, "OutOfService", 3, 1),
                    5
            );
            assertEquals(ResponseStatus.CONFLICT, staleResp.getStatus(),
                    "Client sending stale version 1 must receive CONFLICT");

            Optional<Equipment> item101 = resourceDAO.findEquipmentById(101);
            assertTrue(item101.isPresent());
            assertEquals(EquipmentStatus.RESERVED, item101.get().getStatus());
            assertEquals(2, item101.get().getVersion());
        } finally {
            client1.disconnect();
            client2.disconnect();
        }
    }
}