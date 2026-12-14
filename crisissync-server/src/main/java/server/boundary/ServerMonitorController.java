package server.boundary;

import javafx.application.Platform;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import server.control.ClientConnectionInfo;
import server.control.CrisisSyncServer;

import java.io.IOException;

/**
 * JavaFX Boundary Controller for the CrisisSync Server Monitor screen.
 * Communicates strictly with server.control (CrisisSyncServer) in compliance with ECB layering.
 */
public class ServerMonitorController {

    private final ObservableList<ClientConnectionInfo> clientEntries = FXCollections.observableArrayList();
    private CrisisSyncServer server;

    @FXML
    private TextField portField;

    @FXML
    private TextField dbUrlField;

    @FXML
    private TextField dbUserField;

    @FXML
    private PasswordField dbPasswordField;

    @FXML
    private Button toggleServerButton;

    @FXML
    private Button testDbButton;

    @FXML
    private Label serverStatusLabel;

    @FXML
    private Label activeCountLabel;

    @FXML
    private TableView<ClientConnectionInfo> clientTable;

    @FXML
    private TableColumn<ClientConnectionInfo, String> clientIdColumn;

    @FXML
    private TableColumn<ClientConnectionInfo, String> ipAddressColumn;

    @FXML
    private TableColumn<ClientConnectionInfo, String> hostnameColumn;

    @FXML
    private TableColumn<ClientConnectionInfo, String> connectionStatusColumn;

    @FXML
    private TextArea auditLogArea;

    @FXML
    private void initialize() {
        portField.setText("5555");
        dbUrlField.setText(CrisisSyncServer.getDatabaseUrl());
        dbUserField.setText(CrisisSyncServer.getDatabaseUser());
        dbPasswordField.setText(CrisisSyncServer.getDatabasePassword());

        configureClientTable();

        // Automatically start the server on launch using default configuration
        startServer();
    }

    private void configureClientTable() {
        clientTable.setItems(clientEntries);
        clientTable.setPlaceholder(new Label("No client connections recorded yet."));

        clientIdColumn.setCellValueFactory(data ->
                new SimpleStringProperty(data.getValue().clientId()));
        ipAddressColumn.setCellValueFactory(data ->
                new SimpleStringProperty(data.getValue().ipAddress()));
        hostnameColumn.setCellValueFactory(data ->
                new SimpleStringProperty(data.getValue().hostName()));
        connectionStatusColumn.setCellValueFactory(data ->
                new SimpleStringProperty(data.getValue().status()));

        connectionStatusColumn.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(String status, boolean empty) {
                super.updateItem(status, empty);
                if (empty || status == null) {
                    setText(null);
                    setStyle("");
                } else {
                    setText(status);
                    if ("CONNECTED".equalsIgnoreCase(status)) {
                        setStyle("-fx-text-fill: #1b7f2a; -fx-font-weight: bold;");
                    } else {
                        setStyle("-fx-text-fill: #c62828; -fx-font-weight: bold;");
                    }
                }
            }
        });
    }

    @FXML
    private void handleToggleServer() {
        if (server != null && server.isListening()) {
            stopServer();
        } else {
            startServer();
        }
    }

    @FXML
    private void handleTestDatabase() {
        applyDatabaseSettings();
        String error = CrisisSyncServer.verifyDatabaseConnection();
        if (error == null) {
            appendConcurrencyLog("[DB CHECK] MySQL connection verified successfully (" + CrisisSyncServer.getDatabaseUrl() + ").");
        } else {
            appendConcurrencyLog("[DB ERROR] MySQL connection failed: " + error);
        }
    }

    @FXML
    private void handleClearLog() {
        auditLogArea.clear();
    }

    private void applyDatabaseSettings() {
        CrisisSyncServer.configureDatabase(
                dbUrlField.getText(),
                dbUserField.getText(),
                dbPasswordField.getText()
        );
    }

    private void startServer() {
        int port;
        try {
            port = Integer.parseInt(portField.getText().trim());
            if (port < 1 || port > 65535) {
                throw new NumberFormatException();
            }
        } catch (NumberFormatException ex) {
            updateServerStatusUI("INVALID PORT", false);
            appendConcurrencyLog("[CONFIG ERROR] Port must be an integer between 1 and 65535.");
            return;
        }

        applyDatabaseSettings();
        String dbError = CrisisSyncServer.verifyDatabaseConnection();
        if (dbError != null) {
            appendConcurrencyLog("[DB WARNING] Could not verify MySQL connection on startup: " + dbError
                    + " (You can adjust DB settings above and click 'Test DB').");
        } else {
            appendConcurrencyLog("[DB READY] Connected to MySQL database successfully.");
        }

        server = new CrisisSyncServer(port);
        server.setOnAuditLog(entry -> Platform.runLater(() -> appendConcurrencyLog(entry)));
        server.setOnClientStateChanged(info -> Platform.runLater(() -> updateConnectedClient(info)));
        server.setOnServerStatusChanged(status -> Platform.runLater(() ->
                updateServerStatusUI(status, status.startsWith("RUNNING"))));

        try {
            server.listen();
            portField.setDisable(true);
            toggleServerButton.setText("Stop Server");
            updateServerStatusUI("RUNNING (Port " + port + ")", true);
        } catch (IOException ex) {
            updateServerStatusUI("START FAILED", false);
            appendConcurrencyLog("[SERVER ERROR] Failed to listen on port " + port + ": " + ex.getMessage());
        }
    }

    private void stopServer() {
        if (server != null) {
            try {
                server.close();
            } catch (IOException ex) {
                appendConcurrencyLog("[SERVER ERROR] Error while closing server: " + ex.getMessage());
            }
            server = null;
        }

        // Mark all currently connected entries as DISCONNECTED in the UI table
        for (int i = 0; i < clientEntries.size(); i++) {
            ClientConnectionInfo current = clientEntries.get(i);
            if ("CONNECTED".equalsIgnoreCase(current.status())) {
                clientEntries.set(i, new ClientConnectionInfo(
                        current.clientId(),
                        current.ipAddress(),
                        current.hostName(),
                        "DISCONNECTED"
                ));
            }
        }
        refreshActiveCount();
        portField.setDisable(false);
        toggleServerButton.setText("Start Server");
        updateServerStatusUI("STOPPED", false);
    }

    public void updateConnectedClient(ClientConnectionInfo incoming) {
        if ("CONNECTED".equalsIgnoreCase(incoming.status())) {
            // 1. Exact clientId match (if already present)
            for (int i = 0; i < clientEntries.size(); i++) {
                if (clientEntries.get(i).clientId().equals(incoming.clientId())) {
                    clientEntries.set(i, incoming);
                    refreshActiveCount();
                    return;
                }
            }
            // 2. Reconnection match: reuse a DISCONNECTED row from the same IP address
            for (int i = 0; i < clientEntries.size(); i++) {
                ClientConnectionInfo existing = clientEntries.get(i);
                if ("DISCONNECTED".equalsIgnoreCase(existing.status())
                        && existing.ipAddress().equals(incoming.ipAddress())) {
                    clientEntries.set(i, incoming);
                    refreshActiveCount();
                    return;
                }
            }
            // 3. Brand new workstation (or additional concurrent local instance)
            clientEntries.add(incoming);
        } else {
            // Mark matching active session as DISCONNECTED while keeping row visible
            for (int i = 0; i < clientEntries.size(); i++) {
                ClientConnectionInfo existing = clientEntries.get(i);
                if (existing.clientId().equals(incoming.clientId())) {
                    clientEntries.set(i, new ClientConnectionInfo(
                            existing.clientId(),
                            existing.ipAddress(),
                            existing.hostName(),
                            "DISCONNECTED"
                    ));
                    refreshActiveCount();
                    return;
                }
            }
        }
        refreshActiveCount();
    }

    public void appendConcurrencyLog(String entry) {
        if (!auditLogArea.getText().isEmpty()) {
            auditLogArea.appendText("\n");
        }
        auditLogArea.appendText(entry);
        auditLogArea.setScrollTop(Double.MAX_VALUE);
    }

    private void refreshActiveCount() {
        long connected = clientEntries.stream()
                .filter(c -> "CONNECTED".equalsIgnoreCase(c.status()))
                .count();
        activeCountLabel.setText("Active Clients: " + connected);
    }

    private void updateServerStatusUI(String statusText, boolean running) {
        serverStatusLabel.setText(statusText);
        if (running) {
            serverStatusLabel.setStyle("-fx-text-fill: #1b7f2a; -fx-font-weight: bold;");
        } else {
            serverStatusLabel.setStyle("-fx-text-fill: #c62828; -fx-font-weight: bold;");
        }
    }

    public void shutdown() {
        stopServer();
    }
}
