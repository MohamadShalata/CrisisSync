package server.dao;

import common.entity.Equipment;
import common.entity.EquipmentStatus;
import common.entity.EquipmentType;
import common.entity.Resource;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Data Access Object (DAO) for the equipment table in MySQL.
 * All 5 method signatures match JdbcResourceDAO in class_diagram_ecb.puml exactly.
 */
public class JdbcResourceDAO implements IResourceDAO {

    /**
     * Retrieves all equipment records ordered by equipment_id.
     */
    @Override
    public List<Equipment> findAllEquipment() throws SQLException {
        String sql = "SELECT equipment_id, equipment_type, status, current_station_id, " +
                "engine_hours, last_status_update, version " +
                "FROM equipment ORDER BY equipment_id";

        List<Equipment> equipmentList = new ArrayList<>();

        try (Connection conn = DBConnectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {

            while (rs.next()) {
                equipmentList.add(mapRowToEquipment(rs));
            }
        }
        return equipmentList;
    }

    /**
     * Retrieves a specific equipment record by its ID.
     */
    @Override
    public Optional<Equipment> findEquipmentById(int id)
            throws SQLException {

        String sql = "SELECT equipment_id, equipment_type, status, " +
                "current_station_id, engine_hours, last_status_update, " +
                "version FROM equipment WHERE equipment_id = ?";

        try (Connection conn = DBConnectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            // Set the equipment ID in the SQL query
            ps.setInt(1, id);

            try (ResultSet rs = ps.executeQuery()) {

                // Convert the retrieved database record into an Equipment object
                if (rs.next()) {
                    return Optional.of(mapRowToEquipment(rs));
                }
            }
        }

        // No equipment was found with the requested ID
        return Optional.empty();
    }

    /**
     * Retrieves all currently available resources (used for READ/filter demonstration in prototype).
     */
    @Override
    public List<Resource> findAvailableResources() throws SQLException {
        String sql = "SELECT equipment_id, equipment_type, status, current_station_id, " +
                "engine_hours, last_status_update, version " +
                "FROM equipment WHERE status = 'Available' ORDER BY equipment_id";

        List<Resource> availableList = new ArrayList<>();

        try (Connection conn = DBConnectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {

            while (rs.next()) {
                availableList.add(mapRowToEquipment(rs));
            }
        }
        return availableList;
    }

    /**
     * Full-system task package reservation (scheduled for Assignment 3 when Task and Personnel tables exist).
     */
    @Override
    public boolean lockAndReservePackage(List<Integer> resourceIds, int taskId) throws SQLException {
        throw new UnsupportedOperationException(
                "Task-level multi-resource reservation requires Task/Personnel tables (Assignment 3).");
    }

    /**
     * Atomically updates equipment status and station using Optimistic Locking.
     *
     * @return 1 if the row was updated (winner), 0 if a race condition conflict occurred.
     */
    @Override
    public int updateEquipmentWithLock(int id, EquipmentStatus status,
                                       int stationId, int version) throws SQLException {
        String sql;
        if (status == EquipmentStatus.RESERVED) {
            sql = "UPDATE equipment " +
                    "SET status = ?, current_station_id = ?, last_status_update = NOW(), version = version + 1 " +
                    "WHERE equipment_id = ? AND status = 'Available' AND version = ?";
        } else {
            sql = "UPDATE equipment " +
                    "SET status = ?, current_station_id = ?, last_status_update = NOW(), version = version + 1 " +
                    "WHERE equipment_id = ? AND version = ?";
        }

        try (Connection conn = DBConnectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setString(1, status.getDbValue());
            ps.setInt(2, stationId);
            ps.setInt(3, id);
            ps.setInt(4, version);

            return ps.executeUpdate();
        }
    }

    /**
     * Full-system resource release upon task completion (scheduled for Assignment 3 when Task tables exist).
     */
    @Override
    public void releaseOperationalResources(int taskId) throws SQLException {
        throw new UnsupportedOperationException(
                "Task-level resource release requires Task/Personnel tables (Assignment 3).");
    }

    private Equipment mapRowToEquipment(ResultSet rs) throws SQLException {
        int id = rs.getInt("equipment_id");
        EquipmentType type = EquipmentType.fromDbValue(rs.getString("equipment_type"));
        EquipmentStatus status = EquipmentStatus.fromDbValue(rs.getString("status"));
        int stationId = rs.getInt("current_station_id");
        int engineHours = rs.getInt("engine_hours");

        Timestamp ts = rs.getTimestamp("last_status_update");
        LocalDateTime lastUpdate = (ts != null) ? ts.toLocalDateTime() : LocalDateTime.now();

        int version = rs.getInt("version");

        return new Equipment(id, type, status, stationId, engineHours, lastUpdate, version);
    }
}