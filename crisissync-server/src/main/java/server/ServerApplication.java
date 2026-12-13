package server;

import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Stage;
import server.boundary.ServerMonitorController;
import server.control.CrisisSyncServer;

import java.io.IOException;

public class ServerApplication extends Application {

    private static final int PORT = 5555;

    private CrisisSyncServer server;

    @Override
    public void start(Stage stage) throws Exception {
        // Load the server monitoring GUI
        FXMLLoader loader = new FXMLLoader(
                getClass().getResource(
                        "/server/boundary/server-monitor.fxml"
                )
        );

        Parent root = loader.load();

        // Retrieve the controller created by FXMLLoader
        ServerMonitorController controller = loader.getController();

        // Create the server application window
        Scene scene = new Scene(root);

        stage.setTitle("CrisisSync Server Monitor");
        stage.setScene(scene);
        stage.show();

        // Create and start the OCSF server
        server = new CrisisSyncServer(PORT);


        // The server calls this method whenever a client's connection status changes.
        server.setOnClientStatusChanged(controller::updateClientConnection);

        // The server calls this method whenever a new log message is generated.
        server.setOnLog(controller::appendAuditLog);

        try {
            server.listen();
            controller.updateServerStatus(true, PORT);

        } catch (IOException e) {

            controller.updateServerStatus(false, PORT);
            controller.appendAuditLog("[ERROR] Failed to start server: " + e.getMessage());
        }
    }

    @Override
    public void stop() {

        // Close the server and all client connections
        if (server != null) {
            try {
                server.close();
                System.out.println("Server closed successfully.");

            } catch (IOException e) {
                System.err.println("Failed to close server: " + e.getMessage());
            }
        }
    }

    public static void main(String[] args) {
        // Launch the JavaFX application
        launch(args);
    }
}