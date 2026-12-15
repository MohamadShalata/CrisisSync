package client.boundary;

import client.control.CrisisClientService;
import common.entity.EquipmentDTO;
import common.protocol.CrisisAction;
import common.protocol.UpdateEquipmentRequest;
import il.ac.braude.ocsfplus.protocol.MessageEnvelope;
import il.ac.braude.ocsfplus.server.EnhancedServer;
import javafx.application.Platform;
import javafx.collections.ListChangeListener;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import java.net.URL;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Layer 4 JavaFX Controller & Threading Verification Suite for EquipmentController
 * (uses in-memory stub server - NO MySQL required).
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class EquipmentControllerTest {

    private static final int TEST_PORT = 5569;
    private static final String EQUIPMENT_FXML = "/client/boundary/equipment.fxml";
    private static final LocalDateTime SAMPLE_TIME = LocalDateTime.of(2026, 12, 15, 12, 0);

    private static final Map<Integer, EquipmentDTO> IN_MEMORY_EQUIPMENT = new ConcurrentHashMap<>();
    private static EnhancedServer stubServer;

    @BeforeAll
    static void initToolkitAndStubServer() throws Exception {
        CountDownLatch fxLatch = new CountDownLatch(1);
        try {
            Platform.startup(fxLatch::countDown);
        } catch (IllegalStateException alreadyStarted) {
            fxLatch.countDown();
        }
        assertTrue(fxLatch.await(5, TimeUnit.SECONDS), "JavaFX Toolkit failed to start");

        stubServer = createStubServer(TEST_PORT);
        stubServer.listen();
        Thread.sleep(120);
    }

    @BeforeEach
    void resetEquipment() {
        IN_MEMORY_EQUIPMENT.clear();
        IN_MEMORY_EQUIPMENT.put(101, new EquipmentDTO(101, "Ambulance", "Available", 1, 420, SAMPLE_TIME, 1));
        IN_MEMORY_EQUIPMENT.put(102, new EquipmentDTO(102, "FireTruck", "Available", 1, 890, SAMPLE_TIME, 1));
        IN_MEMORY_EQUIPMENT.put(103, new EquipmentDTO(103, "Bulldozer", "OutOfService", 2, 1540, SAMPLE_TIME, 1));
        IN_MEMORY_EQUIPMENT.put(104, new EquipmentDTO(104, "Decontamination Tent", "Available", 3, 110, SAMPLE_TIME, 1));
        IN_MEMORY_EQUIPMENT.put(105, new EquipmentDTO(105, "Generator", "Reserved", 2, 630, SAMPLE_TIME, 1));
    }

    @AfterAll
    static void tearDown() throws Exception {
        if (stubServer != null) {
            stubServer.close();
        }
        Platform.exit();
    }

    private static EnhancedServer createStubServer(int port) {
        return new EnhancedServer(port) {
            {
                registerHandler(CrisisAction.GET_ALL_EQUIPMENT, (req, client) -> {
                    Thread.sleep(180); // Realistic latency to expose blocking calls on the FX Thread
                    List<EquipmentDTO> all = IN_MEMORY_EQUIPMENT.values().stream()
                            .sorted(Comparator.comparingInt(EquipmentDTO::equipmentId))
                            .toList();
                    return MessageEnvelope.ok(req, MessageEnvelope.serializableList(all));
                });

                registerHandler(CrisisAction.FILTER_EQUIPMENT, (req, client) -> {
                    Thread.sleep(180);
                    String filter = req.payloadAs(String.class);
                    List<EquipmentDTO> filtered = IN_MEMORY_EQUIPMENT.values().stream()
                            .filter(e -> filter == null || filter.isBlank()
                                    || "All".equalsIgnoreCase(filter)
                                    || filter.equalsIgnoreCase(e.status()))
                            .sorted(Comparator.comparingInt(EquipmentDTO::equipmentId))
                            .toList();
                    return MessageEnvelope.ok(req, MessageEnvelope.serializableList(filtered));
                });

                registerHandler(CrisisAction.UPDATE_EQUIPMENT, (req, client) -> {
                    UpdateEquipmentRequest r = req.payloadAs(UpdateEquipmentRequest.class);
                    synchronized (IN_MEMORY_EQUIPMENT) {
                        EquipmentDTO current = IN_MEMORY_EQUIPMENT.get(r.equipmentId());
                        if (current == null || current.version() != r.expectedVersion()) {
                            return MessageEnvelope.conflict(req,
                                    "Equipment #" + r.equipmentId() + " was modified concurrently");
                        }
                        if ("Reserved".equalsIgnoreCase(r.newStatus())
                                && !"Available".equalsIgnoreCase(current.status())) {
                            return MessageEnvelope.conflict(req,
                                    "Cannot reserve Equipment #" + r.equipmentId() + " (Status: " + current.status() + ")");
                        }

                        EquipmentDTO updated = new EquipmentDTO(
                                current.equipmentId(),
                                current.equipmentType(),
                                r.newStatus(),
                                r.newStationId(),
                                current.engineHours(),
                                LocalDateTime.now(),
                                current.version() + 1
                        );
                        IN_MEMORY_EQUIPMENT.put(updated.equipmentId(), updated);
                        getSessionManager().broadcast(MessageEnvelope.push(CrisisAction.EQUIPMENT_UPDATED, updated));
                        return MessageEnvelope.ok(req, updated);
                    }
                });
            }
        };
    }

    private record UiView(
            EquipmentController controller,
            TableView<EquipmentDTO> equipmentTable,
            ComboBox<String> filterComboBox,
            Button loadEquipmentButton,
            ComboBox<String> statusComboBox,
            TextField stationIdField,
            Button updateButton,
            Label connectionStatusLabel,
            Label feedbackLabel
    ) {
    }

    private <T> T runOnFxThread(Callable<T> action) throws Exception {
        CompletableFuture<T> result = new CompletableFuture<>();
        Platform.runLater(() -> {
            try {
                result.complete(action.call());
            } catch (Throwable t) {
                result.completeExceptionally(t);
            }
        });
        return result.get(5, TimeUnit.SECONDS);
    }

    @SuppressWarnings("unchecked")
    private UiView loadView() throws Exception {
        return runOnFxThread(() -> {
            URL fxmlUrl = EquipmentController.class.getResource(EQUIPMENT_FXML);
            assertNotNull(fxmlUrl, EQUIPMENT_FXML + " must exist on classpath");
            FXMLLoader loader = new FXMLLoader(fxmlUrl);
            Parent root = loader.load();
            assertNotNull(root);
            new Scene(root);

            EquipmentController controller = loader.getController();
            assertNotNull(controller, "fx:controller must bind to EquipmentController");

            return new UiView(
                    controller,
                    (TableView<EquipmentDTO>) root.lookup("#equipmentTable"),
                    (ComboBox<String>) root.lookup("#filterComboBox"),
                    (Button) root.lookup("#loadEquipmentButton"),
                    (ComboBox<String>) root.lookup("#statusComboBox"),
                    (TextField) root.lookup("#stationIdField"),
                    (Button) root.lookup("#updateButton"),
                    (Label) root.lookup("#connectionStatusLabel"),
                    (Label) root.lookup("#feedbackLabel")
            );
        });
    }

    private UiView loadAndConnect(CrisisClientService service) throws Exception {
        service.connect();
        UiView view = loadView();
        runOnFxThread(() -> {
            view.controller().setClientService(service);
            return null;
        });
        return view;
    }

    private EquipmentDTO findRow(UiView view, int equipmentId) {
        return view.equipmentTable().getItems().stream()
                .filter(e -> e.equipmentId() == equipmentId)
                .findFirst()
                .orElse(null);
    }

    private void selectRowById(UiView view, int equipmentId) {
        for (int i = 0; i < view.equipmentTable().getItems().size(); i++) {
            if (view.equipmentTable().getItems().get(i).equipmentId() == equipmentId) {
                view.equipmentTable().getSelectionModel().select(i);
                return;
            }
        }
    }

    private void waitUntil(long timeoutMs, Callable<Boolean> condition) throws Exception {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            if (Boolean.TRUE.equals(condition.call())) {
                return;
            }
            Thread.sleep(40);
        }
        assertTrue(Boolean.TRUE.equals(condition.call()), "Condition was not satisfied within " + timeoutMs + " ms");
    }

    @Test
    @Order(1)
    void test01_fxmlLoadsAndConnectsOutOfTheBox() throws Exception {
        CrisisClientService service = new CrisisClientService("localhost", TEST_PORT);
        UiView view = null;
        try {
            view = loadAndConnect(service);
            final UiView v = view;

            String badge = runOnFxThread(() -> v.connectionStatusLabel().getText());
            assertTrue(badge.startsWith("Connected"),
                    "Connection label should show Connected after attaching service, got: " + badge);
            assertEquals("All", runOnFxThread(() -> v.filterComboBox().getValue()),
                    "Default filter must be 'All'");
            assertTrue(runOnFxThread(() -> v.updateButton().isDisabled()),
                    "Update button must remain disabled until a table row is selected");
        } finally {
            if (view != null) {
                final UiView v = view;
                runOnFxThread(() -> { v.controller().shutdown(); return null; });
            }
            service.disconnect();
        }
    }

    @Test
    @Order(2)
    void test02_initialLoadPopulatesTableAsynchronouslyOnFxThread() throws Exception {
        CrisisClientService service = new CrisisClientService("localhost", TEST_PORT);
        UiView view = null;
        try {
            service.connect();
            view = loadView();
            final UiView v = view;

            CountDownLatch loadedLatch = new CountDownLatch(1);
            AtomicBoolean updatedOnFxThread = new AtomicBoolean(false);

            runOnFxThread(() -> {
                v.equipmentTable().getItems().addListener((ListChangeListener<EquipmentDTO>) change -> {
                    if (!v.equipmentTable().getItems().isEmpty()) {
                        updatedOnFxThread.set(Platform.isFxApplicationThread());
                        loadedLatch.countDown();
                    }
                });

                long start = System.currentTimeMillis();
                v.controller().setClientService(service);
                long elapsed = System.currentTimeMillis() - start;
                assertTrue(elapsed < 100,
                        "UI FREEZE DETECTED! Initial load blocked the JavaFX Application Thread for " + elapsed + " ms!");
                return null;
            });

            assertTrue(loadedLatch.await(3, TimeUnit.SECONDS),
                    "TableView ObservableList should populate asynchronously");
            assertTrue(updatedOnFxThread.get(),
                    "THREADING BUG: TableView items must be updated inside Platform.runLater(...)!");

            int rowCount = runOnFxThread(() -> v.equipmentTable().getItems().size());
            assertEquals(5, rowCount, "Table should display all 5 seed equipment records");
        } finally {
            if (view != null) {
                final UiView v = view;
                runOnFxThread(() -> { v.controller().shutdown(); return null; });
            }
            service.disconnect();
        }
    }

    @Test
    @Order(3)
    void test03_liveServerPushUpdatesTableSafelyOnFxThread() throws Exception {
        CrisisClientService guiService = new CrisisClientService("localhost", TEST_PORT);
        CrisisClientService otherClient = new CrisisClientService("localhost", TEST_PORT);
        UiView view = null;
        try {
            view = loadAndConnect(guiService);
            final UiView v = view;

            waitUntil(3000, () -> runOnFxThread(() ->
                    v.equipmentTable().getItems().size() == 5 && !v.loadEquipmentButton().isDisabled()));

            CountDownLatch pushAppliedLatch = new CountDownLatch(1);
            AtomicBoolean updatedOnFxThread = new AtomicBoolean(false);
            AtomicReference<String> updatingThreadName = new AtomicReference<>("UNKNOWN");

            runOnFxThread(() -> {
                v.equipmentTable().getItems().addListener((ListChangeListener<EquipmentDTO>) change -> {
                    EquipmentDTO item101 = findRow(v, 101);
                    if (item101 != null && item101.version() == 2) {
                        updatedOnFxThread.set(Platform.isFxApplicationThread());
                        updatingThreadName.set(Thread.currentThread().getName());
                        pushAppliedLatch.countDown();
                    }
                });
                return null;
            });

            // Second client reserves #101 -> triggers live EQUIPMENT_UPDATED push to GUI client
            otherClient.connect();
            otherClient.updateEquipment(101, "Reserved", 4, 1).get(3, TimeUnit.SECONDS);

            assertTrue(pushAppliedLatch.await(3, TimeUnit.SECONDS),
                    "GUI TableView must update when server pushes EQUIPMENT_UPDATED");
            assertTrue(updatedOnFxThread.get(),
                    "THREADING BUG DETECTED! ObservableList was modified on thread ["
                            + updatingThreadName.get() + "] instead of the JavaFX Application Thread!");

            EquipmentDTO updated101 = runOnFxThread(() -> findRow(v, 101));
            assertNotNull(updated101);
            assertEquals("Reserved", updated101.status());
            assertEquals(4, updated101.currentStationId());
            assertEquals(2, updated101.version());
        } finally {
            otherClient.disconnect();
            if (view != null) {
                final UiView v = view;
                runOnFxThread(() -> { v.controller().shutdown(); return null; });
            }
            guiService.disconnect();
        }
    }

    @Test
    @Order(4)
    void test04_updateReloadAfterResetAndCleanShutdown() throws Exception {
        CrisisClientService guiService = new CrisisClientService("localhost", TEST_PORT);
        UiView view = null;
        try {
            view = loadAndConnect(guiService);
            final UiView v = view;

            waitUntil(3000, () -> runOnFxThread(() ->
                    v.equipmentTable().getItems().size() == 5 && !v.loadEquipmentButton().isDisabled()));

            // 1. Reserve #101 through the JavaFX Controller
            runOnFxThread(() -> {
                selectRowById(v, 101);
                v.statusComboBox().setValue("Reserved");
                v.stationIdField().setText("2");
                v.updateButton().fire();
                return null;
            });

            waitUntil(3000, () -> runOnFxThread(() -> {
                EquipmentDTO item = findRow(v, 101);
                return item != null && "Reserved".equals(item.status()) && item.version() == 2;
            }));

            // 2. Release #101 back to Available through the JavaFX Controller
            runOnFxThread(() -> {
                selectRowById(v, 101);
                v.statusComboBox().setValue("Available");
                v.stationIdField().setText("1");
                v.updateButton().fire();
                return null;
            });

            waitUntil(3000, () -> runOnFxThread(() -> {
                EquipmentDTO item = findRow(v, 101);
                return item != null && "Available".equals(item.status()) && item.version() == 3;
            }));

            // 3. Simulate manual SQL reset back to Version 1 and verify Reload Equipment reflects it
            resetEquipment();
            runOnFxThread(() -> {
                v.loadEquipmentButton().fire();
                return null;
            });

            waitUntil(3000, () -> runOnFxThread(() -> {
                EquipmentDTO item = findRow(v, 101);
                return !v.loadEquipmentButton().isDisabled() && item != null && item.version() == 1;
            }));

            // 4. Clean disconnect on window close (shutdown)
            runOnFxThread(() -> {
                v.controller().shutdown();
                return null;
            });
            assertFalse(guiService.isConnected(),
                    "shutdown() must call clientService.disconnect() to close socket cleanly");
            waitUntil(2000, () -> stubServer.getSessionManager().getConnectedCount() == 0);
        } finally {
            if (view != null) {
                final UiView v = view;
                runOnFxThread(() -> { v.controller().shutdown(); return null; });
            }
            guiService.disconnect();
        }
    }

    @Test
    @Order(5)
    void test05_serverCrashUpdatesBadgeAndDisablesButtons() throws Exception {
        final int TEMP_PORT = 5572;
        EnhancedServer tempServer = createStubServer(TEMP_PORT);
        tempServer.listen();
        Thread.sleep(120);

        CrisisClientService service = new CrisisClientService("localhost", TEMP_PORT);
        UiView view = null;
        try {
            view = loadAndConnect(service);
            final UiView v = view;

            waitUntil(3000, () -> runOnFxThread(() ->
                    v.equipmentTable().getItems().size() == 5 && !v.loadEquipmentButton().isDisabled()));

            // Select a row so action buttons are ENABLED before the crash
            runOnFxThread(() -> {
                selectRowById(v, 101);
                return null;
            });
            waitUntil(2000, () -> !runOnFxThread(() -> v.updateButton().isDisabled()));

            // Simulate a sudden server crash / Wi-Fi drop
            tempServer.close();

            waitUntil(3000, () -> "Disconnected".equals(runOnFxThread(() -> v.connectionStatusLabel().getText())));
            assertTrue(runOnFxThread(() -> v.updateButton().isDisabled()),
                    "Update button must be disabled after server crash");
            assertTrue(runOnFxThread(() -> v.loadEquipmentButton().isDisabled()),
                    "Reload button must be disabled after server crash");
            assertTrue(runOnFxThread(() -> v.filterComboBox().isDisabled()),
                    "Filter ComboBox must be disabled after server crash");
        } finally {
            if (view != null) {
                final UiView v = view;
                runOnFxThread(() -> { v.controller().shutdown(); return null; });
            }
            service.disconnect();
            try {
                tempServer.close();
            } catch (Exception ignored) {
            }
        }
    }
}