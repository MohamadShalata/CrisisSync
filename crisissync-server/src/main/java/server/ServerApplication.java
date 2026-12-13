package server;

import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Stage;

public class ServerApplication extends Application {

    @Override
    public void start(Stage stage) throws Exception {

        // Load the server monitoring GUI
        FXMLLoader loader = new FXMLLoader(
                getClass().getResource(
                        "/server/boundary/server-monitor.fxml"
                )
        );

        Parent root = loader.load();

        // Create the server application window
        Scene scene = new Scene(root);
        stage.setTitle("CrisisSync Server Monitor");
        stage.setScene(scene);
        stage.show();
    }

    public static void main(String[] args) {
        // Launch the JavaFX application
        launch(args);
    }
}