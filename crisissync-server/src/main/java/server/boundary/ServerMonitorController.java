package server.boundary;

import javafx.beans.property.SimpleStringProperty;
import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.application.Platform;
import server.control.ClientConnectionInfo;

public class ServerMonitorController {

    // Server information
    @FXML
    private Label portLabel;

    @FXML
    private Label serverStatusLabel;

    // Client monitoring table
    @FXML
    private TableView<ClientConnectionInfo> clientTable;

    @FXML
    private TableColumn<ClientConnectionInfo,String> clientIdColumn;

    @FXML
    private TableColumn<ClientConnectionInfo,String> ipAddressColumn;

    @FXML
    private TableColumn<ClientConnectionInfo,String> hostnameColumn;

    @FXML
    private TableColumn<ClientConnectionInfo,String> connectionStatusColumn;

    // Live audit log
    @FXML
    private TextArea auditLogArea;

    @FXML
    private void initialize() {
        configureTable();
    }

    private void configureTable() {

        // Display the client ID
        clientIdColumn.setCellValueFactory(data ->
                new SimpleStringProperty(data.getValue().clientId()));

        // Display the client IP address
        ipAddressColumn.setCellValueFactory(data ->
                new SimpleStringProperty(data.getValue().ipAddress()));

        // Display the client hostname
        hostnameColumn.setCellValueFactory(data ->
                new SimpleStringProperty(data.getValue().hostName()));

        // Display the client connection status
        connectionStatusColumn.setCellValueFactory(data ->
                new SimpleStringProperty(data.getValue().status()));
    }

    public void updateServerStatus(boolean running, int port) {

        Platform.runLater(() -> {
            portLabel.setText("Port: " + port);
            if (running) {
                serverStatusLabel.setText("Running");
                serverStatusLabel.setStyle(
                        "-fx-text-fill: green; -fx-font-weight: bold;"
                );
            } else {
                serverStatusLabel.setText("Not Running");
                serverStatusLabel.setStyle(
                        "-fx-text-fill: red; -fx-font-weight: bold;"
                );
            }
        });
    }

    public void updateClientConnection(ClientConnectionInfo clientInfo) {
        Platform.runLater(() -> {
            // Search for an existing client using its unique ID
            for (int i = 0; i < clientTable.getItems().size(); i++) {
                ClientConnectionInfo existingClient = clientTable.getItems().get(i);
                if (existingClient.clientId().equals(clientInfo.clientId())) {
                    // Replace the existing client information
                    clientTable.getItems().set(i, clientInfo);
                    return;
                }
            }
            // Add the client if it does not already exist
            clientTable.getItems().add(clientInfo);
        });
    }

    public void appendAuditLog(String message) {
        Platform.runLater(() -> {
            // Append a new message without deleting previous messages
            auditLogArea.appendText(message + System.lineSeparator());
        });
    }
}