// SPDX-FileCopyrightText: Rocksavage Technology, Inc.
// SPDX-License-Identifier: Apache-2.0

package org.chiselware.scalafix.scala

import org.chiselware.scalafix.util.NamingUtil
import scala.meta._
import scalafix.v1._

final class Scala010 extends SyntacticRule("scala-010") {

  override def description: String =
    "scala-010: vars must be lowerCamelCase."

  override def fix(implicit doc: SyntacticDocument): Patch = {
    val patches =
      doc.tree.collect { case v: Defn.Var =>
        val names = v.pats.collect { case Pat.Var(n) => n }
        names.flatMap { n =>
          val name = n.value
          if (NamingUtil.isLowerCamel(name))
            Nil
          else {
            val diag = Diagnostic(
              id = "scala-010",
              message = s"scala-010: var '$name' must be lowerCamelCase.",
              position = n.pos,
            )
            List(Patch.lint(diag))
          }
        }
      }.flatten

    patches.asPatch
  }

}
