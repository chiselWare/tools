// SPDX-FileCopyrightText: Rocksavage Technology, Inc.
// SPDX-License-Identifier: Apache-2.0

package org.chiselware.scalafix.scala

import scala.meta._
import scalafix.v1._

final class Scala007 extends SyntacticRule("scala-007") {

  override def description: String =
    "scala-007: method names must be lowerCamelCase and use only alphanumeric characters."

  private val lowerCamelAlphaNum = "^[a-z][A-Za-z0-9]*$".r

  private def isCompliantMethodName(name: String): Boolean =
    lowerCamelAlphaNum.matches(name)

  override def fix(implicit doc: SyntacticDocument): Patch = {
    val patches =
      doc.tree.collect {
        // Method definitions
        case d: Defn.Def => lintIfNeeded(name = d.name, pos = d.name.pos)

        // Method declarations (e.g. in traits/abstract classes)
        case d: Decl.Def => lintIfNeeded(name = d.name, pos = d.name.pos)
      }.flatten

    patches.asPatch
  }

  private def lintIfNeeded(
      name: Name,
      pos: Position,
    ): List[Patch] = {
    val methodName = name.value

    // Only methods are collected (Defn.Def / Decl.Def), so classes/traits/objects
    // are inherently excluded as requested.

    if (isCompliantMethodName(methodName))
      Nil
    else {
      val diag = Diagnostic(
        id = "scala-007",
        message =
          s"scala-007: method name '$methodName' must be lowerCamelCase and contain only alphanumeric characters (e.g. fooBar1).",
        position = pos,
      )
      List(Patch.lint(diag))
    }
  }

}
