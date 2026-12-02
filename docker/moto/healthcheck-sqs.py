import json
import os

import boto3


client = boto3.client(
    "sqs",
    endpoint_url="http://127.0.0.1:5000",
    region_name=os.getenv("AWS_DEFAULT_REGION", "eu-central-1"),
    aws_access_key_id="test",
    aws_secret_access_key="test",
)

queue_url = client.get_queue_url(
    QueueName=os.getenv("NOTIFICATION_QUEUE_NAME", "levddit-notifications")
)["QueueUrl"]
dlq_url = client.get_queue_url(
    QueueName=os.getenv("NOTIFICATION_DLQ_NAME", "levddit-notifications-dlq")
)["QueueUrl"]
dlq_arn = client.get_queue_attributes(
    QueueUrl=dlq_url,
    AttributeNames=["QueueArn"],
)["Attributes"]["QueueArn"]
redrive_policy = json.loads(
    client.get_queue_attributes(
        QueueUrl=queue_url,
        AttributeNames=["RedrivePolicy"],
    )["Attributes"]["RedrivePolicy"]
)

if (
    redrive_policy.get("deadLetterTargetArn") != dlq_arn
    or str(redrive_policy.get("maxReceiveCount")) != "5"
):
    raise RuntimeError("Notification queue has an invalid dead-letter queue policy")

# The email sender too (init-ses.py), so services only start once Moto can send as well as queue.
boto3.client(
    "sesv2",
    endpoint_url="http://127.0.0.1:5000",
    region_name=os.getenv("AWS_DEFAULT_REGION", "eu-central-1"),
    aws_access_key_id="test",
    aws_secret_access_key="test",
).get_email_identity(EmailIdentity=os.getenv("NOTIFICATION_SENDER_EMAIL", "levddit@gmail.com"))
