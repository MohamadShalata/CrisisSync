package client.boundary;

import client.control.CrisisClientService;
import common.entity.EquipmentDTO;
import javafx.application.Platform;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.stage.Stage;

import java.io.IOException;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.HashMap;
import java.util.Map;


/**
 * JavaFX Boundary Controller for the Client Equipment Management screen.
 * Communicates strictly with client.control (CrisisClientService) in compliance with ECB layering.
 */
public class EquipmentController {

    private static final DateTimeFormatter TS_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private CrisisClientService clientService;
    private boolean updateInProgress = false;
    private boolean loadInProgress = false;
    private EquipmentDTO editingEquipment;
    private boolean applyingTableUpdate = false;
    private boolean applyingFilterSelection = false;

    private final Map<Integer, EquipmentDTO> latestEquipmentById = new HashMap<>();


    @FXML
    private Label connectionStatusLabel;

    @FXML
    private Button disconnectButton;

    @FXML
    private ComboBox<String> filterComboBox;

    @FXML
    private Button loadEquipmentButton;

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
    private TableColumn<EquipmentDTO, String> lastUpdateColumn;

    @FXML
    private TableColumn<EquipmentDTO, Integer> versionColumn;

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

    @FXML
    private void initialize() {
        statusComboBox.getItems().addAll(
                "Available",
                "Reserved",
                "OutOfService"
        );

        filterComboBox.getItems().addAll(
                "All",
                "Available",
                "Reserved",
                "OutOfService"
        );
        applyingFilterSelection = true;
        filterComboBox.setValue("All");
        applyingFilterSelection = false;

        updateButton.setDisable(true);
        disconnectButton.setDisable(true);

        configureTable();
        configureSelection();
    }

    private void configureTable() {
        equipmentTable.setPlaceholder(new Label("No equipment records match the current filter."));

        idColumn.setCellValueFactory(data ->
                new SimpleObjectProperty<>(data.getValue().equipmentId()));

        typeColumn.setCellValueFactory(data ->
                new SimpleStringProperty(data.getValue().equipmentType()));

        statusColumn.setCellValueFactory(data ->
                new SimpleStringProperty(data.getValue().status()));

        statusColumn.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(String status, boolean empty) {
                super.updateItem(status, empty);
                if (empty || status == null) {
                    setText(null);
                    setStyle("");
                } else {
                    setText(status);
                    if ("Available".equalsIgnoreCase(status)) {
                        setStyle("-fx-text-fill: #1b7f2a; -fx-font-weight: bold;");
                    } else if ("Reserved".equalsIgnoreCase(status)) {
                        setStyle("-fx-text-fill: #b26a00; -fx-font-weight: bold;");
                    } else {
                        setStyle("-fx-text-fill: #c62828; -fx-font-weight: bold;");
                    }
                }
            }
        });

        stationColumn.setCellValueFactory(data ->
                new SimpleObjectProperty<>(data.getValue().currentStationId()));

        hoursColumn.setCellValueFactory(data ->
                new SimpleObjectProperty<>(data.getValue().engineHours()));

        lastUpdateColumn.setCellValueFactory(data -> {
            var ts = data.getValue().lastStatusUpdate();
            return new SimpleStringProperty(ts != null ? ts.format(TS_FMT) : "-");
        });

        versionColumn.setCellValueFactory(data ->
                new SimpleObjectProperty<>(data.getValue().version()));
    }

    @FXML
    private void handleFilterChanged() {
        if (applyingFilterSelection) {
            return;
        }
        handleLoadEquipment();
    }

    @FXML
    private void handleLoadEquipment() {
        if (clientService == null || !clientService.isConnected()) {
            setFeedback("Not connected to the server.", FeedbackType.ERROR);
            return;
        }

        // Prevent overlapping loading and update operations.
        if (loadInProgress || updateInProgress) {
            return;
        }

        String selectedFilter = filterComboBox.getValue() != null
                ? filterComboBox.getValue()
                : "All";

        loadInProgress = true;

        loadEquipmentButton.setDisable(true);
        filterComboBox.setDisable(true);
        updateButton.setDisable(true);
        equipmentTable.setDisable(true);
        statusComboBox.setDisable(true);
        stationIdField.setDisable(true);

        setFeedback("Loading equipment (" + selectedFilter + ")...",
                FeedbackType.INFO);

        clientService.filterEquipment(selectedFilter).whenComplete((equipmentList, error) ->
                Platform.runLater(() -> {
                    loadInProgress = false;

                    if (clientService == null || !clientService.isConnected()) {
                        return;
                    }

                    loadEquipmentButton.setDisable(false);
                    filterComboBox.setDisable(false);
                    equipmentTable.setDisable(false);
                    statusComboBox.setDisable(false);
                    stationIdField.setDisable(false);

                    updateButton.setDisable(
                            equipmentTable.getSelectionModel().getSelectedItem() == null
                    );

                    if (error != null) {
                        setFeedback("Failed to load equipment: " + unwrapMessage(error),
                                FeedbackType.ERROR);
                        return;
                    }

                    replaceTableSnapshot(equipmentList);

                    setFeedback(
                            "Loaded " + equipmentList.size()
                                    + " equipment record(s) [Filter: "
                                    + selectedFilter + "].",
                            FeedbackType.SUCCESS
                    );
                })
        );
    }

    private boolean rememberLatestEquipment(EquipmentDTO equipment, boolean forceApply) {
        EquipmentDTO current = latestEquipmentById.get(equipment.equipmentId());

        // Reject outdated background pushes older than the latest known version.
        if (!forceApply && current != null && equipment.version() < current.version()) {
            return false;
        }

        latestEquipmentById.put(equipment.equipmentId(), equipment);
        return true;
    }

    private boolean matchesActiveFilter(EquipmentDTO equipment) {
        String activeFilter = filterComboBox.getValue() != null
                ? filterComboBox.getValue() : "All";

        return "All".equalsIgnoreCase(activeFilter) || activeFilter.equalsIgnoreCase(equipment.status());
    }

    private void replaceTableSnapshot(List<EquipmentDTO> equipmentList) {
        Integer previouslySelectedId = editingEquipment != null ? editingEquipment.equipmentId() : null;

        // Reload / filter is an authoritative DB read: replace cached entries for the active filter
        // so manual SQL resets (where version drops back to 1) are reflected immediately.
        latestEquipmentById.values().removeIf(this::matchesActiveFilter);
        for (EquipmentDTO equipment : equipmentList) {
            latestEquipmentById.put(equipment.equipmentId(), equipment);
        }

        List<EquipmentDTO> visibleEquipment = equipmentList
                .stream()
                .sorted(Comparator.comparingInt(EquipmentDTO::equipmentId))
                .toList();

        applyingTableUpdate = true;

        try {
            equipmentTable.getItems().setAll(visibleEquipment);
            equipmentTable.getSelectionModel().clearSelection();

            if (previouslySelectedId != null) {
                for (int i = 0; i < equipmentTable.getItems().size(); i++) {
                    if (equipmentTable.getItems().get(i).equipmentId()
                            == previouslySelectedId) {

                        equipmentTable.getSelectionModel().select(i);
                        break;
                    }
                }
            }
        } finally {
            applyingTableUpdate = false;
        }

        refreshEditingEquipment();
    }

    @FXML
    private void handleUpdateEquipment() {
        if (clientService == null || !clientService.isConnected() || updateInProgress || loadInProgress) {
            return;
        }

        EquipmentDTO selectedEquipment = editingEquipment;
        if (selectedEquipment == null) {
            setFeedback("Please select an equipment row first.", FeedbackType.ERROR);
            return;
        }

        String newStatus = statusComboBox.getValue();
        if (newStatus == null || newStatus.isBlank()) {
            setFeedback("Please select a new status.", FeedbackType.ERROR);
            return;
        }

        int newStationId;
        try {
            newStationId = Integer.parseInt(stationIdField.getText().trim());
            if (newStationId <= 0) {
                throw new NumberFormatException();
            }
        } catch (NumberFormatException e) {
            setFeedback("Please enter a valid positive Station ID.", FeedbackType.ERROR);
            return;
        }

        updateInProgress = true;
        updateButton.setDisable(true);
        loadEquipmentButton.setDisable(true);
        filterComboBox.setDisable(true);
        equipmentTable.setDisable(true);
        statusComboBox.setDisable(true);
        stationIdField.setDisable(true);

        setFeedback("Sending atomic update for Equipment #" + selectedEquipment.equipmentId() + "...", FeedbackType.INFO);

        clientService.updateEquipment(
                selectedEquipment.equipmentId(),
                newStatus,
                newStationId,
                selectedEquipment.version()
        ).whenComplete((result, error) ->
                Platform.runLater(() -> {
                    updateInProgress = false;
                    equipmentTable.setDisable(false);
                    statusComboBox.setDisable(false);
                    stationIdField.setDisable(false);

                    if (clientService == null || !clientService.isConnected()) {
                        return;
                    }

                    loadEquipmentButton.setDisable(false);
                    filterComboBox.setDisable(false);
                    updateButton.setDisable(equipmentTable.getSelectionModel().getSelectedItem() == null);

                    if (error != null) {
                        setFeedback("Update failed: " + unwrapMessage(error), FeedbackType.ERROR);
                        return;
                    }

                    if (result.updatedEquipment() != null) {
                        applyEquipmentUpdate(result.updatedEquipment(), true);
                    }

                    if (result.success()) {
                        refreshEditingEquipment();
                        EquipmentDTO latest = result.updatedEquipment();
                        String details = latest != null
                                ? String.format(
                                        "SUCCESS: Equipment #%d (%s) updated to '%s' at Station %d (Version %d).",
                                        latest.equipmentId(), latest.equipmentType(),
                                        latest.status(), latest.currentStationId(), latest.version()
                                )
                                : result.message();
                        setFeedback(details, FeedbackType.SUCCESS);
                    } else if (result.conflict()) {
                        refreshEditingEquipment();
                        setFeedback("CONFLICT: " + result.message(), FeedbackType.ERROR);
                        showConflictAlert(
                                result.message() + "\n\nThe equipment table and form have been synchronized to the latest MySQL state."
                        );
                    } else {
                        refreshEditingEquipment();
                        setFeedback("Error: " + result.message(), FeedbackType.ERROR);
                    }
                })
        );
    }

    private void showConflictAlert(String message) {
        Alert alert = new Alert(Alert.AlertType.WARNING);
        alert.setTitle("Race Condition / Reservation Conflict");
        alert.setHeaderText("Equipment Update Rejected by Server");
        alert.setContentText(message);
        if (equipmentTable.getScene() != null && equipmentTable.getScene().getWindow() != null) {
            alert.initOwner(equipmentTable.getScene().getWindow());
        }
        alert.showAndWait();
    }

    private void configureSelection() {
        equipmentTable.getSelectionModel()
                .selectedItemProperty()
                .addListener((observable, oldValue, newValue) -> {
                    if (applyingTableUpdate) {
                        return;
                    }
                    refreshEditingEquipment();
                });
    }

    private void handleEquipmentUpdated(EquipmentDTO updatedEquipment) {
        Platform.runLater(() -> {
            if (clientService == null || !clientService.isConnected()) {
                return;
            }
            applyEquipmentUpdate(updatedEquipment, false);
        });
    }

    private boolean isFormDirty() {
        if (editingEquipment == null) {
            return false;
        }
        String currentStatus = statusComboBox.getValue();
        String currentStationText = stationIdField.getText() != null ? stationIdField.getText().trim() : "";
        boolean statusChanged = currentStatus != null && !currentStatus.equals(editingEquipment.status());
        boolean stationChanged = !currentStationText.equals(String.valueOf(editingEquipment.currentStationId()));
        return statusChanged || stationChanged;
    }

    private void applyEquipmentUpdate(EquipmentDTO updatedEquipment, boolean forceApply) {
        // Reject outdated notifications and update responses.
        if (!rememberLatestEquipment(updatedEquipment, forceApply)) {
            return;
        }

        boolean matchesFilter = matchesActiveFilter(updatedEquipment);

        for (int i = 0; i < equipmentTable.getItems().size(); i++) {
            EquipmentDTO currentEquipment = equipmentTable.getItems().get(i);

            if (currentEquipment.equipmentId() == updatedEquipment.equipmentId()) {
                if (!forceApply && updatedEquipment.version() < currentEquipment.version()) {
                    return;
                }

                boolean wasSelected = equipmentTable.getSelectionModel().getSelectedIndex() == i;
                boolean preserveStagedEdit = wasSelected && isFormDirty() && !forceApply;

                applyingTableUpdate = true;
                try {
                    if (matchesFilter) {
                        equipmentTable.getItems().set(i, updatedEquipment);
                        if (wasSelected) {
                            equipmentTable.getSelectionModel().clearAndSelect(i);
                        }
                    } else {
                        equipmentTable.getItems().remove(i);
                    }
                } finally {
                    applyingTableUpdate = false;
                }

                if (wasSelected && !preserveStagedEdit) {
                    refreshEditingEquipment();
                }
                return;
            }
        }

        if (matchesFilter) {
            applyingTableUpdate = true;
            try {
                equipmentTable.getItems().add(updatedEquipment);
                equipmentTable.getItems().sort(Comparator.comparingInt(EquipmentDTO::equipmentId));
            } finally {
                applyingTableUpdate = false;
            }
        }
    }

    private void refreshEditingEquipment() {
        EquipmentDTO selectedEquipment = equipmentTable.getSelectionModel().getSelectedItem();
        editingEquipment = selectedEquipment;

        if (selectedEquipment == null) {
            selectedEquipmentLabel.setText("No equipment selected — click any row above to edit");
            statusComboBox.setValue(null);
            stationIdField.clear();
            updateButton.setDisable(true);
            return;
        }

        selectedEquipmentLabel.setText(String.format(
                "Selected: #%d — %s (Current Status: %s, Station: %d, Version: %d)",
                selectedEquipment.equipmentId(),
                selectedEquipment.equipmentType(),
                selectedEquipment.status(),
                selectedEquipment.currentStationId(),
                selectedEquipment.version()
        ));

        statusComboBox.setValue(selectedEquipment.status());
        stationIdField.setText(String.valueOf(selectedEquipment.currentStationId()));
        updateButton.setDisable(clientService == null || !clientService.isConnected() || updateInProgress || loadInProgress);
    }

    public void setClientService(CrisisClientService clientService) {
        this.clientService = clientService;

        clientService.setOnDisconnected(this::handleUnexpectedDisconnection);
        clientService.setOnEquipmentUpdated(this::handleEquipmentUpdated);

        if (clientService.isConnected()) {
            connectionStatusLabel.setText("Connected (" + clientService.getHost() + ":" + clientService.getPort() + ")");
            connectionStatusLabel.setStyle("-fx-text-fill: #1b7f2a; -fx-font-weight: bold;");
            disconnectButton.setDisable(false);
            // Automatically load equipment records upon connection
            handleLoadEquipment();
        } else {
            handleUnexpectedDisconnection("Connection lost.");
        }
    }

    @FXML
    private void handleDisconnect() {
        shutdown();

        connectionStatusLabel.setText("Disconnected");
        connectionStatusLabel.setStyle("-fx-text-fill: #c62828; -fx-font-weight: bold;");
        disconnectButton.setDisable(true);
        loadEquipmentButton.setDisable(true);
        filterComboBox.setDisable(true);
        updateButton.setDisable(true);

        try {
            openConnectionScreen();
        } catch (IOException e) {
            setFeedback("Failed to return to connection screen: " + e.getMessage(), FeedbackType.ERROR);
        }
    }

    private void openConnectionScreen() throws IOException {
        FXMLLoader loader = new FXMLLoader(
                getClass().getResource("/client/boundary/connection.fxml")
        );

        Parent root = loader.load();
        Stage stage = (Stage) disconnectButton.getScene().getWindow();
        stage.setOnCloseRequest(event -> Platform.exit());
        stage.setScene(new Scene(root));
        stage.centerOnScreen();
    }

    private void handleUnexpectedDisconnection(String reason) {
        Platform.runLater(() -> {
            connectionStatusLabel.setText("Disconnected");
            connectionStatusLabel.setStyle("-fx-text-fill: #c62828; -fx-font-weight: bold;");

            loadEquipmentButton.setDisable(true);
            filterComboBox.setDisable(true);
            updateButton.setDisable(true);

            disconnectButton.setText("Reconnect");
            disconnectButton.setDisable(false);

            setFeedback(reason, FeedbackType.ERROR);
        });
    }

    public void shutdown() {
        if (clientService != null) {
            clientService.setOnDisconnected(null);
            clientService.setOnEquipmentUpdated(null);
            clientService.disconnect();
        }
    }

    private String unwrapMessage(Throwable error) {
        Throwable cause = (error.getCause() != null) ? error.getCause() : error;
        return cause.getMessage() != null ? cause.getMessage() : cause.toString();
    }

    private enum FeedbackType {
        SUCCESS,
        ERROR,
        INFO
    }

    private void setFeedback(String message, FeedbackType type) {
        feedbackLabel.setText(message);
        switch (type) {
            case SUCCESS -> feedbackLabel.setStyle(
                    "-fx-text-fill: #1b7f2a; -fx-background-color: #e8f5e9; -fx-padding: 8 12 8 12; "
                            + "-fx-background-radius: 4; -fx-border-color: #a5d6a7; -fx-border-radius: 4; -fx-font-weight: bold;"
            );
            case ERROR -> feedbackLabel.setStyle(
                    "-fx-text-fill: #c62828; -fx-background-color: #ffebee; -fx-padding: 8 12 8 12; "
                            + "-fx-background-radius: 4; -fx-border-color: #ef9a9a; -fx-border-radius: 4; -fx-font-weight: bold;"
            );
            case INFO -> feedbackLabel.setStyle(
                    "-fx-text-fill: #1565c0; -fx-background-color: #e3f2fd; -fx-padding: 8 12 8 12; "
                            + "-fx-background-radius: 4; -fx-border-color: #90caf9; -fx-border-radius: 4; -fx-font-weight: bold;"
            );
        }
    }
}
