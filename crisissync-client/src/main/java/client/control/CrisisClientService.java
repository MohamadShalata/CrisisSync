package client.control;

import java.util.function.Consumer;
import il.ac.braude.ocsfplus.client.EnhancedClient;
import java.io.IOException;

public class CrisisClientService {

    private final EnhancedClient client;

    public CrisisClientService(String host, int port) {
        client = new EnhancedClient(host, port);
    }

    public void connect() throws IOException {
        client.connect();
    }

    public void disconnect() {
        client.disconnect();
    }

    public boolean isConnected() {
        return client.isConnected();
    }

    public void setOnDisconnected(Consumer<String> callback) {
        client.setOnDisconnected(callback);
    }
}