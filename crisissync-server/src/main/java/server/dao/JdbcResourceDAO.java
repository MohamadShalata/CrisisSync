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
 * Data Access Object (DAO) for the Equipment table in MySQL.
 * All core method signatures match JdbcResourceDAO in class_diagram_ecb.puml.
 */
public class JdbcResourceDAO implements IResourceDAO {

    /**
     * Retrieves all equipment records ordered by equipment_id.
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
     * Retrieves a specific equipment record by its ID.
     */
    @Override
    public Optional<Equipment> findEquipmentById(int id)
            throws SQLException {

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
     * Retrieves equipment records matching a specific status.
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
     * Retrieves all currently available resources (used for READ/filter demonstration in prototype).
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
     * Full-system task package reservation (scheduled for Assignment 3 when Task and Personnel tables exist).
     */
    @Override
    public boolean lockAndReservePackage(List<Integer> resourceIds, int taskId) throws SQLException {
        throw new UnsupportedOperationException(
                "Task-level multi-resource reservation requires Task/Personnel tables (Assignment 3).");
    }

    /**
     * Atomically updates equipment status and station using Optimistic Locking.
     * - Transitioning TO 'Reserved' strictly enforces status = 'Available' AND version = ?.
     * - Transitioning TO 'Available' or 'OutOfService' enforces version = ? to prevent lost updates.
     *
     * @return 1 if the row was updated (winner), 0 if a race condition or state conflict occurred.
     */
    @Override
    public int updateEquipmentWithLock(int id, EquipmentStatus status,
                                       int stationId, int version) throws SQLException {
        String sql;
        if (status == EquipmentStatus.RESERVED) {
            sql = "UPDATE Equipment " +
                    "SET status = ?, current_station_id = ?, last_status_update = NOW(), version = version + 1 " +
                    "WHERE equipment_id = ? AND status = 'Available' AND version = ?";
        } else {
            sql = "UPDATE Equipment " +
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