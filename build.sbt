// build.sbt -- chiselWare tools
//
// Published to Maven Central as org.chiselware:
//   chiselware-syn, chiselware-ipf, chiselware-scalafix-rules,
//   chiselware-conformance, chiselware-verilogheaders

import scala.sys.process._

val chiselWareVersion = "0.11.0"

val chiselVersion = "5.3.0"
val chiselWareScalaVersion = "2.13.13"

import xerial.sbt.Sonatype._
import xerial.sbt.Sonatype.autoImport._

ThisBuild / scalaVersion := chiselWareScalaVersion
ThisBuild / version := chiselWareVersion
ThisBuild / organization := "org.chiselware"
ThisBuild / organizationName := "Chiselware"

// required Maven Central / Sonatype metadata
ThisBuild / homepage :=
  Some(url("https://github.com/chiselware/tools"))

ThisBuild / licenses := Seq(
  "Apache-2.0" -> url("https://www.apache.org/licenses/LICENSE-2.0"),
)

ThisBuild / scmInfo := Some(
  ScmInfo(
    url("https://github.com/chiselware/tools"),
    "scm:git:https://github.com/chiselware/tools.git",
  ),
)

ThisBuild / developers := List(
  Developer(
    id = "chiselware",
    name = "ChiselWare",
    email = "maven@chiselware.org",
    url = url("https://github.com/chiselware"),
  ),
)

ThisBuild / sonatypeCredentialHost := sonatypeCentralHost
ThisBuild / publishTo := sonatypePublishToBundle.value
ThisBuild / versionScheme := Some("early-semver")
ThisBuild / sonatypeProfileName := organization.value

Compile / doc / scalacOptions ++= Seq("-groups", "-implicits")

// Settings shared by every published module: Maven Central requires a
// -javadoc.jar and -sources.jar for each artifact.
lazy val publishSettings = Seq(
  Compile / packageDoc / publishArtifact := true,
  Compile / doc / skip := false,
  Test / publishArtifact := false, // no test jars or test docs
)

lazy val commonSettings = Seq(
  libraryDependencies ++= Seq(
    "org.chipsalliance" %% "chisel" % chiselVersion,
    "io.cequence" %% "openai-scala-client" % "1.2.0",
  ),
  scalacOptions ++= Seq(
    "-language:reflectiveCalls",
    "-deprecation",
    "-feature",
    "-Xcheckinit",
    "-Ymacro-annotations",
  ),
  addCompilerPlugin(
    "org.chipsalliance" % "chisel-plugin" % chiselVersion cross
      CrossVersion.full,
  ),
)

lazy val root = (project.in(file(".")))
  .aggregate(syn, ipf, scalafixRules, conformance, verilogheaders)
  .settings(
    name := "chiselware",
    publish / skip := true, // root is an aggregator only
  )

lazy val syn = project
  .in(file("modules/syn"))
  .settings(name := "chiselware-syn")
  .settings(publishSettings: _*)
  .settings(commonSettings: _*)
  .dependsOn(verilogheaders)

lazy val ipf = project
  .in(file("modules/ipf"))
  .settings(name := "chiselware-ipf")
  .settings(publishSettings: _*)
  .settings(commonSettings: _*)

lazy val scalafixRules = (project.in(file("modules/scalafix-rules")))
  .settings(
    name := "chiselware-scalafix-rules",
    scalaVersion := "2.13.16",
    libraryDependencies += "ch.epfl.scala" %% "scalafix-core" % "0.13.0",
  )
  .settings(publishSettings: _*)

lazy val verilogheaders = (project.in(file("modules/verilogHeaders")))
  .settings(
    name := "chiselware-verilogheaders",
    libraryDependencies += "org.scalameta" %% "munit" % "1.0.4" % Test,
  )
  .settings(publishSettings: _*)

//════ Conformance ═════════════════════════════════════════════════════════════

// Files that must match the template exactly (after whitespace normalization)
val conformanceExactFiles = Seq(
  "Makefile",
  ".scalafmt.conf",
  ".scalafix.conf",
  ".scalafix-test.conf",
  "project/plugins.sbt",
  ".github/workflows/ci-make-all.yml",
  ".github/workflows/ci-promote.yml",
  ".github/workflows/release-docs.yml",
  ".github/CODEOWNERS",
)

// Files with a user-editable configuration block between marker lines
val conformanceBlockFiles = Seq(
  "build.sbt",
)

lazy val syncTemplate = taskKey[Unit](
  "Copy conformance template files from a local 00-000-dff clone (DFF env var, default ../00-000-dff)",
)

lazy val checkTemplate = taskKey[Unit](
  "Fail if the embedded template differs from the committed files in the local 00-000-dff clone",
)

// Local 00-000-dff clone used by syncTemplate and checkTemplate
def dffClone: File =
  file(sys.env.getOrElse("DFF", "../00-000-dff")).getCanonicalFile

// The conformance code loads the template files from /chiselware/canonical/ on
// the classpath.
val canonicalResourcePath = "chiselware/canonical"

// The committed snapshot lives outside src/main/resources on purpose: sbt's
// resource filters drop hidden files (.scalafmt.conf, ...), while files emitted
// by a resource generator are packaged as-is.
def templateDir(conformanceBase: File): File = conformanceBase / "template"

lazy val conformance = (project.in(file("modules/conformance")))
  .settings(publishSettings: _*)
  .settings(
    name := "chiselware-conformance",
    Compile / mainClass := Some("org.chiselware.conformance.Main"),
    libraryDependencies +=
      "io.github.java-diff-utils" % "java-diff-utils" % "4.12",

    /** Template snapshot workflow:
      *
      *   1. Commit the template changes in your local 00-000-dff clone and push
      *      the branch (no tag needed).
      *   2. sbt conformance/syncTemplate (set DFF=<path> if the clone is
      *      not at ../00-000-dff)
      *   3. Review and commit modules/conformance/template/
      *   4. Regress, tag, and publish tools as usual.
      */

    // Package the committed snapshot as /chiselware/canonical/** in the jar.
    // Only the listed files (plus SOURCE) are copied, and the build fails if
    // any of them is missing from the snapshot.
    Compile / resourceGenerators += Def.task {
      val src = templateDir(baseDirectory.value)
      val out = (Compile / resourceManaged).value / canonicalResourcePath
      val files = conformanceExactFiles ++ conformanceBlockFiles :+ "SOURCE"
      val missing = files.filterNot(p => (src / p).isFile)
      if (missing.nonEmpty)
        sys.error(
          s"Conformance template snapshot is missing ${missing.mkString(", ")} in $src\n" +
            "  Run `sbt conformance/syncTemplate` and commit the result.",
        )
      IO.delete(out)
      files.map { p =>
        val dst = out / p
        IO.copyFile(src / p, dst)
        dst
      }
    }.taskValue,

    // Read-only: compares the snapshot with the template files committed at the
    // dff clone's HEAD. Skips (with a warning) when no clone is present, so it
    // is safe to run in any build.
    checkTemplate := {
      val log = streams.value.log
      val dff = dffClone
      val snap = templateDir(baseDirectory.value)
      val files = conformanceExactFiles ++ conformanceBlockFiles

      if (!(dff / ".git").exists)
        log.warn(
          s"checkTemplate skipped: no 00-000-dff clone at $dff (set DFF=<path>)",
        )
      else {
        def committed(p: String): Option[Array[Byte]] = {
          val buf = new java.io.ByteArrayOutputStream
          val rc = (Process(Seq("git", "show", s"HEAD:$p"), dff) #> buf)
            .!(ProcessLogger(_ => ()))
          if (rc == 0)
            Some(buf.toByteArray)
          else
            None
        }
        val commit =
          Process(Seq("git", "rev-parse", "--short=12", "HEAD"), dff).!!.trim

        val stale = files.filterNot { p =>
          val s = snap / p
          committed(p).exists(c =>
            s.isFile && java.util.Arrays.equals(c, IO.readBytes(s)),
          )
        }

        val uncommitted =
          Process(
            Seq("git", "status", "--porcelain", "--") ++ files,
            dff,
          ).!!.trim
        if (uncommitted.nonEmpty)
          log.warn(
            s"00-000-dff has uncommitted template edits (not checked until committed):\n$uncommitted",
          )

        if (stale.nonEmpty)
          sys.error(
            s"Embedded template is out of date with 00-000-dff $commit:\n" +
              stale.map(p => s"  $p").mkString("\n") +
              "\n  Run `sbt conformance/syncTemplate`, review, and commit.",
          )
        log.info(s"Embedded template matches 00-000-dff $commit")
      }
    },

    syncTemplate := {
      val log = streams.value.log
      val dff = dffClone
      val dst = templateDir(baseDirectory.value)
      val files = conformanceExactFiles ++ conformanceBlockFiles

      if (!(dff / ".git").exists)
        sys.error(s"$dff is not a git clone of 00-000-dff (set DFF=<path>)")

      def git(args: String*): String = Process("git" +: args, dff).!!.trim

      // Only committed content is copied, so refuse if template files have
      // uncommitted edits (outputs elsewhere in the clone don't matter)
      val dirty = git(Seq("status", "--porcelain", "--") ++ files: _*)
      if (dirty.nonEmpty)
        sys.error(
          s"Uncommitted changes to template files in $dff; commit them first:\n$dirty",
        )

      val commit = git("rev-parse", "--short=12", "HEAD")
      IO.delete(dst)
      files.foreach { p =>
        val out = dst / p
        IO.createDirectory(out.getParentFile)
        // committed content from 00-000-dff HEAD, byte-for-byte
        val rc = (Process(Seq("git", "show", s"HEAD:$p"), dff) #> out).!
        if (rc != 0)
          sys.error(s"$p not found in 00-000-dff at $commit")
      }
      IO.write(dst / "SOURCE", s"00-000-dff $commit\n")
      log.info(
        s"Synced ${files.size} template files from 00-000-dff $commit into $dst",
      )
    },

    // Generate BuildInfo so the file lists and template source are defined once
    Compile / sourceGenerators += Def.task {
      val f = (Compile / sourceManaged).value / "org" / "chiselware" /
        "conformance" / "BuildInfo.scala"
      def q(s: String) = "\"" + s + "\""
      val sourceFile = templateDir(baseDirectory.value) / "SOURCE"
      val templateSource =
        if (sourceFile.isFile)
          IO.read(sourceFile).trim
        else
          "unsynced"
      IO.write(
        f,
        s"""package org.chiselware.conformance
           |
           |object BuildInfo {
           |  val version: String          = ${q(version.value)}
           |  // 00-000-dff commit the embedded template was synced from
           |  val templateSource: String   = ${q(templateSource)}
           |  @deprecated("template is no longer fetched by tag; use templateSource", "0.10.0")
           |  val templateTag: String      = templateSource
           |  val exactFiles: Seq[String]  = Seq(${conformanceExactFiles.map(
            q,
          ).mkString(", ")})
           |  val blockFiles: Seq[String]  = Seq(${conformanceBlockFiles.map(
            q,
          ).mkString(", ")})
           |}
           |""".stripMargin,
      )
      Seq(f)
    }.taskValue,
  )
