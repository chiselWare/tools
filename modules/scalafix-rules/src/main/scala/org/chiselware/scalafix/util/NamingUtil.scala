// SPDX-FileCopyrightText: Rocksavage Technology, Inc.
// SPDX-License-Identifier: Apache-2.0

package org.chiselware.scalafix.util

import scala.meta._

object NamingUtil {

  // Required naming patterns
  val UpperCamel: String = "^[A-Z][a-zA-Z0-9]*$"

// bug val A = 1 is reported as an error
  val LowerCamel: String = "^[a-z][a-zA-Z0-9]*$"

  private val upperCamelRe = UpperCamel.r
  private val lowerCamelRe = LowerCamel.r

  def isUpperCamel(s: String): Boolean = upperCamelRe.matches(s)
  def isLowerCamel(s: String): Boolean = lowerCamelRe.matches(s)

  /** Robustly normalize Template.stats across scalameta API variants. Some
    * versions expose List[Stat], some Option[List[Stat]], etc.
    */
  def templateStatsAsList(t: Template): List[Stat] = {
    val raw: Any = t.stats
    raw match {
      case xs: List[_] => xs.collect { case s: Stat => s }

      case o: Option[_] =>
        o match {
          case None => Nil
          case Some(xs: List[_]) => xs.collect { case s: Stat => s }
          case Some(s: Stat) => List(s)
          case _ => Nil
        }

      case _ => Nil
    }
  }

  /** "Style 2" syntactic constant-ness classifier.
    *
    * Constant if:
    *   - literal, or
    *   - term made from literals and previously-known constants using
    *     whitelisted operators
    *   - optionally allow some constructors (BigInt/BigDecimal) if args are
    *     constant
    */
  def isConstantRhs(
      term: Term,
      knownConsts: Set[String],
    ): Boolean = {
    def isConst(t: Term): Boolean =
      t match {
        case _: Lit => true

        case Term.Name(n) => knownConsts.contains(n)

        // Unary operators: -x, ~x, !x, +x
        case Term.ApplyUnary(_, arg) => isConst(arg)

        // Infix operators: a + b, a << b, a & b, etc.
        case Term.ApplyInfix(lhs, op, _, args) =>
          val opOk = isWhitelistedOp(op.value)
          opOk && isConst(lhs) && args.forall(isConst)

        // Parentheses / blocks
        case Term.Block(stats) =>
          // A block is constant only if it reduces to a single constant expression (rare).
          // Conservative: allow only { <const> } and ignore local defs.
          stats match {
            case (e: Term) :: Nil => isConst(e)
            case _ => false
          }

        case Term.Tuple(args) => args.forall(isConst)

        // Basic literal-ish constructors (optional but useful)
        case Term.Apply(fun, args) =>
          val allow =
            fun match {
              case Term.Name("BigInt") => true
              case Term.Name("BigDecimal") => true
              case Term.Name("Int") => true
              case Term.Name("Long") => true
              case Term.Name("Short") => true
              case Term.Name("Byte") => true
              case Term.Name("Double") => true
              case Term.Name("Float") => true
              case Term.Name("Boolean") => true
              case Term.Name("String") => true
              case Term.Name("Seq") => true
              case Term.Name("List") => true
              case Term.Name("Vector") => true
              case Term.Name("Map") => true
              case _ => false
            }
          allow && args.forall(isConst)

        // Conservative defaults: if we see selection, new, applyType, etc., call it non-constant.
        case _: Term.Select => false
        case _: Term.New => false
        case _: Term.ApplyType => false
        case _: Term.Function => false
        case _: Term.If => false
        case _: Term.Match => false
        case _: Term.Try => false
        case _: Term.While => false
        case _: Term.For => false
        case _: Term.ForYield => false
        case _: Term.Return => false
        case _: Term.Throw => false

        case _ => false
      }

    isConst(term)
  }

  private def isWhitelistedOp(op: String): Boolean =
    // Small, predictable set. Expand later if needed.
    op match {
      case "+" | "-" | "*" | "/" | "%" | "<<" | ">>" | ">>>" | "&" | "|" |
          "^" =>
        true
      case _ => false
    }

}
