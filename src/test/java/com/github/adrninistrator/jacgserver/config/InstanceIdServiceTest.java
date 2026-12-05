package com.github.adrninistrator.jacgserver.config;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * 实例标识与多实例隔离相关验证。
 */
public class InstanceIdServiceTest {

    @AfterEach
    public void tearDown() {
        System.clearProperty(InstanceIdService.INSTANCE_ID_ENV);
    }

    @Test
    public void testSanitize() {
        Assertions.assertEquals("host_34567", InstanceIdService.sanitize("host:34567"));
        Assertions.assertEquals("a_b-c", InstanceIdService.sanitize("a.b-c"));
        Assertions.assertEquals(InstanceIdService.DEFAULT_INSTANCE_ID, InstanceIdService.sanitize(""));
    }

    @Test
    public void testCustomInstanceId() {
        System.setProperty(InstanceIdService.INSTANCE_ID_ENV, "node:1");
        InstanceIdService service = new InstanceIdService();
        Assertions.assertEquals("node_1", service.getInstanceId());

        System.setProperty(InstanceIdService.INSTANCE_ID_ENV, "node-A");
        Assertions.assertEquals("node_1", service.getInstanceId(), "实例标识应缓存");
    }

    @Test
    public void testDefaultInstanceId() {
        System.clearProperty(InstanceIdService.INSTANCE_ID_ENV);
        InstanceIdService service = new InstanceIdService();
        String instanceId = service.getInstanceId();
        Assertions.assertNotNull(instanceId);
        Assertions.assertFalse(instanceId.trim().isEmpty());
        Assertions.assertEquals(instanceId, InstanceIdService.sanitize(instanceId));
    }
}