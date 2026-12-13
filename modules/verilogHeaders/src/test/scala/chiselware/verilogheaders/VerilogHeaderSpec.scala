// SPDX-FileCopyrightText: Rocksavage Technology, Inc.
// SPDX-License-Identifier: Apache-2.0

package org.chiselware.verilogheaders

import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.{ Files, Path }
import scala.jdk.CollectionConverters._

class VerilogHeaderSpec extends munit.FunSuite {

  private val prov = VerilogHeader.Provenance(
    core = "00-000-dff",
    tag = "certified/1.2.0",
    commit = "3f9c2a1b7e40",
    dirty = false,
    coreVersion = "1.2.0",
    cwVersion = "0.8.4",
    generated = "2026-10-17 18:26:04 UTC",
    source = "https://github.com/chiselWare/00-000-dff",
    copyrightText = Seq("2026 Jane Doe", "2026 Rocksavage Technology, Inc."),
    license = "Apache-2.0",
  )

  private val tmp = FunFixture[Path](
    setup = _ => Files.createTempDirectory("vh"),
    teardown =
      d => Files.walk(d).iterator().asScala.toList.reverse.foreach(Files.delete),
  )

  private def write(
      p: Path,
      lines: String*,
    ): Unit = Files.write(p, lines.asJava, UTF_8)

  private def read(p: Path): List[String] =
    Files.readAllLines(p, UTF_8).asScala.toList

  test("header has one copyright line per holder, between markers") {
    val h = VerilogHeader.header(prov)
    assertEquals(h.head, VerilogHeader.Begin)
    assertEquals(h.reverse.dropWhile(_.isEmpty).head, VerilogHeader.End)
//    assertEquals(h.last, VerilogHeader.End)
    assertEquals(h.count(_.startsWith("// SPDX-FileCopyrightText: ")), 2)
    assert(h.contains("// SPDX-License-Identifier: Apache-2.0"))
    assert(h.contains("//   core version: 1.2.0  chiselWare: 0.8.4"))
  }

  test("dirty flag is shown") {
    assert(VerilogHeader.header(prov.copy(dirty =
      true,
    )).exists(_.endsWith("(dirty)")))
  }

  tmp.test("stamps all Verilog extensions, recursively, and skips others") {
    d =>
      Files.createDirectories(d.resolve("sub"))
      Seq("a.v", "b.sv", "sub/c.svh", "sub/d.vh").foreach(n =>
        write(d.resolve(n), "module x; endmodule"),
      )
      write(d.resolve("notes.txt"), "leave me")
      assertEquals(VerilogHeader.stamp(d, prov), 4)
      assertEquals(read(d.resolve("sub/c.svh")).head, VerilogHeader.Begin)
      assertEquals(read(d.resolve("notes.txt")), List("leave me"))
  }

  tmp.test("re-stamping replaces the block instead of stacking") { d =>
    val f = d.resolve("a.sv")
    write(f, "// firtool banner", "module x; endmodule")
    VerilogHeader.stamp(d, prov)
    VerilogHeader.stamp(d, prov.copy(commit = "000000000000"))
    val out = read(f)
    assertEquals(out.count(_ == VerilogHeader.Begin), 1)
    assert(out.exists(_.contains("commit: 000000000000")))
    assertEquals(
      out.takeRight(2),
      List("// firtool banner", "module x; endmodule"),
    )
  }

  test("a block with no END marker is left alone") {
    val lines = List(VerilogHeader.Begin, "module x; endmodule")
    assertEquals(VerilogHeader.stripExisting(lines), lines)
  }

  test("missing directory stamps nothing") {
    assertEquals(VerilogHeader.stamp(Path.of("does/not/exist"), prov), 0)
  }

  test("SOURCE_DATE_EPOCH fixes the generation time") {
    assertEquals(
      VerilogHeader.generationTime(Map("SOURCE_DATE_EPOCH" -> "0")),
      "1970-01-01 00:00:00 UTC",
    )
  }

}
