// SPDX-FileCopyrightText: Rocksavage Technology, Inc.
// SPDX-License-Identifier: Apache-2.0

package org.chiselware.ipf

import java.io.PrintWriter
import play.api.libs.json.{ JsArray, JsNull, JsObject, JsValue, Json }

/** Restricts the values that a user can specify in fieldType to just:
  *   - [[FieldType.Field]]
  *   - [[FieldType.Toggle]]
  *   - [[FieldType.Pick]]
  */
sealed trait FieldType

object FieldType {

  /** A free-form text input field, validated by the requirement message. */
  case object Field extends FieldType

  /** A boolean on/off toggle. */
  case object Toggle extends FieldType

  /** A dropdown selection from a fixed list of options defined in
    * [[IpfParams.pickList]].
    */
  case object Pick extends FieldType
}

/** Holds the configuration parameters for a single IPF field.
  *
  * @param fieldType
  *   The type of the field, must be one of [[FieldType.Field]],
  *   [[FieldType.Toggle]], or [[FieldType.Pick]].
  * @param pickList
  *   The list of valid options for a [[FieldType.Pick]] field. Ignored for
  *   other field types.
  * @param message
  *   An optional requirement or validation message to display for
  *   FieldType.Field
  */
case class IpfParams(
    fieldType: FieldType,
    pickList: List[String],
    message: Option[String])

/** Serializes a map of [[IpfParams]] into a JSON file.
  *
  * Each entry in the map is converted to a JSON object with four fields:
  * `name`, `type`, `value`, and `requirement`.
  */
object IpfJsonFile {

  /** Converts a single named [[IpfParams]] entry into a `JsArray`.
    *
    * The `value` field in the output will be the pickList array for
    * [[FieldType.Pick]] fields, or `null` for [[FieldType.Field]] and
    * [[FieldType.Toggle]] fields. The `requirement` field will be `null` if no
    * message is provided.
    *
    * @param name
    *   The name of the core parameter.
    * @param ipfParams
    *   The [[IpfParams]] contains the information about that parameter
    * @return
    *   A [[`JsObject`]] that IPF uses to build the GUI.
    */
  private def toJsonItem(
      name: String,
      ipfParams: IpfParams,
    ): JsObject = {
    val value: JsValue =
      ipfParams.fieldType match {
        case FieldType.Pick => Json.toJson(ipfParams.pickList)
        case FieldType.Field => JsNull
        case FieldType.Toggle => JsNull
      }
    val fieldTypeStr =
      ipfParams.fieldType match {
        case FieldType.Field => "field"
        case FieldType.Toggle => "toggle"
        case FieldType.Pick => "pick"
      }
    val requirement: JsValue =
      ipfParams.message match {
        case Some(msg) => Json.toJson(msg)
        case None => JsNull
      }
    Json.obj(
      "name" -> name,
      "type" -> fieldTypeStr,
      "value" -> value,
      "requirement" -> requirement,
    )
  }

  /** Converts a map of [[IpfParams]] into a `JsArray`.
    *
    * @param params
    *   A map of parameter names to their [[IpfParams]] configuration.
    * @return
    *   A `JsArray` containing one JSON object per parameter.
    */
  def toJson(params: Map[String, IpfParams]): JsArray = {
    val items =
      params.map { case (name, ipfParams) =>
        toJsonItem(name = name, ipfParams = ipfParams)
      }.toSeq
    JsArray(items)
  }

  /** Serializes a map of [[IpfParams]] to a pretty-printed JSON file.
    *
    * @param params
    *   A map of parameter names to their [[IpfParams]] configuration.
    * @param filePath
    *   The path to the output file. The file will be created or overwritten.
    */
  def create(
      p: Map[String, IpfParams],
      jsonFilePath: String,
    ): Unit = {
    val jsonString = Json.prettyPrint(toJson(p))
    val writer = new PrintWriter(jsonFilePath)
    try writer.write(jsonString)
    finally writer.close()
  }

}
