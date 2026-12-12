
package client.boundary;

import client.control.CrisisClientService;
import common.entity.EquipmentDTO;
import javafx.application.Platform;
import javafx.beans.property.SimpleObjectProperty;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Stage;
import java.io.IOException;
import java.time.LocalDateTime;

public class EquipmentController {

    private CrisisClientService clientService;

    // Connection components
    @FXML
    private Label connectionStatusLabel;

    @FXML
    private Button disconnectButton;

    // Equipment table components
    @FXML
    private TableView<EquipmentDTO> equipmentTable;

    @FXML
    private TableColumn<EquipmentDTO, Integer> idColumn;

    @FXML
    private TableColumn<EquipmentDTO, String> typeColumn;

    @FXML
    private TableColumn<EquipmentDTO, String> statusColumn;

    @FXML
    private TableColumn<EquipmentDTO, Integer> stationColumn;

    @FXML
    private TableColumn<EquipmentDTO, Integer> hoursColumn;

    @FXML
    private TableColumn<EquipmentDTO, LocalDateTime> lastUpdateColumn;

    @FXML
    private TableColumn<EquipmentDTO, Integer> versionColumn;

    @FXML
    private Button loadEquipmentButton;

    // Equipment update components
    @FXML
    private Label selectedEquipmentLabel;

    @FXML
    private ComboBox<String> statusComboBox;

    @FXML
    private TextField stationIdField;

    @FXML
    private Button updateButton;

    @FXML
    private Label feedbackLabel;

    // Initialize the dashboard after loading the FXML
    @FXML
    private void initialize() {

        // Populate the available equipment statuses
        statusComboBox.getItems().addAll(
                "Available",
                "Reserved",
                "OutOfService"
        );

        // Prevent updates before selecting equipment
        updateButton.setDisable(true);

        // Prevent disconnection before connecting
        disconnectButton.setDisable(true);

        // Configure the equipment table columns
        configureTable();

        // Configure equipment selection
        configureSelection();
    }

    // Define which equipment attribute each column displays
    private void configureTable() {

        idColumn.setCellValueFactory(data ->
                new SimpleObjectProperty<>(data.getValue().equipmentId()));

        typeColumn.setCellValueFactory(data ->
                new SimpleObjectProperty<>(data.getValue().equipmentType()));

        statusColumn.setCellValueFactory(data ->
                new SimpleObjectProperty<>(data.getValue().status()));

        stationColumn.setCellValueFactory(data ->
                new SimpleObjectProperty<>(data.getValue().currentStationId()));

        hoursColumn.setCellValueFactory(data ->
                new SimpleObjectProperty<>(data.getValue().engineHours()));

        lastUpdateColumn.setCellValueFactory(data ->
                new SimpleObjectProperty<>(data.getValue().lastStatusUpdate()));

        versionColumn.setCellValueFactory(data ->
                new SimpleObjectProperty<>(data.getValue().version()));
    }

    // Load temporary equipment data for UI testing
    @FXML
    private void handleLoadEquipment() {

        LocalDateTime now = LocalDateTime.now();

        equipmentTable.getItems().setAll(
                new EquipmentDTO(101, "Ambulance",
                        "Available", 1, 420, now, 1),

                new EquipmentDTO(102, "FireTruck",
                        "Available", 1, 890, now, 1),

                new EquipmentDTO(103, "Bulldozer",
                        "OutOfService", 2, 1540, now, 1),

                new EquipmentDTO(104, "DecontaminationTent",
                        "Available", 3, 110, now, 1),

                new EquipmentDTO(105, "Generator",
                        "Reserved", 2, 630, now, 1)
        );

        feedbackLabel.setText("Equipment loaded successfully.");
        feedbackLabel.setStyle("-fx-text-fill: green;");
    }

    // Listen for changes in the selected equipment
    private void configureSelection() {

        equipmentTable.getSelectionModel()
                .selectedItemProperty()
                .addListener((observable, oldValue, newValue) -> {

                    if (newValue != null) {

                        // Display the selected equipment
                        selectedEquipmentLabel.setText(
                                "Selected equipment: "
                                        + newValue.equipmentId()
                                        + " - "
                                        + newValue.equipmentType()
                        );

                        // Display the current equipment status
                        statusComboBox.setValue(newValue.status());

                        // Display the current station ID
                        stationIdField.setText(
                                String.valueOf(newValue.currentStationId())
                        );

                        // Enable the update button
                        updateButton.setDisable(
                                clientService == null || !clientService.isConnected()
                        );

                    } else {

                        // Reset the form when no equipment is selected
                        selectedEquipmentLabel.setText(
                                "No equipment selected"
                        );

                        statusComboBox.setValue(null);
                        stationIdField.clear();
                        updateButton.setDisable(true);
                    }
                });
    }

    public void setClientService(CrisisClientService clientService) {

        this.clientService = clientService;

        // Register the unexpected disconnection callback
        clientService.setOnDisconnected(
                this::handleUnexpectedDisconnection
        );

        if (clientService.isConnected()) {
            connectionStatusLabel.setText("Connected");
            connectionStatusLabel.setStyle("-fx-text-fill: green;");
            disconnectButton.setDisable(false);
        } else {
            handleUnexpectedDisconnection("Connection lost.");
        }
    }

    @FXML
    private void handleDisconnect() {

        if (clientService != null) {
            clientService.setOnDisconnected(null);
            clientService.disconnect();
        }

        // Update the dashboard connection status
        connectionStatusLabel.setText("Disconnected");
        connectionStatusLabel.setStyle("-fx-text-fill: red;");
        disconnectButton.setDisable(true);
        loadEquipmentButton.setDisable(true);
        updateButton.setDisable(true);

        // Return to the connection screen
        try {
            openConnectionScreen();
        } catch (IOException e) {
            feedbackLabel.setText("Failed to open connection screen.");
            feedbackLabel.setStyle("-fx-text-fill: red;");
        }
    }

    private void openConnectionScreen() throws IOException {

        // Load the connection screen
        FXMLLoader loader = new FXMLLoader(
                getClass().getResource("/client/boundary/connection.fxml")
        );

        Parent root = loader.load();

        // Retrieve the current application window
        Stage stage = (Stage) disconnectButton.getScene().getWindow();

        // Replace the dashboard with the connection screen
        stage.setScene(new Scene(root));
        stage.centerOnScreen();
    }

    private void handleUnexpectedDisconnection(String reason) {

        // Update the GUI safely from the JavaFX thread
        Platform.runLater(() -> {

            connectionStatusLabel.setText("Disconnected");
            connectionStatusLabel.setStyle("-fx-text-fill: red;");

            // Prevent operations that require a server connection
            loadEquipmentButton.setDisable(true);
            updateButton.setDisable(true);

            // Allow the user to return to the connection screen
            disconnectButton.setText("Reconnect");
            disconnectButton.setDisable(false);

            // Display the reason for the disconnection
            feedbackLabel.setText(reason);
            feedbackLabel.setStyle("-fx-text-fill: red;");
        });
    }
}
