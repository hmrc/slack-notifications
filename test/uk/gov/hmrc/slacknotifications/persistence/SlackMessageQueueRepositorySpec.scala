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

package uk.gov.hmrc.slacknotifications.persistence

import org.bson.types.ObjectId
import org.mongodb.scala.SingleObservableFuture
import org.mongodb.scala.model.{Filters, Updates}
import org.scalatest.concurrent.ScalaFutures
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import play.api.Configuration
import play.api.libs.json.JsObject
import uk.gov.hmrc.mongo.test.DefaultPlayMongoRepositorySupport
import uk.gov.hmrc.mongo.workitem.{ProcessingStatus, WorkItem}
import uk.gov.hmrc.slacknotifications.model.{ChannelLookup, NotificationResult, QueuedSlackMessage, SlackMessage}

import java.time.Instant
import java.util.{Date, UUID}
import scala.concurrent.ExecutionContext.Implicits.global

class SlackMessageQueueRepositorySpec
  extends AnyWordSpec
     with Matchers
     with DefaultPlayMongoRepositorySupport[WorkItem[QueuedSlackMessage]]
     with ScalaFutures:

  val configuration: Configuration =
    Configuration(
      "slackMessageQueue.retryAfterFailed" -> "5.seconds",
      "slackMessageQueue.retryAfterInProgress" -> "10.minutes",
    )

  override protected val repository: SlackMessageQueueRepository =
    SlackMessageQueueRepository(
      configuration,
      mongoComponent
    )

  def message(id: UUID): QueuedSlackMessage =
    QueuedSlackMessage(
      msgId = id,
      callbackChannel = Some("callback-channel"),
      channelLookup = Some(ChannelLookup.SlackChannel(cats.data.NonEmptyList.one("a-channel"))),
      slackMessage = SlackMessage(
        channel = "a-channel",
        text = "some text",
        blocks = Seq.empty[JsObject],
        attachments = Seq.empty[JsObject],
        username = "test-user",
        emoji = ":robot_face:"
      ),
      result = NotificationResult()
    )

  private def addReceivedAt(message: QueuedSlackMessage, receivedAt: Instant): ObjectId =
    val id = repository.add(message).futureValue
    repository.collection
      .updateOne(Filters.equal("_id", id), Updates.set("receivedAt", Date.from(receivedAt)))
      .toFuture()
      .futureValue
    id
    
  "add" should:
    "push a new message onto the queue" in:
      val msg: QueuedSlackMessage = message(UUID.randomUUID())

      val workItemId = repository.add(msg).futureValue

      val workItem = repository.findById(workItemId).futureValue.get

      workItem.item shouldBe msg
      workItem.status shouldBe ProcessingStatus.ToDo

  "pullAllOutstanding" should:
    "return all work items that are ready to be processed" in:
      repository.add(message(UUID.randomUUID())).futureValue
      repository.add(message(UUID.randomUUID())).futureValue
      repository.add(message(UUID.randomUUID())).futureValue

      repository.pullAllOutstanding().futureValue.length shouldBe 3

  "getByMsgId" should:
    "return all work items relating to the same msgId" in:
      val id = UUID.randomUUID()

      val workItemIds: Seq[ObjectId] =
        Seq(
          repository.add(message(id)).futureValue,
          repository.add(message(id)).futureValue,
          repository.add(message(id)).futureValue,
        )

      // add some unrelated ones with different ids to ensure the find is working as expected
      repository.add(message(UUID.randomUUID())).futureValue
      repository.add(message(UUID.randomUUID())).futureValue

      val workItems = repository.getByMsgId(id).futureValue

      workItems.length should be(3)
      workItems.map(_.id) should contain theSameElementsAs workItemIds
  
  "deleteQueuedMessages" should:
    "delete up to the requested count of matching queued messages, oldest first" in:
      val template = message(UUID.randomUUID())
      val channel = "event-ecs-task-start-failures"
      val alert = template.copy(slackMessage = template.slackMessage.copy(channel = channel))
      val now = Instant.now()
      val oldest = addReceivedAt(alert, now.minusSeconds(60))
      val newer = repository.add(alert).futureValue
      val nonMatching = alert.copy(slackMessage = alert.slackMessage.copy(channel = s"$channel-other"))
      val similar = addReceivedAt(nonMatching, now.minusSeconds(120))

      repository.deleteQueuedMessages(1, Some(channel)).futureValue shouldBe 1L

      repository.findById(oldest).futureValue.size shouldBe 0
      repository.findById(newer).futureValue.size shouldBe 1
      repository.findById(similar).futureValue.size shouldBe 1

    "delete pending, in-progress and retryable messages and preserve completed messages" in:
      val template = message(UUID.randomUUID())
      val completed = repository.add(template).futureValue
      repository.pullAllOutstanding().futureValue.map(_.id) shouldBe Seq(completed)
      repository.markSuccess(completed).futureValue shouldBe true
      val inProgress = repository.add(template).futureValue
      val failed = repository.add(template).futureValue
      repository.pullAllOutstanding().futureValue.map(_.id) should contain theSameElementsAs Seq(inProgress, failed)
      repository.markFailed(failed).futureValue shouldBe true

      val pending = repository.add(template).futureValue

      repository.deleteQueuedMessages(10, None).futureValue shouldBe 3L

      repository.findById(pending).futureValue.size shouldBe 0
      repository.findById(failed).futureValue.size shouldBe 0
      repository.findById(completed).futureValue.size shouldBe 1
      repository.findById(inProgress).futureValue.size shouldBe 0
