// SPDX-FileCopyrightText: Rocksavage Technology, Inc.
// SPDX-License-Identifier: Apache-2.0

package org.chiselware.scalafix.scala

import org.chiselware.scalafix.util.NamingUtil
import scala.meta._
import scalafix.v1._

final class Scala009 extends SyntacticRule("scala-009") {

  override def description: String =
    "scala-009: constant vals declared directly inside objects must be UpperCamelCase."

  override def fix(implicit doc: SyntacticDocument): Patch = {
    val patches =
      doc.tree.collect { case obj: Defn.Object =>
        val objName = obj.name.value
        val stats = NamingUtil.templateStatsAsList(obj.templ)
        val (_, revPatches) =
          stats.foldLeft((Set.empty[String], List.empty[Patch])) {
            case ((knownConsts, acc), v: Defn.Val) =>
              val names = v.pats.collect { case Pat.Var(n) => n }
              val rhsIsConst =
                NamingUtil.isConstantRhs(
                  term = v.rhs,
                  knownConsts = knownConsts,
                )

              val newKnown =
                if (rhsIsConst)
                  knownConsts ++ names.map(_.value)
                else
                  knownConsts

              val newPatches =
                if (!rhsIsConst)
                  Nil
                else {
                  names.flatMap { n =>
                    val name = n.value
                    if (NamingUtil.isUpperCamel(name))
                      Nil
                    else {
                      val diag = Diagnostic(
                        id = "scala-009",
                        message =
                          s"scala-009: constant '$name' in object '$objName' must be UpperCamelCase.",
                        position = n.pos,
                      )
                      List(Patch.lint(diag))
                    }
                  }
                }

              (newKnown, newPatches ::: acc) // prepend

            case ((knownConsts, acc), _) => (knownConsts, acc)
          }

        val patches = revPatches.reverse
        patches
      }.flatten

    patches.asPatch
  }

}
