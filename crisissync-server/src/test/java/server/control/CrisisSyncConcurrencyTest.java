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

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.net.ServerSocket;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
    private CountDownLatch persistenceReadyLatch;

    @BeforeEach
    void setUp() throws Exception {
        try (ServerSocket socket = new ServerSocket(0)) {
            port = socket.getLocalPort();
        }
        persistenceReadyLatch = new CountDownLatch(1);
        mockDao = new InMemoryEquipmentDAO();
        server = new CrisisSyncServer(port, new LogisticsController(mockDao));
        server.setOnAuditLog(entry -> {
            auditEvents.add(entry);
            if (entry.contains("Persistence layer verified and ready.")) {
                persistenceReadyLatch.countDown();
            }
        });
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
    void testServerUiAndServerControlStrictEcbIsolation() throws Exception {
        // 1. Wait for background OCSF listener startup hook to verify persistence via LogisticsController
        assertTrue(persistenceReadyLatch.await(2, TimeUnit.SECONDS),
                "CrisisSyncServer must emit persistence readiness through onAuditLog");
        assertTrue(mockDao.awaitConnectionVerified(2, TimeUnit.SECONDS),
                "CrisisSyncServer startup must verify persistence via LogisticsController -> IResourceDAO");

        // 2. Verify ServerMonitorController (server.boundary) exposes zero DB fields, DB actions, or DAO/SQL types
        Class<?> uiControllerClass = Class.forName("server.boundary.ServerMonitorController");
        Set<String> forbiddenUiFields = Set.of("dbUrlField", "dbUserField", "dbPasswordField", "testDbButton");
        for (Field field : uiControllerClass.getDeclaredFields()) {
            assertFalse(forbiddenUiFields.contains(field.getName()),
                    "Server UI must not contain DB field: " + field.getName());
            String typeName = field.getType().getName();
            assertFalse(typeName.startsWith("server.dao.") || typeName.startsWith("java.sql."),
                    "Server UI field must not reference DAO or SQL type: " + typeName);
        }

        Set<String> forbiddenUiMethods = Set.of("handleTestDatabase", "applyDatabaseSettings");
        for (Method method : uiControllerClass.getDeclaredMethods()) {
            assertFalse(forbiddenUiMethods.contains(method.getName()),
                    "Server UI must not contain DB method: " + method.getName());
        }

        // 3. Verify CrisisSyncServer (server.control) exposes zero DB pass-through methods or server.dao constructor/field coupling
        Set<String> forbiddenServerMethods = Set.of(
                "getDatabaseUrl", "getDatabaseUser", "getDatabasePassword",
                "configureDatabase", "verifyDatabaseConnection"
        );
        for (Method method : CrisisSyncServer.class.getDeclaredMethods()) {
            assertFalse(forbiddenServerMethods.contains(method.getName()),
                    "CrisisSyncServer must not expose static DB pass-through method: " + method.getName());
        }
        for (Constructor<?> ctor : CrisisSyncServer.class.getDeclaredConstructors()) {
            boolean usesDaoDirectly = Arrays.stream(ctor.getParameterTypes())
                    .anyMatch(param -> param.getName().startsWith("server.dao."));
            assertFalse(usesDaoDirectly,
                    "CrisisSyncServer constructors must delegate through server.control (LogisticsController), not server.dao");
        }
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
        private final CountDownLatch verifiedLatch = new CountDownLatch(1);

        InMemoryEquipmentDAO() {
            LocalDateTime now = LocalDateTime.now();
            store.put(101, new Equipment(101, EquipmentType.AMBULANCE, EquipmentStatus.AVAILABLE, 1, 420, now, 1));
            store.put(102, new Equipment(102, EquipmentType.FIRE_TRUCK, EquipmentStatus.AVAILABLE, 1, 890, now, 1));
            store.put(103, new Equipment(103, EquipmentType.BULLDOZER, EquipmentStatus.OUT_OF_SERVICE, 2, 1540, now, 1));
            store.put(104, new Equipment(104, EquipmentType.DECONTAMINATION_TENT, EquipmentStatus.AVAILABLE, 3, 110, now, 1));
            store.put(105, new Equipment(105, EquipmentType.GENERATOR, EquipmentStatus.RESERVED, 2, 630, now, 1));
        }

        boolean awaitConnectionVerified(long timeout, TimeUnit unit) throws InterruptedException {
            return verifiedLatch.await(timeout, unit);
        }

        @Override
        public void verifyConnection() {
            verifiedLatch.countDown();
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
