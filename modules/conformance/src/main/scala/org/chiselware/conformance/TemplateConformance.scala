// SPDX-FileCopyrightText: Rocksavage Technology, Inc.
// SPDX-License-Identifier: Apache-2.0

package org.chiselware.conformance

import java.io.File
import scala.collection.immutable.ListMap

/* format: off */
/** chiselWare template rules
 * 
 * The following checks are part of the chiselWare rules and are checked by
 * by the conformance checks are run as part of core regression suite. ADR 
 * only validates that the checks were run and contain no errors.
 * 
 * CW-007 required template file is missing 
 * CW-008 file that must match the template exactly has been changed 
 * CW-009 configuration block markers missing, duplicated or out of order  
 * CW-010 lines outside the configuration block differ from the template 
 * CW-011 configuration block contains an invalid, missing or unknown entry
 * CW-012 build.sbt and Makefile configuration values disagree 
 * CW-013 chiselWareVersion does not match this checker's version
 */
/* format: off */

final case class Finding(
    rule: String,
    file: String,
    message: String,
    detail: Seq[String] = Nil)

object TemplateConformance {

  type Values = ListMap[String, String]

  /** Files that must match the template exactly. */
  def checkExact(
      root: File,
      name: String,
    ): Seq[Finding] = {
    val f = new File(root, name)
    if (!f.isFile)
      Seq(Finding("CW-007", name, "missing (required by template)"))
    else {
      val repo = Text.normalize(Text.readFile(f))
      val canon = Text.normalize(Text.readCanonical(name))
      if (repo == canon)
        Nil
      else
        Seq(
          Finding(
            "CW-008",
            name,
            s"differs from template ${BuildInfo.templateTag}",
            Text.unifiedDiff(name, canon, repo),
          ),
        )
    }
  }

  /** Files with a configuration block: compare outside it, validate inside it.
    */
  def checkBlockFile(
      root: File,
      spec: ConfigBlockSpec,
    ): (Seq[Finding], Values) = {
    val name = spec.file
    val f = new File(root, name)
    if (!f.isFile)
      (
        Seq(Finding("CW-007", name, "missing (required by template)")),
        ListMap.empty,
      )
    else {
      val canonSplit =
        ConfigBlock.split(Text.readCanonical(name), spec) match {
          case Right(s) => s
          case Left(err) =>
            throw new IllegalStateException(
              s"canonical $name is malformed: $err",
            )
        }

      ConfigBlock.split(Text.readFile(f), spec) match {
        case Left(err) => (Seq(Finding("CW-009", name, err)), ListMap.empty)

        case Right(repoSplit) =>
          def compare(
              part: String,
              canon: Seq[String],
              repo: Seq[String],
            ): Seq[Finding] = {
            val (c, r) = (Text.normalize(canon), Text.normalize(repo))
            if (c == r)
              Nil
            else
              Seq(
                Finding(
                  "CW-010",
                  name,
                  s"lines $part the configuration block differ from template ${BuildInfo.templateTag}",
                  Text.unifiedDiff(s"$name ($part block)", c, r),
                ),
              )
          }

          val outside =
            compare("above", canonSplit.prefix, repoSplit.prefix) ++
              compare("below", canonSplit.suffix, repoSplit.suffix)

          val (problems, values) = ConfigBlock.validate(repoSplit.block, spec)
          val inside = problems.map(p => Finding("CW-011", name, p))

          (outside ++ inside, values)
      }
    }
  }

  /** Consistency between build.sbt and the Makefile, and with this checker's
    * version.
    */
  def crossChecks(
      sbt: Values,
      make: Values,
    ): Seq[Finding] = {
    def mismatch(
        sbtKey: String,
        makeKey: String,
        same: (String, String) => Boolean,
      ) =
      for {
        s <- sbt.get(sbtKey)
        m <- make.get(makeKey)
        if !same(s, m)
      } yield Finding(
        "CW-012",
        "build.sbt / Makefile",
        s"""$sbtKey = "$s" in build.sbt but $makeKey = "$m" in Makefile""",
      )

    val consistency =
      Seq(
        mismatch("orgId", "ORG_ID", _ == _),
        mismatch("teamId", "TEAM_ID", _ == _),
        mismatch(
          "coreNameLc",
          "CORE_NAME",
          (s,
              m,
            ) => s == m.toLowerCase,
        ),
      ).flatten

    val version = sbt.get("chiselWareVersion").filter(_ !=
      BuildInfo.version).map { v =>
      Finding(
        "CW-013",
        "build.sbt",
        s"chiselWareVersion is $v but this checker is for ${BuildInfo.version}",
      )
    }

    consistency ++ version
  }

  /** Run every check against the repo at `root`. */
  def run(root: File): Seq[Finding] = {
    val exact = BuildInfo.exactFiles.flatMap(checkExact(root, _))

    val blockResults =
      BuildInfo.blockFiles.map { name =>
        val spec = Specs.byFile.getOrElse(
          name,
          throw new IllegalStateException(
            s"no ConfigBlockSpec defined for $name",
          ),
        )
        name -> checkBlockFile(root, spec)
      }.toMap

    val blocks = BuildInfo.blockFiles.flatMap(n => blockResults(n)._1)

    val cross =
      (blockResults.get("build.sbt"), blockResults.get("Makefile")) match {
        case (Some((_, sbt)), Some((_, make))) => crossChecks(sbt, make)
        case _ => Nil
      }

    exact ++ blocks ++ cross
  }

}

/** Command line entry point: `Main [repo-dir]`. Exits 1 if any check fails. */
object Main {

  def main(args: Array[String]): Unit = {
    val root = new File(args.headOption.getOrElse(".")).getCanonicalFile
    println(
      s"chiselWare Template Conformance Check ${BuildInfo.version} " +
        s"(template ${BuildInfo.templateTag})",
    )
    println(s"Repo: $root")

    val findings = TemplateConformance.run(root)
    val allFiles = BuildInfo.exactFiles ++ BuildInfo.blockFiles
    // cross-file findings name both files ("build.sbt / Makefile")
    val failedSet = findings.flatMap(_.file.split(" / ")).toSet

    allFiles.foreach { f =>
      println(f"  ${if (failedSet.contains(f))
          "FAIL"
        else
          "PASS"}%-4s  $f")
    }

    if (findings.isEmpty) {
      println("Template conformance: PASS")
    } else {
      println()
      findings.foreach { f =>
        println(s"${f.rule}  ${f.file}: ${f.message}")
        f.detail.foreach(line => println(s"    $line"))
      }
      println()
      println(s"Template conformance: FAIL (${findings.size} problem(s))")
      sys.exit(1)
    }
  }

}
