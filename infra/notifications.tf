# Notifications: post-service and auth-service report what happened (a comment, a removal, a ban...) as messages
# on one SQS queue. notification-service reads the queue, keeps the notification history in its own schema and
# sends the few emails through SES. Producers only send (iam_ecs.tf); notification-service's own permissions come
# with its ECS service.

# ---------- queues ----------
# Where a message goes after maxReceiveCount failed attempts, so a broken message is kept for inspection instead
# of being retried forever. On a standard queue a message's age counts from when it entered the MAIN queue, so this
# retention must be longer than the main queue's, or failed messages would expire almost as soon as they arrive.
resource "aws_sqs_queue" "notifications_dlq" {
  name                      = "${local.name}-notifications-dlq"
  message_retention_seconds = 1209600 # 14 days, the maximum: a Friday failure is still there on Monday
  sqs_managed_sse_enabled   = true    # encrypted at rest with an SQS-owned key; no KMS permissions needed
  tags                      = { Owner = local.owners.notifications }
}

resource "aws_sqs_queue" "notifications" {
  name                       = "${local.name}-notifications"
  message_retention_seconds  = 345600 # 4 days: covers a weekend while every service is scaled to zero
  visibility_timeout_seconds = 60     # how long a received message stays hidden while it's processed (DB + email)
  receive_wait_time_seconds  = 20     # long polling: fewer empty receives, so fewer requests
  sqs_managed_sse_enabled    = true
  tags                       = { Owner = local.owners.notifications }

  redrive_policy = jsonencode({
    deadLetterTargetArn = aws_sqs_queue.notifications_dlq.arn
    maxReceiveCount     = 5
  })
}

# Only the notifications queue may move messages into the dead-letter queue.
resource "aws_sqs_queue_redrive_allow_policy" "notifications_dlq" {
  queue_url = aws_sqs_queue.notifications_dlq.id

  redrive_allow_policy = jsonencode({
    redrivePermission = "byQueue"
    sourceQueueArns   = [aws_sqs_queue.notifications.arn]
  })
}

# ---------- SES email identities ----------
# No DNS: SES verifies single addresses by email. After the first apply, AWS sends each address a confirmation link,
# valid for 24 hours, that its owner must click once. Until then SES refuses to send from or to it.
# The sender is a Gmail address because a verified address (unlike a verified domain) can't be DKIM-signed for its
# own domain, and receivers apply that domain's DMARC policy: levi9.com quarantines, gmail.com doesn't.
# The account is in the SES sandbox, so it also delivers only to verified recipients (200 emails a day, 1 a second).
locals {
  ses_identities = var.notification_sender_email == null ? toset([]) : setunion(
    [var.notification_sender_email],
    var.ses_verified_recipients,
  )
}

resource "aws_sesv2_email_identity" "notifications" {
  for_each = local.ses_identities

  email_identity = each.key
  tags           = { Owner = local.owners.notifications }
}
