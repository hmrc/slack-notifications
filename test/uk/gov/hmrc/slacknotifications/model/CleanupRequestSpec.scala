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

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import play.api.libs.json.{JsNull, JsSuccess, Json}

class CleanupRequestSpec extends AnyWordSpec with Matchers:
  "CleanupRequest.reads" should:
    "accept a positive count without a channel" in:
      CleanupRequest.reads.reads(Json.obj("count" -> 1)) shouldBe JsSuccess(CleanupRequest(1, None))

    "accept a positive count with a channel" in :
      CleanupRequest.reads.reads(Json.obj("count" -> 1, "channel" -> "channel-name")) shouldBe JsSuccess(CleanupRequest(1, Some("channel-name")))

    "reject missing, null and non-positive counts" in:
      Seq(Json.obj(), Json.obj("count" -> JsNull), Json.obj("count" -> 0), Json.obj("count" -> -1))
        .foreach(body => CleanupRequest.reads.reads(body).isError shouldBe true)
