package client;

import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Stage;

public class ClientApplication extends Application {

    @Override
    public void start(Stage primaryStage) throws Exception {

        // Load the connection screen from the FXML file
        FXMLLoader loader = new FXMLLoader(
                getClass().getResource("/client/boundary/connection.fxml")
        );

        // Load the root layout
        Parent root = loader.load();

        // Create the scene
        Scene scene = new Scene(root);

        // Configure the application window
        primaryStage.setTitle("CrisisSync Client");
        primaryStage.setScene(scene);

        // Display the application window
        primaryStage.show();
    }

    public static void main(String[] args) {
        launch(args);
    }
}