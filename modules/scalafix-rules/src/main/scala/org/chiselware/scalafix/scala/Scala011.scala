// SPDX-FileCopyrightText: Rocksavage Technology, Inc.
// SPDX-License-Identifier: Apache-2.0

package org.chiselware.scalafix.scala

import org.chiselware.scalafix.util.NamingUtil
import scala.meta._
import scalafix.v1._

final class Scala011 extends SyntacticRule("scala-011") {

  override def description: String =
    "scala-011: vals must be lowerCamelCase except constant vals in objects (handled by scala-009)."

  override def fix(implicit doc: SyntacticDocument): Patch = {
    val exempt: Set[(Int, Int)] =
      doc.tree
        .collect { case obj: Defn.Object => obj }
        .foldLeft(Set.empty[(Int, Int)]) { case (accExempt, obj) =>
          val stats = NamingUtil.templateStatsAsList(obj.templ)

          val (_, objExempt) =
            stats.foldLeft((Set.empty[String], Set.empty[(Int, Int)])) {
              case ((knownConsts, ex), v: Defn.Val) =>
                val names = v.pats.collect { case Pat.Var(n) => n }
                val rhsIsConst = NamingUtil.isConstantRhs(
                  term = v.rhs,
                  knownConsts = knownConsts,
                )

                if (rhsIsConst) {
                  val newKnown = knownConsts ++ names.map(_.value)
                  val newEx = ex ++ names.map(n => (n.pos.start, n.pos.end))
                  (newKnown, newEx)
                } else {
                  (knownConsts, ex)
                }

              case ((knownConsts, ex), _) => (knownConsts, ex)
            }

          accExempt ++ objExempt
        }

    val patches =
      doc.tree.collect { case v: Defn.Val =>
        val names = v.pats.collect { case Pat.Var(n) => n }

        names.flatMap { n =>
          // Skip constants-in-objects; scala-009 governs them.
          if (exempt.contains((n.pos.start, n.pos.end)))
            Nil
          else {
            val name = n.value
            if (NamingUtil.isLowerCamel(name))
              Nil
            else {
              val diag = Diagnostic(
                id = "scala-011",
                message =
                  s"scala-011: val '$name' must be lowerCamelCase (constants belong in objects and are checked by scala-009).",
                position = n.pos,
              )
              List(Patch.lint(diag))
            }
          }
        }
      }.flatten

    patches.asPatch
  }

}
