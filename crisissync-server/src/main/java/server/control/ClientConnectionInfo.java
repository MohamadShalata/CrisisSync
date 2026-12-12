package server.control;

public record ClientConnectionInfo(
        String clientId,
        String ipAddress,
        String hostName,
        String status
) {
}
