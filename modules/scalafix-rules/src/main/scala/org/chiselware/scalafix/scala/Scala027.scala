// SPDX-FileCopyrightText: Rocksavage Technology, Inc.
// SPDX-License-Identifier: Apache-2.0

package org.chiselware.scalafix.scala

import metaconfig.{ ConfDecoder, Configured, generic }
import scala.annotation.tailrec
import scala.meta._
import scalafix.v1._

final class Scala027(private val cfg: Scala027.Config)
    extends SemanticRule("scala-027") {

  def this() = this(Scala027.Config())

  override def description: String =
    "scala-027: invocations of Scala-defined methods with 2+ args must use named parameters " +
      "(calls into Java APIs are exempt; allowlists apply)."

  override def withConfiguration(conf: Configuration): Configured[Rule] =
    conf.conf
      .getOrElse("scala-027")(cfg)
      .map(new Scala027(_))

  override def fix(implicit doc: SemanticDocument): Patch = {

    val allowlistedCallees: Set[String] =
      Scala027.defaultAllowlistedCallees ++ cfg.allowlistedCallees.toSet

    val allowlistedSymbols: Set[String] =
      cfg.allowlistedSymbols.toSet

    def isNamedArg(t: Term): Boolean =
      t match {
        case Term.Assign(_, _) => true
        case _ => false
      }

    def hasPositionalArgs(args: List[Term]): Boolean =
      args.exists(a => !isNamedArg(a))

    def selectOwnerSimpleName(fun: Term): Option[String] =
      fun match {
        // ChiselStage.emitSystemVerilog(...)
        case Term.Select(Term.Name(owner), _) => Some(owner)

        // foo.bar.Baz.qux(...) -> owner Baz
        case Term.Select(qual, _) =>
          qual match {
            case Term.Name(owner) => Some(owner)
            case Term.Select(_, Term.Name(owner)) => Some(owner)
            case _ => None
          }

        case Term.Apply(f, _) => selectOwnerSimpleName(f)
        case Term.ApplyType(f, _) => selectOwnerSimpleName(f)
        case _ => None
      }

    def calleeMethodSimpleName(fun: Term): Option[String] =
      fun match {
        case Term.Name(v) => Some(v)
        case Term.Select(_, Term.Name(v)) => Some(v) // emitSystemVerilog
        case Term.Apply(f, _) => calleeMethodSimpleName(f)
        case Term.ApplyType(f, _) => calleeMethodSimpleName(f)
        case _ => None
      }

    /*
     Java class files (the JDK included) don't record parameter names, so Scala
     cannot accept named arguments for Java methods or constructors. Calls into
     Java code are exempt from this rule.
     */
    def isJavaDefined(sym: Symbol): Boolean = {
      @tailrec
      def loop(s: Symbol): Boolean =
        if (s.isNone || s.isRootPackage || s.isEmptyPackage)
          false
        else if (s.info.exists(_.isJava))
          true
        else
          loop(s.owner)

      val v = sym.value
      v.startsWith("java/") || v.startsWith("javax/") || loop(sym)
    }

    def isAllowlisted(
        fun: Term,
        sym: Symbol,
      ): Boolean = {
      val byMethod =
        calleeMethodSimpleName(fun).exists(allowlistedCallees.contains)

      val byOwner =
        selectOwnerSimpleName(fun).exists(allowlistedCallees.contains)

      val symStr = sym.value
      val bySym = symStr.nonEmpty && allowlistedSymbols.contains(symStr)

      byMethod || byOwner || bySym
    }

    def lintIfNeeded(
        fun: Term,
        sym: Symbol,
        args: List[Term],
        pos: scala.meta.Position,
      ): List[Patch] =
      if (args.lengthCompare(cfg.minArgsToRequireNamed) < 0)
        Nil
      else if (!hasPositionalArgs(args))
        Nil
      else if (isAllowlisted(fun = fun, sym = sym))
        Nil
      else if (isJavaDefined(sym))
        Nil
      else {
        val diag = Diagnostic(
          id = "scala-027",
          message =
            s"scala-027: invocation uses positional arguments; use named parameters for readability when there are ${cfg.minArgsToRequireNamed}+ arguments.",
          position = pos,
        )
        List(Patch.lint(diag))
      }

    // Strips type arguments, e.g. ArrayList[Int] -> ArrayList.
    @tailrec
    def baseType(tpe: Type): Type =
      tpe match {
        case Type.Apply(t, _) => baseType(t)
        case t => t
      }

    val patches: List[Patch] =
      doc.tree.collect {
        case t @ Term.Apply(fun, args) =>
          lintIfNeeded(fun = fun, sym = fun.symbol, args = args, pos = t.pos)

        case t @ Term.ApplyType(Term.Apply(fun, args), _) =>
          lintIfNeeded(fun = fun, sym = fun.symbol, args = args, pos = t.pos)

        case t @ Term.New(init @ Init(tpe, _, argss)) =>
          val base = baseType(tpe)

          // Synthetic name, used only for the simple-name allowlist.
          val ctorFun: Term =
            base match {
              case Type.Name(n) => Term.Name(n)
              case Type.Select(_, Type.Name(n)) => Term.Name(n)
              case _ => Term.Name("<new>")
            }

          // The synthetic Term.Name above has no symbol, so resolve the real one
          // from the tree: the constructor if available, else the class.
          val ctorSym: Symbol =
            if (!init.symbol.isNone)
              init.symbol
            else
              base.symbol

          argss.flatMap(args =>
            lintIfNeeded(fun = ctorFun, sym = ctorSym, args = args, pos = t.pos),
          )
      }.flatten

    patches.asPatch
  }

}

object Scala027 {

  final case class Config(
      minArgsToRequireNamed: Int = 2,
      allowlistedCallees: List[String] = Nil,
      allowlistedSymbols: List[String] = Nil)

  // In your metaconfig version, Settings.apply requires an implicit Surface[T].
  // Define Surface first, then Settings.
  implicit val surface: generic.Surface[Config] =
    generic.deriveSurface[Config]

  implicit val settings: generic.Settings[Config] =
    generic.Settings[Config]

  implicit val decoder: ConfDecoder[Config] =
    generic.deriveDecoder[Config](Config())

  val defaultAllowlistedCallees: Set[String] = Set(
    "Seq",
    "List",
    "Vector",
    "Set",
    "Map",
    "Array",
    "Option",
    "Some",
    "None",
    "Either",
    "Left",
    "Right",
    "Tuple2",
    "Tuple3",
    "Tuple4",
    "Tuple5",
    "LinkedHashMap",
    "HashMap",
    "TreeMap",
    "ArrayList",
    "LinkedList",
    "HashSet",
    "TreeSet",
    "UInt",
    "SInt",
    "Bool",
    "Clock",
    "Reset",
    "AsyncReset",
    "Mux",
    "Cat",
    "Fill",
    "VecInit",
    "Wire",
    "Reg",
    "RegInit",
    "IO",
    "Module",
    "Mem",
    "SyncReadMem",
    "BigInt",
    "BigDecimal",
    "assert",
    "require",
    "assume",
    "expect",
    "substring",
    "getOrElse",
    "split",
    "slice",
    "splitAt",
    "updated",
    "padTo",
    "sliding",
    "grouped",
    "foldLeft",
    "foldRight",
    "replace",
    "replaceAll",
    "ChiselStage",
    "Json",
    "obj",
    "cover",
    "past",
    "rose",
    "fell",
    "stable",
    "verify",
  )

}
