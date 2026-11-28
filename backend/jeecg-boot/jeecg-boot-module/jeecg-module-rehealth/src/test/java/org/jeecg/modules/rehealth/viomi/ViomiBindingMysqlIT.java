package org.jeecg.modules.rehealth.viomi;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.jeecg.modules.rehealth.mobile.dto.DeviceBindRequestDto;
import org.jeecg.modules.rehealth.repository.impl.JdbcSoftwareDbReHealthBusinessRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

import java.sql.DriverManager;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(named = "p0.mysql.port", matches = "[0-9]+")
class ViomiBindingMysqlIT {
    @Test
    void lookupRequiresHashedBindingManufacturerAndAnActiveAccount() throws Exception {
        String url = "jdbc:mysql://127.0.0.1:" + System.getProperty("p0.mysql.port")
                + "/p0_test?useSSL=false&allowPublicKeyRetrieval=true";
        try (var conn = DriverManager.getConnection(url, "fixture", "fixture_only")) {
            conn.setAutoCommit(false);
            try {
                var jdbc = new JdbcTemplate(new SingleConnectionDataSource(conn, true));
                var repo = new JdbcSoftwareDbReHealthBusinessRepository(jdbc, new ObjectMapper());
                jdbc.update("INSERT INTO sys_user (id,status,del_flag) VALUES ('owner-A',1,0),('owner-B',1,0)");
                var binding = new DeviceBindRequestDto();
                String imei = "123456789012345";
                binding.deviceId = ViomiPullService.deviceId(imei);
                binding.manufacturer = "VIOMI";
                binding.hardwareAddressHash = ViomiPullService.sha256(imei);
                repo.recordDeviceBinding("owner-A", binding);
                assertEquals(List.of("owner-A"), repo.activeViomiOwners(binding.deviceId));
                repo.recordDeviceBinding("owner-B", binding);
                assertEquals(2, repo.activeViomiOwners(binding.deviceId).size());
                jdbc.update("UPDATE sys_user SET del_flag=1 WHERE id='owner-B'");
                assertEquals(List.of("owner-A"), repo.activeViomiOwners(binding.deviceId));
                jdbc.update("UPDATE rehealth_device_binding SET hardware_address_hash = REPEAT('a',64) WHERE user_id='owner-A'");
                assertTrue(repo.activeViomiOwners(binding.deviceId).isEmpty());
            } finally {
                conn.rollback();
            }
        }
    }
}
