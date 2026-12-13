// SPDX-FileCopyrightText: Rocksavage Technology, Inc.
// SPDX-License-Identifier: Apache-2.0

package org.chiselware.conformance

import scala.collection.immutable.ListMap
import scala.util.matching.Regex

/** Describes a file with a user-editable configuration block between two marker
  * lines.
  *
  * @param file
  *   path relative to the repo root
  * @param begin
  *   prefix of the begin marker line
  * @param end
  *   prefix of the end marker line
  * @param lineRegex
  *   matches one config line, capturing (name, value)
  * @param allowed
  *   allowed names, in template order, mapped to a value pattern
  */
final case class ConfigBlockSpec(
    file: String,
    begin: String,
    end: String,
    lineRegex: Regex,
    allowed: ListMap[String, String])

/** A file cut at its markers. The marker lines themselves are not included. */
final case class Split(
    prefix: Seq[String],
    block: Seq[String],
    suffix: Seq[String])

object ConfigBlock {

  /** Cut a file into the part above the block, the block, and the part below.
    */
  def split(
      lines: Seq[String],
      spec: ConfigBlockSpec,
    ): Either[String, Split] = {
    val begins = lines.indices.filter(i => lines(i).trim.startsWith(spec.begin))
    val ends = lines.indices.filter(i => lines(i).trim.startsWith(spec.end))

    (begins, ends) match {
      case (Seq(b), Seq(e)) if b < e =>
        Right(Split(lines.take(b), lines.slice(b + 1, e), lines.drop(e + 1)))
      case (Seq(), _) => Left(s"begin marker '${spec.begin}' not found")
      case (_, Seq()) => Left(s"end marker '${spec.end}' not found")
      case (Seq(_), Seq(_)) => Left("end marker appears before begin marker")
      case _ => Left("configuration markers appear more than once")
    }
  }

  /** Join lines that continue an open parenthesis into one line, so an entry
    * that scalafmt wrapped across several lines, such as a long Seq(...), is
    * validated as a single entry.
    */
  private def joinContinuations(lines: Seq[String]): Seq[String] = {
    val (done, pending) =
      lines.foldLeft((Vector.empty[String], Option.empty[String])) {
        case ((acc, cur), line) =>
          val joined = cur.fold(line)(c => s"$c $line")
          if (joined.count(_ == '(') > joined.count(_ == ')'))
            (acc, Some(joined))
          else
            (acc :+ joined, None)
      }
    done ++ pending // an unclosed entry is reported as an invalid line
  }

  /** Validate the lines inside the block.
    *
    * @return
    *   problems found, and the values that parsed (for cross-file checks)
    */
  def validate(
      block: Seq[String],
      spec: ConfigBlockSpec,
    ): (Seq[String], ListMap[String, String]) = {
    val parsed = joinContinuations(block.map(_.trim).filter(_.nonEmpty)).map {
      case spec.lineRegex(name, value) => Right(name -> value)
      case other => Left(s"not a valid configuration line: $other")
    }

    val badLines = parsed.collect { case Left(msg) => msg }
    val pairs = parsed.collect { case Right(kv) => kv }
    val names = pairs.map(_._1)

    val unknown = names.distinct.filterNot(spec.allowed.contains).map(n =>
      s"unknown key: $n",
    )
    val dupes = names.groupBy(identity).collect {
      case (n, occ) if occ.size > 1 && spec.allowed.contains(n) =>
        s"duplicate key: $n"
    }
    val missing = spec.allowed.keys.filterNot(names.contains).map(n =>
      s"missing key: $n",
    )
    val badValues = pairs.distinct.collect {
      case (n, v) if spec.allowed.get(n).exists(p => !v.matches(p)) =>
        s"bad value for $n: \"$v\" (expected pattern ${spec.allowed(n)})"
    }

    val problems =
      badLines ++ unknown ++ dupes.toSeq.sorted ++ missing ++ badValues
    val values = ListMap(pairs.filter(kv => spec.allowed.contains(kv._1)): _*)
    (problems, values)
  }

}
