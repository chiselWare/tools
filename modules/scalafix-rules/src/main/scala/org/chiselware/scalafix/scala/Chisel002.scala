// SPDX-FileCopyrightText: Rocksavage Technology, Inc.
// SPDX-License-Identifier: Apache-2.0

package org.chiselware.scalafix.chisel

import metaconfig.{ ConfDecoder, Configured, generic }
import scala.meta._
import scalafix.v1._

final class Chisel002(private val cfg: Chisel002.Config)
    extends SyntacticRule("chisel-002") {

  def this() = this(Chisel002.Config())

  override def description: String =
    "chisel-002: in Chisel sources, wildcard imports are only allowed for DSL preludes " +
      "(e.g. chisel3._, chiseltest._); import other names explicitly."

  override def withConfiguration(conf: Configuration): Configured[Rule] =
    conf.conf
      .getOrElse("chisel-002")(cfg)
      .map(new Chisel002(_))

  override def fix(implicit doc: SyntacticDocument): Patch = {

    val chiselRoots: Set[String] = cfg.chiselImportRoots.toSet
    val allowedWildcards: Set[String] = cfg.allowedWildcardPackages.toSet

    // "_root_.chisel3.util" -> "chisel3.util"
    def importPath(ref: Term.Ref): String =
      ref.syntax.stripPrefix("_root_.")

    def isChiselPath(path: String): Boolean =
      chiselRoots.exists(root => path == root || path.startsWith(root + "."))

    val importers: List[Importer] =
      doc.tree.collect { case i: Importer => i }

    // Only Chisel sources are checked: files that import from a Chisel root.
    // Plain Scala (including this infrastructure code) is out of scope.
    val isChiselFile: Boolean =
      importers.exists(i => isChiselPath(importPath(i.ref)))

    if (!isChiselFile)
      Patch.empty
    else
      importers.flatMap { importer =>
        val path = importPath(importer.ref)
        if (allowedWildcards.contains(path))
          Nil
        else
          importer.importees.collect { case w: Importee.Wildcard =>
            Patch.lint(
              Diagnostic(
                id = "chisel-002",
                message =
                  s"chisel-002: wildcard import of '$path' is not allowed; only DSL preludes " +
                    s"(${cfg.allowedWildcardPackages.mkString(", ")}) may use wildcards. " +
                    "Import the names you use explicitly.",
                position = w.pos,
              ),
            )
          }
      }.asPatch
  }

}

object Chisel002 {

  final case class Config(
      // A file that imports from any of these roots is treated as Chisel source.
      chiselImportRoots: List[String] = List("chisel3", "chiseltest"),
      // Exact packages that may be wildcard-imported in Chisel sources.
      allowedWildcardPackages: List[String] =
        List("chisel3", "chisel3.util", "chiseltest"))

  // In your metaconfig version, Settings.apply requires an implicit Surface[T].
  // Define Surface first, then Settings.
  implicit val surface: generic.Surface[Config] =
    generic.deriveSurface[Config]

  implicit val settings: generic.Settings[Config] =
    generic.Settings[Config]

  implicit val decoder: ConfDecoder[Config] =
    generic.deriveDecoder[Config](Config())

}
