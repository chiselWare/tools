// SPDX-FileCopyrightText: Rocksavage Technology, Inc.
// SPDX-License-Identifier: Apache-2.0

package org.chiselware.scalafix.scala

import metaconfig.{ ConfDecoder, Configured, generic }
import scala.meta._
import scalafix.v1._

final class Scala029(private val cfg: Scala029.Config)
    extends SyntacticRule("scala-029") {

  def this() = this(Scala029.Config())

  override def description: String =
    "scala-029: at most one top-level class per file, in a file named after that class."

  override def withConfiguration(conf: Configuration): Configured[Rule] =
    conf.conf
      .getOrElse("scala-029")(cfg)
      .map(new Scala029(_))

  override def fix(implicit doc: SyntacticDocument): Patch = {

    val fileStem: Option[String] = {
      val path: String =
        doc.input match {
          case Input.VirtualFile(p, _) => p
          case Input.File(p, _) => p.toString
          case _ => ""
        }
      val name: String = path.split("[/\\\\]").lastOption.getOrElse("")
      if (name.endsWith(".scala"))
        Some(name.stripSuffix(".scala"))
      else
        None
    }

// Top-level = not nested in a class/object body, a definition, or an expression.
    def isTopLevel(t: Tree): Boolean =
      t.parent match {
        case None => true
        case Some(_: Template | _: Term | _: Defn) => false
        case Some(p) => isTopLevel(p)
      }
    def isCaseClass(c: Defn.Class): Boolean =
      c.mods.exists(_.is[Mod.Case])

    def hasExemptSuffix(c: Defn.Class): Boolean =
      cfg.exemptClassSuffixes.exists(s => c.name.value.endsWith(s))

    def isCounted(c: Defn.Class): Boolean =
      isTopLevel(c) &&
        !(cfg.exemptCaseClasses && isCaseClass(c)) &&
        !hasExemptSuffix(c)

    def lint(
        msg: String,
        pos: scala.meta.Position,
      ): Patch =
      Patch.lint(
        Diagnostic(
          id = "scala-029",
          message = s"scala-029: $msg",
          position = pos,
        ),
      )

    def moveMsg(c: Defn.Class): String =
      s"only one class per file is allowed; move ${c.name.value} to ${c.name.value}.scala."

    val classes: List[Defn.Class] =
      doc.tree.collect { case c: Defn.Class if isCounted(c) => c }

    val (matching, others) =
      classes.partition(c => fileStem.contains(c.name.value))

    val patches: List[Patch] =
      if (matching.nonEmpty)
        others.map(c => lint(msg = moveMsg(c), pos = c.name.pos))
      else
        classes match {
          case first :: rest =>
            val stem: String = fileStem.getOrElse("<unknown>")
            lint(
              msg =
                s"class ${first.name.value} must be defined in ${first.name.value}.scala, not $stem.scala.",
              pos = first.name.pos,
            ) :: rest.map(c => lint(msg = moveMsg(c), pos = c.name.pos))
          case Nil => Nil
        }

    patches.asPatch
  }

}

object Scala029 {

  final case class Config(
      exemptCaseClasses: Boolean = true,
      exemptClassSuffixes: List[String] = Nil)

  implicit val surface: generic.Surface[Config] =
    generic.deriveSurface[Config]

  implicit val settings: generic.Settings[Config] =
    generic.Settings[Config]

  implicit val decoder: ConfDecoder[Config] =
    generic.deriveDecoder[Config](Config())

}
