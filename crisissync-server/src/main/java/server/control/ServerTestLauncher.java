package server.control;

import java.io.IOException;

public class ServerTestLauncher {

    public static void main(String[] args) {

        // Create a server on port 5555
        CrisisSyncServer server = new CrisisSyncServer(5555);

        try {
            // Start listening for incoming client connections
            server.listen();

            System.out.println("Server is listening on port 5555.");

        } catch (IOException e) {
            System.out.println("Failed to start server: " + e.getMessage());
        }
    }
}