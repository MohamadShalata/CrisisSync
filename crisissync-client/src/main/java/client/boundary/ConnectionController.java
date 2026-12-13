package client.boundary;

import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Stage;
import client.control.CrisisClientService;
import java.io.IOException;
import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;

public class ConnectionController {

    private CrisisClientService clientService;

    @FXML
    private TextField ipField;

    @FXML
    private TextField portField;

    @FXML
    private Label statusLabel;

    @FXML
    private void handleConnect() {

        // Retrieve the values entered by the user
        String ip = ipField.getText().trim();
        String portText = portField.getText().trim();

        // Validate the IP address
        if (ip.isEmpty()) {
            showError("Please enter a server IP address.");
            return;
        }

        // Convert the port text into an integer
        int port;

        try {
            port = Integer.parseInt(portText);
        } catch (NumberFormatException e) {
            showError("Please enter a valid port number.");
            return;
        }

        // Validate the port number
        if (port < 1 || port > 65535) {
            showError("Port must be between 1 and 65535.");
            return;
        }

        // Create the client communication service
        clientService = new CrisisClientService(ip, port);

        // Establish the connection to the server
        try {
            clientService.connect();

        } catch (IOException e) {
            clientService.disconnect();
            clientService = null;

            showError(
                    "Unable to connect to the server.\n" +
                    "Please check that the server is running " +
                    "and that the IP address and port are correct."
            );

            System.err.println("Connection failed: " + e.getMessage());
            return;
        }

        // Display successful connection feedback
        statusLabel.setText("Connected successfully.");
        statusLabel.setStyle("-fx-text-fill: green;");

        // Open the equipment dashboard
        try {
            openEquipmentDashboard();

        } catch (IOException e) {

            // Remove callbacks before closing the connection
            clientService.setOnDisconnected(null);
            clientService.setOnEquipmentUpdated(null);

            // Close the unused connection
            clientService.disconnect();
            clientService = null;

            showError(
                    "Unable to open the equipment dashboard.\n" +
                            "Please try again."
            );

            System.err.println("Dashboard loading failed: " + e.getMessage());
        }
    }

    // Display an error message to the user
    private void showError(String message) {
        statusLabel.setText(message);
        statusLabel.setStyle("-fx-text-fill: red;");
    }

    private void openEquipmentDashboard() throws IOException {


        // Load the equipment dashboard
        FXMLLoader loader = new FXMLLoader(
                getClass().getResource("/client/boundary/equipment.fxml")
        );

        Parent root = loader.load();

        // Retrieve the equipment controller
        EquipmentController controller = loader.getController();

        // Pass the existing server connection
        controller.setClientService(clientService);

        // Retrieve the current application window
        Stage stage = (Stage) ipField.getScene().getWindow();

        // Disconnect cleanly when the user closes the application window
        stage.setOnCloseRequest(event -> {
            if (clientService != null) {
                clientService.setOnDisconnected(null);
                clientService.setOnEquipmentUpdated(null);
                clientService.disconnect();
            }
        });

        // Replace the connection screen with the dashboard
        stage.setScene(new Scene(root));
        stage.centerOnScreen();
    }
}