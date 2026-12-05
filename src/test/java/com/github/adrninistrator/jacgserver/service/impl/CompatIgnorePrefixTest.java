package com.github.adrninistrator.jacgserver.service.impl;

import com.github.adrninistrator.jacgserver.exception.ExecuteException;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * ignoreEntries 前缀校验测试（2026-11-21）。
 * <p>
 * 包前缀必须以 . 结尾，避免 com.foo 误伤 com.foobar；类前缀写完整类名；不支持通配符。
 */
public class CompatIgnorePrefixTest {

    @Test
    public void testValidPrefixes() {
        CompatServiceImpl.validateIgnorePrefix("com.foo.");
        CompatServiceImpl.validateIgnorePrefix("com.foo.Bar");
        CompatServiceImpl.validateIgnorePrefix("com.foo.Bar$Inner");
        CompatServiceImpl.validateIgnorePrefix("javax.servlet.");
    }

    @Test
    public void testPackagePrefixWithoutDotRejected() {
        ExecuteException e1 = Assertions.assertThrows(ExecuteException.class,
                () -> CompatServiceImpl.validateIgnorePrefix("com.foo"));
        Assertions.assertTrue(e1.getMessage().contains("必须以 . 结尾"), e1.getMessage());

        ExecuteException e2 = Assertions.assertThrows(ExecuteException.class,
                () -> CompatServiceImpl.validateIgnorePrefix("com.foo.bar"));
        Assertions.assertTrue(e2.getMessage().contains("必须以 . 结尾"), e2.getMessage());
    }

    @Test
    public void testWildcardRejected() {
        ExecuteException e = Assertions.assertThrows(ExecuteException.class,
                () -> CompatServiceImpl.validateIgnorePrefix("com.foo.*"));
        Assertions.assertTrue(e.getMessage().contains("通配符"), e.getMessage());
    }
}