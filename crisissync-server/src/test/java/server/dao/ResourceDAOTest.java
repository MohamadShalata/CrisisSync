package server.dao;

import common.entity.Equipment;
import common.entity.EquipmentStatus;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.sql.SQLException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class ResourceDAOTest {

    private final IResourceDAO resourceDAO = new JdbcResourceDAO();

    @BeforeEach
    void requireLiveMySql() {
        boolean dbReachable;
        try {
            DBConnectionManager.verifyConnection();
            dbReachable = true;
        } catch (SQLException ex) {
            dbReachable = false;
        }
        Assumptions.assumeTrue(dbReachable,
                "Skipping live MySQL DAO integration test (MySQL not reachable with current credentials).");
    }

    @Test
    void testFindAllEquipment() throws SQLException {
        List<Equipment> list = resourceDAO.findAllEquipment();
        assertFalse(list.isEmpty(), "Expected equipment rows from crisissync_proto");
    }

    @Test
    void testOptimisticLocking() throws SQLException {
        Equipment item101 = resourceDAO.findAllEquipment().stream()
                .filter(e -> e.getResourceId() == 101)
                .findFirst()
                .orElseThrow();

        // Ensure item 101 starts in Available state for the reservation lock test
        if (item101.getStatus() != EquipmentStatus.AVAILABLE) {
            resourceDAO.updateEquipmentWithLock(101, EquipmentStatus.AVAILABLE, 1, item101.getVersion());
            item101 = resourceDAO.findEquipmentById(101).orElseThrow();
        }

        int version = item101.getVersion();

        // First update with matching version must succeed (returns 1)
        int winnerResult = resourceDAO.updateEquipmentWithLock(101, EquipmentStatus.RESERVED, 2, version);
        assertEquals(1, winnerResult);

        // Second update with stale version must fail (returns 0)
        int loserResult = resourceDAO.updateEquipmentWithLock(101, EquipmentStatus.RESERVED, 3, version);
        assertEquals(0, loserResult);

        // Restore item 101 back to Available at station 1
        int restoreResult = resourceDAO.updateEquipmentWithLock(101, EquipmentStatus.AVAILABLE, 1, version + 1);
        assertEquals(1, restoreResult);
    }
}
