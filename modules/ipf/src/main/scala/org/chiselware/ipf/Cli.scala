// SPDX-FileCopyrightText: Rocksavage Technology, Inc.
// SPDX-License-Identifier: Apache-2.0

package org.chiselware.ipf

/* Command line interface that allows parameters to be passed from the SBT
 * command line into the ChiselStage.emitVerilog.
 */
object ParamCli {

  private def stripOuterQuotes(s: String): String = {
    val t = s.trim
    if (
      (t.startsWith("'") && t.endsWith("'")) ||
      (t.startsWith("\"") &&
        t
          .endsWith("\""))
    )
      t.substring(1, t.length - 1).trim
    else
      t
  }

  def parseParams(args: Array[String]): Map[String, String] = {
    println(args.mkString("[", "][", "]"))
    val rawOpt: Option[String] = {
      val idx =
        args.indexWhere(a => a == "--params" || a.startsWith("--params="))
      if (idx < 0)
        None
      else {
        val (first, restStart) =
          if (args(idx).startsWith("--params="))
            (args(idx).drop("--params=".length), idx + 1)
          else if (idx + 1 < args.length)
            (args(idx + 1), idx + 2)
          else
            ("", args.length)
        // sbt splits runMain args on whitespace (single quotes don't protect
        // them), so rejoin any fragments up to the next "--" option.
        val rest = args.drop(restStart).takeWhile(a => !a.startsWith("--"))
        val joined = (first +: rest).mkString(" ").trim
        if (joined.isEmpty)
          None
        else
          Some(joined)
      }
    }

    rawOpt match {
      case None => Map.empty
      case Some(raw0) =>
        val cleaned = stripOuterQuotes(raw0)
        val inner = cleaned.stripPrefix("(").stripSuffix(")").trim
        if (inner.isEmpty)
          Map.empty
        else {
          inner
            .split(",")
            .iterator
            .map(_.trim)
            .filter(_.nonEmpty)
            .map { entry =>
              val parts = entry.split("=", 2).map(_.trim)
              require(
                parts.length == 2 && parts(0).nonEmpty,
                s"Bad --params entry: '$entry' (expected: key = value)",
              )
              parts(0) -> parts(1)
            }
            .toMap
        }
    }
  }

}
