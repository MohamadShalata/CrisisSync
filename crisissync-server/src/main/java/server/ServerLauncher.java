package server;

/**
 * Non-Application bootstrapper class for packaging G2_Prototype_Server.jar.
 * Ensures clean JavaFX startup via 'java -jar G2_Prototype_Server.jar' on Liberica Full JDK 25 LTS.
 */
public final class ServerLauncher {

    private ServerLauncher() {
    }

    public static void main(String[] args) {
        ServerApplication.main(args);
    }
}
