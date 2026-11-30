/*
 * Copyright 2023 HM Revenue & Customs
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package uk.gov.hmrc.slacknotifications.model

import play.api.libs.functional.syntax.toFunctionalBuilderOps
import play.api.libs.json._

case class CleanupRequest(
  count  : Int,
  channel: Option[String]
)

object CleanupRequest:
  private val fields: Reads[CleanupRequest] =
    ( (__ \ "count"  ).read[Int]
    ~ (__ \ "channel").readNullable[String]
    )(CleanupRequest.apply _)

  val reads: Reads[CleanupRequest] =
    Reads[JsObject] { json =>
      json.validate[JsObject].filter(JsError("Only count and channel are supported.")) { body =>
        body.keys.subsetOf(Set("count", "channel"))
      }
    }.andThen(fields).filter(JsonValidationError(
      "count must be positive and channel must be non-blank if supplied."
    )) { request =>
      request.count > 0 && request.channel.forall(_.trim.nonEmpty)
    }
