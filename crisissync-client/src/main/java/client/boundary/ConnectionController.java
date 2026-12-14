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

        // Retrieve the connection details entered by the user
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

        // Disable the button during the connection attempt.
        connectButton.setDisable(true);
        statusLabel.setText("Connecting to " + ip + ":" + port + "...");
        statusLabel.setStyle("-fx-text-fill: #1565c0; -fx-font-weight: bold;");

        // Create the client communication service.
        clientService = new CrisisClientService(ip, port);

        try {
            clientService.connect();

        } catch (IOException e) {

            // Clean up the failed connection attempt.
            clientService.disconnect();
            clientService = null;

            connectButton.setDisable(false);

            showError("Unable to connect to the server.\n" +
                    "Please check that the server is running " +
                    "and that the IP address and port are correct."
            );
            return;
        }

        // Display successful connection feedback.
        statusLabel.setText("Connected successfully.");
        statusLabel.setStyle("-fx-text-fill: #1b7f2a; -fx-font-weight: bold;");

        // Open the equipment dashboard.
        try {
            openEquipmentDashboard();

        } catch (IOException e) {

            // Remove callbacks before closing the connection.
            clientService.setOnDisconnected(null);
            clientService.setOnEquipmentUpdated(null);

            // Close the unused connection.
            clientService.disconnect();
            clientService = null;

            connectButton.setDisable(false);

            showError(
                    "Unable to open the equipment dashboard.\n" +
                            "Please try again."
            );
        }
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
