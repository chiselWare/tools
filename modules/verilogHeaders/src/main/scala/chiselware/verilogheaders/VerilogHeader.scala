// SPDX-FileCopyrightText: Rocksavage Technology, Inc.
// SPDX-License-Identifier: Apache-2.0

package org.chiselware.verilogheaders

import java.io.File
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.{ Files, Path }
import java.time.{ Instant, ZoneOffset }
import java.time.format.DateTimeFormatter
import scala.jdk.CollectionConverters._
import scala.sys.process._
import scala.util.Try

/** Stamps a license + provenance header onto every generated Verilog file.
  *
  * Call it after ChiselStage has written its output. It is idempotent: an
  * existing chiselWare block (between the BEGIN/END markers) is replaced, so
  * re-running a build never stacks headers. firtool's own banner, if any, is
  * left in place below ours.
  */
object VerilogHeader {

  val Begin: String =
    "//════ chiselWare Provenance Data ══════════════════════════════════════════════"

  val End: String =
    "//══════════════════════════════════════════════════════════════════════════════"

  private val Exts = Set(".v", ".sv", ".svh", ".vh")

  // Build outputs; changes here never count as source changes. These are glob
  // pathspecs relative to the repo root. A leading double-star segment matches
  // any number of directories (including none), so the "generated" entry
  // covers both ./generated and ./modules/<core>/generated. PDFs under docs/
  // are built from the LaTeX sources, which are still checked.
  val ExcludedPaths: Seq[String] =
    Seq(".ipf/**", "**/generated/**", "**/docs/**/*.pdf", "error.rpt")

  final case class Provenance(
      core: String,
      tag: String,
      commit: String,
      dirty: Boolean,
      coreVersion: String,
      cwVersion: String,
      generated: String,
      source: String,
      copyrightText: Seq[String],
      license: String)

  /** Gather provenance from git in `repoDir` (default: the working directory).
    * coreVersion, cwVersion, copyrightText and license come from build.sbt via
    * BuildInfo.
    */
  def fromGit(
      coreVersion: String,
      cwVersion: String,
      copyrightText: Seq[String],
      license: String,
      repoDir: File = new File("."),
    ): Provenance = {
    def git(args: String*): Option[String] =
      Try(Process("git" +: args, repoDir).!!(ProcessLogger(_ =>
        (),
      )).trim).toOption.filter(_.nonEmpty)

    val source = git("remote", "get-url", "origin")
      .map(_.replaceFirst(
        "^git@github.com:",
        "https://github.com/",
      ).stripSuffix(".git"))
      .getOrElse("unknown")

    // Exact tag if HEAD is tagged, otherwise e.g. "v0.9.1+3" (3 commits past v0.9.1).
    // Anchored regex so tags containing hyphens (v1.0.0-rc1) split correctly.
    val Described = """^(.+)-(\d+)-g[0-9a-f]+$""".r
    val tag = git("describe", "--tags", "--exact-match")
      .orElse(git("describe", "--tags", "--long").collect {
        case Described(t, n) => s"$t+$n"
      })
      .getOrElse("untagged")

    val dirty = isDirty(repoDir)

    Provenance(
      core = source.split('/').lastOption.getOrElse("unknown"),
      tag = tag,
      commit = git("rev-parse", "--short=12", "HEAD").getOrElse("unknown"),
      dirty = dirty,
      coreVersion = coreVersion,
      cwVersion = cwVersion,
      // Clean builds honor SOURCE_DATE_EPOCH (reproducible output per commit);
      // dirty builds use wall-clock time, since the commit date would mislead.
      generated =
        if (dirty)
          generationTime(Map.empty)
        else
          generationTime(),
      source = source,
      copyrightText = copyrightText,
      license = license,
    )
  }

  /** True if tracked source files differ from HEAD, ignoring build outputs
    * (`excluded`) and untracked files. If git itself fails we can't vouch for a
    * clean tree, so report dirty and say why on stderr.
    */
  private[verilogheaders] def isDirty(
      repoDir: File,
      excluded: Seq[String] = ExcludedPaths,
    ): Boolean = {
    val quiet = ProcessLogger(_ => ())
    // Refresh stat info so container bind mounts don't cause false positives
    Try(Process(
      Seq("git", "update-index", "-q", "--refresh"),
      repoDir,
    ).!(quiet))
    val pathspec = ":/" +: excluded.map(p => s":(top,glob,exclude)$p")
    val cmd =
      Seq("git", "status", "--porcelain", "--untracked-files=no", "--") ++
        pathspec
    Try(Process(cmd, repoDir).!!(quiet).trim).fold(
      e => {
        Console.err.println(
          s"[verilogHeaders] WARNING: git status failed (${e.getMessage}); marking dirty",
        )
        true
      },
      out => {
        if (out.nonEmpty)
          Console.err.println(s"[verilogHeaders] tree dirty:\n$out")
        out.nonEmpty
      },
    )
  }

  /** UTC generation time. Honors SOURCE_DATE_EPOCH (reproducible-builds.org) so
    * a build can be re-run with a fixed timestamp and produce identical files.
    */
  def generationTime(env: Map[String, String] = sys.env): String = {
    val instant = env.get("SOURCE_DATE_EPOCH").flatMap(e =>
      Try(e.trim.toLong).toOption,
    )
      .map(Instant.ofEpochSecond).getOrElse(Instant.now())
    DateTimeFormatter.ofPattern(
      "yyyy-MM-dd HH:mm:ss 'UTC'",
    ).withZone(ZoneOffset.UTC).format(instant)
  }

  def header(p: Provenance): Seq[String] =
    Seq(Begin) ++
      p.copyrightText.map(c => s"// SPDX-FileCopyrightText: $c") ++ Seq(
        s"// SPDX-License-Identifier: ${p.license}",
        s"// Generated by chiselWare from ${p.core}",
        s"//   core version: ${p.coreVersion}  chiselWare: ${p.cwVersion}",
        s"//   tag: ${p.tag}  commit: ${p.commit}${if (p.dirty)
            " (dirty)"
          else
            ""}",
        s"//   generated: ${p.generated}",
        s"//   source: ${p.source}",
        End,
        "", // extra space to separate it from "Generated by CIRCT" text
      )

  /** Stamp every Verilog file under `dir`. Returns the number of files touched.
    */
  def stamp(
      dir: Path,
      p: Provenance,
    ): Int = {
    if (!Files.isDirectory(dir))
      return 0
    val block = header(p)
    val walk = Files.walk(dir)
    val files =
      try
        walk.iterator().asScala
          .filter(f =>
            Files.isRegularFile(f) && Exts.exists(f.toString.endsWith),
          )
          .toList
      finally walk.close()
    files.foreach { f =>
      val body = stripExisting(Files.readAllLines(f, UTF_8).asScala.toList)
      Files.write(f, (block ++ body).asJava, UTF_8)
    }
    files.size
  }

  /** Remove a previously stamped block so the stamp is idempotent. */
  private[verilogheaders] def stripExisting(lines: List[String]): List[String] =
    if (lines.headOption.contains(Begin)) {
      lines.dropWhile(_ != End) match {
        case Nil => lines // no END marker: keep existing text, don't guess
        case _ :: rest =>
          rest match {
            case "" :: body => body // drop the separator line header() adds
            case body => body
          }
      }
    } else
      lines

}
