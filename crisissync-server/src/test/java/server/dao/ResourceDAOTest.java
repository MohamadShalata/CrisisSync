package server.dao;

import common.entity.Equipment;
import common.entity.EquipmentStatus;
import org.junit.jupiter.api.Test;

import java.sql.SQLException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ResourceDAOTest {

    private final IResourceDAO resourceDAO = new JdbcResourceDAO();
    @Test
    void testFindAllEquipment() throws SQLException {
        List<Equipment> list = resourceDAO.findAllEquipment();
        assertEquals(5, list.size(), "Expected 5 equipment rows from crisissync_proto");
        for (Equipment eq : list) {
            System.out.println(eq);
        }
    }

    @Test
    void testOptimisticLocking() throws SQLException {
        Equipment item101 = resourceDAO.findAllEquipment().stream()
                .filter(e -> e.getResourceId() == 101)
                .findFirst()
                .orElseThrow();

        int version = item101.getVersion();

        // First update with matching version must succeed (returns 1)
        int winnerResult = resourceDAO.updateEquipmentWithLock(101, EquipmentStatus.RESERVED, 2, version);
        assertEquals(1, winnerResult);

        // Second update with old version must fail (returns 0)
        int loserResult = resourceDAO.updateEquipmentWithLock(101, EquipmentStatus.RESERVED, 3, version);
        assertEquals(0, loserResult);

        // Restore item 101 back to Available at station 1
        resourceDAO.updateEquipmentWithLock(101, EquipmentStatus.AVAILABLE, 1, version + 1);
    }
}