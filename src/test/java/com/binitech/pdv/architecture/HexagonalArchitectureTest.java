package com.binitech.pdv.architecture;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.annotation.JsonIgnore;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.Logger;

class HexagonalArchitectureTest {
  private static final Set<String> AWAITING_BILLING_PORT = Set.of("BillingUseCaseImpl.java");

  @TempDir Path compiled;

  @Test
  void coreCompilesWithoutFrameworksAndDependenciesPointInward() throws Exception {
    compile("utils", compiled.toString());
    compile("domain", compiled + File.pathSeparator + jarOf(JsonIgnore.class));
    compile(
        "application",
        String.join(
            File.pathSeparator, compiled.toString(), jarOf(JsonIgnore.class), jarOf(Logger.class)));
  }

  private static String jarOf(Class<?> type) throws Exception {
    return Path.of(type.getProtectionDomain().getCodeSource().getLocation().toURI()).toString();
  }

  private void compile(String layer, String classpath) throws Exception {
    var compiler = ToolProvider.getSystemJavaCompiler();
    assertNotNull(compiler, "Use a JDK to check architecture");
    var args =
        new ArrayList<>(
            List.of(
                "--release",
                "25",
                "-encoding",
                "UTF-8",
                "-proc:none",
                "-classpath",
                classpath,
                "-sourcepath",
                compiled.toString(),
                "-d",
                compiled.toString()));
    try (var sources = Files.walk(Path.of("src/main/java/com/binitech/pdv", layer))) {
      args.addAll(
          sources
              .filter(p -> p.toString().endsWith(".java"))
              .filter(p -> !AWAITING_BILLING_PORT.contains(p.getFileName().toString()))
              .map(Path::toString)
              .toList());
    }
    assertEquals(
        0,
        compiler.run(null, null, null, args.toArray(String[]::new)),
        layer + " must not depend on adapters, config, Spring or persistence libraries");
  }
}
