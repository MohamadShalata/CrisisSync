package server.control;

import common.entity.Equipment;
import common.entity.EquipmentStatus;
import server.dao.IResourceDAO;
import server.dao.JdbcResourceDAO;

import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

/**
 * Domain controller for equipment and resource pool operations.
 * Enforces strict ECB layering: CrisisSyncServer / boundaries delegate through server.control to server.dao.
 */
public class LogisticsController {

    private final IResourceDAO resourceDAO;

    public LogisticsController() {
        this(new JdbcResourceDAO());
    }

    public LogisticsController(IResourceDAO resourceDAO) {
        this.resourceDAO = resourceDAO;
    }

    public void verifyPersistence() throws SQLException {
        resourceDAO.verifyConnection();
    }

    public List<Equipment> getAllEquipment() throws SQLException {
        return resourceDAO.findAllEquipment();
    }

    public List<Equipment> filterEquipmentByStatus(EquipmentStatus status) throws SQLException {
        return resourceDAO.findEquipmentByStatus(status);
    }

    public Optional<Equipment> findEquipmentById(int id) throws SQLException {
        return resourceDAO.findEquipmentById(id);
    }

    public boolean updateEquipmentWithLock(int id, EquipmentStatus status,
                                           int stationId, int version, int userId) throws SQLException {
        return resourceDAO.updateEquipmentWithLock(id, status, stationId, version) == 1;
    }
}
