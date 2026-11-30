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

package uk.gov.hmrc.slacknotifications.controllers.v2

import play.api.{Configuration, Logging}
import play.api.libs.json.*
import play.api.mvc.{Action, ControllerComponents}
import uk.gov.hmrc.play.bootstrap.backend.controller.BackendController
import uk.gov.hmrc.slacknotifications.model.CleanupRequest
import uk.gov.hmrc.slacknotifications.persistence.SlackMessageQueueRepository

import javax.inject.{Inject, Singleton}
import scala.concurrent.{ExecutionContext, Future}

@Singleton
class QueueCleanupController @Inject()(
  controllerComponents: ControllerComponents,
  configuration       : Configuration,
  queue               : SlackMessageQueueRepository
)(using ExecutionContext
) extends BackendController(controllerComponents) with Logging:

  private val enabled = configuration.get[Boolean]("slackMessageQueue.cleanup.enabled")

  def cleanup(): Action[JsValue] =
    Action.async(parse.json):
      implicit request =>
        if enabled then
          given Reads[CleanupRequest] = CleanupRequest.reads
          withJsonBody[CleanupRequest] { cleanup =>
            queue.deleteQueuedMessages(cleanup.count, cleanup.channel).map: deleted =>
              logger.info(s"Queue cleanup deleted $deleted messages")
              Ok(Json.obj("deleted" -> deleted))
          }
        else Future.successful(NotFound)
