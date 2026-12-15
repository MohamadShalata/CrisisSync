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
 * DAO for managing Equipment records in MySQL.
 */
public class JdbcResourceDAO implements IResourceDAO {

    /**
     * Verifies that the underlying MySQL connection is reachable and valid.
     */
    @Override
    public void verifyConnection() throws SQLException {
        DBConnectionManager.verifyConnection();
    }

    /**
     * Gets all equipment ordered by ID.
     */
    @Override
    public List<Equipment> findAllEquipment() throws SQLException {
        String sql = "SELECT equipment_id, equipment_type, status, current_station_id, " +
                "engine_hours, last_status_update, version " +
                "FROM Equipment ORDER BY equipment_id";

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
     * Finds a single equipment item by its ID.
     */
    @Override
    public Optional<Equipment> findEquipmentById(int id) throws SQLException {
        String sql = "SELECT equipment_id, equipment_type, status, " +
                "current_station_id, engine_hours, last_status_update, " +
                "version FROM Equipment WHERE equipment_id = ?";

        try (Connection conn = DBConnectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setInt(1, id);

            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(mapRowToEquipment(rs));
                }
            }
        }
        return Optional.empty();
    }

    /**
     * Filters equipment by status (returns all if status is null).
     */
    @Override
    public List<Equipment> findEquipmentByStatus(EquipmentStatus status) throws SQLException {
        if (status == null) {
            return findAllEquipment();
        }

        String sql = "SELECT equipment_id, equipment_type, status, current_station_id, " +
                "engine_hours, last_status_update, version " +
                "FROM Equipment WHERE status = ? ORDER BY equipment_id";

        List<Equipment> filteredList = new ArrayList<>();

        try (Connection conn = DBConnectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setString(1, status.getDbValue());

            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    filteredList.add(mapRowToEquipment(rs));
                }
            }
        }
        return filteredList;
    }

    /**
     * Gets all currently available equipment.
     */
    @Override
    public List<Resource> findAvailableResources() throws SQLException {
        String sql = "SELECT equipment_id, equipment_type, status, current_station_id, " +
                "engine_hours, last_status_update, version " +
                "FROM Equipment WHERE status = 'Available' ORDER BY equipment_id";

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
     * Multi-resource reservation (scheduled for Assignment 3).
     */
    @Override
    public boolean lockAndReservePackage(List<Integer> resourceIds, int taskId) throws SQLException {
        throw new UnsupportedOperationException(
                "Task-level multi-resource reservation requires Task/Personnel tables (Assignment 3).");
    }

    /**
     * Updates equipment status and station safely using a pessimistic row lock.
     */
    @Override
    public int updateEquipmentWithLock(int id, EquipmentStatus status,
                                       int stationId, int version) throws SQLException {

        String lockSql = "SELECT status, current_station_id, version FROM Equipment WHERE equipment_id = ? FOR UPDATE";
        String updateSql = "UPDATE Equipment " +
                "SET status = ?, current_station_id = ?, version = version + 1, last_status_update = NOW() " +
                "WHERE equipment_id = ?";

        Connection conn = null;
        try {
            conn = DBConnectionManager.getConnection();
            DBConnectionManager.beginTransaction(conn);

            // Lock the row in MySQL until this transaction finishes
            try (PreparedStatement lockPs = conn.prepareStatement(lockSql)) {
                lockPs.setInt(1, id);
                try (ResultSet rs = lockPs.executeQuery()) {
                    if (!rs.next()) {
                        DBConnectionManager.rollback(conn);
                        return 0; // Equipment not found
                    }

                    EquipmentStatus currentStatus = EquipmentStatus.fromDbValue(rs.getString("status"));
                    int currentStation = rs.getInt("current_station_id");
                    int currentVersion = rs.getInt("version");

                    // Reject if another client already updated this row
                    if (currentVersion != version) {
                        DBConnectionManager.rollback(conn);
                        return 0;
                    }

                    // Only available equipment can be reserved
                    if (status == EquipmentStatus.RESERVED && currentStatus != EquipmentStatus.AVAILABLE) {
                        DBConnectionManager.rollback(conn);
                        return 0;
                    }

                    // Skip database write if nothing actually changed
                    if (currentStatus == status && currentStation == stationId) {
                        DBConnectionManager.rollback(conn);
                        return 1;
                    }
                }
            }

            // Apply the update and release the lock
            int rowsAffected;
            try (PreparedStatement updatePs = conn.prepareStatement(updateSql)) {
                updatePs.setString(1, status.getDbValue());
                updatePs.setInt(2, stationId);
                updatePs.setInt(3, id);
                rowsAffected = updatePs.executeUpdate();
            }

            DBConnectionManager.commit(conn);
            return rowsAffected;

        } catch (SQLException e) {
            DBConnectionManager.rollbackQuietly(conn);
            throw e;
        } finally {
            if (conn != null) {
                conn.close();
            }
        }
    }

    /**
     * Releases resources upon task completion (scheduled for Assignment 3).
     */
    @Override
    public void releaseOperationalResources(int taskId) throws SQLException {
        throw new UnsupportedOperationException(
                "Task-level resource release requires Task/Personnel tables (Assignment 3).");
    }

    /**
     * Converts a database row into an Equipment object.
     */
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