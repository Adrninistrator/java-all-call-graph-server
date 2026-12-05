package com.github.adrninistrator.jacgserver.service.impl;

import com.github.adrninistrator.jacgserver.exception.ExecuteException;
import com.github.adrninistrator.jacgserver.model.vo.CompatUnpackResultVO;
import com.github.adrninistrator.jacgserver.service.ConfigService;
import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream;
import org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * unpack_compat_input 服务实现验证（2026-11-11）
 *
 * <p>验证解压目录位于输出根目录 _jacg_unpack 下、建议路径为解压根目录（不写死 apps/lib）、拒绝越界解压目录。
 */
public class CompatUnpackInputTest {

    @Test
    public void testUnpackToDefaultDir() throws Exception {
        File outputRoot = Files.createTempDirectory("compat-unpack-root").toFile();
        File archive = new File(outputRoot, "app.tar.gz");
        writeTarGz(archive);

        CompatServiceImpl service = new CompatServiceImpl();
        ConfigService configService = Mockito.mock(ConfigService.class);
        Mockito.when(configService.getOutputRootPath()).thenReturn(outputRoot.getAbsolutePath());
        ReflectionTestUtils.setField(service, "configService", configService);

        try {
            CompatUnpackResultVO vo = service.unpackCompatInput(null, archive.getAbsolutePath(), null);
            System.out.println("[unpack-service] " + vo.getUnpackDir() + " jars=" + vo.getSuggestedJarPaths());
            Assertions.assertTrue(vo.getUnpackDir().replace('\\', '/')
                    .contains("/_jacg_unpack/app_"), "解压目录应在 _jacg_unpack 下: " + vo.getUnpackDir());
            Assertions.assertEquals(1, vo.getSuggestedJarPaths().size());
            Assertions.assertEquals(new File(vo.getUnpackDir()).getAbsolutePath(), vo.getSuggestedJarPaths().get(0));
            Assertions.assertTrue(new File(vo.getUnpackDir(), "apps/app.jar").isFile());
            Assertions.assertNotNull(vo.getJarDirs());
            Assertions.assertFalse(vo.getJarDirs().isEmpty(), "应返回含 jar 子目录信息");
            Assertions.assertEquals(1, vo.getJarDirs().get(0).getJarCount());
        } finally {
            deleteRecursively(outputRoot);
        }
    }

    @Test
    public void testRejectOutOfRootUnpackDir() throws Exception {
        File outputRoot = Files.createTempDirectory("compat-unpack-root2").toFile();
        File archive = new File(outputRoot, "app.tar.gz");
        writeTarGz(archive);
        File outside = Files.createTempDirectory("compat-unpack-outside").toFile();

        CompatServiceImpl service = new CompatServiceImpl();
        ConfigService configService = Mockito.mock(ConfigService.class);
        Mockito.when(configService.getOutputRootPath()).thenReturn(outputRoot.getAbsolutePath());
        ReflectionTestUtils.setField(service, "configService", configService);

        try {
            File target = new File(outside, "unpacked");
            Assertions.assertThrows(ExecuteException.class,
                    () -> service.unpackCompatInput(null, archive.getAbsolutePath(), target.getAbsolutePath()));
            Assertions.assertFalse(new File(target, "apps/app.jar").exists());
        } finally {
            deleteRecursively(outputRoot);
            deleteRecursively(outside);
        }
    }

    private void writeTarGz(File archive) throws Exception {
        try (FileOutputStream fileOut = new FileOutputStream(archive);
             GzipCompressorOutputStream gzipOut = new GzipCompressorOutputStream(fileOut);
             TarArchiveOutputStream tarOut = new TarArchiveOutputStream(gzipOut)) {
            addEntry(tarOut, "apps/app.jar", "app");
            addEntry(tarOut, "lib/dep.jar", "dep");
            addEntry(tarOut, "../evil.txt", "evil");
        }
    }

    private void addEntry(TarArchiveOutputStream tarOut, String name, String content) throws Exception {
        byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
        TarArchiveEntry entry = new TarArchiveEntry(name);
        entry.setSize(bytes.length);
        tarOut.putArchiveEntry(entry);
        tarOut.write(bytes);
        tarOut.closeArchiveEntry();
    }

    private void deleteRecursively(File file) {
        if (file == null || !file.exists()) {
            return;
        }
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) {
                deleteRecursively(child);
            }
        }
        file.delete();
    }
}