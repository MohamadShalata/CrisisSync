package server.control;


import il.ac.braude.ocsfplus.server.EnhancedServer;

import java.time.format.DateTimeFormatter;


public class CrisisSyncServer extends EnhancedServer {

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss");

    // I should add here DAO field and receive it in the constructor

    public CrisisSyncServer(int port) {
        super(port);
    }
}
