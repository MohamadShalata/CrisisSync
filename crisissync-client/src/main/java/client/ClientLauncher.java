package client;

/**
 * Non-Application bootstrapper class for packaging G2_Prototype_Client.jar.
 * Ensures clean JavaFX startup via 'java -jar G2_Prototype_Client.jar' on Liberica Full JDK 25 LTS.
 */
public final class ClientLauncher {

    private ClientLauncher() {
    }

    public static void main(String[] args) {
        ClientApplication.main(args);
    }
}
