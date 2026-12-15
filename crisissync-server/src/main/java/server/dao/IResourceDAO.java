package server.dao;

import common.entity.Equipment;
import common.entity.EquipmentStatus;
import common.entity.Resource;

import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

public interface IResourceDAO {
    void verifyConnection() throws SQLException;

    List<Equipment> findAllEquipment() throws SQLException;

    Optional<Equipment> findEquipmentById(int id) throws SQLException;

    List<Equipment> findEquipmentByStatus(EquipmentStatus status) throws SQLException;

    List<Resource> findAvailableResources() throws SQLException;

    boolean lockAndReservePackage(List<Integer> resourceIds, int taskId) throws SQLException;

    int updateEquipmentWithLock(int id, EquipmentStatus status,
                                int stationId, int version) throws SQLException;

    void releaseOperationalResources(int taskId) throws SQLException;
}