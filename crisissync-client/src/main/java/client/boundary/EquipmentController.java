
package client.boundary;

import client.control.CrisisClientService;
import common.entity.EquipmentDTO;
import il.ac.braude.ocsfplus.protocol.ResponseStatus;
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

    // Indicates whether an equipment load is in progress
    private boolean loadInProgress = false;

    // Indicates whether an equipment update is in progress
    private boolean updateInProgress = false;

    // Stores the equipment version on which the user's edits are based.
    private EquipmentDTO editingEquipment;

    // Prevents automatic table updates from resetting the update form.
    private boolean applyingTableUpdate = false;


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


    @FXML
    private void handleLoadEquipment() {
        // Verify that the client is connected
        if (clientService == null || !clientService.isConnected()) {
            feedbackLabel.setText("Not connected to the server.");
            feedbackLabel.setStyle("-fx-text-fill: red;");
            return;
        }

        // Prevent overlapping load and update operations
        if (loadInProgress || updateInProgress) {
            return;
        }

        // Disable operations while waiting for the response
        loadInProgress = true;
        loadEquipmentButton.setDisable(true);
        updateButton.setDisable(true);
        equipmentTable.setDisable(true);
        statusComboBox.setDisable(true);
        stationIdField.setDisable(true);

        feedbackLabel.setText("Loading equipment...");
        feedbackLabel.setStyle("-fx-text-fill: blue;");

        // Request equipment asynchronously from the server
        clientService.getAllEquipment().whenComplete((equipmentList, error) -> {
            // update the GUI on the JavaFX Application Thread
            Platform.runLater(() -> {

                // The loading operation has finished
                loadInProgress = false;

                // Check that the connection is still active
                if (!clientService.isConnected()) {
                    return;
                }

                // Restore the equipment controls
                loadEquipmentButton.setDisable(false);
                equipmentTable.setDisable(false);
                statusComboBox.setDisable(false);
                stationIdField.setDisable(false);

                updateButton.setDisable(
                        equipmentTable.getSelectionModel().getSelectedItem() == null
                );

                // Handle an unsuccessful request
                if (error != null) {
                    feedbackLabel.setText(
                            "Failed to load equipment: " + error.getMessage()
                    );
                    feedbackLabel.setStyle("-fx-text-fill: red;");
                    return;
                }

                // Populate the table with the received equipment

                // Apply each record without overwriting newer equipment versions
                for (EquipmentDTO equipment : equipmentList) {
                    applyEquipmentUpdate(equipment);
                }

                // Refresh the editing form using the latest displayed data
                refreshEditingEquipment();
                feedbackLabel.setText("Equipment loaded successfully.");
                feedbackLabel.setStyle("-fx-text-fill: green;");
            });
        });
    }

    @FXML
    private void handleUpdateEquipment() {

        // Verify that the client is connected
        if (clientService == null || !clientService.isConnected()) {
            return;
        }

        // Prevent updates while another operation is in progress
        if (updateInProgress || loadInProgress) {
            return;
        }

        // Use the equipment snapshot on which the user's edits are based
        EquipmentDTO selectedEquipment = editingEquipment;

        if (selectedEquipment == null) {
            return;
        }

        // Retrieve the requested status
        String newStatus = statusComboBox.getValue();

        if (newStatus == null) {
            feedbackLabel.setText("Please select a status.");
            feedbackLabel.setStyle("-fx-text-fill: red;");
            return;
        }

        // Retrieve and validate the requested station ID
        int newStationId;

        try {
            newStationId = Integer.parseInt(
                    stationIdField.getText().trim()
            );

            if (newStationId <= 0) {
                throw new NumberFormatException();
            }

        } catch (NumberFormatException e) {
            feedbackLabel.setText("Please enter a valid station ID.");
            feedbackLabel.setStyle("-fx-text-fill: red;");
            return;
        }

        // Disable operations while waiting for the response
        updateInProgress = true;
        updateButton.setDisable(true);
        loadEquipmentButton.setDisable(true);
        equipmentTable.setDisable(true);
        statusComboBox.setDisable(true);
        stationIdField.setDisable(true);

        feedbackLabel.setText("Updating equipment...");
        feedbackLabel.setStyle("-fx-text-fill: blue;");

        // Send the update request asynchronously
        clientService.updateEquipment(
                selectedEquipment.equipmentId(),
                newStatus,
                newStationId,
                selectedEquipment.version()
        ).whenComplete((response, error) -> {

            // Update the GUI on the JavaFX Application Thread
            Platform.runLater(() -> {

                updateInProgress = false;

                equipmentTable.setDisable(false);
                statusComboBox.setDisable(false);
                stationIdField.setDisable(false);

                // Verify that the connection is still active
                if (!clientService.isConnected()) {
                    return;
                }

                loadEquipmentButton.setDisable(false);

                updateButton.setDisable(
                        equipmentTable.getSelectionModel()
                                .getSelectedItem() == null
                );

                // Handle communication errors
                if (error != null) {
                    feedbackLabel.setText(
                            "Update failed: " + error.getMessage()
                    );
                    feedbackLabel.setStyle("-fx-text-fill: red;");
                    return;
                }

                // Handle a successful update
                if (response.isOk()) {

                    // Apply the updated equipment returned by the server
                    if (response.getPayload() instanceof EquipmentDTO updatedEquipment) {
                        applyEquipmentUpdate(updatedEquipment);
                    }

                    // Refresh the editing snapshot using the latest table data
                    refreshEditingEquipment();

                    feedbackLabel.setText(
                            "Equipment updated successfully."
                    );

                    feedbackLabel.setStyle("-fx-text-fill: green;");
                }
                // Handle an optimistic locking conflict
                else if (response.getStatus() == ResponseStatus.CONFLICT) {

                    // Refresh the editing snapshot using the latest displayed data
                    refreshEditingEquipment();

                    feedbackLabel.setText("Conflict: " + response.getErrorMessage());

                    feedbackLabel.setStyle("-fx-text-fill: red;");

                    // Inform the user that the requested update was rejected
                    showConflictAlert(
                            response.getErrorMessage() + "\n\nReview the latest equipment information before trying again."
                    );
                }
                // Handle other unsuccessful server responses
                else {
                    feedbackLabel.setText(
                            "Update failed: " + response.getErrorMessage()
                    );
                    feedbackLabel.setStyle("-fx-text-fill: red;");
                }
            });
        });
    }

    private void showConflictAlert(String message) {

        Alert alert = new Alert(Alert.AlertType.WARNING);

        alert.setTitle("Equipment Update Conflict");
        alert.setHeaderText("The equipment could not be updated.");
        alert.setContentText(message);

        alert.initOwner(equipmentTable.getScene().getWindow());

        alert.showAndWait();
    }

    // Listen for changes in the selected equipment
    private void configureSelection() {
        equipmentTable.getSelectionModel()
                .selectedItemProperty()
                .addListener((observable, oldValue, newValue) -> {
                    // Ignore selection changes caused by automatic table updates
                    if (applyingTableUpdate) {
                        return;
                    }
                    // Refresh the editing snapshot and form
                    refreshEditingEquipment();
                });
    }

    private void handleEquipmentUpdated(EquipmentDTO updatedEquipment) {

        // Update the GUI on the JavaFX Application Thread
        Platform.runLater(() -> {

            // Ignore notifications after disconnection
            if (clientService == null || !clientService.isConnected()) {
                return;
            }

            // Apply the received equipment data to the table
            applyEquipmentUpdate(updatedEquipment);
        });
    }

    private void applyEquipmentUpdate(EquipmentDTO updatedEquipment) {

        // Remember the currently selected equipment
        EquipmentDTO selectedEquipment = equipmentTable.getSelectionModel().getSelectedItem();

        // Search for the corresponding equipment in the table
        for (int i = 0; i < equipmentTable.getItems().size(); i++) {
            EquipmentDTO currentEquipment = equipmentTable.getItems().get(i);
            if (currentEquipment.equipmentId() == updatedEquipment.equipmentId()) {
                // Ignore duplicate or outdated notifications
                if (updatedEquipment.version() <= currentEquipment.version()) {
                    return;
                }
                applyingTableUpdate = true;
                try {
                    // Replace the outdated equipment record
                    equipmentTable.getItems().set(i, updatedEquipment);
                    // Restore selection using the equipment ID
                    if (selectedEquipment != null) {
                        for (int j = 0; j < equipmentTable.getItems().size(); j++) {
                            if (equipmentTable.getItems().get(j).equipmentId() == selectedEquipment.equipmentId()) {
                                equipmentTable.getSelectionModel().clearAndSelect(j);
                                break;
                            }
                        }
                    }

                } finally {
                    applyingTableUpdate = false;
                }
                return;
            }
        }
        // Add the equipment if it is not already displayed
        equipmentTable.getItems().add(updatedEquipment);
    }

    private void refreshEditingEquipment() {

        // Retrieve the latest equipment record from the table
        EquipmentDTO selectedEquipment = equipmentTable.getSelectionModel().getSelectedItem();

        // Refresh the editing snapshot
        editingEquipment = selectedEquipment;

        if (selectedEquipment == null) {
            selectedEquipmentLabel.setText("No equipment selected");
            statusComboBox.setValue(null);
            stationIdField.clear();
            updateButton.setDisable(true);
            return;
        }

        // Refresh the form using the latest equipment information
        selectedEquipmentLabel.setText(
                "Selected equipment: " +
                        selectedEquipment.equipmentId() +
                        " - " +
                        selectedEquipment.equipmentType()
        );

        statusComboBox.setValue(selectedEquipment.status());

        stationIdField.setText(String.valueOf(selectedEquipment.currentStationId()));

        updateButton.setDisable(clientService == null || !clientService.isConnected() || updateInProgress || loadInProgress);
    }

    public void setClientService(CrisisClientService clientService) {

        this.clientService = clientService;

        // Register the unexpected disconnection callback
        clientService.setOnDisconnected(this::handleUnexpectedDisconnection);

        // The method runs when an equipment update notification arrives.
        clientService.setOnEquipmentUpdated(this::handleEquipmentUpdated);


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
            clientService.setOnEquipmentUpdated(null);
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
