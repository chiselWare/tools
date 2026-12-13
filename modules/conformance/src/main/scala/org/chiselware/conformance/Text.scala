// SPDX-FileCopyrightText: Rocksavage Technology, Inc.
// SPDX-License-Identifier: Apache-2.0

package org.chiselware.conformance

import com.github.difflib.{ DiffUtils, UnifiedDiffUtils }
import java.io.File
import scala.io.Source
import scala.jdk.CollectionConverters._
import scala.util.Using

/** Reading, normalizing and diffing text files. */
object Text {

  /** Read a file from the core repo. getLines strips both \n and \r\n. */
  def readFile(f: File): Seq[String] =
    Using.resource(Source.fromFile(f, "UTF-8"))(_.getLines().toVector)

  /** Read a canonical template file embedded in this jar at build time. */
  def readCanonical(name: String): Seq[String] = {
    val path = s"chiselware/canonical/$name"
    val in = Option(
      getClass.getClassLoader.getResourceAsStream(path),
    ).getOrElse(
      throw new IllegalStateException(
        s"Canonical file not embedded in checker: $path",
      ),
    )
    Using.resource(Source.fromInputStream(in, "UTF-8"))(_.getLines().toVector)
  }

  /** Ignore trailing whitespace on each line and blank lines at the end. */
  def normalize(lines: Seq[String]): Seq[String] =
    lines.map(_.stripTrailing()).reverse.dropWhile(_.isEmpty).reverse

  /** Unified diff from the template's lines to the repo's lines. */
  def unifiedDiff(
      label: String,
      expected: Seq[String],
      actual: Seq[String],
      context: Int = 2,
    ): Seq[String] = {
    val patch = DiffUtils.diff(expected.asJava, actual.asJava)
    UnifiedDiffUtils
      .generateUnifiedDiff(
        s"template/$label",
        s"repo/$label",
        expected.asJava,
        patch,
        context,
      )
      .asScala
      .toSeq
  }

}
