package client.boundary;

import client.control.CrisisClientService;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.stage.Stage;
import java.util.concurrent.TimeoutException;

import java.io.IOException;

public class ConnectionController {

    private CrisisClientService clientService;

    @FXML
    private TextField ipField;

    @FXML
    private TextField portField;

    @FXML
    private Button connectButton;

    @FXML
    private Label statusLabel;

    @FXML
    private void handleConnect() {

        // Prevent multiple simultaneous connection attempts.
        if (connectButton.isDisabled()) {
            return;
        }

        String ip = ipField.getText().trim();
        String portText = portField.getText().trim();

        if (ip.isEmpty()) {
            showError("Please enter a Server IP address.");
            return;
        }

        int port;

        try {
            port = Integer.parseInt(portText);

            if (port < 1 || port > 65535) {
                showError("Port must be between 1 and 65535.");
                return;
            }
        } catch (NumberFormatException e) {
            showError("Please enter a valid numeric port.");
            return;
        }

        setConnectionControlsDisabled(true);

        statusLabel.setText("Connecting to " + ip + ":" + port + "...");
        statusLabel.setStyle(
                "-fx-text-fill: #1565c0; -fx-font-weight: bold;"
        );

        // Each connection attempt uses its own client service.
        CrisisClientService service = new CrisisClientService(ip, port);

        // Attempt to connect with a three-second application timeout.
        service.connectAsync(3).whenComplete((result, error) ->
                Platform.runLater(() -> {

                    if (error != null) {
                        clientService = null;
                        setConnectionControlsDisabled(false);

                        if (error instanceof TimeoutException) {
                            showError(
                                    "Connection timed out \n" +
                                            "Please check the server IP address and port."
                            );
                        } else {
                            showError(
                                    "Unable to connect to the server.\n" +
                                            "Please check that the server is running " +
                                            "and that the IP address and port are correct."
                            );
                        }

                        return;
                    }

                    clientService = service;

                    statusLabel.setText("Connected successfully.");
                    statusLabel.setStyle(
                            "-fx-text-fill: #1b7f2a; -fx-font-weight: bold;"
                    );

                    try {
                        openEquipmentDashboard();

                    } catch (IOException | RuntimeException e) {

                        clientService.setOnDisconnected(null);
                        clientService.setOnEquipmentUpdated(null);
                        clientService.disconnect();
                        clientService = null;

                        setConnectionControlsDisabled(false);

                        showError(
                                "Unable to open the equipment dashboard.\n" +
                                        "Please try again."
                        );
                    }
                })
        );
    }

    private void setConnectionControlsDisabled(boolean disabled) {
        connectButton.setDisable(disabled);
        ipField.setDisable(disabled);
        portField.setDisable(disabled);
    }

    private void showError(String message) {
        statusLabel.setText(message);
        statusLabel.setStyle("-fx-text-fill: #c62828; -fx-font-weight: bold;");
    }

    private void openEquipmentDashboard() throws IOException {
        FXMLLoader loader = new FXMLLoader(
                getClass().getResource("/client/boundary/equipment.fxml")
        );

        Parent root = loader.load();
        EquipmentController controller = loader.getController();
        controller.setClientService(clientService);

        Stage stage = (Stage) ipField.getScene().getWindow();
        stage.setOnCloseRequest(event -> {
            controller.shutdown();
            Platform.exit();
        });
        stage.setScene(new Scene(root));
        stage.centerOnScreen();
    }
}
