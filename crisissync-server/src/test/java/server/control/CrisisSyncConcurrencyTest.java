package server.control;

import common.entity.Equipment;
import common.entity.EquipmentDTO;
import common.entity.EquipmentStatus;
import common.entity.EquipmentType;
import common.entity.Resource;
import common.protocol.CrisisAction;
import common.protocol.UpdateEquipmentRequest;
import il.ac.braude.ocsfplus.client.EnhancedClient;
import il.ac.braude.ocsfplus.protocol.MessageEnvelope;
import il.ac.braude.ocsfplus.protocol.ResponseStatus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import server.dao.IResourceDAO;

import java.net.ServerSocket;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Automated 4-Workstation Integration & Concurrency Test (1 OCSF Server + 3 Concurrent OCSF Clients).
 * Verifies backwards-safe enum parsing, READ/FILTER queries, OutOfService reservation blocking,
 * atomic Optimistic Locking under a simultaneous 3-client race condition, and real-time Server Push broadcasts.
 */
class CrisisSyncConcurrencyTest {

    private int port;
    private InMemoryEquipmentDAO mockDao;
    private CrisisSyncServer server;
    private final List<EnhancedClient> clients = new ArrayList<>();
    private final List<String> auditEvents = new CopyOnWriteArrayList<>();
    private final List<ClientConnectionInfo> clientStates = new CopyOnWriteArrayList<>();

    @BeforeEach
    void setUp() throws Exception {
        try (ServerSocket socket = new ServerSocket(0)) {
            port = socket.getLocalPort();
        }
        mockDao = new InMemoryEquipmentDAO();
        server = new CrisisSyncServer(port, mockDao);
        server.setOnAuditLog(auditEvents::add);
        server.setOnClientStateChanged(clientStates::add);
        server.listen();
    }

    @AfterEach
    void tearDown() throws Exception {
        for (EnhancedClient c : clients) {
            c.disconnect();
        }
        if (server != null) {
            server.close();
        }
    }

    @Test
    void testBackwardsSafeEquipmentTypeParsing() {
        assertEquals(EquipmentType.DECONTAMINATION_TENT, EquipmentType.fromDbValue("Decontamination Tent"));
        assertEquals(EquipmentType.DECONTAMINATION_TENT, EquipmentType.fromDbValue("DecontaminationTent"));
        assertEquals(EquipmentType.DECONTAMINATION_TENT, EquipmentType.fromDbValue("DECONTAMINATION_TENT"));
        assertEquals("Decontamination Tent", EquipmentType.DECONTAMINATION_TENT.getDbValue());
    }

    @Test
    void testThreeClientRaceConditionAndBroadcastSync() throws Exception {
        CountDownLatch pushLatch1 = new CountDownLatch(1);
        CountDownLatch pushLatch2 = new CountDownLatch(1);
        CountDownLatch pushLatch3 = new CountDownLatch(1);

        List<EquipmentDTO> pushes1 = new CopyOnWriteArrayList<>();
        List<EquipmentDTO> pushes2 = new CopyOnWriteArrayList<>();
        List<EquipmentDTO> pushes3 = new CopyOnWriteArrayList<>();

        EnhancedClient c1 = connectNewClient(pushes1, pushLatch1);
        EnhancedClient c2 = connectNewClient(pushes2, pushLatch2);
        EnhancedClient c3 = connectNewClient(pushes3, pushLatch3);

        // 1. Verify READ & FILTER operations
        MessageEnvelope allResp = c1.sendRequestSync(CrisisAction.GET_ALL_EQUIPMENT, null, 5);
        assertTrue(allResp.isOk());
        List<?> allItems = (List<?>) allResp.getPayload();
        assertEquals(5, allItems.size());

        MessageEnvelope availResp = c2.sendRequestSync(CrisisAction.FILTER_EQUIPMENT, "Available", 5);
        assertTrue(availResp.isOk());
        List<?> availItems = (List<?>) availResp.getPayload();
        assertEquals(3, availItems.size());

        // 2. Verify OutOfService item (103) CANNOT be reserved
        MessageEnvelope brokenReserve = c1.sendRequestSync(
                CrisisAction.UPDATE_EQUIPMENT,
                new UpdateEquipmentRequest(103, "Reserved", 4, 1),
                5
        );
        assertEquals(ResponseStatus.CONFLICT, brokenReserve.getStatus());

        // 3. Simultaneous 3-Client Race Condition on Equipment 101 (Available, version 1)
        CountDownLatch readyLatch = new CountDownLatch(3);
        CountDownLatch fireLatch = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(3);

        try {
            Future<MessageEnvelope> f1 = pool.submit(() -> {
                readyLatch.countDown();
                fireLatch.await();
                return c1.sendRequestSync(
                        CrisisAction.UPDATE_EQUIPMENT,
                        new UpdateEquipmentRequest(101, "Reserved", 2, 1),
                        5
                );
            });
            Future<MessageEnvelope> f2 = pool.submit(() -> {
                readyLatch.countDown();
                fireLatch.await();
                return c2.sendRequestSync(
                        CrisisAction.UPDATE_EQUIPMENT,
                        new UpdateEquipmentRequest(101, "Reserved", 3, 1),
                        5
                );
            });
            Future<MessageEnvelope> f3 = pool.submit(() -> {
                readyLatch.countDown();
                fireLatch.await();
                return c3.sendRequestSync(
                        CrisisAction.UPDATE_EQUIPMENT,
                        new UpdateEquipmentRequest(101, "Reserved", 4, 1),
                        5
                );
            });

            assertTrue(readyLatch.await(3, TimeUnit.SECONDS));
            fireLatch.countDown();

            List<MessageEnvelope> results = List.of(f1.get(), f2.get(), f3.get());
            long winners = results.stream().filter(MessageEnvelope::isOk).count();
            long conflicts = results.stream().filter(r -> r.getStatus() == ResponseStatus.CONFLICT).count();

            assertEquals(1, winners, "Exactly 1 client must win the atomic optimistic lock");
            assertEquals(2, conflicts, "Exactly 2 clients must receive CONFLICT");
        } finally {
            pool.shutdownNow();
        }

        // 4. Verify all 3 clients received the live Server Push broadcast for item 101 (version 2)
        assertTrue(pushLatch1.await(3, TimeUnit.SECONDS));
        assertTrue(pushLatch2.await(3, TimeUnit.SECONDS));
        assertTrue(pushLatch3.await(3, TimeUnit.SECONDS));

        Equipment dbItem101 = mockDao.findEquipmentById(101).orElseThrow();
        assertEquals(EquipmentStatus.RESERVED, dbItem101.getStatus());
        assertEquals(2, dbItem101.getVersion());

        for (List<EquipmentDTO> receivedPushes : List.of(pushes1, pushes2, pushes3)) {
            EquipmentDTO latest101 = receivedPushes.stream()
                    .filter(dto -> dto.equipmentId() == 101 && dto.version() == 2)
                    .findFirst()
                    .orElse(null);
            assertNotNull(latest101, "Every client must receive the Version 2 push for Equipment #101");
            assertEquals("Reserved", latest101.status());
            assertEquals(dbItem101.getCurrentStationId(), latest101.currentStationId());
        }

        // 5. Verify releasing Reserved -> Available works cleanly with version = 2
        MessageEnvelope releaseResp = c1.sendRequestSync(
                CrisisAction.UPDATE_EQUIPMENT,
                new UpdateEquipmentRequest(101, "Available", 1, 2),
                5
        );
        assertTrue(releaseResp.isOk());
        assertEquals(EquipmentStatus.AVAILABLE, mockDao.findEquipmentById(101).orElseThrow().getStatus());
        assertEquals(3, mockDao.findEquipmentById(101).orElseThrow().getVersion());
    }

    private EnhancedClient connectNewClient(List<EquipmentDTO> pushCollector, CountDownLatch latch101v2) throws Exception {
        EnhancedClient client = new EnhancedClient("127.0.0.1", port);
        client.onPush(CrisisAction.EQUIPMENT_UPDATED, env -> {
            if (env.getPayload() instanceof EquipmentDTO dto) {
                pushCollector.add(dto);
                if (dto.equipmentId() == 101 && dto.version() == 2) {
                    latch101v2.countDown();
                }
            }
        });
        client.connect();
        clients.add(client);
        return client;
    }

    /**
     * Thread-safe in-memory DAO implementing the exact SQL Optimistic Locking transition rules of JdbcResourceDAO.
     */
    private static final class InMemoryEquipmentDAO implements IResourceDAO {
        private final Map<Integer, Equipment> store = new ConcurrentHashMap<>();

        InMemoryEquipmentDAO() {
            LocalDateTime now = LocalDateTime.now();
            store.put(101, new Equipment(101, EquipmentType.AMBULANCE, EquipmentStatus.AVAILABLE, 1, 420, now, 1));
            store.put(102, new Equipment(102, EquipmentType.FIRE_TRUCK, EquipmentStatus.AVAILABLE, 1, 890, now, 1));
            store.put(103, new Equipment(103, EquipmentType.BULLDOZER, EquipmentStatus.OUT_OF_SERVICE, 2, 1540, now, 1));
            store.put(104, new Equipment(104, EquipmentType.DECONTAMINATION_TENT, EquipmentStatus.AVAILABLE, 3, 110, now, 1));
            store.put(105, new Equipment(105, EquipmentType.GENERATOR, EquipmentStatus.RESERVED, 2, 630, now, 1));
        }

        @Override
        public synchronized List<Equipment> findAllEquipment() {
            return store.values().stream()
                    .sorted(Comparator.comparingInt(Equipment::getResourceId))
                    .map(this::copy)
                    .toList();
        }
        @Override
        public synchronized List<Equipment> findEquipmentByStatus(EquipmentStatus status) {
            if (status == null) {
                return findAllEquipment();
            }
            return store.values().stream()
                    .filter(e -> e.getStatus() == status)
                    .sorted(Comparator.comparingInt(Equipment::getResourceId))
                    .map(this::copy)
                    .toList();
        }

        @Override
        public synchronized Optional<Equipment> findEquipmentById(int id) {
            Equipment eq = store.get(id);
            return eq != null ? Optional.of(copy(eq)) : Optional.empty();
        }

        @Override
        public synchronized List<Resource> findAvailableResources() {
            return store.values().stream()
                    .filter(e -> e.getStatus() == EquipmentStatus.AVAILABLE)
                    .sorted(Comparator.comparingInt(Equipment::getResourceId))
                    .map(e -> (Resource) copy(e))
                    .toList();
        }

        @Override
        public boolean lockAndReservePackage(List<Integer> resourceIds, int taskId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public synchronized int updateEquipmentWithLock(int id, EquipmentStatus status, int stationId, int version) {
            Equipment current = store.get(id);
            if (current == null || current.getVersion() != version) {
                return 0;
            }
            if (status == EquipmentStatus.RESERVED && current.getStatus() != EquipmentStatus.AVAILABLE) {
                return 0;
            }
            store.put(id, new Equipment(
                    id,
                    current.getEquipmentType(),
                    status,
                    stationId,
                    current.getEngineHours(),
                    LocalDateTime.now(),
                    version + 1
            ));
            return 1;
        }

        @Override
        public void releaseOperationalResources(int taskId) {
            throw new UnsupportedOperationException();
        }

        private Equipment copy(Equipment eq) {
            return new Equipment(
                    eq.getResourceId(),
                    eq.getEquipmentType(),
                    eq.getStatus(),
                    eq.getCurrentStationId(),
                    eq.getEngineHours(),
                    eq.getLastStatusUpdate(),
                    eq.getVersion()
            );
        }
    }
}
