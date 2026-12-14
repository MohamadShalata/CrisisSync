package server;

import javafx.application.Application;
import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Stage;
import server.boundary.ServerMonitorController;

public class ServerApplication extends Application {

    @Override
    public void start(Stage stage) throws Exception {
        FXMLLoader loader = new FXMLLoader(
                getClass().getResource("/server/boundary/server-monitor.fxml")
        );

        Parent root = loader.load();
        ServerMonitorController controller = loader.getController();

        Scene scene = new Scene(root);
        stage.setTitle("CrisisSync Server Monitor (Group G2)");
        stage.setScene(scene);

        stage.setOnCloseRequest(event -> {
            if (controller != null) {
                controller.shutdown();
            }
            Platform.exit();
        });

        stage.show();
    }

    public static void main(String[] args) {
        launch(args);
    }
}
